package com.openjarvis.vision

import android.Manifest
import android.app.Activity
import android.media.projection.MediaProjectionManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.graphics.BitmapFactory
import android.util.Base64
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.openjarvis.OpenJarvisApplication
import com.openjarvis.agent.AgentCore
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * Phone-in-headset VR shell. The phone display is split into left/right eye views.
 * Native Android apps can be discovered and launched, but launching one leaves this
 * VR Activity; arbitrary third-party app surfaces cannot be embedded by a normal app.
 */
class PhoneVrActivity : Activity(), SensorEventListener {
    private lateinit var webView: WebView
    private val agentCore: AgentCore by lazy { (application as OpenJarvisApplication).agentCore }
    private val handTrackingEngine: HandTrackingEngine by lazy { HandTrackingEngine(this) }
    private lateinit var sensorManager: SensorManager
    private var pendingCameraRequest: PermissionRequest? = null
    private val rotationMatrix = FloatArray(9)
    private val orientation = FloatArray(3)
    private val smoothedPose = DoubleArray(3)
    private var hasPoseSample = false
    private var lastPoseTimestamp = 0L
    private var activePoseSensorType: Int? = null
    private var hasReportedPoseSample = false
    @Volatile private var latestSensorStatus = "Head tracking initializing…"
    private var lastWebPoseTimestamp = 0L
    @Volatile private var handTrackingEngineInitialized = false
    private val handTrackingExecutor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "sk-vision-hand-tracking").apply { isDaemon = true } }

    companion object {
        @Volatile var latestScreenFrame: String? = null
        private const val REQUEST_SCREEN_CAPTURE = 7302
        private const val REQUEST_CAMERA = 7301
        private const val POSE_SMOOTHING_SECONDS = 0.055
        private const val MIN_WEB_POSE_INTERVAL_NS = 33_000_000L
    }

    private val assetLoader by lazy {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )

        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    publishSensorStatus(latestSensorStatus)
                }

                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest) =
                    assetLoader.shouldInterceptRequest(request.url)

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val uri = request.url
                    if (uri.host == "appassets.androidplatform.net") return false
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                    android.util.Log.e(
                        "SKVisionWeb",
                        "${message.message()} at ${message.sourceId()}:${message.lineNumber()}"
                    )
                    return true
                }

                override fun onPermissionRequest(request: PermissionRequest) {
                    runOnUiThread {
                        val trustedLocalOrigin =
                            request.origin.scheme == "https" &&
                            request.origin.host == "appassets.androidplatform.net"
                        val wantsVideo = request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                        if (!trustedLocalOrigin || !wantsVideo ||
                            request.resources.any { it != PermissionRequest.RESOURCE_VIDEO_CAPTURE }) {
                            request.deny()
                        } else if (ContextCompat.checkSelfPermission(this@PhoneVrActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            request.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
                        } else {
                            pendingCameraRequest = request
                            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
                        }
                    }
                }
            }
        }
        setContentView(webView)
        // Expose native capabilities only to the trusted local main-frame origin.
        // Unlike addJavascriptInterface, WebMessageListener does not expose the API to
        // arbitrary cross-origin iframes embedded by the workspace.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(
                webView,
                "JarvisNative",
                setOf("https://appassets.androidplatform.net"),
                object : WebViewCompat.WebMessageListener {
                    override fun onPostMessage(
                        view: WebView,
                        message: WebMessageCompat,
                        sourceOrigin: Uri,
                        isMainFrame: Boolean,
                        replyProxy: JavaScriptReplyProxy
                    ) {
                        if (!isMainFrame ||
                            sourceOrigin.scheme != "https" ||
                            sourceOrigin.host != "appassets.androidplatform.net" ||
                            (sourceOrigin.port != -1 && sourceOrigin.port != 443)
                        ) return

                        val request = runCatching { JSONObject(message.data ?: return) }.getOrNull() ?: return
                        val requestId = request.optString("id")
                        if (!requestId.matches(Regex("[A-Za-z0-9_-]{1,80}"))) return

                        val response = runCatching {
                            val bridge = VrBridge()
                            val result: Any = when (request.optString("action")) {
                                "listApps" -> JSONArray(bridge.listApps())
                                "launchApp" -> bridge.launchApp(request.optString("packageName"))
                                "openWebPanel" -> bridge.openWebPanel(request.optString("url"))
                                "openWeb" -> bridge.openWeb(request.optString("url"))
                                "detectHands" -> {
                                    bridge.detectHands(request.optString("image"), request.optString("callbackId"))
                                    true
                                }
                                "recognizeText" -> {
                                    bridge.recognizeText(request.optString("image"), request.optString("callbackId"))
                                    true
                                }
                                "submitCommand" -> bridge.submitCommand(request.optString("command"))
                                "getAgentStatus" -> bridge.getAgentStatus()
                                "requestScreenMirror" -> {
                                    bridge.requestScreenMirror()
                                    true
                                }
                                "stopScreenMirror" -> {
                                    bridge.stopScreenMirror()
                                    true
                                }
                                "closeVr" -> {
                                    bridge.closeVr()
                                    true
                                }
                                else -> throw IllegalArgumentException("Unsupported native action")
                            }
                            JSONObject().put("id", requestId).put("ok", true).put("result", result).toString()
                        }.getOrElse { error ->
                            JSONObject().put("id", requestId).put("ok", false)
                                .put("error", error.message ?: "Native request failed").toString()
                        }
                        runCatching { replyProxy.postMessage(response) }
                    }
                }
            )
        } else {
            publishSensorStatus("Native workspace bridge unavailable: update Android System WebView.")
        }
        webView.loadUrl("https://appassets.androidplatform.net/assets/sk-vision/index.html")
    }

    override fun onResume() {
        super.onResume()
        hasPoseSample = false
        lastPoseTimestamp = 0L
        lastWebPoseTimestamp = 0L
        hasReportedPoseSample = false
        val rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val gameRotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        val selectedSensor = rotationSensor ?: gameRotationSensor
        activePoseSensorType = selectedSensor?.type
        if (selectedSensor == null) {
            publishSensorStatus("Head tracking unavailable: this phone exposes no rotation-vector sensor.")
        } else {
            val registered = sensorManager.registerListener(this, selectedSensor, SensorManager.SENSOR_DELAY_GAME)
            publishSensorStatus(
                if (registered) "Sensor found (" + selectedSensor.name + "); waiting for first sample…"
                else "Head tracking error: Android refused sensor registration."
            )
        }
        webView.onResume()
        latestScreenFrame?.let { frame ->
            val safeFrame = JSONObject.quote(frame)
            webView.evaluateJavascript("window.skShowScreenFrame && window.skShowScreenFrame($safeFrame);", null)
        }
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        stopScreenMirror()
        handTrackingExecutor.execute { if (handTrackingEngineInitialized) handTrackingEngine.close() }
        handTrackingExecutor.shutdown()
        pendingCameraRequest?.deny()
        pendingCameraRequest = null
        webView.destroy()
        super.onDestroy()
    }

    private fun publishSensorStatus(message: String) {
        latestSensorStatus = message
        val safeMessage = JSONObject.quote(message)
        runOnUiThread {
            if (::webView.isInitialized && !isFinishing && !isDestroyed) {
                webView.evaluateJavascript("window.skSensorStatus && window.skSensorStatus($safeMessage);", null)
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != activePoseSensorType) return
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
        SensorManager.getOrientation(rotationMatrix, orientation)

        val raw = doubleArrayOf(
            Math.toDegrees(orientation[0].toDouble()),
            Math.toDegrees(orientation[1].toDouble()),
            Math.toDegrees(orientation[2].toDouble())
        )
        val now = event.timestamp
        if (!hasPoseSample) {
            raw.forEachIndexed { index, value -> smoothedPose[index] = value }
            hasPoseSample = true
        } else {
            val elapsedSeconds = ((now - lastPoseTimestamp).coerceAtLeast(0L) / 1_000_000_000.0)
                .coerceAtMost(0.25)
            val alpha = (1.0 - kotlin.math.exp(-elapsedSeconds / POSE_SMOOTHING_SECONDS))
                .coerceIn(0.0, 1.0)
            raw.forEachIndexed { index, value ->
                val delta = if (index == 0) shortestAngleDelta(smoothedPose[index], value)
                    else value - smoothedPose[index]
                smoothedPose[index] += alpha * delta
                if (index == 0) smoothedPose[index] = normalizeDegrees(smoothedPose[index])
            }
        }
        lastPoseTimestamp = now
        if (!hasReportedPoseSample) {
            hasReportedPoseSample = true
            publishSensorStatus("Head tracking active · " + event.sensor.name)
        }

        // Avoid flooding WebView's UI thread with sensor-rate JavaScript calls.
        if (now - lastWebPoseTimestamp < MIN_WEB_POSE_INTERVAL_NS) return
        lastWebPoseTimestamp = now
        val yaw = smoothedPose[0]
        val pitch = smoothedPose[1]
        val roll = smoothedPose[2]
        val js = "window.skSetPose && window.skSetPose($yaw,$pitch,$roll);"
        runOnUiThread { if (!isFinishing && !isDestroyed) webView.evaluateJavascript(js, null) }
    }

    private fun shortestAngleDelta(from: Double, to: Double): Double =
        ((to - from + 540.0) % 360.0) - 180.0

    private fun normalizeDegrees(value: Double): Double =
        ((value + 180.0) % 360.0 + 360.0) % 360.0 - 180.0

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    @Deprecated("Use Activity Result APIs in a future cleanup")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_CAMERA) return
        val request = pendingCameraRequest
        pendingCameraRequest = null
        if (request != null) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                request.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
            } else {
                request.deny()
                Toast.makeText(this, "Camera permission is needed for passthrough.", Toast.LENGTH_LONG).show()
            }
        }
    }

    @Deprecated("Use Activity Result APIs in a future cleanup")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_SCREEN_CAPTURE) return
        if (resultCode == RESULT_OK && data != null) {
            val service = Intent(this, ScreenMirrorService::class.java).apply {
                action = ScreenMirrorService.ACTION_START
                putExtra(ScreenMirrorService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenMirrorService.EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(this, service)
            Toast.makeText(this, "Screen sharing started. Android's capture indicator will remain visible.", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, "Screen sharing was not allowed.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestScreenMirror() {
        runOnUiThread {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_SCREEN_CAPTURE)
        }
    }

    private fun stopScreenMirror() {
        stopService(Intent(this, ScreenMirrorService::class.java).setAction(ScreenMirrorService.ACTION_STOP))
        latestScreenFrame = null
        if (::webView.isInitialized && !isFinishing) {
            webView.evaluateJavascript("window.skClearScreenFrame && window.skClearScreenFrame();", null)
        }
    }

    private inner class VrBridge {
        @JavascriptInterface
        fun detectHands(base64Image: String, callbackId: String) {
            if (base64Image.isBlank() || base64Image.length > 4_000_000 || !callbackId.matches(Regex("[A-Za-z0-9_-]{1,80}"))) {
                val error = JSONObject().put("error", "Image too large or invalid")
                runOnUiThread { webView.evaluateJavascript("window.onJarvisHands && window.onJarvisHands('${callbackId}', ${error})", null) }
                return
            }
            try {
                handTrackingExecutor.execute {
                    var bitmap: android.graphics.Bitmap? = null
                    try {
                        val bytes = Base64.decode(base64Image, Base64.DEFAULT)
                        bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            ?: throw IllegalArgumentException("Could not decode camera frame")
                        handTrackingEngineInitialized = true
                        val result = handTrackingEngine.detect(bitmap)
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                webView.evaluateJavascript("window.onJarvisHands && window.onJarvisHands('${callbackId}', $result)", null)
                            }
                        }
                    } catch (error: Exception) {
                        val message = JSONObject().put("error", error.message ?: "Hand tracking failed")
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) {
                                webView.evaluateJavascript("window.onJarvisHands && window.onJarvisHands('${callbackId}', $message)", null)
                            }
                        }
                    } finally {
                        bitmap?.recycle()
                    }
                }
            } catch (error: java.util.concurrent.RejectedExecutionException) {
                val message = JSONObject().put("error", "Hand tracking is shutting down")
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        webView.evaluateJavascript("window.onJarvisHands && window.onJarvisHands('${callbackId}', $message)", null)
                    }
                }
            }
        }

        @JavascriptInterface
        fun listApps(): String {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = packageManager.queryIntentActivities(launcher, 0)
                .mapNotNull { info ->
                    val packageName = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (packageName == this@PhoneVrActivity.packageName) return@mapNotNull null
                    JSONObject().put("packageName", packageName)
                        .put("label", info.loadLabel(packageManager).toString())
                        .put("package", packageName)
                }
                .sortedBy { it.optString("label").lowercase() }
            return JSONArray(apps).toString()
        }

        @JavascriptInterface
        fun launchApp(packageName: String): Boolean {
            if (packageName.isBlank() || packageName == this@PhoneVrActivity.packageName) return false
            val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return false
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runOnUiThread { startActivity(launch) }
            return true
        }

        @JavascriptInterface
        fun openWebPanel(url: String): Boolean {
            val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
            if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank()) return false
            runOnUiThread {
                startActivity(Intent(this@PhoneVrActivity, WebPanelActivity::class.java)
                    .putExtra(WebPanelActivity.EXTRA_URL, uri.toString()))
            }
            return true
        }

        @JavascriptInterface
        fun openWeb(url: String): Boolean {
            val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
            if (uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank()) return false
            runOnUiThread {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    .onFailure { Toast.makeText(this@PhoneVrActivity, "No browser can open this link.", Toast.LENGTH_SHORT).show() }
            }
            return true
        }


        @JavascriptInterface
        fun recognizeText(base64Image: String, callbackId: String) {
            if (base64Image.isBlank() || base64Image.length > 4_000_000 || !callbackId.matches(Regex("[A-Za-z0-9_-]{1,80}"))) {
                runOnUiThread { webView.evaluateJavascript("window.onJarvisOcr && window.onJarvisOcr('${callbackId}', 'Image too large or invalid')", null) }
                return
            }
            try {
                val bytes = Base64.decode(base64Image, Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw IllegalArgumentException("Could not decode camera frame")
                val image = InputImage.fromBitmap(bitmap, 0)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        val text = JSONObject.quote(result.text.take(12000))
                        runOnUiThread {
                            webView.evaluateJavascript("window.onJarvisOcr && window.onJarvisOcr('${callbackId}', $text)", null)
                        }
                    }
                    .addOnFailureListener { error ->
                        val message = JSONObject.quote(error.message ?: "Text recognition failed")
                        runOnUiThread {
                            webView.evaluateJavascript("window.onJarvisOcr && window.onJarvisOcr('${callbackId}', $message)", null)
                        }
                    }
                    .addOnCompleteListener { recognizer.close(); bitmap.recycle() }
            } catch (error: Exception) {
                val message = JSONObject.quote(error.message ?: "Invalid image")
                runOnUiThread {
                    webView.evaluateJavascript("window.onJarvisOcr && window.onJarvisOcr('${callbackId}', $message)", null)
                }
            }
        }

        @JavascriptInterface
        fun submitCommand(command: String): Boolean {
            if (command.isBlank() || command.length > 2000) return false
            agentCore.executeTask(command)
            return true
        }

        @JavascriptInterface
        fun getAgentStatus(): String = agentCore.state.value.toString().take(500)

        @JavascriptInterface
        fun requestScreenMirror() { this@PhoneVrActivity.requestScreenMirror() }

        @JavascriptInterface
        fun stopScreenMirror() { this@PhoneVrActivity.stopScreenMirror() }

        @JavascriptInterface
        fun closeVr() = runOnUiThread { finish() }
    }

}
