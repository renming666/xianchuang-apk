package com.xianchuang

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/**
 * 四象之形 (v77): 朱雀 / 玄武 / 青龙 / 白虎 的柔边剪影。
 *
 * v77 初版只抹色不画形, 按反馈改为「描绘出四象的形」—— 以填充剪影
 * 给出各象的形体轮廓 (朱雀振翅、玄武龟蛇、青龙腾云、白虎山君),
 * 剪影内部用该象三阶色渐变填色, 外缘以多层低透明描边晕开,
 * 既见其形、又无硬线条, 保持朦胧唯美的观感。
 *
 * 坐标系: 0..1000 方形设计空间, 绘制时按目标区域等比缩放。
 * (v77 起以 Kotlin 交付, 逐版推进 Java -> Kotlin 迁移)
 */
object FourSymbols {

    /** 各象亮芯位置 (0..1000 设计空间) */
    private fun headAt(st: Int): FloatArray = when (st) {
        0 -> floatArrayOf(500f, 470f)      // 朱雀头颈
        1 -> floatArrayOf(420f, 520f)      // 玄武龟壳
        2 -> floatArrayOf(800f, 300f)      // 青龙头
        else -> floatArrayOf(500f, 460f)   // 白虎头
    }

    /**
     * 在 area 内绘制四象剪影。
     *
     * @param st    0 朱雀 / 1 玄武 / 2 青龙 / 3 白虎 (其余档不画)
     * @param col   该象三阶色 [深, 中, 亮]
     * @param alpha 整体不透明度 0..1
     */
    @JvmStatic
    fun draw(c: Canvas, area: RectF, st: Int, col: IntArray, alpha: Float) {
        if (col.size < 3 || area.width() <= 0f || area.height() <= 0f || alpha <= 0f) {
            return
        }
        val shape = shapeOf(st) ?: return
        val s = Math.min(area.width(), area.height())
        if (s <= 0f) {
            return
        }
        val ox = area.centerX() - s / 2f
        val oy = area.centerY() - s / 2f
        val save = c.save()
        c.translate(ox, oy)
        c.scale(s / 1000f, s / 1000f)

        val bright = col[2] and 0x00FFFFFF
        val mid = col[1] and 0x00FFFFFF
        val deep = col[0] and 0x00FFFFFF
        val a = Math.round(255f * Math.max(0f, Math.min(1f, alpha)))

        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        // ① 外晕 (两层, 越外越淡) —— 剪影柔边, 无硬轮廓
        p.strokeWidth = 120f
        p.color = (bright and 0x00FFFFFF) or (Math.round(a * 0.10f) shl 24)
        c.drawPath(shape, p)
        p.strokeWidth = 54f
        p.color = (bright and 0x00FFFFFF) or (Math.round(a * 0.16f) shl 24)
        c.drawPath(shape, p)
        // ② 剪影本体: 三阶色纵向渐变 (上亮下深)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(
            0f, 0f, 0f, 1000f,
            intArrayOf(
                (bright and 0x00FFFFFF) or (Math.round(a * 0.62f) shl 24),
                (mid and 0x00FFFFFF) or (Math.round(a * 0.56f) shl 24),
                (deep and 0x00FFFFFF) or (Math.round(a * 0.46f) shl 24)
            ),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        c.drawPath(shape, p)
        p.shader = null
        // ③ 形内亮芯 (头部一带), 让形体有明暗层次
        val hx = headAt(st)
        p.shader = RadialGradient(
            hx[0], hx[1], 300f,
            intArrayOf(
                0x00FFFFFF or (Math.round(a * 0.16f) shl 24),
                0x00FFFFFF
            ),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        c.drawPath(shape, p)
        p.shader = null
        c.restoreToCount(save)
    }

    /** 各象剪影路径 (0..1000 设计空间) */
    private fun shapeOf(st: Int): Path? {
        val p = Path()
        p.fillType = Path.FillType.WINDING
        when (st) {
            0 -> vermilionBird(p)
            1 -> blackTortoise(p)
            2 -> azureDragon(p)
            3 -> whiteTiger(p)
            else -> return null
        }
        return p
    }

    // ---------------- 朱雀: 振翅之形 ----------------

    private fun vermilionBird(p: Path) {
        // 左翼 (自肩向外上扬, 前缘略拱, 后缘回收)
        p.moveTo(466f, 560f)
        p.cubicTo(400f, 520f, 300f, 430f, 140f, 300f)
        p.cubicTo(200f, 432f, 232f, 562f, 300f, 650f)
        p.cubicTo(360f, 672f, 430f, 642f, 466f, 602f)
        p.close()
        // 右翼 (镜像)
        p.moveTo(534f, 560f)
        p.cubicTo(600f, 520f, 700f, 430f, 860f, 300f)
        p.cubicTo(800f, 432f, 768f, 562f, 700f, 650f)
        p.cubicTo(640f, 672f, 570f, 642f, 534f, 602f)
        p.close()
        // 身躯
        p.addOval(RectF(448f, 486f, 552f, 742f), Path.Direction.CW)
        // 头
        p.addCircle(500f, 448f, 56f, Path.Direction.CW)
        // 喙 (朝右)
        p.moveTo(546f, 432f)
        p.lineTo(632f, 450f)
        p.lineTo(546f, 468f)
        p.close()
        // 冠羽三茎 (自头顶向后上)
        p.moveTo(480f, 400f)
        p.quadTo(452f, 340f, 466f, 296f)
        p.lineTo(484f, 304f)
        p.quadTo(474f, 348f, 496f, 398f)
        p.close()
        p.moveTo(506f, 396f)
        p.quadTo(508f, 324f, 524f, 284f)
        p.lineTo(542f, 292f)
        p.quadTo(526f, 344f, 524f, 396f)
        p.close()
        p.moveTo(532f, 402f)
        p.quadTo(562f, 348f, 592f, 320f)
        p.lineTo(604f, 336f)
        p.quadTo(572f, 366f, 548f, 412f)
        p.close()
        // 尾羽三茎 (下垂飘散)
        p.moveTo(474f, 706f)
        p.cubicTo(438f, 806f, 406f, 884f, 372f, 952f)
        p.lineTo(404f, 962f)
        p.cubicTo(436f, 884f, 470f, 806f, 498f, 726f)
        p.close()
        p.moveTo(506f, 714f)
        p.cubicTo(506f, 820f, 500f, 900f, 492f, 968f)
        p.lineTo(524f, 968f)
        p.cubicTo(530f, 898f, 534f, 818f, 530f, 716f)
        p.close()
        p.moveTo(538f, 708f)
        p.cubicTo(572f, 802f, 602f, 878f, 634f, 944f)
        p.lineTo(602f, 956f)
        p.cubicTo(572f, 882f, 542f, 804f, 512f, 724f)
        p.close()
    }

    // ---------------- 玄武: 龟蛇合抱之形 ----------------

    private fun blackTortoise(p: Path) {
        // 龟壳穹顶
        p.moveTo(128f, 726f)
        p.cubicTo(150f, 520f, 318f, 418f, 500f, 418f)
        p.cubicTo(682f, 418f, 850f, 520f, 872f, 726f)
        p.close()
        // 龟头 (左探)
        p.addOval(RectF(56f, 596f, 196f, 706f), Path.Direction.CW)
        // 颈
        p.addRect(RectF(150f, 626f, 260f, 700f), Path.Direction.CW)
        // 四足
        p.addOval(RectF(196f, 700f, 292f, 806f), Path.Direction.CW)
        p.addOval(RectF(418f, 712f, 514f, 818f), Path.Direction.CW)
        p.addOval(RectF(602f, 700f, 698f, 806f), Path.Direction.CW)
        p.addOval(RectF(742f, 686f, 838f, 792f), Path.Direction.CW)
        // 尾
        p.moveTo(856f, 700f)
        p.lineTo(936f, 742f)
        p.lineTo(872f, 760f)
        p.close()
        // 蛇身 (自右后绕壳而上的柔带, 粗笔填充)
        val snake = Path()
        snake.moveTo(880f, 690f)
        snake.cubicTo(806f, 566f, 716f, 500f, 606f, 470f)
        snake.cubicTo(500f, 442f, 420f, 430f, 352f, 392f)
        snake.cubicTo(300f, 362f, 296f, 318f, 330f, 292f)
        p.addPath(strokeAsPath(snake, 62f))
        // 蛇头 (与蛇身相接)
        p.addOval(RectF(306f, 268f, 396f, 334f), Path.Direction.CW)
        // 蛇信 (两茎细飘)
        p.moveTo(352f, 272f)
        p.quadTo(330f, 224f, 300f, 200f)
        p.lineTo(316f, 192f)
        p.quadTo(348f, 222f, 366f, 266f)
        p.close()
        p.moveTo(360f, 268f)
        p.quadTo(368f, 218f, 396f, 194f)
        p.lineTo(408f, 208f)
        p.quadTo(384f, 232f, 378f, 272f)
        p.close()
    }

    // ---------------- 青龙: 腾云之形 ----------------

    private fun azureDragon(p: Path) {
        // 身躯 (S 形粗带)
        val body = Path()
        body.moveTo(132f, 906f)
        body.cubicTo(236f, 802f, 286f, 742f, 420f, 700f)
        body.cubicTo(556f, 658f, 624f, 606f, 610f, 494f)
        body.cubicTo(600f, 408f, 660f, 350f, 762f, 316f)
        p.addPath(strokeAsPath(body, 96f))
        // 尾鳍
        p.moveTo(128f, 910f)
        p.lineTo(56f, 856f)
        p.lineTo(96f, 952f)
        p.close()
        p.moveTo(150f, 912f)
        p.lineTo(196f, 986f)
        p.lineTo(216f, 906f)
        p.close()
        // 龙首 (上颌/下颌张口)
        p.moveTo(742f, 336f)
        p.quadTo(800f, 316f, 872f, 286f)
        p.quadTo(856f, 254f, 838f, 236f)
        p.quadTo(792f, 246f, 756f, 268f)
        p.close()
        p.moveTo(748f, 300f)
        p.quadTo(806f, 302f, 856f, 306f)
        p.quadTo(838f, 336f, 818f, 356f)
        p.quadTo(780f, 350f, 752f, 340f)
        p.close()
        // 双角
        p.moveTo(772f, 268f)
        p.quadTo(786f, 190f, 826f, 138f)
        p.lineTo(846f, 154f)
        p.quadTo(812f, 204f, 800f, 274f)
        p.close()
        p.moveTo(806f, 276f)
        p.quadTo(842f, 214f, 890f, 176f)
        p.lineTo(904f, 194f)
        p.quadTo(862f, 232f, 836f, 288f)
        p.close()
        // 龙须 (两茎细飘)
        p.moveTo(856f, 250f)
        p.quadTo(938f, 236f, 984f, 286f)
        p.lineTo(968f, 298f)
        p.quadTo(928f, 260f, 860f, 268f)
        p.close()
        p.moveTo(852f, 320f)
        p.quadTo(930f, 336f, 966f, 386f)
        p.lineTo(948f, 398f)
        p.quadTo(916f, 352f, 846f, 338f)
        p.close()
        // 前爪 (两组三趾)
        claws(p, 418f, 716f, 1f)
        claws(p, 612f, 512f, -1f)
        // 背鬣 (沿脊三枚)
        p.moveTo(352f, 716f)
        p.lineTo(322f, 650f)
        p.lineTo(386f, 690f)
        p.close()
        p.moveTo(540f, 668f)
        p.lineTo(520f, 598f)
        p.lineTo(580f, 642f)
        p.close()
        p.moveTo(640f, 560f)
        p.lineTo(628f, 488f)
        p.lineTo(686f, 536f)
        p.close()
    }

    /** 三趾爪 (细短渐尖) */
    private fun claws(p: Path, x: Float, y: Float, dir: Float) {
        for (i in 0 until 3) {
            val a = (i - 1) * 26f
            val ex = x + dir * (96f + Math.abs(a) * 0.6f)
            val ey = y + a
            p.moveTo(x, y)
            p.quadTo(x + dir * 48f, y + a * 0.5f, ex, ey)
            p.quadTo(x + dir * 52f, y + a * 0.5f + 14f, x, y + 12f)
            p.close()
        }
    }

    // ---------------- 白虎: 山君之形 ----------------

    private fun whiteTiger(p: Path) {
        // 头
        p.addCircle(500f, 452f, 204f, Path.Direction.CW)
        // 双耳
        p.moveTo(330f, 330f)
        p.lineTo(382f, 168f)
        p.lineTo(452f, 300f)
        p.close()
        p.moveTo(670f, 330f)
        p.lineTo(618f, 168f)
        p.lineTo(548f, 300f)
        p.close()
        // 吻部
        p.addOval(RectF(404f, 526f, 596f, 690f), Path.Direction.CW)
        // 胸身 (下盘)
        p.moveTo(330f, 616f)
        p.cubicTo(268f, 748f, 244f, 856f, 268f, 942f)
        p.lineTo(732f, 942f)
        p.cubicTo(756f, 856f, 732f, 748f, 670f, 616f)
        p.close()
        // 额间三横 (王字纹, 柔边)
        p.addRect(RectF(438f, 292f, 562f, 318f), Path.Direction.CW)
        p.addRect(RectF(452f, 340f, 548f, 364f), Path.Direction.CW)
        p.addRect(RectF(466f, 386f, 534f, 408f), Path.Direction.CW)
        // 颊侧纹 (左右各两道)
        p.moveTo(318f, 430f)
        p.quadTo(384f, 442f, 420f, 486f)
        p.lineTo(398f, 504f)
        p.quadTo(366f, 462f, 310f, 456f)
        p.close()
        p.moveTo(682f, 430f)
        p.quadTo(616f, 442f, 580f, 486f)
        p.lineTo(602f, 504f)
        p.quadTo(634f, 462f, 690f, 456f)
        p.close()
        p.moveTo(330f, 500f)
        p.quadTo(386f, 520f, 412f, 556f)
        p.lineTo(392f, 572f)
        p.quadTo(362f, 536f, 320f, 524f)
        p.close()
        p.moveTo(670f, 500f)
        p.quadTo(614f, 520f, 588f, 556f)
        p.lineTo(608f, 572f)
        p.quadTo(638f, 536f, 680f, 524f)
        p.close()
    }

    /**
     * 把折线/曲线路径按线宽展开成可填充的闭合带 (近似): 以路径两端
     * 与中段法向偏移构造轮廓 —— 用于龙身这类「粗笔」形体, 使其仍是
     * 填充剪影而非描边线条。
     */
    private fun strokeAsPath(src: Path, width: Float): Path {
        val pm = PathMeasure(src, false)
        val len = pm.length
        if (len <= 0f) {
            return Path(src)
        }
        val n = 24
        val pt = FloatArray(2)
        val tan = FloatArray(2)
        val hw = width / 2f
        val out = Path()
        // 上侧轮廓 (沿法向 +hw)
        for (i in 0..n) {
            val d = len * i / n
            pm.getPosTan(d, pt, tan)
            val nx = -tan[1]
            val ny = tan[0]
            val x = pt[0] + nx * hw
            val y = pt[1] + ny * hw
            if (i == 0) {
                out.moveTo(x, y)
            } else {
                out.lineTo(x, y)
            }
        }
        // 下侧轮廓 (沿法向 -hw, 逆向)
        for (i in n downTo 0) {
            val d = len * i / n
            pm.getPosTan(d, pt, tan)
            val nx = -tan[1]
            val ny = tan[0]
            out.lineTo(pt[0] - nx * hw, pt[1] - ny * hw)
        }
        out.close()
        return out
    }
}
