package com.podyom.alarm

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            Scheduler.ACTION_FIRE -> fire(c, i)
            Scheduler.ACTION_PRE -> Notifs.next(c, true)
            WakeCheck.ACTION_ASK -> WakeCheck.ask(c)
            WakeCheck.ACTION_TIMEOUT -> WakeCheck.timeout(c)
            WakeCheck.ACTION_OK -> WakeCheck.confirm(c)
            Scheduler.ACTION_SKIP -> {
                c.getSystemService(NotificationManager::class.java).cancel(App.N_PRE)
                val id = i.getIntExtra("id", -1)
                val at = i.getLongExtra("at", 0L)
                if (i.getBooleanExtra("snooze", false)) {
                    if (Store.snoozeId(c) == id && Store.snoozeAt(c) == at) {
                        Store.clearSnooze(c)
                        Scheduler.reschedule(c)
                        c.toast("Отложенный будильник отменён")
                    }
                    return
                }
                val a = Store.get(c, id)
                if (a != null && Scheduler.next(a) == at) {
                    Scheduler.skipNext(c, id)
                    c.toast("Будильник в ${Fmt.hm(at)} пропущен")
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
            if (a.quick || Scheduler.isLastInRun(a, at)) {
                a.enabled = false
                a.skipUntil = 0
            } else {
                a.skipUntil = at + 1 // разовая серия: дальше звонят следующие
            }
            Store.put(c, a)
        }
        Scheduler.reschedule(c, maxOf(now, at) + 1000)
        Wake.acquire(c)
        AlarmService.start(c, id, false)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (i.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                Scheduler.reschedule(c)
                WakeCheck.arm(c)
            }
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
