package com.openjarvis.accessibility

import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

/**
 * Reads visible accessibility content while respecting node ownership.
 * Nodes returned by find methods are owned by the caller and must be recycled.
 */
class ScreenReader(private val service: JarvisAccessibilityService) {

    fun extractAllText(): String {
        val rootNode = service.rootInActiveWindow ?: return ""
        val builder = StringBuilder()
        try {
            extractTextRecursive(rootNode, builder)
        } finally {
            rootNode.recycle()
        }
        return builder.toString()
    }

    private fun extractTextRecursive(node: AccessibilityNodeInfo, builder: StringBuilder) {
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let {
            builder.append(it).append(' ')
        }
        node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let {
            builder.append(it).append(' ')
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            try {
                extractTextRecursive(child, builder)
            } finally {
                child.recycle()
            }
        }
    }

    fun findNodeByText(text: String): AccessibilityNodeInfo? {
        if (text.isBlank()) return null
        val rootNode = service.rootInActiveWindow ?: return null
        return findNodeRecursive(rootNode, text)
    }

    /**
     * Takes ownership of rootNode. The returned match, if any, is transferred
     * to the caller; all other nodes are recycled before returning.
     */
    private fun findNodeRecursive(
        rootNode: AccessibilityNodeInfo,
        text: String
    ): AccessibilityNodeInfo? {
        val normalizedText = text.trim().lowercase()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(rootNode)
        try {
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val nodeText = current.text?.toString()?.lowercase()
                val contentDesc = current.contentDescription?.toString()?.lowercase()
                if (nodeText?.contains(normalizedText) == true ||
                    contentDesc?.contains(normalizedText) == true
                ) {
                    return current
                }

                try {
                    for (i in 0 until current.childCount) {
                        current.getChild(i)?.let(queue::addLast)
                    }
                } catch (error: Exception) {
                    current.recycle()
                    throw error
                }
                current.recycle()
            }
            return null
        } finally {
            queue.forEach { it.recycle() }
            queue.clear()
        }
    }

    fun findNodeByHint(hint: String): AccessibilityNodeInfo? {
        if (hint.isBlank()) return null
        val rootNode = service.rootInActiveWindow ?: return null
        return findHintRecursive(rootNode, hint)
    }

    private fun findHintRecursive(
        rootNode: AccessibilityNodeInfo,
        hint: String
    ): AccessibilityNodeInfo? {
        val normalizedHint = hint.trim().lowercase()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(rootNode)
        try {
            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                val hintInfo = current.hintText?.toString()?.lowercase()
                if (hintInfo?.contains(normalizedHint) == true) {
                    return current
                }

                try {
                    for (i in 0 until current.childCount) {
                        current.getChild(i)?.let(queue::addLast)
                    }
                } catch (error: Exception) {
                    current.recycle()
                    throw error
                }
                current.recycle()
            }
            return null
        } finally {
            queue.forEach { it.recycle() }
            queue.clear()
        }
    }

    fun getFocusedNode(): AccessibilityNodeInfo? {
        val rootNode = service.rootInActiveWindow ?: return null
        return try {
            rootNode.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } finally {
            rootNode.recycle()
        }
    }
}
