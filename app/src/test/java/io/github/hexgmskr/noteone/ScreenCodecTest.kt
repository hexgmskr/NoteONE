package io.github.hexgmskr.noteone

import io.github.hexgmskr.noteone.ui.nav.Screen
import io.github.hexgmskr.noteone.ui.nav.ScreenCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 返回栈编解码。
 *
 * 这些用例存在的理由：恢复失败只会表现为「旋转后回到列表」，
 * 真机上看起来像功能没做，日志里也没有痕迹。必须用测试把格式钉住。
 */
class ScreenCodecTest {

    @Test
    fun allScreensRoundTrip() {
        val screens = listOf(
            Screen.List,
            Screen.TagOrder,
            Screen.RecoveryKey,
            Screen.Export,
            Screen.Edit(),
            Screen.Edit(itemId = 42L),
            Screen.Detail(itemId = 7L),
        )
        screens.forEach { screen ->
            val encoded = ScreenCodec.encode(screen)
            assertEquals("往返后应等于原值：$encoded", screen, ScreenCodec.decode(encoded))
        }
    }

    @Test
    fun editWithoutIdStaysDistinctFromEditWithId() {
        assertEquals("edit", ScreenCodec.encode(Screen.Edit()))
        assertEquals("edit:42", ScreenCodec.encode(Screen.Edit(42L)))
        assertEquals(Screen.Edit(), ScreenCodec.decode("edit"))
        assertEquals(Screen.Edit(42L), ScreenCodec.decode("edit:42"))
    }

    @Test
    fun unknownTokenDecodesToNull() {
        assertNull(ScreenCodec.decode(""))
        assertNull(ScreenCodec.decode("unknown"))
        assertNull(ScreenCodec.decode("list:extra"))
        assertNull(ScreenCodec.decode("tagorder:1"))
        // Bundle 取出的列表是平台类型，可能含 null 元素
        assertNull(ScreenCodec.decode(null))
    }

    @Test
    fun detailRequiresNumericId() {
        assertNull("缺 id", ScreenCodec.decode("detail"))
        assertNull("非数字", ScreenCodec.decode("detail:abc"))
        assertNull("空 id", ScreenCodec.decode("detail:"))
        assertEquals(Screen.Detail(3L), ScreenCodec.decode("detail:3"))
    }

    @Test
    fun stackKeepsOrder() {
        val stack = listOf(Screen.List, Screen.Detail(1L), Screen.Edit(1L))
        val decoded = ScreenCodec.decodeStack(ScreenCodec.encodeStack(stack))
        assertEquals(stack, decoded)
    }

    @Test
    fun dirtyEntryIsDroppedWithoutBreakingTheRest() {
        val raw = arrayListOf("list", "garbage", "detail:5")
        assertEquals(
            listOf(Screen.List, Screen.Detail(5L)),
            ScreenCodec.decodeStack(raw),
        )
    }

    @Test
    fun nullStackDecodesToEmpty() {
        assertEquals(emptyList<Screen>(), ScreenCodec.decodeStack(null))
    }
}
