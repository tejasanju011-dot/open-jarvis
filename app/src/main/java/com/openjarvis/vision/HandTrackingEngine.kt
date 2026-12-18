package com.openjarvis.vision

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * On-device MediaPipe hand landmark inference. The model is downloaded only after
 * the user explicitly enables hand tracking and is stored in app-private storage.
 */
class HandTrackingEngine(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private val modelFile = File(appContext.filesDir, "hand_landmarker.task")
    private val client = OkHttpClient.Builder()
        .callTimeout(90, TimeUnit.SECONDS)
        .build()
    @Volatile private var landmarker: HandLandmarker? = null
    private var lastVideoTimestampMs = 0L

    @Synchronized
    private fun getLandmarker(): HandLandmarker {
        landmarker?.let { return it }
        ensureModel()
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(modelFile.absolutePath)
            .build()
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.VIDEO)
            .setNumHands(2)
            .build()
        return HandLandmarker.createFromOptions(appContext, options).also { landmarker = it }
    }

    private fun ensureModel() {
        if (modelFile.exists() && modelFile.length() > 1_000_000L) return
        val request = Request.Builder()
            .url("https://storage.googleapis.com/mediapipe-models/hand_landmarker/hand_landmarker/float16/1/hand_landmarker.task")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Hand model download failed: HTTP ${response.code}")
            val body = response.body ?: throw IOException("Hand model response was empty")
            if (body.contentLength() > 20_000_000L) throw IOException("Hand model exceeded the size limit")
            val temp = File(appContext.filesDir, "hand_landmarker.task.part")
            temp.outputStream().use { output ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 20_000_000L) throw IOException("Hand model exceeded the size limit")
                        output.write(buffer, 0, count)
                    }
                }
            }
            if (!temp.renameTo(modelFile)) {
                temp.copyTo(modelFile, overwrite = true)
                temp.delete()
            }
        }
    }

    @Synchronized
    fun detect(bitmap: Bitmap): String {
        val timestamp = android.os.SystemClock.elapsedRealtime().coerceAtLeast(lastVideoTimestampMs + 1L)
        lastVideoTimestampMs = timestamp
        val result = getLandmarker().detectForVideo(BitmapImageBuilder(bitmap).build(), timestamp)
        val hands = JSONArray()
        result.landmarks().forEachIndexed { handIndex, landmarks ->
            val points = JSONArray()
            landmarks.forEachIndexed { pointIndex, point ->
                points.put(JSONObject()
                    .put("index", pointIndex)
                    .put("x", point.x())
                    .put("y", point.y())
                    .put("z", point.z()))
            }
            val handedness = result.handedness().getOrNull(handIndex)?.firstOrNull()?.categoryName() ?: "Unknown"
            hands.put(JSONObject().put("handedness", handedness).put("landmarks", points))
        }
        return JSONObject()
            .put("handCount", hands.length())
            .put("hands", hands)
            .toString()
    }

    @Synchronized
    override fun close() {
        landmarker?.close()
        landmarker = null
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }
}
