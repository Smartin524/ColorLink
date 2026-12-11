package com.colorlink

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon

private const val TAG = "ColorLink.Shortcuts"

/**
 * 分享直达：在系统分享面板最上面一排放「Mac」「Magic」两个目标，点了直接发给那台电脑，
 * 不用再往下找「发送到 Mac / Magic」。对应 res/xml/shortcuts.xml 里的 share-target
 */
object ShareShortcuts {
    const val MAC = "mac"
    const val MAGIC = "magic"
    private const val CATEGORY = "com.colorlink.category.SEND_TO_COMPUTER"

    fun publish(ctx: Context) {
        runCatching {
            val sm = ctx.getSystemService(ShortcutManager::class.java)
            listOf(MAC to "Mac", MAGIC to "Magic").forEachIndexed { rank, (id, label) ->
                sm.pushDynamicShortcut(
                    ShortcutInfo.Builder(ctx, id)
                        .setShortLabel(label)
                        .setLongLabel("发送到 $label")
                        .setIcon(Icon.createWithResource(ctx, R.mipmap.ic_launcher))
                        .setCategories(setOf(CATEGORY))
                        .setLongLived(true)
                        .setRank(rank)
                        // 分享时系统会改用 share-target 打开 ShareActivity；从桌面长按图标点它就只是打开 ColorLink
                        .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW))
                        .build(),
                )
            }
        }.onFailure { AppLog.w(TAG, "发布分享直达失败", it) }
    }

    /** 用过的排到前面 */
    fun used(ctx: Context, id: String) {
        runCatching { ctx.getSystemService(ShortcutManager::class.java).reportShortcutUsed(id) }
    }
}
