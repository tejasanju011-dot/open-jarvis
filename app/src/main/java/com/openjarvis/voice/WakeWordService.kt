package com.openjarvis.voice

import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.PorcupineException
import ai.picovoice.porcupine.PorcupineManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.openjarvis.BuildConfig
import com.openjarvis.agent.AgentCore
import com.openjarvis.agent.AgentState
import com.openjarvis.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class WakeWordService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var voiceManager: VoiceManager
    private lateinit var agentCore: AgentCore
    private var porcupineManager: PorcupineManager? = null
    private var stateJob: Job? = null
    private var commandInProgress = false

    override fun onCreate() {
        super.onCreate()
        createChannel()
        val notification = buildNotification("Offline wake-word detection is starting")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        voiceManager = VoiceManager(applicationContext)
        agentCore = AgentCore(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (BuildConfig.PICOVOICE_ACCESS_KEY.isBlank()) {
            updateNotification("Setup required: add PICOVOICE_ACCESS_KEY in GitHub Actions secrets")
            Toast.makeText(this, "Add the PICOVOICE_ACCESS_KEY repository secret to enable offline wake word.", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (porcupineManager == null) {
                porcupineManager = PorcupineManager.Builder()
                    .setAccessKey(BuildConfig.PICOVOICE_ACCESS_KEY)
                    .setKeyword(Porcupine.BuiltInKeyword.JARVIS)
                    .setSensitivity(0.55f)
                    .build(this) {
                        onWakeWordDetected()
                    }
            }
            porcupineManager?.start()
            updateNotification("Listening locally for “Jarvis”")
        } catch (error: Exception) {
            updateNotification("Wake-word startup failed: ${error.message ?: "unknown error"}")
            stopSelf()
        }
        return START_STICKY
    }

    private fun onWakeWordDetected() {
        if (commandInProgress) return
        commandInProgress = true
        scope.launch {
            runCatching { porcupineManager?.stop() }
            voiceManager.setVoiceEnabled(true)
            voiceManager.speak("Yes?")
            updateNotification("Jarvis heard you — listening for a command")
            voiceManager.startListening()
            stateJob?.cancel()
            stateJob = launch {
                voiceManager.state.collect { state ->
                    if (state is VoiceManager.VoiceState.Result && state.text.isNotBlank()) {
                        cancel()
                        updateNotification("Executing: ${state.text.take(80)}")
                        agentCore.executeTask(state.text)
                        launch {
                            while (agentCore.state.value is AgentState.Running) delay(300)
                            commandInProgress = false
                            if (porcupineManager != null) {
                                runCatching { porcupineManager?.start() }
                                updateNotification("Listening locally for “Jarvis”")
                            }
                        }
                    } else if (state is VoiceManager.VoiceState.Error) {
                        cancel()
                        commandInProgress = false
                        runCatching { porcupineManager?.start() }
                        updateNotification("Listening locally for “Jarvis”")
                    }
                }
            }
        }
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Jarvis wake word", NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun buildNotification(message: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Jarvis wake word")
            .setContentText(message)
            .setOngoing(true)
            .build()

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(message))
    }

    override fun onDestroy() {
        stateJob?.cancel()
        runCatching { porcupineManager?.stop() }
        porcupineManager?.delete()
        porcupineManager = null
        voiceManager.release()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ID = "jarvis_wake_word_channel"
        private const val NOTIFICATION_ID = 42
    }
}
