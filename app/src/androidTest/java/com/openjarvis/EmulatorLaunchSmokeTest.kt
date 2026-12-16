package com.openjarvis

import android.content.ComponentName
import android.view.accessibility.AccessibilityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmulatorLaunchSmokeTest {

    @Test
    fun jarvisAccessibilityServiceCanBeEnabledAndSettingsCanBeOpened() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val component = ComponentName(
            context.packageName,
            "com.openjarvis.accessibility.JarvisAccessibilityService"
        )
        val componentId = component.flattenToShortString()
        val manager = context.getSystemService(AccessibilityManager::class.java)

        val declared = manager.installedAccessibilityServiceList.firstOrNull {
            ComponentName.unflattenFromString(it.id) == component
        }
        assertNotNull(
            "Android PackageManager does not expose Jarvis as an accessibility service. " +
                "Check manifest intent filter and XML metadata.",
            declared
        )

        // This is an isolated emulator test: explicitly enable the service in emulator
        // secure settings. A normal installation must still require the user's consent.
        instrumentation.uiAutomation.executeShellCommand(
            "settings --user 0 put secure enabled_accessibility_services $componentId"
        ).close()
        instrumentation.uiAutomation.executeShellCommand(
            "settings --user 0 put secure accessibility_enabled 1"
        ).close()

        val enabledList = android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val accessibilityEnabled = android.provider.Settings.Secure.getInt(
            context.contentResolver,
            android.provider.Settings.Secure.ACCESSIBILITY_ENABLED,
            0
        )
        assertTrue(
            "Emulator did not persist the explicitly enabled Jarvis service. " +
                "enabled_accessibility_services='$enabledList', " +
                "accessibility_enabled='$accessibilityEnabled'",
            enabledList.split(':').any {
                ComponentName.unflattenFromString(it.trim()) == component
            } && accessibilityEnabled == 1
        )

        fun accessibilityDump(): String {
            val descriptor = instrumentation.uiAutomation.executeShellCommand(
                "dumpsys accessibility"
            )
            return java.io.FileInputStream(descriptor.fileDescriptor)
                .bufferedReader()
                .use { it.readText() }
        }

        val bindDeadline = System.currentTimeMillis() + 30000L
        var accessibilityState = ""
        while (System.currentTimeMillis() < bindDeadline) {
            accessibilityState = accessibilityDump()
            val boundServices = accessibilityState.substringAfter("Bound services:", "")
                .substringBefore("Binding services:")
            if (boundServices.contains(componentId) ||
                boundServices.contains(component.flattenToString())
            ) break
            Thread.sleep(500)
        }
        val boundServices = accessibilityState.substringAfter("Bound services:", "")
            .substringBefore("Binding services:")
        assertTrue(
            "Jarvis was enabled in emulator settings but did not bind. " +
                accessibilityState.take(12000),
            boundServices.contains(componentId) ||
                boundServices.contains(component.flattenToString())
        )

        val launchOutput = instrumentation.uiAutomation.executeShellCommand(
            "am start -a android.settings.SETTINGS"
        ).let { descriptor ->
            java.io.FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() }
        }
        android.util.Log.i("JarvisTestLab", "Settings launch output: $launchOutput")

        val foregroundDeadline = System.currentTimeMillis() + 10000L
        var foregroundPackage: String? = null
        while (System.currentTimeMillis() < foregroundDeadline) {
            val root = instrumentation.uiAutomation.rootInActiveWindow
            foregroundPackage = root?.packageName?.toString()
            root?.recycle()
            if (foregroundPackage == "com.android.settings") break
            Thread.sleep(250)
        }
        assertTrue(
            "Android Settings did not become the foreground window; " +
                "foregroundPackage='$foregroundPackage'",
            foregroundPackage == "com.android.settings"
        )
    }
}
