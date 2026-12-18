package com.openjarvis.vision

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.webkit.WebViewAssetLoader

/**
 * Full-screen native host for the bundled SK Vision web experience.
 *
 * WebViewAssetLoader serves app assets from a secure HTTPS origin so Chromium
 * exposes mediaDevices.getUserMedia() instead of treating file:// as an opaque
 * or insecure origin. Camera access is still gated by Android runtime permission
 * and this WebView's origin-scoped permission callback.
 */
class SkVisionActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private lateinit var assetLoader: WebViewAssetLoader
    private var startWhenReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )

        assetLoader = WebViewAssetLoader.Builder()
            .addPathHandler(
                "/assets/",
                WebViewAssetLoader.AssetsPathHandler(this)
            )
            .build()

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = createAssetWebViewClient()
            webChromeClient = createPermissionWebChromeClient()
        }
        setContentView(webView)

        val cameraGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (cameraGranted) {
            startVision()
        } else {
            startWhenReady = true
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CAMERA),
                REQUEST_CAMERA
            )
        }
    }

    private fun createAssetWebViewClient() = object : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            val url = request?.url ?: return null
            return assetLoader.shouldInterceptRequest(url)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            super.onPageFinished(view, url)
            if (startWhenReady && url == VISION_URL) {
                startWhenReady = false
                // The bundled page has a Start handler; invoke it to enter the
                // camera passthrough directly rather than leaving its landing UI visible.
                webView.postDelayed({
                    webView.evaluateJavascript(
                        "(()=>{const b=document.getElementById('go');if(b&&!b.disabled)b.click();})()",
                        null
                    )
                }, START_DELAY_MS)
            }
        }
    }

    private fun createPermissionWebChromeClient() = object : WebChromeClient() {
        override fun onPermissionRequest(request: PermissionRequest) {
            runOnUiThread {
                val origin = request.origin
                val trustedOrigin = origin.scheme == "https" && origin.host == ASSET_HOST
                if (!trustedOrigin) {
                    request.deny()
                    return@runOnUiThread
                }

                val cameraGranted = ContextCompat.checkSelfPermission(
                    this@SkVisionActivity,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                val audioGranted = ContextCompat.checkSelfPermission(
                    this@SkVisionActivity,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

                val allowedResources = request.resources.filter { resource ->
                    (resource == PermissionRequest.RESOURCE_VIDEO_CAPTURE && cameraGranted) ||
                        (resource == PermissionRequest.RESOURCE_AUDIO_CAPTURE && audioGranted)
                }.toTypedArray()

                if (allowedResources.isNotEmpty()) request.grant(allowedResources) else request.deny()
            }
        }
    }

    private fun startVision() {
        startWhenReady = true
        webView.loadUrl(VISION_URL)
    }

    @Deprecated("Deprecated in Android API; retained for compatibility with the activity callback")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CAMERA) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                startVision()
            } else {
                finish()
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.removeAllViews()
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_CAMERA = 7401
        private const val START_DELAY_MS = 700L
        private const val ASSET_HOST = "appassets.androidplatform.net"
        private const val VISION_URL =
            "https://appassets.androidplatform.net/assets/skvision/index.html"
    }
}
