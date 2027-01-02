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
        root.addView(tvInfo); root.addView(row); root.addView(row2); root.addView(rowSpeed); root.addView(btnOn); root.addView(btnStop)
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = 20; y = 120 }
        view = root; wm.addView(root, p); updateText()
    }
    private fun updateText() { tvInfo?.text = "Warna: $selectedColor • Speed: $speed\nCapture: ${if (captureOk) "OK" else "NO"}\nPuzzle: ${if (puzzleFound) "YA" else "TIDAK"} • ${if (isOn) "BOT JALAN" else "BOT OFF"}\nDebug: $debugMsg" }
    private fun colorOf(c: Int): String {
        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
        if (r < 40 && g < 40 && b < 40) return "?"
        if (r > 180 && g > 140 && b < 130) return "KUNING"
        if (r > 180 && g < 160 && b < 140 && r > g + 40) return "MERAH"
        if (g > 140 && r < 160 && g > r + 20 && g > b) return "HIJAU"
        if (b > 150 && r < 170 && b > r + 20 && b > g) return "BIRU"
        if (r > 150 && b > 140 && r > g && b > g) return "UNGU"
        if (r > 180 && g > 110 && b > 130 && r > g) return "PINK"
        return "?"
    }
    private fun checkPuzzle() {
        val bmp = latestBmp
        if (bmp == null || bmp.isRecycled) { updateText(); return }
        try {
            captureOk = true
            val W = bmp.width; val H = bmp.height
            val cols = 6; val rows = 7
            val left = (W * 0.05).toInt(); val right = (W * 0.95).toInt(); val top = (H * 0.58).toInt(); val bottom = (H * 0.94).toInt()
            val cw = (right - left) / cols; val ch = (bottom - top) / rows
            val grid = Array(rows) { Array(cols) { "?" } }
            var colorful = 0
            for (y in 0 until rows) for (x in 0 until cols) {
                val px = left + x * cw + cw / 2; val py = top + y * ch + (ch * 0.10).toInt()
                val col = colorOf(bmp.getPixel(px, py)); grid[y][x] = col; if (col != "?") colorful++
            }
            puzzleFound = colorful > 15
            debugMsg = "Warna kebaca $colorful/42"
            val delay = (1100 - speed * 10).coerceAtLeast(100).toLong()
            if (isOn && puzzleFound && System.currentTimeMillis() - lastSwipe > delay) {
                for (y in 0 until rows) for (x in 0 until cols - 2) {
                    val a = grid[y][x]; val b = grid[y][x+1]; val c = grid[y][x+2]
                    if (a != "?" && a == b && c != "?" && c != a) {
                        val sx = left + (x+2)*cw + cw/2f; val sy = top + y*ch + ch/2f
                        ErorAccessibilityService.instance?.doSwipe(sx, sy, sx - cw, sy); lastSwipe = System.currentTimeMillis(); updateText(); return
                    }
                    if (a != "?" && a == c && b != "?" && b != a) {
                        val sx = left + (x+1)*cw + cw/2f; val sy = top + y*ch + ch/2f
                        ErorAccessibilityService.instance?.doSwipe(sx, sy, sx + cw, sy); lastSwipe = System.currentTimeMillis(); updateText(); return
                    }
                }
                for (y in 0 until rows - 2) for (x in 0 until cols) {
                    val a = grid[y][x]; val b = grid[y+1][x]; val c = grid[y+2][x]
                    if (a != "?" && a == b && c != "?" && c != a) {
                        val sx = left + x*cw + cw/2f; val sy = top + (y+2)*ch + ch/2f
                        ErorAccessibilityService.instance?.doSwipe(sx, sy, sx, sy - ch); lastSwipe = System.currentTimeMillis(); updateText(); return
                    }
                }
                colorIdx = (colorIdx + 1) % colors.size; selectedColor = colors[colorIdx]
            }
            updateText()
        } catch (e: Exception) { debugMsg = "Error: ${e.message}"; updateText() }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_START_PROJECTION) { debugMsg = "Intent action salah: ${intent?.action}"; updateText(); return START_NOT_STICKY }
        val code = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_RESULT_DATA)
        if (code != -1) { debugMsg = "CODE $code, izin ditolak"; updateText(); return START_NOT_STICKY }
        if (data == null) { debugMsg = "DATA NULL, izin ga kebawa"; updateText(); return START_NOT_STICKY }
        try {
            try { virtualDisplay?.release() } catch (e: Exception) {}
            try { imageReader?.close() } catch (e: Exception) {}
            try { mediaProjection?.stop() } catch (e: Exception) {}
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = mgr.getMediaProjection(code, data)
            mediaProjection?.registerCallback(object : MediaProjection.Callback() {}, handler)
            val m = DisplayMetrics(); wm.defaultDisplay.getMetrics(m)
            imageReader = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 5)
            val bgThread = HandlerThread("cap").apply { start() }
            imageReader?.setOnImageAvailableListener({ reader ->
                try {
                    val img = reader.acquireNextImage() ?: return@setOnImageAvailableListener
                    val buf = img.planes[0].buffer
                    val b = Bitmap.createBitmap(img.width, img.height, Bitmap.Config.ARGB_8888); b.copyPixelsFromBuffer(buf); img.close()
                    latestBmp = b
                } catch (e: Exception) {}
            }, Handler(bgThread.looper))
            virtualDisplay = mediaProjection?.createVirtualDisplay("eror", m.widthPixels, m.heightPixels, m.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR or DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC, imageReader?.surface, null, null)
            captureOk = false; debugMsg = "VD OK, nunggu gambar..."
            updateText()
        } catch (e: Exception) { debugMsg = "Gagal bikin VD: ${e.message}"; updateText() }
        return START_NOT_STICKY
    }
    override fun onDestroy() { super.onDestroy(); handler.removeCallbacks(scanRunnable); try { view?.let { wm.removeView(it) } } catch (e: Exception) {}; view = null; virtualDisplay?.release(); imageReader?.close(); mediaProjection?.stop(); isOn = false; captureOk = false }
}
