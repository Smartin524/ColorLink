package com.colorlink

import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue

/** 每个事件流独立排队。重连短暂重叠时，定向分享只选每台电脑最新的流。 */
object EventBus {
    class Subscriber(@Volatile var computer: Computer, val receipts: Boolean, val wechat: Boolean) {
        val queue = LinkedBlockingQueue<String>(256)
    }

    private val subscribers = CopyOnWriteArrayList<Subscriber>()

    /** 订阅数变化时回调（任意线程），用来更新常驻通知。 */
    @Volatile
    var onSubscribersChanged: ((Int) -> Unit)? = null

    private val connectionListeners = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()

    fun addConnectionListener(listener: () -> Unit) { connectionListeners.add(listener) }
    fun removeConnectionListener(listener: () -> Unit) { connectionListeners.remove(listener) }

    private fun connectionChanged() {
        onSubscribersChanged?.invoke(subscribers.size)
        connectionListeners.forEach { it() }
    }

    val count: Int get() = subscribers.size

    /** 已连接的电脑，按连上的先后排 */
    fun computers(): List<Computer> = current().map { it.computer }.sortedBy { it.since }

    fun current(): List<Subscriber> = subscribers.associateBy { it.computer.id }.values.toList()

    fun nameFor(address: InetAddress?): String? =
        address?.let { a -> current().firstOrNull { it.computer.address == a.hostAddress }?.computer?.name }

    fun rename(id: String, alias: String?) {
        subscribers.filter { it.computer.id == id }.forEach { it.computer = it.computer.copy(alias = alias) }
    }

    fun subscribe(computer: Computer, receipts: Boolean, wechat: Boolean = false): Subscriber {
        val s = Subscriber(computer, receipts, wechat)
        subscribers.add(s)
        connectionChanged()
        return s
    }

    fun unsubscribe(s: Subscriber) {
        if (subscribers.remove(s)) connectionChanged()
    }

    /**
     * 马上给所有事件流发一行 ping。Mac 觉得事件流太久没动静时会请求 /api/info 问一下，
     * 这时手机多半刚从深睡里被叫醒：发 ping 的 20 秒计时只在 CPU 醒着时走，等不到它，要当场回一声
     */
    fun ping() = subscribers.forEach { it.queue.offer(": ping\n\n") }

    // 旧客户端没有本机微信检测能力，延续原来的屏蔽行为。
    fun publishNotification(pkg: String, data: JSONObject) {
        publish("notification", data) { pkg != "com.tencent.mm" || it.wechat }
    }

    fun publish(event: String, data: JSONObject, accepts: (Subscriber) -> Boolean = { true }) {
        val msg = "event: $event\ndata: $data\n\n"
        subscribers.forEach { if (accepts(it)) it.queue.offer(msg) }
    }
}
