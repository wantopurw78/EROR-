package com.eror.bot

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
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
                openHago()
            } else tvStatus.text = "Izin Rekam Layar dibatalkan."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK); setPadding(48, 80, 48, 48); gravity = Gravity.CENTER_HORIZONTAL }
        val title = TextView(this).apply { text = "EROR"; textSize = 42f; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
        val sub = TextView(this).apply { text = "AUTO BOT • HAGO"; textSize = 13f; setTextColor(Color.parseColor("#AAAAAA")); gravity = Gravity.CENTER; setPadding(0, 0, 0, 40) }
        tvStatus = TextView(this).apply { text = "Tekan START, langsung masuk HAGO."; setTextColor(Color.parseColor("#CCCCCC")); textSize = 14f; gravity = Gravity.CENTER; setPadding(0, 0, 0, 40) }
        val btnStart = Button(this).apply { text = "START EROR"; setBackgroundColor(Color.WHITE); setTextColor(Color.BLACK); textSize = 18f; setOnClickListener { startErorFlow() } }
        val btnStop = Button(this).apply { text = "STOP"; setBackgroundColor(Color.parseColor("#222222")); setTextColor(Color.WHITE); setOnClickListener { stopService(Intent(this@MainActivity, OverlayService::class.java)); tvStatus.text = "Overlay dihentikan." } }
        root.addView(title); root.addView(sub); root.addView(tvStatus); root.addView(btnStart); root.addView(btnStop)
        setContentView(root)
    }

    private fun openHago() {
        try {
            val apps = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
            for (app in apps) {
                val label = packageManager.getApplicationLabel(app).toString()
                if (label.lowercase().contains("hago")) {
                    val launch = packageManager.getLaunchIntentForPackage(app.packageName)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(launch)
                        Toast.makeText(this, "Masuk $label...", Toast.LENGTH_SHORT).show()
                        return
                    }
                }
            }
        } catch (e: Exception) {}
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
            Toast.makeText(this, "Aktifkan Accessibility, lalu START lagi.", Toast.LENGTH_LONG).show(); return
        }
        val base = Intent(this, OverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(base) else startService(base)
        val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        Toast.makeText(this, "Pilih SELURUH LAYAR.", Toast.LENGTH_LONG).show()
        mediaProjectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        if (ErorAccessibilityService.instance != null) return true
        val expected = ComponentName(this, ErorAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}
