package com.openjarvis.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.openjarvis.R
import com.openjarvis.OpenJarvisApplication
import com.openjarvis.agent.AgentCore
import com.openjarvis.agent.AgentState
import com.openjarvis.diagnostics.DiagnosticLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Fully local wake-word and command recognition.
 * The Vosk model is downloaded once on first activation; recognition itself is offline.
 */
class WakeWordService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var voiceManager: VoiceManager
    private lateinit var agentCore: AgentCore
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speechService: SpeechService? = null
    private var commandMode = false
    private var busy = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification("Preparing offline voice recognition")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        voiceManager = VoiceManager(applicationContext)
        agentCore = (application as OpenJarvisApplication).agentCore
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            updateNotification("Microphone permission is required")
            stopSelf()
            return START_NOT_STICKY
        }
        scope.launch {
            try {
                val localModel = loadModel()
                model = localModel
                updateNotification("Offline model ready — say “Jarvis”")
                Log.i("OpenJarvis", "Offline model ready; starting microphone recognition")
                DiagnosticLogger.info(applicationContext, "Offline model ready; starting microphone recognition")
                startRecognition(command = false)
            } catch (error: Exception) {
                Log.e("OpenJarvis", "Model setup failed", error)
                DiagnosticLogger.error(applicationContext, "Wake-word model setup failed", error)
                updateNotification("Model setup failed: ${error.message ?: "unknown error"}")
                Toast.makeText(applicationContext, "Offline voice setup failed. Check internet once to download the speech model.", Toast.LENGTH_LONG).show()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun loadModel(): Model {
        val modelsDir = File(filesDir, "vosk-models")
        val modelDir = File(modelsDir, MODEL_DIR)
        if (!File(modelDir, "am/final.mdl").isFile) {
            updateNotification("Downloading offline English model (about 40 MB)…")
            modelsDir.mkdirs()
            val archive = File(filesDir, "vosk-model.zip")
            withContext(Dispatchers.IO) {
                URL(MODEL_URL).openConnection().apply {
                    connectTimeout = 20_000
                    readTimeout = 60_000
                }.getInputStream().use { input ->
                    FileOutputStream(archive).use { output -> input.copyTo(output) }
                }
                if (modelDir.exists()) modelDir.deleteRecursively()
                ZipInputStream(BufferedInputStream(archive.inputStream())).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val destination = File(modelsDir, entry.name)
                        val root = modelsDir.canonicalFile
                        if (destination.canonicalFile != root && !destination.canonicalPath.startsWith(root.canonicalPath + File.separator)) {
                            throw IllegalStateException("Invalid model archive path")
                        }
                        if (entry.isDirectory) destination.mkdirs() else {
                            destination.parentFile?.mkdirs()
                            FileOutputStream(destination).use { output -> zip.copyTo(output) }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
                archive.delete()
            }
        }
        if (!File(modelDir, "am/final.mdl").isFile) {
            throw IllegalStateException("Downloaded speech model is incomplete")
        }
        val uuid = File(modelDir, "uuid")
        if (!uuid.exists()) uuid.writeText("openjarvis-vosk-en-us-015")
        return Model(modelDir.absolutePath)
    }

    private fun startRecognition(command: Boolean) {
        if (busy) return
        val activeModel = model ?: return
        commandMode = command
        closeRecognition()
        try {
            val activeRecognizer = Recognizer(activeModel, 16_000.0f)
            recognizer = activeRecognizer
            val activeSpeechService = SpeechService(activeRecognizer, 16_000.0f)
            speechService = activeSpeechService
            val listener = object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) = Unit

                override fun onResult(hypothesis: String?) {
                    val text = extractText(hypothesis)
                    if (commandMode) {
                        if (text.isNotBlank()) handleCommand(text)
                    } else {
                        val wakeWord = WakeWordParser.parse(text)
                        if (wakeWord != null) {
                            DiagnosticLogger.info(applicationContext, "Wake word detected; commandPresent=\${wakeWord.command.isNotBlank()}")
                            if (wakeWord.command.isNotBlank()) handleCommand(wakeWord.command)
                            else beginCommandCapture()
                        }
                    }
                }

                override fun onFinalResult(hypothesis: String?) {
                    if (commandMode) {
                        val text = extractText(hypothesis)
                        if (text.isNotBlank()) handleCommand(text)
                    }
                }

                override fun onError(exception: Exception?) {
                    updateNotification("Voice recognition error — restarting")
                    scope.launch { delay(700); if (!busy) startRecognition(command = false) }
                }

                override fun onTimeout() {
                    if (commandMode && !busy) {
                        updateNotification("No command heard — say “Jarvis” again")
                        startRecognition(command = false)
                    }
                }
            }
            if (command) activeSpeechService.startListening(listener, COMMAND_TIMEOUT_MS)
            else activeSpeechService.startListening(listener)
        } catch (error: Exception) {
            Log.e("OpenJarvis", "Microphone startup failed", error)
            updateNotification("Microphone startup failed: ${error.message ?: "unknown error"}")
            scope.launch { delay(1500); if (!busy) startRecognition(command = false) }
        }
    }

    private fun beginCommandCapture() {
        if (busy) return
        updateNotification("Jarvis heard you — listening for your command")
        voiceManager.setVoiceEnabled(true)
        voiceManager.speak("Yes?")
        scope.launch {
            closeRecognition()
            delay(900)
            startRecognition(command = true)
        }
    }

    private fun handleCommand(text: String) {
        if (busy) return
        busy = true
        updateNotification("Executing: ${text.take(70)}")
        closeRecognition()
        scope.launch {
            try {
                agentCore.executeTask(text)
                // executeTask schedules work asynchronously. Wait for it to leave Idle,
                // then wait for a terminal state instead of checking Running only once.
                val started = withTimeoutOrNull(5_000) {
                    agentCore.state.first { it !is AgentState.Idle }
                }
                val finished = if (started == null) null else withTimeoutOrNull(120_000) {
                    agentCore.state.first { it is AgentState.Done || it is AgentState.Error }
                }
                when (finished) {
                    is AgentState.Done -> {
                        updateNotification("Completed — say “Jarvis”")
                        voiceManager.speak(finished.result)
                    }
                    is AgentState.Error -> {
                        updateNotification("Command failed — say “Jarvis”")
                        voiceManager.speak("I couldn't complete that. ${finished.message}")
                    }
                    else -> {
                        updateNotification("Command timed out — say “Jarvis”")
                        voiceManager.speak("The command is taking too long.")
                    }
                }
            } finally {
                busy = false
                updateNotification("Ready — say “Jarvis”")
                startRecognition(command = false)
            }
        }
    }

    private fun extractText(json: String?): String = try {
        JSONObject(json ?: "{}").optString("text").trim()
    } catch (_: Exception) {
        ""
    }

    private fun closeRecognition() {
        runCatching { speechService?.stop() }
        runCatching { speechService?.shutdown() }
        speechService = null
        runCatching { recognizer?.close() }
        recognizer = null
    }

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Jarvis wake word", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(message: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Jarvis offline voice")
            .setContentText(message)
            .setOngoing(true)
            .build()

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    override fun onDestroy() {
        closeRecognition()
        runCatching { model?.close() }
        model = null
        voiceManager.release()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "jarvis_wake_word_channel"
        private const val NOTIFICATION_ID = 42
        private const val COMMAND_TIMEOUT_MS = 12_000
        private const val MODEL_DIR = "vosk-model-small-en-in-0.4"
        private const val MODEL_URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip"
    }
}
