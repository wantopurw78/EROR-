package com.eror.bot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ErorAccessibilityService : AccessibilityService() {

    companion object {
        var instance: ErorAccessibilityService? = null
            private set
    }

    private val seenPuzzleSignatures = mutableSetOf<String>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance == this) instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            seenPuzzleSignatures.clear()
        }
    }

    override fun onInterrupt() {}

    fun detectPuzzlePhase(): Boolean {
        val root = rootInActiveWindow ?: return false
        val signatures = mutableListOf<String>()
        collectTextSignatures(root, signatures, depth = 0)
        val hasPuzzle = signatures.any { sig ->
            val lower = sig.lowercase()
            lower.contains("puzzle") ||
                lower.contains("cari") ||
                lower.contains("tebak") ||
                lower.contains("tebak warna") ||
                lower.contains("cocok")
        }
        if (hasPuzzle) {
            val key = signatures.joinToString("|")
            if (key !in seenPuzzleSignatures) {
                seenPuzzleSignatures.add(key)
            }
            return true
        }
        return false
    }

    private fun collectTextSignatures(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 12) return
        val text = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        if (text.isNotBlank()) out.add(text)
        if (desc.isNotBlank()) out.add(desc)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectTextSignatures(child, out, depth + 1)
        }
    }

    fun findButtonBoundsByText(keyword: String): Rect? {
        val root = rootInActiveWindow ?: return null
        val found = mutableListOf<AccessibilityNodeInfo>()
        findNodesByText(root, keyword, found)
        for (node in found) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            if (rect.width() > 0 && rect.height() > 0) return rect
        }
        return null
    }

    private fun findNodesByText(node: AccessibilityNodeInfo, keyword: String, out: MutableList<AccessibilityNodeInfo>) {
        val text = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        if (text.contains(keyword, ignoreCase = true) || desc.contains(keyword, ignoreCase = true)) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNodesByText(child, keyword, out)
        }
    }

    fun tapPoint(x: Float, y: Float, onDone: (Boolean) -> Unit = {}) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 80)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                onDone(true)
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                onDone(false)
            }
        }, null)
    }

    fun swipePoints(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long, onDone: (Boolean) -> Unit = {}) {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                onDone(true)
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                onDone(false)
            }
        }, null)
    }
}
