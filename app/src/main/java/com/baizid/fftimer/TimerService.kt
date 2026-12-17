package com.baizid.fftimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.media.RingtoneManager
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat

class TimerService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var pill: TextView? = null
    private var pillParams: WindowManager.LayoutParams? = null
    private var tickCount = 0
    private var sawFreeFire = false
    private var awayChecks = 0
    private var finished = false
    private var appliedSize = -1
    private var appliedRed = false

    private val ticker = object : Runnable {
        override fun run() {
            if (finished) return
            val elapsed = Prefs.elapsedSec(this@TimerService)
            pill?.text = Prefs.formatClock(elapsed)
            applyPillStyle(elapsed)
            checkWarnings(elapsed)
            tickCount++
            if (tickCount % 5 == 0) checkGameExit()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finish(save = true)
            return START_NOT_STICKY
        }
        Prefs.start(this)
        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        addOverlay()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        removeOverlay()
        super.onDestroy()
    }

    private fun finish(save: Boolean) {
        if (finished) return
        finished = true
        handler.removeCallbacks(ticker)
        if (save) Prefs.stop(this)
        removeOverlay()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Light touch: only restyles the pill when size or red state changes. */
    private fun applyPillStyle(elapsed: Long) {
        val view = pill ?: return
        val size = Prefs.sizeIndex(this)
        // Last 10 minutes (from 1h50m) the timer turns red.
        val red = elapsed >= Prefs.WARN_110_SEC
        if (size == appliedSize && red == appliedRed) return
        appliedSize = size
        appliedRed = red
        view.textSize = Prefs.sizeTextSp[size]
        view.setPadding(Prefs.sizePadH[size], Prefs.sizePadV[size],
            Prefs.sizePadH[size], Prefs.sizePadV[size])
        (view.background as? GradientDrawable)?.setColor(
            if (red) 0xFFD32F2F.toInt()
            else Prefs.colorValues[Prefs.colorIndex(this)].toInt()
        )
    }

    /** Sound + vibration signal; short so gameplay is not disturbed. */
    private fun signal() {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(this, uri)?.play()
        } catch (e: Exception) { }
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                    ?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 250, 150, 250), -1)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(longArrayOf(0, 250, 150, 250), -1)
            }
        } catch (e: Exception) { }
    }

    // ---- warnings -------------------------------------------------------

    private fun checkWarnings(elapsed: Long) {
        if (elapsed >= Prefs.WARN_110_SEC && !Prefs.warned110(this)) {
            Prefs.setWarned110(this)
            alert(
                id = 110,
                title = "আর মাত্র ১০ মিনিট বাকি",
                text = "২ ঘণ্টা হতে ১০ মিনিট বাকি। এখন গেম থেকে বের হয়ে যান, না হলে ২ ঘণ্টার বিরতি আসবে।"
            )
        } else if (elapsed >= Prefs.WARN_90_SEC && !Prefs.warned90(this)) {
            Prefs.setWarned90(this)
            alert(
                id = 90,
                title = "৯০ মিনিট হয়ে গেছে",
                text = "টানা ৯০ মিনিট খেলছেন। ২ ঘণ্টা হতে আর ৩০ মিনিট বাকি।"
            )
        }
    }

    private fun alert(id: Int, title: String, text: String) {
        val open = PendingIntent.getActivity(
            this, id,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(id, notification)
        signal()
    }

    // ---- auto reset when leaving Free Fire (needs Usage Access) ---------

    private fun checkGameExit() {
        val foreground = foregroundPackage() ?: return
        if (foreground in FREE_FIRE_PACKAGES) {
            sawFreeFire = true
            awayChecks = 0
            return
        }
        if (!sawFreeFire) return
        if (foreground == packageName) return
        awayChecks++
        // About 15 seconds away from the game counts as exited.
        if (awayChecks >= 3) finish(save = true)
    }

    private fun foregroundPackage(): String? {
        return try {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return null
            val now = System.currentTimeMillis()
            val stats = usm.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY, now - 120_000L, now
            )
            if (stats.isNullOrEmpty()) null
            else stats.maxByOrNull { it.lastTimeUsed }?.packageName
        } catch (e: Exception) {
            null
        }
    }

    // ---- floating pill ---------------------------------------------------

    private fun addOverlay() {
        if (pill != null) return
        if (!Settings.canDrawOverlays(this)) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 48f
            setColor(Prefs.colorValues[Prefs.colorIndex(this@TimerService)].toInt())
        }
        val view = TextView(this).apply {
            text = Prefs.formatClock(Prefs.elapsedSec(this@TimerService))
            setTextColor(Color.WHITE)
            val size = Prefs.sizeIndex(this@TimerService)
            textSize = Prefs.sizeTextSp[size]
            setPadding(Prefs.sizePadH[size], Prefs.sizePadV[size],
                Prefs.sizePadH[size], Prefs.sizePadV[size])
            background = bg
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 120
        }
        pillParams = params

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    try { wm.updateViewLayout(view, params) } catch (e: Exception) { }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = kotlin.math.abs(event.rawX - downX) +
                        kotlin.math.abs(event.rawY - downY)
                    if (moved < 24f) {
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(view, params)
            pill = view
        } catch (e: Exception) {
            pill = null
        }
    }

    private fun removeOverlay() {
        val view = pill ?: return
        try { windowManager?.removeView(view) } catch (e: Exception) { }
        pill = null
    }

    // ---- notifications ---------------------------------------------------

    private fun createChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_TIMER, "টাইমার চলছে", NotificationManager.IMPORTANCE_LOW
            )
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERTS, "সতর্কবার্তা", NotificationManager.IMPORTANCE_HIGH
            ).apply { enableVibration(true) }
        )
    }

    private fun buildForegroundNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, TimerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("FF TIMER চলছে")
            .setContentText("২ ঘণ্টা হওয়ার ১০ মিনিট আগে সতর্ক করা হবে।")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(R.drawable.ic_launcher, "বন্ধ করো", stop)
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.baizid.fftimer.STOP"
        private const val NOTIF_ID = 1
        private const val CHANNEL_TIMER = "ff_timer_running"
        private const val CHANNEL_ALERTS = "ff_timer_alerts"
        private val FREE_FIRE_PACKAGES = setOf(
            "com.dts.freefireth",
            "com.dts.freefiremax"
        )

        fun start(context: Context) {
            val intent = Intent(context, TimerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, TimerService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}
