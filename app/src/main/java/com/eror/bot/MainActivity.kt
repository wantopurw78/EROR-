package com.eror.bot

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var tvStatus: TextView
    private var projectionResultCode: Int = Activity.RESULT_CANCELED
    private var projectionData: Intent? = null

    private val mediaProjectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                projectionResultCode = result.resultCode
                projectionData = data
                tvStatus.text = "Izin OK -> Overlay melayang -> Masuk HAGO..."
                // 1. Melayang dulu
                dispatchProjectionToOverlay(result.resultCode, data)
                // 2. Tunggu 800ms biar overlay sempet muncul, baru langsung masuk HAGO
                Handler(Looper.getMainLooper()).postDelayed({
                    openHago()
                }, 800)
            } else {
                projectionResultCode = Activity.RESULT_CANCELED
                projectionData = null
                tvStatus.text = "Izin Rekam Layar dibatalkan."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }
        val title = TextView(this).apply {
            text = "EROR"
            textSize = 24f
        }
        tvStatus = TextView(this).apply {
            text = "Siapkan izin Overlay, Accessibility, dan Rekam Layar."
            setPadding(0, 16, 0, 32)
        }
        val btnOverlay = Button(this).apply {
            text = "Izin Overlay"
            setOnClickListener { requestOverlayPermission() }
        }
        val btnAccessibility = Button(this).apply {
            text = "Izin Accessibility"
            setOnClickListener { openAccessibilitySettingsForService() }
        }
        val btnScreenCapture = Button(this).apply {
            text = "Izin Rekam Layar (MediaProjection)"
            setOnClickListener { requestMediaProjection() }
        }
        val btnStartEror = Button(this).apply {
            text = "START EROR"
            setOnClickListener { startOverlayService() }
        }
        val btnStop = Button(this).apply {
            text = "STOP"
            setOnClickListener { stopOverlayService() }
        }
        root.addView(title)
        root.addView(tvStatus)
        root.addView(btnOverlay)
        root.addView(btnAccessibility)
        root.addView(btnScreenCapture)
        root.addView(btnStartEror)
        root.addView(btnStop)
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        val accOk = isAccessibilityServiceEnabled()
        val projOk = projectionResultCode == Activity.RESULT_OK && projectionData != null
        // Jangan timpa status kalau lagi proses masuk HAGO
        if (tvStatus.text.toString().contains("Masuk HAGO")) return
        tvStatus.text =
            "Overlay: ${if (overlayOk) "OK" else "BELUM"} | " +
                "Accessibility: ${if (accOk) "OK" else "BELUM"} | " +
                "Rekam Layar: ${if (projOk) "OK" else "BELUM"}"
    }

    private fun openHago() {
        // Coba buka HAGO, kalau ga ada, buka Play Store HAGO
        val pkg = "com.yy.hiyo"
        val launch = packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(launch)
        } else {
            Toast.makeText(this, "HAGO ga ketemu, buka HAGO manual ya", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestOverlayPermission() {
        if (Settings.canDrawOverlays(this)) {
            refreshStatus()
            return
        }
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
        Toast.makeText(this, "Aktifkan izin Overlay untuk EROR", Toast.LENGTH_LONG).show()
    }

    private fun openAccessibilitySettingsForService() {
        val componentName = ComponentName(this, ErorAccessibilityService::class.java)
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            putExtra(":settings:fragment_args_key", componentName.flattenToString())
        }
        startActivity(intent)
        Toast.makeText(this, "Cari & aktifkan layanan EROR", Toast.LENGTH_LONG).show()
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        if (ErorAccessibilityService.instance != null) return true
        val expectedFlat = ComponentName(this, ErorAccessibilityService::class.java).flattenToString()
        val expectedShort = ComponentName(this, ErorAccessibilityService::class.java).flattenToShortString()
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { entry ->
            entry.equals(expectedFlat, ignoreCase = true) ||
                entry.equals(expectedShort, ignoreCase = true)
        }
    }

    private fun requestMediaProjection() {
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun dispatchProjectionToOverlay(resultCode: Int, data: Intent) {
        if (!Settings.canDrawOverlays(this)) {
            requestOverlayPermission()
            return
        }
        val intent = Intent(this, OverlayService::class.java).apply {
            action = OverlayService.ACTION_START_PROJECTION
            putExtra(OverlayService.EXTRA_RESULT_CODE, resultCode)
            putExtra(OverlayService.EXTRA_RESULT_DATA, data)
        }
        startServiceCompat(intent)
    }

    private fun startOverlayService() {
        if (!Settings.canDrawOverlays(this)) {
            requestOverlayPermission()
            return
        }
        // START sama aja kayak IZIN sekarang: minta rekam, terus melayang, terus masuk HAGO
        if (projectionResultCode != Activity.RESULT_OK || projectionData == null) {
            Toast.makeText(this, "Pilih Seluruh Layar -> Mulai sekarang, nanti melayang + masuk HAGO", Toast.LENGTH_LONG).show()
            requestMediaProjection()
            return
        }
        dispatchProjectionToOverlay(projectionResultCode, projectionData!!)
        Handler(Looper.getMainLooper()).postDelayed({ openHago() }, 800)
        tvStatus.text = "OverlayService berjalan."
    }

    private fun stopOverlayService() {
        stopService(Intent(this, OverlayService::class.java))
        projectionResultCode = Activity.RESULT_CANCELED
        projectionData = null
        tvStatus.text = "OverlayService dihentikan."
    }

    private fun startServiceCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
