package com.podyom.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon

/** За час до будильника — уведомление в шторке с обратным отсчётом и кнопкой «Выключить заранее». */
object Notifs {
    private const val HOUR = 3_600_000L

    /**
     * @param alert true — громкое напоминание за час (звук уведомления),
     *              false — тихо обновить.
     */
    fun next(c: Context, alert: Boolean = false) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val now = System.currentTimeMillis()
        val u = Scheduler.upcoming(c, now)
        if (u == null || AlarmService.current != null) {
            nm.cancel(App.N_PRE)
            return
        }
        val a = Store.get(c, u.id)
        val within = u.at - now <= HOUR
        val wanted = a != null && within && (u.snooze || a.preNotify)
        if (!wanted) {
            nm.cancel(App.N_PRE)
            return
        }
        val loud = alert

        val title = buildString {
            append(if (u.snooze) "Отложенный будильник в " else "Будильник в ")
            append(Fmt.hm(u.at))
            if (a != null && a.label.isNotBlank() && !a.quick) append(" · ").append(a.label)
        }
        val text = if (u.snooze) "Можно отменить" else "Уже проснулись? Можно выключить заранее."

        val open = PendingIntent.getActivity(
            c, 4, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val skip = PendingIntent.getBroadcast(
            c, 3,
            Intent(c, AlarmReceiver::class.java).setAction(Scheduler.ACTION_SKIP)
                .putExtra("id", u.id).putExtra("at", u.at).putExtra("snooze", u.snooze),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val skipTitle = if (u.snooze) "Отменить" else "Выключить заранее"
        val n = Notification.Builder(c, if (loud) App.CH_PRE else App.CH_NEXT)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setWhen(u.at)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(!loud)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(null as Icon?, skipTitle, skip).build())
            .build()
        try {
            nm.notify(App.N_PRE, n)
        } catch (_: Exception) {
        }
    }
}
