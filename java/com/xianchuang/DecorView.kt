package com.xianchuang

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.view.View

/**
 * 点缀层 (主页底图之上、内容之下): 原比例纹理平铺 + fBm 分形噪声填充。
 * - 每区一枚宿象平铺单元 (DecorEngine.tile), BitmapShader REPEAT 连续铺满,
 *   左区 (页色墨) / 右区 (壁纸取色墨) 以分界裁开, 平铺网格跨区对齐;
 * - 点缀 = 噪声云雾体, 融于底图只显阴影亮暗 (隐隐约约, 不溢出 bounds);
 * - 旧锚位排布 (DecorEngine.layout) 仅留兼容, 绘制不再逐点。
 *
 * v187: Java -> Kotlin (第 12 个迁移文件)。drawDecor 静态入口移入
 * companion object 并 @JvmStatic, 轮盘/预览侧调用点零改动。
 */
class DecorView(c: Context) : View(c) {

    private var decor = -1
    private var pageColor = 0
    private var rightColor = 0
    private var splitX = 0.3f

    /** 侧栏居右分区镜像 (v35): 页色墨居右、底色墨居左 */
    private var mirror = false
    private var tileLeft: Bitmap? = null
    private var tileRight: Bitmap? = null
    private var tileKey = 0

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    /** v77 七轮曾加 四象亮阶色出墨 (后按八轮反馈撤销);
     *  字段保留仅为 setter 兼容, 不再影响出墨 */
    private var solidStyle = -1

    fun setSolidStyle(st: Int) {
        if (solidStyle != st) {
            solidStyle = st
            tileKey = 0
            invalidate()
        }
    }

    fun setModel(decorIdx: Int, pageColor: Int, rightColor: Int, splitX: Float) {
        setModel(decorIdx, pageColor, rightColor, splitX, false)
    }

    /** v35: mirrorIn = 侧栏居右分区镜像 (页色区居右) */
    @JvmOverloads
    fun setModel(
        decorIdx: Int, pageColor: Int, rightColor: Int, splitX: Float,
        mirrorIn: Boolean
    ) {
        this.decor = decorIdx
        this.pageColor = pageColor
        this.rightColor = rightColor
        this.splitX = splitX
        this.mirror = mirrorIn
        tileKey = 0
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        tileKey = 0
    }

    private fun dp(v: Float): Int =
        Math.round(v * resources.displayMetrics.density)

    /** 平铺单元 (惰性, 按 宿象+双色+原比例 缓存) */
    private fun ensureTiles() {
        if (decor <= 0) return
        val mi = decor - 1
        if (mi >= DecorEngine.MANSION_PTS.size) return
        val glyphPx = dp(DecorEngine.GLYPH_DP).toFloat()
        val stepX = dp(DecorEngine.STEP_X_DP).toFloat()
        val stepY = dp(DecorEngine.STEP_Y_DP).toFloat()
        val split = Math.round(splitX * Math.max(1, width))
        // v77 八轮: 点缀恒按底图口径出墨 (同色相加深 0.87x + VEIL 0.62)
        val lTint = DecorEngine.spotColor(0f, split + 1f, pageColor, rightColor)
        val rTint = DecorEngine.spotColor(split + 1f, split.toFloat(), pageColor, rightColor)
        val veil = DecorEngine.VEIL
        var key = mi + 1
        key = key * 31 + lTint
        key = key * 31 + rTint
        key = key * 31 + Math.round(glyphPx)
        key = key * 31 + Math.round(DecorEngine.SHEAR_LEFT * 100f)
        val cur = tileLeft
        if (tileKey == key && cur != null && !cur.isRecycled) return
        try {
            val ol = tileLeft
            val or2 = tileRight
            tileLeft = DecorEngine.tile(
                mi, glyphPx, stepX, stepY, lTint, veil, 11, DecorEngine.SHEAR_LEFT
            )
            tileRight = DecorEngine.tile(
                mi, glyphPx, stepX, stepY, rTint, veil, 29, DecorEngine.SHEAR_RIGHT
            )
            if (ol != null && ol !== tileLeft) ol.recycle()
            if (or2 != null && or2 !== tileRight) or2.recycle()
            tileKey = key
        } catch (t: Throwable) {
            // 单元失败保底图
        }
    }

    override fun onDraw(c: Canvas) {
        if (decor <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 40 || h < 40) return
        val save = c.save()
        c.clipRect(0f, 0f, w, h)
        try {
            ensureTiles()
            val tl = tileLeft ?: return
            val tr = tileRight ?: return
            val split = splitX * w
            if (mirror) {
                // v35 居右镜像: 页色区 (页色墨) 在右, 底色区在左
                paint.shader = BitmapShader(tr, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                c.drawRect(0f, 0f, Math.max(0f, w - split), h, paint)
                if (split < w) {
                    paint.shader = BitmapShader(tl, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    c.drawRect(Math.max(0f, w - split), 0f, w, h, paint)
                }
            } else {
                // 左区: 页色墨平铺 (网格自左上起, 与右区同一相位 -> 跨区对齐)
                paint.shader = BitmapShader(tl, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                c.drawRect(0f, 0f, Math.max(0f, split), h, paint)
                if (split < w) {
                    paint.shader = BitmapShader(tr, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                    c.drawRect(split, 0f, w, h, paint)
                }
            }
            paint.shader = null
        } catch (t: Throwable) {
            // 绘制失败保底图
        } finally {
            c.restoreToCount(save)
        }
    }

    companion object {
        /** 静态平铺缓存 (主屏轮盘 / 预览共用; 宿象+双色+尺寸 为键) */
        private var sTileL: Bitmap? = null
        private var sTileR: Bitmap? = null
        private var sTileKey = 0


        /** 密度 (静态; 无视图上下文) */
        private fun dpStatic(v: Float): Float =
            v * android.content.res.Resources.getSystem().displayMetrics.density
    }
}
