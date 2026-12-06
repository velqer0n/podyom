package com.podyom.alarm

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

class Issue(val title: String, val desc: String, val critical: Boolean, val key: String, val fix: (Activity) -> Unit)

object Perms {
    fun issues(a: Activity): List<Issue> {
        val out = mutableListOf<Issue>()
        val pkg = a.packageName
        val nm = a.getSystemService(NotificationManager::class.java)

        val notifOk = if (Build.VERSION.SDK_INT >= 33)
            a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        else nm.areNotificationsEnabled()
        if (!notifOk) out += Issue(
            "Уведомления выключены",
            "Без них экран будильника может не появиться.", true, "notif"
        ) { act ->
            if (Build.VERSION.SDK_INT >= 33 && !Store.flag(act, "askedNotif")) {
                Store.setFlag(act, "askedNotif")
                act.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            } else {
                open(act, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
            }
        }

        if (Build.VERSION.SDK_INT >= 31 && !a.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
            out += Issue(
                "Нет разрешения на точные будильники",
                "Без него будильник может опоздать.", true, "exact"
            ) { act -> open(act, Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$pkg"))) }
        }

        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            out += Issue(
                "Нет показа поверх экрана блокировки",
                "Разрешите полноэкранные уведомления, чтобы экран будильника включался сам.", true, "fsi"
            ) { act -> open(act, Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$pkg"))) }
        }

        val pm = a.getSystemService(PowerManager::class.java)
        if (!pm.isIgnoringBatteryOptimizations(pkg) && !Store.flag(a, "hideBattery")) {
            out += Issue(
                "Экономия батареи может мешать",
                "Выберите «Без ограничений», чтобы телефон не «усыпил» будильник.", false, "battery"
            ) { act ->
                openBattery(act)
            }
        }
        return out
    }

    /** Сразу на страницу батареи приложения, если телефон это умеет; иначе — шаг за шагом. */
    private fun openBattery(act: Activity) {
        val pkg = act.packageName
        val direct = listOf(
            Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL").setData(Uri.parse("package:$pkg")),
            Intent().setClassName("com.android.settings", "com.android.settings.fuelgauge.AdvancedPowerUsageDetailActivity")
                .setData(Uri.parse("package:$pkg"))
        )
        for (i in direct) {
            try {
                act.startActivity(i)
                act.toast("Выберите «Без ограничений»")
                return
            } catch (_: Exception) {
            }
        }
        act.toast("Нажмите «Батарея» → «Без ограничений»")
        open(act, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
    }

    private fun open(act: Activity, i: Intent) {
        try {
            act.startActivity(i)
        } catch (_: Exception) {
            try {
                act.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${act.packageName}")))
            } catch (_: Exception) {
            }
        }
    }
}
