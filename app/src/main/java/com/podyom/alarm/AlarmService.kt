package com.podyom.alarm

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Звонок будильника. Громкость всего потока будильника на время звонка ставится на максимум
 * (и потом возвращается), а нарастание и «тише» делаются громкостью самого плеера.
 * Поэтому если вы сами убавили громкость кнопками, приложение не возвращает её обратно.
 */
class AlarmService : Service() {

    companion object {
        const val A_START = "start"
        const val A_SNOOZE = "snooze"
        const val A_DISMISS = "dismiss"
        const val A_QUIET = "quiet"
        const val A_MISSION_ON = "mission_on"
        const val A_MISSION_OFF = "mission_off"

        const val QUIET_MS = 60_000L
        const val RETURN_MS = 20_000L
        private const val AUTO_STOP_MS = 20 * 60_000L

        @Volatile
        var current: Alarm? = null
            private set

        @Volatile
        var preview = false
            private set

        var listener: (() -> Unit)? = null

        fun start(c: Context, id: Int, preview: Boolean) {
            c.startForegroundService(
                Intent(c, AlarmService::class.java).setAction(A_START)
                    .putExtra("id", id).putExtra("preview", preview)
            )
        }

        /** Проверка ещё не сохранённого будильника. */
        fun startPreview(c: Context, a: Alarm) {
            c.startForegroundService(
                Intent(c, AlarmService::class.java).setAction(A_START)
                    .putExtra("json", a.toJson().toString()).putExtra("preview", true)
            )
        }

        fun send(c: Context, action: String) {
            if (current == null) return
            try {
                c.startService(Intent(c, AlarmService::class.java).setAction(action))
            } catch (_: Exception) {
            }
        }

        fun snoozeLeft(c: Context, a: Alarm): Int {
            if (a.snoozeMax == 0) return 0
            if (a.snoozeMax < 0) return 99
            val used = if (Store.snoozeId(c) == a.id) Store.snoozeCount(c) else 0
            return max(0, a.snoozeMax - used)
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var lastTone = 0L
    private var vibrating = false
    private var startedAt = 0L
    private var quietUntil = 0L
    private var mission = false
    private var lastVol = -1f
    private var savedVol = -1
    private var focus: AudioFocusRequest? = null

    private val attrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val audio by lazy { getSystemService(AudioManager::class.java) }

    @Suppress("DEPRECATION")
    private val vibrator: Vibrator by lazy {
        if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
        else getSystemService(Vibrator::class.java)
    }

    private val loop = object : Runnable {
        override fun run() {
            step()
            if (current != null) h.postDelayed(this, 200)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            A_START -> {
                val a = i.getStringExtra("json")?.let { runCatching { Alarm.fromJson(JSONObject(it)) }.getOrNull() }
                    ?: Store.get(this, i.getIntExtra("id", -1))
                if (a != null) {
                    begin(a, i.getBooleanExtra("preview", false))
                } else {
                    goForeground(current)
                    if (current == null) shutdown()
                }
            }
            A_SNOOZE -> snooze()
            A_DISMISS -> dismiss()
            A_QUIET -> { quietUntil = System.currentTimeMillis() + QUIET_MS; step() }
            A_MISSION_ON -> { mission = true; step() }
            A_MISSION_OFF -> { mission = false; step() }
            else -> if (current == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin(a: Alarm, pv: Boolean) {
        stopOutput()
        current = a
        preview = pv
        startedAt = System.currentTimeMillis()
        quietUntil = 0
        mission = false
        lastVol = -1f
        goForeground(a)
        getSystemService(NotificationManager::class.java).cancel(App.N_PRE)
        Wake.acquire(this)
        if (savedVol < 0) {
            try {
                savedVol = audio.getStreamVolume(AudioManager.STREAM_ALARM)
                audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            } catch (_: Exception) {
            }
        }
        requestFocus()
        startSound(a)
        h.removeCallbacks(loop)
        h.post(loop)
        try {
            startActivity(
                Intent(this, RingActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            )
        } catch (_: Exception) {
        }
        listener?.invoke()
    }

    private fun goForeground(a: Alarm?) {
        val n = buildNotification(a)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(App.N_RING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(App.N_RING, n)
        }
    }

    private fun buildNotification(a: Alarm?): Notification {
        val open = PendingIntent.getActivity(
            this, 10,
            Intent(this, RingActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val time = when {
            a == null -> ""
            a.quick -> Fmt.hm(a.at)
            else -> Fmt.time(a.hour, a.minute)
        }
        val b = Notification.Builder(this, App.CH_RING)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(a?.label?.takeIf { it.isNotBlank() } ?: "Будильник")
            .setContentText(time)
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
        if (a != null) {
            if (preview || snoozeLeft(this, a) > 0) b.addAction(action("Отложить", A_SNOOZE, 11))
            if (preview || a.mission == 0) b.addAction(action("Выключить", A_DISMISS, 12))
        }
        return b.build()
    }

    private fun action(title: String, act: String, code: Int): Notification.Action {
        val pi = PendingIntent.getService(
            this, code, Intent(this, AlarmService::class.java).setAction(act),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(null as Icon?, title, pi).build()
    }

    private fun requestFocus() {
        try {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { }
                .build()
            audio.requestAudioFocus(req)
            focus = req
        } catch (_: Exception) {
        }
    }

    private fun startSound(a: Alarm) {
        val candidates = mutableListOf<Uri>()
        a.sound?.let { s -> runCatching { candidates += Uri.parse(s) } }
        runCatching { RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)?.let { candidates += it } }
        runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.let { candidates += it } }
        runCatching { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)?.let { candidates += it } }
        for (u in candidates) {
            val mp = MediaPlayer()
            try {
                mp.setAudioAttributes(attrs)
                mp.setDataSource(this, u)
                mp.isLooping = true
                mp.setVolume(0f, 0f)
                mp.prepare()
                mp.start()
                mp.setOnErrorListener { _, _, _ -> fallbackTone(); true }
                player = mp
                return
            } catch (_: Exception) {
                mp.release()
            }
        }
        fallbackTone()
    }

    /** Резервный звук: если мелодию не удалось открыть, всё равно разбудим. */
    private fun fallbackTone() {
        player?.let { runCatching { it.release() } }
        player = null
        if (tone == null) {
            tone = try {
                ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME)
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun step() {
        val a = current ?: return
        val now = System.currentTimeMillis()
        val ramp = if (a.rampSec <= 0) 1f else min(1f, (now - startedAt) / (a.rampSec * 1000f))
        val curve = 0.04f + 0.96f * ramp * ramp
        var mod = 1f
        if (mission) mod = 0.2f
        if (now < quietUntil) {
            mod = min(mod, 0.1f)
        } else if (now < quietUntil + RETURN_MS) {
            mod = min(mod, 0.1f + 0.9f * (now - quietUntil) / RETURN_MS)
        }
        val v = (a.volume / 100f) * curve * mod
        if (abs(v - lastVol) > 0.003f) {
            runCatching { player?.setVolume(v, v) }
            lastVol = v
        }
        tone?.let {
            if (now - lastTone > 1600 && mod > 0.5f) {
                runCatching { it.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900) }
                lastTone = now
            }
        }
        val wantVib = a.vibrate && !mission && now >= quietUntil
        if (wantVib != vibrating) {
            if (wantVib) startVibration() else vibrator.cancel()
            vibrating = wantVib
        }
        if (!preview && !mission && now - startedAt > AUTO_STOP_MS) {
            if (snoozeLeft(this, a) > 0) snooze() else dismiss()
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 700, 700), 0)
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
            } else {
                vibrator.vibrate(effect, attrs)
            }
        } catch (_: Exception) {
        }
    }

    private fun snooze() {
        val a = current ?: return shutdown()
        if (!preview) {
            if (snoozeLeft(this, a) <= 0) return dismiss()
            val used = if (Store.snoozeId(this) == a.id) Store.snoozeCount(this) else 0
            Store.setSnooze(this, a.id, System.currentTimeMillis() + a.snoozeMin * 60_000L, used + 1)
            Scheduler.reschedule(this)
        }
        shutdown()
    }

    private fun dismiss() {
        val a = current
        if (!preview && a != null) {
            if (Store.snoozeId(this) == a.id) Store.clearSnooze(this)
            if (a.quick) Store.delete(this, a.id)
            Scheduler.reschedule(this)
            if (!a.quick && a.wakeCheck > 0) {
                WakeCheck.schedule(this, a.id, a.wakeCheck)
                toast("Через ${a.wakeCheck} мин спрошу, проснулись ли вы")
            }
        }
        shutdown()
    }

    private fun stopOutput() {
        player?.let {
            runCatching { it.stop() }
            runCatching { it.release() }
        }
        player = null
        tone?.let { runCatching { it.release() } }
        tone = null
        if (vibrating) runCatching { vibrator.cancel() }
        vibrating = false
    }

    private fun shutdown() {
        h.removeCallbacks(loop)
        stopOutput()
        if (savedVol >= 0) {
            runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, savedVol, 0) }
            savedVol = -1
        }
        focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        focus = null
        Wake.release()
        current = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        Notifs.next(this)
        listener?.invoke()
    }

    override fun onDestroy() {
        if (current != null) shutdown()
        super.onDestroy()
    }
}
