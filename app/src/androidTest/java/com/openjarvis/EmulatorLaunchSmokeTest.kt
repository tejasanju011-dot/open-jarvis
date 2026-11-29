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

        // Workflow setup enables the service with ADB before instrumentation starts.
        // This test only verifies the state and does not attempt privileged secure-setting writes.
        val enabledList = android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ).orEmpty()
        val accessibilityEnabled = android.provider.Settings.Secure.getInt(
            context.contentResolver,
            android.provider.Settings.Secure.ACCESSIBILITY_ENABLED,
            0
        )
        val managerEnabled = manager.getEnabledAccessibilityServiceList(
            AccessibilityServiceInfo.FEEDBACK_ALL_MASK
        ).any { it.id == componentId }
        Log.i("JarvisTestLab", "Enabled component ID: $componentId")
        Log.i("JarvisTestLab", "Enabled services setting: $enabledList")
        Log.i("JarvisTestLab", "Accessibility enabled flag: $accessibilityEnabled")
        Log.i("JarvisTestLab", "AccessibilityManager reports service enabled: $managerEnabled")
        assertTrue(
            "ADB setup did not enable Jarvis. enabled_accessibility_services='$enabledList', " +
                "accessibility_enabled='$accessibilityEnabled', managerEnabled='$managerEnabled'",
            enabledList.split(':').map { it.trim() }.contains(componentId) &&
                accessibilityEnabled == 1 && managerEnabled
        )

        val serviceDeadline = System.currentTimeMillis() + 20000L
        var service: JarvisAccessibilityService? = null
        while (System.currentTimeMillis() < serviceDeadline) {
            service = JarvisAccessibilityService.instance
            if (service != null) break
            Thread.sleep(250)
        }

        if (service == null) {
            Log.e("JarvisTestLab", "Accessibility service did not bind; inspect workflow-captured dumpsys accessibility and logcat.")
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
