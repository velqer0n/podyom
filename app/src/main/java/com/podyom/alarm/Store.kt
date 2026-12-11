package com.podyom.alarm

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * Хранилище в «защищённой устройством» области: доступно сразу после перезагрузки,
 * ещё до разблокировки телефона, поэтому будильник переживёт ночной перезапуск.
 */
object Store {
    private fun p(c: Context): SharedPreferences =
        c.createDeviceProtectedStorageContext().getSharedPreferences("podyom", Context.MODE_PRIVATE)

    fun all(c: Context): MutableList<Alarm> {
        val arr = try { JSONArray(p(c).getString("alarms", "[]")) } catch (e: Exception) { JSONArray() }
        val out = mutableListOf<Alarm>()
        for (i in 0 until arr.length()) {
            try { out += Alarm.fromJson(arr.getJSONObject(i)) } catch (_: Exception) {}
        }
        return out
    }

    fun saveAll(c: Context, list: List<Alarm>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        p(c).edit().putString("alarms", arr.toString()).commit()
    }

    fun get(c: Context, id: Int): Alarm? = all(c).find { it.id == id }

    fun put(c: Context, a: Alarm) {
        val l = all(c)
        val i = l.indexOfFirst { it.id == a.id }
        if (i >= 0) l[i] = a else l += a
        saveAll(c, l)
    }

    fun delete(c: Context, id: Int) = saveAll(c, all(c).filter { it.id != id })

    fun newId(c: Context): Int {
        val maxUsed = all(c).maxOfOrNull { it.id } ?: 0
        val n = maxOf(p(c).getInt("nextId", 1), maxUsed + 1)
        p(c).edit().putInt("nextId", n + 1).commit()
        return n
    }

    fun snoozeId(c: Context) = p(c).getInt("snoozeId", -1)
    fun snoozeAt(c: Context) = p(c).getLong("snoozeAt", 0L)
    fun snoozeCount(c: Context) = p(c).getInt("snoozeCount", 0)

    fun setSnooze(c: Context, id: Int, at: Long, count: Int) {
        p(c).edit().putInt("snoozeId", id).putLong("snoozeAt", at).putInt("snoozeCount", count).commit()
    }

    fun clearSnooze(c: Context) {
        p(c).edit().putInt("snoozeId", -1).putLong("snoozeAt", 0L).putInt("snoozeCount", 0).commit()
    }

    fun clearSnoozeTime(c: Context) {
        p(c).edit().putLong("snoozeAt", 0L).commit()
    }

    fun checkId(c: Context) = p(c).getInt("checkId", -1)
    fun checkStage(c: Context) = p(c).getInt("checkStage", 0)
    fun checkAt(c: Context) = p(c).getLong("checkAt", 0L)

    fun setCheck(c: Context, id: Int, stage: Int, at: Long) {
        p(c).edit().putInt("checkId", id).putInt("checkStage", stage).putLong("checkAt", at).commit()
    }

    fun clearCheck(c: Context) {
        p(c).edit().putInt("checkId", -1).putInt("checkStage", 0).putLong("checkAt", 0L).commit()
    }

    /** Мои мелодии: всё, что когда-либо выбирали (ссылка + название), новые сверху. */
    fun sounds(c: Context): MutableList<Pair<String, String>> {
        val raw = p(c).getString("sounds", null)
        val out = mutableListOf<Pair<String, String>>()
        if (raw == null) {
            // Первый запуск функции: собрать мелодии из уже созданных будильников.
            for (a in all(c)) {
                val u = a.sound ?: continue
                if (out.none { it.first == u }) out += u to a.soundName.ifBlank { "Мелодия" }
            }
            saveSounds(c, out)
            return out
        }
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out += o.getString("u") to o.optString("n", "Мелодия")
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun saveSounds(c: Context, list: List<Pair<String, String>>) {
        val arr = JSONArray()
        list.forEach { arr.put(org.json.JSONObject().put("u", it.first).put("n", it.second)) }
        p(c).edit().putString("sounds", arr.toString()).commit()
    }

    fun addSound(c: Context, uri: String, name: String) {
        val l = sounds(c)
        l.removeAll { it.first == uri }
        l.add(0, uri to name)
        saveSounds(c, l.take(40))
    }

    /** Сколько проверок «Я проснулся» уже было подряд. */
    fun wakeRound(c: Context) = p(c).getInt("wakeRound", 0)
    fun setWakeRound(c: Context, n: Int) {
        p(c).edit().putInt("wakeRound", n).commit()
    }

    fun flag(c: Context, key: String) = p(c).getBoolean(key, false)
    fun setFlag(c: Context, key: String, v: Boolean = true) {
        p(c).edit().putBoolean(key, v).apply()
    }
}
