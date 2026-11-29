package com.openjarvis

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.openjarvis.diagnostics.DiagnosticLogger
import com.openjarvis.ui.MainActivity
import com.openjarvis.voice.WakeWordParser
import com.openjarvis.intelligence.TaskRouter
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


    @Test
    fun handsFreeWakeWordParserRecognizesWakeWordAndInlineCommands() {
        val wakeOnly = WakeWordParser.parse("Jarvis")
        assertNotNull("Bare Jarvis wake word must be recognized", wakeOnly)
        assertTrue("Bare wake word must request follow-up capture", wakeOnly!!.command.isEmpty())

        val inline = WakeWordParser.parse("Jarvis, open YouTube")
        assertNotNull("Wake word followed by command must be recognized", inline)
        assertTrue("Inline command must be preserved", inline!!.command.equals("open YouTube", ignoreCase = true))

        val heyJarvis = WakeWordParser.parse("Hey Jarvis, what time is it?")
        assertNotNull("Hey Jarvis variant must be recognized", heyJarvis)
        assertTrue("Punctuation and command text must be normalized", heyJarvis!!.command == "what time is it?")

        assertTrue("Unrelated speech must not trigger Jarvis", WakeWordParser.parse("open YouTube") == null)
    }

    @Test
    fun taskRouterClassifiesCommonCommandsIntoExpectedCapabilities() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val router = TaskRouter(context)

        assertTrue(
            "Navigation request must route to navigation capability",
            router.detectNeededCapabilities("navigate to the airport").any { it.name == "NAVIGATION" }
        )
        assertTrue(
            "WhatsApp request must route to messaging capability",
            router.detectNeededCapabilities("send a WhatsApp message").any { it.name == "MESSAGING" }
        )
        assertTrue(
            "Music request must route to media playback capability",
            router.detectNeededCapabilities("play music").any { it.name == "MEDIA_PLAY" }
        )
        assertTrue(
            "Web request must route to browser capability",
            router.detectNeededCapabilities("browse the internet").any { it.name == "WEB_BROWSE" }
        )
        assertTrue(
            "Maps navigation must select utilities category",
            router.detectTargetCategory("navigate using maps") == "UTILITIES"
        )
        assertTrue(
            "WhatsApp messaging must select communication category",
            router.detectTargetCategory("send a WhatsApp message") == "COMMUNICATION"
        )

        // Broader command matrix: validate intent classification without launching apps,
        // sending messages, spending money, or changing device settings.
        val cases = listOf(
            "search for Kotlin tutorials" to "SEARCH",
            "read a PDF file" to "FILE_READ",
            "save a note for tomorrow" to "FILE_WRITE",
            "send an email to my professor" to "EMAIL",
            "schedule a calendar event" to "CALENDAR",
            "translate hello into Telugu" to "TRANSLATE",
            "take a photo with the camera" to "IMAGE_CAPTURE",
            "pay my electricity bill" to "PAYMENT",
            "reason through this problem" to "AI_REASONING"
        )
        cases.forEach { (command, expected) ->
            assertTrue(
                "Command '$command' must classify as $expected",
                router.detectNeededCapabilities(command).any { it.name == expected }
            )
        }

        assertTrue(
            "Browser search must select browser category",
            router.detectTargetCategory("search for Kotlin tutorials") == "BROWSER"
        )
        assertTrue(
            "Email request must select email category",
            router.detectTargetCategory("send an email") == "EMAIL"
        )
        assertTrue(
            "Calendar request must select calendar category",
            router.detectTargetCategory("schedule a meeting") == "CALENDAR"
        )
        assertTrue(
            "Note request must select notes category",
            router.detectTargetCategory("save a note") == "NOTES"
        )
    }

}
