package com.openjarvis.vision

import android.app.Activity
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.junit.Assert.assertEquals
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
    fun originalSkVisionSceneLoadsWithImmersiveStartup() = withWorkspace { page ->
        assertEquals("\"SK Vision\"", awaitJavascript(page, "document.title"))
        assertEquals("true", awaitJavascript(page, """
            document.getElementById('cam') instanceof HTMLVideoElement &&
            ['env','gl','fx','hands'].every(id => document.getElementById(id) instanceof HTMLCanvasElement) &&
            document.getElementById('world') !== null &&
            document.getElementById('menu') !== null &&
            document.getElementById('start').hidden === true &&
            document.getElementById('cam').hasAttribute('autoplay') &&
            Array.from(document.scripts).some(s => s.type === 'module' && s.textContent.includes('startExperience();'))
        """.trimIndent()))
    }

    @Test
    fun nativeHeadPoseAndSensorStatusBridgesAreExposed() = withWorkspace { page ->
        assertEquals("true", awaitJavascript(page, """
            typeof window.skSetPose === 'function' &&
            typeof window.skSensorStatus === 'function' &&
            (window.skSetPose(30, 10, 0), window.skSensorStatus('Emulator sensor test'), true) &&
            document.getElementById('chipT').dataset.androidSensorStatus === 'Emulator sensor test'
        """.trimIndent()))
    }

    @Test
    fun touchControlsRespondToPointerAndClickEvents() = withWorkspace { page ->
        assertEquals("true", awaitJavascript(page, """
            const menu = document.getElementById('menu');
            const button = document.getElementById('menuBtn');
            if (!menu || !button) false;
            else {
                button.dispatchEvent(new PointerEvent('pointerdown', {bubbles:true, pointerType:'touch'}));
                button.dispatchEvent(new PointerEvent('pointerup', {bubbles:true, pointerType:'touch'}));
                button.click();
                const opened = !menu.hidden;
                button.click();
                opened && menu.hidden
            }
        """.trimIndent()))
    }

    private inline fun withWorkspace(block: (WebView) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val intent = Intent().setClassName(
            "com.openjarvis",
            "com.openjarvis.vision.PhoneVrActivity"
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // The immersive renderer continuously posts frames, so startActivitySync's
        // wait-for-idle can hang. Launch on the main thread and observe lifecycle state.
        val context = instrumentation.targetContext
        instrumentation.runOnMainSync { context.startActivity(intent) }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        var launchedActivity: Activity? = null
        while (System.nanoTime() < deadline && launchedActivity == null) {
            instrumentation.runOnMainSync {
                launchedActivity = ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED)
                    .filterIsInstance<PhoneVrActivity>()
                    .firstOrNull()
            }
            if (launchedActivity == null) Thread.sleep(100)
        }
        assertNotNull("PhoneVrActivity did not reach RESUMED lifecycle state", launchedActivity)
        val activeActivity = requireNotNull(launchedActivity)
        try {
            val page = findWebView(activeActivity.window.decorView)
            assertNotNull("SK Vision must create its WebView", page)
            val webView = requireNotNull(page)
            assertTrue(
                "Original SK Vision module did not become ready; diagnostics=" + awaitJavascript(
                    webView,
                    """JSON.stringify({readyState:document.readyState,title:document.title,pose:typeof window.skSetPose,sensor:typeof window.skSensorStatus})"""
                ),
                waitForJavascript(webView, """
                    document.readyState === 'complete' &&
                    document.title === 'SK Vision' &&
                    typeof window.skSetPose === 'function' &&
                    typeof window.skSensorStatus === 'function'
                """.trimIndent(), 30)
            )
            block(webView)
        } finally {
            instrumentation.runOnMainSync { activeActivity.finish() }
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
        assertTrue("JavaScript evaluation timed out", latch.await(timeoutSeconds, TimeUnit.SECONDS))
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
