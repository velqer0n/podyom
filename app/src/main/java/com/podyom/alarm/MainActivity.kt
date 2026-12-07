package com.podyom.alarm

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

class MainActivity : Activity() {

    private val h = Handler(Looper.getMainLooper())
    private lateinit var listBox: LinearLayout
    private lateinit var warnBox: LinearLayout
    private lateinit var headline: TextView
    private lateinit var subline: TextView

    private val tick = object : Runnable {
        override fun run() {
            refreshHeader()
            h.postDelayed(this, 20_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val col = vertical().apply { setPadding(dp(18), dp(10), dp(18), dp(120)) }

        val top = horizontal()
        top.add(text(getString(R.string.app_name), 26f, C.TEXT, true), 0, WRAP, 1f)
        top.add(text("⋮", 26f, C.DIM).apply {
            setPadding(dp(14), dp(6), dp(6), dp(6))
            setOnClickListener { appMenu(it) }
        }, WRAP, WRAP)
        col.add(top)

        headline = text("", 22f, C.TEXT, true)
        subline = text("", 14f, C.DIM)
        col.add(headline, top = dp(14))
        col.add(subline, top = dp(2))

        warnBox = vertical()
        col.add(warnBox)

        val napScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val napRow = horizontal()
        napRow.add(text("Подремать:", 14f, C.DIM), WRAP, WRAP, end = dp(4))
        for (m in intArrayOf(10, 20, 30, 60)) {
            napRow.add(text("$m мин", 14f, C.TEXT, true).apply {
                setPadding(dp(14), dp(9), dp(14), dp(9))
                clickBg(C.CARD, dpf(20))
                setOnClickListener { nap(m) }
            }, WRAP, WRAP, start = dp(6))
        }
        napScroll.addView(napRow)
        col.add(napScroll, top = dp(16))

        listBox = vertical()
        col.add(listBox, top = dp(6))

        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        val fab = text("+", 34f, C.ON_ACCENT, true).apply {
            gravity = Gravity.CENTER
            clickBg(C.ACCENT, dpf(32))
            elevation = dpf(6)
            setOnClickListener { edit(-1) }
        }
        root.addView(fab, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(22), dp(26))
        })
        setContentView(root)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !Store.flag(this, "askedNotif")
        ) {
            Store.setFlag(this, "askedNotif")
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        Scheduler.reschedule(this)
    }

    override fun onResume() {
        super.onResume()
        newVersion = null
        Updates.checkInBackground(this) { r ->
            newVersion = r.name.ifBlank { "" }
            refreshWarnings()
        }
        refresh()
        h.removeCallbacks(tick)
        h.postDelayed(tick, 20_000)
    }

    override fun onPause() {
        super.onPause()
        h.removeCallbacks(tick)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        refreshWarnings()
        refreshHeader()
        refreshList()
    }

    private fun refreshHeader() {
        val now = System.currentTimeMillis()
        val u = Scheduler.upcoming(this, now)
        if (u == null) {
            headline.text = "Будильников нет"
            subline.text = if (Store.all(this).isEmpty()) "Нажмите +, чтобы добавить" else "Все будильники выключены"
        } else {
            headline.text = "Зазвонит ${Fmt.until(u.at - now)}"
            subline.text = Fmt.whenAt(u.at) + if (u.snooze) " · отложенный" else ""
        }
    }

    private var newVersion: String? = null

    private fun refreshWarnings() {
        warnBox.removeAllViews()
        newVersion?.let { v ->
            val box = horizontal().apply {
                setPadding(dp(16), dp(12), dp(12), dp(12))
                clickBg(C.SOFT_BG, dpf(16))
                setOnClickListener { startActivity(Intent(this@MainActivity, UpdateActivity::class.java)) }
            }
            box.add(text("Доступна новая версия $v", 15f, C.TEXT, true), 0, WRAP, 1f)
            box.add(text("Обновить ›", 14f, C.ACCENT, true), WRAP, WRAP)
            warnBox.add(box, top = dp(12))
        }
        if (WakeCheck.pending(this)) {
            val box = vertical().apply {
                setPadding(dp(16), dp(14), dp(16), dp(14))
                background = rr(C.SOFT_BG, dpf(16))
            }
            box.add(text("Вы проснулись?", 17f, C.TEXT, true))
            val asked = Store.checkStage(this) == 2
            box.add(text(
                if (asked) "Подтвердите, иначе будильник зазвонит снова"
                else "Скоро спрошу. Если уже встали — подтвердите сейчас",
                13f, C.DIM
            ), top = dp(4))
            box.add(button("Да, я встал") { WakeCheck.confirm(this); refresh() }, top = dp(10))
            warnBox.add(box, top = dp(12))
        }
        for (iss in Perms.issues(this)) {
            val box = vertical().apply {
                setPadding(dp(16), dp(14), dp(16), dp(12))
                background = rr(if (iss.critical) C.WARN_BG else C.SOFT_BG, dpf(16))
            }
            box.add(text(iss.title, 15f, C.TEXT, true))
            box.add(text(iss.desc, 13f, C.DIM), top = dp(4))
            val actions = horizontal()
            actions.add(text("Исправить", 14f, C.ACCENT, true).apply {
                setPadding(0, dp(10), dp(20), dp(4))
                setOnClickListener { iss.fix(this@MainActivity) }
            }, WRAP, WRAP)
            if (!iss.critical) {
                actions.add(text("Скрыть", 14f, C.DIM, true).apply {
                    setPadding(0, dp(10), 0, dp(4))
                    setOnClickListener { Store.setFlag(this@MainActivity, "hide${iss.key.replaceFirstChar { it.uppercase() }}"); refresh() }
                }, WRAP, WRAP)
            }
            box.add(actions)
            warnBox.add(box, top = dp(12))
        }
    }

    private fun refreshList() {
        listBox.removeAllViews()
        val now = System.currentTimeMillis()
        val list = Store.all(this).sortedWith(compareBy({ if (it.quick) 0 else 1 }, { it.hour * 60 + it.minute }))
        if (list.isEmpty()) {
            listBox.add(text("Здесь появятся ваши будильники", 15f, C.DIM).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(60), 0, 0)
            })
        }
        for (a in list) listBox.add(card(a, now), top = dp(12))
    }

    private fun card(a: Alarm, now: Long): View {
        val row = horizontal().apply {
            setPadding(dp(18), dp(14), dp(8), dp(14))
            clickBg(C.CARD, dpf(20))
            setOnClickListener { edit(a.id) }
            setOnLongClickListener { menu(it, a); true }
        }
        val left = vertical()
        left.add(text(if (a.quick) "Подремать" else Fmt.days(a.days), 13f, if (a.enabled) C.ACCENT_SOFT else C.DIM, true))
        val t = if (a.quick) Fmt.hm(a.at) else Fmt.time(a.hour, a.minute)
        left.add(text(t, 44f, C.TEXT).apply { typeface = LIGHT })
        val info = mutableListOf<String>()
        if (a.label.isNotBlank() && !a.quick) info += a.label
        if (a.mission > 0) info += Alarm.MISSIONS[a.mission]
        if (a.enabled && a.days != 0 && a.skipUntil > now) {
            Scheduler.next(a, now)?.let { info += "пропуск, дальше ${Fmt.whenAt(it)}" }
        }
        if (info.isNotEmpty()) left.add(text(info.joinToString(" · "), 13f, C.DIM))
        row.add(left, 0, WRAP, 1f)

        val right = vertical().apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        val sw = Switch(this).apply {
            isChecked = a.enabled
            tint()
            setOnCheckedChangeListener { _, on -> toggle(a.id, on) }
        }
        right.add(sw, WRAP, WRAP, end = dp(8))
        right.add(text("⋮", 22f, C.DIM).apply {
            setPadding(dp(16), dp(6), dp(12), dp(2))
            setOnClickListener { menu(it, a) }
        }, WRAP, WRAP, top = dp(4))
        row.add(right, WRAP, WRAP)
        row.alpha = if (a.enabled) 1f else 0.55f
        return row
    }

    private fun toggle(id: Int, on: Boolean) {
        val a = Store.get(this, id) ?: return
        if (!on && a.quick) {
            Store.delete(this, id)
        } else {
            a.enabled = on
            if (on) a.skipUntil = 0
            Store.put(this, a)
        }
        Scheduler.reschedule(this)
        if (on) Scheduler.next(a)?.let { toast("Зазвонит ${Fmt.until(it - System.currentTimeMillis())}") }
        h.post { refresh() }
    }

    private fun menu(anchor: View, a: Alarm) {
        val now = System.currentTimeMillis()
        val skipped = a.days != 0 && a.skipUntil > now
        val pm = PopupMenu(this, anchor)
        pm.menu.add(0, 1, 0, "Проверить")
        if (a.enabled) pm.menu.add(0, 2, 0, if (skipped) "Не пропускать" else "Пропустить следующий")
        if (!a.quick) pm.menu.add(0, 3, 0, "Копировать")
        pm.menu.add(0, 4, 0, "Удалить")
        pm.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> test(a.id)
                2 -> {
                    if (skipped) {
                        a.skipUntil = 0
                        Store.put(this, a)
                        Scheduler.reschedule(this)
                    } else {
                        Scheduler.skipNext(this, a.id)
                        Store.get(this, a.id)?.let { s -> Scheduler.next(s)?.let { toast("Следующий: ${Fmt.whenAt(it)}") } }
                    }
                    refresh()
                }
                3 -> {
                    Store.put(this, a.copy(Store.newId(this)))
                    Scheduler.reschedule(this)
                    refresh()
                }
                4 -> AlertDialog.Builder(this)
                    .setMessage("Удалить будильник ${if (a.quick) Fmt.hm(a.at) else Fmt.time(a.hour, a.minute)}?")
                    .setPositiveButton("Удалить") { _, _ ->
                        Store.delete(this, a.id)
                        if (Store.snoozeId(this) == a.id) Store.clearSnooze(this)
                        Scheduler.reschedule(this)
                        refresh()
                    }
                    .setNegativeButton("Отмена", null)
                    .show()
            }
            true
        }
        pm.show()
    }

    private fun test(id: Int) {
        AlarmService.start(this, id, true)
    }

    private fun edit(id: Int) {
        startActivity(Intent(this, EditActivity::class.java).putExtra("id", id))
    }

    private fun nap(min: Int) {
        val at = System.currentTimeMillis() + min * 60_000L
        val cal = Calendar.getInstance().apply { timeInMillis = at }
        val a = Alarm(Store.newId(this)).apply {
            quick = true
            this.at = at
            days = 0
            hour = cal.get(Calendar.HOUR_OF_DAY)
            minute = cal.get(Calendar.MINUTE)
            label = "Подремать"
            preNotify = false
            rampSec = 15
        }
        Store.put(this, a)
        Scheduler.reschedule(this)
        toast("Разбужу в ${Fmt.hm(at)}")
        refresh()
    }

    /* ---------- меню приложения: резервная копия и справка ---------- */

    private fun appMenu(anchor: View) {
        val pm = PopupMenu(this, anchor)
        pm.menu.add(0, 1, 0, "Сохранить копию будильников")
        pm.menu.add(0, 2, 0, "Восстановить из копии")
        pm.menu.add(0, 6, 0, "Обновления")
        pm.menu.add(0, 3, 0, "Если будильник не звонит")
        pm.menu.add(0, 4, 0, "О приложении")
        pm.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> startActivityForResult(
                    Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, "podyom-backup.json"),
                    RQ_EXPORT
                )
                2 -> startActivityForResult(
                    Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                        .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream")),
                    RQ_IMPORT
                )
                6 -> startActivity(Intent(this, UpdateActivity::class.java))
                3 -> AlertDialog.Builder(this).setTitle("Если будильник не звонит")
                    .setMessage(
                        "1. Исправьте все предупреждения на главном экране.\n\n" +
                            "2. Samsung: Настройки → Приложения → Подъём → Батарея → «Без ограничений». " +
                            "Также в Настройки → Батарея → Ограничения фонового использования " +
                            "убедитесь, что «Подъём» нет в «Спящих» приложениях.\n\n" +
                            "3. Xiaomi/Redmi: в настройках приложения включите «Автозапуск» и " +
                            "уберите ограничения батареи.\n\n" +
                            "4. Нажмите ⋮ у будильника → «Проверить», чтобы услышать, как он звучит."
                    )
                    .setPositiveButton("Понятно", null).show()
                4 -> AlertDialog.Builder(this).setTitle(getString(R.string.app_name))
                    .setMessage(
                        "Версия ${packageManager.getPackageInfo(packageName, 0).versionName}\n\n" +
                            "Без рекламы, без интернета, без лишнего. Мелодии не копируются в приложение, " +
                            "поэтому оно почти ничего не весит."
                    )
                    .setPositiveButton("OK", null).show()
            }
            true
        }
        pm.show()
    }

    @Deprecated("Activity result API без AndroidX")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            RQ_EXPORT -> try {
                val arr = JSONArray()
                val list = Store.all(this)
                list.forEach { arr.put(it.toJson()) }
                val json = JSONObject().put("app", "podyom").put("version", 1).put("alarms", arr).toString(2)
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
                toast("Сохранено будильников: ${list.size}")
            } catch (e: Exception) {
                toast("Не удалось сохранить")
            }
            RQ_IMPORT -> {
                val items = try {
                    val txt = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                    val arr = JSONObject(txt).getJSONArray("alarms")
                    List(arr.length()) { Alarm.fromJson(arr.getJSONObject(it)) }
                } catch (e: Exception) {
                    toast("Этот файл не подходит")
                    return
                }
                AlertDialog.Builder(this)
                    .setTitle("Найдено будильников: ${items.size}")
                    .setMessage("Добавить их к текущим или заменить текущие?")
                    .setPositiveButton("Добавить") { _, _ -> importAlarms(items, false) }
                    .setNegativeButton("Заменить") { _, _ -> importAlarms(items, true) }
                    .setNeutralButton("Отмена", null)
                    .show()
            }
        }
    }

    private fun importAlarms(items: List<Alarm>, replace: Boolean) {
        val list = if (replace) mutableListOf() else Store.all(this)
        if (replace) {
            Store.saveAll(this, emptyList())
            Store.clearSnooze(this)
        }
        for (a in items) {
            a.id = Store.newId(this)
            list += a
            Store.saveAll(this, list)
        }
        Scheduler.reschedule(this)
        refresh()
        toast("Готово")
    }

    companion object {
        private const val RQ_EXPORT = 21
        private const val RQ_IMPORT = 22
    }
}
