package io.github.hexgmskr.noteone

import io.github.hexgmskr.noteone.ui.common.MorphGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/**
 * 几何的**约束**自洽性。
 *
 * `MorphGeometry` 里除设计参数外全部是算出来的（见那边的注释）。这组测试
 * 断言的不是「某个常量等于某个数」，而是「关系必须成立」——所以改 P1/P2/P3
 * 的坐标时，只要约束没被破坏，测试就不用改。
 *
 * 最后一条是回归基准：派生量必须和 2026-12-08 定稿的那套值一致，用来挡
 * 「公式写错但约束仍然自洽」的情况（比如半径用了 |C−P2| 而不是 |C−P3|）。
 */
class MorphGeometryTest {

    private val eps = 1e-4f

    @Test
    fun p3AndLBothLieOnTheCircle() {
        assertEquals(
            "P3 必须在圆上（半径定义为 |C−P3|）",
            MorphGeometry.RADIUS,
            hypot(MorphGeometry.P3X - MorphGeometry.CX, MorphGeometry.P3Y - MorphGeometry.CY),
            eps,
        )
        assertEquals(
            "L 必须在圆上",
            MorphGeometry.RADIUS,
            hypot(MorphGeometry.LX - MorphGeometry.CX, MorphGeometry.LY - MorphGeometry.CY),
            eps,
        )
    }

    @Test
    fun p1AndP2LieInsideTheCircle() {
        assertTrue(
            hypot(MorphGeometry.P1X - MorphGeometry.CX, MorphGeometry.P1Y - MorphGeometry.CY)
                < MorphGeometry.RADIUS,
        )
        assertTrue(
            hypot(MorphGeometry.P2X - MorphGeometry.CX, MorphGeometry.P2Y - MorphGeometry.CY)
                < MorphGeometry.RADIUS,
        )
    }

    @Test
    fun lIsOnTheExtensionOfP2P1BeyondP1() {
        val dx = MorphGeometry.P1X - MorphGeometry.P2X
        val dy = MorphGeometry.P1Y - MorphGeometry.P2Y
        val cross = dx * (MorphGeometry.LY - MorphGeometry.P1Y) -
            dy * (MorphGeometry.LX - MorphGeometry.P1X)
        assertEquals("L 必须与 P2→P1 共线", 0f, cross, 1e-5f)

        val along = (MorphGeometry.LX - MorphGeometry.P1X) * dx +
            (MorphGeometry.LY - MorphGeometry.P1Y) * dy
        assertTrue("L 必须落在 P1 之外（沿 P2→P1 方向继续）", along > 0f)
    }

    @Test
    fun segmentLengthsAddUpToPathTotals() {
        assertEquals(
            MorphGeometry.PATH_ONE_LEN,
            MorphGeometry.CHECK_LEN + MorphGeometry.ARC_FRACTION * MorphGeometry.CIRCLE_LEN,
            eps,
        )
        assertEquals(
            MorphGeometry.PATH_TWO_LEN,
            MorphGeometry.CIRCLE_LEN + MorphGeometry.PAD_LEN + MorphGeometry.CHECK_LEN,
            eps,
        )
        assertEquals(
            MorphGeometry.PAD_LEN,
            hypot(MorphGeometry.LX - MorphGeometry.P1X, MorphGeometry.LY - MorphGeometry.P1Y),
            eps,
        )
    }

    @Test
    fun ratiosAreConsistentWithLengths() {
        assertEquals(
            MorphGeometry.CHECK_RATIO_ONE,
            MorphGeometry.CHECK_LEN / MorphGeometry.PATH_ONE_LEN,
            eps,
        )
        assertEquals(
            MorphGeometry.CIRCLE_RATIO_TWO,
            MorphGeometry.CIRCLE_LEN / MorphGeometry.PATH_TWO_LEN,
            eps,
        )
        assertEquals(
            MorphGeometry.CIRCLE_RATIO_TWO + MorphGeometry.PAD_RATIO_TWO,
            MorphGeometry.PATH_TWO_LEN.let { (MorphGeometry.CIRCLE_LEN + MorphGeometry.PAD_LEN) / it },
            eps,
        )
    }

    /** 延长点必须沿 P2→P3 方向、距 P3 正好 EXT_U，且不影响任何比例。 */
    @Test
    fun extensionPointSitsBeyondP3WithoutAffectingRatios() {
        val dx = MorphGeometry.P3X - MorphGeometry.P2X
        val dy = MorphGeometry.P3Y - MorphGeometry.P2Y
        val len = hypot(dx, dy)

        assertEquals(
            MorphGeometry.EXT_U,
            hypot(MorphGeometry.P3EX - MorphGeometry.P3X, MorphGeometry.P3EY - MorphGeometry.P3Y),
            1e-5f,
        )
        // 共线：叉积为 0
        val cross = dx * (MorphGeometry.P3EY - MorphGeometry.P3Y) -
            dy * (MorphGeometry.P3EX - MorphGeometry.P3X)
        assertEquals(0f, cross, 1e-5f)

        // 延长段不计入刻度：两个行程都不含它。
        assertEquals(
            "头部行程不能含延长段",
            MorphGeometry.PATH_TWO_LEN * (1f - MorphGeometry.CIRCLE_RATIO_TWO),
            MorphGeometry.D_HEAD_U,
            1e-4f,
        )
        assertEquals(1.2557f, MorphGeometry.D_HEAD_U, 1e-2f)
        assertEquals(2.2027f, MorphGeometry.D_TAIL_U, 1e-2f)
        assertEquals(0.16f, MorphGeometry.EXT_U, 0f)
        assertEquals(len, hypot(dx, dy), 0f)
    }

    /** 回归基准：派生量必须与 2026-12-08 定稿值一致。
     *
     * 容差取 1e-2 而不是 1e-3：定稿的角值是两位小数（如 ANGLE_P3 = −38.09），
     * 而 atan2 算出来是 −38.0888，四舍五入本身就有 5e-3 的误差。这个量级的
     * 差异换算到弧长是 1e-5 归一化单位，画不出来。
     */
    @Test
    fun derivedValuesMatchTheApprovedGeometry() {
        val expected = mapOf(
            "CX" to 0.51f, "CY" to 0.51f, "RADIUS" to 0.4701f,
            "ANGLE_P3" to -38.09f, "LX" to 0.0445f, "LY" to 0.4445f, "ANGLE_L" to -171.99f,
            "CHECK_LEN" to 1.1206f, "CIRCLE_LEN" to 2.9538f, "PAD_LEN" to 0.1351f,
            "PATH_ONE_LEN" to 3.1883f, "PATH_TWO_LEN" to 4.2094f,
            "CHECK_RATIO_ONE" to 0.3515f, "CIRCLE_RATIO_TWO" to 0.7017f,
            "PAD_RATIO_TWO" to 0.0321f, "ARC_RATIO_TWO" to 0.4912f,
            "SPIN_BASE_DEG" to 241.9f,
        )
        val actual = mapOf(
            "CX" to MorphGeometry.CX, "CY" to MorphGeometry.CY, "RADIUS" to MorphGeometry.RADIUS,
            "ANGLE_P3" to MorphGeometry.ANGLE_P3, "LX" to MorphGeometry.LX, "LY" to MorphGeometry.LY,
            "ANGLE_L" to MorphGeometry.ANGLE_L,
            "CHECK_LEN" to MorphGeometry.CHECK_LEN, "CIRCLE_LEN" to MorphGeometry.CIRCLE_LEN,
            "PAD_LEN" to MorphGeometry.PAD_LEN,
            "PATH_ONE_LEN" to MorphGeometry.PATH_ONE_LEN,
            "PATH_TWO_LEN" to MorphGeometry.PATH_TWO_LEN,
            "CHECK_RATIO_ONE" to MorphGeometry.CHECK_RATIO_ONE,
            "CIRCLE_RATIO_TWO" to MorphGeometry.CIRCLE_RATIO_TWO,
            "PAD_RATIO_TWO" to MorphGeometry.PAD_RATIO_TWO,
            "ARC_RATIO_TWO" to MorphGeometry.ARC_RATIO_TWO,
            "SPIN_BASE_DEG" to MorphGeometry.SPIN_BASE_DEG,
        )
        expected.forEach { (name, want) ->
            assertEquals("$name 与定稿值不一致", want, actual.getValue(name), 1e-2f)
        }
    }
}
