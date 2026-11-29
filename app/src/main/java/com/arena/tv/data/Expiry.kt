package com.arena.tv.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.arena.tv.R
import com.arena.tv.app

/** Subscription end dates: shown in Settings and on Home, with reminders 15, 7 and 3 days and 24 hours before. */
object Expiry {
    private const val DAY = 86_400_000L
    /** Reminder points, in days before the end. */
    val warnings = listOf(15, 7, 3, 1)

    /** When the playlist's subscription ends (0 = unknown or unlimited). Older playlists: read from "Expires Mar 21, 2027". */
    fun of(p: Playlist): Long = p.expiresAt.takeIf { it > 0 } ?: Regex("""Expires (.+?)(?: ·|$)""").find(p.account)?.groupValues?.get(1)?.let { s ->
        runCatching { java.text.DateFormat.getDateInstance().parse(s)?.time }.getOrNull()
            ?: runCatching { java.text.SimpleDateFormat("MMM d, yyyy", java.util.Locale.US).parse(s)?.time }.getOrNull()
    } ?: 0L

    fun date(t: Long): String = java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(t))

    /** "in 112 days", "in 3 days", "in 20 hours", "today", "ended 2 days ago". */
    fun left(t: Long, now: Long = System.currentTimeMillis()): String {
        val ms = t - now
        return when {
            ms <= -DAY -> "ended ${-ms / DAY} day${if (-ms / DAY == 1L) "" else "s"} ago"
            ms <= 0 -> "ended today"
            ms < DAY -> "in ${maxOf(1, ms / 3_600_000)} hours"
            else -> "in ${ms / DAY} day${if (ms / DAY == 1L) "" else "s"}"
        }
    }

    /** One line for Home when a subscription ends within 15 days (or has ended). */
    fun homeWarning(playlists: List<Playlist>, now: Long = System.currentTimeMillis()): String? =
        playlists.filter { it.enabled }.mapNotNull { p -> of(p).takeIf { it > 0 && it - now < 15 * DAY && now - it < 7 * DAY }?.let { p to it } }
            .minByOrNull { it.second }?.let { (p, t) ->
                if (t <= now) "⚠ Your ${p.name} subscription has ended (${date(t)}). Renew it with your provider to keep watching."
                else "⚠ Your ${p.name} subscription ends ${left(t, now)} (${date(t)}). Renew it with your provider to keep watching."
            }

    /** Sends the reminder for the closest point passed (15, 7, 3 days, 24 hours) — once each. Run at app start and every few hours. */
    suspend fun check(context: Context) {
        val app = context.app
        val s = app.settings.current()
        val now = System.currentTimeMillis()
        val sent = s.prefs.expiryWarned.toMutableSet()
        var changed = false
        for (p in s.playlists.filter { it.enabled }) {
            val end = of(p).takeIf { it > 0 } ?: continue
            val ms = end - now
            if (ms <= -DAY) continue
            val point = warnings.filter { ms <= it * DAY }.minOrNull() ?: continue
            val key = "${p.id}|$end|$point"
            if (key in sent) continue
            sent += key; changed = true
            val text = if (ms <= 0) "Your ${p.name} subscription ended today. Renew it with your provider to keep watching."
                else "Your ${p.name} subscription ends ${left(end, now)} (${date(end)}). Renew it with your provider to keep watching."
            notify(context, key.hashCode(), "Subscription ending", text)
            app.expiryNotice.value = text
        }
        if (changed) app.settings.updatePrefs { it.copy(expiryWarned = sent.toList().takeLast(60)) }
    }

    private fun notify(context: Context, id: Int, title: String, text: String) {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("subscription", "Subscription", NotificationManager.IMPORTANCE_HIGH))
        val pi = PendingIntent.getActivity(context, id, Intent(context, com.arena.tv.MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, "subscription").setSmallIcon(R.drawable.ic_notify).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH).build()
        runCatching { nm.notify(id, n) }
    }
}
