package com.xianchuang

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/**
 * 竖排文字名牌 —— v68 由 AppGridView 内部 Java 类迁移为 Kotlin
 * (Kotlin 迁移第一批叶子类, 混编链路: kotlinc -> ecj -> d8)。
 *
 * 渲染行为:
 *   · 字符直立、自上而下逐字排列 (竖排, 与 v23~v66 名牌一致);
 *   · 每字水平居中于名牌;
 *   · v70 恢复整串垂直居中 (v23~v66 居中版排版): 名称整体在名牌
 *     高度内垂直居中, 首槽落点随字数而定 —— v68 曾改「首字顶对
 *     齐」(各名首字同一水平线起排), 反馈两字名 (地图/漫途) 之前
 *     都是居中显示, 要求改回居中排版, 故按 v66 公式回退;
 *   · 超长按可用高度整字截断, 不补省略号 (v32);
 *   · 显示名先经 AppRepo.cleanLabel 清洗: 零宽/格式/控制字符不占槽,
 *     首尾空白抬掉 (v52, 尾随空格曾把可见字顶高半步);
 *   · 字体同全局自设字体 (v34, 修应用列表不渲染字体)。
 *
 * v85 性能整改: 清洗文本 / 码点表 / 逐字绘制串 / 字体 一律在构造时
 * 预计算, onDraw 零分配零正则 —— 旧版每帧重做 cleanLabel (正则清洗)
 * + codePoints().toArray() + 逐字 new String, 设定面板每行的竖排名牌
 * 在内容区滚动时逐帧重复计算, 是「设定界面内容区上滑清扫有延迟」
 * 的根因; 换字体时设定面板/列表整体重建 (新实例重取字体), 缓存恒新。
 */
class VerticalLabel(
    c: Context,
    t: String?,
    private val sizePx: Float,
    private val color: Int
) : View(c) {
    private val text: String = t ?: ""
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    /** v85: 清洗后的码点表 (构造时一次) */
    private val cps: IntArray
    /** v85: 每码点对应的绘制串 (构造时一次, onDraw 不再逐字分配) */
    private val glyphs: Array<String>
    /** v85: 字体 (构造时取一次; 换字体 = 视图重建) */
    private val typeface: android.graphics.Typeface = FontKit.current(c)

    init {
        val cleaned = AppRepo.cleanLabel(text)
        val list = cleaned.codePoints().toArray()
        cps = list
        glyphs = Array(list.size) { i -> String(Character.toChars(list[i])) }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0 || cps.isEmpty()) {
            return
        }
        p.setTextAlign(Paint.Align.CENTER)
        p.setTextSize(sizePx)
        // v34: 竖排名牌同用全局字体 (含自设) —— 修 应用列表不渲染字体
        p.setTypeface(typeface)
        p.setColor(color)
        val step = sizePx * 1.08f
        var max = ((h - step * 0.2f) / step).toInt()
        if (max < 1) {
            max = 1
        }
        // v32: 超长按可用高度整字截断 (不补省略号) —— 直接按码点表
        // 截取绘制个数, 不再重拼字符串/重解码点
        val n = if (cps.size > max) max else cps.size
        // v70 整串垂直居中 (v66 公式): 总高 = 字数*步高, 于名牌高度
        // 内居中 —— 首槽中心 = (h-总高)/2 + 步高/2, 两字名回落到名牌
        // 中部 (与 v23~v66 居中版逐像素同式); 字面中点落在槽位中心:
        // 槽位中心 y 减 (descent+ascent)/2
        val total = n * step
        var y = (h - total) / 2f + step / 2f
        y -= (p.descent() + p.ascent()) / 2f
        for (i in 0 until n) {
            canvas.drawText(glyphs[i], w / 2f, y, p)
            y += step
        }
    }
}
