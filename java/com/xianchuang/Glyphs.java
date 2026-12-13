package com.xianchuang;

import android.graphics.Path;

/**
 * 图标形状 / 纹路 / 风格 档表 (舷窗 v11):
 * - 形状 18 式 (v64 移除 枕风): 0圆盘 1月门 2圭锥 3卷轴 4星辰 5香菱
 *   6珑方 7蜂巢 8四瓣 9千瓣 10云朵 11桃符 12浮梦 13纸鸢 14折扇 15灯笼
 *   16瓦当 17拼图
 *   (名称按几何形状命名; 路径与归一化由 StyleKit 提供, 与 v85 蓝本同构);
 * - 纹路 11 式 (0=无): 1云雷 2祥云 3蟠螭 4环带 5蒲 6象 7蟠虺 8凤鸟
 *   9饕殄 10垂鳞 11席 (单元笔路由 TextureKit 提供);
 * - 风格 10 式: 0扁平 1描边 2雕刻 3琉璃 4霓虹 5像素 6颗粒 7手绘 8雾凇 9毛绒;
 * - 既用于图标蒙形 (AppRepo.shaped), 也用于设定面板 形状/纹路/风格 预览芯片。
 */
public final class Glyphs {

    public static final String[] SHAPE_NAMES = {
            "圆盘", "月门", "圭锥", "卷轴", "星辰", "香菱",
            "珑方", "蜂巢", "四瓣", "千瓣", "云朵", "桃符", "浮梦",
            "纸鸢", "折扇", "灯笼", "瓦当", "拼图"
    };

    public static final String[] PATTERN_NAMES = {
            "无", "云雷", "祥云", "蟠螭", "环带", "蒲", "象", "蟠虺",
            "凤鸟", "饕殄", "垂鳞", "席", "夔龙", "曲水"
    };

    /** 风格名表 (0扁平 1描边 2雕刻 3琉璃 4霓虹 5像素 6颗粒 7手绘
     *  8凝霜 9雾凇; 凝霜/雾凇 v77 七轮按反馈移除, 毛绒更早已移除) */
    public static final String[] STYLE_NAMES = {
            "扁平", "描边", "雕刻", "琉璃", "霓虹", "像素", "颗粒", "手绘",
            "凝霜", "雾凇"
    };

    private Glyphs() {
    }

    /** 形状路径 (左上原点, 边长 s; 包围盒归一满幅居中) */
    public static void shapePath(Path p, float s, int shape) {
        Path src = StyleKit.shapePath(shape, s);
        p.set(src);
    }

    /** 形状路径 (v24: 拼图按应用列表行列排版自适应; 其余形状忽略坐标) */
    public static void shapePath(Path p, float s, int shape,
                                 int gr, int gc, int grows, int gcols) {
        Path src = StyleKit.shapePath(shape, s, gr, gc, grows, gcols);
        p.set(src);
    }

    /** 纹路单元 (预览 / 底图平铺 / 图标雕纹 共用) */
    public static void patternUnit(Path p, int pattern, float x0, float y0, float u) {
        TextureKit.unit(p, pattern, x0, y0, u);
    }
}
