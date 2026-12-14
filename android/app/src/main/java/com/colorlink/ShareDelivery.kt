package com.colorlink

import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.TimeUnit.NANOSECONDS

/** 每个接收端单独确认，避免一台成功掩盖另一台失败。旧端和超时只报告未确认。 */
object ShareDelivery {
    private val pending = ConcurrentHashMap<String, CompletableFuture<Boolean>>()

    fun confirm(id: String, ok: Boolean) {
        pending[id]?.complete(ok)
    }

    class Transfer(
        val size: Long,
        val sent: () -> Long,
        val onProgress: (Int?) -> Unit,
    )

    fun send(target: ShareTarget, label: String, event: String, data: JSONObject, transfer: Transfer? = null): String {
        return deliver(target, label, transfer) { id ->
            data.put("receipt", id)
            "event: $event\ndata: $data\n\n"
        }
    }

    // 文字只等回执。文件传输期间持续延长等待，写完最后一字节仍须等电脑确认落盘。
    private fun awaitReceipts(
        all: CompletableFuture<Void>, transfer: Transfer?, copies: Int,
    ) {
        val timeout = ReceiptTimeout(NANOSECONDS.toMillis(System.nanoTime()))
        val total = (transfer?.size ?: 0) * copies
        while (!all.isDone) {
            try {
                all.get(if (transfer == null) 15L else 1L, TimeUnit.SECONDS)
                return
            } catch (_: TimeoutException) {
                if (transfer == null) return
                val bytes = transfer.sent()
                if (timeout.expired(NANOSECONDS.toMillis(System.nanoTime()), bytes)) return
                val percent = if (bytes > 0 && total > 0) (100.0 * bytes / total).toInt().coerceIn(0, 100) else null
                transfer.onProgress(percent)
            }
        }
    }

    internal fun deliver(
        target: ShareTarget, label: String, transfer: Transfer? = null, message: (String?) -> String,
    ): String {
        val recipients = EventBus.current().filter { target.matches(it.computer) }
        if (recipients.isEmpty()) return "$label 未连接"
        val waiting = mutableMapOf<String, CompletableFuture<Boolean>>()
        var failed = 0
        try {
            for (sub in recipients) {
                val id = if (sub.receipts) UUID.randomUUID().toString() else null
                if (id != null) {
                    val future = CompletableFuture<Boolean>()
                    waiting[id] = future
                    pending[id] = future
                }
                if (!sub.queue.offer(message(id))) {
                    if (id == null) failed++ else confirm(id, false)
                }
            }
            awaitReceipts(CompletableFuture.allOf(*waiting.values.toTypedArray()), transfer, recipients.size - failed)
            val results = waiting.values.mapNotNull { it.getNow(null) }
            val ok = results.count { it }
            failed += results.size - ok
            val unknown = recipients.size - ok - failed
            return when {
                ok == recipients.size -> "$label 已接收"
                failed == recipients.size -> "发送到 $label 失败"
                unknown == recipients.size -> "已发出，$label 尚未确认接收"
                else -> "已接收 $ok 台，失败 $failed 台，未确认 $unknown 台"
            }
        } finally {
            waiting.keys.forEach { pending.remove(it) }
        }
    }
}

/** 超时按无进展的时间计算，传输总耗时不设上限。 */
internal class ReceiptTimeout(startMs: Long) {
    private var lastActivity = startMs
    private var lastBytes = 0L

    fun expired(nowMs: Long, bytes: Long): Boolean {
        if (bytes > lastBytes) {
            lastActivity = nowMs
            lastBytes = bytes
        }
        val limit = if (lastBytes == 0L) 30_000L else 120_000L
        return nowMs - lastActivity >= limit
    }
}
