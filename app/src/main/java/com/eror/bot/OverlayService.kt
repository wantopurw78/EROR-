package com.eror.bot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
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

    private val scanRunnable = object : Runnable {
        override fun run() {
            checkPuzzle()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startFg()
        showPanel()
        handler.post(scanRunnable)
    }
    private fun startFg() {
        val ch = "eror"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel(ch, "EROR", NotificationManager.IMPORTANCE_LOW))
        val n: Notification = NotificationCompat.Builder(this, ch).setContentTitle("EROR Jalan").setContentText("Bot aktif").setSmallIcon(android.R.drawable.ic_dialog_info).build()
        startForeground(1, n)
    }
    private fun showPanel() {
        if (view != null) return
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#DD000000")); setPadding(16, 12, 16, 12) }
        tvInfo = TextView(this).apply { text = "Warna: UNGU\nCapture: NO\nPuzzle: TIDAK"; setTextColor(Color.WHITE); textSize = 13f }
        fun colorBtn(name: String): Button = Button(this).apply { text = name; textSize = 10f; setPadding(8, 4, 8, 4); setOnClickListener { selectedColor = name; updateText() } }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; addView(colorBtn("UNGU")); addView(colorBtn("PINK")); addView(colorBtn("MERAH")); addView(colorBtn("HIJAU")) }
        val btnOn = Button(this).apply { text = "ON"; setOnClickListener { isOn = !isOn; text = if (isOn) "OFF" else "ON"; updateText() } }
        val btnStop = Button(this).apply { text = "STOP"; setOnClickListener { stopSelf() } }
        root.addView(tvInfo); root.addView(row); root.addView(btnOn); root.addView(btnStop)
        // INI KUNCINYA: WRAP_CONTENT, jadi kecil, ga nutupin Hago!
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = 20; y = 120 }
        view = root
        wm.addView(root, params)
    }
    private fun updateText() { tvInfo?.text = "Warna: $selectedColor\nCapture: ${if (captureOk) "OK" else "NO"}\nPuzzle: ${if (puzzleFound) "YA" else "TIDAK"} • ${if (isOn) "BOT JALAN" else "BOT OFF"}" }
    private fun checkPuzzle() {
        val r = imageReader ?: run { updateText(); return }
        try {
            val img = r.acquireLatestImage() ?: run { updateText(); return }
            val planes = img.planes; val buf = planes[0].buffer; val rowStride = planes[0].rowStride; val pixStride = planes[0].pixelStride
            val w = img.width; val h = img.height
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(buf); img.close()
            captureOk = true
            // Hitung piksel warna-warni di tengah layar (papan puzzle)
            var colorful = 0; var total = 0
            for (y in h/3 until h*2/3 step 8) { for (x in w/4 until w*3/4 step 8) {
                val c = bmp.getPixel(x, y); val rr = Color.red(c); val gg = Color.green(c); val bb = Color.blue(c)
                if (rr > 80 || gg > 80 || bb > 80) { if (kotlin.math.abs(rr-gg) > 30 || kotlin.math.abs(gg-bb) > 30) colorful++ }
                total++
            }}
            puzzleFound = colorful > total * 0.15
            if (isOn && puzzleFound) { ErorAccessibilityService.instance?.doClickCenter() }
            updateText()
        } catch (e: Exception) { updateText() }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START_PROJECTION) {
            val code = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
            val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_RESULT_DATA)
            if (code != -1 && data != null) {
                val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjection = mgr.getMediaProjection(code, data)
                val metrics = DisplayMetrics(); wm.defaultDisplay.getMetrics(metrics)
                imageReader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2)
                virtualDisplay = mediaProjection?.createVirtualDisplay("eror", metrics.widthPixels, metrics.heightPixels, metrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader?.surface, null, null)
                captureOk = true
            }
        }
        return START_STICKY
    }
    override fun onDestroy() { super.onDestroy(); handler.removeCallbacks(scanRunnable); try { view?.let { wm.removeView(it) } } catch (e: Exception) {}; virtualDisplay?.release(); imageReader?.close(); mediaProjection?.stop(); isOn = false }
}
