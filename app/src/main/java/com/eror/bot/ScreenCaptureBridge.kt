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
import android.util.Log
import kotlin.math.abs

class ScreenCaptureBridge(private val context: Context) {

    data class DetectedTile(
        val row: Int,
        val col: Int,
        val centerX: Float,
        val centerY: Float,
        val colorCode: Int
    )

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    @Volatile private var latestBitmap: Bitmap? = null
    @Volatile private var lastError: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    fun start(resultCode: Int, data: Intent) {
        stopVirtualOnly()
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = manager.getMediaProjection(resultCode, data)
        val dm = context.resources.displayMetrics
        val width = dm.widthPixels
        val height = dm.heightPixels
        imageReader = ImageReader.newInstance(width / 2, height / 2, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ reader ->
                val image = try { reader.acquireLatestImage() } catch (e: Exception) {
                    lastError = e.message
                    null
                } ?: return@setOnImageAvailableListener
                try {
                    val planes = image.planes
                    val buffer = planes[0].buffer
                    val pixelStride = planes[0].pixelStride
                    val rowStride = planes[0].rowStride
                    val rowPadding = rowStride - pixelStride * image.width
                    val bmp = Bitmap.createBitmap(image.width + rowPadding / pixelStride, image.height, Bitmap.Config.ARGB_8888)
                    bmp.copyPixelsFromBuffer(buffer)
                    val cropped = Bitmap.createBitmap(bmp, 0, 0, image.width, image.height)
                    val old = latestBitmap
                    latestBitmap = cropped
                    if (old != null && old != cropped) old.recycle()
                    if (bmp != cropped) bmp.recycle()
                    lastError = null
                } catch (e: Exception) {
                    lastError = e.message
                    Log.e("ScreenCaptureBridge", "image error", e)
                } finally {
                    image.close()
                }
            }, mainHandler)
        }
        val surface = imageReader?.surface ?: return
        virtualDisplay = projection?.createVirtualDisplay(
            "EROR-CAPTURE",
            width / 2,
            height / 2,
            dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            surface,
            null,
            mainHandler
        )
    }

    fun isReady(): Boolean = latestBitmap != null && virtualDisplay != null

    fun lastError(): String? = lastError

    fun hasBombHint(): Boolean {
        val bmp = latestBitmap ?: return false
        return false
    }

    fun scanBoard(colorCode: Int): List<DetectedTile> {
        val bmp = latestBitmap ?: return emptyList()
        val results = mutableListOf<DetectedTile>()
        val rows = 5
        val cols = 5
        val cellW = bmp.width / cols
        val cellH = bmp.height / cols
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val cx = (c * cellW + cellW / 2).coerceIn(0, bmp.width - 1)
                val cy = (r * cellH + cellH / 2).coerceIn(0, bmp.height - 1)
                val sampled = sampleColor(bmp, cx, cy)
                if (sampled == colorCode) {
                    val dm = context.resources.displayMetrics
                    val scaleX = dm.widthPixels.toFloat() / bmp.width.toFloat()
                    val scaleY = dm.heightPixels.toFloat() / bmp.height.toFloat()
                    results.add(
                        DetectedTile(
                            row = r,
                            col = c,
                            centerX = cx * scaleX,
                            centerY = cy * scaleY,
                            colorCode = colorCode
                        )
                    )
                }
            }
        }
        return results
    }

    private fun sampleColor(bmp: Bitmap, x: Int, y: Int): Int {
        val pixel = bmp.getPixel(x, y)
        val r = android.graphics.Color.red(pixel)
        val g = android.graphics.Color.green(pixel)
        val b = android.graphics.Color.blue(pixel)
        return classifyColor(r, g, b)
    }

    private fun classifyColor(r: Int, g: Int, b: Int): Int {
        if (r > 150 && g < 90 && b > 140 && abs(r - b) < 80) return 1
        if (r > 180 && g > 90 && g < 170 && b > 150) return 2
        if (r > 170 && g < 90 && b < 90) return 3
        if (r < 100 && g > 150 && b < 120) return 4
        if (r < 90 && g < 140 && b > 170) return 5
        if (r > 180 && g > 180 && b < 100) return 6
        return 0
    }

    private fun stopVirtualOnly() {
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { imageReader?.close() } catch (_: Exception) {}
        imageReader = null
    }

    fun destroy() {
        stopVirtualOnly()
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        latestBitmap?.recycle()
        latestBitmap = null
    }
}
