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

    // Ini yang dicari OverlayService tadi, yang bikin error!
    fun doClickCenter() {
        try {
            val metrics = resources.displayMetrics
            val x = metrics.widthPixels / 2f
            val y = metrics.heightPixels / 2f
            doClick(x, y)
        } catch (e: Exception) {}
    }

    fun doClick(x: Float, y: Float) {
        try {
            val path = Path().apply { moveTo(x, y) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, 80))
                .build()
            dispatchGesture(gesture, null, null)
        } catch (e: Exception) {}
    }
}
