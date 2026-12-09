package com.openjarvis.ui

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.openjarvis.voice.VoiceManager
import com.openjarvis.voice.WakeWordService

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openjarvis.diagnostics.DiagnosticLogger
import com.openjarvis.agent.AgentCore
import com.openjarvis.agent.AgentState
import com.openjarvis.ui.theme.VoidColor
import kotlinx.coroutines.launch

@Composable
fun CommandScreen(
    agentCore: AgentCore,
    onBack: () -> Unit
) {
    var command by remember { mutableStateOf("") }
    var lastCommand by remember { mutableStateOf("") }
    var sourcePath by remember { mutableStateOf("app/src/main/java/com/openjarvis/agent/AgentCore.kt") }
    var sourceCode by remember { mutableStateOf("") }
    var issueDescription by remember { mutableStateOf("") }
    val selfCodeProposal by agentCore.selfCodeProposal.collectAsState()
    val selfCodeStatus by agentCore.selfCodeStatus.collectAsState()
    val agentState by agentCore.state.collectAsState()
    val pendingActionApproval by agentCore.pendingActionApproval.collectAsState()
    val isRunning = agentState is AgentState.Running
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val voiceManager = remember(context) { VoiceManager(context.applicationContext) }
    val voiceState by voiceManager.state.collectAsState()
    var voiceMessage by remember { mutableStateOf("") }
    var speakNextAgentResult by remember { mutableStateOf(false) }
    var voiceTaskStarted by remember { mutableStateOf(false) }
    var supportBundle by remember { mutableStateOf<String?>(null) }
    var wakeWordEnabled by remember { mutableStateOf(false) }
    val wakeWordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            context.getSharedPreferences("wake_word_settings", 0).edit().putBoolean("enabled", true).apply()
            ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
            wakeWordEnabled = true
            voiceMessage = "Offline Jarvis wake-word listener starting…"
        } else {
            voiceMessage = "Microphone permission is required for wake-word detection."
        }
    }
    val microphonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceManager.setVoiceEnabled(true)
            voiceManager.startListening()
            voiceMessage = "Listening…"
        } else {
            voiceMessage = "Microphone permission was denied."
        }
    }

    LaunchedEffect(Unit) {
        wakeWordEnabled = context.getSharedPreferences("wake_word_settings", 0)
            .getBoolean("enabled", false)
    }

    LaunchedEffect(voiceState) {
        when (val state = voiceState) {
            is VoiceManager.VoiceState.Result -> {
                val recognizedCommand = state.text.trim()
                if (recognizedCommand.isNotBlank() && !isRunning) {
                    lastCommand = recognizedCommand
                    command = ""
                    voiceMessage = "Command recognized. Jarvis is executing…"
                    speakNextAgentResult = true
                    voiceTaskStarted = false
                    agentCore.executeTask(recognizedCommand)
                } else if (recognizedCommand.isNotBlank()) {
                    command = recognizedCommand
                    voiceMessage = "Command recognized. Jarvis is busy; review and send it when ready."
                } else {
                    voiceMessage = "No command was recognized. Please try again."
                }
            }
            is VoiceManager.VoiceState.Error -> voiceMessage = state.message
            VoiceManager.VoiceState.Recording -> voiceMessage = "Listening…"
            VoiceManager.VoiceState.Transcribing -> voiceMessage = "Transcribing…"
            VoiceManager.VoiceState.Idle -> Unit
        }
    }

    LaunchedEffect(agentState, speakNextAgentResult, voiceTaskStarted) {
        if (speakNextAgentResult) {
            when (val state = agentState) {
                is AgentState.Running -> voiceTaskStarted = true
                is AgentState.Done -> if (voiceTaskStarted) {
                    voiceManager.speak(state.result)
                    speakNextAgentResult = false
                    voiceTaskStarted = false
                }
                is AgentState.Error -> if (voiceTaskStarted) {
                    voiceManager.speak("I couldn't complete that. ${state.message}")
                    speakNextAgentResult = false
                    voiceTaskStarted = false
                }
                else -> Unit
            }
        }
    }

    DisposableEffect(voiceManager) {
        onDispose { voiceManager.release() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidColor.Void950)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("← Back") }
            Spacer(Modifier.width(8.dp))
            Text(
                "JARVIS COMMAND",
                color = VoidColor.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(20.dp))
        Text(
            "What should I do?",
            color = VoidColor.TextPrimary,
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            "Give Jarvis a simple command in natural language.",
            color = VoidColor.TextDisabled
        )

        Spacer(Modifier.height(20.dp))

        if (lastCommand.isNotBlank()) {
            Surface(
                color = VoidColor.Void800,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("YOUR COMMAND", color = VoidColor.Violet, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(lastCommand, color = VoidColor.TextPrimary)
                    Spacer(Modifier.height(16.dp))
                    Text("JARVIS STATUS", color = VoidColor.Violet, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    val status = when (val state = agentState) {
                        is AgentState.Idle -> "Ready"
                        is AgentState.Running -> state.step
                        is AgentState.Done -> state.result
                        is AgentState.Error -> "Error: ${state.message}"
                    }
                    Text(status, color = if (agentState is AgentState.Error) VoidColor.Red else VoidColor.TextSecondary)
                }
            }
        } else {
            Text(
                "Try: “Open YouTube” or “Open WhatsApp”.",
                color = VoidColor.TextSecondary
            )
        }

        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = command,
            onValueChange = { command = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isRunning,
            placeholder = { Text("Type a command…") },
            minLines = 2,
            maxLines = 4
        )
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    voiceManager.setVoiceEnabled(true)
                    voiceManager.startListening()
                    voiceMessage = "Listening…"
                } else {
                    microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            enabled = !isRunning && voiceState !is VoiceManager.VoiceState.Recording,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Mic, contentDescription = "Speak command")
            Spacer(Modifier.width(8.dp))
            Text(if (voiceState is VoiceManager.VoiceState.Recording) "Listening…" else "Speak command")
        }
        OutlinedButton(
            onClick = {
                if (wakeWordEnabled) {
                    context.stopService(Intent(context, WakeWordService::class.java))
                    context.getSharedPreferences("wake_word_settings", 0).edit().putBoolean("enabled", false).apply()
                    wakeWordEnabled = false
                    voiceMessage = "Offline Jarvis voice stopped."
                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    context.getSharedPreferences("wake_word_settings", 0).edit().putBoolean("enabled", true).apply()
                    ContextCompat.startForegroundService(context, Intent(context, WakeWordService::class.java))
                    wakeWordEnabled = true
                    voiceMessage = "Starting offline Jarvis voice…"
                } else {
                    wakeWordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (wakeWordEnabled) "Disable offline ‘Jarvis’ voice" else "Enable offline ‘Jarvis’ wake word") }
        Text("The first activation downloads a free English speech model (about 36 MB). After that, both “Jarvis” detection and spoken commands run locally without internet.", color = VoidColor.TextDisabled, style = MaterialTheme.typography.bodySmall)
        if (voiceMessage.isNotBlank()) {
            Text(voiceMessage, color = VoidColor.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val text = command.trim()
                if (text.isNotEmpty()) {
                    lastCommand = text
                    command = ""
                    voiceMessage = ""
                    agentCore.executeTask(text)
                }
            },
            enabled = command.isNotBlank() && !isRunning,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isRunning) "Working…" else "Send command")
        }

        Spacer(Modifier.height(20.dp))
        Divider(color = VoidColor.Void800)
        Spacer(Modifier.height(14.dp))
        Text("DIAGNOSTIC CONNECTION", color = VoidColor.Violet, fontWeight = FontWeight.Bold)
        Text(
            "Prepare a privacy-filtered Jarvis log bundle, review it, then share it with ChatGPT. I can analyze the real runtime logs and diagnosis report from that bundle.",
            color = VoidColor.TextSecondary
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { supportBundle = DiagnosticLogger.buildSupportBundle(context) },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Prepare diagnostic bundle") }
        Spacer(Modifier.height(8.dp))
        Spacer(Modifier.height(28.dp))
        Divider(color = VoidColor.Void800)
        Spacer(Modifier.height(16.dp))
        Text("SELF-CODE WORKSPACE", color = VoidColor.Violet, fontWeight = FontWeight.Bold)
        Text(
            "Give Jarvis a source file and describe its bug. It will create a reviewable replacement proposal, not modify the installed app.",
            color = VoidColor.TextSecondary
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = sourcePath,
            onValueChange = { sourcePath = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Source file path") },
            singleLine = true
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                scope.launch {
                    agentCore.importGitHubSource(sourcePath.trim()).onSuccess { imported ->
                        sourceCode = imported
                    }
                }
            },
            enabled = sourcePath.isNotBlank() && !selfCodeStatus.contains("Fetching"),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Fetch source from GitHub (read-only)") }
        Text(
            "Imports allowlisted source files from the public jarvis-repair branch. This does not grant GitHub write access.",
            color = VoidColor.TextDisabled,
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = issueDescription,
            onValueChange = { issueDescription = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Describe the error") },
            minLines = 2,
            maxLines = 4
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = sourceCode,
            onValueChange = { sourceCode = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Paste current source code") },
            minLines = 5,
            maxLines = 10
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { agentCore.proposeCodeFix(sourcePath.trim(), sourceCode, issueDescription.trim()) },
            enabled = sourcePath.isNotBlank() && sourceCode.isNotBlank() &&
                issueDescription.isNotBlank() && !selfCodeStatus.contains("Analyzing"),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Generate code-fix proposal") }
        Spacer(Modifier.height(8.dp))
        Text(selfCodeStatus, color = VoidColor.TextSecondary)
        selfCodeProposal?.let { proposal ->
            Spacer(Modifier.height(12.dp))
            Surface(
                color = VoidColor.Void800,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("PROPOSAL REVIEW", color = VoidColor.Violet, fontWeight = FontWeight.Bold)
                    Text("File: ${proposal.relativePath}", color = VoidColor.TextPrimary)
                    Text("SHA-256: ${proposal.sha256}", color = VoidColor.TextDisabled)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = proposal.content,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Proposed replacement (read-only)") },
                        minLines = 6,
                        maxLines = 12
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Approval exports this file to Jarvis's private workspace only. It does not apply or run the code.",
                        color = VoidColor.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            agentCore.approveSelfCodeProposal(proposal.id).onSuccess {
                                sourceCode = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Approve & export privately") }
                    TextButton(
                        onClick = { agentCore.rejectSelfCodeProposal(proposal.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Reject proposal") }
                }
            }
        }
    }

    pendingActionApproval?.let { approval ->
        AlertDialog(
            onDismissRequest = { agentCore.resolveActionApproval(false) },
            title = { Text("Jarvis needs your approval") },
            text = {
                Column {
                    Text("This action may send or change information in another app.")
                    Spacer(Modifier.height(8.dp))
                    Text(approval.description)
                    Spacer(Modifier.height(8.dp))
                    Text("If you did not request this exact action, cancel it.")
                }
            },
            confirmButton = {
                TextButton(onClick = { agentCore.resolveActionApproval(true) }) {
                    Text("Approve this action")
                }
            },
            dismissButton = {
                TextButton(onClick = { agentCore.resolveActionApproval(false) }) {
                    Text("Cancel")
                }
            }
        )
    }

    supportBundle?.let { bundle ->
        AlertDialog(
            onDismissRequest = { supportBundle = null },
            title = { Text("Review Jarvis diagnostics") },
            text = {
                Column(Modifier.heightIn(max = 420.dp)) {
                    Text(
                        "This bundle excludes visible screen dumps and masks common credentials, emails, and phone numbers. Review it before sharing.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.foundation.text.BasicTextField(
                        value = bundle.take(7000),
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "OpenJarvis diagnostic bundle")
                        putExtra(Intent.EXTRA_TEXT, bundle)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Share diagnostics with…"))
                    supportBundle = null
                }) { Text("Share bundle") }
            },
            dismissButton = {
                TextButton(onClick = { supportBundle = null }) { Text("Cancel") }
            }
        )
    }
}
