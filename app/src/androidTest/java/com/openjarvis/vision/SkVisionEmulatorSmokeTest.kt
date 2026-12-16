package com.openjarvis.vision

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class SkVisionEmulatorSmokeTest {

    @Test
    fun vrWorkspaceLoadsAndSensorDiagnosticsReachWebView() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent().setClassName(
            "com.openjarvis",
            "com.openjarvis.vision.PhoneVrActivity"
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        val activity = instrumentation.startActivitySync(intent)
        try {
            val webView = findWebView(activity.window.decorView)
            assertNotNull("SK Vision must create its WebView", webView)
            val page = requireNotNull(webView)

            // WebView loading is asynchronous; poll readiness rather than evaluating once
            // immediately after Activity startup.
            val pageReady = waitForJavascript(page, """
                document.readyState === 'complete' &&
                typeof window.skSetPose === 'function' &&
                typeof window.skSensorStatus === 'function'
            """.trimIndent(), timeoutSeconds = 30)
            assertTrue(
                "SK Vision JavaScript readiness failed; diagnostics=" + awaitJavascript(
                    page,
                    """JSON.stringify({
                        readyState: document.readyState,
                        pose: typeof window.skSetPose,
                        sensorStatus: typeof window.skSensorStatus,
                        bodyText: (document.body && document.body.innerText || '').slice(0, 1200)
                    })"""
                ) + "; title=" + awaitJavascript(page, "document.title"),
                pageReady
            )

            val workspaceReady = waitForJavascript(page, """
                document.body.innerText.includes('Phone VR workspace') &&
                document.body.innerText.includes('Show virtual keyboard')
            """.trimIndent(), timeoutSeconds = 10)
            assertTrue("Core VR workspace controls must be present", workspaceReady)

            val diagnosticUpdated = waitForJavascript(page, """
                document.getElementById('statusL').innerText !== 'Starting sensors…'
            """.trimIndent(), timeoutSeconds = 12)
            assertTrue(
                "Android must publish a sensor status instead of leaving the stale startup message",
                diagnosticUpdated
            )

            val poseMovesReticle = awaitJavascript(page, """
                window.skSetPose(30, 10, 0);
                document.querySelector('.gaze-reticle.left').style.left !== ''
            """.trimIndent())
            assertTrue("Pose bridge must update the gaze reticle", poseMovesReticle == "true")

            instrumentation.uiAutomation
                .executeShellCommand("screencap -p /sdcard/sk-vision-emulator.png")
                .close()
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    private fun findWebView(view: View): WebView? {
        if (view is WebView) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findWebView(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun awaitJavascript(
        webView: WebView,
        expression: String,
        timeoutSeconds: Long = 8
    ): String? {
        val result = AtomicReference<String?>()
        val latch = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            webView.evaluateJavascript(expression) {
                result.set(it)
                latch.countDown()
            }
        }
        latch.await(timeoutSeconds, TimeUnit.SECONDS)
        return result.get()
    }

    private fun waitForJavascript(
        webView: WebView,
        expression: String,
        timeoutSeconds: Long
    ): Boolean {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds)
        while (System.nanoTime() < deadline) {
            if (awaitJavascript(webView, expression, 2) == "true") return true
            Thread.sleep(250)
        }
        return false
    }
}
