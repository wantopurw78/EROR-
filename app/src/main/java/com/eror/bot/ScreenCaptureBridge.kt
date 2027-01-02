package com.eror.bot

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager

data class Tile(val centerX: Float, val centerY: Float)

class ScreenCaptureBridge(private val context: Context) {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var latestBitmap: Bitmap? = null
    private val handler = Handler(Looper.getMainLooper())
    private var callbackRegistered = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() { super.onStop(); destroy() }
    }

    fun start(resultCode: Int, data: Intent) {
        try { destroy() } catch (e: Exception) {}
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, data)
        projection?.registerCallback(projectionCallback, handler)
        callbackRegistered = true
        val metrics = DisplayMetrics()
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(metrics)
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val density = metrics.densityDpi
        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        imageReader?.setOnImageAvailableListener({ reader ->
            try {
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val planes = image.planes
                    val buffer = planes[0].buffer
                    val pixelStride = planes[0].pixelStride
                    val rowStride = planes[0].rowStride
                    val rowPadding = rowStride - pixelStride * w
                    val bmp = Bitmap.createBitmap(w + rowPadding / pixelStride, h, Bitmap.Config.ARGB_8888)
                    bmp.copyPixelsFromBuffer(buffer)
                    val cropped = if (bmp.width != w || bmp.height != h) Bitmap.createBitmap(bmp, 0, 0, w, h) else bmp
                    synchronized(this) { latestBitmap?.recycle(); latestBitmap = cropped; if (cropped != bmp) bmp.recycle() }
                } catch (e: Exception) {} finally { image.close() }
            } catch (e: Exception) {}
        }, handler)
        virtualDisplay = projection?.createVirtualDisplay("EROR-Capture", w, h, density, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader?.surface, null, handler)
    }

    fun isReady(): Boolean { return projection != null && virtualDisplay != null && synchronized(this) { latestBitmap != null } }
    fun hasBombHint(): Boolean { return false }
    fun scanBoard(colorId: Int): List<Tile> {
        val bmp = synchronized(this) { latestBitmap } ?: return emptyList()
        val target = when (colorId) {
            1 -> intArrayOf(150, 80, 200); 2 -> intArrayOf(255, 100, 180); 3 -> intArrayOf(230, 60, 60)
            4 -> intArrayOf(60, 200, 100); 5 -> intArrayOf(60, 120, 255); 6 -> intArrayOf(250, 210, 40)
            else -> intArrayOf(150, 80, 200)
        }
        val found = mutableListOf<Tile>()
        val step = 40
        var y = bmp.height / 3
        while (y < bmp.height * 4 / 5 && found.size < 2) {
            var x = 0
            while (x < bmp.width && found.size < 2) {
                try {
                    val pixel = bmp.getPixel(x, y)
                    val r = android.graphics.Color.red(pixel); val g = android.graphics.Color.green(pixel); val b = android.graphics.Color.blue(pixel)
                    val dr = r - target[0]; val dg = g - target[1]; val db = b - target[2]
                    if (dr*dr + dg*dg + db*db < 120*120) {
                        if (found.none { kotlin.math.abs(it.centerX - x) < 80 && kotlin.math.abs(it.centerY - y) < 80 }) found.add(Tile(x.toFloat(), y.toFloat()))
                    }
                } catch (e: Exception) {}
                x += step
            }
            y += step
        }
        return found
    }

    fun destroy() {
        try { if (callbackRegistered) { try { projection?.unregisterCallback(projectionCallback) } catch (e: Exception) {}; callbackRegistered = false } } catch (e: Exception) {}
        try { virtualDisplay?.release() } catch (e: Exception) {}; virtualDisplay = null
        try { imageReader?.close() } catch (e: Exception) {}; imageReader = null
        try { projection?.stop() } catch (e: Exception) {}; projection = null
        synchronized(this) { try { latestBitmap?.recycle() } catch (e: Exception) {}; latestBitmap = null }
    }
}
