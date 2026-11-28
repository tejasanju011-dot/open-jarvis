package com.openjarvis.diagnostics

import android.content.Context
import android.os.Build
import com.openjarvis.agent.GitHubSourceReader
import com.openjarvis.llm.UniversalAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Event-driven runtime health checks and bounded source-assisted diagnosis.
 * It never edits or executes source code.
 */
class LiveDiagnosisEngine(
    private val context: Context,
    private val sourceReader: GitHubSourceReader,
    private val adapter: UniversalAdapter
) {
    private val lastDiagnosisAt = AtomicLong(0L)

    data class Report(
        val summary: String,
        val sourcePath: String,
        val sourceInspection: String,
        val generatedAt: Long
    )

    fun recordHeartbeat(component: String) {
        val safeComponent = component.take(48).replace(Regex("[^A-Za-z0-9_.-]"), "_")
        DiagnosticLogger.info(context, "HEALTH heartbeat component=$safeComponent sdk=${Build.VERSION.SDK_INT}")
    }

    suspend fun diagnoseFailure(
        component: String,
        stage: String,
        errorType: String,
        errorMessage: String,
        sourcePath: String = "app/src/main/java/com/openjarvis/agent/AgentCore.kt"
    ): Report = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val previous = lastDiagnosisAt.get()
        require(now - previous >= MIN_DIAGNOSIS_INTERVAL_MS || previous == 0L) {
            "A live diagnosis was recently run. Check the existing report before retrying."
        }
        lastDiagnosisAt.set(now)

        val safeComponent = component.take(64)
        val safeStage = stage.take(96)
        val safeType = errorType.take(96)
        val safeMessage = redact(errorMessage).take(600)

        // Fetch the current branch source for inspection only. This is explicitly
        // labelled as latest branch source, not guaranteed to match installed APK.
        val sourceResult = sourceReader.fetchSource(sourcePath)
        val source = sourceResult.getOrNull()
        val sourceStatus = if (source != null) {
            "Latest GitHub branch source retrieved. It may differ from the installed APK."
        } else {
            "GitHub source unavailable: ${sourceResult.exceptionOrNull()?.message ?: "unknown error"}"
        }

        val reportText = if (source != null) {
            val prompt = """
You are a read-only Android runtime diagnostic assistant.
Analyze the supplied failure and source excerpt. Do not claim certainty without evidence.
Do not request secrets, screen contents, passwords, tokens, or personal data.
Return concise JSON with keys likely_cause, evidence, suggested_fix, confidence.
Do not generate executable code or apply changes.

COMPONENT: $safeComponent
STAGE: $safeStage
ERROR TYPE: $safeType
ERROR MESSAGE: $safeMessage
SOURCE PATH: $sourcePath
SOURCE STATUS: $sourceStatus
SOURCE:
${source.take(MAX_SOURCE_CHARS)}
""".trimIndent()
            adapter.complete(
                "You diagnose Android application failures using only supplied technical evidence. Return valid JSON only.",
                prompt
            ).getOrElse { "AI diagnosis unavailable: ${it.javaClass.simpleName}" }
        } else {
            "AI source diagnosis skipped because source could not be retrieved."
        }

        val report = Report(
            summary = reportText.take(MAX_REPORT_CHARS),
            sourcePath = sourcePath,
            sourceInspection = sourceStatus,
            generatedAt = now
        )
        persist(report, safeComponent, safeStage, safeType, safeMessage)
        DiagnosticLogger.warn(context, "Live diagnosis completed for $safeComponent at $safeStage; $sourceStatus")
        DiagnosticLogger.info(context, "LIVE_DIAGNOSIS_REPORT component=$safeComponent stage=$safeStage source=$sourcePath result=${report.summary.take(5000)}")
        report
    }

    private fun persist(
        report: Report,
        component: String,
        stage: String,
        errorType: String,
        errorMessage: String
    ) {
        runCatching {
            val file = File(context.filesDir, REPORT_FILE)
            file.writeText(
                buildString {
                    appendLine("timestamp=${report.generatedAt}")
                    appendLine("component=$component")
                    appendLine("stage=$stage")
                    appendLine("errorType=$errorType")
                    appendLine("errorMessage=$errorMessage")
                    appendLine("sourcePath=${report.sourcePath}")
                    appendLine("sourceInspection=${report.sourceInspection}")
                    appendLine("diagnosis=${report.summary}")
                    appendLine("---")
                }.takeLast(MAX_REPORT_CHARS)
            )
        }
    }

    private fun redact(value: String): String =
        value.replace(
            Regex("(?i)(api[_ -]?key|authorization|bearer|token|password)\\s*[:=]?\\s*[^\\s,;]+"),
            "$1=[REDACTED]"
        )

    companion object {
        private const val REPORT_FILE = "openjarvis-live-diagnosis.txt"
        private const val MIN_DIAGNOSIS_INTERVAL_MS = 30_000L
        private const val MAX_SOURCE_CHARS = 16_000
        private const val MAX_REPORT_CHARS = 12_000
    }
}
