package com.openjarvis

import android.app.Application
import com.openjarvis.builder.ContinuousImprovementScheduler
import com.openjarvis.diagnostics.DiagnosticLogger
import com.openjarvis.agent.AgentCore

class OpenJarvisApplication : Application() {
    /** One shared agent instance for Routine Mode and Vision Mode. */
    val agentCore: AgentCore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { AgentCore(applicationContext) }

    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.initialize(applicationContext)
        ContinuousImprovementScheduler.schedule(applicationContext)
        DiagnosticLogger.info(applicationContext, "Continuous improvement schedule registered")
    }
}
