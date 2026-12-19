package com.colorlink

import org.junit.Assert.*
import org.junit.Test

class SharingTest {
    private val first = Computer("a", "同名", Platform.MAC, "192.168.1.1", 1)
    private val target = ShareTarget.Device(first.id)

    @Test fun transferLongerThanThreeMinutesKeepsWaitingForDiskConfirmation() {
        val timer = ReceiptTimeout(0)
        for (second in 1L..180L) {
            assertFalse(timer.expired(second * 1000, second * 5_000_000))
        }
        assertFalse(timer.expired(299_999, 900_000_000))
        assertTrue(timer.expired(300_000, 900_000_000))
        assertTrue(ReceiptTimeout(0).expired(30_000, 0))
    }

    @Test fun wechatOnlyReachesClientsThatSupportLocalFiltering() {
        val legacy = EventBus.subscribe(first, true)
        val modern = EventBus.subscribe(first.copy(id = "b"), true, wechat = true)
        try {
            EventBus.publishNotification("com.tencent.mm", org.json.JSONObject())
            assertTrue(legacy.queue.isEmpty())
            assertEquals(1, modern.queue.size)
            EventBus.publishNotification("com.android.mms", org.json.JSONObject())
            assertEquals(1, legacy.queue.size)
            assertEquals(2, modern.queue.size)
        } finally {
            EventBus.unsubscribe(legacy)
            EventBus.unsubscribe(modern)
        }
    }

    @Test fun identitySurvivesRenameAndNetworkChange() {
        val id = java.util.UUID.randomUUID().toString()
        assertEquals(id, Computer.identity(id.uppercase(), Platform.MAC, null, "原名"))
        assertEquals(id, Computer.identity(id, Platform.MAC, "192.168.1.2", "新名字"))
        assertNotEquals(Computer.identity(null, Platform.MAC, "A", "同名"),
            Computer.identity(null, Platform.MAC, "B", "同名"))
        assertEquals(Platform.WINDOWS, Platform.parse("windows", "Darwin"))
        assertEquals(Platform.MAC, Platform.parse(null, "Darwin"))
    }

    @Test fun aliasesDoNotAffectRouting() {
        val a = EventBus.subscribe(first, true)
        val b = EventBus.subscribe(first.copy(id = "b"), true)
        try {
            EventBus.rename("a", "书房")
            assertEquals("书房", a.computer.name)
            assertEquals("同名", b.computer.name)
            EventBus.rename("a", null)
            assertEquals("同名", a.computer.name)
            val result = ShareDelivery.deliver(target, "同名") { id ->
                ShareDelivery.confirm(requireNotNull(id), true)
                "message"
            }
            assertEquals("同名 已接收", result)
            assertEquals("message", a.queue.poll())
            assertTrue(b.queue.isEmpty())
        } finally {
            EventBus.unsubscribe(a)
            EventBus.unsubscribe(b)
        }
    }

    @Test fun failuresAndLegacyStreamsNeverReportSuccess() {
        val a = EventBus.subscribe(first, true)
        try {
            assertEquals("发送到 A 失败", ShareDelivery.deliver(target, "A") {
                ShareDelivery.confirm(requireNotNull(it), false)
                "message"
            })
            while (a.queue.offer("full")) { /* fill queue */ }
            assertEquals("发送到 A 失败", ShareDelivery.deliver(target, "A") { "message" })
        } finally { EventBus.unsubscribe(a) }
        val old = EventBus.subscribe(first, false)
        try {
            assertTrue(ShareDelivery.deliver(target, "A") { "message" }.contains("尚未确认"))
        } finally { EventBus.unsubscribe(old) }
        assertEquals("A 未连接", ShareDelivery.deliver(target, "A") { "message" })
    }
}
