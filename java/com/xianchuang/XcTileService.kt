package com.xianchuang

import android.content.Intent
import android.service.quicksettings.TileService

/**
 * 快捷设置磁贴 (舷窗): 加入系统快捷设置栏后, 点按磁贴弹出主页面板。
 *
 * v173: 由 Java 迁到 Kotlin (100% Kotlin 迁移的第一步 —— 先从叶子类
 * 开始, 每轮一批, 保证每轮都能编过、都能出包)。
 */
class XcTileService : TileService() {
    override fun onClick() {
        val i = Intent(this, PanelActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivityAndCollapse(i)
        } catch (t: Throwable) {
            try {
                startActivity(Intent(this, PanelActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (t2: Throwable) {
                // 不崩
            }
        }
    }
}
