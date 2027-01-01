package com.eror.bot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot

class OverlayService : Service() {

    companion object {
        const val ACTION_START_PROJECTION = "com.eror.bot.ACTION_START_PROJECTION"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
    }

    enum class ColorSlot(val code: Int, val label: String) {
        UNGU(1, "1:UNGU"),
        PINK(2, "2:PINK"),
        MERAH(3, "3:MERAH"),
        HIJAU(4, "4:HIJAU"),
        BIRU(5, "5:BIRU"),
        KUNING(6, "6:KUNING")
    }

    private lateinit var windowManager: WindowManager
    private lateinit var captureBridge: ScreenCaptureBridge
    private var panelView: View? = null
    private lateinit var params: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private var selectedColor = ColorSlot.UNGU
    private var speedMultiplier = 1.3f
    private var bombArmed = false
    private var isPuzzlePhase = false
    private var isDispatchingGesture = false
    private lateinit var tvState: TextView
    private lateinit var btnOnOff: Button

    private val botLoop = object : Runnable {
        override fun run() {
            if (isRunning) {
                stepBotLogic()
                val baseDelayMs = 620L
                val delay = (baseDelayMs / speedMultiplier).toLong().coerceAtLeast(160L)
                handler.postDelayed(this, delay)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        captureBridge = ScreenCaptureBridge(this)
        createFloatingPanel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START_PROJECTION) {
            val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
            val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(EXTRA_RESULT_DATA)
            }
            if (resultCode != -1 && data != null) {
                captureBridge.start(resultCode, data)
                updateStateLabel("Capture siap")
            }
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val channelId = "eror_overlay_channel"
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(channelId, "EROR Service", NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, channelId)
            .setContentTitle("EROR")
            .setContentText("Overlay & capture aktif")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()
        startForeground(1001, notification)
    }

    private fun createFloatingPanel() {
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 220
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 18)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6141720"))
                cornerRadius = 24f
                setStroke(3, Color.parseColor("#7C4DFF"))
            }
        }
        val dragHeader = TextView(this).apply {
            text = "⋮⋮ EROR (Geser)"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(8, 4, 8, 8)
        }
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        dragHeader.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(panelView, params)
                    true
                }
                else -> false
            }
        }
        tvState = TextView(this).apply {
            setTextColor(Color.parseColor("#D1C4E9"))
            textSize = 11f
            setPadding(4, 0, 4, 8)
        }
        btnOnOff = Button(this).apply {
            text = "OFF"
            setOnClickListener {
                isRunning = !isRunning
                text = if (isRunning) "ON" else "OFF"
                handler.removeCallbacks(botLoop)
                if (isRunning) handler.post(botLoop)
                updateStateLabel()
            }
        }
        val colorGrid = GridLayout(this).apply { columnCount = 3 }
        ColorSlot.entries.forEach { slot ->
            val b = Button(this).apply {
                text = slot.label
                textSize = 10f
                setOnClickListener {
                    selectedColor = slot
                    updateStateLabel()
                }
            }
            colorGrid.addView(b)
        }
        val speedRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(1.0f, 1.3f, 2.0f).forEach { spd ->
            val b = Button(this).apply {
                text = "${spd}x"
                textSize = 10f
                setOnClickListener {
                    speedMultiplier = spd
                    updateStateLabel()
                }
            }
            speedRow.addView(b)
        }
        val actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnBomb = Button(this).apply {
            text = "BOM"
            textSize = 10f
            setOnClickListener {
                bombArmed = true
                updateStateLabel("BOM armed")
            }
        }
        val btnReconnect = Button(this).apply {
            text = "RECONNECT"
            textSize = 10f
            setOnClickListener {
                reconnectSession()
                updateStateLabel("Reconnect")
            }
        }
        actionRow.addView(btnBomb)
        actionRow.addView(btnReconnect)
        container.addView(dragHeader)
        container.addView(tvState)
        container.addView(btnOnOff)
        container.addView(colorGrid)
        container.addView(speedRow)
        container.addView(actionRow)
        panelView = container
        windowManager.addView(panelView, params)
        updateStateLabel()
    }

    private fun stepBotLogic() {
        val acc = ErorAccessibilityService.instance
        if (acc == null) {
            isPuzzlePhase = false
            updateStateLabel("Aktifkan Accessibility")
            return
        }
        isPuzzlePhase = acc.detectPuzzlePhase()
        if (!isPuzzlePhase) {
            updateStateLabel("Bukan fase puzzle")
            return
        }
        if (!captureBridge.isReady()) {
            updateStateLabel("Menunggu frame capture")
            return
        }
        if (isDispatchingGesture) return
        if (bombArmed || captureBridge.hasBombHint()) {
            val dm = resources.displayMetrics
            isDispatchingGesture = true
            acc.tapPoint(dm.widthPixels * 0.85f, dm.heightPixels * 0.85f) {
                isDispatchingGesture = false
                bombArmed = false
                updateStateLabel("BOM dipakai")
            }
            return
        }
        val matches = captureBridge.scanBoard(selectedColor.code)
        val pair = findNearestPair(matches)
        if (pair == null) {
            updateStateLabel("Tidak ada 2 kotak ${selectedColor.name}")
            return
        }
        val (first, second) = pair
        val duration = (220L / speedMultiplier).toLong().coerceIn(80L, 350L)
        isDispatchingGesture = true
        acc.swipePoints(startX = first.centerX, startY = first.centerY, endX = second.centerX, endY = second.centerY, durationMs = duration) { ok ->
            isDispatchingGesture = false
            updateStateLabel(if (ok) "Swipe ${selectedColor.name} (${first.row},${first.col})->(${second.row},${second.col})" else "Swipe dibatalkan")
        }
    }

    private fun findNearestPair(tiles: List<ScreenCaptureBridge.DetectedTile>): Pair<ScreenCaptureBridge.DetectedTile, ScreenCaptureBridge.DetectedTile>? {
        if (tiles.size < 2) return null
        var best: Pair<ScreenCaptureBridge.DetectedTile, ScreenCaptureBridge.DetectedTile>? = null
        var bestDist = Double.MAX_VALUE
        for (i in tiles.indices) {
            for (j in i + 1 until tiles.size) {
                val a = tiles[i]
                val b = tiles[j]
                val d = hypot((a.centerX - b.centerX).toDouble(), (a.centerY - b.centerY).toDouble())
                if (d < bestDist) {
                    bestDist = d
                    best = a to b
                }
            }
        }
        return best
    }

    private fun reconnectSession() {
        handler.removeCallbacks(botLoop)
        isPuzzlePhase = false
        isDispatchingGesture = false
        if (isRunning) handler.post(botLoop)
    }

    private fun updateStateLabel(extra: String = "") {
        val base = "C:${selectedColor.code} | ${speedMultiplier}x | Puz:$isPuzzlePhase"
        tvState.text = if (extra.isEmpty()) base else "$base | $extra"
    }

    override fun onDestroy() {
        handler.removeCallbacks(botLoop)
        captureBridge.destroy()
        panelView?.let { windowManager.removeView(it) }
        panelView = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
