package com.openjarvis.vision

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.EditText
import android.widget.Button
import android.view.inputmethod.EditorInfo
import android.view.Gravity

/**
 * Isolated remote web workspace. These WebViews intentionally have no Jarvis
 * JavascriptInterface; untrusted remote pages never share the privileged VR bridge.
 */
class WebPanelActivity : Activity() {
    private val panels = mutableListOf<WebView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
        val initialUrl = intent.getStringExtra(EXTRA_URL)?.let(::validatedUrl)
            ?: "https://www.google.com"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(3, 9, 20))
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 8, 8, 8)
        }
        val address = EditText(this).apply {
            setSingleLine(true)
            setText(initialUrl)
            hint = "https://example.com"
            imeOptions = EditorInfo.IME_ACTION_GO
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            setBackgroundColor(Color.rgb(18, 34, 54))
            layoutParams = LinearLayout.LayoutParams(0, 48, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    val url = validatedUrl(text.toString())
                    if (url == null) {
                        Toast.makeText(this@WebPanelActivity, "Only HTTP and HTTPS links are supported.", Toast.LENGTH_SHORT).show()
                    } else {
                        loadBoth(url)
                    }
                    true
                } else false
            }
        }
        toolbar.addView(address)
        toolbar.addView(Button(this).apply {
            text = "Back"
            setOnClickListener { panels.forEach { if (it.canGoBack()) it.goBack() } }
        })
        toolbar.addView(Button(this).apply {
            text = "Forward"
            setOnClickListener { panels.forEach { if (it.canGoForward()) it.goForward() } }
        })
        toolbar.addView(Button(this).apply {
            text = "Reload"
            setOnClickListener { panels.forEach { it.reload() } }
        })
        toolbar.addView(Button(this).apply {
            text = "Go"
            setOnClickListener {
                val url = validatedUrl(address.text.toString())
                if (url == null) Toast.makeText(this@WebPanelActivity, "Only HTTP and HTTPS links are supported.", Toast.LENGTH_SHORT).show()
                else loadBoth(url)
            }
        })
        toolbar.addView(Button(this).apply {
            text = "Exit"
            setOnClickListener { finish() }
        })
        root.addView(toolbar)
        val eyes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        repeat(2) {
            val web = WebView(this).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        return request.url.scheme !in setOf("https", "http")
                    }
                }
            }
            panels.add(web)
            eyes.addView(web, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        }
        root.addView(eyes)
        setContentView(root)
        loadBoth(initialUrl)
    }

    private fun validatedUrl(raw: String): String? {
        val value = raw.trim()
        val normalized = if (value.startsWith("https://", true) || value.startsWith("http://", true)) value else "https://$value"
        val uri = runCatching { android.net.Uri.parse(normalized) }.getOrNull() ?: return null
        return normalized.takeIf { uri.scheme in setOf("https", "http") && !uri.host.isNullOrBlank() }
    }

    private fun loadBoth(url: String) {
        panels.forEach { it.loadUrl(url) }
    }

    @Deprecated("Use OnBackPressedDispatcher in a future cleanup")
    override fun onBackPressed() {
        val navigated = panels.any { panel ->
            if (panel.canGoBack()) { panel.goBack(); true } else false
        }
        if (!navigated) super.onBackPressed()
    }

    override fun onDestroy() {
        panels.forEach { it.stopLoading(); it.destroy() }
        panels.clear()
        super.onDestroy()
    }

    companion object { const val EXTRA_URL = "initial_url" }
}
