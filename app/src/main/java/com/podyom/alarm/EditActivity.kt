package com.podyom.alarm

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import org.json.JSONObject
import java.util.Locale

class EditActivity : Activity() {

    private lateinit var a: Alarm
    private var isNew = false
    private lateinit var untilText: TextView
    private val dayViews = arrayOfNulls<TextView>(7)
    private lateinit var everyDay: CheckBox
    private var updatingDays = false
    private val values = mutableMapOf<String, TextView>()
    private val rowViews = mutableMapOf<String, View>()
    private var player: MediaPlayer? = null
    private var playBtn: TextView? = null
    private lateinit var volText: TextView
    private lateinit var hourPicker: NumberPicker
    private lateinit var minutePicker: NumberPicker
    private var seriesText: TextView? = null
    /** Массовое изменение: id выбранных будильников. */
    private var bulkIds: IntArray? = null
    private var original: JSONObject? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra("id", -1)
        bulkIds = intent.getIntArrayExtra("ids")?.takeIf { it.isNotEmpty() }
        val bulkFirst = bulkIds?.let { ids -> Store.get(this, ids[0]) }
        a = savedInstanceState?.getString("state")?.let { Alarm.fromJson(JSONObject(it)) }
            ?: bulkFirst
            ?: Store.get(this, id)
            ?: Alarm(-1)
        original = savedInstanceState?.getString("original")?.let { JSONObject(it) } ?: bulkFirst?.toJson()
        isNew = a.id < 0 && bulkIds == null
        if (a.quick) {
            a.quick = false
            a.days = 0
            if (a.label == "Подремать") a.label = ""
        }
        build()
        updateDays()
        updateRows()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("state", a.toJson().toString())
        original?.let { outState.putString("original", it.toString()) }
    }

    override fun onPause() {
        super.onPause()
        stopPreview()
    }

    private fun build() {
        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val scroll = ScrollView(this)
        val col = vertical().apply { setPadding(dp(16), dp(6), dp(16), dp(110)) }

        val top = horizontal()
        top.add(text("✕", 22f, C.DIM).apply {
            setPadding(dp(8), dp(10), dp(16), dp(10))
            setOnClickListener { finish() }
        }, WRAP, WRAP)
        val title = when {
            bulkIds != null -> "Изменить: ${bulkIds!!.size} шт."
            isNew -> "Новый будильник"
            else -> "Будильник"
        }
        top.add(text(title, 18f, C.TEXT, true), 0, WRAP, 1f)
        col.add(top)
        if (bulkIds != null) {
            col.add(text(
                "Меняйте только нужное — остальные настройки у каждого будильника останутся как были. " +
                    "Время и дни здесь не меняются.", 13f, C.DIM
            ), top = dp(4), start = dp(6), end = dp(6))
        }

        // Время
        val timeCard = vertical().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(14))
            background = rr(C.CARD, dpf(20))
        }
        val pickers = horizontal().apply { gravity = Gravity.CENTER }
        hourPicker = picker(23, a.hour) { a.hour = it; updateUntil() }
        minutePicker = picker(59, a.minute) { a.minute = it; updateUntil() }
        pickers.add(hourPicker, WRAP, WRAP)
        pickers.add(text(":", 40f, C.TEXT).apply {
            setPadding(dp(14), 0, dp(14), dp(6))
            setOnClickListener { typeTime(true) }
        }, WRAP, WRAP)
        pickers.add(minutePicker, WRAP, WRAP)
        timeCard.add(pickers, WRAP, WRAP)
        timeCard.add(text("⌨  Ввести с клавиатуры", 14f, C.ACCENT, true).apply {
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setOnClickListener { typeTime(true) }
        }, WRAP, WRAP)
        untilText = text("", 14f, C.DIM).apply { gravity = Gravity.CENTER }
        timeCard.add(untilText, top = dp(4))
        seriesText = text("", 15f, C.TEXT, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(10))
            clickBg(C.CARD2, dpf(14))
            setOnClickListener { seriesDialog() }
        }
        timeCard.add(seriesText!!, WRAP, WRAP, top = dp(10))
        col.add(timeCard, top = dp(6))

        // Название
        val label = EditText(this).apply {
            hint = "Название (необязательно)"
            setHintTextColor(C.DIM)
            setTextColor(C.TEXT)
            textSize = 16f
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            setText(a.label)
            background = rr(C.CARD, dpf(16))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { a.label = s?.toString()?.trim() ?: "" }
            })
        }
        col.add(label, top = dp(12))
        if (bulkIds != null) { timeCard.visibility = View.GONE; label.visibility = View.GONE }

        // Дни
        val daysCard = vertical().apply {
            setPadding(dp(14), dp(10), dp(14), dp(14))
            background = rr(C.CARD, dpf(20))
        }
        val dHead = horizontal()
        dHead.add(text("Повтор", 16f, C.TEXT, true), 0, WRAP, 1f)
        everyDay = CheckBox(this).apply {
            text = "Ежедневно"
            setTextColor(C.TEXT)
            buttonTintList = android.content.res.ColorStateList.valueOf(C.ACCENT)
            setOnCheckedChangeListener { _, on ->
                if (!updatingDays) { a.days = if (on) 127 else 0; updateDays() }
            }
        }
        dHead.add(everyDay, WRAP, WRAP)
        daysCard.add(dHead)
        val dRow = LinearLayout(this)
        for (i in 0..6) {
            val t = text(Fmt.DAY_SHORT[i], 14f, C.TEXT, true).apply {
                gravity = Gravity.CENTER
                setOnClickListener { a.days = a.days xor (1 shl i); updateDays() }
            }
            dayViews[i] = t
            dRow.add(t, 0, dp(42), 1f, start = dp(3), end = dp(3))
        }
        daysCard.add(dRow, top = dp(8))
        daysCard.add(text("Если не выбрать дни — зазвонит один раз", 12f, C.DIM), top = dp(8))
        col.add(daysCard, top = dp(12))
        if (bulkIds != null) daysCard.visibility = View.GONE

        // Выключение
        val off = section(col, "Как выключать")
        row(off, "mission", "Миссия") {
            choose("Миссия для выключения", Alarm.MISSIONS, a.mission) { a.mission = it }
        }
        row(off, "level", "Сложность") {
            choose("Сложность", Alarm.LEVELS, a.missionLevel - 1) { a.missionLevel = it + 1 }
        }
        row(off, "count", "Сколько раз") {
            choose("Сколько заданий решить", COUNTS, a.missionCount - 1) { a.missionCount = it + 1 }
        }
        row(off, "try", "Попробовать миссию") { tryMission() }
        row(off, "wake", "Проверка «Я проснулся»") {
            choose(
                "Проверка «Я проснулся»", WakeCheck.NAMES, WakeCheck.OPTIONS.indexOf(a.wakeCheck),
                "После выключения спрошу «Вы проснулись?». Если за 90 секунд не нажать «Я встал», будильник зазвонит снова."
            ) { a.wakeCheck = WakeCheck.OPTIONS[it] }
        }
        row(off, "wakeMax", "Переспрашивать") {
            choose(
                "Сколько раз переспрашивать", WAKE_MAX_NAMES, WAKE_MAX.indexOf(a.wakeMax),
                "Сколько раз подряд проверка может снова будить. Потом оставит в покое."
            ) { a.wakeMax = WAKE_MAX[it] }
        }
        switchRow(off, "Не проверять ночью", "Если выключили с 0:00 до 5:00", a.wakeNight, "wakeNight") { a.wakeNight = it }
        switchRow(
            off, "Усиление, если не просыпаюсь",
            "Повторные звонки сразу громко и с сильной вибрацией, с 3-го — фонарик, миссия сложнее, без «Отложить»",
            a.escalate, "escalate"
        ) { a.escalate = it }

        // Звук
        val snd = section(col, "Звук")
        row(snd, "sound", "Мелодия") { chooseSound() }
        val volRow = horizontal().apply { setPadding(dp(12), dp(10), dp(16), dp(12)) }
        playBtn = text("▶", 16f, C.TEXT).apply {
            gravity = Gravity.CENTER
            clickBg(C.CARD2, dpf(22))
            setOnClickListener { togglePreview() }
        }
        volRow.add(playBtn!!, dp(44), dp(44))
        val seek = SeekBar(this).apply {
            max = 100
            progress = a.volume
            progressTintList = android.content.res.ColorStateList.valueOf(C.ACCENT)
            thumbTintList = android.content.res.ColorStateList.valueOf(C.ACCENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    a.volume = p.coerceAtLeast(5)
                    volText.text = "${a.volume}%"
                    player?.setVolume(a.volume / 100f, a.volume / 100f)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        volRow.add(seek, 0, WRAP, 1f, start = dp(6))
        volText = text("${a.volume}%", 14f, C.DIM).apply { gravity = Gravity.END }
        volRow.add(volText, dp(48), WRAP)
        snd.add(volRow)
        switchRow(snd, "Вибрация", null, a.vibrate) { a.vibrate = it }
        row(snd, "ramp", "Плавное нарастание") {
            choose("Громкость нарастает за", RAMP_NAMES, RAMP.indexOf(a.rampSec),
                "Звонок начинается тихо и за это время доходит до выбранной громкости.") { a.rampSec = RAMP[it] }
        }
        row(snd, "keys", "Кнопки громкости") {
            choose("Кнопки громкости во время звонка", KEYS, a.volumeKeys,
                "Работают и тогда, когда экрана будильника не видно.") { a.volumeKeys = it }
        }

        // Отложить
        val sn = section(col, "Отложить")
        row(sn, "snoozeMin", "Интервал") {
            choose("Отложить на", SNOOZE_MIN.map { "$it мин" }.toTypedArray(), SNOOZE_MIN.indexOf(a.snoozeMin)) {
                a.snoozeMin = SNOOZE_MIN[it]
            }
        }
        row(sn, "snoozeMax", "Сколько раз") {
            choose("Сколько раз можно отложить", SNOOZE_MAX_NAMES, SNOOZE_MAX.indexOf(a.snoozeMax)) {
                a.snoozeMax = SNOOZE_MAX[it]
            }
        }

        // Прочее
        val other = section(col, "Прочее")
        switchRow(other, "Напоминание за час", "Отсчёт в шторке и кнопка «Выключить заранее»", a.preNotify) {
            a.preNotify = it
        }
        row(other, "group", "Папка") { chooseGroup() }

        if (!isNew && bulkIds == null) {
            col.add(text("Удалить будильник", 16f, C.BAD, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(16), 0, dp(16))
                setOnClickListener { confirmDelete() }
            }, top = dp(16))
        }

        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        val save = button("Сохранить") { save() }
        root.addView(save, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply {
            setMargins(dp(16), 0, dp(16), dp(18))
        })
        setContentView(root)
    }

    private fun picker(max: Int, value: Int, onChange: (Int) -> Unit) = NumberPicker(this).apply {
        minValue = 0
        maxValue = max
        displayedValues = Array(max + 1) { String.format(Locale.US, "%02d", it) }
        this.value = value
        wrapSelectorWheel = true
        descendantFocusability = NumberPicker.FOCUS_BLOCK_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 29) {
            textColor = C.TEXT
            textSize = sp(34f)
            selectionDividerHeight = dp(1)
        }
        setOnValueChangedListener { _, _, v -> onChange(v) }
        tapToType(this, max == 23)
    }

    /** Короткое нажатие по центральной цифре открывает ввод с клавиатуры. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun tapToType(p: NumberPicker, hours: Boolean) {
        var x = 0f
        var y = 0f
        var t = 0L
        p.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { x = e.x; y = e.y; t = e.eventTime }
                android.view.MotionEvent.ACTION_UP -> {
                    val still = kotlin.math.abs(e.x - x) < dp(10) && kotlin.math.abs(e.y - y) < dp(10)
                    val middle = e.y > v.height / 3f && e.y < v.height * 2 / 3f
                    if (still && middle && e.eventTime - t < 350) v.post { typeTime(hours) }
                }
            }
            false
        }
    }

    private fun typeTime(focusHours: Boolean) {
        fun field(v: Int) = EditText(this).apply {
            setText(String.format(Locale.US, "%02d", v))
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf<android.text.InputFilter>(android.text.InputFilter.LengthFilter(2))
            textSize = 40f
            gravity = Gravity.CENTER
            setTextColor(C.TEXT)
            setSelectAllOnFocus(true)
            background = rr(C.CARD2, dpf(14))
        }
        val hEd = field(a.hour)
        val mEd = field(a.minute)
        val box = horizontal().apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(20), dp(16), dp(8))
        }
        box.add(hEd, dp(96), dp(80))
        box.add(text(":", 40f, C.TEXT).apply { setPadding(dp(12), 0, dp(12), dp(6)) }, WRAP, WRAP)
        box.add(mEd, dp(96), dp(80))
        hEd.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (hEd.hasFocus() && (s?.length ?: 0) == 2) mEd.requestFocus()
            }
        })
        val dlg = AlertDialog.Builder(this)
            .setTitle("Время будильника")
            .setView(box)
            .setPositiveButton("Готово") { _, _ ->
                val hh = hEd.text.toString().toIntOrNull()
                val mm = mEd.text.toString().toIntOrNull() ?: 0
                if (hh == null || hh !in 0..23 || mm !in 0..59) {
                    toast("Часы 0–23, минуты 0–59")
                } else {
                    a.hour = hh
                    a.minute = mm
                    hourPicker.value = hh
                    minutePicker.value = mm
                    updateUntil()
                }
            }
            .setNegativeButton("Отмена", null)
            .create()
        dlg.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dlg.show()
        (if (focusHours) hEd else mEd).requestFocus()
    }

    private fun section(col: LinearLayout, title: String): LinearLayout {
        col.add(text(title, 14f, C.DIM, true).apply { setPadding(dp(6), 0, 0, 0) }, top = dp(22), bottom = dp(8))
        val card = vertical().apply {
            background = rr(C.CARD, dpf(20))
            clipToOutline = true
        }
        col.add(card)
        return card
    }

    private fun row(card: LinearLayout, key: String, title: String, onClick: () -> Unit) {
        val r = horizontal().apply {
            setPadding(dp(16), dp(15), dp(14), dp(15))
            rippleOnly()
            setOnClickListener { onClick() }
        }
        r.add(text(title, 16f), 0, WRAP, 1f)
        val v = text("", 15f, C.DIM).apply { gravity = Gravity.END }
        r.add(v, WRAP, WRAP, start = dp(8))
        r.add(text("›", 20f, C.DIM).apply { setPadding(dp(10), 0, 0, 0) }, WRAP, WRAP)
        card.add(r)
        values[key] = v
        rowViews[key] = r
    }

    private fun switchRow(
        card: LinearLayout, title: String, sub: String?, checked: Boolean, key: String? = null,
        onChange: (Boolean) -> Unit
    ) {
        val r = horizontal().apply { setPadding(dp(16), dp(10), dp(12), dp(10)) }
        val texts = vertical()
        texts.add(text(title, 16f))
        if (sub != null) texts.add(text(sub, 12f, C.DIM))
        r.add(texts, 0, WRAP, 1f)
        val sw = Switch(this).apply {
            isChecked = checked
            tint()
            setOnCheckedChangeListener { _, on -> onChange(on) }
        }
        r.add(sw, WRAP, WRAP)
        r.setOnClickListener { sw.toggle() }
        r.rippleOnly()
        card.add(r)
        if (key != null) rowViews[key] = r
    }

    private fun choose(
        title: String, items: Array<String>, selected: Int, hint: String? = null,
        onPick: (Int) -> Unit
    ) {
        val b = AlertDialog.Builder(this)
        if (hint == null) b.setTitle(title) else b.setCustomTitle(vertical().apply {
            setPadding(dp(24), dp(20), dp(24), dp(4))
            add(text(title, 19f, C.TEXT, true))
            add(text(hint, 14f, C.DIM), top = dp(6))
        })
        b
            .setSingleChoiceItems(items, selected) { d, w ->
                d.dismiss()
                onPick(w)
                updateRows()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun updateRows() {
        values["mission"]?.text = Alarm.MISSIONS[a.mission]
        values["level"]?.text = when (a.mission) {
            4 -> "${Alarm.LEVELS[a.missionLevel - 1]} · ${10 + a.missionLevel * 10} раз"
            else -> Alarm.LEVELS[a.missionLevel - 1]
        }
        values["count"]?.text = COUNTS[a.missionCount - 1]
        rowViews["level"]?.visibility = if (a.mission == 0) View.GONE else View.VISIBLE
        rowViews["count"]?.visibility = if (a.mission == 0 || a.mission == 4) View.GONE else View.VISIBLE
        rowViews["try"]?.visibility = if (a.mission == 0) View.GONE else View.VISIBLE
        values["try"]?.text = ""
        values["wake"]?.text = WakeCheck.NAMES.getOrElse(WakeCheck.OPTIONS.indexOf(a.wakeCheck)) { "${a.wakeCheck} мин" }
        values["wakeMax"]?.text = WAKE_MAX_NAMES.getOrElse(WAKE_MAX.indexOf(a.wakeMax)) { "${a.wakeMax}" }
        val wakeOn = if (a.wakeCheck > 0) View.VISIBLE else View.GONE
        rowViews["wakeMax"]?.visibility = wakeOn
        rowViews["wakeNight"]?.visibility = wakeOn
        values["group"]?.text = a.group.ifBlank { "Без папки" }
        updateSeriesLabel()
        values["sound"]?.text = a.soundName.ifBlank { "По умолчанию" }
        values["ramp"]?.text = RAMP_NAMES.getOrElse(RAMP.indexOf(a.rampSec)) { "${a.rampSec} с" }
        values["keys"]?.text = KEYS_SHORT[a.volumeKeys]
        values["snoozeMin"]?.text = "${a.snoozeMin} мин"
        values["snoozeMax"]?.text = SNOOZE_MAX_NAMES.getOrElse(SNOOZE_MAX.indexOf(a.snoozeMax)) { "${a.snoozeMax}" }
    }

    private fun updateDays() {
        updatingDays = true
        for (i in 0..6) {
            val on = (a.days shr i) and 1 == 1
            dayViews[i]?.apply {
                background = rr(if (on) C.ACCENT else C.CARD2, dpf(21))
                setTextColor(if (on) C.ON_ACCENT else C.TEXT)
            }
        }
        everyDay.isChecked = a.days == 127
        updatingDays = false
        updateUntil()
    }

    private fun updateUntil() {
        val tmp = Alarm.fromJson(a.toJson()).apply { enabled = true; skipUntil = 0; quick = false }
        val now = System.currentTimeMillis()
        untilText.text = Scheduler.next(tmp, now)?.let { "Зазвонит ${Fmt.until(it - now)} · ${Fmt.whenAt(it)}" } ?: ""
        updateSeriesLabel()
    }

    private fun updateSeriesLabel() {
        seriesText?.text = if (a.isSeries) {
            val end = a.startMin + a.spanMin
            "Серия: ${a.count} раз, каждые ${a.interval} мин, до ${Fmt.time(end / 60 % 24, end % 60)}  ›"
        } else "＋ Несколько будильников подряд"
    }

    /* ---------- серия: любые два поля из трёх, третье считается ---------- */

    private fun seriesDialog() {
        val box = vertical().apply { setPadding(dp(22), dp(8), dp(22), dp(4)) }
        box.add(text("Начало — ${Fmt.time(a.hour, a.minute)} (время сверху). Заполните любые два поля, третье посчитаю сам.", 14f, C.DIM))
        fun field(hint: String, type: Int) = EditText(this).apply {
            this.hint = hint
            setHintTextColor(C.DIM)
            setTextColor(C.TEXT)
            textSize = 20f
            inputType = type
            gravity = Gravity.CENTER
            setSelectAllOnFocus(true)
            background = rr(C.CARD2, dpf(12))
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val timeType = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME
        val endEd = field("ЧЧ:ММ", timeType)
        val cntEd = field("раз", InputType.TYPE_CLASS_NUMBER)
        val intEd = field("мин", InputType.TYPE_CLASS_NUMBER)
        val fields = listOf(endEd, cntEd, intEd)
        for ((title, ed) in listOf("До (последний)" to endEd, "Сколько раз" to cntEd, "Каждые, мин" to intEd)) {
            val row = horizontal()
            row.add(text(title, 16f), 0, WRAP, 1f)
            row.add(ed, dp(120), WRAP)
            box.add(row, top = dp(10))
        }
        val result = text("", 15f, C.TEXT, true)
        box.add(result, top = dp(14))

        val order = mutableListOf<Int>()
        var updating = false
        var okCount = 0
        var okInterval = 0
        val start = a.startMin
        fun minutesOf(t: String): Int? {
            val digits = t.filter { it.isDigit() }
            val (h, m) = when {
                t.contains(':') || t.contains('.') -> {
                    val parts = t.split(':', '.')
                    (parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null) to (parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0)
                }
                digits.length <= 2 -> (digits.toIntOrNull() ?: return null) to 0
                else -> (digits.dropLast(2).toIntOrNull() ?: return null) to digits.takeLast(2).toInt()
            }
            if (h !in 0..23 || m !in 0..59) return null
            return h * 60 + m
        }
        fun set(ed: EditText, v: String) { updating = true; ed.setText(v); updating = false }
        fun recompute() {
            okCount = 0; okInterval = 0
            if (order.size < 2) { result.text = "Заполните ещё ${2 - order.size} поле(я)"; result.setTextColor(C.DIM); return }
            val missing = (0..2).first { it !in order.takeLast(2) }
            val end = minutesOf(endEd.text.toString())
            val cnt = cntEd.text.toString().toIntOrNull()
            val itv = intEd.text.toString().toIntOrNull()
            var c = 0; var i = 0
            when (missing) {
                0 -> if (cnt != null && itv != null) { c = cnt; i = itv }
                1 -> if (end != null && itv != null && itv > 0) {
                    val span = (end - start + 1440) % 1440
                    i = itv; c = span / itv + 1
                }
                2 -> if (end != null && cnt != null && cnt >= 2) {
                    val span = (end - start + 1440) % 1440
                    c = cnt; i = span / (cnt - 1)
                }
            }
            if (c < 2 || c > 60 || i < 1 || (c - 1) * i >= 1440) {
                result.text = "Так не получится: от 2 до 60 будильников, интервал от 1 минуты, всё в пределах суток"
                result.setTextColor(C.BAD)
                return
            }
            val last = start + (c - 1) * i
            val lastStr = Fmt.time(last / 60 % 24, last % 60)
            when (missing) {
                0 -> set(endEd, lastStr)
                1 -> set(cntEd, "$c")
                2 -> set(intEd, "$i")
            }
            okCount = c; okInterval = i
            val list = (0 until minOf(c, 4)).joinToString(", ") { val m = start + it * i; Fmt.time(m / 60 % 24, m % 60) }
            val exact = end == null || missing == 0 || (end - start + 1440) % 1440 == (c - 1) * i
            result.text = "$c будильников: $list${if (c > 4) " … " else ""}${if (c > 4) lastStr else ""}" +
                if (!exact) "\nРовно не делится — последний будет в $lastStr" else ""
            result.setTextColor(C.TEXT)
        }
        fields.forEachIndexed { idx, ed ->
            ed.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(e: Editable?) {
                    if (updating) return
                    order.remove(idx)
                    if (!e.isNullOrBlank()) order.add(idx)
                    recompute()
                }
            })
        }
        if (a.isSeries) {
            set(cntEd, "${a.count}"); set(intEd, "${a.interval}")
            order.addAll(listOf(1, 2))
            recompute()
        } else recompute()

        val b = AlertDialog.Builder(this)
            .setTitle("Несколько будильников подряд")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Готово") { _, _ ->
                if (okCount >= 2) {
                    a.count = okCount; a.interval = okInterval
                    updateSeriesLabel(); updateUntil()
                } else toast("Серия не задана: заполните два поля")
            }
            .setNegativeButton("Отмена", null)
        if (a.isSeries) b.setNeutralButton("Убрать серию") { _, _ -> a.count = 1; updateSeriesLabel(); updateUntil() }
        val dlg = b.create()
        dlg.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dlg.show()
    }

    /* ---------- папка ---------- */

    private fun chooseGroup() {
        val groups = Store.all(this).map { it.group }.filter { it.isNotBlank() }.distinct().sorted()
        val items = listOf("Без папки") + groups + "Новая папка…"
        choose("Папка", items.toTypedArray(), if (a.group.isBlank()) 0 else groups.indexOf(a.group) + 1) { w ->
            when {
                w == 0 -> a.group = ""
                w <= groups.size -> a.group = groups[w - 1]
                else -> askText("Новая папка", "Например: Будни, Выходные, Ночные") { name ->
                    a.group = name
                    updateRows()
                }
            }
        }
    }

    /* ---------- мелодия ---------- */

    /** Выбор мелодии: стандартная, системные, новый файл и «Мои мелодии» — всё, что выбирали раньше. */
    private fun chooseSound() {
        val saved = Store.sounds(this)
        val items = mutableListOf("Мелодия по умолчанию", "Системные мелодии…", "Добавить аудиофайл…")
        saved.forEach { (u, n) -> items += (if (u == a.sound) "✓  " else "♪  ") + n }
        if (saved.isNotEmpty()) items += "Убрать из «Моих мелодий»…"
        AlertDialog.Builder(this)
            .setTitle(if (saved.isEmpty()) "Мелодия" else "Мелодия · мои мелодии ниже")
            .setItems(items.toTypedArray()) { _, w ->
                when {
                    w == 0 -> { a.sound = null; a.soundName = "" }
                    w == 1 -> pickRingtone()
                    w == 2 -> pickFile()
                    w - 3 < saved.size -> {
                        val (u, n) = saved[w - 3]
                        a.sound = u
                        a.soundName = n
                        Store.addSound(this, u, n)
                    }
                    else -> removeSounds(saved)
                }
                stopPreview()
                updateRows()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun removeSounds(saved: List<Pair<String, String>>) {
        val checked = BooleanArray(saved.size)
        AlertDialog.Builder(this)
            .setTitle("Убрать из «Моих мелодий»")
            .setMultiChoiceItems(saved.map { it.second }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton("Убрать") { _, _ ->
                val used = Store.all(this).mapNotNull { it.sound }.toSet() + listOfNotNull(a.sound)
                val keep = saved.filterIndexed { i, _ -> !checked[i] }
                saved.filterIndexed { i, _ -> checked[i] }.forEach { (u, _) ->
                    if (u !in used) runCatching {
                        contentResolver.releasePersistableUriPermission(Uri.parse(u), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
                Store.saveSounds(this, keep)
                toast("Готово")
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    private fun pickRingtone() {
        val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Мелодия будильника")
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, a.sound?.let { Uri.parse(it) })
        try {
            startActivityForResult(i, RQ_RINGTONE)
        } catch (e: Exception) {
            toast("Не удалось открыть список мелодий")
        }
    }

    private fun pickFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
        try {
            startActivityForResult(i, RQ_FILE)
        } catch (e: Exception) {
            toast("Не удалось открыть файлы")
        }
    }

    @Deprecated("Activity result API без AndroidX")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        when (requestCode) {
            RQ_RINGTONE -> {
                val u = data.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                if (u == null || RingtoneManager.isDefault(u)) {
                    a.sound = null
                    a.soundName = ""
                } else {
                    a.sound = u.toString()
                    a.soundName = runCatching { RingtoneManager.getRingtone(this, u).getTitle(this) }.getOrNull() ?: "Мелодия"
                    Store.addSound(this, a.sound!!, a.soundName)
                }
            }
            RQ_FILE -> {
                val u = data.data ?: return
                runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                a.sound = u.toString()
                a.soundName = displayName(u) ?: "Свой файл"
                Store.addSound(this, a.sound!!, a.soundName)
            }
        }
        stopPreview()
        updateRows()
    }

    private fun displayName(u: Uri): String? = try {
        contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.substringBeforeLast('.') else null
        }
    } catch (e: Exception) {
        null
    }

    private fun togglePreview() {
        if (player != null) {
            stopPreview()
            return
        }
        val uri = a.sound?.let { Uri.parse(it) } ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            )
            mp.setDataSource(this, uri)
            mp.isLooping = true
            mp.prepare()
            mp.setVolume(a.volume / 100f, a.volume / 100f)
            mp.start()
            player = mp
            playBtn?.text = "■"
        } catch (e: Exception) {
            mp.release()
            toast("Не удалось воспроизвести мелодию")
        }
    }

    private fun stopPreview() {
        player?.let {
            runCatching { it.stop() }
            it.release()
        }
        player = null
        playBtn?.text = "▶"
    }

    /* ---------- действия ---------- */

    private fun tryMission() {
        stopPreview()
        AlarmService.startPreview(this, a)
    }

    private fun save() {
        stopPreview()
        val ids = bulkIds
        val orig = original
        if (ids != null && orig != null) {
            // Меняем только то, что поменяли здесь.
            val now = a.toJson()
            val skip = setOf("id", "hour", "minute", "days", "enabled", "label", "skipUntil", "quick", "at", "count", "interval")
            val keys = now.keys().asSequence().filter { it !in skip && now.opt(it)?.toString() != orig.opt(it)?.toString() }.toList()
            for (id in ids) {
                val x = Store.get(this, id) ?: continue
                val j = x.toJson()
                for (k in keys) j.put(k, now.opt(k))
                Store.put(this, Alarm.fromJson(j))
            }
            Scheduler.reschedule(this)
            toast(if (keys.isEmpty()) "Ничего не изменено" else "Изменено будильников: ${ids.size}")
            finish()
            return
        }
        if (a.id < 0) a.id = Store.newId(this)
        a.enabled = true
        a.skipUntil = 0
        Store.put(this, a)
        Scheduler.reschedule(this)
        Scheduler.next(a)?.let { toast("Зазвонит ${Fmt.until(it - System.currentTimeMillis())}") }
        finish()
    }

    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setMessage("Удалить этот будильник?")
            .setPositiveButton("Удалить") { _, _ ->
                Store.delete(this, a.id)
                if (Store.snoozeId(this) == a.id) Store.clearSnooze(this)
                Scheduler.reschedule(this)
                finish()
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    companion object {
        private const val RQ_RINGTONE = 31
        private const val RQ_FILE = 32
        private val COUNTS = arrayOf("1 раз", "2 раза", "3 раза", "4 раза", "5 раз")
        private val RAMP = listOf(0, 15, 30, 60, 180, 300)
        private val RAMP_NAMES = arrayOf("Выкл", "15 секунд", "30 секунд", "1 минута", "3 минуты", "5 минут")
        private val KEYS = arrayOf(
            "Тише на 1 минуту (потом плавно громче)",
            "Отложить будильник",
            "Как обычно — менять громкость"
        )
        private val KEYS_SHORT = arrayOf("Тише на минуту", "Отложить", "Как обычно")
        private val SNOOZE_MIN = listOf(1, 3, 5, 10, 15, 20, 30)
        private val SNOOZE_MAX = listOf(0, 1, 2, 3, 5, 10, -1)
        private val WAKE_MAX = listOf(1, 2, 3, -1)
        private val WAKE_MAX_NAMES = arrayOf("1 раз", "2 раза", "3 раза", "Без ограничений")
        private val SNOOZE_MAX_NAMES = arrayOf("Нельзя", "1 раз", "2 раза", "3 раза", "5 раз", "10 раз", "Без ограничений")
    }
}
