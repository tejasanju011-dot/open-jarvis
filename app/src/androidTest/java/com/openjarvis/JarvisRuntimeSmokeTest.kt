package com.openjarvis

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.openjarvis.diagnostics.DiagnosticLogger
import com.openjarvis.ui.MainActivity
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JarvisRuntimeSmokeTest {

    @Test
    fun mainActivityCreatesAndReachesResumedState() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull("MainActivity must create a window", activity.window)
                assertNotNull("MainActivity must create a content view", activity.window.decorView)
                assertTrue("MainActivity must be attached to the application", activity.isFinishing.not())
            }
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
    }

    @Test
    fun diagnosticLoggerBuildsSupportBundleWithoutCrashing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        DiagnosticLogger.initialize(context)
        DiagnosticLogger.info(context, "TEST_LAB runtime smoke diagnostic marker")
        val bundle = DiagnosticLogger.buildSupportBundle(context)

        assertTrue("Support bundle must identify OpenJarvis", bundle.contains("OPENJARVIS SUPPORT BUNDLE"))
        assertTrue("Support bundle must include runtime platform details", bundle.contains("Android:"))
        assertNotNull("Diagnostic bundle must be readable", bundle)
    }
}
