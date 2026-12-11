package com.podyom.alarm

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon

/**
 * «Я проснулся?»: через N минут после выключения спрашиваем уведомлением.
 * Если не подтвердить за 90 секунд — будильник звонит снова (и после него снова спросим).
 */
object WakeCheck {
    const val ACTION_ASK = "com.podyom.alarm.CHECK_ASK"
    const val ACTION_TIMEOUT = "com.podyom.alarm.CHECK_TIMEOUT"
    const val ACTION_OK = "com.podyom.alarm.CHECK_OK"
    const val ANSWER_MS = 90_000L
    val OPTIONS = listOf(0, 3, 5, 10)
    val NAMES = arrayOf("Выкл", "Через 3 мин", "Через 5 мин", "Через 10 мин")

    private fun pi(c: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        c, code, Intent(c, AlarmReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun pending(c: Context) = Store.checkId(c) >= 0

    fun schedule(c: Context, id: Int, minutes: Int) {
        if (minutes <= 0) return
        Store.setCheck(c, id, 1, System.currentTimeMillis() + minutes * 60_000L)
        arm(c)
    }

    /** Поставить системный будильник на текущий этап проверки (и после перезагрузки тоже). */
    fun arm(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        val ask = pi(c, ACTION_ASK, 6)
        val timeout = pi(c, ACTION_TIMEOUT, 7)
        am.cancel(ask)
        am.cancel(timeout)
        if (!pending(c)) return
        val now = System.currentTimeMillis()
        val at = maxOf(Store.checkAt(c), now + 2_000)
        val target = if (Store.checkStage(c) == 1) ask else timeout
        val show = PendingIntent.getActivity(c, 8, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), target)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, target)
        }
        if (Store.checkStage(c) == 2) notifyAsk(c, at)
    }

    fun ask(c: Context) {
        if (!pending(c) || Store.checkStage(c) != 1) return
        Store.setCheck(c, Store.checkId(c), 2, System.currentTimeMillis() + ANSWER_MS)
        arm(c)
    }

    fun timeout(c: Context) {
        if (!pending(c) || Store.checkStage(c) != 2) return
        val id = Store.checkId(c)
        clear(c)
        if (Store.get(c, id) == null) return
        Wake.acquire(c)
        AlarmService.start(c, id, false, recheck = true)
    }

    fun confirm(c: Context) {
        val was = pending(c)
        clear(c)
        Store.setWakeRound(c, 0)
        if (was) c.toast("Доброе утро!")
    }

    fun clear(c: Context) {
        Store.clearCheck(c)
        arm(c)
        c.getSystemService(NotificationManager::class.java).cancel(App.N_CHECK)
    }

    private fun notifyAsk(c: Context, deadline: Long) {
        val ok = pi(c, ACTION_OK, 9)
        val open = PendingIntent.getActivity(c, 10, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, App.CH_CHECK)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(
                if (Store.get(c, Store.checkId(c))?.wakeMax?.let { it > 1 } == true)
                    "Вы проснулись? (проверка ${Store.wakeRound(c)})" else "Вы проснулись?"
            )
            .setContentText("Нажмите «Я встал», иначе будильник зазвонит снова")
            .setContentIntent(open)
            .setWhen(deadline)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(null as Icon?, "Я встал", ok).build())
            .build()
        try {
            c.getSystemService(NotificationManager::class.java).notify(App.N_CHECK, n)
        } catch (_: Exception) {
        }
    }
}
