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
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat

class TimerService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var pill: TextView? = null
    private var overlayRoot: LinearLayout? = null
    private var menuRow: LinearLayout? = null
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
        val bgColor = if (red) 0xFFD32F2F.toInt()
            else Prefs.colorValues[Prefs.colorIndex(this)].toInt()
        (view.background as? GradientDrawable)?.apply {
            setColor(bgColor)
            setStroke(3, 0xFFC9A227.toInt())
        }
        view.setTextColor(if (bgColor == 0xFFC9A227.toInt()) Color.BLACK else 0xFFE8C766.toInt())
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
        val warn1 = Prefs.warn1Min(this)
        val warn2 = Prefs.warn2Min(this)
        if (elapsed >= warn2 * 60L && !Prefs.warned110(this)) {
            Prefs.setWarned110(this)
            val left = (120 - warn2).coerceAtLeast(0)
            alert(
                id = 110,
                title = "আর মাত্র $left মিনিট বাকি",
                text = "২ ঘণ্টা হতে $left মিনিট বাকি। এখন গেম থেকে বের হয়ে যান, না হলে ২ ঘণ্টার বিরতি আসবে।"
            )
        } else if (elapsed >= warn1 * 60L && !Prefs.warned90(this)) {
            Prefs.setWarned90(this)
            val left = (120 - warn1).coerceAtLeast(0)
            alert(
                id = 90,
                title = "$warn1 মিনিট হয়ে গেছে",
                text = "টানা $warn1 মিনিট খেলছেন। ২ ঘণ্টা হতে আর $left মিনিট বাকি।"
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
        if (overlayRoot != null) return
        if (!Settings.canDrawOverlays(this)) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 48f
            setColor(Prefs.colorValues[Prefs.colorIndex(this@TimerService)].toInt())
            setStroke(3, 0xFFC9A227.toInt())
        }
        val view = TextView(this).apply {
            text = Prefs.formatClock(Prefs.elapsedSec(this@TimerService))
            setTextColor(0xFFE8C766.toInt())
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            val size = Prefs.sizeIndex(this@TimerService)
            textSize = Prefs.sizeTextSp[size]
            setPadding(Prefs.sizePadH[size], Prefs.sizePadV[size],
                Prefs.sizePadH[size], Prefs.sizePadV[size])
            background = bg
        }

        fun menuButton(label: String, bgColor: Int, textColor: Int): TextView =
            TextView(this).apply {
                text = label
                setTextColor(textColor)
                textSize = 14f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setPadding(36, 16, 36, 16)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 40f
                    setColor(bgColor)
                    setStroke(2, 0xFFC9A227.toInt())
                }
            }

        val closeBtn = menuButton("Close", 0xFFD32F2F.toInt(), Color.WHITE)
        val openBtn = menuButton("Open", 0xFFC9A227.toInt(), Color.BLACK)
        closeBtn.setOnClickListener { finish(save = true) }
        openBtn.setOnClickListener {
            menuRow?.visibility = View.GONE
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(0, 10, 0, 0)
            addView(closeBtn)
            addView(openBtn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = 16 })
        }
        menuRow = menu

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(view)
            addView(menu)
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
        var longPressShown = false
        val longPressRunnable = Runnable {
            longPressShown = true
            menu.visibility = View.VISIBLE
            try { wm.updateViewLayout(root, params) } catch (e: Exception) { }
        }
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y
                    longPressShown = false
                    handler.postDelayed(longPressRunnable, 500L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val moved = kotlin.math.abs(event.rawX - downX) +
                        kotlin.math.abs(event.rawY - downY)
                    if (moved > 24f) handler.removeCallbacks(longPressRunnable)
                    params.x = startX + (event.rawX - downX).toInt()
                    params.y = startY + (event.rawY - downY).toInt()
                    try { wm.updateViewLayout(root, params) } catch (e: Exception) { }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPressRunnable)
                    // Normal tap does nothing: stay in the game.
                    // Long-press shows Close / Open.
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(root, params)
            pill = view
            overlayRoot = root
        } catch (e: Exception) {
            pill = null
            overlayRoot = null
        }
    }

    private fun removeOverlay() {
        val root = overlayRoot ?: return
        try { windowManager?.removeView(root) } catch (e: Exception) { }
        pill = null
        overlayRoot = null
        menuRow = null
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
            .setContentText("সিগনাল আসবে ${Prefs.warn1Min(this)} ও ${Prefs.warn2Min(this)} মিনিটে।")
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
