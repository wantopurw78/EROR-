package com.eror.bot

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat

class OverlayService : Service() {
    companion object {
        const val ACTION_START_PROJECTION = "START_PROJ"
        const val EXTRA_RESULT_CODE = "RC"
        const val EXTRA_RESULT_DATA = "DATA"
        var isOn = false
        var selectedColor = "UNGU"
        val colors = listOf("UNGU","PINK","MERAH","HIJAU","BIRU","KUNING")
        var colorIdx = 0
        var speed = 50
    }
    private lateinit var wm: WindowManager
    private var view: LinearLayout? = null
    private var tvInfo: TextView? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val handler = Handler(Looper.getMainLooper())
    private var captureOk = false
    private var puzzleFound = false
    private var lastSwipe = 0L
    private var debugMsg = "Belum ada izin"
    @Volatile private var latestBmp: Bitmap? = null
    private val scanRunnable = object : Runnable { override fun run() { checkPuzzle(); handler.postDelayed(this, 800) } }
    private var miniView: TextView? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var miniParams: WindowManager.LayoutParams? = null
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() { super.onCreate(); wm = getSystemService(WINDOW_SERVICE) as WindowManager; startFg(); showPanel(); handler.post(scanRunnable) }
    private fun startFg() {
        val ch = "eror"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel(ch, "EROR", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, NotificationCompat.Builder(this, ch).setContentTitle("EROR Jalan").setContentText("Bot aktif").setSmallIcon(android.R.drawable.ic_dialog_info).build())
    }
    private fun showPanel() {
        if (view != null) return
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#DD000000")); setPadding(16, 12, 16, 12) }
        tvInfo = TextView(this).apply { text = "EROR SIAP"; setTextColor(Color.WHITE); textSize = 12f }
        val btnX = Button(this).apply { text = "X - KECILIN"; textSize = 10f; setOnClickListener { minimizePanel() } }
        fun cBtn(n: String) = Button(this@OverlayService).apply { text = n; textSize = 10f; setOnClickListener { selectedColor = n; colorIdx = colors.indexOf(n).coerceAtLeast(0); updateText() } }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; addView(cBtn("UNGU")); addView(cBtn("PINK")); addView(cBtn("MERAH")); addView(cBtn("HIJAU")) }
        val btnBom = Button(this@OverlayService).apply { text = "BOM"; textSize = 10f; setOnClickListener { selectedColor = "BOM"; updateText() } }
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; addView(cBtn("BIRU")); addView(cBtn("KUNING")); addView(btnBom) }
        val btnSpeedMin = Button(this@OverlayService).apply { text = "SPEED -"; textSize = 10f; setOnClickListener { speed = (speed - 10).coerceAtLeast(1); updateText() } }
        val btnSpeedPlus = Button(this@OverlayService).apply { text = "SPEED +"; textSize = 10f; setOnClickListener { speed = (speed + 10).coerceAtMost(100); updateText() } }
        val btnSpeedMax = Button(this@OverlayService).apply { text = "SPEED 100"; textSize = 10f; setOnClickListener { speed = 100; updateText() } }
        val rowSpeed = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; addView(btnSpeedMin); addView(btnSpeedPlus); addView(btnSpeedMax) }
        val btnOn = Button(this@OverlayService).apply { text = "ON"; setOnClickListener { isOn = !isOn; text = if (isOn) "OFF" else "ON"; updateText() } }
        val btnStop = Button(this@OverlayService).apply { text = "STOP"; setOnClickListener { stopSelf() } }
        root.addView(btnX); root.addView(tvInfo); root.addView(row); root.addView(row2); root.addView(rowSpeed); root.addView(btnOn); root.addView(btnStop)
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = 20; y = 120 }
        panelParams = p
        view = root; wm.addView(root, p); updateText()
        makeMiniButton()
    }
    private fun makeMiniButton() {
        if (miniView != null) return
        val mini = TextView(this).apply {
            text = "E"
            setTextColor(Color.WHITE); textSize = 18f; gravity = Gravity.CENTER
            val bg = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(Color.RED) }
            background = bg
            setPadding(30, 30, 30, 30)
        }
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
        mini.setOnTouchListener { _, ev ->
            when (ev.action) {
                android.view.MotionEvent.ACTION_DOWN -> { sx = miniParams?.x ?: 0; sy = miniParams?.y ?: 0; tx = ev.rawX; ty = ev.rawY; moved = false; true }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(ev.rawX - tx) > 10 || kotlin.math.abs(ev.rawY - ty) > 10) moved = true
                    miniParams?.x = sx + (ev.rawX - tx).toInt(); miniParams?.y = sy + (ev.rawY - ty).toInt()
                    try { wm.updateViewLayout(mini, miniParams) } catch (e: Exception) {}
                    true
                }
                android.view.MotionEvent.ACTION_UP -> { if (!moved) maximizePanel(); true }
                else -> false
            }
        }
        miniView = mini
        miniParams = WindowManager.LayoutParams(120, 120
