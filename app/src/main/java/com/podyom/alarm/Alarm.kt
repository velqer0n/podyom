package com.podyom.alarm

import org.json.JSONObject

class Alarm(var id: Int = -1) {
    var hour = 7
    var minute = 0
    /** Биты дней: 0 = Пн … 6 = Вс. 0 — один раз. */
    var days = 127
    var enabled = true
    var label = ""
    /** null — мелодия будильника по умолчанию. */
    var sound: String? = null
    var soundName = ""
    var volume = 85
    var vibrate = true
    var rampSec = 30
    var snoozeMin = 5
    /** 0 — нельзя, -1 — без ограничений. */
    var snoozeMax = 3
    var mission = 0
    var missionLevel = 2
    var missionCount = 3
    /** 0 — тише на минуту, 1 — отложить, 2 — как обычно. */
    var volumeKeys = 0
    var preNotify = true
    /** Через сколько минут спросить «Вы проснулись?». 0 — не спрашивать. */
    var wakeCheck = 5
    /** Сколько раз подряд переспрашивать (-1 — без ограничений). */
    var wakeMax = 2
    /** Не проверять, если выключили между 0:00 и 5:00. */
    var wakeNight = true
    /** Каждый следующий звонок жёстче: громче сразу, сильнее вибрация, фонарик. */
    var escalate = true
    /** Серия: сколько будильников подряд и через сколько минут. 1 — обычный будильник. */
    var count = 1
    var interval = 5
    /** Папка; пустая строка — без папки. */
    var group = ""
    var skipUntil = 0L
    /** Быстрый будильник «подремать»: звонит один раз в [at] и удаляется. */
    var quick = false
    var at = 0L

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("hour", hour); put("minute", minute); put("days", days)
        put("enabled", enabled); put("label", label)
        put("sound", sound ?: JSONObject.NULL); put("soundName", soundName)
        put("volume", volume); put("vibrate", vibrate); put("rampSec", rampSec)
        put("snoozeMin", snoozeMin); put("snoozeMax", snoozeMax)
        put("mission", mission); put("missionLevel", missionLevel); put("missionCount", missionCount)
        put("volumeKeys", volumeKeys); put("preNotify", preNotify); put("wakeCheck", wakeCheck)
        put("wakeMax", wakeMax); put("wakeNight", wakeNight); put("escalate", escalate)
        put("count", count); put("interval", interval); put("group", group); put("skipUntil", skipUntil)
        put("quick", quick); put("at", at)
    }

    val isSeries get() = count > 1
    /** Длина серии в минутах (от первого до последнего). */
    val spanMin get() = (count - 1) * interval
    val startMin get() = hour * 60 + minute

    fun copy(newId: Int): Alarm = fromJson(toJson()).also { it.id = newId }

    companion object {
        val MISSIONS = arrayOf("Без миссии", "Математика", "Набор текста", "Плитки на память", "Встряска")
        val LEVELS = arrayOf("Очень легко", "Легко", "Средне", "Сложно", "Очень сложно")

        fun fromJson(o: JSONObject) = Alarm(o.optInt("id", -1)).apply {
            hour = o.optInt("hour", 7).coerceIn(0, 23)
            minute = o.optInt("minute", 0).coerceIn(0, 59)
            days = o.optInt("days", 127) and 127
            enabled = o.optBoolean("enabled", true)
            label = o.optString("label", "")
            sound = if (o.isNull("sound")) null else o.optString("sound")
            soundName = o.optString("soundName", "")
            volume = o.optInt("volume", 85).coerceIn(5, 100)
            vibrate = o.optBoolean("vibrate", true)
            rampSec = o.optInt("rampSec", 30)
            snoozeMin = o.optInt("snoozeMin", 5).coerceIn(1, 60)
            snoozeMax = o.optInt("snoozeMax", 3)
            mission = o.optInt("mission", 0).coerceIn(0, MISSIONS.size - 1)
            missionLevel = o.optInt("missionLevel", 2).coerceIn(1, 5)
            missionCount = o.optInt("missionCount", 3).coerceIn(1, 10)
            volumeKeys = o.optInt("volumeKeys", 0).coerceIn(0, 2)
            preNotify = o.optBoolean("preNotify", true)
            wakeCheck = o.optInt("wakeCheck", 0).coerceIn(0, 30)
            wakeMax = o.optInt("wakeMax", 2).coerceIn(-1, 10)
            wakeNight = o.optBoolean("wakeNight", true)
            escalate = o.optBoolean("escalate", true)
            count = o.optInt("count", 1).coerceIn(1, 60)
            interval = o.optInt("interval", 5).coerceIn(1, 720)
            group = o.optString("group", "")
            skipUntil = o.optLong("skipUntil", 0L)
            quick = o.optBoolean("quick", false)
            at = o.optLong("at", 0L)
        }
    }
}
