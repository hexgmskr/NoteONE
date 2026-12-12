package io.github.hexgmskr.noteone.ui.nav

import kotlin.math.cbrt

/**
 * 返回手势的数值映射：手势进度 → 视觉量。
 *
 * **为什么抽成纯函数**：这些数字要反复手调（位移、缩放、圆角都从这里派生），
 * 而"调完之后还单调吗、端点还对得上吗"这类问题肉眼看动画看不出来，只能靠断言。
 * 同一套做法在 [io.github.hexgmskr.noteone.ui.common.MorphGeometry] 上用过。
 *
 * 缓动作用在**位置域**（进度 → 位移），不作用在时间轴上——时间域里拖动段与松手
 * 段的缓动会叠加成双重缓动，接缝处速度突变。理由见 `docs/HANDOFF.md` §5「缓动放位置域」。
 */
internal object BackMotion {

    /**
     * 起手死区：最前面这一小段进度不响应。
     *
     * 系统在手势刚被识别时就会给出几个很小的 progress（手指其实还没真正移动），
     * 直接拿去驱动位移，页面会"抖一下又停"。Telegram 用同样的 0.015
     * （Telegram 的 `LAZY_START`）。
     */
    const val DEAD_ZONE = 0.015f

    /**
     * 去掉死区后的进度：0 仍是 0、1 仍是 1，中间线性重标定。
     *
     * 注意这是**重标定**而不是截断——只把前 1.5% 压成 0、后面照原值用，
     * 会让"进度推满"发生在 98.5% 的位置，松手时差一点点到位。
     */
    fun progressAfterDeadZone(raw: Float): Float {
        if (raw <= DEAD_ZONE) return 0f
        return ((raw - DEAD_ZONE) / (1f - DEAD_ZONE)).coerceIn(0f, 1f)
    }

    /**
     * 缩放锚点离「对侧边缘」的距离（dp）。
     *
     * Telegram 用 `rect.right − dp(82)`（左边缘起手时），纵向取手指按下的 Y。
     * 锚在远端有个直接后果：缩放后远侧只内收约 8dp，**两张边都留在屏幕内**——
     * 这正是"看着像被掀开"而不是"整页被推走"的原因。
     */
    const val PIVOT_INSET_DP = 82f

    /** 进度推满时的缩放。官方应用内转场 `scaleOut(0.9f)` 与 Telegram 都是 0.90。 */
    const val SCALE_MIN = 0.90f

    /**
     * cubic-bezier(0, 0, 0, 1)。Telegram 的 `StandardDecelerate`
     * （`CubicBezierInterpolator.java`：`new PathInterpolator(0f, 0f, 0f, 1f)`）。
     *
     * 起步极快、收尾极慢：进度走到一半时已经完成约 89% 的位移/裁切。
     * 这解释了"同一个手势深度下 Telegram 显得更跟手"——不是位移量大，是曲线陡。
     *
     * 控制点为 P1=(0,0)、P2=(0,1) 时，x(u) = u³、y(u) = 3u² − 2u³，
     * 所以给定 x 求 y 就是 u = ∛x 再代入。
     */
    fun standardDecelerate(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        val u = cbrt(x.toDouble()).toFloat()
        return 3f * u * u - 2f * u * u * u
    }
}
