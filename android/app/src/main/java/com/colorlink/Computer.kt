package com.colorlink

import java.util.UUID

enum class Platform(val label: String) {
    MAC("Mac"), WINDOWS("Windows"), UNKNOWN("电脑");

    companion object {
        fun parse(value: String?, userAgent: String?) = when (value) {
            "macOS" -> MAC
            "windows" -> WINDOWS
            null -> if (userAgent?.contains("Darwin") == true) MAC else WINDOWS
            else -> UNKNOWN
        }
    }
}

data class Computer(val id: String, val systemName: String, val platform: Platform,
                    val address: String?, val since: Long, val alias: String? = null) {
    val name get() = alias ?: systemName

    companion object {
        // 旧客户端没有持久身份，只能在当前地址与名称不变时识别。
        fun identity(clientId: String?, platform: Platform, address: String?, name: String): String {
            val uuid = clientId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
            if (uuid != null && uuid.toString().equals(clientId, ignoreCase = true)) return uuid.toString()
            return "legacy-" + UUID.nameUUIDFromBytes("$platform/$address/$name".toByteArray())
        }
    }
}

sealed interface ShareTarget {
    fun matches(computer: Computer): Boolean

    data class Device(val id: String) : ShareTarget {
        override fun matches(computer: Computer) = computer.id == id
    }

    data class System(val platform: Platform) : ShareTarget {
        override fun matches(computer: Computer) = computer.platform == platform
    }
}
