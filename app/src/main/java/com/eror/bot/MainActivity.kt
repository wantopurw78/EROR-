package com.eror.bot

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var tvStatus: TextView
    private val mediaProjectionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            if (result.resultCode == Activity.RESULT_OK && data != null) {
                val intent = Intent(this, OverlayService::class.java).apply {
                    action = OverlayService.ACTION_START_PROJECTION
                    putExtra(OverlayService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(OverlayService.EXTRA_RESULT_DATA, data)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
                tvStatus.text = "Izin OK -> Buka HAGO..."
                // LANGSUNG MASUK HAGO!
                openHago()
            } else {
                tvStatus.text = "Izin Rekam Layar dibatalkan."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 64, 48, 48) }
        val title = TextView(this).apply { text = "EROR"; textSize = 24f }
        tvStatus = TextView(this).apply { text = "Tekan START EROR, langsung masuk HAGO."; setPadding(0, 16, 0, 32) }
        val btnStart = Button(this).apply { text = "START EROR"; setOnClickListener { startErorFlow() } }
        val btnStop = Button(this).apply { text = "STOP"; setOnClickListener { stopService(Intent(this@MainActivity, OverlayService::class.java)); tvStatus.text = "OverlayService dihentikan." } }
        root.addView(title); root.addView(tvStatus); root.addView(btnStart); root.addView(btnStop)
        setContentView(root)
    }

    private fun openHago() {
        val pkgs = listOf("com.yy.hago", "com.hago.play", "com.yy.hago.lite")
        for (pkg in pkgs) {
            val launch = packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                Toast.makeText(this, "Masuk HAGO...", Toast.LENGTH_SHORT).show()
                return
            }
        }
        Toast.makeText(this, "HAGO ga ketemu, buka HAGO manual ya", Toast.LENGTH_LONG).show()
    }

    private fun startErorFlow() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            Toast.makeText(this, "Aktifkan Overlay, lalu START lagi.", Toast.LENGTH_LONG).show(); return
        }
        if (!isAccessibilityServiceEnabled()) {
            val cn = ComponentName(this, ErorAccessibilityService::class.java)
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply { putExtra(":settings:fragment_args_key", cn.flattenToString()) })
            Toast.makeText(this, "Aktifkan Accessibility EROR, lalu START lagi.", Toast.LENGTH_LONG).show(); return
        }
        val baseIntent = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(baseIntent) else startService(baseIntent)
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        Toast.makeText(this, "Pilih SELURUH LAYAR, lalu START langsung masuk HAGO.", Toast.LENGTH_LONG).show()
        mediaProjectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        if (ErorAccessibilityService.instance != null) return true
        val expectedFlat = ComponentName(this, ErorAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.equals(expectedFlat, ignoreCase = true) }
    }
}
