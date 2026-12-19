package com.xianchuang;

import android.content.Intent;
import android.service.quicksettings.TileService;

/**
 * 快捷设置磁贴 (舷窗): 加入系统快捷设置栏后, 点按磁贴弹出主页面板。
 */
public final class XcTileService extends TileService {

    @Override
    public void onClick() {
        try {
            Intent i = new Intent(this, PanelActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivityAndCollapse(i);
        } catch (Throwable t) {
            try {
                Intent i = new Intent(this, PanelActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Throwable t2) {
                // 不崩
            }
        }
    }
}
