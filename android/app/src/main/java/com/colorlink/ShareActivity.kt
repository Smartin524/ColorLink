package com.colorlink

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

/** 按系统群发，或通过分享直达只发给指定设备。 */
class ShareActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Prefs.connectionEnabled(this)) {
            Toast.makeText(this, "连接已关闭，请先在 ColorLink 中开启", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        LinkCore.start(this)
        val uris = streams(intent)
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        if (uris.isEmpty() && text.isNullOrEmpty()) {
            done("没有可发送的内容")
            return
        }
        // 复制文件要在界面结束前做完：别的 App 给的读取权限随界面一起失效。
        // 复制完立刻关掉这个透明界面（它盖在屏幕上会挡住操作），等待电脑连接和发送都在后台做
        val app = applicationContext
        val shortcut = intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID)
        val target: ShareTarget
        val label: String
        if (shortcut != null) {
            // 已失效的旧快捷方式不能降级成按平台群发。
            val id = ShareShortcuts.idOf(shortcut) ?: return done("快捷方式已过期，请重新选择电脑")
            target = ShareTarget.Device(id)
            label = ShareShortcuts.label(app, id) ?: return done("请重新连接电脑")
            ShareShortcuts.used(app, id)
        } else {
            val windows = intent.component?.className?.endsWith(".ShareToWindows") == true
            val platform = if (windows) Platform.WINDOWS else Platform.MAC
            target = ShareTarget.System(platform)
            label = platform.label
        }
        thread(name = "share") {
            val files = uris.mapNotNull { SharedFiles.add(app, it, intent.type) }
            main.post { finish() }
            if (uris.isNotEmpty() && files.isEmpty()) return@thread done("读取分享的内容失败")
            if (!waitFor(target, label)) return@thread done("$label 未连接")
            val batch = java.util.UUID.randomUUID().toString()
            var displayed = false
            val result = if (files.isNotEmpty()) {
                val data = JSONObject().put("items", JSONArray(files.map { it.json }))
                val progress = ShareDelivery.Transfer(files.sumOf { it.file.length() }, { files.sumOf { it.sent.get() } }) { pct ->
                    if (!displayed) {
                        displayed = true
                        main.post { Toast.makeText(app, "正在发送到 $label", Toast.LENGTH_SHORT).show() }
                    }
                    Notifications.sending(app, batch, label, pct)
                }
                ShareDelivery.send(target, label, "shared", data, progress)
            } else {
                ShareDelivery.send(target, label, "clipboard", JSONObject().put("text", text))
            }
            val skipped = uris.size - files.size
            val summary = if (skipped > 0) "$result，另有 $skipped 个读取失败" else result
            if (displayed) Notifications.sending(app, batch, label, null, summary)
            AppLog.i("ColorLink.Share", "分享结束，文件数 ${files.size}，$summary")
            done(summary)
        }
    }

    private fun streams(intent: Intent): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> emptyList()
    }

    /** 要发的那台没连着时敲门，最多等 5 秒 */
    private fun waitFor(target: ShareTarget, label: String): Boolean {
        fun connected() = EventBus.computers().any(target::matches)
        if (!Prefs.connectionEnabled(this)) return false
        if (connected()) return true
        main.post { Toast.makeText(applicationContext, "正在连接 $label…", Toast.LENGTH_SHORT).show() }
        LinkCore.knockSoon(force = true)
        val deadline = SystemClock.elapsedRealtime() + 5_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (!Prefs.connectionEnabled(this)) return false
            if (connected()) return true
            Thread.sleep(100)
        }
        return Prefs.connectionEnabled(this) && connected()
    }

    private fun done(msg: String) {
        main.post {
            Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
            if (!isFinishing) finish()
        }
    }
}
