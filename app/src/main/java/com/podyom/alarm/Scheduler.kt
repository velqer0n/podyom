package com.podyom.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.util.Calendar

object Scheduler {
    const val ACTION_FIRE = "com.podyom.alarm.FIRE"
    const val ACTION_PRE = "com.podyom.alarm.PRE"
    const val ACTION_SKIP = "com.podyom.alarm.SKIP"
    private const val HOUR = 3_600_000L
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    data class Upcoming(val at: Long, val id: Int, val snooze: Boolean)

    private fun matches(days: Int, cal: Calendar): Boolean {
        val idx = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Пн = 0
        return (days shr idx) and 1 == 1
    }

    /** Ближайшее срабатывание строго после [from], без учёта пропуска. */
    private fun occurrence(a: Alarm, from: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = from
            set(Calendar.HOUR_OF_DAY, a.hour)
            set(Calendar.MINUTE, a.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= from) cal.add(Calendar.DAY_OF_YEAR, 1)
        if (a.days != 0) {
            var i = 0
            while (!matches(a.days, cal) && i < 8) { cal.add(Calendar.DAY_OF_YEAR, 1); i++ }
        }
        return cal.timeInMillis
    }

    fun next(a: Alarm, from: Long = System.currentTimeMillis()): Long? {
        if (!a.enabled) return null
        if (a.quick) return a.at.takeIf { it > from }
        val t = occurrence(a, from)
        if (a.skipUntil > t) {
            if (a.days == 0) return null
            return occurrence(a, a.skipUntil - 1)
        }
        return t
    }

    fun upcoming(c: Context, from: Long = System.currentTimeMillis()): Upcoming? {
        var best: Upcoming? = null
        for (a in Store.all(c)) {
            val t = next(a, from) ?: continue
            if (best == null || t < best.at) best = Upcoming(t, a.id, false)
        }
        val sz = Store.snoozeAt(c)
        if (sz > from && (best == null || sz <= best.at)) best = Upcoming(sz, Store.snoozeId(c), true)
        return best
    }

    private fun firePi(c: Context, u: Upcoming?): PendingIntent {
        val i = Intent(c, AlarmReceiver::class.java).setAction(ACTION_FIRE)
        if (u != null) i.putExtra("id", u.id).putExtra("at", u.at).putExtra("snooze", u.snooze)
        return PendingIntent.getBroadcast(c, 1, i, FLAGS)
    }

    private fun prePi(c: Context, id: Int, at: Long): PendingIntent =
        PendingIntent.getBroadcast(
            c, 2,
            Intent(c, AlarmReceiver::class.java).setAction(ACTION_PRE).putExtra("id", id).putExtra("at", at),
            FLAGS
        )

    fun reschedule(c: Context, from: Long = System.currentTimeMillis()) {
        val am = c.getSystemService(AlarmManager::class.java)
        val u = upcoming(c, from)
        if (u == null) {
            am.cancel(firePi(c, null))
            am.cancel(prePi(c, 0, 0))
            Notifs.next(c)
            return
        }
        val show = PendingIntent.getActivity(
            c, 5, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(u.at, show), firePi(c, u))
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, u.at, firePi(c, u))
        }

        val a = if (u.snooze) null else Store.get(c, u.id)
        val now = System.currentTimeMillis()
        if (a != null && a.preNotify && !a.quick && u.at - now > HOUR + 60_000) {
            val pi = prePi(c, a.id, u.at)
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, u.at - HOUR, pi)
            } catch (e: SecurityException) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, u.at - HOUR, pi)
            }
        } else {
            am.cancel(prePi(c, 0, 0))
        }
        Notifs.next(c)
    }

    /** Пропустить ближайшее срабатывание. Разовый будильник просто выключается. */
    fun skipNext(c: Context, id: Int) {
        val a = Store.get(c, id) ?: return
        val t = next(a) ?: return
        when {
            a.quick -> Store.delete(c, id)
            a.days == 0 -> { a.enabled = false; Store.put(c, a) }
            else -> { a.skipUntil = t + 1; Store.put(c, a) }
        }
        reschedule(c)
    }
}
