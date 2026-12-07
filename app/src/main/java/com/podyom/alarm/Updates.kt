package com.podyom.alarm

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Проверка новых версий в публичном репозитории с готовыми APK. */
object Updates {
    private const val API = "https://api.github.com/repos/velqer0n/alarm-releases/releases/latest"

    class Release(val code: Long, val name: String, val notes: String, val apkUrl: String)

    fun currentCode(c: Context): Long {
        val pi = c.packageManager.getPackageInfo(c.packageName, 0)
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    }

    fun currentName(c: Context): String =
        c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"

    /** Сетевой запрос: вызывать не из главного потока. */
    fun fetch(): Release {
        val con = URL(API).openConnection() as HttpURLConnection
        con.connectTimeout = 10_000
        con.readTimeout = 15_000
        con.setRequestProperty("Accept", "application/vnd.github+json")
        con.setRequestProperty("User-Agent", "podyom-alarm")
        try {
            if (con.responseCode != 200) throw Exception("HTTP ${con.responseCode}")
            val o = JSONObject(con.inputStream.bufferedReader().readText())
            val tag = o.getString("tag_name") // v1.0.N
            val code = tag.substringAfterLast('.').toLongOrNull() ?: 0L
            val assets = o.getJSONArray("assets")
            var url = ""
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url")
            }
            if (url.isEmpty()) throw Exception("нет APK")
            return Release(code, tag.removePrefix("v"), o.optString("body", ""), url)
        } finally {
            con.disconnect()
        }
    }

    /** Тихая проверка раз в 12 часов при открытии приложения. */
    fun checkInBackground(c: Context, onNew: (Release) -> Unit) {
        val prefs = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("lastCheck", 0L) < 12 * 3_600_000L) {
            val code = prefs.getLong("latestCode", 0L)
            if (code > currentCode(c)) onNew(Release(code, prefs.getString("latestName", "") ?: "", "", ""))
            return
        }
        val h = Handler(Looper.getMainLooper())
        Thread {
            try {
                val r = fetch()
                prefs.edit().putLong("lastCheck", now).putLong("latestCode", r.code)
                    .putString("latestName", r.name).apply()
                if (r.code > currentCode(c)) h.post { onNew(r) }
            } catch (_: Exception) {
            }
        }.start()
    }
}

class UpdateActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var notes: TextView
    private lateinit var action: TextView
    private var release: Updates.Release? = null
    private var downloadId = -1L

    private val dm by lazy { getSystemService(DownloadManager::class.java) }

    private val poll = object : Runnable {
        override fun run() {
            if (downloadId < 0) return
            val q = DownloadManager.Query().setFilterById(downloadId)
            dm.query(q)?.use { c ->
                if (!c.moveToFirst()) return@use
                val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                when (st) {
                    DownloadManager.STATUS_SUCCESSFUL -> { downloaded(); return }
                    DownloadManager.STATUS_FAILED -> { setState("Не удалось скачать. Попробуйте ещё раз.", "Скачать снова") { download() }; return }
                    else -> status.text = if (total > 0) "Скачивание… ${done * 100 / total}%" else "Скачивание…"
                }
            }
            h.postDelayed(this, 400)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val col = vertical().apply { setPadding(dp(18), dp(6), dp(18), dp(24)) }
        val top = horizontal()
        top.add(text("✕", 22f, C.DIM).apply {
            setPadding(dp(8), dp(10), dp(16), dp(10))
            setOnClickListener { finish() }
        }, WRAP, WRAP)
        top.add(text("Обновления", 18f, C.TEXT, true), 0, WRAP, 1f)
        col.add(top)

        val card = vertical().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(18), dp(22), dp(18), dp(22))
            background = rr(C.CARD, dpf(20))
        }
        card.add(text("Установлена версия", 14f, C.DIM).apply { gravity = Gravity.CENTER })
        card.add(text(Updates.currentName(this), 40f, C.TEXT).apply { gravity = Gravity.CENTER; typeface = LIGHT })
        status = text("", 16f, C.TEXT, true).apply { gravity = Gravity.CENTER }
        card.add(status, top = dp(12))
        col.add(card, top = dp(8))

        notes = text("", 14f, C.DIM)
        col.add(notes, top = dp(14), start = dp(6), end = dp(6))
        col.add(space(), MATCH, 0, 1f)
        action = button("Проверить обновления") { check() }
        col.add(action)
        col.add(text(
            "После скачивания нажмите на уведомление «Загрузка завершена» " +
                "или кнопку ниже — откроется установка. Будильники сохранятся.",
            12f, C.DIM
        ).apply { gravity = Gravity.CENTER }, top = dp(12))

        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)
        check()
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun setState(st: String, button: String, onClick: () -> Unit) {
        status.text = st
        action.text = button
        action.setOnClickListener { onClick() }
    }

    private fun check() {
        setState("Проверяю…", "Проверяю…") {}
        Thread {
            val r = try { Updates.fetch() } catch (e: Exception) { null }
            h.post {
                if (isFinishing) return@post
                if (r == null) {
                    setState("Нет связи с сервером обновлений", "Проверить снова") { check() }
                    return@post
                }
                getSharedPreferences("updates", MODE_PRIVATE).edit()
                    .putLong("lastCheck", System.currentTimeMillis())
                    .putLong("latestCode", r.code).putString("latestName", r.name).apply()
                release = r
                if (r.code > Updates.currentCode(this)) {
                    notes.text = if (r.notes.isNotBlank()) "Что нового:\n${r.notes}" else ""
                    setState("Доступна версия ${r.name}", "Скачать ${r.name}") { download() }
                } else {
                    notes.text = ""
                    setState("У вас последняя версия ✓", "Проверить снова") { check() }
                }
            }
        }.start()
    }

    private fun download() {
        val r = release ?: return check()
        val prefs = getSharedPreferences("updates", MODE_PRIVATE)
        // Удаляем прошлый скачанный APK, чтобы не копились файлы.
        prefs.getLong("downloadId", -1L).takeIf { it >= 0 }?.let { runCatching { dm.remove(it) } }
        val req = DownloadManager.Request(Uri.parse(r.apkUrl))
            .setTitle("Подъём ${r.name}")
            .setDescription("Обновление будильника")
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Podyom-${r.name}.apk")
        downloadId = try { dm.enqueue(req) } catch (e: Exception) { -1L }
        if (downloadId < 0) {
            setState("Не удалось начать скачивание", "Попробовать снова") { download() }
            return
        }
        prefs.edit().putLong("downloadId", downloadId).apply()
        setState("Скачивание…", "Скачивание…") {}
        h.post(poll)
    }

    private fun downloaded() {
        setState("Скачано. Осталось установить", "Установить") { openDownloads() }
        openDownloads()
    }

    private fun openDownloads() {
        try {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            toast("Нажмите на файл Podyom — откроется установка")
        } catch (e: Exception) {
            toast("Откройте уведомление «Загрузка завершена»")
        }
    }
}
