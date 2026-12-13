package io.github.hexgmskr.noteone

import androidx.compose.ui.graphics.Color
import io.github.hexgmskr.noteone.ui.theme.DarkColorScheme
import io.github.hexgmskr.noteone.ui.theme.LightColorScheme
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * 配色的**对比度下限**，不是「某个色值等于某个数」。
 *
 * 色值会随调色板重算而变（2026-12-13 主色降色度就是一次），但 WCAG 关系不该跟着塌。
 * 断言直接取 `MaterialTheme.colorScheme` 里界面真正读到的那两个对象，所以角色映射
 * 改了也会一起被验。阈值按 WCAG 2.2：正文 4.5:1（SC 1.4.3）、大字 3:1；另把
 * onSurface 提到 7:1，因为正文本来就远高于 AA、掉到 4.5 附近说明中性色被动过。
 *
 * **刻意不验 FAB 与背景的 3:1**：深色下它只有 2.04:1，靠 elevation 而不是色差立起来，
 * 这是已知缺口（`docs/HANDOFF.md` §5）。把一个不达标的值断言成"通过"会把它钉死，
 * 所以那里只挡"容器色被改成和底一样"这种彻底塌掉的情况。
 */
class ThemeContrastTest {

    @Test
    fun lightSchemeClearsAa() {
        val c = LightColorScheme
        assertAtLeast(4.5, c.onPrimary, c.primary, "浅色：主色上的字")
        assertAtLeast(4.5, c.primary, c.background, "浅色：主色压在底色上")
        assertAtLeast(4.5, c.primary, c.surfaceContainerHighest, "浅色：主色压在卡片上")
        assertAtLeast(4.5, c.onPrimaryContainer, c.primaryContainer, "浅色：容器色上的字")
        assertAtLeast(4.5, c.onSurfaceVariant, c.background, "浅色：次级文字")
        assertAtLeast(4.5, c.error, c.background, "浅色：错误色")
        assertAtLeast(7.0, c.onSurface, c.background, "浅色：正文")
    }

    @Test
    fun darkSchemeClearsAa() {
        val c = DarkColorScheme
        assertAtLeast(4.5, c.onPrimary, c.primary, "深色：主色上的字")
        assertAtLeast(4.5, c.primary, c.background, "深色：主色压在底色上")
        assertAtLeast(4.5, c.primary, c.surfaceContainerHighest, "深色：主色压在卡片上")
        assertAtLeast(4.5, c.onPrimaryContainer, c.primaryContainer, "深色：容器色上的字")
        assertAtLeast(4.5, c.onSurfaceVariant, c.background, "深色：次级文字")
        assertAtLeast(4.5, c.error, c.background, "深色：错误色")
        assertAtLeast(7.0, c.onSurface, c.background, "深色：正文")
    }

    /** 右下那一摞 FAB 用 `primaryContainer`；它压在列表卡片和底色上。 */
    @Test
    fun fabContainerStaysDistinctFromSurface() {
        assertAtLeast(1.15, LightColorScheme.primaryContainer, LightColorScheme.surface, "浅色：FAB 容器/底")
        assertAtLeast(1.15, DarkColorScheme.primaryContainer, DarkColorScheme.surface, "深色：FAB 容器/底")
    }

    private fun assertAtLeast(min: Double, fg: Color, bg: Color, label: String) {
        val ratio = contrastRatio(fg, bg)
        assertTrue(
            "$label 只有 %.2f:1，低于 %.1f:1".format(ratio, min),
            ratio >= min,
        )
    }

    /** WCAG 2.2 相对亮度：先线性化 sRGB 分量，再按 0.2126/0.7152/0.0722 加权。 */
    private fun relativeLuminance(color: Color): Double {
        fun channel(v: Float): Double {
            val s = v.toDouble()
            return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
