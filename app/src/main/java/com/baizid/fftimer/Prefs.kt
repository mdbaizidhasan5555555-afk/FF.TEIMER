package com.baizid.fftimer

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Prefs {
    private const val FILE = "ff_timer"
    private const val KEY_START = "session_start_ms"
    private const val KEY_COLOR = "color_index"
    private const val KEY_HISTORY = "history"
    private const val KEY_WARN90 = "warned_90"
    private const val KEY_WARN110 = "warned_110"
    private const val KEY_SIZE = "icon_size_index"
    private const val KEY_WARN1_MIN = "warn1_min"
    private const val KEY_WARN2_MIN = "warn2_min"

    const val WARN_90_SEC = 90L * 60L
    const val WARN_110_SEC = 110L * 60L
    const val LIMIT_SEC = 120L * 60L

    // Timer pill background colours (ARGB) with Bangla names.
    val colorValues = listOf(
        0xFF111111, // black (default, black+gold theme)
        0xFFC9A227, // gold
        0xFFD32F2F, // red
        0xFF1565C0, // blue
        0xFF0B3D2E  // dark green
    )
    val colorNames = listOf("কালো", "সোনালি", "লাল", "নীল", "সবুজ")

    // Floating icon size: 0 small, 1 medium, 2 large.
    val sizeNames = listOf("ছোট", "মাঝারি", "বড়")
    val sizeTextSp = listOf(12f, 15f, 19f)
    val sizePadH = listOf(18, 28, 38)
    val sizePadV = listOf(8, 12, 16)

    private fun prefs(ctx: Context) =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun isRunning(ctx: Context): Boolean = prefs(ctx).getLong(KEY_START, 0L) > 0L

    fun start(ctx: Context) {
        if (isRunning(ctx)) return
        prefs(ctx).edit()
            .putLong(KEY_START, System.currentTimeMillis())
            .putBoolean(KEY_WARN90, false)
            .putBoolean(KEY_WARN110, false)
            .apply()
    }

    /** Stops the session, saves it into today's history, returns elapsed seconds (0 if not running). */
    fun stop(ctx: Context): Long {
        val start = prefs(ctx).getLong(KEY_START, 0L)
        if (start <= 0L) return 0L
        // Clear first so a second stop call cannot save twice.
        prefs(ctx).edit().putLong(KEY_START, 0L).apply()
        val elapsed = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
        if (elapsed > 0L) addToHistory(ctx, todayKey(), elapsed)
        return elapsed
    }

    fun elapsedSec(ctx: Context): Long {
        val start = prefs(ctx).getLong(KEY_START, 0L)
        if (start <= 0L) return 0L
        return ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
    }

    /** Customizable signal times in minutes (defaults 90 and 110). */
    fun warn1Min(ctx: Context): Int =
        prefs(ctx).getInt(KEY_WARN1_MIN, 90).coerceIn(1, 118)
    fun warn2Min(ctx: Context): Int =
        prefs(ctx).getInt(KEY_WARN2_MIN, 110).coerceIn(2, 119)
    fun setWarn1Min(ctx: Context, min: Int) =
        prefs(ctx).edit().putInt(KEY_WARN1_MIN, min.coerceIn(1, 118)).apply()
    fun setWarn2Min(ctx: Context, min: Int) =
        prefs(ctx).edit().putInt(KEY_WARN2_MIN, min.coerceIn(2, 119)).apply()

    fun warned90(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_WARN90, false)
    fun setWarned90(ctx: Context) = prefs(ctx).edit().putBoolean(KEY_WARN90, true).apply()
    fun warned110(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_WARN110, false)
    fun setWarned110(ctx: Context) = prefs(ctx).edit().putBoolean(KEY_WARN110, true).apply()

    fun colorIndex(ctx: Context): Int =
        prefs(ctx).getInt(KEY_COLOR, 0).coerceIn(0, colorValues.lastIndex)

    fun setColorIndex(ctx: Context, index: Int) =
        prefs(ctx).edit().putInt(KEY_COLOR, index).apply()

    fun sizeIndex(ctx: Context): Int =
        prefs(ctx).getInt(KEY_SIZE, 1).coerceIn(0, sizeNames.lastIndex)

    fun setSizeIndex(ctx: Context, index: Int) =
        prefs(ctx).edit().putInt(KEY_SIZE, index).apply()

    fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    /** All days kept: list of (date yyyy-MM-dd, total seconds), newest first. */
    fun history(ctx: Context): List<Pair<String, Long>> {
        val raw = prefs(ctx).getString(KEY_HISTORY, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(";").mapNotNull { part ->
            val kv = part.split("=")
            if (kv.size != 2) null
            else kv[1].toLongOrNull()?.let { kv[0] to it }
        }.sortedByDescending { it.first }
    }

    fun todayTotalSec(ctx: Context): Long {
        val today = todayKey()
        val saved = history(ctx).firstOrNull { it.first == today }?.second ?: 0L
        return saved + elapsedSec(ctx)
    }

    private fun addToHistory(ctx: Context, date: String, seconds: Long) {
        val map = history(ctx).toMap().toMutableMap()
        map[date] = (map[date] ?: 0L) + seconds
        val raw = map.entries.sortedByDescending { it.key }
            .joinToString(";") { "${it.key}=${it.value}" }
        prefs(ctx).edit().putString(KEY_HISTORY, raw).apply()
    }

    /** 1:05:09 style clock. */
    fun formatClock(totalSec: Long): String {
        val s = totalSec.coerceAtLeast(0L)
        return String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
    }

    /** Bangla duration, e.g. ১ ঘণ্টা ৫ মিনিট (Latin digits kept for readability). */
    fun formatDuration(totalSec: Long): String {
        val s = totalSec.coerceAtLeast(0L)
        val h = s / 3600
        val m = (s % 3600) / 60
        return when {
            h > 0 && m > 0 -> "$h ঘণ্টা $m মিনিট"
            h > 0 -> "$h ঘণ্টা"
            m > 0 -> "$m মিনিট"
            else -> "$s সেকেন্ড"
        }
    }
}
