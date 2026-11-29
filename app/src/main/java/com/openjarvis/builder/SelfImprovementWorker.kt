package com.openjarvis.builder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.openjarvis.diagnostics.DiagnosticLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Periodic on-device health inventory. It does not modify executable code,
 * request accessibility content, or run generated proposals.
 */
class SelfImprovementWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            DiagnosticLogger.initialize(applicationContext)
            val workspace = SelfCodeWorkspace(applicationContext).status()
            val report = File(applicationContext.filesDir, "continuous-improvement-status.txt")
            report.writeText(
                buildString {
                    appendLine("timestamp=${System.currentTimeMillis()}")
                    appendLine("workerRunAttempt=$runAttemptCount")
                    appendLine("proposalCount=${workspace.proposalCount}")
                    appendLine("backupCount=${workspace.backupCount}")
                    appendLine("mode=health-inventory-only")
                    appendLine("note=Cloud CI performs repository tests; no source changes are applied on device.")
                }
            )
            DiagnosticLogger.info(
                applicationContext,
                "CONTINUOUS_IMPROVEMENT heartbeat proposals=${workspace.proposalCount} backups=${workspace.backupCount}"
            )
            Result.success()
        } catch (error: Exception) {
            DiagnosticLogger.error(
                applicationContext,
                "CONTINUOUS_IMPROVEMENT failed: ${error.javaClass.simpleName}"
            )
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val MAX_RETRIES = 3
    }
}
