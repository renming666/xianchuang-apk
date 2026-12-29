package com.xianchuang

import android.graphics.Path

/**
 * 图标形状 / 纹路 / 风格 档表 (舷窗 v11):
 * - 形状 17 式 (v98 移除 瓦当, v64 移除 枕风): 0圆盘 1月门 2圭锥 3卷轴 4星辰 5香菱
 *   6珑方 7蜂巢 8四瓣 9千瓣 10云朵 11桃符 12浮梦 13纸鸢 14折扇 15灯笼
 *   16拼图
 * - 纹路 11 式 (0=无): 1云雷 2祥云 3蟠螭 4环带 5蒲 6象 7蟠虺 8凤鸟
 *   9饕殄 10垂鳞 11席
 * - 风格 10 式: 0扁平 1描边 2雕刻 3琉璃 4霓虹 5像素 6颗粒 7手绘 8雾凇 9毛绒
 *
 * v175: 由 Java 迁到 Kotlin (第 2 个迁移文件) —— 用 object + @JvmStatic /
 * @JvmField 保住 Java 侧 `Glyphs.shapePath(...)`、`Glyphs.SHAPE_NAMES`
 * 的原调用点, 迁移过程零改动调用方。
 */
object Glyphs {

    @JvmField
    val SHAPE_NAMES = arrayOf(
            "圆盘", "月门", "圭锥", "卷轴", "星辰", "香菱",
            "珑方", "蜂巢", "四瓣", "千瓣", "云朵", "桃符", "浮梦",
            "纸鸢", "折扇", "灯笼", "拼图"
    )

    /** 风格名表 (0扁平 1描边 2雕刻 3琉璃 4霓虹 5像素 6颗粒 7手绘
     *  8凝霜 9雾凇) */
    @JvmField
    val STYLE_NAMES = arrayOf(
            "扁平", "描边", "雕刻", "琉璃", "霓虹", "像素", "颗粒", "手绘",
            "凝霜", "雾凇"
    )

    /** 形状路径 (左上原点, 边长 s; 包围盒归一满幅居中) */
    @JvmStatic
    fun shapePath(p: Path, s: Float, shape: Int) {
        p.set(StyleKit.shapePath(shape, s))
    }

    /** 形状路径 (v24: 拼图按应用列表行列排版自适应; 其余形状忽略坐标) */
    @JvmStatic
    fun shapePath(p: Path, s: Float, shape: Int,
                  gr: Int, gc: Int, grows: Int, gcols: Int) {
        p.set(StyleKit.shapePath(shape, s, gr, gc, grows, gcols))
    }

}
