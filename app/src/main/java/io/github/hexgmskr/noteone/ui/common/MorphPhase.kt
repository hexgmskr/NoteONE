package io.github.hexgmskr.noteone.ui.common

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 「对号 ⇄ 加载圈」的相位计算——**纯函数，不依赖 Compose，可在 JVM 单测里跑**。
 *
 * 动画模型（2026-12-07 定）：
 *
 *   **一条复合路径 + 一个滑动窗口**。整条线在路径上像贪吃蛇一样走，
 *   `tail` 是尾巴位置、`head` 是头位置，两者都是沿路径的**归一化长度**。
 *   「头长尾缩」= head 与 tail 各自按不同速度前进，窗口长度随之变化。
 *
 * 两条预建路径，对应两个方向：
 *
 * | 路径 | 构成 | 用在哪 |
 * |---|---|---|
 * | [MorphPath.One] | P1→P2→P3 → 从 P3 逆时针 252° 的弧 | Enter / Spin |
 * | [MorphPath.Two] | 从 L 逆时针整圈 → L→P1→P2→P3 | Exit |
 *
 * 为什么是两条而不是一条：Enter 从 P3 长出、Exit 从 L 接回，同一个圆在两段里
 * 的「入口点」不同。两条都预建好，切换发生在 Spin 段（画面就是一圈弧，形状不变），
 * 所以看不见换路径。
 *
 * 几何常量来自对号三点 + 圆（圆心 = 三点包围盒中心、半径 = |C−P3|），
 * 由此 **P3 与 L 落在圆上，P1、P2 在圆内**，L 是 P2→P1 延长线与圆的交点。
 */
internal enum class MorphStage { Rest, Enter, Spin, Exit }

internal enum class MorphPath { One, Two }

internal data class MorphFrame(
    val stage: MorphStage,
    val path: MorphPath,
    /** 尾巴位置，沿路径的归一化长度 0..1。 */
    val tail: Float,
    /** 头部位置，沿路径的归一化长度 0..1，恒 ≥ [tail]。 */
    val head: Float,
    /** 仅 Spin 段有意义：整段弧绕圆心旋转的角度（负值 = 视觉逆时针）。 */
    val rotationDeg: Float = 0f,
)

/**
 * 几何参数。**分成两半看**：
 *
 *  - 「设计参数」：对号的三个点、缩放、弧的扫角与占比。这几个是**手写**的，
 *    改形状只改这里。
 *  - 「派生量」：圆心、半径、L、各段长度、四条比例、Spin 补角。全部由上面
 *    算出，**不要再手写数字**。
 *
 * 为什么要把派生量算出来：它们是一条链。P3 挪 1dp，会连带改变包围盒中心 C、
 * 半径 R、P3 极角、L（延长线与圆的交点）、三段长度、四条比例、以及 Spin 的
 * 补角——13 个值。以前每个都是字面量，改一次要重算一遍，而且算错不报错，
 * 只是动画错位。
 *
 * 现在的关系是**约束**而不是**数字**：P3 必在圆上（R = |C−P3|）、L 必在
 * 延长线与圆的交点上、各比例必等于长度之比。改 P3 的坐标，其余自动跟上。
 */
internal object MorphGeometry {
    // ============================================================
    // 设计参数（手写）
    // ============================================================

    const val P1X = 0.14f
    const val P1Y = 0.54f
    const val P2X = 0.40f
    const val P2Y = 0.80f
    const val P3X = 0.88f
    const val P3Y = 0.22f

    /**
     * 符号在画布里的缩放。取 0.88 是为了让 L（x ≈ 0.045）不贴边——
     * L 距画布左边只有 1.1dp，2dp 线宽会被裁掉。
     */
    const val SCALE = 0.88f

    /** 弧从 P3 起的扫角；负值 = 视觉逆时针，正好长到带缺口的加载圈。 */
    const val ARC_SWEEP = -252f

    /** 加载圈的弧占整圈的比例，剩下的是缺口。 */
    const val ARC_FRACTION = 0.7f

    // ============================================================
    // 派生量（算出来的，别手写）
    // ============================================================

    /** 圆心 = 对号三点的包围盒中心。 */
    val CX: Float = (minOf(P1X, P2X, P3X) + maxOf(P1X, P2X, P3X)) / 2f
    val CY: Float = (minOf(P1Y, P2Y, P3Y) + maxOf(P1Y, P2Y, P3Y)) / 2f

    /** 半径 = |C − P3|，于是 P3 必落在圆上。 */
    val RADIUS: Float = hypot(P3X - CX, P3Y - CY)

    /** P3 的极角（度，屏幕坐标：0° 指向 3 点，正角顺时针）。 */
    val ANGLE_P3: Float = degreesOf(P3X - CX, P3Y - CY)

    /**
     * L = P2→P1 延长线与圆的交点，落在 P1 左上方、对号之外。
     * 解 |P1 + t·u − C|² = R²，取沿 u 方向的正根。
     */
    private val lPoint: Pair<Float, Float> = run {
        val dx = P1X - P2X
        val dy = P1Y - P2Y
        val len = hypot(dx, dy)
        val ux = dx / len
        val uy = dy / len
        val vx = P1X - CX
        val vy = P1Y - CY
        val b = vx * ux + vy * uy
        val t = -b + sqrt(b * b - (vx * vx + vy * vy) + RADIUS * RADIUS)
        (P1X + t * ux) to (P1Y + t * uy)
    }

    val LX: Float = lPoint.first
    val LY: Float = lPoint.second

    /** L 的极角。 */
    val ANGLE_L: Float = degreesOf(LX - CX, LY - CY)

    /** 对号长 = |P1P2| + |P2P3|。 */
    val CHECK_LEN: Float = hypot(P2X - P1X, P2Y - P1Y) + hypot(P3X - P2X, P3Y - P2Y)

    val CIRCLE_LEN: Float = (2.0 * PI * RADIUS).toFloat()

    /** L → P1 的衔接段。 */
    val PAD_LEN: Float = hypot(P1X - LX, P1Y - LY)

    val PATH_ONE_LEN: Float = CHECK_LEN + ARC_FRACTION * CIRCLE_LEN
    val PATH_TWO_LEN: Float = CIRCLE_LEN + PAD_LEN + CHECK_LEN

    /** 关键比例：路径上的"锚点"位置。 */
    val CHECK_RATIO_ONE: Float = CHECK_LEN / PATH_ONE_LEN
    val CIRCLE_RATIO_TWO: Float = CIRCLE_LEN / PATH_TWO_LEN
    val PAD_RATIO_TWO: Float = PAD_LEN / PATH_TWO_LEN
    val ARC_RATIO_TWO: Float = ARC_FRACTION * CIRCLE_LEN / PATH_TWO_LEN

    /**
     * Exit 段两端的行程（归一化长度，都在路径二上量）。
     *
     * 头从弧的末端走到 P3：[D_HEAD_U] = 1.2557。
     * 尾从弧的 30% 处走到 P1：[D_TAIL_U] = 2.2027。
     *
     * 两者之比 1.754 是"尾部必须冲到平均速度 2.6 倍"的根源——尾部要在同样的
     * 时间里走完 1.75 倍的行程，而起步速度又被衔接点锁死。这是几何决定的，
     * 不是参数选择。
     */
    val D_HEAD_U: Float = PATH_TWO_LEN * (1f - CIRCLE_RATIO_TWO)
    val D_TAIL_U: Float = PATH_TWO_LEN * (PAD_RATIO_TWO + ARC_RATIO_TWO)

    /**
     * P3 之后的延长段长度。**只给弹簧版的过冲用，不计入任何比例**——
     * 所有 tail/head 仍以 [PATH_TWO_LEN] 为基准，head > 1 只是把绘制范围
     * 推到 P3 之外。过冲最大 0.064，这里留 0.16 有 2.5 倍余量。
     */
    const val EXT_U = 0.16f

    /** 延长点：P3 沿 P2→P3 方向再走 [EXT_U]。 */
    private val extPoint: Pair<Float, Float> = run {
        val dx = P3X - P2X
        val dy = P3Y - P2Y
        val len = hypot(dx, dy)
        (P3X + EXT_U * dx / len) to (P3Y + EXT_U * dy / len)
    }

    val P3EX: Float = extPoint.first
    val P3EY: Float = extPoint.second

    /**
     * Spin 段要先补的角度：从 Enter 终点（弧头 = ANGLE_P3 + ARC_SWEEP）
     * 逆时针转到 L。
     */
    val SPIN_BASE_DEG: Float = 360f - (ANGLE_L - (ANGLE_P3 + ARC_SWEEP))

    private fun degreesOf(dx: Float, dy: Float): Float =
        atan2(dy, dx) * (180f / PI.toFloat())
}

internal object MorphTiming {
    const val ENTER_MS = 240
    const val TURN_MS = 340
    const val EXIT_MS = 300

    /** Spin 段的"基础圈数"：241.9° 不足一圈，按比例折算。 */
    val SPIN_BASE_TURNS: Float = MorphGeometry.SPIN_BASE_DEG / 360f

    fun totalMs(turns: Int): Int =
        ENTER_MS + ((SPIN_BASE_TURNS + turns) * TURN_MS).toInt() + EXIT_MS
}

/**
 * Enter 缓动：f(0)=0, f(1)=1, f'(0)=0, **f'(1)=1**。
 *
 * 末端斜率必须是 1（而不是 smoothStep 的 0），这样 Enter 收尾的线速度才正好
 * 接上 Spin 的恒定角速度 ω·r。用 smoothStep 的话末端速度归零，接上匀速旋转
 * 会顿一下。
 */
private fun easeToLinear(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (2f - x)
}

// ============================================================================
// Exit 段：两种收尾方式
// ============================================================================

/**
 * 见 [CheckCurve]。
 *
 * 两种曲线共用前面所有阶段（Enter / Spin / 换路径 / 头尾行程），**只替换 Exit
 * 那 300ms 的位移函数**。所以切换它不需要动几何、动时长、动调用方，一行参数的事。
 */
internal enum class CheckCurve {
    /**
     * 锐停。尾部冲高到 2.6× 平均速度、再按 (1−s)² 缓坡归零；头部三次曲线从
     * 2.08× 单调减到 0。两端末速都归零，没有过冲。
     *
     * **当前没有生产调用方**：编辑页的「添加」键固定用 [Spring]。
     *
     * 保留它是给「要不要弹」这个取舍留一个可直接切换的对照——传
     * `curve = CheckCurve.Snap` 就换一种观感，不必重写曲线。它不会悄悄腐烂：
     * `MorphPhaseTest.snapHasNoOvershoot` 每个 build 都会跑。
     */
    Snap,

    /**
     * 弹性收尾。两端在 165ms 以**相同的物理速度**到点，之后共用同一个阻尼弹簧，
     * 冲出目标约 1.23dp 再被拉回。到点速度、周期、阻尼比见 [MorphSpring]。
     *
     * **这是当前唯一在用的曲线**（编辑页「添加」键，`turns = 0`、768ms）。
     */
    Spring,
}

/** 弹簧版的参数。改这些就是改观感。 */
internal object MorphSpring {
    /** 到点时刻（占 Exit 的比例）。165ms / 300ms。 */
    const val ARRIVE_U = 0.55f

    /** 阻尼比。0.5 = Material 的 DampingRatioMediumBouncy。 */
    const val ZETA = 0.5f

    /**
     * 衔接速度：Exit 起点必须等于 Spin 的线速度 ω·r，归一化到各自段平均速度。
     *
     * ω = 360°/TURN_MS（换算成 rad/ms），r = [MorphGeometry.RADIUS]，
     * 除以该段自己的平均速度（行程 / EXIT_MS）。**这两个数不能手改**——
     * 改了 TURN_MS 或几何，它们必须跟着变，否则换路径那一刻会掉速。
     */
    val HEAD_V0: Float = spinLinearSpeed() / (MorphGeometry.D_HEAD_U / MorphTiming.EXIT_MS)
    val TAIL_V0: Float = spinLinearSpeed() / (MorphGeometry.D_TAIL_U / MorphTiming.EXIT_MS)

    /** Spin 段边缘的线速度（归一化单位 / ms）：ω·r。 */
    private fun spinLinearSpeed(): Float =
        (360f / MorphTiming.TURN_MS) * (PI.toFloat() / 180f) * MorphGeometry.RADIUS

    /** 头部前段末端速度在可行区间里的位置（0 = 起步加速度为 0，1 = 退化成线性）。 */
    const val VC_K = 0.75f

    /** 尾部速度峰的形状。峰高受面积约束，实际值会被 [SpringParams.pMax] 压住。 */
    const val TAIL_PEAK_U = 0.18f
    const val TAIL_PEAK_V = 2.6f
}

/** 一次算好、反复用的弹簧参数。全部由 [MorphSpring] 和几何派生。 */
private class SpringParams(
    val u1: Float,
    val zeta: Float,
    /** 头部前段速度 v(s) = a + b·s + c·s²，s = u/u1。 */
    val a: Float,
    val b: Float,
    val c: Float,
    /** 到点时的归一化速度（头部）。 */
    val vcH: Float,
    /** 到点时的归一化速度（尾部）。= vcH × 行程比，物理上相等。 */
    val vcT: Float,
    /** 尾部峰位置与峰高。 */
    val tk1: Float,
    val tPeak: Float,
    /** 尾部第二段的末端斜率，由面积守恒反解。 */
    val tM: Float,
    /** 峰高上限：再高末端就要"边加速边到点"。 */
    val pMax: Float,
    val wd: Float,
    val wn: Float,
)

private fun computeSpring(): SpringParams {
    val u1 = MorphSpring.ARRIVE_U
    val zeta = MorphSpring.ZETA
    val a = MorphSpring.HEAD_V0

    // 头部：v(0)=a、∫v du=1、c<0（减速度递增）。vc 在可行区间里取 VC_K。
    val vcMax = 2f / u1 - a            // c = 0，退化成线性匀减速
    val vcMin = maxOf(0f, 3f / u1 - 2f * a)  // b = 0，起步加速度为 0
    val vcH = vcMin + MorphSpring.VC_K * (vcMax - vcMin)
    val b = 6f * (1f / u1 - 2f * a / 3f - vcH / 3f)
    val c = vcH - a - b

    // 尾部：同速约束。归一化速度乘各自行程才是物理速度。
    val vcT = vcH * MorphGeometry.D_HEAD_U / MorphGeometry.D_TAIL_U

    // 尾部峰高上限：tM = 0 时解出（再高末端就在加速）。
    val tk1 = MorphSpring.TAIL_PEAK_U
    val pMax = (2f - tk1 * MorphSpring.TAIL_V0 - vcT * (u1 - tk1)) / u1
    val tPeak = minOf(MorphSpring.TAIL_PEAK_V, pMax)

    // 第二段末端斜率：面积守恒反解。
    val areaA = tk1 * (MorphSpring.TAIL_V0 + tPeak) / 2f
    val tM = 12f * ((tPeak + vcT) / 2f - (1f - areaA) / (u1 - tk1))

    // 振荡周期锁成 (1−u1)·EXIT_MS，正好一个整周期：sin(2π)=0，u=1 精确回 1。
    val td = 1f - u1
    val wd = (2.0 * PI * td.let { 1.0 / it }).toFloat()
    val wn = wd / sqrt(1f - zeta * zeta)

    return SpringParams(u1, zeta, a, b, c, vcH, vcT, tk1, tPeak, tM, pMax, wd, wn)
}

private val SPRING: SpringParams = computeSpring()

/**
 * 头部位移。前段是二次速度曲线的积分，后段是阻尼振荡。
 * 返回的是"行程比例"，可以大于 1（过冲）。
 */
private fun springHead(u: Float): Float {
    val p = SPRING
    if (u <= p.u1) {
        val s = u / p.u1
        return p.u1 * (p.a * s + p.b * s * s / 2f + p.c * s * s * s / 3f)
    }
    val s = u - p.u1
    return 1f + (p.vcH / p.wd) * exp(-p.zeta * p.wn * s) * sin(p.wd * s)
}

/**
 * 尾部位移。前段是两段三次 Hermite（1.183 → 峰 → 到点速度），后段同头部。
 *
 * 为什么必须先冲高：起步速度 1.183 低于平均速度 1/u1 = 1.82，单调降速无解
 * （vcMin > vcMax）。冲高是面积约束的唯一出路。
 */
private fun springTail(u: Float): Float {
    val p = SPRING
    if (u <= p.u1) {
        if (u <= p.tk1) {
            // 段 1：两端斜率 0 的 Hermite。
            val s = u / p.tk1
            val s2 = s * s
            val s3 = s2 * s
            val s4 = s3 * s
            return p.tk1 * (
                MorphSpring.TAIL_V0 * (s4 / 2f - s3 + s) +
                    p.tPeak * (-s4 / 2f + s3)
                )
        }
        // 段 2：起点斜率 0、末端斜率 tM 的 Hermite，取解析积分。
        val s = (u - p.tk1) / (p.u1 - p.tk1)
        val s2 = s * s
        val s3 = s2 * s
        val s4 = s3 * s
        val i1 = s4 / 2f - s3 + s
        val i3 = -s4 / 2f + s3
        val i4 = s4 / 4f - s3 / 3f
        return p.tk1 * (MorphSpring.TAIL_V0 + p.tPeak) / 2f +
            (p.u1 - p.tk1) * (p.tPeak * i1 + p.vcT * i3 + p.tM * i4)
    }
    val s = u - p.u1
    return 1f + (p.vcT / p.wd) * exp(-p.zeta * p.wn * s) * sin(p.wd * s)
}

// ============================================================================
// Snap 曲线（备选，无生产调用方）
//
// 头部：三次曲线，四个约束定死（x(0)=0、x'(0)=衔接速度、x(1)=1、x'(1)=0）。
// 尾部：三段拼接——先冲到 2.6× 峰、再快速落到 MID、最后按 (1−s)² 收到 0，
//       三段的面积之和恰好等于 1（行程），所以 MID 是反解出来的，不是拍的。
//
// 和 Spring 的差别只在"最后怎么停"：Snap 是两端同时刹车、末速归零；
// Spring 是两端同速到点、再一起过冲回弹。前 165ms 之前两者完全一样。
// ============================================================================

/**
 * 头部位移 x(u) = a·u + b·u² + c·u³，三约束：
 *   x(0)=0、x'(0)=[MorphSpring.HEAD_V0]（衔接速度）、x(1)=1、x'(1)=0（真缓停）。
 * b、c 由 a 解出，不再手写。
 */
private val HEAD_A: Float = MorphSpring.HEAD_V0
private val HEAD_B: Float = 3f - 2f * HEAD_A
private val HEAD_C: Float = 1f - HEAD_A - HEAD_B

private fun snapHead(u: Float): Float = HEAD_A * u + HEAD_B * u * u + HEAD_C * u * u * u

private const val SNAP_TAIL_PEAK = 2.6f
private const val SNAP_K1 = 0.2f
private const val SNAP_K2 = 0.4f

private val SNAP_AREA_A = SNAP_K1 * (MorphSpring.TAIL_V0 + SNAP_TAIL_PEAK) / 2f

/** 尖峰之后落到这个速度，再由 (1−s)² 降到 0。面积守恒反解。 */
private val SNAP_MID = (1f - SNAP_AREA_A - (SNAP_K2 - SNAP_K1) * SNAP_TAIL_PEAK / 2f) /
    ((SNAP_K2 - SNAP_K1) / 2f + (1f - SNAP_K2) / 3f)

/** 尾部：冲高 → 快速回落 → 缓坡收尾。 */
private fun snapTail(u: Float): Float {
    if (u <= SNAP_K1) {
        val s = u / SNAP_K1
        val s2 = s * s
        val s3 = s2 * s
        val s4 = s3 * s
        return SNAP_K1 * (
            MorphSpring.TAIL_V0 * (s4 / 2f - s3 + s) +
                SNAP_TAIL_PEAK * (-s4 / 2f + s3)
            )
    }
    if (u <= SNAP_K2) {
        val s = (u - SNAP_K1) / (SNAP_K2 - SNAP_K1)
        return SNAP_AREA_A +
            (SNAP_K2 - SNAP_K1) * (SNAP_TAIL_PEAK * s + (SNAP_MID - SNAP_TAIL_PEAK) * s * s / 2f)
    }
    val s = (u - SNAP_K2) / (1f - SNAP_K2)
    val r = 1f - s
    return SNAP_AREA_A + (SNAP_K2 - SNAP_K1) * (SNAP_TAIL_PEAK + SNAP_MID) / 2f +
        (1f - SNAP_K2) * SNAP_MID * (1f - r * r * r) / 3f
}

/**
 * 给定全局时间，算出该帧的窗口。
 *
 * @param turns 完成基础角度后再转几整圈；0 = 不转（`SPIN_BASE_DEG` 仍然要补，
 *   因为要把弧头送到 L 才能拐弯）。「一直转到成功」由调用方控制何时停止推进时间。
 * @param curve Exit 段的收尾方式，两种观感。Enter / Spin 两段共用，不受影响。
 */
internal fun morphFrameAt(
    elapsedMs: Int,
    turns: Int,
    curve: CheckCurve = CheckCurve.Spring,
): MorphFrame {
    val enterEnd = MorphTiming.ENTER_MS
    val spinMs = ((MorphTiming.SPIN_BASE_TURNS + turns) * MorphTiming.TURN_MS).toInt()
    val spinEnd = enterEnd + spinMs

    if (elapsedMs <= 0) {
        return MorphFrame(
            stage = MorphStage.Rest,
            path = MorphPath.One,
            tail = 0f,
            head = MorphGeometry.CHECK_RATIO_ONE,
        )
    }

    if (elapsedMs < enterEnd) {
        val u = easeToLinear(elapsedMs.toFloat() / enterEnd)
        val from = MorphGeometry.CHECK_RATIO_ONE
        return MorphFrame(
            stage = MorphStage.Enter,
            path = MorphPath.One,
            tail = from * u,
            head = from + (1f - from) * u,
        )
    }

    if (elapsedMs < spinEnd) {
        val p = (elapsedMs - enterEnd).toFloat() / spinMs
        return MorphFrame(
            stage = MorphStage.Spin,
            path = MorphPath.One,
            tail = MorphGeometry.CHECK_RATIO_ONE,
            head = 1f,
            rotationDeg = -(MorphGeometry.SPIN_BASE_DEG + 360f * turns) * p,
        )
    }

    val u = (elapsedMs - spinEnd).toFloat() / MorphTiming.EXIT_MS
    val tailEnd = MorphGeometry.CIRCLE_RATIO_TWO + MorphGeometry.PAD_RATIO_TWO
    val tailStart = MorphGeometry.CIRCLE_RATIO_TWO - MorphGeometry.ARC_RATIO_TWO

    if (u >= 1f) {
        return MorphFrame(
            stage = MorphStage.Rest,
            path = MorphPath.Two,
            tail = tailEnd,
            head = 1f,
        )
    }

    // 头尾各自的位移曲线。两者都从衔接速度起步，所以换路径时不掉速。
    val uh: Float
    val ut: Float
    when (curve) {
        CheckCurve.Snap -> {
            uh = snapHead(u)
            ut = snapTail(u)
        }
        CheckCurve.Spring -> {
            uh = springHead(u)
            ut = springTail(u)
        }
    }

    return MorphFrame(
        stage = MorphStage.Exit,
        path = MorphPath.Two,
        tail = tailStart + (tailEnd - tailStart) * ut,
        head = MorphGeometry.CIRCLE_RATIO_TWO +
            (1f - MorphGeometry.CIRCLE_RATIO_TWO) * uh,
        // Exit 用 PATH_TWO，它的几何本身就是"从 L 起"，已经转到位，不再额外旋转。
        rotationDeg = 0f,
    )
}
