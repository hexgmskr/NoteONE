package io.github.hexgmskr.noteone

import io.github.hexgmskr.noteone.ui.nav.BackMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 返回手势数值映射的断言。
 *
 * 这些常数将来会按手感调，调完必须仍然是「端点对齐 + 单调」，
 * 否则动画会出现"松手前差一截"或"手指往前页面往后"这种说不清的问题。
 */
class BackMotionTest {

    private val eps = 1e-6f

    @Test
    fun `zero progress stays zero`() {
        assertEquals(0f, BackMotion.progressAfterDeadZone(0f), eps)
    }

    @Test
    fun `progress inside dead zone is swallowed`() {
        assertEquals(0f, BackMotion.progressAfterDeadZone(0.005f), eps)
        assertEquals(0f, BackMotion.progressAfterDeadZone(BackMotion.DEAD_ZONE), eps)
    }

    @Test
    fun `progress right after dead zone starts from zero`() {
        val p = BackMotion.progressAfterDeadZone(BackMotion.DEAD_ZONE + 0.001f)
        assertTrue("刚出死区必须是极小值，不能跳一下", p in 0f..0.01f)
    }

    @Test
    fun `full progress stays full`() {
        assertEquals("推满必须正好到位，否则松手前差一截", 1f, BackMotion.progressAfterDeadZone(1f), eps)
    }

    @Test
    fun `dead zone is a rescale not a clamp`() {
        // 重标定：0.5 映射到 (0.5-0.015)/0.985，而不是原样 0.5
        val expected = (0.5f - BackMotion.DEAD_ZONE) / (1f - BackMotion.DEAD_ZONE)
        assertEquals(expected, BackMotion.progressAfterDeadZone(0.5f), eps)
    }

    @Test
    fun `mapping is monotonic`() {
        var previous = -1f
        var raw = 0f
        while (raw <= 1f) {
            val mapped = BackMotion.progressAfterDeadZone(raw)
            assertTrue("进度 $raw 处出现回退", mapped >= previous)
            previous = mapped
            raw += 0.01f
        }
    }

    @Test
    fun `out of range input is clamped`() {
        assertEquals(1f, BackMotion.progressAfterDeadZone(1.2f), eps)
        assertEquals(0f, BackMotion.progressAfterDeadZone(-0.3f), eps)
    }

    // ---- cubic-bezier(0, 0, 0, 1)：Telegram 的 StandardDecelerate ----

    @Test
    fun `decelerate endpoints match`() {
        assertEquals(0f, BackMotion.standardDecelerate(0f), eps)
        assertEquals(1f, BackMotion.standardDecelerate(1f), eps)
    }

    @Test
    fun `decelerate is fast at the start`() {
        // 曲线陡是 Telegram "跟手"的真正来源：一半进度已完成约 89%
        assertEquals(0.889f, BackMotion.standardDecelerate(0.5f), 0.002f)
        assertTrue("必须是减速曲线：任意进度都跑在直线前面",
            BackMotion.standardDecelerate(0.25f) > 0.25f)
    }

    @Test
    fun `decelerate is monotonic`() {
        var previous = -1f
        var t = 0f
        while (t <= 1f) {
            val y = BackMotion.standardDecelerate(t)
            assertTrue("进度 $t 处出现回退", y >= previous)
            previous = y
            t += 0.01f
        }
    }

    @Test
    fun `decelerate clamps out of range`() {
        assertEquals(0f, BackMotion.standardDecelerate(-0.5f), eps)
        assertEquals(1f, BackMotion.standardDecelerate(1.5f), eps)
    }
}
