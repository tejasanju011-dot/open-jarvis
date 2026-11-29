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

    @Test
    fun diagnosticBundleRedactsSecretsAndPersonalData() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        DiagnosticLogger.initialize(context)
        DiagnosticLogger.info(
            context,
            "TEST_LAB privacy marker api_key=JARVIS_TEST_SECRET_987 authorization=Bearer JARVIS_BEARER_SECRET_654 email=jarvis-test@example.com phone=9876543210"
        )
        DiagnosticLogger.info(context, "visibleText=PRIVATE_SCREEN_TEXT_123")

        val bundle = DiagnosticLogger.buildSupportBundle(context)

        assertTrue("Support bundle must retain a redaction marker", bundle.contains("[REDACTED]"))
        assertTrue("Support bundle must redact email addresses", bundle.contains("[EMAIL]"))
        assertTrue("Support bundle must redact phone numbers", bundle.contains("[PHONE]"))
        assertTrue("Support bundle must exclude screen text dumps", !bundle.contains("PRIVATE_SCREEN_TEXT_123"))
        assertTrue("Support bundle must not expose API key values", !bundle.contains("JARVIS_TEST_SECRET_987"))
        assertTrue("Support bundle must not expose bearer values", !bundle.contains("JARVIS_BEARER_SECRET_654"))
    }

    @Test
    fun wakeWordServiceDeclaresMicrophoneForegroundRequirements() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_SERVICES or
                android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val wakeWordService = packageInfo.services?.firstOrNull {
            it.name == "com.openjarvis.voice.WakeWordService"
        }
        assertNotNull("WakeWordService must be registered in AndroidManifest", wakeWordService)
        assertTrue(
            "WakeWordService must be non-exported",
            wakeWordService!!.exported.not()
        )
        assertTrue(
            "WakeWordService must declare microphone foreground-service type",
            wakeWordService.foregroundServiceType and
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE != 0
        )
        val permissions = packageInfo.requestedPermissions.orEmpty().toSet()
        assertTrue("App must declare RECORD_AUDIO", permissions.contains(android.Manifest.permission.RECORD_AUDIO))
        assertTrue(
            "App must declare FOREGROUND_SERVICE_MICROPHONE",
            permissions.contains("android.permission.FOREGROUND_SERVICE_MICROPHONE")
        )
    }

}
