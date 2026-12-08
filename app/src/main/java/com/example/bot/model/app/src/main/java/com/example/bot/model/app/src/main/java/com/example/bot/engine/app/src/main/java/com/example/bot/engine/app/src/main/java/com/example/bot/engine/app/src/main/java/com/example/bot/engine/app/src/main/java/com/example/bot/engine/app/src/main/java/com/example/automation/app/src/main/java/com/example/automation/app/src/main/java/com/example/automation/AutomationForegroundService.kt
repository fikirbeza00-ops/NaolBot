package com.example.automation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.NaolStudioApplication
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AutomationForegroundService : Service() {

    private var windowManager: WindowManager? = null
    private var floatingView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_EMERGENCY_STOP -> {
                (application as? NaolStudioApplication)?.botEngine?.emergencyStop("Emergency stop triggered from notification/overlay")
                removeFloatingControls()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_HIDE_OVERLAY -> {
                removeFloatingControls()
            }
            ACTION_SHOW_OVERLAY -> {
                showFloatingControlsIfAuthorized()
            }
            else -> {
                val notification = buildNotification("Engine Ready - User Controlled")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
                _isRunning.value = true
                if (intent?.getBooleanExtra(EXTRA_ENABLE_OVERLAY, false) == true) {
                    showFloatingControlsIfAuthorized()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        removeFloatingControls()
        _isRunning.value = false
        _isOverlayVisible.value = false
    }

    private fun showFloatingControlsIfAuthorized() {
        if (!Settings.canDrawOverlays(this)) return
        if (floatingView != null) return

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 180
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(20, 14, 20, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6131720"))
                cornerRadius = 32f
                setStroke(2, Color.parseColor("#F4B942"))
            }
        }

        val label = TextView(this).apply {
            text = "NAOL BOT"
            setTextColor(Color.parseColor("#F4B942"))
            textSize = 11f
            setPadding(0, 0, 14, 0)
        }

        val pauseBtn = Button(this).apply {
            text = "PAUSE"
            textSize = 10f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E3A5F"))
            setOnClickListener {
                (application as? NaolStudioApplication)?.botEngine?.pauseOrResumeToggle()
            }
        }

        val stopBtn = Button(this).apply {
            text = "STOP"
            textSize = 10f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#C62828"))
            setOnClickListener {
                (application as? NaolStudioApplication)?.botEngine?.emergencyStop("Overlay emergency stop")
                removeFloatingControls()
                stopSelf()
            }
        }

        container.addView(label)
        container.addView(pauseBtn)
        container.addView(stopBtn)

        runCatching {
            wm.addView(container, params)
            floatingView = container
            _isOverlayVisible.value = true
        }
    }

    private fun removeFloatingControls() {
        floatingView?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        floatingView = null
        _isOverlayVisible.value = false
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, AutomationForegroundService::class.java).apply {
                action = ACTION_EMERGENCY_STOP
            },
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_emergency_stop), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_description)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "naol_automation_engine"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.example.automation.START"
        const val ACTION_EMERGENCY_STOP = "com.example.automation.EMERGENCY_STOP"
        const val ACTION_SHOW_OVERLAY = "com.example.automation.SHOW_OVERLAY"
        const val ACTION_HIDE_OVERLAY = "com.example.automation.HIDE_OVERLAY"
        const val EXTRA_ENABLE_OVERLAY = "enable_overlay"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isOverlayVisible = MutableStateFlow(false)
        val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

        fun startService(context: Context, enableOverlay: Boolean) {
            val intent = Intent(context, AutomationForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ENABLE_OVERLAY, enableOverlay)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            context.stopService(Intent(context, AutomationForegroundService::class.java))
            _isRunning.value = false
            _isOverlayVisible.value = false
        }
    }
}
