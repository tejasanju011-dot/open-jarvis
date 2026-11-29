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

    private fun shellWithExitCode(command: String): String =
        shell("$command 2>&1; rc=\$?; echo __EXIT_CODE=\$rc")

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

        // Write for the emulator's primary Android user and capture command output + exit status.
        val putResult = shellWithExitCode(
            "settings --user 0 put secure enabled_accessibility_services '$componentId'"
        )
        val flagResult = shellWithExitCode(
            "settings --user 0 put secure accessibility_enabled 1"
        )
        val enabledList = shell("settings --user 0 get secure enabled_accessibility_services").trim()
        val enabledFlag = shell("settings --user 0 get secure accessibility_enabled").trim()
        val resolvedService = shell(
            "cmd package resolve-service --brief -a android.accessibilityservice.AccessibilityService " +
                "-p '${context.packageName}'"
        )
        Log.i("JarvisTestLab", "Enabled component ID: $componentId")
        Log.i("JarvisTestLab", "Write enabled_accessibility_services: $putResult")
        Log.i("JarvisTestLab", "Write accessibility_enabled: $flagResult")
        Log.i("JarvisTestLab", "Readback enabled services: $enabledList")
        Log.i("JarvisTestLab", "Readback accessibility enabled: $enabledFlag")
        Log.i("JarvisTestLab", "PackageManager service resolution: $resolvedService")
        assertTrue(
            "Android did not persist Jarvis in enabled_accessibility_services. " +
                "Write result='$putResult', accessibility_enabled write='$flagResult', " +
                "readback='$enabledList', flag='$enabledFlag', resolved service='$resolvedService'",
            enabledList.split(':').map { it.trim() }.contains(componentId) && enabledFlag == "1"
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
