package com.podyom.alarm

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object C {
    const val BG = 0xFF0E1013.toInt()
    const val CARD = 0xFF1A1D22.toInt()
    const val CARD2 = 0xFF262A31.toInt()
    const val TEXT = 0xFFF2F3F5.toInt()
    const val DIM = 0xFF8B919B.toInt()
    const val ACCENT = 0xFFFF8A3D.toInt()
    const val ACCENT_SOFT = 0xFFFFB27D.toInt()
    const val ON_ACCENT = 0xFF1A1008.toInt()
    const val OK = 0xFF3DDC84.toInt()
    const val BAD = 0xFFFF5470.toInt()
    const val WARN_BG = 0xFF3A1A20.toInt()
    const val SOFT_BG = 0xFF2A2416.toInt()
}

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()
fun Context.dpf(v: Int): Float = v * resources.displayMetrics.density
fun Context.sp(v: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

fun rr(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
    if (stroke > 0) setStroke(stroke, strokeColor)
}

fun View.clickBg(color: Int, radius: Float) {
    background = RippleDrawable(
        ColorStateList.valueOf(0x33FFFFFF), rr(color, radius), rr(Color.WHITE, radius)
    )
    isClickable = true
}

fun View.rippleOnly() {
    background = RippleDrawable(ColorStateList.valueOf(0x22FFFFFF), null, ColorDrawable(Color.WHITE))
    isClickable = true
}

val LIGHT: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

fun Context.text(s: CharSequence, size: Float = 16f, color: Int = C.TEXT, bold: Boolean = false) =
    TextView(this).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) typeface = MEDIUM
    }

fun Context.button(s: String, bg: Int = C.ACCENT, fg: Int = C.ON_ACCENT, onClick: () -> Unit) =
    text(s, 17f, fg, true).apply {
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(16), dp(16), dp(16))
        clickBg(bg, dpf(18))
        setOnClickListener { onClick() }
    }

fun Context.vertical() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Context.horizontal() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.space() = View(this)

fun LinearLayout.add(
    v: View, w: Int = MATCH, h: Int = WRAP, weight: Float = 0f,
    top: Int = 0, bottom: Int = 0, start: Int = 0, end: Int = 0
): View {
    addView(v, LinearLayout.LayoutParams(w, h, weight).apply { setMargins(start, top, end, bottom) })
    return v
}

fun Switch.tint() {
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    thumbTintList = ColorStateList(states, intArrayOf(C.ACCENT, 0xFFB8BCC2.toInt()))
    trackTintList = ColorStateList(states, intArrayOf(0x88FF8A3D.toInt(), 0x55B8BCC2))
}

fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

object Fmt {
    @Suppress("DEPRECATION")
    val RU: Locale = Locale("ru")
    val DAY_SHORT = arrayOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    fun time(h: Int, m: Int) = String.format(Locale.US, "%02d:%02d", h, m)

    fun hm(t: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = t }
        return time(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
    }

    fun until(ms: Long): String {
        if (ms < 60_000) return "менее чем через минуту"
        val min = (ms + 59_999) / 60_000
        val d = min / 1440
        val h = (min % 1440) / 60
        val m = min % 60
        val sb = StringBuilder("через")
        if (d > 0) sb.append(" $d дн")
        if (h > 0) sb.append(" $h ч")
        if (m > 0 && d == 0L) sb.append(" $m мин")
        return sb.toString()
    }

    fun days(d: Int): String = when (d) {
        0 -> "Один раз"
        127 -> "Ежедневно"
        31 -> "Будни"
        96 -> "Выходные"
        else -> (0..6).filter { (d shr it) and 1 == 1 }.joinToString("  ") { DAY_SHORT[it] }
    }

    fun whenAt(t: Long): String = SimpleDateFormat("EE, d MMM, HH:mm", RU).format(Date(t))

    fun dateLong(t: Long): String =
        SimpleDateFormat("EEEE, d MMMM", RU).format(Date(t)).replaceFirstChar { it.uppercase() }
}

/** Диалог с одной строкой ввода. */
fun android.app.Activity.askText(title: String, hint: String, initial: String = "", onOk: (String) -> Unit) {
    val ed = android.widget.EditText(this).apply {
        this.hint = hint
        setHintTextColor(C.DIM)
        setTextColor(C.TEXT)
        setText(initial)
        setSingleLine()
        setSelectAllOnFocus(true)
    }
    val box = android.widget.FrameLayout(this).apply {
        setPadding(dp(22), dp(8), dp(22), 0)
        addView(ed)
    }
    val dlg = android.app.AlertDialog.Builder(this)
        .setTitle(title)
        .setView(box)
        .setPositiveButton("Готово") { _, _ ->
            val t = ed.text.toString().trim()
            if (t.isNotEmpty()) onOk(t)
        }
        .setNegativeButton("Отмена", null)
        .create()
    dlg.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    dlg.show()
    ed.requestFocus()
}
