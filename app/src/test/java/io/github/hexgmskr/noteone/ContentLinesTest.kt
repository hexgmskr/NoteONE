package io.github.hexgmskr.noteone

import io.github.hexgmskr.noteone.ui.edit.contentLinesForTagArea
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 内容框行数判定（[contentLinesForTagArea]）。
 *
 * 这条规则决定"标签多时把竖向空间让给标签、标签少时内容框占住视野"。它上线后
 * 只有一条通路被真机看过（使用者的标签一直很多，走的是矮框那一支），"标签少 →
 * 4 行"从来没被验证过——边界放在这里，界面那边只负责把像素喂进来。
 *
 * 阈值本身（128dp）不进这里：它是 dp，界面层换成 px 再传，单测只管逻辑。
 */
class ContentLinesTest {

    @Test
    fun `标签区低于阈值时用高框`() {
        assertEquals("标签少 → 4 行", 4, contentLinesForTagArea(tagAreaHeightPx = 100, thresholdPx = 200))
    }

    @Test
    fun `标签区恰好等于阈值时仍用高框`() {
        // 判定写的是"严格大于"。等于阈值算"没超过"——这里锁住这一档，
        // 将来若有人改成 >=，"刚好卡线"的用户会静默换一种形态，没有测试就发现不了。
        assertEquals("等于阈值 → 4 行", 4, contentLinesForTagArea(tagAreaHeightPx = 200, thresholdPx = 200))
    }

    @Test
    fun `标签区刚过阈值就用矮框`() {
        assertEquals("超 1px → 2 行", 2, contentLinesForTagArea(tagAreaHeightPx = 201, thresholdPx = 200))
    }

    @Test
    fun `高度为零时不会误判成矮框`() {
        // 首帧标签还没载入时量到的高度是 0。调用方虽然有 existingTagsLoaded 挡着，
        // 函数本身也不该把"0 像素"解释成"标签很多"——否则标志一漏就是满屏矮框。
        assertEquals("高度 0 → 4 行", 4, contentLinesForTagArea(tagAreaHeightPx = 0, thresholdPx = 200))
    }
}
