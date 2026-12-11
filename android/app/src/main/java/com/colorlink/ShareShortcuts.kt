package com.colorlink

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon

private const val TAG = "ColorLink.Shortcuts"

/**
 * 分享直达：在系统分享面板最上面一排放连过的电脑（最近 4 台，用电脑自己的名字），
 * 点了直接发给那一台，不用再往下找「发送到 Mac / Windows」。
 * 对应 res/xml/shortcuts.xml 里的 share-target。电脑名来自电脑连事件流时带的 ?name
 */
object ShareShortcuts {
    private const val PREFIX = "pc:"
    private const val MAX = 4
    private const val KEY = "shareComputers"
    private const val CATEGORY = "com.colorlink.category.SEND_TO_COMPUTER"

    /** 旧版按类型发布的两个直达（mac / magic），启动时撤掉 */
    private val LEGACY = listOf("mac", "magic")

    /** 分享直达的快捷方式 ID → 电脑名；不是 ColorLink 发布的电脑直达时返回 null */
    fun nameOf(shortcutId: String?): String? = shortcutId?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)

    private fun known(ctx: Context): List<String> =
        Prefs.sp(ctx).getString(KEY, null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

    /** 启动时：撤掉旧版的直达，按记下的电脑重新发布一遍 */
    fun publish(ctx: Context) {
        runCatching {
            val sm = ctx.getSystemService(ShortcutManager::class.java)
            sm.removeLongLivedShortcuts(LEGACY)
            push(ctx, sm, known(ctx))
        }.onFailure { AppLog.w(TAG, "发布分享直达失败", it) }
    }

    /** 有电脑连上时调用：新连上的排到最前面，超过 4 台的撤掉 */
    fun remember(ctx: Context, names: Collection<String>) {
        if (names.isEmpty()) return
        val old = known(ctx)
        val now = (names.toList() + old.filter { it !in names }).take(MAX)
        if (now == old) return
        Prefs.sp(ctx).edit().putString(KEY, now.joinToString("\n")).apply()
        runCatching {
            val sm = ctx.getSystemService(ShortcutManager::class.java)
            val dropped = (old - now.toSet()).map { PREFIX + it }
            if (dropped.isNotEmpty()) sm.removeLongLivedShortcuts(dropped)
            push(ctx, sm, now)
        }.onFailure { AppLog.w(TAG, "更新分享直达失败", it) }
    }

    private fun push(ctx: Context, sm: ShortcutManager, names: List<String>) {
        names.forEachIndexed { rank, name ->
            sm.pushDynamicShortcut(
                ShortcutInfo.Builder(ctx, PREFIX + name)
                    .setShortLabel(name)
                    .setLongLabel("发送到 $name")
                    .setIcon(Icon.createWithResource(ctx, R.mipmap.ic_launcher))
                    .setCategories(setOf(CATEGORY))
                    .setLongLived(true)
                    .setRank(rank)
                    // 分享时系统会改用 share-target 打开 ShareActivity；从桌面长按图标点它就只是打开 ColorLink
                    .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW))
                    .build(),
            )
        }
    }

    /** 用过的排到前面 */
    fun used(ctx: Context, name: String) {
        runCatching { ctx.getSystemService(ShortcutManager::class.java).reportShortcutUsed(PREFIX + name) }
    }
}
