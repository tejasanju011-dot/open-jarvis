package com.openjarvis

import android.app.Application
import com.openjarvis.builder.ContinuousImprovementScheduler
import com.openjarvis.diagnostics.DiagnosticLogger

class OpenJarvisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.initialize(applicationContext)
        ContinuousImprovementScheduler.schedule(applicationContext)
        DiagnosticLogger.info(applicationContext, "Continuous improvement schedule registered")
    }
}
