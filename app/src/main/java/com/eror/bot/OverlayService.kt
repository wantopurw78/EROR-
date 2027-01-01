package com.eror.bot

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import kotlin.math.abs

class ScreenCaptureBridge(
    private val context: Context,
    private val rows: Int = 6,
    private val cols: Int = 6,
    private val boardLeftRatio: Float = 0.08f,
    private val boardRightRatio: Float = 0.92f,
    private val boardTopRatio: Float = 0.33f,
    private val boardBottomRatio: Float = 0.74f
) {
    data class DetectedTile(
        val row: Int,
        val col: Int,
        val centerX: Float,
        val centerY: Float
    )

    private val projectionManager: MediaProjectionManager =
        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val workerThread = HandlerThread("ErorScreenCaptureThread").apply { start() }
    private val workerHandler = Handler(workerThread.looper)

    private var width: Int = 0
    private var height: Int = 0
    private var densityDpi: Int = 0

    @Volatile
    private var latestFrame: IntArray? = null

    @Volatile
    private var lastFrameTimestampMs: Long = 0L

    @Volatile
    private var isDestroyed: Boolean = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            releaseDisplay()
        }
    }

    fun start(resultCode: Int, data: Intent) {
        if (isDestroyed) return

        val dm = context.resources.displayMetrics
        width = dm.widthPixels
        height = dm.heightPixels
        densityDpi = dm.densityDpi

        if (width <= 0 || height <= 0) return

        stopProjectionOnly()

        val projection = projectionManager.getMediaProjection(resultCode, data) ?: return
        projection.registerCallback(projectionCallback, workerHandler)
        mediaProjection = projection

        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val plane = image.planes.firstOrNull() ?: return@setOnImageAvailableListener
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride

                val out = IntArray(width * height)
                val rowBytes = ByteArray(rowStride)

                for (y in 0 until height) {
                    val rowOffset = y * rowStride
                    if (rowOffset >= buffer.limit()) break
                    buffer.position(rowOffset)
                    val bytesToRead = minOf(rowStride, buffer.remaining())
                    if (bytesToRead <= 0) break
                    buffer.get(rowBytes, 0, bytesToRead)

                    var x = 0
                    var srcOffset = 0
                    while (x < width && srcOffset + 2 < bytesToRead) {
                        val red = rowBytes[srcOffset].toInt() and 0xFF
                        val green = rowBytes[srcOffset + 1].toInt() and 0xFF
                        val blue = rowBytes[srcOffset + 2].toInt() and 0xFF
                        out[y * width + x] = Color.rgb(red, green, blue)
                        srcOffset += pixelStride
                        x++
                    }
                }

                latestFrame = out
                lastFrameTimestampMs = System.currentTimeMillis()
            } finally {
                image.close()
            }
        }, workerHandler)

        imageReader = reader
        virtualDisplay = projection.createVirtualDisplay(
            "EROR_DombaCapture",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            workerHandler
        )
    }

    fun isReady(): Boolean {
        val frame = latestFrame ?: return false
        val ageMs = System.currentTimeMillis() - lastFrameTimestampMs
        return !isDestroyed &&
            mediaProjection != null &&
            imageReader != null &&
            virtualDisplay != null &&
            frame.isNotEmpty() &&
            ageMs in 0..5000 &&
            width > 0 &&
            height > 0
    }

    fun scanBoard(colorCode: Int): List<DetectedTile> {
        if (colorCode !in 1..6) return emptyList()
        val frame = latestFrame ?: return emptyList()
        if (width <= 0 || height <= 0 || rows <= 0 || cols <= 0) return emptyList()

        val left = (width * boardLeftRatio).toInt().coerceIn(0, width - 1)
        val right = (width * boardRightRatio).toInt().coerceIn(left + 1, width)
        val top = (height * boardTopRatio).toInt().coerceIn(0, height - 1)
        val bottom = (height * boardBottomRatio).toInt().coerceIn(top + 1, height)

        val cellWidth = (right - left).toFloat() / cols
        val cellHeight = (bottom - top).toFloat() / rows
        val sampleRadius = maxOf(4, (minOf(cellWidth, cellHeight) * 0.16f).toInt())
        val matches = mutableListOf<DetectedTile>()

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val cx = (left + (c + 0.5f) * cellWidth).toInt().coerceIn(0, width - 1)
                val cy = (top + (r + 0.5f) * cellHeight).toInt().coerceIn(0, height - 1)
                val avgColor = sampleAverageColor(frame, cx, cy, sampleRadius)
                if (classifyColor(avgColor) == colorCode) {
                    matches.add(DetectedTile(r, c, cx.toFloat(), cy.toFloat()))
                }
            }
        }
        return matches
    }

    fun hasBombHint(): Boolean {
        val frame = latestFrame ?: return false
        if (width <= 0 || height <= 0 || rows <= 0 || cols <= 0) return false

        val left = (width * boardLeftRatio).toInt().coerceIn(0, width - 1)
        val right = (width * boardRightRatio).toInt().coerceIn(left + 1, width)
        val top = (height * boardTopRatio).toInt().coerceIn(0, height - 1)
        val bottom = (height * boardBottomRatio).toInt().coerceIn(top + 1, height)

        val cellWidth = (right - left).toFloat() / cols
        val cellHeight = (bottom - top).toFloat() / rows
        val radius = maxOf(5, (minOf(cellWidth, cellHeight) * 0.22f).toInt())

        var candidates = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val cx = (left + (c + 0.5f) * cellWidth).toInt().coerceIn(0, width - 1)
                val cy = (top + (r + 0.5f) * cellHeight).toInt().coerceIn(0, height - 1)
                val hsv = FloatArray(3)
                Color.colorToHSV(sampleAverageColor(frame, cx, cy, radius), hsv)

                val brightCore = hsv[2] > 0.85f && hsv[1] < 0.25f
                val darkMetallic = hsv[2] in 0.18f..0.38f && hsv[1] < 0.22f
                val redFuse = (hsv[0] < 15f || hsv[0] >= 345f) && hsv[1] > 0.65f && hsv[2] > 0.65f
                if (brightCore || darkMetallic || redFuse) candidates++
            }
        }
        if (candidates >= 2) return true

        val hudX = (width * 0.85f).toInt().coerceIn(0, width - 1)
        val hudY = (height * 0.85f).toInt().coerceIn(0, height - 1)
        val hudColor = sampleAverageColor(frame, hudX, hudY, radius = 14)
        val hsv = FloatArray(3)
        Color.colorToHSV(hudColor, hsv)
        val rbDiff = abs(Color.red(hudColor) - Color.blue(hudColor))
        return hsv[2] > 0.55f && (hsv[1] > 0.45f || rbDiff > 45)
    }

    private fun sampleAverageColor(frame: IntArray, cx: Int, cy: Int, radius: Int): Int {
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0L
        val step = if (radius >= 10) 2 else 1

        val startY = (cy - radius).coerceIn(0, height - 1)
        val endY = (cy + radius).coerceIn(0, height - 1)
        val startX = (cx - radius).coerceIn(0, width - 1)
        val endX = (cx + radius).coerceIn(0, width - 1)

        for (y in startY..endY step step) {
            val rowOffset = y * width
            for (x in startX..endX step step) {
                val px = frame[rowOffset + x]
                sumR += (px ushr 16) and 0xFF
                sumG += (px ushr 8) and 0xFF
                sumB += px and 0xFF
                count++
            }
        }
        if (count == 0L) return Color.BLACK
        return Color.rgb(
            (sumR / count).toInt().coerceIn(0, 255),
            (sumG / count).toInt().coerceIn(0, 255),
            (sumB / count).toInt().coerceIn(0, 255)
        )
    }

    private fun classifyColor(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        val hue = hsv[0]
        val sat = hsv[1]
        val valLum = hsv[2]
        if (sat < 0.24f || valLum < 0.20f) return 0
        return when {
            hue in 260f..315f -> 1 // UNGU
            hue in 315f..345f -> 2 // PINK
            hue < 18f || hue >= 345f -> 3 // MERAH
            hue in 75f..165f -> 4 // HIJAU
            hue in 185f..260f -> 5 // BIRU
            hue in 35f..75f -> 6 // KUNING
            else -> 0
        }
    }

    private fun releaseDisplay() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.setOnImageAvailableListener(null, null)
        imageReader?.close()
        imageReader = null
        latestFrame = null
        lastFrameTimestampMs = 0L
    }

    private fun stopProjectionOnly() {
        releaseDisplay()
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
    }

    fun destroy() {
        isDestroyed = true
        stopProjectionOnly()
        workerThread.quitSafely()
    }
}
