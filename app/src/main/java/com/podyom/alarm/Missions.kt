package com.podyom.alarm

import android.app.Activity
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

abstract class Mission(
    protected val act: Activity,
    protected val level: Int,
    protected val onActivity: () -> Unit,
    private val onDone: () -> Unit
) {
    abstract val view: View
    protected var done = false
    open fun stop() {}
    protected fun complete() {
        if (done) return
        done = true
        stop()
        onDone()
    }

    companion object {
        fun create(act: Activity, type: Int, level: Int, onActivity: () -> Unit, onDone: () -> Unit): Mission =
            when (type) {
                2 -> TypingMission(act, level, onActivity, onDone)
                3 -> TilesMission(act, level, onActivity, onDone)
                4 -> ShakeMission(act, level, onActivity, onDone)
                else -> MathMission(act, level, onActivity, onDone)
            }
    }
}

/* ---------------- Математика ---------------- */

class MathMission(act: Activity, level: Int, onActivity: () -> Unit, onDone: () -> Unit) :
    Mission(act, level, onActivity, onDone) {

    private val question: String
    private val answer: Int
    private var input = ""
    private lateinit var answerBox: TextView
    private val h = Handler(Looper.getMainLooper())
    override lateinit var view: View

    init {
        val (q, ans) = gen(level)
        question = q
        answer = ans
        with(act) {
            val col = vertical().apply { gravity = Gravity.CENTER_HORIZONTAL }
            col.add(space(), MATCH, 0, 1f)
            col.add(text("$question =", 44f, C.TEXT, true).apply { gravity = Gravity.CENTER })
            answerBox = text("", 40f, C.TEXT, true).apply {
                gravity = Gravity.CENTER
                background = rr(C.CARD, dpf(18))
            }
            col.add(answerBox, MATCH, dp(80), top = dp(22), start = dp(30), end = dp(30))
            col.add(space(), MATCH, 0, 1f)
            val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK")
            for (r in 0 until 4) {
                val row = horizontal()
                for (k in keys.subList(r * 3, r * 3 + 3)) {
                    val ok = k == "OK"
                    val b = button(k, if (ok) C.ACCENT else C.CARD2, if (ok) C.ON_ACCENT else C.TEXT) { press(k) }
                    b.textSize = 26f
                    row.add(b, 0, dp(66), 1f, top = dp(5), bottom = dp(5), start = dp(5), end = dp(5))
                }
                col.add(row)
            }
            view = col
        }
    }

    private fun press(k: String) {
        onActivity()
        when (k) {
            "⌫" -> input = input.dropLast(1)
            "OK" -> { check(); return }
            else -> if (input.length < 6) input += k
        }
        answerBox.text = input
    }

    private fun check() {
        if (input.toIntOrNull() == answer) {
            answerBox.background = rr(0xFF173A28.toInt(), act.dpf(18))
            h.postDelayed({ complete() }, 250)
            return
        }
        input = ""
        answerBox.text = ""
        answerBox.background = rr(0xFF4A1C26.toInt(), act.dpf(18))
        answerBox.animate().translationX(act.dpf(12)).setDuration(60).withEndAction {
            answerBox.animate().translationX(-act.dpf(12)).setDuration(60).withEndAction {
                answerBox.animate().translationX(0f).setDuration(60).start()
            }.start()
        }.start()
        h.postDelayed({ answerBox.background = rr(C.CARD, act.dpf(18)) }, 600)
    }

    override fun stop() {
        h.removeCallbacksAndMessages(null)
    }

    companion object {
        fun gen(level: Int): Pair<String, Int> {
            val r = Random
            return when (level) {
                1 -> { val a = r.nextInt(2, 10); val b = r.nextInt(2, 10); "$a + $b" to a + b }
                2 -> {
                    val a = r.nextInt(11, 50); val b = r.nextInt(3, 10)
                    if (r.nextBoolean()) "$a + $b" to a + b else "$a − $b" to a - b
                }
                3 -> {
                    val a = r.nextInt(25, 100); val b = r.nextInt(11, a - 5)
                    if (r.nextBoolean()) "$a + $b" to a + b else "$a − $b" to a - b
                }
                4 -> { val a = r.nextInt(3, 10); val b = r.nextInt(3, 10); val c = r.nextInt(10, 50); "$a × $b + $c" to a * b + c }
                else -> { val a = r.nextInt(11, 20); val b = r.nextInt(3, 10); val c = r.nextInt(11, 100); "$a × $b + $c" to a * b + c }
            }
        }
    }
}

/* ---------------- Набор текста ---------------- */

class TypingMission(act: Activity, level: Int, onActivity: () -> Unit, onDone: () -> Unit) :
    Mission(act, level, onActivity, onDone) {

    private val target: String = pick(level)
    private lateinit var phrase: TextView
    private lateinit var edit: EditText
    override lateinit var view: View

    init {
        with(act) {
            val col = vertical().apply { gravity = Gravity.CENTER_HORIZONTAL }
            col.add(space(), MATCH, 0, 1f)
            col.add(text("Наберите фразу", 15f, C.DIM).apply { gravity = Gravity.CENTER })
            phrase = text(target, 24f, C.TEXT, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(20), dp(20), dp(20))
                background = rr(C.CARD, dpf(18))
            }
            col.add(phrase, top = dp(12))
            edit = EditText(this).apply {
                hint = "Печатайте здесь"
                setHintTextColor(C.DIM)
                setTextColor(C.TEXT)
                textSize = 20f
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE
                background = rr(C.CARD2, dpf(16))
                setPadding(dp(16), dp(14), dp(16), dp(14))
            }
            col.add(edit, top = dp(16))
            col.add(space(), MATCH, 0, 1.4f)
            view = col
        }
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                onActivity()
                val typed = s?.toString() ?: ""
                highlight(typed)
                if (norm(typed) == norm(target)) {
                    hideKeyboard()
                    complete()
                }
            }
        })
        edit.post {
            edit.requestFocus()
            act.getSystemService(InputMethodManager::class.java).showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun highlight(typed: String) {
        var n = 0
        val t = target.lowercase().replace('ё', 'е')
        val u = typed.lowercase().replace('ё', 'е')
        while (n < t.length && n < u.length && t[n] == u[n]) n++
        val sp = SpannableString(target)
        if (n > 0) sp.setSpan(ForegroundColorSpan(C.OK), 0, n, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        phrase.text = sp
    }

    private fun hideKeyboard() {
        act.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(edit.windowToken, 0)
    }

    override fun stop() = hideKeyboard()

    companion object {
        private val SHORT = listOf(
            "Доброе утро", "Я уже проснулся", "Новый день начался", "Вставай и действуй",
            "Я встаю вовремя", "Пора умыться", "Сегодня будет хороший день", "Утро вечера мудренее"
        )
        private val MEDIUM = listOf(
            "Каждое утро это новый шанс начать заново",
            "Я встаю сразу и не откладываю будильник",
            "Стакан воды и немного света помогут проснуться",
            "Хороший день начинается с раннего подъёма"
        )
        private val LONG = listOf(
            "Дисциплина это делать то что нужно даже когда не хочется",
            "Кто рано встаёт тому весь день даётся легче и спокойнее",
            "Я открываю глаза встаю с кровати и начинаю свой день с улыбкой",
            "Сегодня я сделаю хотя бы один маленький шаг к своей большой цели"
        )

        fun pick(level: Int): String = when {
            level <= 2 -> SHORT.random()
            level == 3 -> MEDIUM.random()
            else -> LONG.random()
        }

        fun norm(s: String): String = s.lowercase().replace('ё', 'е')
            .filter { it.isLetterOrDigit() || it.isWhitespace() }
            .split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }
}

/* ---------------- Плитки на память ---------------- */

class TilesMission(act: Activity, level: Int, onActivity: () -> Unit, onDone: () -> Unit) :
    Mission(act, level, onActivity, onDone) {

    private val n = intArrayOf(3, 3, 4, 4, 5)[(level - 1).coerceIn(0, 4)]
    private val k = intArrayOf(3, 4, 5, 6, 8)[(level - 1).coerceIn(0, 4)]
    private val tiles = mutableListOf<View>()
    private var targets = setOf<Int>()
    private val found = mutableSetOf<Int>()
    private var showing = true
    private lateinit var status: TextView
    private val h = Handler(Looper.getMainLooper())
    override lateinit var view: View

    init {
        with(act) {
            val col = vertical().apply { gravity = Gravity.CENTER_HORIZONTAL }
            col.add(space(), MATCH, 0, 1f)
            status = text("Запомните плитки", 20f, C.TEXT, true).apply { gravity = Gravity.CENTER }
            col.add(status, bottom = dp(20))
            val side = min(resources.displayMetrics.widthPixels - dp(48), dp(380))
            val cell = side / n
            val grid = vertical()
            for (r in 0 until n) {
                val row = LinearLayout(this)
                for (c in 0 until n) {
                    val idx = r * n + c
                    val t = View(this).apply { setOnClickListener { tap(idx) } }
                    row.add(t, cell - dp(8), cell - dp(8), top = dp(4), bottom = dp(4), start = dp(4), end = dp(4))
                    tiles += t
                }
                grid.add(row, WRAP, WRAP)
            }
            col.add(grid, WRAP, WRAP)
            col.add(space(), MATCH, 0, 1.3f)
            view = col
        }
        newRound()
    }

    private fun newRound() {
        found.clear()
        targets = (0 until n * n).shuffled().take(k).toSet()
        showing = true
        status.text = "Запомните плитки"
        paint()
        h.postDelayed({
            showing = false
            status.text = "Нажмите на те же плитки"
            paint()
        }, 1200L + 300L * k)
    }

    private fun paint() {
        val r = act.dpf(12)
        tiles.forEachIndexed { i, v ->
            val color = when {
                showing && i in targets -> C.ACCENT
                i in found -> C.OK
                else -> C.CARD2
            }
            v.background = rr(color, r)
        }
    }

    private fun tap(i: Int) {
        if (showing || done) return
        onActivity()
        if (i in targets) {
            if (found.add(i)) {
                paint()
                if (found.size == k) h.postDelayed({ complete() }, 300)
            }
        } else {
            tiles[i].background = rr(C.BAD, act.dpf(12))
            showing = true
            status.text = "Мимо! Ещё раз"
            h.postDelayed({ newRound() }, 800)
        }
    }

    override fun stop() {
        h.removeCallbacksAndMessages(null)
    }
}

/* ---------------- Встряска ---------------- */

class ShakeMission(act: Activity, level: Int, onActivity: () -> Unit, onDone: () -> Unit) :
    Mission(act, level, onActivity, onDone), SensorEventListener {

    private val target = 10 + level * 10
    private var count = 0
    private var last = 0L
    private val sm: SensorManager? = act.getSystemService(SensorManager::class.java)
    private lateinit var counter: TextView
    private lateinit var bar: View
    override lateinit var view: View

    init {
        with(act) {
            val col = vertical().apply { gravity = Gravity.CENTER_HORIZONTAL }
            col.add(space(), MATCH, 0, 1f)
            col.add(text("Потрясите телефон", 22f, C.TEXT, true).apply { gravity = Gravity.CENTER })
            counter = text("$target", 96f, C.ACCENT, true).apply { gravity = Gravity.CENTER }
            col.add(counter, top = dp(10))
            col.add(text("осталось", 15f, C.DIM).apply { gravity = Gravity.CENTER })
            val track = FrameLayout(this).apply { background = rr(C.CARD2, dpf(4)) }
            bar = View(this).apply {
                background = rr(C.ACCENT, dpf(4))
                pivotX = 0f
                scaleX = 0f
            }
            track.addView(bar, FrameLayout.LayoutParams(MATCH, MATCH))
            col.add(track, MATCH, dp(8), top = dp(26), start = dp(30), end = dp(30))
            val sensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            if (sensor == null) {
                col.add(button("Датчика нет — выключить") { complete() }, top = dp(30))
            } else {
                sm?.registerListener(this@ShakeMission, sensor, SensorManager.SENSOR_DELAY_GAME)
            }
            col.add(space(), MATCH, 0, 1.3f)
            view = col
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (done) return
        val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
        val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        val now = SystemClock.elapsedRealtime()
        if (g > 1.9f && now - last > 280) {
            last = now
            count++
            onActivity()
            counter.text = "${max(0, target - count)}"
            bar.scaleX = min(1f, count / target.toFloat())
            if (count >= target) complete()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun stop() {
        sm?.unregisterListener(this)
    }
}

