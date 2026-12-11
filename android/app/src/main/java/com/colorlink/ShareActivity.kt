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

private const val TAG = "ColorLink.Share"

/**
 * 分享菜单里的「发送到 Mac」：
 * - 图片、文件（一个或多个）：Mac 收下后存进「图片 / 下载」的 ColorLink 文件夹并复制到剪贴板；
 * - 文字：直接放进 Mac 剪贴板（安卓 10 以后后台 App 读不到剪贴板，只能这样主动发）。
 * 分享菜单里有两个入口：「发送到 Mac」和「发送到 Windows」，按电脑的系统分；
 * 分享面板最上面一排的分享直达是连过的每一台电脑，按名字发给那一台（见 ShareShortcuts）。
 * 要发的那台没连着时先敲门，等几秒它连上再发。
 */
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
        // 复制完立刻关掉这个透明界面（它盖在屏幕上会挡住操作），等 Mac、发送都在后台做
        val app = applicationContext
        // 点的是哪个入口：分享直达的某台电脑（都由 ShareToMac 打开，靠快捷方式 ID 区分），
        // 或菜单里的「发送到 Mac / Windows」
        val shortcut = intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID)
        val target = ShareShortcuts.nameOf(shortcut)?.let { Target(it, mac = false) }
            ?: Target(null, mac = intent.component?.className?.endsWith(".ShareToWindows") != true)
        target.name?.let { ShareShortcuts.used(app, it) }
        thread(name = "share") {
            val files = uris.mapNotNull { SharedFiles.add(app, it, intent.type) }
            main.post { finish() }
            send(files, uris.size, text, target)
        }
    }

    /** 发给谁：name 不为空时只发给这台电脑，否则发给所有 Mac（mac = true）或所有其他电脑 */
    private class Target(val name: String?, val mac: Boolean) {
        val label get() = name ?: if (mac) "Mac" else "Windows"
        fun matches(c: EventBus.Computer) = if (name != null) c.name == name else c.mac == mac
        fun publish(event: String, data: JSONObject) =
            if (name != null) EventBus.publish(event, data, toName = name) else EventBus.publish(event, data, toMac = mac)
    }

    private fun send(files: List<SharedFiles.Entry>, requested: Int, text: String?, target: Target) {
        val where = target.label
        if (!waitFor(target)) {
            done("$where 未连接")
            return
        }
        val msg = if (files.isNotEmpty()) {
            target.publish("shared", JSONObject().put("items", JSONArray(files.map { it.json })))
            AppLog.i(TAG, "分享 ${files.size} 个文件到 $where")
            if (files.size < requested) "已发送 ${files.size} 个，${requested - files.size} 个读取失败" else "已发送到 $where"
        } else if (!text.isNullOrEmpty()) {
            target.publish("clipboard", JSONObject().put("text", text))
            "已发送到 $where 剪贴板"
        } else {
            "读取分享的内容失败"
        }
        done(msg)
    }

    private fun streams(intent: Intent): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> emptyList()
    }

    /** 要发的那台没连着时敲门，最多等 5 秒 */
    private fun waitFor(target: Target): Boolean {
        fun connected() = EventBus.computers().any(target::matches)
        if (!Prefs.connectionEnabled(this)) return false
        if (connected()) return true
        main.post { Toast.makeText(applicationContext, "正在连接 ${target.label}…", Toast.LENGTH_SHORT).show() }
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
