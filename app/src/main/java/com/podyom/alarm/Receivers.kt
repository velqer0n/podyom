package com.podyom.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.PowerManager

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            Scheduler.ACTION_FIRE -> fire(c, i)
            Scheduler.ACTION_PRE -> showPre(c, i.getIntExtra("id", -1), i.getLongExtra("at", 0L))
            Scheduler.ACTION_SKIP -> {
                c.getSystemService(NotificationManager::class.java).cancel(App.N_PRE)
                val id = i.getIntExtra("id", -1)
                val at = i.getLongExtra("at", 0L)
                val a = Store.get(c, id)
                if (a != null && Scheduler.next(a) == at) {
                    Scheduler.skipNext(c, id)
                    c.toast("Будильник в ${Fmt.hm(at)} выключен заранее")
                }
            }
        }
    }

    private fun fire(c: Context, i: Intent) {
        val id = i.getIntExtra("id", -1)
        val at = i.getLongExtra("at", 0L)
        val snooze = i.getBooleanExtra("snooze", false)
        val now = System.currentTimeMillis()
        if (snooze) Store.clearSnoozeTime(c)
        else if (Store.snoozeId(c) == id) Store.clearSnooze(c)

        val a = Store.get(c, id)
        if (a == null) {
            Scheduler.reschedule(c)
            return
        }
        if (!snooze && (a.days == 0 || a.quick)) {
            a.enabled = false
            Store.put(c, a)
        }
        Scheduler.reschedule(c, maxOf(now, at) + 1000)
        Wake.acquire(c)
        AlarmService.start(c, id, false)
    }

    private fun showPre(c: Context, id: Int, at: Long) {
        val a = Store.get(c, id) ?: return
        if (Scheduler.next(a) != at) return
        val skip = PendingIntent.getBroadcast(
            c, 3,
            Intent(c, AlarmReceiver::class.java).setAction(Scheduler.ACTION_SKIP).putExtra("id", id).putExtra("at", at),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            c, 4, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val title = "Будильник в ${Fmt.hm(at)}" + if (a.label.isNotBlank()) " · ${a.label}" else ""
        val n = Notification.Builder(c, App.CH_PRE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText("Уже проснулись? Его можно выключить заранее.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null as Icon?, "Выключить заранее", skip).build())
            .build()
        try {
            c.getSystemService(NotificationManager::class.java).notify(App.N_PRE, n)
        } catch (_: SecurityException) {
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> Scheduler.reschedule(c)
        }
    }
}

object Wake {
    private var lock: PowerManager.WakeLock? = null

    fun acquire(c: Context) {
        if (lock?.isHeld == true) return
        lock = c.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "podyom:ring").apply {
                setReferenceCounted(false)
                acquire(30 * 60_000L)
            }
    }

    fun release() {
        lock?.let { if (it.isHeld) it.release() }
        lock = null
    }
}
