package com.openjarvis

import android.content.ComponentName
import android.content.Intent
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
    fun jarvisAccessibilityServiceIsDeclaredAndSettingsCanBeOpened() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val component = ComponentName(
            context.packageName,
            "com.openjarvis.accessibility.JarvisAccessibilityService"
        )
        val manager = context.getSystemService(AccessibilityManager::class.java)

        // Verify Android discovers the protected service from the installed manifest.
        // Enabling an accessibility service is an explicit user-consent action; an
        // instrumentation test must not bypass or simulate that consent.
        val declared = manager.installedAccessibilityServiceList.firstOrNull {
            ComponentName.unflattenFromString(it.id) == component
        }
        assertNotNull(
            "Android PackageManager does not expose Jarvis as an accessibility service. " +
                "Check the manifest intent filter and XML metadata.",
            declared
        )

        val settingsIntent = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(settingsIntent)

        val deadline = System.currentTimeMillis() + 10000L
        var foregroundPackage: String? = null
        while (System.currentTimeMillis() < deadline) {
            val root = instrumentation.uiAutomation.rootInActiveWindow
            foregroundPackage = root?.packageName?.toString()
            root?.recycle()
            if (foregroundPackage == "com.android.settings") break
            Thread.sleep(250)
        }
        assertTrue(
            "Android Accessibility Settings did not become the foreground window; " +
                "foregroundPackage='$foregroundPackage'",
            foregroundPackage == "com.android.settings"
        )
    }
}
