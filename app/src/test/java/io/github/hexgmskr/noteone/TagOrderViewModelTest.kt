package io.github.hexgmskr.noteone

import io.github.hexgmskr.noteone.data.entity.Tag
import io.github.hexgmskr.noteone.data.tag.TagRepository
import io.github.hexgmskr.noteone.ui.tagorder.TagOrderViewModel
import io.github.hexgmskr.noteone.ui.tagorder.TagOrdering
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 标签管理页（改名/合并）的 JVM 单测，2026-10-03。
 *
 * 未知数是**编排**：候选只列同维度的、合并要二次确认、改名/合并后
 * ① 当前视图要刷新、② 展示顺序偏好要跟着迁移（改名的位置保住、
 * 合并的来源条目去掉）。写语义本身由 [TagManagementTest] 覆盖。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TagOrderViewModelTest {

    private lateinit var tagDao: FakeTagDao
    private lateinit var itemTagDao: FakeItemTagDao
    private lateinit var repo: TagRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        tagDao = FakeTagDao()
        itemTagDao = FakeItemTagDao()
        repo = TagRepository(tagDao, itemTagDao)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** 展示顺序偏好：内存版（真实现见 TagOrderStore）。 */
    private val orderSource = InMemoryTagOrder()

    private fun viewModel() = TagOrderViewModel(tagDao, repo, orderSource)

    /** 直接往假表里摆标签（id 自定，顺序测试要用）。 */
    private fun seedTag(id: Long, namespace: String, value: String) {
        tagDao.inserted += Tag(
            id = id,
            namespace = namespace,
            value = value,
            normalizedValue = value.lowercase(),
        )
    }

    // ---- 候选 ----

    @Test
    fun `startManaging prefills the name and lists same-namespace siblings only`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        seedTag(3, "手法", "延时摄影")
        val vm = viewModel()

        vm.startManaging(vm.findTag("主题", "萌宠")!!)

        assertEquals("萌宠", vm.uiState.value.renameInput)
        assertEquals(
            "候选只该有同维度的其他标签",
            listOf("宠物"),
            vm.uiState.value.mergeCandidates.map { it.value },
        )
    }

    // ---- 落库时机：边改边存（2026-10-03 用户反馈后定的语义）----

    @Test
    fun `moving a namespace persists immediately`() {
        // 用户实际踩到的坑：调完维度顺序、侧滑返回——顺序没变。
        // 原因是只有点「完成」才落库。现在每次移动就写。
        seedTag(1, "主题", "萌宠")
        seedTag(2, "手法", "延时摄影")
        val vm = viewModel()
        val before = vm.uiState.value.namespaces
        assertEquals("默认按 Unicode 排：主题 在 手法 前", listOf("主题", "手法"), before)

        vm.moveNamespace(1, 0)

        assertEquals(
            "移动后应立刻写进顺序偏好，不等完成",
            listOf("手法", "主题"),
            orderSource.ordering.namespaceOrder,
        )
    }

    @Test
    fun `moving a value persists immediately`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        val vm = viewModel()
        vm.editValuesOf("主题")

        assertEquals("默认按 Unicode：宠物 在 萌宠 前", listOf("宠物", "萌宠"), vm.uiState.value.values)
        vm.moveValue(1, 0)

        assertEquals(
            "值这一层同样随改随存",
            listOf("萌宠", "宠物"),
            orderSource.ordering.valueOrder["主题"],
        )
    }

    // ---- 2026-12-13 晚：拖拽跨多行时的位移语义 ----

    @Test
    fun `dragging a namespace across several rows shifts the ones in between`() {
        // 真机反馈：把第 1 个维度拖到第 5 位，中间四个维度一个没动，
        // 第 5 个反倒占了他的原位。原因是这里做的是「交换」而不是「移动」。
        seedTag(1, "a", "x")
        seedTag(2, "b", "x")
        seedTag(3, "c", "x")
        seedTag(4, "d", "x")
        val vm = viewModel()
        assertEquals(listOf("a", "b", "c", "d"), vm.uiState.value.namespaces)

        vm.moveNamespace(0, 3)

        assertEquals(
            "被拖的项插到最后，中间三项各前进一格（不是首尾互换）",
            listOf("b", "c", "d", "a"),
            vm.uiState.value.namespaces,
        )
        assertEquals(
            "落库的也必须是移动后的序列",
            listOf("b", "c", "d", "a"),
            orderSource.ordering.namespaceOrder,
        )
    }

    @Test
    fun `dragging a value upward across several rows shifts the ones in between`() {
        seedTag(1, "n", "a")
        seedTag(2, "n", "b")
        seedTag(3, "n", "c")
        seedTag(4, "n", "d")
        val vm = viewModel()
        vm.editValuesOf("n")
        assertEquals(listOf("a", "b", "c", "d"), vm.uiState.value.values)

        vm.moveValue(3, 1)

        assertEquals(
            "往上拖同理：插到目标位，中间两项各退一格",
            listOf("a", "d", "b", "c"),
            vm.uiState.value.values,
        )
        assertEquals(listOf("a", "d", "b", "c"), orderSource.ordering.valueOrder["n"])
    }

    @Test
    fun `moving an item onto itself changes nothing`() {
        seedTag(1, "a", "x")
        seedTag(2, "b", "x")
        val vm = viewModel()
        val before = vm.uiState.value.namespaces

        vm.moveNamespace(1, 1)

        assertEquals(before, vm.uiState.value.namespaces)
    }

    // ---- 2026-12-13：顺序「调了不生效」的两个回归用例 ----
    //
    // 值列表里显示的是 `Tag.value`（保留原始大小写），而 `valueOrder` 的 key 按
    // 约定是 `normalizedValue`（见 TagOrdering 的 KDoc 与 TagOrderingTest）。
    // 早先把展示值直接塞进 valueOrder，凡 value ≠ normalizedValue 的标签
    // （MV / OLED / Vlog 这类）下次读顺序时 rank 查不到，位置就丢。

    @Test
    fun `value order is stored under normalized keys, not display values`() {
        seedTag(1, "格式", "abc")
        seedTag(2, "格式", "MV")
        val vm = viewModel()
        vm.editValuesOf("格式")
        assertEquals("默认按归一化值排：abc 在 mv 前", listOf("abc", "MV"), vm.uiState.value.values)

        vm.moveValue(1, 0)

        assertEquals(
            "valueOrder 的 key 必须与库里的 normalizedValue 对齐，否则下次读不回来",
            listOf("mv", "abc"),
            orderSource.ordering.valueOrder["格式"],
        )
    }

    @Test
    fun `reordered values stay in place when the screen is reopened`() {
        seedTag(1, "格式", "abc")
        seedTag(2, "格式", "MV")
        val first = viewModel()
        first.editValuesOf("格式")
        first.moveValue(1, 0)
        first.doneEditingValues()

        // 模拟退出再进：新 VM 从同一份顺序偏好重建视图
        val second = viewModel()
        second.editValuesOf("格式")

        assertEquals(
            "重开这一层必须还是用户调过的顺序（旧写法会退回 abc 在前）",
            listOf("MV", "abc"),
            second.uiState.value.values,
        )
    }

    @Test
    fun `reorder survives a rename that reloads the view`() {
        // 旧写法里 reload() 会用库里的顺序重建视图，把还没落库的重排冲掉
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        seedTag(3, "手法", "延时摄影")
        val vm = viewModel()
        vm.moveNamespace(1, 0)   // 手法 提到最前

        vm.startManaging(vm.findTag("主题", "萌宠")!!)
        vm.onRenameInputChange("毛球")
        vm.submitRename()

        assertEquals(
            "重排之后改名，重排不能丢",
            listOf("手法", "主题"),
            orderSource.ordering.namespaceOrder,
        )
        assertEquals(
            "改名只动它自己那条，别的不受影响",
            listOf("手法", "主题"),
            vm.uiState.value.namespaces,
        )
    }

    // ---- 改名 ----

    @Test
    fun `rename updates the tag and keeps its custom order position`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        orderSource.ordering = TagOrdering(valueOrder = mapOf("主题" to listOf("宠物", "萌宠")))
        val vm = viewModel()

        vm.startManaging(vm.findTag("主题", "萌宠")!!)
        vm.onRenameInputChange("毛球")
        vm.submitRename()

        assertTrue("标签表应有新值", tagDao.inserted.any { it.value == "毛球" })
        assertEquals(
            "改名后顺序偏好的位置要保住",
            listOf("宠物", "毛球"),
            orderSource.ordering.valueOrder["主题"],
        )
        assertNotNull(vm.uiState.value.notice)
        assertNull("对话框应关掉", vm.uiState.value.managing)
    }

    @Test
    fun `rename to a taken name keeps the dialog open with an error`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        val vm = viewModel()

        vm.startManaging(vm.findTag("主题", "萌宠")!!)
        vm.onRenameInputChange("宠物")
        vm.submitRename()

        assertNotNull("撞名要报错", vm.uiState.value.error)
        assertNotNull("对话框不能关，名字还没改成", vm.uiState.value.managing)
        assertTrue("原标签不该被动", tagDao.inserted.any { it.value == "萌宠" })
    }

    // ---- 合并 ----

    @Test
    fun `merge needs an explicit second confirmation`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        val vm = viewModel()
        vm.startManaging(vm.findTag("主题", "萌宠")!!)
        val target = vm.findTag("主题", "宠物")!!

        vm.askMergeInto(target)

        assertEquals("只是选中，还没合并", target.id, vm.uiState.value.pendingMerge?.id)
        assertTrue("来源标签必须还在", tagDao.inserted.any { it.value == "萌宠" })
    }

    @Test
    fun `confirmMerge deletes the source, drops its order entry and refreshes the view`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        seedTag(3, "手法", "延时摄影")
        orderSource.ordering = TagOrdering(valueOrder = mapOf("主题" to listOf("宠物", "萌宠")))
        val vm = viewModel()
        vm.editValuesOf("主题")
        val before = vm.uiState.value.values
        assertTrue("合并前值列表里有萌宠", before.contains("萌宠"))

        vm.startManaging(vm.findTag("主题", "萌宠")!!)
        vm.askMergeInto(vm.findTag("主题", "宠物")!!)
        vm.confirmMerge()

        assertTrue("来源标签应被删掉", tagDao.inserted.none { it.value == "萌宠" })
        assertEquals(
            "顺序偏好里来源的条目应去掉",
            listOf("宠物"),
            orderSource.ordering.valueOrder["主题"],
        )
        assertEquals(
            "当前值列表应只剩目标",
            listOf("宠物"),
            vm.uiState.value.values,
        )
        assertNotNull(vm.uiState.value.notice)
    }

    // ---- 删除单个标签（滑开行露出的按钮，2026-10-03 按用户反馈改版）----

    @Test
    fun `deleteTag removes the tag, drops its order entry and refreshes the view`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        orderSource.ordering = TagOrdering(valueOrder = mapOf("主题" to listOf("宠物", "萌宠")))
        val vm = viewModel()
        vm.editValuesOf("主题")

        vm.deleteTag(vm.findTag("主题", "萌宠")!!)

        assertTrue("标签应被删", tagDao.inserted.none { it.id == 1L })
        assertEquals(
            "顺序偏好里的条目应一并清掉",
            listOf("宠物"),
            orderSource.ordering.valueOrder["主题"],
        )
        assertEquals("当前值列表应刷新", listOf("宠物"), vm.uiState.value.values)
        assertNotNull(vm.uiState.value.notice)
    }

    @Test
    fun `deleting the last tag of a namespace falls back to the namespace view`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "手法", "延时摄影")
        val vm = viewModel()
        vm.editValuesOf("主题")

        vm.deleteTag(vm.findTag("主题", "萌宠")!!)

        assertNull("维度空了就该退回维度层，不能停在空列表上", vm.uiState.value.editingValues)
    }

    // ---- 幽灵维度清理（2026-12-13）----

    @Test
    fun `deleting the last tag of a namespace clears its ordering traces`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "手法", "延时摄影")
        orderSource.ordering = TagOrdering(
            namespaceOrder = listOf("手法", "主题"),
            valueOrder = mapOf("主题" to listOf("萌宠")),
        )
        val vm = viewModel()

        vm.deleteTag(vm.findTag("主题", "萌宠")!!)

        assertEquals(
            "维度已经空了，名字不能再留在偏好里",
            listOf("手法"),
            orderSource.ordering.namespaceOrder,
        )
        assertTrue("它的值序列也要一起清掉", orderSource.ordering.valueOrder.isEmpty())
    }

    @Test
    fun `opening the screen heals ghost entries left by an older version`() {
        seedTag(1, "主题", "萌宠")
        // 模拟旧版留下的坏数据：已删维度的名字、以及把展示值当 key 写的序列
        orderSource.ordering = TagOrdering(
            namespaceOrder = listOf("已删维度", "主题"),
            valueOrder = mapOf("已删维度" to listOf("旧值"), "主题" to listOf("萌宠", "幽灵")),
        )

        val vm = viewModel()

        assertEquals("幽灵维度要清掉", listOf("主题"), orderSource.ordering.namespaceOrder)
        assertEquals(
            "不存在的值不能留在序列里",
            listOf("萌宠"),
            orderSource.ordering.valueOrder["主题"],
        )
        assertEquals("界面上只该剩真实维度", listOf("主题"), vm.uiState.value.namespaces)
    }

    @Test
    fun `deleteNamespace removes every tag in it and its ordering traces`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        seedTag(3, "手法", "延时摄影")
        orderSource.ordering = TagOrdering(
            namespaceOrder = listOf("主题", "手法"),
            valueOrder = mapOf("主题" to listOf("宠物", "萌宠")),
        )
        val vm = viewModel()

        vm.deleteNamespace("主题")

        assertTrue("该维度的标签要全删", tagDao.inserted.none { it.namespace == "主题" })
        assertTrue("别的维度不受影响", tagDao.inserted.any { it.namespace == "手法" })
        assertEquals("偏好里维度名要清掉", listOf("手法"), orderSource.ordering.namespaceOrder)
        assertTrue("值序列也要清掉", orderSource.ordering.valueOrder.isEmpty())
        assertEquals("界面上只剩另一个维度", listOf("手法"), vm.uiState.value.namespaces)
        assertNotNull("要有结果提示", vm.uiState.value.notice)
    }

    @Test
    fun `cancelling the dialog writes nothing`() {
        seedTag(1, "主题", "萌宠")
        seedTag(2, "主题", "宠物")
        val vm = viewModel()

        vm.startManaging(vm.findTag("主题", "萌宠")!!)
        vm.onRenameInputChange("毛球")
        vm.cancelManaging()

        assertNull(vm.uiState.value.managing)
        assertTrue("不该写任何东西", tagDao.inserted.any { it.value == "萌宠" })
        assertTrue(tagDao.inserted.none { it.value == "毛球" })
    }
}
