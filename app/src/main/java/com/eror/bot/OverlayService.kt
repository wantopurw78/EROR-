package com.eror.bot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat

class OverlayService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val ACTION_START_PROJECTION = "com.eror.bot.START_PROJECTION"
        const val ACTION_STOP = "com.eror.bot.STOP_OVERLAY"
    }
    private lateinit var windowManager: WindowManager
    private var overlayView: LinearLayout? = null
    private var captureBridge: ScreenCaptureBridge? = null
    private lateinit var tvStatus: TextView
    private lateinit var tvCapture: TextView
    private lateinit var tvPuzzle: TextView
    private lateinit var btnToggle: Button
    private lateinit var btnStop: Button
    private val handler = Handler(Looper.getMainLooper())
    private var isAutoOn = false
    private var selectedColor = 1
    private var isRunning = false
    private val colorNames = mapOf(1 to "UNGU", 2 to "PINK", 3 to "MERAH", 4 to "HIJAU", 5 to "BIRU", 6 to "KUNING")
    private val scanRunnable = object : Runnable {
        override fun run() {
            if (isRunning) {
                try { updateStatus() } catch (e: Exception) {}
                if (isAutoOn) { try { doAutoScan() } catch (e: Exception) {} }
                handler.postDelayed(this, 500)
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(1, buildNotification())
            }
        } catch (e: Exception) {
            Log.e("EROR", "startForeground gagal: $e")
            // Tetep lanjut, jangan mati, biar overlay tetep muncul
        }
        // MELAYANG DULUAN DI onCreate, jangan nunggu data rekaman!
        try { setupOverlay() } catch (e: Exception) { Log.e("EROR", "setupOverlay gagal: $e") }
        isRunning = true
        handler.post(scanRunnable)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        // Kalau overlay kehapus, bikin lagi
        if (overlayView == null) {
            try { setupOverlay() } catch (e: Exception) {}
            isRunning = true
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != 0 && resultData != null) {
            // PENTING: Kalau bridge crash, JANGAN ikut matiin overlay!
            try {
                captureBridge?.destroy()
                captureBridge = ScreenCaptureBridge(this)
                captureBridge?.start(resultCode, resultData)
                tvStatus.text = "EROR SIAP - Rekam OK"
            } catch (e: Exception) {
                Log.e("EROR", "Bridge crash, tapi overlay tetep jalan: $e")
                tvStatus.text = "Bridge ERROR: ${e.message}"
                captureBridge = null
            }
        }
        return START_STICKY
    }
    private fun setupOverlay() {
        if (overlayView != null) return
        overlayView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#CC111111"))
            setPadding(20, 20, 20, 20)
        }
        tvStatus = TextView(this).apply { text = "EROR SIAP"; setTextColor(Color.WHITE); textSize = 14f }
        tvCapture = TextView(this).apply { text = "Capture: NO"; setTextColor(Color.YELLOW); textSize = 12f }
        tvPuzzle = TextView(this).apply { text = "Puzzle: -"; setTextColor(Color.YELLOW); textSize = 12f }
        btnToggle = Button(this).apply { text = "OFF" }
        btnStop = Button(this).apply { text = "STOP" }
        val colorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 1..6) {
            val b = Button(this).apply {
                text = colorNames[i]
                textSize = 9f
                setOnClickListener { selectedColor = i; tvStatus.text = "Warna: ${colorNames[i]}" }
            }
            colorRow.addView(b)
        }
        btnToggle.setOnClickListener {
            isAutoOn = !isAutoOn
            btnToggle.text = if (isAutoOn) "ON" else "OFF"
            tvStatus.text = if (isAutoOn) "AUTO JALAN: ${colorNames[selectedColor]}" else "AUTO MATI"
        }
        btnStop.setOnClickListener { stopSelf() }
        overlayView!!.addView(tvStatus)
        overlayView!!.addView(tvCapture)
        overlayView!!.addView(tvPuzzle)
        overlayView!!.addView(colorRow)
        overlayView!!.addView(btnToggle)
        overlayView!!.addView(btnStop)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 20; y = 200 }
        var startX = 0; var startY = 0; var touchX = 0f; var touchY = 0f
        overlayView!!.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { startX = params.x; startY = params.y; touchX = event.rawX; touchY = event.rawY; true }
                MotionEvent.ACTION_MOVE -> { params.x = startX + (event.rawX - touchX).toInt(); params.y = startY + (event.rawY - touchY).toInt(); try { windowManager.updateViewLayout(overlayView, params) } catch (e: Exception) {}; true }
                else -> false
            }
        }
        windowManager.addView(overlayView, params)
    }
    private fun updateStatus() {
        val ready = try { captureBridge?.isReady() == true } catch (e: Exception) { false }
        tvCapture.text = "Capture: ${if (ready) "OK" else "NO"}"
        val hasBomb = try { captureBridge?.hasBombHint() == true } catch (e: Exception) { false }
        tvPuzzle.text = "Puzzle: ${if (hasBomb) "YA - BOMB?" else "TIDAK"}"
    }
    private fun doAutoScan() {
        val bridge = captureBridge ?: return
        if (!bridge.isReady()) return
        if (bridge.hasBombHint()) return
        val tiles = bridge.scanBoard(selectedColor)
        if (tiles.size >= 2) {
            val f = tiles[0]; val s = tiles[1]
            val i1 = Intent("com.eror.bot.TAP").apply { putExtra("x", f.centerX); putExtra("y", f.centerY) }
            sendBroadcast(i1)
            handler.postDelayed({
                val i2 = Intent("com.eror.bot.TAP").apply { putExtra("x", s.centerX); putExtra("y", s.centerY) }
                sendBroadcast(i2)
            }, 250)
        }
    }
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel("eror", "EROR", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NotificationManager::class.java)).createNotificationChannel(ch)
        }
    }
    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, "eror")
            .setContentTitle("EROR Jalan").setContentText("Overlay aktif")
            .setSmallIcon(android.R.drawable.ic_dialog_info).build()
    }
    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        handler.removeCallbacks(scanRunnable)
        try { overlayView?.let { windowManager.removeView(it) } } catch (e: Exception) {}
        overlayView = null
        try { captureBridge?.destroy() } catch (e: Exception) {}
        captureBridge = null
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
