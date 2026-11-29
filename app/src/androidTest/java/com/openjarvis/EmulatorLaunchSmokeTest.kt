package com.openjarvis

import android.accessibilityservice.AccessibilityServiceInfo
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
    fun jarvisAccessibilityServiceBindsAndSettingsCanBeOpened() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val component = ComponentName(
            context.packageName,
            "com.openjarvis.accessibility.JarvisAccessibilityService"
        )
        val componentId = component.flattenToShortString()
        val manager = context.getSystemService(AccessibilityManager::class.java)

        val installed = manager.installedAccessibilityServiceList
        val declared = installed.firstOrNull {
            ComponentName.unflattenFromString(it.id) == component
        }
        android.util.Log.i(
            "JarvisTestLab",
            "Expected component=$componentId; installed=${installed.joinToString { it.id }}"
        )
        assertNotNull(
            "Android PackageManager does not expose Jarvis as an accessibility service. " +
                "Check manifest intent filter and XML metadata.",
            declared
        )

        // Installing the instrumentation APK can reset the emulator's global
        // accessibility master switch. Re-enable it after test APK installation,
        // while keeping the app's accessibility service protected by BIND permission.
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
            "ADB setup did not persist Jarvis. enabled_accessibility_services='$enabledList', " +
                "accessibility_enabled='$accessibilityEnabled'",
            enabledList.split(':').any {
                ComponentName.unflattenFromString(it.trim()) == component
            } && accessibilityEnabled == 1
        )

        // AccessibilityManager's enabled-list API can lag or omit a service even after
        // Android has bound it. Verify the system-server binding state directly instead.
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
        android.util.Log.i(
            "JarvisTestLab",
            "Accessibility system binding state: " +
                accessibilityState.lines().filter {
                    it.contains("Bound services:") || it.contains("Binding services:") ||
                        it.contains("Crashed services:")
                }.joinToString(" | ")
        )
        val boundServices = accessibilityState.substringAfter("Bound services:", "")
            .substringBefore("Binding services:")
        assertTrue(
            "Android saved Jarvis in secure settings, but dumpsys accessibility did not show " +
                "it as bound. System state: " + accessibilityState.take(12000),
            boundServices.contains(componentId) ||
                boundServices.contains(component.flattenToString())
        )

        // Instrumentation runs in com.openjarvis.test, not in the app process. Therefore it must
        // not read JarvisAccessibilityService.instance or invoke app-process singleton methods.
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
            "Android Settings did not become the foreground accessibility window; " +
                "foregroundPackage='$foregroundPackage'",
            foregroundPackage == "com.android.settings"
        )
    }
}
