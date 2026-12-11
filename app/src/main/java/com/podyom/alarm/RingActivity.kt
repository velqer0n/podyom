package com.podyom.alarm

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.TextView

class RingActivity : Activity() {

    private val h = Handler(Looper.getMainLooper())
    private lateinit var root: FrameLayout
    private var clock: TextView? = null
    private var mission: Mission? = null
    private var inMission = false
    private var round = 0
    private var lastTouch = 0L
    private var idleBar: View? = null
    private var lastToast = 0L
    private var wholeSeries = false

    private val onState: () -> Unit = {
        h.post { if (AlarmService.current == null) finishAndRemoveTask() }
    }

    private val ticker = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            clock?.text = Fmt.hm(now)
            if (inMission) {
                val left = IDLE_MS - (now - lastTouch)
                idleBar?.scaleX = (left / IDLE_MS.toFloat()).coerceIn(0f, 1f)
                if (left <= 0) abortMission()
            }
            h.postDelayed(this, 250)
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        setContentView(root)
        if (AlarmService.current == null) {
            finish()
            return
        }
        showRing()
    }

    override fun onResume() {
        super.onResume()
        AlarmService.screenVisible = true
        AlarmService.listener = onState
        if (AlarmService.current == null) {
            finishAndRemoveTask()
            return
        }
        h.removeCallbacks(ticker)
        h.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        AlarmService.screenVisible = false
        h.removeCallbacks(ticker)
    }

    override fun onStop() {
        super.onStop()
        // Ушли с экрана посреди миссии — звук возвращается на полную.
        if (inMission && !isFinishing) abortMission()
    }

    override fun onDestroy() {
        if (AlarmService.listener === onState) AlarmService.listener = null
        mission?.stop()
        h.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (!inMission) showRing()
    }

    @Deprecated("Назад во время звонка не работает")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (inMission) abortMission()
    }

    private fun showRing() {
        inMission = false
        mission?.stop()
        mission = null
        idleBar = null
        val a = AlarmService.current ?: return
        root.removeAllViews()
        val now = System.currentTimeMillis()
        val col = vertical().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(24), dp(24), dp(28))
        }
        if (AlarmService.preview) {
            col.add(text("Проверка будильника", 14f, C.ACCENT, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(6), dp(14), dp(6))
                background = rr(C.SOFT_BG, dpf(20))
            }, WRAP, WRAP)
        }
        col.add(space(), MATCH, 0, 1f)
        col.add(text(Fmt.dateLong(now), 18f, C.DIM).apply { gravity = Gravity.CENTER })
        clock = text(Fmt.hm(now), 88f, C.TEXT).apply {
            gravity = Gravity.CENTER
            typeface = LIGHT
        }
        col.add(clock!!)
        if (a.label.isNotBlank()) col.add(text(a.label, 20f, C.TEXT).apply { gravity = Gravity.CENTER })
        col.add(space(), MATCH, 0, 1.4f)

        val left = AlarmService.snoozeLeft(this, a)
        if (left > 0 || AlarmService.preview) {
            val extra = if (a.snoozeMax > 0 && !AlarmService.preview) " · осталось $left" else ""
            col.add(button("Отложить на ${a.snoozeMin} мин$extra", C.CARD2, C.TEXT) {
                AlarmService.send(this, AlarmService.A_SNOOZE)
            })
        }
        val main = if (a.mission == 0) "Выключить" else "Начать миссию"
        col.add(button(main) {
            wholeSeries = false
            if (a.mission == 0) AlarmService.send(this, AlarmService.A_DISMISS) else startMission()
        }, top = dp(12))
        if (a.isSeries) {
            col.add(text("Выключить всю серию на сегодня", 15f, C.ACCENT, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(14), dp(12), dp(4))
                setOnClickListener {
                    wholeSeries = true
                    if (a.mission == 0) AlarmService.send(this@RingActivity, AlarmService.A_DISMISS_SERIES)
                    else startMission()
                }
            })
        }
        if (AlarmService.level >= 1 && !AlarmService.preview) {
            col.add(text("Повторный звонок — громче", 13f, C.BAD).apply { gravity = Gravity.CENTER }, top = dp(10))
        }
        val hint = when (a.volumeKeys) {
            0 -> "Кнопки громкости — тише на 1 минуту"
            1 -> "Кнопки громкости — отложить"
            else -> ""
        }
        if (hint.isNotEmpty()) col.add(text(hint, 13f, C.DIM).apply { gravity = Gravity.CENTER }, top = dp(14))
        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun totalRounds(a: Alarm) = if (a.mission == 4) 1 else a.missionCount.coerceIn(1, 10)

    private fun startMission() {
        AlarmService.current ?: return
        inMission = true
        round = 0
        AlarmService.send(this, AlarmService.A_MISSION_ON)
        nextRound()
    }

    private fun nextRound() {
        val a = AlarmService.current ?: return
        mission?.stop()
        lastTouch = System.currentTimeMillis()
        root.removeAllViews()
        val col = vertical().apply { setPadding(dp(20), dp(16), dp(20), dp(20)) }
        val top = horizontal()
        val total = totalRounds(a)
        val title = if (total > 1) "${Alarm.MISSIONS[a.mission]} · ${round + 1} из $total" else Alarm.MISSIONS[a.mission]
        top.add(text(title, 16f, C.DIM, true), 0, WRAP, 1f)
        top.add(text("✕", 22f, C.DIM).apply {
            setPadding(dp(14), dp(6), dp(6), dp(6))
            setOnClickListener { abortMission() }
        }, WRAP, WRAP)
        col.add(top)
        val track = FrameLayout(this).apply { background = rr(C.CARD2, dpf(2)) }
        val bar = View(this).apply {
            background = rr(C.ACCENT, dpf(2))
            pivotX = 0f
        }
        track.addView(bar, FrameLayout.LayoutParams(MATCH, MATCH))
        idleBar = bar
        col.add(track, MATCH, dp(4), top = dp(8))
        val m = Mission.create(this, a.mission, AlarmService.missionLevel(a),
            onActivity = { lastTouch = System.currentTimeMillis() },
            onDone = { h.post { roundDone() } })
        mission = m
        col.add(m.view, MATCH, 0, 1f)
        root.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun roundDone() {
        val a = AlarmService.current ?: return finishAndRemoveTask()
        round++
        if (round >= totalRounds(a)) {
            inMission = false
            mission?.stop()
            AlarmService.send(this, if (wholeSeries) AlarmService.A_DISMISS_SERIES else AlarmService.A_DISMISS)
        } else {
            nextRound()
        }
    }

    private fun abortMission() {
        if (!inMission) return
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(root.windowToken, 0)
        AlarmService.send(this, AlarmService.A_MISSION_OFF)
        showRing()
    }

    private fun isVolumeKey(code: Int) = code == KeyEvent.KEYCODE_VOLUME_UP ||
        code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val a = AlarmService.current
        if (a == null || !isVolumeKey(keyCode) || a.volumeKeys == 2) return super.onKeyDown(keyCode, event)
        if (event.repeatCount > 0) return true
        if (inMission) lastTouch = System.currentTimeMillis()
        val canSnooze = AlarmService.preview || AlarmService.snoozeLeft(this, a) > 0
        if (a.volumeKeys == 1 && canSnooze && !inMission) {
            AlarmService.send(this, AlarmService.A_SNOOZE)
        } else {
            AlarmService.send(this, AlarmService.A_QUIET)
            val now = System.currentTimeMillis()
            if (now - lastToast > 3000) {
                toast("Тише на 1 минуту")
                lastToast = now
            }
        }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val a = AlarmService.current
        if (a != null && isVolumeKey(keyCode) && a.volumeKeys != 2) return true
        return super.onKeyUp(keyCode, event)
    }

    companion object {
        private const val IDLE_MS = 20_000L
    }
}
