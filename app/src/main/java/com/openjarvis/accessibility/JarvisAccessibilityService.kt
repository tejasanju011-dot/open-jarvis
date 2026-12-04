package com.openjarvis.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.GestureDescription
import kotlinx.coroutines.delay

class JarvisAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        // Preserve capabilities declared in accessibility_service_config.xml.
        // Replacing this with a fresh AccessibilityServiceInfo drops the XML capabilities.
        val info = serviceInfo ?: AccessibilityServiceInfo()
        info.eventTypes = AccessibilityEvent.TYPES_ALL_MASK
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.flags = info.flags or
            AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REQUEST_ENHANCED_WEB_ACCESSIBILITY
        info.notificationTimeout = 100
        serviceInfo = info
        android.util.Log.i(
            "OpenJarvis",
            "Accessibility service connected; window-content=" + info.canRetrieveWindowContent
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    fun openAppByPackage(packageName: String): Boolean {
        return try {
            val intent = packageManager.getLaunchIntentForPackage(packageName) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            true
        } catch (error: Exception) {
            android.util.Log.e("OpenJarvis", "Could not launch package: $packageName", error)
            false
        }
    }

    suspend fun waitForAppForeground(packageName: String, timeoutMs: Long = 5000L): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val rootNode = rootInActiveWindow
            val foregroundPackage = rootNode?.packageName?.toString()
            rootNode?.recycle()
            if (foregroundPackage == packageName) return true
            delay(250)
        }
        return false
    }

    fun openAppByLabel(label: String): Boolean {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val normalizedLabel = label.lowercase()
        for (app in pm.queryIntentActivities(intent, 0)) {
            val appLabel = app.loadLabel(pm).toString().lowercase()
            if (appLabel.contains(normalizedLabel) || normalizedLabel.contains(appLabel)) {
                return openAppByPackage(app.activityInfo.packageName)
            }
        }
        return false
    }

    /**
     * Finds a matching accessibility node across the active and interactive windows.
     * Clicks the nearest clickable ancestor when the matched text itself is not clickable.
     * Uses a bounds-based gesture only as a last resort for visible, non-empty nodes.
     */
    fun tapByText(text: String): Boolean {
        if (text.isBlank()) return false
        val roots = obtainWindowRoots()
        try {
            for (root in roots) {
                val match = findBestMatchingNode(root, text) ?: continue
                try {
                    if (clickNodeOrAncestor(match)) return true
                    if (tapNodeBounds(match)) return true
                } finally {
                    match.recycle()
                }
            }
        } catch (error: Exception) {
            android.util.Log.e("OpenJarvis", "Accessibility tap failed for '$text'", error)
        } finally {
            roots.forEach { it.recycle() }
        }
        android.util.Log.w("OpenJarvis", "No tappable accessibility match for: $text")

        // Some Android Settings builds expose the Wi-Fi/Internet row with
        // incomplete accessibility metadata. Use the platform Settings intent
        // as a targeted fallback rather than reporting a false tap success.
        if (openNetworkSettingsFallback(text)) return true
        return false
    }

    private fun openNetworkSettingsFallback(target: String): Boolean {
        val normalized = normalizeForMatch(target)
        val isNetworkTarget = normalized.contains("wifi") ||
            normalized.contains("wi fi") ||
            normalized.contains("internet") ||
            normalized.contains("network")
        if (!isNetworkTarget) return false

        val actions = listOf(
            android.provider.Settings.ACTION_WIFI_SETTINGS,
            android.provider.Settings.ACTION_WIRELESS_SETTINGS
        )
        for (action in actions) {
            try {
                val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                android.util.Log.i("OpenJarvis", "Opened Android network settings fallback: $action")
                return true
            } catch (error: Exception) {
                android.util.Log.w("OpenJarvis", "Network settings fallback unavailable: $action", error)
            }
        }
        return false
    }

    private fun obtainWindowRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        try {
            windows.forEach { window ->
                try {
                    window.root?.let { roots.add(it) }
                } catch (error: Exception) {
                    android.util.Log.w("OpenJarvis", "Could not read accessibility window", error)
                }
            }
        } catch (error: Exception) {
            android.util.Log.w("OpenJarvis", "Could not enumerate accessibility windows", error)
        }
        if (roots.isEmpty()) {
            rootInActiveWindow?.let { roots.add(it) }
        }
        return roots
    }

    private fun findBestMatchingNode(root: AccessibilityNodeInfo, target: String): AccessibilityNodeInfo? {
        val targetNorm = normalizeForMatch(target)
        val targetTokens = targetNorm.split(' ').filter { it.length > 1 }.toSet()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(AccessibilityNodeInfo.obtain(root))
        var best: AccessibilityNodeInfo? = null
        var bestScore = 0.0

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            try {
                val candidates = listOfNotNull(
                    node.text?.toString(),
                    node.contentDescription?.toString(),
                    node.hintText?.toString(),
                    node.viewIdResourceName?.substringAfterLast('/')
                )
                for (candidate in candidates) {
                    val candidateNorm = normalizeForMatch(candidate)
                    if (candidateNorm.isBlank()) continue
                    val score = when {
                        candidateNorm == targetNorm -> 1.0
                        candidateNorm.contains(targetNorm) || targetNorm.contains(candidateNorm) -> 0.92
                        else -> {
                            val candidateTokens = candidateNorm.split(' ').filter { it.length > 1 }.toSet()
                            if (targetTokens.isEmpty() || candidateTokens.isEmpty()) 0.0
                            else targetTokens.intersect(candidateTokens).size.toDouble() /
                                targetTokens.size.toDouble()
                        }
                    }
                    if (score > bestScore && score >= 0.60 && node.isVisibleToUser && node.isEnabled) {
                        best?.recycle()
                        best = AccessibilityNodeInfo.obtain(node)
                        bestScore = score
                    }
                }

                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it) }
                }
            } finally {
                node.recycle()
            }
        }
        return best
    }

    private fun normalizeForMatch(value: String): String =
        value.lowercase()
            .replace("&", " and ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    private fun clickNodeOrAncestor(matched: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(matched)
        try {
            repeat(7) {
                val node = current ?: return false
                if (node.isVisibleToUser && node.isEnabled && node.isClickable &&
                    node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                ) {
                    return true
                }
                val parent = node.parent
                node.recycle()
                current = parent
            }
            return matched.isEnabled &&
                matched.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } finally {
            current?.recycle()
        }
    }

    private fun tapNodeBounds(node: AccessibilityNodeInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N || !node.isVisibleToUser) return false
        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.isEmpty || bounds.width() <= 0 || bounds.height() <= 0) return false
        val x = bounds.exactCenterX()
        val y = bounds.exactCenterY()
        val path = Path().apply {
            moveTo(x, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 100))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun typeText(text: String): Boolean {
        if (text.isEmpty()) return false

        // Never type into an arbitrary editable field from another app/window.
        // Start with the active foreground window and prioritize its input focus.
        val activeRoot = rootInActiveWindow
        if (activeRoot == null) {
            android.util.Log.w("OpenJarvis", "Text entry failed: no active accessibility window")
            return false
        }

        val foregroundPackage = activeRoot.packageName?.toString()
        try {
            val focused = try {
                activeRoot.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            } catch (error: Exception) {
                android.util.Log.w("OpenJarvis", "Could not inspect focused input node", error)
                null
            }
            if (focused != null) {
                try {
                    if (focused.isEditable && focused.isEnabled && focused.isVisibleToUser &&
                        setTextOnNode(focused, text)
                    ) {
                        android.util.Log.d("OpenJarvis", "Text entered into focused field in $foregroundPackage")
                        return true
                    }
                } finally {
                    focused.recycle()
                }
            }

            val editable = findEditableNode(activeRoot)
            if (editable != null) {
                try {
                    if (setTextOnNode(editable, text)) {
                        android.util.Log.d("OpenJarvis", "Text entered into foreground editable field in $foregroundPackage")
                        return true
                    }
                } finally {
                    editable.recycle()
                }
            }
        } finally {
            activeRoot.recycle()
        }

        // Some apps expose the foreground input in an interactive window rather
        // than rootInActiveWindow. Restrict fallback candidates to the same app.
        val roots = obtainWindowRoots()
        try {
            for (root in roots) {
                if (root.packageName?.toString() != foregroundPackage) continue
                val editable = findEditableNode(root) ?: continue
                try {
                    if (setTextOnNode(editable, text)) {
                        android.util.Log.d("OpenJarvis", "Text entered through foreground interactive window")
                        return true
                    }
                } finally {
                    editable.recycle()
                }
            }
        } finally {
            roots.forEach { it.recycle() }
        }

        android.util.Log.w(
            "OpenJarvis",
            "Text entry failed: no visible, enabled editable node accepted ACTION_SET_TEXT in foreground package=$foregroundPackage"
        )
        return false
    }

    private fun setTextOnNode(node: AccessibilityNodeInfo, text: String): Boolean {
        if (!node.isEditable || !node.isEnabled || !node.isVisibleToUser) return false
        val arguments = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                text
            )
        }

        // First attempt targets the focused node; the second refreshes stale
        // accessibility metadata before retrying the same foreground node.
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) return true

        val refreshed = runCatching { node.refresh() }.getOrDefault(false)
        if (refreshed && node.isEditable && node.isEnabled && node.isVisibleToUser) {
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) return true
        }
        return false
    }

    /** Confirms that an editable field exposes the text Jarvis just entered. */
    fun verifyTypedText(expected: String): Boolean {
        if (expected.isEmpty()) return false
        val roots = obtainWindowRoots()
        try {
            for (root in roots) {
                val editable = findEditableNode(root) ?: continue
                try {
                    val actual = editable.text?.toString().orEmpty()
                    if (actual == expected || actual.contains(expected)) return true
                } finally {
                    editable.recycle()
                }
            }
        } catch (error: Exception) {
            android.util.Log.w("OpenJarvis", "Could not verify entered text", error)
        } finally {
            roots.forEach { it.recycle() }
        }
        return false
    }

    private fun findEditableNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(AccessibilityNodeInfo.obtain(root))
        var firstEditable: AccessibilityNodeInfo? = null
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.isEditable && node.isEnabled && node.isVisibleToUser) {
                if (node.isFocused) {
                    val result = AccessibilityNodeInfo.obtain(node)
                    node.recycle()
                    firstEditable?.recycle()
                    queue.forEach { it.recycle() }
                    return result
                }
                if (firstEditable == null) {
                    firstEditable = AccessibilityNodeInfo.obtain(node)
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
            node.recycle()
        }
        return firstEditable
    }

    /** Submit the active app's focused input using its IME action. */
    fun pressImeEnter(): Boolean {
        val root = rootInActiveWindow ?: return false
        try {
            val pkg = root.packageName?.toString()
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
            try {
                if (!focused.isEditable || !focused.isEnabled || !focused.isVisibleToUser) return false
                val submitted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                } else false
                android.util.Log.i("OpenJarvis", "IME submit dispatched=$submitted package=$pkg")
                return submitted
            } finally {
                focused.recycle()
            }
        } finally {
            root.recycle()
        }
    }

    /**
     * Select the first YouTube video card only. Requires YouTube to be the foreground
     * package and a video-title node exposed by its accessibility hierarchy.
     */
    fun tapFirstYouTubeResult(): Boolean {
        val root = rootInActiveWindow ?: return false
        if (root.packageName?.toString() != "com.google.android.youtube") {
            root.recycle()
            android.util.Log.w("OpenJarvis", "Refusing first-result tap outside YouTube")
            return false
        }
        val queue = java.util.ArrayDeque<AccessibilityNodeInfo>()
        queue.add(AccessibilityNodeInfo.obtain(root))
        root.recycle()
        try {
            while (queue.isNotEmpty()) {
                val node = queue.removeFirst()
                val viewId = node.viewIdResourceName.orEmpty().lowercase()
                val isVideoTitle = viewId.endsWith("video_title") ||
                    viewId.contains(":id/video_title") ||
                    viewId.endsWith("video_item_title")
                if (isVideoTitle && node.isVisibleToUser && node.isEnabled) {
                    var candidate: AccessibilityNodeInfo? = AccessibilityNodeInfo.obtain(node)
                    try {
                        repeat(6) {
                            val current = candidate ?: return@repeat
                            if (current.isVisibleToUser && current.isEnabled && current.isClickable &&
                                current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                            ) {
                                android.util.Log.i("OpenJarvis", "First YouTube result clicked via $viewId")
                                return true
                            }
                            val parent = current.parent
                            current.recycle()
                            candidate = parent
                        }
                    } finally {
                        candidate?.recycle()
                    }
                }
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let(queue::addLast)
                }
                node.recycle()
            }
        } finally {
            queue.forEach { it.recycle() }
            queue.clear()
        }
        android.util.Log.w("OpenJarvis", "No accessible YouTube video-title result was found")
        return false
    }

    /** Returns the package reported by the active accessibility window, if available. */
    fun foregroundPackageName(): String? {
        val root = rootInActiveWindow ?: return null
        return try {
            root.packageName?.toString()
        } finally {
            root.recycle()
        }
    }

    fun pressBack() = performGlobalAction(GLOBAL_ACTION_BACK)
    fun pressHome() = performGlobalAction(GLOBAL_ACTION_HOME)
    fun pressRecents() = performGlobalAction(GLOBAL_ACTION_RECENTS)

    companion object {
        var instance: JarvisAccessibilityService? = null
            private set
    }
}
