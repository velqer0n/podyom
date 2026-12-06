package com.podyom.alarm

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        val ring = NotificationChannel(CH_RING, "Звонок будильника", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Экран будильника во время звонка"
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        val pre = NotificationChannel(CH_PRE, "Напоминание перед будильником", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "За час до будильника — кнопка «Выключить заранее»"
        }
        val next = NotificationChannel(CH_NEXT, "Следующий будильник", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Тихое уведомление в шторке с отсчётом до будильника"
            setShowBadge(false)
        }
        val check = NotificationChannel(CH_CHECK, "Проверка «Вы проснулись?»", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Вопрос после будильника. Без ответа будильник зазвонит снова"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableVibration(true)
        }
        nm.createNotificationChannels(listOf(ring, pre, next, check))
    }

    companion object {
        const val CH_RING = "ring"
        const val CH_PRE = "pre"
        const val CH_NEXT = "next"
        const val CH_CHECK = "check"
        const val N_CHECK = 3
        const val N_RING = 1
        const val N_PRE = 2
    }
}
