package io.github.hexgmskr.noteone.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 「对号 ⇄ 加载圈」的绘制。**只负责画**：给它一个 [MorphFrame]（由
 * [morphFrameAt] 算），它把那条窗口取出来、一笔画完。
 *
 * 关键实现约束（三条都来自踩过的坑）：
 *
 *  1. **两条路径各自是一条连续子路径**（中途不 `moveTo`），所以窗口跨过
 *     「折线→圆弧」的接点时 `getSegment` 会沿着路径连续取，接点处是 join
 *     而不是两个圆头叠加——不会出现颜色加深。
 *  2. **一次 `drawPath`**：对号与圆弧不能分两次画，否则端点重叠处会深一块
 *     （2026-12-06 对号拐点就是这个原因）。
 *  3. **`getSegment(..., startWithMoveTo = true)`** 只对第一条路径用；窗口本身
 *     已经是一段，不需要再拼接。
 *
 * 性能：每帧重建两条 `Path` + 两个 `PathMeasure`。18–22dp 图标、几十个点，
 * 一帧几十微秒，可以先不做缓存；要优化就挪到 `drawWithCache` 里按 size 缓存。
 */
@Composable
internal fun MorphGlyph(
    frame: MorphFrame,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 2.dp,
) {
    val strokePx = with(LocalDensity.current) { strokeWidth.toPx() }

    Canvas(modifier) {
        val side = minOf(size.width, size.height)
        val pad = side * (1f - MorphGeometry.SCALE) / 2f
        val scale = side * MorphGeometry.SCALE

        fun px(v: Float) = pad + v * scale

        val cx = px(MorphGeometry.CX)
        val cy = px(MorphGeometry.CY)
        val radius = MorphGeometry.RADIUS * scale
        val rect = Rect(center = Offset(cx, cy), radius = radius)

        // 路径一：对号 → 圆弧（Enter / Spin）
        val one = Path().apply {
            moveTo(px(MorphGeometry.P1X), px(MorphGeometry.P1Y))
            lineTo(px(MorphGeometry.P2X), px(MorphGeometry.P2Y))
            lineTo(px(MorphGeometry.P3X), px(MorphGeometry.P3Y))
            arcTo(
                rect = rect,
                startAngleDegrees = MorphGeometry.ANGLE_P3,
                sweepAngleDegrees = MorphGeometry.ARC_SWEEP,
                forceMoveTo = false,
            )
        }

        // 路径二：整圈 → 折线（Exit）。整圈拆成两段 180°，避免起点=终点被忽略。
        // 末尾多一段 P3 延长线：弹簧版过冲时 head > 1，要画到 P3 之外。
        val two = Path().apply {
            moveTo(px(MorphGeometry.LX), px(MorphGeometry.LY))
            arcTo(rect, MorphGeometry.ANGLE_L, -180f, forceMoveTo = false)
            arcTo(rect, MorphGeometry.ANGLE_L - 180f, -180f, forceMoveTo = false)
            lineTo(px(MorphGeometry.P1X), px(MorphGeometry.P1Y))
            lineTo(px(MorphGeometry.P2X), px(MorphGeometry.P2Y))
            lineTo(px(MorphGeometry.P3X), px(MorphGeometry.P3Y))
            lineTo(px(MorphGeometry.P3EX), px(MorphGeometry.P3EY))
        }

        val source = if (frame.path == MorphPath.One) one else two
        val measure = PathMeasure().apply { setPath(source, false) }

        // 刻度基准用**解析常量**，不是 measure.length：路径二带延长段，
        // 实测长度比 PATH_TWO_LEN 长，用它会整体偏移。head > 1 时
        // stopDistance 自然超过刻度，落进延长段——正是想要的。
        val scaleLen = (if (frame.path == MorphPath.One) {
            MorphGeometry.PATH_ONE_LEN
        } else {
            MorphGeometry.PATH_TWO_LEN
        }) * scale

        val window = Path()
        measure.getSegment(
            startDistance = scaleLen * frame.tail,
            stopDistance = scaleLen * frame.head,
            destination = window,
            startWithMoveTo = true,
        )

        rotate(degrees = frame.rotationDeg, pivot = Offset(cx, cy)) {
            drawPath(
                path = window,
                color = tint,
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}
