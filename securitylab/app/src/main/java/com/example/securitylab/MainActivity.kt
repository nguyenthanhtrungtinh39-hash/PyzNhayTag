package com.example.securitylab

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private var overlayView: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createChannel()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        val status = TextView(this).apply { textSize = 16f }
        fun refresh() {
            status.text = "Overlay permission: " +
                if (Settings.canDrawOverlays(this)) "GRANTED" else "NOT GRANTED"
        }
        val grant = Button(this).apply {
            text = "Open overlay permission settings"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")))
            }
        }
        val show = Button(this).apply {
            text = "Show demo overlay"
            setOnClickListener { showOverlay() }
        }
        val hide = Button(this).apply {
            text = "Close overlay"
            setOnClickListener { removeOverlay() }
        }
        layout.addView(status)
        layout.addView(grant)
        layout.addView(show)
        layout.addView(hide)
        setContentView(layout)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        // Permission state is refreshed when returning from Android Settings.
        window.decorView.post {
            val root = window.decorView as? android.view.ViewGroup
            (root?.getChildAt(0) as? LinearLayout)?.let { container ->
                (container.getChildAt(0) as? TextView)?.text =
                    "Overlay permission: " +
                    if (Settings.canDrawOverlays(this)) "GRANTED" else "NOT GRANTED"
            }
        }
    }

    private fun showOverlay() {
        if (!Settings.canDrawOverlays(this)) return
        if (overlayView != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val view = TextView(this).apply {
            text = "Security Lab demo overlay  •  tap CLOSE in app"
            textSize = 15f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(35, 45, 60))
            setPadding(28, 22, 28, 22)
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = 120 }
        wm.addView(view, params)
        overlayView = view
    }

    private fun removeOverlay() {
        overlayView?.let {
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(it)
        }
        overlayView = null
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("security_lab", "Security Lab",
                NotificationManager.IMPORTANCE_DEFAULT)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        removeOverlay()
        super.onDestroy()
    }
}
