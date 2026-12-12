package io.github.hexgmskr.noteone

import android.os.Build
import android.os.Bundle
import android.view.RoundedCorner
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.hexgmskr.noteone.ui.common.MorphSource
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import io.github.hexgmskr.noteone.ui.detail.DetailScreen
import io.github.hexgmskr.noteone.ui.detail.DetailViewModel
import io.github.hexgmskr.noteone.ui.edit.EditScreen
import io.github.hexgmskr.noteone.ui.edit.EditViewModel
import io.github.hexgmskr.noteone.ui.export.ExportScreen
import io.github.hexgmskr.noteone.ui.export.ExportViewModel
import io.github.hexgmskr.noteone.ui.list.ItemListScreen
import io.github.hexgmskr.noteone.ui.list.ItemListViewModel
import io.github.hexgmskr.noteone.ui.lock.LockState
import io.github.hexgmskr.noteone.ui.lock.UnlockGate
import io.github.hexgmskr.noteone.ui.nav.BackMotion
import io.github.hexgmskr.noteone.ui.nav.Screen
import io.github.hexgmskr.noteone.ui.nav.ScreenCodec
import io.github.hexgmskr.noteone.ui.recoverykey.RecoveryKeyScreen
import io.github.hexgmskr.noteone.ui.recoverykey.RecoveryKeyViewModel
import io.github.hexgmskr.noteone.ui.tagorder.TagOrderScreen
import io.github.hexgmskr.noteone.ui.tagorder.TagOrderViewModel
import io.github.hexgmskr.noteone.ui.theme.NoteONETheme
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/**
 * 入口 Activity。
 *
 * **生命周期接线**：把 `onStop` / `onStart` 映射到锁状态机的
 * [io.github.hexgmskr.noteone.ui.lock.LockController.onBackground] / `onForeground`。
 *
 * 用 `onStop`/`onStart` 而非 `onPause`/`onResume`：后者在分屏、弹出对话框、
 * 权限弹窗时都会触发，会导致用户明明还在用却被要求重新验证。
 * `onStop` 只在完全不可见时触发，正好对应「离开使用焦点」这个语义。
 */
class MainActivity : ComponentActivity() {

    /**
     * 进程级依赖容器（见 [NoteOneApp]）。
     *
     * **不再在这里 new**：容器持有 DEK 与锁状态机，若随 Activity 重建，
     * 旋转屏幕就会丢会话并强制重新验证。
     */
    private lateinit var container: AppContainer

    /**
     * 列表 ViewModel，只创建一次。
     *
     * **不能在 Composable 里新建**——重组很频繁，每次新建会把 UI 状态
     * （比如选中的筛选标签）反复重置，表现为「列表闪一下」，极难排查。
     * 阶段 3 若要跨配置变更（旋转）保留，再迁到 ViewModelProvider。
     */
    private var itemListViewModel: ItemListViewModel? = null

    /**
     * 返回栈 = 导航的唯一真相。**栈顶就是当前屏**，列表是栈底（不入栈）。
     *
     * 以前 `currentScreen` 是另一个字段，和栈双写：任何一条路径只改了其中一边，
     * 渲染层和返回语义就会各说各话，而且两边都能"正常"运行很久。现在只有栈。
     *
     * 只服务「列表 → 详情 → 编辑」这条链。屏幕数再增长就按 AGENTS.md 的迁移
     * 条件迁 Navigation，别把这个手搓栈养大。
     */
    private val backStack = mutableStateListOf<Screen>()

    /** 当前屏：栈顶，栈空即列表。读的是快照状态，组合里读它会被正确订阅。 */
    private val currentScreen: Screen get() = backStack.lastOrNull() ?: Screen.List

    /**
     * 详情页的重读令牌。
     *
     * 返回栈改成「整栈参与渲染」之后，详情层在编辑页压上来时**仍在组合中**，
     * 它的 ViewModel 不再随返回而重建。于是「保存后回详情」这条路上，VM 里
     * 还是改之前的内容——必须显式喊它重读（见 [ScreenContent] 的 Detail 分支）。
     */
    private var detailReload by mutableIntStateOf(0)

    /**
     * 压栈并切到目标屏。子屏跳转统一走它，返回语义才完整。
     *
     * 两处护栏，都是为了**不静默失败**：
     *  - 目标是列表：列表是栈底、不入栈，转成 [backToList]。直接 `return` 的话，
     *    将来谁写 `navigate(Screen.List)` 想回列表，会什么都不发生且不报错。
     *  - 与栈顶同一屏：只压一层。连点同一入口会压出 `[Detail, Edit, Edit]`，
     *    表现是"侧滑一次没反应，得滑两次"。
     */
    private fun navigate(to: Screen, from: MorphSource? = null) {
        if (to == Screen.List) {
            backToList()
            return
        }
        if (backStack.lastOrNull() == to) return
        backStack.add(to)
        morphSource = from
        morphProgress.floatValue = 0f
        enterSeq++
    }

    /** 提交返回：弹掉栈顶（空则落回列表）。 */
    private fun goBack() {
        backStack.removeLastOrNull()
        endEnter()
        // **弹出来的是"离开的那一屏"，落点要重新读栈顶**——栈里含当前屏，
        // 这里不是"remove 的返回值就是新的当前屏"（那是栈只存祖先时的写法）。
        //
        // 列表是每一屏的底衬（预测式返回随时会把它露出来），所以任何一次弹栈都
        // 让它重读，不只是落到列表那一次：否则手势中露出的列表还是旧数据。
        // 代价是一次 findAllWithTags + 一次标签表，可忽略。
        itemListViewModel?.refresh()
        if (currentScreen is Screen.Detail) detailReload++
    }

    /** 直接回列表并清栈：记录被删后不该再回到详情。 */
    private fun backToList() {
        backStack.clear()
        endEnter()
        itemListViewModel?.refresh()
    }

    /**
     * 弹栈时收掉进场状态：底层页面在退场动画里已经露过脸，**不能重放进场**
     * （否则退出去又立刻长回来）。形变起点一并清掉，等下一次压栈再给。
     *
     * **已知竞态（当前不可达）**：这里直接赋值 1f，而 [enterSeq] 那支
     * `LaunchedEffect` 的进场动画若还在跑，下一帧会把值覆盖回去。按现有路径到不了
     * ——压栈到弹栈之间必然隔着一次用户操作，远超 [MORPH_MS]（350ms）。
     * 若将来引入"保存后自动返回"这类**程序触发的弹栈**，先把进场动画改成
     * `Animatable` 并在本函数里 `cancel()`。
     */
    private fun endEnter() {
        morphSource = null
        morphProgress.floatValue = 1f
    }

    /**
     * 预测式返回的进度，0f..1f。
     *
     * 系统在用户沿边缘滑动时持续回调进度但**尚未提交返回**；
     * 进度归零表示没提交或已撤销。用它驱动覆盖层缩放位移，
     * 这样「不抬手就能看到返回后的样子，滑回去还能撤销」。
     */
    private var backProgress by mutableFloatStateOf(0f)

    /** 本次手势的起始边缘。决定覆盖层该往哪个方向退。 */
    private var backSwipeEdge by mutableStateOf(BackSwipeEdge.Left)

    /**
     * 本次手势按下的 Y（px，窗口坐标）。缩放锚点的纵向取它——
     * Telegram 的 `predictiveBackY`，页面像从手指那里被掀开。固定在屏幕中线
     * 会让上下对称收缩，读起来是"整页变小"而不是"从手指处掀开"。
     */
    private var backTouchY by mutableFloatStateOf(0f)

    /**
     * 退场进度：0 = 停在手势松开的位置，1 = 完全滑出屏幕。
     *
     * 与 [backProgress] 分开：手势进度决定"缩多少 + 让开多少"，
     * 退场只接着把剩余的路走完，不再改缩放。
     */
    private var backExit by mutableFloatStateOf(0f)

    /**
     * 正在跑的退场任务。null / 已结束 = 没有在退场。
     *
     * **必须是独立的任务，不能挂在手势协程里**：`PredictiveBackHandler` 的
     * `onBackStarted` 会先 `onBackCancelled()` 把上一次的协程取消掉（见
     * `ComposePredictiveBackHandler.onBackStarted`）。退场一旦跑在那种协程里，
     * 第二次侧滑就会把它拦腰砍断——动画停在半路、页面卡住不弹栈
     * （2026-12-10 真机）。
     *
     * 为什么用 Job 而不是布尔：布尔只能表达"在退场"，且一旦有人漏了复位
     * （取消路径就是漏的那条），就会永久卡死。Job 的 `isActive` 由运行时维护。
     */
    private var backExitJob: Job? = null

    /**
     * 撤销（滑回去）的回弹任务。
     *
     * 以前是直接把进度清零 = 瞬跳回原位，在手势段"页面不动"的模型里特别刺眼：
     * 没有任何位移可以掩盖那一下。Telegram 的做法是
     * `animateBackEndAnimation(true)`：`max(320/width × 距离, 320)` 毫秒、
     * `EASE_OUT_QUINT` 回到 0，这里照搬（距离恒为一屏，取 320ms）。
     */
    private var backUndoJob: Job? = null

    /**
     * 进场形变的起点（被点元素）。null = 没有合适起点，只做"内容淡入"。
     * 拿不到起点时（如从详情的 ⋮ 菜单进编辑）不硬凑，淡入本身就不突兀。
     */
    private var morphSource by mutableStateOf<MorphSource?>(null)

    /**
     * 进场进度：0 = 形变层还停在起点上、内容全透明，1 = 形变层已铺满并交班。
     *
     * 刻意存成 State 对象而不是 `by` 委托的 Float：把它传进形变层，
     * **逐帧读发生在那一层里**，页面内容不会跟着每帧重组。
     */
    private val morphProgress = mutableFloatStateOf(1f)

    /** 进场序号：每次压栈 +1，触发一次性进场动画；弹栈不加，所以不重放。 */
    private var enterSeq by mutableIntStateOf(0)

    /**
     * 把退场动画走完：页面从当前位置快速滑出屏幕。
     *
     * 时长与曲线照 Telegram 的 `animateBackEndAnimation(false)`：
     * `max(200/width × 剩余距离, 380)`，曲线 `EASE_OUT_QUINT`。我们的剩余距离恒为
     * 一屏宽（手势段零平移），所以取那个下限 380ms——比原来的 200ms 明显更从容，
     * 这是"手势段页面不动、松手才滑走"这套模型必需的：位移全靠这一下补出来。
     */
    private suspend fun playBackExit() {
        animate(
            initialValue = backExit,
            targetValue = 1f,
            animationSpec = tween(BACK_EXIT_MS, easing = EASE_OUT_QUINT),
        ) { value, _ -> backExit = value }
    }

    /**
     * 带退场动画的弹栈：手势提交、按钮返回、保存、删除后回列表都走它。
     * 页面一律"滑走"，不凭空消失。
     *
     * **[scope] 必须是组合体的 `rememberCoroutineScope()`**，两个理由：
     *  1. `animate()` 靠 `withFrameNanos` 推进，Activity 的 lifecycleScope 上下文里
     *     没有 MonotonicFrameClock，用它一调就抛异常、当场闪退
     *     （2026-10-03 真机：编辑页取消、密钥/导出页返回都崩）；
     *  2. 它**不能是手势协程**——那个协程会被下一次手势取消（见 [backExitJob]）。
     *
     * 退场期间再来一次返回请求，这里直接丢掉：页面已经决定要走了，动画最多
     * 380ms，接住第二次只会变成"弹两层"。Telegram 同样在动画期拒绝新手势
     * （`onBackStarted` 第一条 `if (animationInProgress) return false`），
     * 区别在于它的动画一定会走完、事务一定会提交，而不会像我们之前那样被取消在半路。
     */
    private fun popWithExit(scope: CoroutineScope, toList: Boolean = false) {
        if (backExitJob?.isActive == true) return
        // 决定走了就把回弹停掉，否则两个动画会同时改 backProgress / backExit
        backUndoJob?.cancel()
        backExitJob = scope.launch {
            try {
                playBackExit()
                if (toList) backToList() else goBack()
            } finally {
                // 正常结束、被取消（组合离开）都在这里收尾：**绝不能把 backExit
                // 留在半路**，否则页面会僵在那里。取消时页面本就要销毁，复位无副作用。
                backProgress = 0f
                backExit = 0f
            }
        }
    }

    /**
     * 撤销回弹：从当前进度平滑退回 0。
     *
     * 必须跑在组合作用域：手势协程此刻正在被取消，不能在里面起动画
     * （见 [backUndoJob]）。
     */
    private fun playBackUndo(scope: CoroutineScope) {
        val from = backProgress
        if (from <= 0f) return
        backUndoJob?.cancel()
        backUndoJob = scope.launch {
            animate(
                initialValue = from,
                targetValue = 0f,
                animationSpec = tween(BACK_UNDO_MS, easing = EASE_OUT_QUINT),
            ) { value, _ -> backProgress = value }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = (application as NoteOneApp).container
        restoreNavigation(savedInstanceState)
        enableEdgeToEdge()

        // 冷启动：状态机初始就是 Locked，界面直接渲染锁门；冷启动自动弹一次
        // 指纹的逻辑在锁门页内部（UnlockGate），验证通过后由 completeUnlock 推进。

        setContent {
            NoteONETheme {
                val lockState by container.lockController.state.collectAsState()

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    when (lockState) {
                        // 锁门 = 整个 App 的入口：密码验证、还没设置时的引导都在里面
                        is LockState.Locked -> UnlockGate(
                            manager = container.recoveryKeyManager,
                            attemptUnlock = container::unlockWithPassword,
                            biometric = container.biometricUnlock,
                            modifier = Modifier.padding(innerPadding),
                        )

                        is LockState.Unlocked -> {
                            // 列表作基层常驻——预测式返回要在手势中露出「返回后是它」，
                            // 所以不能等真返回了才组合出来。
                            val listVm = itemListViewModel ?: run {
                                val db = container.openDatabase()
                                ItemListViewModel(
                                    itemDao = db.itemDao(),
                                    tagDao = db.tagDao(),
                                    tagOrderStore = container.tagOrderStore,
                                    items = container.itemRepository(db),
                                ).also { itemListViewModel = it }
                            }
                            val listState by listVm.uiState.collectAsState()

                            // 带帧时钟的作用域：退场动画要用（见 popWithExit）。用 Activity 的
                            // lifecycleScope 会因为缺 MonotonicFrameClock 直接抛异常。
                            val uiScope = rememberCoroutineScope()

                            // 覆盖层原点（根坐标）。形变层拿它把元素报上来的根坐标
                            // 换算到自己的坐标系——同处一层时它就是 0。
                            var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
                            // 形变层的终点尺寸 = 窗口尺寸（px）
                            val windowSize = LocalWindowInfo.current.containerSize

                            // 预测式返回：挂在解锁分支内（要读列表的多选态）。
                            //  - 多选模式：提交时只退出多选，**不退 App**
                            //  - 子屏：提交时弹回上一层（详情→列表、编辑→详情/列表）
                            //  - 普通列表页：不接，交给系统默认（返回=退出应用）
                            // 滑动时收进度、抬起时提交、滑回去则撤销。
                            val keyboard = LocalSoftwareKeyboardController.current
                            PredictiveBackHandler(
                                enabled = currentScreen != Screen.List || listState.inSelectionMode,
                            ) { progress ->
                                // 起手动作只做一次；整段是否该忽略也只判一次。
                                var started = false
                                var ignored = false
                                try {
                                    progress.collect { event ->
                                        if (!started) {
                                            started = true
                                            // 新手势接上了：把上一次的撤销回弹停掉，
                                            // 否则两个动画会同时写 backProgress
                                            backUndoJob?.cancel()
                                            // 起手就处在退场动画里：这是上一次还没走完的
                                            // 那一下，**整段忽略（含提交）**。只按事件忽略
                                            // 不够——退场 380ms 内结束的手势，到提交那一刻
                                            // 动画可能已经结束，会连弹两层。
                                            ignored = backExitJob?.isActive == true
                                            if (!ignored) {
                                                // 方向在整个手势内不变，只在起手取一次，
                                                // 免得中途换边导致页面跳向另一侧。
                                                backSwipeEdge = when (event.swipeEdge) {
                                                    BackEventCompat.EDGE_LEFT -> BackSwipeEdge.Left
                                                    else -> BackSwipeEdge.Right
                                                }
                                                backTouchY = event.touchY
                                                // 系统在输入法可见时通常会先吃掉这次返回，
                                                // 本 handler 多数时候收不到。真收到了就必须
                                                // 收键盘——不能让键盘浮在正在滑走的页面上。
                                                keyboard?.hide()
                                            }
                                        }
                                        if (ignored) return@collect
                                        backProgress = BackMotion.progressAfterDeadZone(event.progress)
                                    }
                                    if (ignored) return@PredictiveBackHandler

                                    // 手指抬起且没撤销 = 提交返回
                                    if (currentScreen == Screen.List) {
                                        // 列表页还能开启手势，唯一情形就是多选模式：
                                        // 它没有覆盖层，不存在"退场"，直接退出多选
                                        backProgress = 0f
                                        listVm.clearSelection()
                                    } else {
                                        // 退场 + 弹栈丢给组合作用域跑，**不要在这里 await**：
                                        // 本协程会被下一次手势取消（见 backExitJob），
                                        // 在这里等动画就等于把动画交给别人处决。
                                        popWithExit(uiScope)
                                    }
                                } catch (e: CancellationException) {
                                    // 两种取消：① 滑回去 = 撤销；② 新手势打断了本协程。
                                    // ② 时退场可能正在跑，这时清 backProgress 会让正在
                                    // 滑走的页面跳回原尺寸（缩放基数归零），必须放过。
                                    // ① 不能瞬跳回 0：回弹交给动画，手势段没有位移可以掩盖那一下。
                                    if (backExitJob?.isActive != true) playBackUndo(uiScope)
                                    throw e
                                }
                            }

                            // 进场动画：压栈时从 0 走到 1（形变层长满 + 内容淡入）。
                            // 以 enterSeq 为键——弹栈不加序号，所以不会在返回时重放。
                            LaunchedEffect(enterSeq) {
                                if (morphProgress.floatValue < 1f) {
                                    animate(
                                        initialValue = 0f,
                                        targetValue = 1f,
                                        animationSpec = tween(MORPH_MS, easing = FastOutSlowInEasing),
                                    ) { value, _ -> morphProgress.floatValue = value }
                                }
                            }

                            // 内容淡入的透明度：形变后段才出场（读的是 State 对象，
                            // 具体读取发生在 graphicsLayer / 形变层里——逐帧变化
                            // 不会让整页重组）。
                            val enterAlpha = remember {
                                derivedStateOf {
                                    ((morphProgress.floatValue - MORPH_CONTENT_START) /
                                        (1f - MORPH_CONTENT_START)).coerceIn(0f, 1f)
                                }
                            }

                            // 栈顶以外那些层用不到进场形变：传一个恒为 1 的进度，
                            // MorphLayer 会立刻返回、不组合任何东西。这样各层的
                            // 组合结构一致，栈顶变化时 remember 状态不会被打断。
                            val idleProgress = remember { mutableFloatStateOf(1f) }

                            // 设备物理圆角（px）。手势中把页面裁成同样的圆角，看起来才像
                            // 一张有厚度的卡片浮在上一页之上。窗口附加后才读得到 insets，
                            // 所以等一帧再取；取不到就退回 [FALLBACK_CORNER_DP]。
                            val view = LocalView.current
                            val density = LocalDensity.current
                            var cornerPx by remember { mutableFloatStateOf(0f) }
                            LaunchedEffect(view) {
                                withFrameNanos { }
                                cornerPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    view.rootWindowInsets
                                        ?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)
                                        ?.radius?.toFloat() ?: 0f
                                } else {
                                    0f
                                }
                            }
                            val effectiveCornerPx =
                                if (cornerPx > 0f) cornerPx else with(density) { FALLBACK_CORNER_DP.dp.toPx() }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    // 各层与列表同处根坐标系：量下这个 Box 的原点，
                                    // 把元素报上来的根坐标换算给形变层用
                                    .onGloballyPositioned { overlayOrigin = it.positionInRoot() },
                            ) {
                                // 栈底：列表常驻。它既是「栈空时的当前屏」，也是
                                // 「详情/编辑的返回目标」——手势中要露出的就是它。
                                ScreenContent(
                                    screen = Screen.List,
                                    container = container,
                                    listViewModel = listVm,
                                    contentPadding = innerPadding,
                                    detailReload = detailReload,
                                    onNavigate = ::navigate,
                                    onBack = { popWithExit(uiScope) },
                                    onBackToList = { popWithExit(uiScope, toList = true) },
                                )

                                // 栈内每一屏都参与渲染，**不是只渲染栈顶**：
                                // 手势进行中要露出的「返回目标」就是栈顶下面那一层，
                                // 等提交了再组合出来会晚一帧，而且那时已经没有手势可接。
                                //
                                // 迭代**副本**：`SnapshotStateList` 在遍历期间被同步修改会抛
                                // ConcurrentModificationException，而这一层正是往下传 `navigate`
                                // 的地方（点击回调不在组合期跑，所以现在不会触发；但不该依赖
                                // "没人在这里改栈"）。`toList()` 仍会读 size 与每一项，订阅不变。
                                val stack = backStack.toList()
                                stack.forEachIndexed { index, screen ->
                                    val isTop = index == stack.lastIndex
                                    // 键带下标：栈只会「尾部压入 / 尾部弹出」，下标对已有层
                                    // 是稳定的，identity 不会断；同时防住同屏重复入栈时键冲突。
                                    key(index, screen) {
                                        // 形变层垫在页面**下面**：从被点元素长成整屏
                                        MorphLayer(
                                            source = if (isTop) morphSource else null,
                                            progress = if (isTop) morphProgress else idleProgress,
                                            screenSize = windowSize,
                                            originInRoot = overlayOrigin,
                                        )

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer { alpha = if (isTop) enterAlpha.value else 1f }
                                                .then(
                                                    if (isTop) {
                                                        Modifier
                                                            .predictiveBackTransform(
                                                                progress = backProgress,
                                                                exit = backExit,
                                                                edge = backSwipeEdge,
                                                                touchY = backTouchY,
                                                                cornerPx = effectiveCornerPx,
                                                            )
                                                            .blockHitsBelow()
                                                    } else {
                                                        // 被上层盖住的层不拦触摸：它本来就不该收到
                                                        // 任何事件（拦的理由见 blockHitsBelow）
                                                        Modifier
                                                    }
                                                ),
                                            color = MaterialTheme.colorScheme.background,
                                        ) {
                                            ScreenContent(
                                                screen = screen,
                                                container = container,
                                                listViewModel = listVm,
                                                contentPadding = innerPadding,
                                                detailReload = detailReload,
                                                onNavigate = ::navigate,
                                                onBack = { popWithExit(uiScope) },
                                                onBackToList = { popWithExit(uiScope, toList = true) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        container.lockController.onForeground()

        // 宽限期耗尽 → 已锁定：关库、丢弃内存里的 DEK。
        // **这里不自动发起验证**：锁门本身就是验证入口（页内会按需弹指纹），
        // 在这里自动发起只会绕过它。
        if (container.lockController.state.value is LockState.Locked) {
            // 清会话会关库。列表 VM 是 Activity 字段、跨锁周期存活，里面握着
            // 那个已关闭库的 DAO——解锁后任何一次 refresh（写操作回列表的必经之路）
            // 都会打到已关闭的连接池上。丢掉它，解锁后按新库实例重建（init 里会自刷新）。
            itemListViewModel = null
            container.clearSession()
        }
    }

    override fun onStop() {
        container.lockController.onBackground()
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) {
            // 容器是进程级的，这个分支只在 Activity **真的被结束**时才有意义：
            // 显式 finish()、或任务被移除。此时不主动上锁的话，进程若还活着，
            // 再次打开会直接进列表、跳过验证。
            //
            // **不要指望这里覆盖返回手势**：Android 12 起，在根 Activity 上
            // 返回 = moveTaskToBack()，Activity 不销毁、`isFinishing` 为 false，
            // 与上滑回桌面完全等价（官方 tasks-and-back-stack 文档）。
            // 也就是说返回走的是 onStop → 60 秒宽限那条路，不是这里。
            container.lockController.lockNow()
            container.clearSession()
        }
        super.onDestroy()
    }

    /**
     * 恢复返回栈，**只在配置变更时生效**。
     *
     * 判据是锁状态：
     * - 旋转 / 改字体 / 切深色：容器是进程级的，DEK 还在内存，状态是 `Unlocked`
     *   → 恢复栈，用户回到原来那一屏
     * - 进程被杀后重建：系统可能仍传 `savedInstanceState`，但容器是新的、状态是 `Locked`
     *   → 不恢复，维持「冷启动必验证 → 列表」的既有语义
     *
     * 另外，从最近任务划掉时系统不再传 `savedInstanceState`，那条路天然不恢复。
     */
    private fun restoreNavigation(savedInstanceState: Bundle?) {
        if (savedInstanceState == null) return
        if (container.lockController.state.value !is LockState.Unlocked) return

        // 只认栈：当前屏就是栈顶，单独存一份会出现「栈说 A、当前屏说 B」。
        // 列表是栈底、不入栈，混进来就直接丢掉（脏数据不该渲染成一层）。
        //
        // **有意不校验 itemId 是否还存在**：单进程单设备，记录不会在旋转/切字体
        // 的那几毫秒里消失；万一真失效，DetailViewModel 的 `notFound` 会兜住
        // （不崩、显示"记录不存在"），比在这里查一次库更省事。
        val stack = ScreenCodec.decodeStack(savedInstanceState.getStringArrayList(KEY_NAV_STACK))
            .filter { it != Screen.List }

        backStack.clear()
        backStack.addAll(stack)
        // 不走 navigate()：那会重置 morphProgress、递增 enterSeq，触发一次进场形变。
        // 恢复是「本来就在这一屏」，不该重放动画。
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(KEY_NAV_STACK, ScreenCodec.encodeStack(backStack))
    }

}

/**
 * 一屏的内容，**全 App 唯一的渲染出口**。
 *
 * 栈顶和它下面那层共用这一个函数：两处各写一份 `when` 一定会漂移，而且漂移是
 * 静默的——返回目标少渲染一块，只有手势进行中才看得见，平时谁也不会发现。
 *
 * 各屏的 ViewModel 用 `remember(screen.itemId)` 建，**不随返回而销毁**（见
 * [MainActivity.detailReload] 的说明）。所以任何"改完再回来"的路径都得自己
 * 保证内容是新读的。
 */
@Composable
private fun ScreenContent(
    screen: Screen,
    container: AppContainer,
    listViewModel: ItemListViewModel,
    contentPadding: PaddingValues,
    detailReload: Int,
    onNavigate: (Screen, MorphSource?) -> Unit,
    onBack: () -> Unit,
    onBackToList: () -> Unit,
) {
    when (screen) {
        Screen.List -> ItemListScreen(
            viewModel = listViewModel,
            onAddClick = { from -> onNavigate(Screen.Edit(), from) },
            onItemClick = { itemId, from -> onNavigate(Screen.Detail(itemId), from) },
            onTagOrderClick = { from -> onNavigate(Screen.TagOrder, from) },
            onRecoveryKeyClick = { from -> onNavigate(Screen.RecoveryKey, from) },
            onExportClick = { from -> onNavigate(Screen.Export, from) },
            modifier = Modifier.padding(contentPadding),
        )

        is Screen.Edit -> {
            // itemId 非空 = 编辑既有记录（从详情进来）；空 = 新建（从列表 FAB 进来）。
            // VM 用 itemId 作 remember key：换一条记录不必复用旧状态。
            val db = container.openDatabase()
            val vm = remember(screen.itemId) {
                EditViewModel(
                    items = container.itemRepository(db),
                    itemDao = db.itemDao(),
                    tagDao = db.tagDao(),
                    tagOrderStore = container.tagOrderStore,
                    editingItemId = screen.itemId,
                )
            }
            EditScreen(
                viewModel = vm,
                // 保存后回上一层：从详情进的回详情，从列表进的回列表。退出不走按钮，
                // 系统返回手势直接弹栈（goBack）——页面上已经没有「取消」了（2026-12-06 用户定）。
                onSaved = onBack,
                modifier = Modifier.padding(contentPadding),
            )
        }

        is Screen.Detail -> {
            val db = container.openDatabase()
            val vm = remember(screen.itemId) {
                DetailViewModel(
                    itemId = screen.itemId,
                    itemDao = db.itemDao(),
                    items = container.itemRepository(db),
                    tagOrderStore = container.tagOrderStore,
                )
            }
            // 这一层在编辑页压上来时仍在组合中，VM 不重建 → 保存后回到这里必须
            // 显式重读。bornAt 记下首次组合时的令牌：init 已经读过一次，别重复读。
            val bornAt = remember(screen.itemId) { detailReload }
            LaunchedEffect(detailReload) {
                if (detailReload != bornAt) vm.load()
            }
            DetailScreen(
                viewModel = vm,
                onBack = onBack,
                onEdit = { onNavigate(Screen.Edit(screen.itemId), null) },
                // 记录没了，回列表而不是回详情
                onDeleted = onBackToList,
                modifier = Modifier.padding(contentPadding),
            )
        }

        is Screen.TagOrder -> {
            val db = container.openDatabase()
            val vm = remember {
                TagOrderViewModel(
                    tagDao = db.tagDao(),
                    repo = container.tagRepository(db),
                    store = container.tagOrderStore,
                )
            }
            TagOrderScreen(
                viewModel = vm,
                // 顺序改了，goBack 落回列表时统一刷新（重读 ordering）
                onBack = onBack,
                modifier = Modifier.padding(contentPadding),
            )
        }

        is Screen.RecoveryKey -> {
            // 恢复密钥页不碰数据库（只读写那个密文文件），
            // 所以不需要 openDatabase，也不依赖解锁状态
            val vm = remember {
                RecoveryKeyViewModel(
                    container.recoveryKeyManager,
                    container.biometricUnlock,
                )
            }
            RecoveryKeyScreen(
                viewModel = vm,
                onBack = onBack,
                modifier = Modifier.padding(contentPadding),
            )
        }

        is Screen.Export -> {
            // 导出要读全量记录：走解锁后的库实例。
            // 主密码核对（加密态）复用恢复密钥管家。
            val db = container.openDatabase()
            val vm = remember {
                ExportViewModel(
                    itemDao = db.itemDao(),
                    recoveryKeyManager = container.recoveryKeyManager,
                    importer = container.importer(db),
                )
            }
            ExportScreen(
                viewModel = vm,
                // 导入会改库：goBack 落回列表时统一刷新重读
                onBack = onBack,
                modifier = Modifier.padding(contentPadding),
            )
        }
    }
}

/**
 * 让这一层"吃掉"命中测试。
 *
 * Compose 的兄弟节点命中测试是自顶向下、命中第一个就停：只要本层有一个铺满的
 * pointerInput 节点，下面那些层就不会被纳入这次点击。不加的话，点在栈顶页面的
 * 空白处会**穿透**到下层同位置的列表项 / 详情按钮上。
 *
 * **只接收、不消费**：消费会打断本层内部自己的手势（滚动、长按选词）。
 */
private fun Modifier.blockHitsBelow(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent()
        }
    }
}

/** 返回手势的起始边缘。决定覆盖层朝哪边退。 */
private enum class BackSwipeEdge { Left, Right }

/**
 * 进场形变的"容器"：从被点元素的矩形长成整屏的那块色板
 * （2026-10-03 用户选定的进场方案，即 Material 的 container transform）。
 *
 * 它只画背景（外加起点图标），没有别的内容——所以每帧改尺寸的代价只有
 * 一次空布局。页面内容由上面的 Surface 按普通方式铺满、后段淡入，
 * **内容不参与形变**，因此不会出现被拉伸变形的字。
 *
 * 三个细节都是有原因的：
 *  - 颜色从起点色插值到页面底色：不插值的话，内容淡入到九成时底下还是
 *    起点色，交班的最后一帧会闪一下；
 *  - 起点图标由本层接着画、前半程淡出：容器一起步正好盖住原按钮，
 *    不接手的话按钮上的 "+" 会瞬灭；
 *  - 进度读在**本组合体内**（传 State 而不是 Float），逐帧变化的只有这一层，
 *    页面内容不会跟着每帧重组。
 */
@Composable
private fun MorphLayer(
    source: MorphSource?,
    progress: State<Float>,
    screenSize: IntSize,
    originInRoot: Offset,
    modifier: Modifier = Modifier,
) {
    val p = progress.value
    if (p >= 1f) return

    // 没有起点时就地取整屏：底色照铺，只是不发生位移。**这一层不能省**——
    // 内容淡入需要一块不透明的台子，否则会先露出底下的列表再被内容盖住。
    val origin = source ?: MorphSource(
        boundsInRoot = Rect(0f, 0f, screenSize.width.toFloat(), screenSize.height.toFloat()),
        color = MaterialTheme.colorScheme.background,
        cornerRadius = 0.dp,
    )

    val density = LocalDensity.current

    // Float 的 lerp 在 ui.util 包、Color 的在 ui.graphics 包，两个同名导入会打架；
    // 这里只需要给几个坐标做插值，写开更省事
    fun mix(from: Float, to: Float) = from + (to - from) * p

    val start = origin.boundsInRoot.translate(-originInRoot.x, -originInRoot.y)
    val left = mix(start.left, 0f)
    val top = mix(start.top, 0f)
    val width = mix(start.width, screenSize.width.toFloat())
    val height = mix(start.height, screenSize.height.toFloat())
    val corner = origin.cornerRadius * (1f - p)
    val color = lerp(origin.color, MaterialTheme.colorScheme.background, p)

    Surface(
        color = color,
        shape = RoundedCornerShape(corner),
        modifier = modifier
            .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
            .size(with(density) { width.toDp() }, with(density) { height.toDp() }),
    ) {
        val icon = origin.icon
        if (icon != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 图标只在前半程还在：容器一大就不该再挂着按钮的图标
                        alpha = (1f - p / MORPH_ICON_FADE_UNTIL).coerceIn(0f, 1f)
                    },
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.onPrimaryContainer,
                ) { icon() }
            }
        }
    }
}

/**
 * 返回手势中栈顶页的变换。参数照 Telegram 的预测式返回实现取
 * （定稿理由与参数表见 `docs/HANDOFF.md` §5「返回视觉定稿 Telegram 一套」）。
 *
 * 三件事构成它的观感：
 *  - 缩放 1 → [BackMotion.SCALE_MIN]，锚点在**离对侧边缘 [BackMotion.PIVOT_INSET_DP] 处**、
 *    纵向取手指按下的 Y；
 *  - 手势段没有任何平移（平移只用于退场）；
 *  - 进度到缩放之间走 `StandardDecelerate`，起步极快。
 *
 * 锚在远端的结果：近侧让出约 31dp、远侧只内收 8dp，**两条边都留在屏幕内**，
 * 读起来是"被掀开"而不是"整页退后"。**不要改回中心缩放或贴本侧缩放**：
 * 中心缩四条边一起收（读作"卡片变小"），贴本侧缩会把缺口开到对侧（方向反）。
 *
 * **不做裁切**：源码里虽然有 `clipLeft = translationX`，但它和 `canvas.translate`
 * 与缩放的顺序无法靠读代码判定净效果，而真机对比显示裁切不可见（2026-12-11）。
 * 以实测为准。
 */
private fun Modifier.predictiveBackTransform(
    progress: Float,
    exit: Float,
    edge: BackSwipeEdge,
    touchY: Float,
    cornerPx: Float,
) = graphicsLayer {
    val eased = BackMotion.standardDecelerate(progress)
    val scale = 1f - (1f - BackMotion.SCALE_MIN) * eased
    scaleX = scale
    scaleY = scale
    // 锚在"对侧"：左边缘起手锚在右侧、右边缘起手锚在左侧
    val inset = BackMotion.PIVOT_INSET_DP.dp.toPx()
    // 宽度也要防 0：首帧绘制前 size 可能还是 0，除法会得到 NaN，
    // 而 transformOrigin 一旦是 NaN，这一帧的图层会直接消失。
    val pivotX = if (size.width > 0f) {
        (if (edge == BackSwipeEdge.Left) size.width - inset else inset) / size.width
    } else {
        0.5f
    }
    transformOrigin = TransformOrigin(
        pivotX.coerceIn(0f, 1f),
        if (size.height > 0f) (touchY / size.height).coerceIn(0f, 1f) else 0.5f,
    )
    // 只有退场才平移：整页滑向远侧
    translationX = if (edge == BackSwipeEdge.Left) size.width * exit else -size.width * exit
    if (progress > 0f) {
        shape = RoundedCornerShape(cornerPx)
        clip = true
        // **不加投影**：Telegram 的 layerShadowDrawable 只在 SDK < S 或 sheet 时画，
        // Android 12+ 上它没有自绘阴影。加了一层"厚卡片"的观感是我们自己发明的。
    }
}

/** 返回栈的持久化键。只进 `savedInstanceState`（内存/系统托管），不落盘。 */
private const val KEY_NAV_STACK = "nav.stack"

// ---- 返回手势手感参数（想调改这里）----

/**
 * 读不到设备物理圆角时的退路（dp）。
 *
 * 只影响手势中的卡片观感：数值偏小会让边缘显得"不够圆"，偏大则会啃掉内容。
 * 30dp 大致对应目前主流曲屏/直屏机的四角半径量级。
 */
private const val FALLBACK_CORNER_DP = 30f

/**
 * 退场（滑出屏幕）的时长。Telegram：`max(200/width × 剩余距离, 380)`。
 * 手势段零平移，剩余距离恒为一屏宽 → 取那个下限 380ms。
 */
private const val BACK_EXIT_MS = 380

/** 撤销回弹的时长。Telegram：`max(320/width × 距离, 320)` → 取 320ms。 */
private const val BACK_UNDO_MS = 320

/** Telegram 的 `EASE_OUT_QUINT`：`CubicBezierInterpolator(.23, 1, .32, 1)`。 */
private val EASE_OUT_QUINT = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/** 进场形变的时长。容器从按钮大小长到整屏，太快看不出"长"，太慢显得拖。 */
private const val MORPH_MS = 350

/**
 * 内容从形变的哪个进度开始淡入（0..1）。
 *
 * 前段容器还小、还在长，此时露内容会被看穿是"一页被压扁了"；
 * 等容器铺满大半再淡入，读起来就是"页面成形了"。
 */
private const val MORPH_CONTENT_START = 0.35f

/** 起点图标在形变的这个进度上完全淡出（再往后容器里不该还有按钮图标）。 */
private const val MORPH_ICON_FADE_UNTIL = 0.35f
