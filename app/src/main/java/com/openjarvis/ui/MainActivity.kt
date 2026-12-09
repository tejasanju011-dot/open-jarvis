package com.openjarvis.ui

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import com.openjarvis.agent.AgentCore
import com.openjarvis.diagnostics.DiagnosticLogger
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.ui.theme.OpenJarvisTheme

class MainActivity : ComponentActivity() {
    private lateinit var graphifyRepo: GraphifyRepository
    private lateinit var agentCore: AgentCore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiagnosticLogger.initialize(applicationContext)
        DiagnosticLogger.info(applicationContext, "Jarvis launcher created")
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        graphifyRepo = GraphifyRepository(this)
        agentCore = AgentCore(this)

        setContent {
            OpenJarvisTheme {
                val showAssistant = androidx.compose.runtime.remember {
                    androidx.compose.runtime.mutableStateOf(false)
                }
                if (showAssistant.value) {
                    CommandScreen(agentCore = agentCore, onBack = { showAssistant.value = false })
                } else {
                    LauncherHomeScreen(
                        agentCore = agentCore,
                        onOpenAssistant = { showAssistant.value = true },
                        onOpenSettings = { startActivity(Intent(this, SettingsActivity::class.java)) },
                        onOpenTasks = { showAssistant.value = true },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val enabledServices = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val component = ComponentName(this, com.openjarvis.accessibility.JarvisAccessibilityService::class.java)
        return enabledServices.contains(component.flattenToString())
    }
}
