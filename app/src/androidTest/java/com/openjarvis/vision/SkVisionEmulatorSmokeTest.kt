package com.openjarvis.vision

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
    fun vrWorkspaceLoadsAndSensorDiagnosticsReachWebView() = withWorkspace { page ->
        assertTrue("Core workspace controls must be present", waitForJavascript(page, """
            document.body.innerText.includes('Phone VR workspace') &&
            document.body.innerText.includes('Show virtual keyboard') &&
            document.getElementById('calPanel') !== null
        """.trimIndent(), 10))

        assertTrue(
            "Android must publish sensor status instead of leaving the startup message",
            waitForJavascript(page, """
                document.getElementById('statusL').innerText !== 'Starting sensors…'
            """.trimIndent(), 12)
        )

        assertEquals("true", awaitJavascript(page, """
            window.skSetPose(30, 10, 0);
            document.querySelector('.gaze-reticle.left').style.left !== ''
        """.trimIndent()))
    }

    @Test
    fun headsetCalibrationUpdatesBothEyesAndPersists() = withWorkspace { page ->
        assertEquals("true", awaitJavascript(page, """
            const slider = document.getElementById('ipd');
            slider.value = '20';
            slider.dispatchEvent(new Event('input', {bubbles:true}));
            const saved = JSON.parse(localStorage.getItem('skVisionCalibration'));
            saved.ipd === 20 &&
            document.querySelectorAll('.eye')[0].style.getPropertyValue('--cal-x') === '-10px' &&
            document.querySelectorAll('.eye')[1].style.getPropertyValue('--cal-x') === '10px'
        """.trimIndent()))
    }

    @Test
    fun virtualKeyboardTypesIntoFocusedFieldAndMirrorsVisibility() = withWorkspace { page ->
        assertEquals("true", awaitJavascript(page, """
            // Keep the automatic gaze dwell loop from activating controls while
            // this test drives the same UI deterministically through JavaScript.
            clearInterval(window.skGazeInterval);
            document.querySelectorAll('.vr-keyboard').forEach(el => el.classList.remove('visible'));
            const field = document.getElementById('commandL');
            field.focus();
            setVrKeyboardTarget(field);
            toggleVrKeyboard();
            const bothEyesVisible = document.querySelectorAll('.vr-keyboard.visible').length === 2;
            handleVrKey('h');
            handleVrKey('i');
            bothEyesVisible && field.value === 'hi'
        """.trimIndent()))
    }

    @Test
    fun quickNotesSaveAndMirrorAcrossBothEyes() = withWorkspace { page ->
        assertEquals("true", awaitJavascript(page, """
            document.getElementById('notesL').value = 'emulator regression note';
            saveNotes();
            localStorage.getItem('skVisionNotes') === 'emulator regression note' &&
            document.getElementById('notesR').value === 'emulator regression note'
        """.trimIndent()))
    }

    @Test
    fun cameraDoesNotStartWithoutExplicitUserAction() = withWorkspace { page ->
        assertEquals("true", awaitJavascript(page, """
            document.getElementById('camera').srcObject === null &&
            document.getElementById('camera').style.opacity === '0' &&
            document.getElementById('camHint').innerText.includes('off')
        """.trimIndent()))
    }

    private inline fun withWorkspace(block: (WebView) -> Unit) {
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
            assertTrue(
                "SK Vision JavaScript did not become ready; diagnostics=" + awaitJavascript(
                    page,
                    """JSON.stringify({
                        readyState: document.readyState,
                        pose: typeof window.skSetPose,
                        sensorStatus: typeof window.skSensorStatus,
                        title: document.title
                    })"""
                ),
                waitForJavascript(page, """
                    document.readyState === 'complete' &&
                    typeof window.skSetPose === 'function' &&
                    typeof window.skSensorStatus === 'function'
                """.trimIndent(), 30)
            )
            block(page)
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
