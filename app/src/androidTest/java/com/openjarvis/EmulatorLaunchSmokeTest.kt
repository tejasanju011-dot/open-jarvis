package com.openjarvis

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.view.accessibility.AccessibilityManager
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.openjarvis.accessibility.JarvisAccessibilityService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.FileInputStream

@RunWith(AndroidJUnit4::class)
class EmulatorLaunchSmokeTest {

    private fun shell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation()
            .uiAutomation.executeShellCommand(command)
        return FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() }
    }

    @Test
    fun jarvisAccessibilityServiceLaunchesAppAndVerifiesForeground() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val component = ComponentName(
            context.packageName,
            "com.openjarvis.accessibility.JarvisAccessibilityService"
        )
        // AccessibilityManager reports service IDs with the package-relative short class name
        // (for example com.openjarvis/.accessibility.JarvisAccessibilityService).
        val componentId = component.flattenToShortString()
        val manager = context.getSystemService(AccessibilityManager::class.java)

        // First prove Android PackageManager exposes the service as an accessibility service.
        val installed = manager.installedAccessibilityServiceList
        val declared = installed.firstOrNull { it.id == componentId }
        Log.i("JarvisTestLab", "Expected accessibility component: $componentId")
        Log.i("JarvisTestLab", "Installed accessibility services: ${installed.joinToString { it.id }}")
        assertNotNull(
            "Android does not list Jarvis as an installed accessibility service. " +
                "Check manifest service declaration, intent filter and metadata.",
            declared
        )

        // Enable the exact flattened component in the disposable emulator.
        val enableResult = shell(
            "settings put secure enabled_accessibility_services '$componentId'; " +
                "settings put secure accessibility_enabled 1; " +
                "settings get secure enabled_accessibility_services"
        ).trim()
        val enabledList = shell("settings get secure enabled_accessibility_services").trim()
        val enabledFlag = shell("settings get secure accessibility_enabled").trim()
        Log.i("JarvisTestLab", "Enable command output: $enableResult")
        Log.i("JarvisTestLab", "Enabled services setting: $enabledList")
        Log.i("JarvisTestLab", "Accessibility enabled setting: $enabledFlag")
        assertTrue(
            "Android did not persist Jarvis in enabled_accessibility_services. " +
                "Readback='$enabledList', accessibility_enabled='$enabledFlag'",
            enabledList.split(':').contains(componentId) && enabledFlag == "1"
        )

        val serviceDeadline = System.currentTimeMillis() + 20000L
        var service: JarvisAccessibilityService? = null
        while (System.currentTimeMillis() < serviceDeadline) {
            service = JarvisAccessibilityService.instance
            if (service != null) break
            Thread.sleep(250)
        }

        if (service == null) {
            val accessibilityDump = shell("dumpsys accessibility")
            Log.e("JarvisTestLab", "Accessibility service did not bind. dumpsys accessibility:\\n$accessibilityDump")
            Log.e("JarvisTestLab", "Service metadata: ${declared!!.resolveInfo.serviceInfo}")
        }
        assertNotNull(
            "Jarvis was declared and enabled, but Android did not bind it. " +
                "See JarvisTestLab dumpsys accessibility diagnostics above.",
            service
        )

        val packageName = "com.android.settings"
        assertNotNull(
            "Android Settings must be installed in the emulator",
            context.packageManager.getLaunchIntentForPackage(packageName)
        )

        assertTrue(
            "Jarvis AccessibilityService rejected the Settings launch request",
            service!!.openAppByPackage(packageName)
        )

        val foreground = runBlocking {
            service.waitForAppForeground(packageName, 10000L)
        }
        assertTrue(
            "Jarvis requested the launch but Settings never appeared in the accessibility foreground window",
            foreground
        )
    }
}
