package io.github.hexgmskr.noteone

import io.github.hexgmskr.noteone.ui.common.CheckCurve
import io.github.hexgmskr.noteone.ui.common.MorphGeometry
import io.github.hexgmskr.noteone.ui.common.MorphPath
import io.github.hexgmskr.noteone.ui.common.MorphSpring
import io.github.hexgmskr.noteone.ui.common.MorphStage
import io.github.hexgmskr.noteone.ui.common.MorphTiming
import io.github.hexgmskr.noteone.ui.common.morphFrameAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「对号 ⇄ 加载圈」相位函数的不变量。
 *
 * 这几条挡的是"能把线画出来、但接点不对"的一类问题：首尾形状、窗口不退化成
 * 负长度、阶段边界连续。它们全是纯函数断言，不需要设备。
 */
class MorphPhaseTest {

    private val eps = 1e-3f

    @Test
    fun restFrameIsTheWholeCheck() {
        val f = morphFrameAt(0, turns = 1)
        assertEquals(MorphStage.Rest, f.stage)
        assertEquals(MorphPath.One, f.path)
        assertEquals(0f, f.tail, eps)
        assertEquals(MorphGeometry.CHECK_RATIO_ONE, f.head, eps)
    }

    @Test
    fun enterEndsAtTheFullArc() {
        val f = morphFrameAt(MorphTiming.ENTER_MS - 1, turns = 1)
        assertEquals(MorphStage.Enter, f.stage)
        // 尾巴走到对号末端（P3），头走到弧的末端（整段 252°）。
        assertEquals(MorphGeometry.CHECK_RATIO_ONE, f.tail, 2e-2f)
        assertEquals(1f, f.head, 2e-2f)
    }

    @Test
    fun spinKeepsWindowAndOnlyRotates() {
        val enterEnd = MorphTiming.ENTER_MS
        val spinMs = ((MorphTiming.SPIN_BASE_TURNS + 1) * MorphTiming.TURN_MS).toInt()
        val a = morphFrameAt(enterEnd + spinMs / 4, turns = 1)
        val b = morphFrameAt(enterEnd + spinMs / 2, turns = 1)

        assertEquals(MorphStage.Spin, a.stage)
        assertEquals(MorphGeometry.CHECK_RATIO_ONE, a.tail, eps)
        assertEquals(1f, a.head, eps)
        assertEquals(a.tail, b.tail, eps)
        assertEquals(a.head, b.head, eps)
        // 逆时针 = 角度递减
        assertTrue("旋转应持续为负且越转越多", b.rotationDeg < a.rotationDeg && a.rotationDeg < 0f)
    }

    @Test
    fun spinCoversBaseTurnsPlusFullTurns() {
        val spinEnd = MorphTiming.ENTER_MS +
            ((MorphTiming.SPIN_BASE_TURNS + 2) * MorphTiming.TURN_MS).toInt()
        val f = morphFrameAt(spinEnd - 1, turns = 2)
        // 转满之后应该正好停在 L：基础角 + 2 整圈
        assertEquals(
            -(MorphGeometry.SPIN_BASE_DEG + 720f),
            f.rotationDeg,
            6f,
        )
    }

    @Test
    fun exitEndsWithExactlyTheCheck() {
        val total = MorphTiming.totalMs(turns = 1)
        val f = morphFrameAt(total, turns = 1)
        assertEquals(MorphStage.Rest, f.stage)
        assertEquals(MorphPath.Two, f.path)
        assertEquals(1f, f.head, eps)
        // 窗口长度必须等于对号在路径二里的占比
        val window = f.head - f.tail
        assertEquals(MorphGeometry.CHECK_LEN / MorphGeometry.PATH_TWO_LEN, window, eps)
        assertEquals(0f, f.rotationDeg, eps)
    }

    @Test
    fun windowNeverInvertsAndStaysInsideUnitRange() {
        val total = MorphTiming.totalMs(turns = 1)
        for (curve in CheckCurve.entries) {
            // 弹簧版的 head 会越过 1（P3 延长段），上限按过冲量放。
            val headMax = if (curve == CheckCurve.Spring) 1.06f else 1f + eps
            var t = 0
            while (t <= total) {
                val f = morphFrameAt(t, turns = 1, curve = curve)
                assertTrue("$curve t=$t tail=${f.tail} head=${f.head}", f.tail <= f.head + eps)
                assertTrue("$curve t=$t tail 越界", f.tail >= -eps)
                assertTrue("$curve t=$t head 越界", f.head <= headMax)
                t += 5
            }
        }
    }

    @Test
    fun stageBoundariesAreContinuous() {
        val enterEnd = MorphTiming.ENTER_MS
        val before = morphFrameAt(enterEnd - 1, turns = 1)
        val after = morphFrameAt(enterEnd, turns = 1)
        assertEquals(before.tail, after.tail, 2e-2f)
        assertEquals(before.head, after.head, 2e-2f)

        val spinEnd = enterEnd +
            ((MorphTiming.SPIN_BASE_TURNS + 1) * MorphTiming.TURN_MS).toInt()
        val spinLast = morphFrameAt(spinEnd - 1, turns = 1)
        val exitFirst = morphFrameAt(spinEnd, turns = 1)
        // 换路径时**可见弧的绝对长度**必须一致（都是 0.7 圈），
        // 否则会看到线突然变长或变短。两条路径总长不同，所以比的是长度而不是比例。
        val spinArc = (spinLast.head - spinLast.tail) * MorphGeometry.PATH_ONE_LEN
        val exitArc = (exitFirst.head - exitFirst.tail) * MorphGeometry.PATH_TWO_LEN
        assertEquals(MorphGeometry.CIRCLE_LEN * 0.7f, spinArc, 1e-2f)
        assertEquals(spinArc, exitArc, 1e-2f)
    }

    @Test
    fun moreTurnsOnlyAddsRotationNotDurationOfOtherStages() {
        val one = MorphTiming.totalMs(1)
        val two = MorphTiming.totalMs(2)
        assertEquals(MorphTiming.TURN_MS.toFloat(), (two - one).toFloat(), 2f)
    }

    // ---- 弹簧版专属：两端同速到点、有界过冲、末帧精确归位 ----

    private fun spinEndOf(turns: Int): Int =
        MorphTiming.ENTER_MS + ((MorphTiming.SPIN_BASE_TURNS + turns) * MorphTiming.TURN_MS).toInt()

    @Test
    fun springBothEndsArriveAtTheSameMoment() {
        val arriveMs = spinEndOf(1) + (MorphSpring.ARRIVE_U * MorphTiming.EXIT_MS).toInt()
        val f = morphFrameAt(arriveMs, turns = 1, curve = CheckCurve.Spring)

        assertEquals(MorphStage.Exit, f.stage)
        assertEquals("头必须正好走到 P3", 1f, f.head, 2e-3f)
        assertEquals(
            "尾必须正好走到 P1",
            MorphGeometry.CIRCLE_RATIO_TWO + MorphGeometry.PAD_RATIO_TWO,
            f.tail,
            2e-3f,
        )
    }

    @Test
    fun springOvershootsWithinABound() {
        val start = spinEndOf(1)
        var peak = 0f
        for (t in start until start + MorphTiming.EXIT_MS) {
            val f = morphFrameAt(t, turns = 1, curve = CheckCurve.Spring)
            if (f.head > peak) peak = f.head
        }
        val overshootPath = peak - 1f
        // 换算成图标上的实际距离：路径比例 × 路径二总长 × (22dp / 归一化单位)
        val overshootDp = overshootPath * MorphGeometry.PATH_TWO_LEN * 19.36f
        assertTrue("弹簧版必须有过冲，实际 $overshootDp dp", overshootDp > 0f)
        // demo 验收值是 1.23dp（22dp 图标），给 ±0.25dp 余量。
        assertEquals("过冲量应与 demo 一致", 1.23f, overshootDp, 0.25f)
    }

    @Test
    fun springLandsExactlyOnTargetAtTheEnd() {
        val total = MorphTiming.totalMs(turns = 1)
        val f = morphFrameAt(total, turns = 1, curve = CheckCurve.Spring)
        assertEquals(MorphStage.Rest, f.stage)
        assertEquals(1f, f.head, 1e-6f)
        assertEquals(
            MorphGeometry.CIRCLE_RATIO_TWO + MorphGeometry.PAD_RATIO_TWO,
            f.tail,
            1e-6f,
        )
    }

    @Test
    fun snapHasNoOvershoot() {
        val start = spinEndOf(1)
        var peak = 0f
        for (t in start until start + MorphTiming.EXIT_MS) {
            val f = morphFrameAt(t, turns = 1, curve = CheckCurve.Snap)
            if (f.head > peak) peak = f.head
        }
        assertEquals("锐停版不应该越过 P3", 1f, peak, 1e-4f)
    }
}
