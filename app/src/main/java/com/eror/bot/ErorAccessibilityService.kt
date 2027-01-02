package com.eror.bot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class ErorAccessibilityService : AccessibilityService() {
    companion object { var instance: ErorAccessibilityService? = null }
    override fun onServiceConnected() { super.onServiceConnected(); instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { super.onDestroy(); if (instance == this) instance = null }

    fun doClick(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 80)).build()
        dispatchGesture(g, null, null)
    }
    // INI KUNCINYA UCuy: SWIPE, BUKAN KLIK!
    fun doSwipe(x1: Float, y1: Float, x2: Float, y2: Float) {
        try {
            val path = Path().apply { moveTo(x1, y1); lineTo(x2, y2) }
            val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 250)).build()
            dispatchGesture(g, null, null)
        } catch (e: Exception) {}
    }
    fun doClickCenter() { val m = resources.displayMetrics; doClick(m.widthPixels/2f, m.heightPixels/2f) }
}
