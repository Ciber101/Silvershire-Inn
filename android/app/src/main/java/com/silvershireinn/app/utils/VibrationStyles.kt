package com.silvershireinn.app.utils

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * How a new message buzzes. Android fixes a notification channel's buzz when the channel is
 * made, so each style has a channel of its own ("Silvershire Messages (Quick double)").
 * "Phone default" keeps the original channel and whatever was set for it in Android.
 */
object VibrationStyles {
    data class Style(val id: String, val name: String, val pattern: LongArray?)

    val ALL = listOf(
        Style("default", "Phone default", null),
        Style("slow_double", "Slow double", longArrayOf(0, 450, 450, 450)),
        Style("double", "Double", longArrayOf(0, 220, 160, 220)),
        Style("quick_double", "Quick double", longArrayOf(0, 100, 80, 100)),
        Style("flutter", "Very quick double", longArrayOf(0, 50, 45, 50)),
        Style("triple", "Triple", longArrayOf(0, 130, 100, 130, 100, 130)),
        Style("heartbeat", "Heartbeat", longArrayOf(0, 110, 130, 260)),
        Style("rising", "Rising", longArrayOf(0, 60, 110, 140, 110, 300)),
        Style("short", "One short", longArrayOf(0, 150)),
        Style("long", "One long", longArrayOf(0, 800)),
        Style("none", "No vibration", longArrayOf(0))
    )

    private const val PREF = "notif_vibration_style"

    var current: String
        get() = try { com.silvershireinn.app.SilvershireApp.instance.getSharedPreferences("silvershire_vibration", Context.MODE_PRIVATE).getString(PREF, "default") ?: "default" } catch (_: Throwable) { "default" }
        set(v) { com.silvershireinn.app.SilvershireApp.instance.getSharedPreferences("silvershire_vibration", Context.MODE_PRIVATE).edit().putString(PREF, v).apply() }

    fun style(id: String = current): Style = ALL.firstOrNull { it.id == id } ?: ALL[0]

    /** The channel new message notifications go to (made on first use). */
    fun messageChannel(ctx: Context, base: String, baseName: String): String {
        val s = style()
        if (s.pattern == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return base
        val id = "${base}_vib_${s.id}"
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(id) == null) {
                nm.createNotificationChannel(NotificationChannel(id, "$baseName (${s.name})", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "New message notifications, ${s.name.lowercase()} vibration"
                    enableLights(true)
                    if (s.id == "none") enableVibration(false)
                    else { enableVibration(true); vibrationPattern = s.pattern }
                })
            }
            // only the channel in use stays (the list in Android's settings doesn't fill up)
            for (ch in nm.notificationChannels) {
                if (ch.id.startsWith("${base}_vib_") && ch.id != id) try { nm.deleteNotificationChannel(ch.id) } catch (_: Throwable) {}
            }
        } catch (_: Throwable) { return base }
        return id
    }

    /** Buzz it once so it can be felt before choosing. */
    fun preview(ctx: Context, id: String) {
        val p = style(id).pattern ?: longArrayOf(0, 250, 200, 250)
        if (p.size < 2) return
        try {
            val v = if (Build.VERSION.SDK_INT >= 31)
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
            if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createWaveform(p, -1))
            else @Suppress("DEPRECATION") v.vibrate(p, -1)
        } catch (_: Throwable) {}
    }
}
