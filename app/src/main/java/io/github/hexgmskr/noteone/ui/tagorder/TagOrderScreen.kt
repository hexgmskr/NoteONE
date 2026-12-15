package io.github.hexgmskr.noteone.ui.tagorder

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import io.github.hexgmskr.noteone.data.entity.Tag
import io.github.hexgmskr.noteone.ui.common.CARD_CORNER
import io.github.hexgmskr.noteone.ui.common.ErrorLine
import io.github.hexgmskr.noteone.ui.common.NoticeLine
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 标签管理页（原"标签顺序调整页"，2026-10-03 并入改名/合并，2026-12-13 改长按拖动）。
 *
 * 两层顺序分两屏调：进来先调**维度间**，点某个维度进去调它的**维度内**。
 * 一次只调一层，避免两组排序挤在一屏看不清在挪哪个。值这一层每个标签还带
 * 「改名/合并」入口——**同义词的收束就该在看得见这一维度全部值的地方做**。
 *
 * **落库语义：边改边存**（每次落点立刻写入顺序偏好，见
 * [TagOrderViewModel.moveNamespace]）。所以本页没有「取消 / 完成」，也没有
 * 分层返回按钮：侧滑返回、系统返回都是"留着改好的走"。
 * 早先"点完成才落库 + 取消回滚"的写法会让侧滑返回静默丢改动，两级行为也不一致。
 *
 * **排序手势**：长按条目后上下拖动（见 [ReorderableList]，底层是
 * `sh.calvin.reorderable`）。拖动中每跨过半格就落一次库，这是库的契约，也是它
 * 「只有一套坐标」的前提。↑↓ 按钮已去掉——那不是用户要的交互；但要照顾读屏，
 * 行上留了「上移 / 下移」自定义无障碍操作，不占视觉。
 */
@Composable
fun TagOrderScreen(
    viewModel: TagOrderViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()

    // 内层（某维度的值顺序）开着时，把系统返回截下来退到维度层。
    //
    // **不能让它冒泡到 Activity**：那边只认「子屏 → 上一层屏」，会把标签管理
    // 整屏弹掉、直接落回主页（2026-10-03 用户反馈）。这里用**嵌套**的
    // PredictiveBackHandler——系统按"后注册者优先"分发，本屏注册得比
    // Activity 晚，开着即生效、关掉就自然让位，不给调用方加接口。
    PredictiveBackHandler(enabled = state.isEditingValues) { progress ->
        // 本层不做跟手预览：两层共用同一屏的标题，拖动时不挪动反而更稳
        // （切换动画在下面 AnimatedContent 里）。只等它的结局——走完 = 提交，
        // 退层；被取消则 collect 抛 CancellationException，后面的退层不会执行。
        progress.collect { }
        viewModel.doneEditingValues()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text("标签管理", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        ErrorLine(state.error)
        NoticeLine(state.notice)

        // 两层之间横向滑动切换：进层从右滑入、退层往右滑走。
        // 手势提交、系统返回键两条路都只是改
        // [TagOrderUiState.editingValues]，动画由这里统一给——
        // 所以退层不是瞬变（2026-10-03 反馈：移开的页面不该直接消失）。
        AnimatedContent(
            targetState = state.editingValues,
            transitionSpec = {
                // 目标非空 = 进层：新内容从右进、旧的往左退；退层整个反过来
                val dir = if (targetState != null) 1 else -1
                val spec = tween<IntOffset>(LEVEL_SLIDE_MS)
                // 交叉时两边各淡一半，避免内容互压时看着"打架"
                (slideInHorizontally(spec) { full -> dir * full } +
                    fadeIn(tween(LEVEL_SLIDE_MS / 2))) togetherWith
                    (slideOutHorizontally(spec) { full -> -dir * full } +
                        fadeOut(tween(LEVEL_SLIDE_MS / 2)))
            },
            // 不裁的话，滑动中的内容会画到标题和提示行上
            modifier = Modifier
                .weight(1f)
                .clipToBounds(),
            label = "tagLevel",
        ) { editingNamespace ->
            // 出场（旧）内容用上一份数据渲染：退层时 editingValues 已被清空，
            // 所以值层的数据靠参数带进来，不现读 state
            if (editingNamespace != null) {
                ValueLevel(
                    namespace = editingNamespace,
                    values = state.values,
                    viewModel = viewModel,
                )
            } else {
                NamespaceLevel(state = state, viewModel = viewModel)
            }
        }
    }

    if (state.managing != null) {
        TagManageDialog(state = state, viewModel = viewModel)
    }
}

/** 维度层：调维度间顺序，滑删整个维度。 */
@Composable
private fun NamespaceLevel(
    state: TagOrderUiState,
    viewModel: TagOrderViewModel,
) {
    /** 当前滑开的那一行（维度名）。同时只留一行开着，与值层一致。 */
    var openRow by remember { mutableStateOf<Any?>(null) }

    /** 待确认删除的维度。删维度 = 删光它下面的标签，必须过确认。 */
    var pendingDelete by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Text("调整维度顺序", style = MaterialTheme.typography.titleMedium)
        Text(
            text = "长按条目上下拖动排序；点一行进去调它内部的顺序；向右滑开可删除整个维度。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        ReorderableList(
            items = state.namespaces,
            itemKey = { it },
            onMove = viewModel::moveNamespace,
            modifier = Modifier.weight(1f),
        ) { namespace, index, isDragging, handle ->
            SwipeToRevealDelete(
                rowKey = namespace,
                openRowKey = openRow,
                onRevealed = { openRow = it },
                onClosed = { if (openRow == it) openRow = null },
                onDelete = { pendingDelete = namespace },
            ) {
                OrderRow(
                    label = namespace,
                    interactive = !isDragging,
                    dragHandle = handle,
                    onClick = { viewModel.editValuesOf(namespace) },
                    moveUp = { viewModel.moveNamespace(index, index - 1) },
                    moveDown = { viewModel.moveNamespace(index, index + 1) },
                )
            }
        }
    }

    pendingDelete?.let { namespace ->
        ConfirmDeleteNamespaceDialog(
            namespace = namespace,
            tagCount = viewModel.tagCountIn(namespace),
            onDismiss = { pendingDelete = null },
            onConfirm = {
                pendingDelete = null
                viewModel.deleteNamespace(namespace)
            },
        )
    }
}

/**
 * 值层（某维度内的顺序 + 改名/合并/删除）。
 *
 * [namespace] 与 [values] 由调用方带进来而不是现读 state：退层动画期间
 * `state.editingValues` 已经清空，出场内容要能拿**上一份**数据把自己画出来。
 */
@Composable
private fun ValueLevel(
    namespace: String,
    values: List<String>,
    viewModel: TagOrderViewModel,
) {
    /** 待确认删除的标签；null = 没开确认框。 */
    var pendingDelete by remember { mutableStateOf<Tag?>(null) }

    /** 当前滑开的那一行（tag id）。同时只留一行开着。 */
    var openRow by remember { mutableStateOf<Any?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "调整「$namespace」内的顺序",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = "长按条目上下拖动排序；点标签改名/合并；向右滑开可删除。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        ReorderableList(
            items = values,
            itemKey = { it },
            onMove = viewModel::moveValue,
            modifier = Modifier.weight(1f),
        ) { value, index, isDragging, handle ->
            // 同名标签理论上不会出现（(namespace, normalizedValue) 唯一索引），
            // 但 values 是展示值列表，稳妥起见按值取第一条
            val tag = viewModel.findTag(namespace, value)
            SwipeToRevealDelete(
                rowKey = tag?.id ?: value,
                openRowKey = openRow,
                onRevealed = { openRow = it },
                onClosed = { if (openRow == it) openRow = null },
                onDelete = { tag?.let { pendingDelete = it } },
            ) {
                OrderRow(
                    label = "#$value",
                    interactive = !isDragging,
                    dragHandle = handle,
                    // 点整行 = 改名/合并（比小按钮好点中）
                    onClick = tag?.let { doomed -> { viewModel.startManaging(doomed) } },
                    onManage = tag?.let { doomed -> { viewModel.startManaging(doomed) } },
                    moveUp = { viewModel.moveValue(index, index - 1) },
                    moveDown = { viewModel.moveValue(index, index + 1) },
                )
            }
        }
    }

    pendingDelete?.let { doomed ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除「${doomed.value}」？") },
            text = {
                Text("它会从所有挂过它的记录上移除（记录本身保留）。删除后无法恢复。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = null
                        viewModel.deleteTag(doomed)
                    },
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("取消")
                }
            },
        )
    }
}

/**
 * 长按拖动排序的列表。
 *
 * 用 `sh.calvin.reorderable`（Apache-2.0）—— Compose 侧这个功能的事实标准，
 * 不再自研拖拽状态机。原因写在 `docs/HANDOFF.md` §5 与引入那次提交的正文里，
 * 一句话：这个功能的正确性同时依赖「数据到达时机 / LazyList 首项重锚 /
 * animateItem 的起始基准 / 手势生命周期」四件事，而这四者在 Compose 里没有
 * 显式同步手段。自研就必须自己维护「视觉坐标 vs 布局坐标」两套值，提交时的
 * 那次交接正是闪动的来源（2026-12-11 ~ 12-14 反复出现）。库只有一套坐标：
 * 拖动中实时改数据，`onMove` 是 suspend 的，返回前数据必须已更新。
 *
 * ## 三条不能省的约定（照库的文档）
 *
 * 1. `onMove` 里**同步**改数据，不要 `launch`。库在返回后等布局落定；异步改
 *    会让它在旧布局上继续算，被拖项就闪一下。
 * 2. `items(key = …)` 与 `ReorderableItem(key = …)` 必须用同一个 key。
 * 3. 不要在 `ReorderableItem` 里再套 `animateItem()`：库默认已应用
 *    （`animateItemModifier = Modifier.animateItem()`），重复应用会让非拖动项
 *    的让位位移叠两次。
 *
 * 边缘自动滚动、拖动中的位移、松手后的落位过渡都由库负责（它用
 * `previousDraggingItemKey` / `previousDraggingItemOffset` 让被拖项从手指位置
 * 平滑接到新槽位，这正是我们之前手写「两步提交」想达到的效果）。
 */
@Composable
private fun <T> ReorderableList(
    items: List<T>,
    itemKey: (T) -> Any,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 一行。`isDragging = true` 表示它正被按住拖动，此时点击与滑删都不该生效；
     * [handle] 是挂在这一行上的长按拖动句柄。
     */
    row: @Composable (item: T, index: Int, isDragging: Boolean, handle: Modifier) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    // 这个 lambda 每次重组都是新实例，而库只在首次 remember 时捕获它；
    // 走 rememberUpdatedState 保证换位时调用到的是最新那个
    val liveMove by rememberUpdatedState(onMove)

    /**
     * 上一次落点是不是首行（下标 0）。
     *
     * 只在下面 [SideEffect] 里读，**组合期不读**——所以写它不会引起重组，
     * 钉子恰好只会在「数据变了的那次组合」里落一次。
     */
    var landedOnTop by remember { mutableStateOf(false) }

    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        landedOnTop = to.index == 0
        // 同步改数据：库在 onMove 返回后等布局落定
        liveMove(from.index, to.index)
    }

    // 被拖项落到首行之后，把视口重新钉在顶部。
    //
    // **库自己钉不住**：它在改数据*之前*调 `requestScrollToItem`，而那个钉子只对
    // 「下一次测量」有效（清空 `lastKnownFirstItemKey`）。偏偏它当场就请求了一次
    // 测量，那次跑在数据到达组合之前、用的还是旧列表——测完 key 又被写回旧首项，
    // 钉子作废。随后 LazyList 按 key 重锚：旧首项还在，只是被挪到了下标 1，于是
    // 视口跟着下移一行，被拖到 0 的项整行滚出窗口。它一离开组合窗口，拖动句柄的
    // `DisposableEffect.onDispose` 就触发 `onDragStopped()`——真机表现是
    // 「手指没抬，条目自己松手、跳到第一个、页面错位」（2026-12-14 取证确认）。
    //
    // 所以要在**数据已经变了的那次组合**里重新钉一次：组合先于测量，钉子对紧接着
    // 的那次测量生效，视口留在顶部，被拖项不会被顶出去。
    //
    // 必须是 `SideEffect` 而不是 `LaunchedEffect`：后者是异步的，轮到它时这一帧
    // 已经测完了。`offset` 写 0 而不是读当前值——顶部唯一稳定的位置就是 (0, 0)，
    // 读到的非零 offset 只是动画滚动留下的中间值，照搬会把被拖项推到视口上方。
    //
    // 只处理首行这一种落点：其余落点 `to > first`（自动滚动时视口总比被拖项快一格），
    // 旧首项不动，本来就不会重锚。
    SideEffect {
        if (landedOnTop && listState.firstVisibleItemIndex == 0) {
            listState.requestScrollToItem(0, 0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(ROW_GAP),
    ) {
        itemsIndexed(items, key = { _, item -> itemKey(item) }) { index, item ->
            ReorderableItem(reorderState, key = itemKey(item)) { isDragging ->
                row(
                    item,
                    index,
                    isDragging,
                    // 长按满 500ms 才起拖（与全局一致），起拖给一次触觉确认
                    Modifier.longPressDraggableHandle(
                        onDragStarted = {
                            // 长按满 500ms 才起拖（与全局一致），起拖给一次触觉确认
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        },
                        onDragStopped = {
                            // 拖动结束（松手，或被回收打断）就撤销"落在首行"的标记，
                            // 否则之后任何一次重组都会把视口按回顶部
                            landedOnTop = false
                        },
                    ),
                )
            }
        }
    }
}

/** 一行：一张卡片，长按拖动、点击进入（或改名/合并）。 */
@Composable
private fun OrderRow(
    label: String,
    /** false = 拖动中：点击与无障碍操作都不生效。 */
    interactive: Boolean = true,
    /** 长按拖动句柄（库提供），挂在卡片上。 */
    dragHandle: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onManage: (() -> Unit)? = null,
    moveUp: () -> Unit,
    moveDown: () -> Unit,
) {
    // **这条链的结构必须恒定**：拖动一开始 [interactive] 就翻转，若结构随之增减
    // element（早先是条件性挂 `semantics` 与 `clickable`），Compose 会更新链上的
    // 节点，挂在同一条链上的拖动句柄随之失效——真机表现是"长按有触觉，但拖不动"
    // （2026-12-14）。所以语义与点击**始终挂**，只让 `enabled` 变。
    val base = Modifier
        .fillMaxWidth()
        .height(ROW_HEIGHT)
        .semantics {
            // 长按拖拽对读屏用户不可用，补「上移 / 下移」自定义操作：
            // 视觉上不占位置，TalkBack 里念得出来
            customActions = listOf(
                CustomAccessibilityAction("上移") { moveUp(); true },
                CustomAccessibilityAction("下移") { moveDown(); true },
            )
        }
        // 拖动中置 false：否则长按后原地松手会被当成点击，闪进下一层
        .clickable(enabled = interactive && onClick != null) { onClick?.invoke() }

    // 一行 = 一张卡片（与列表页的记录卡片同一套容器色），不再是一排"悬在黑底上的
    // 文字"——2026-10-03 反馈：条目要肉眼可见。
    Surface(
        shape = RoundedCornerShape(CARD_CORNER),
        color = CardDefaults.cardColors().containerColor,
        modifier = base.then(dragHandle),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
            )

            if (onManage != null) {
                TextButton(
                    onClick = onManage,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text("改名/合并", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** 滑开状态的锚点：关着 / 露着删除按钮。 */
private enum class RevealState { Closed, Open }

/**
 * Telegram 式的"滑开露出删除"容器。
 *
 * 整行向右拖（用户拍板的方向）：行内容右移，左边露出删除按钮；
 * 松手按位置/速度吸附到开或关。用 [AnchoredDraggable] 而不是 SwipeToDismiss——
 * 要的是"**露出来、等你点**"，不是"滑过头就消失"：删除会动数据，
 * 得让手指停一下、眼睛确认一下。
 *
 * 同时只留一行开着（[openRowKey] 由父级统一持有）：和 Telegram 一样，
 * 滑开新的一行会把上一行关上，屏幕上不会同时躺着一排删除按钮。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SwipeToRevealDelete(
    rowKey: Any,
    openRowKey: Any?,
    onRevealed: (Any) -> Unit,
    onClosed: (Any) -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val revealPx = with(density) { REVEAL_WIDTH.toPx() }
    val scope = rememberCoroutineScope()

    val state = remember(revealPx) {
        AnchoredDraggableState(
            initialValue = RevealState.Closed,
            anchors = DraggableAnchors {
                RevealState.Closed at 0f
                RevealState.Open at revealPx
            },
        )
    }

    // 规则一：自己滑开/关上就上报（父级据此记"谁开着"）。
    LaunchedEffect(state.settledValue) {
        if (state.settledValue == RevealState.Open) onRevealed(rowKey) else onClosed(rowKey)
    }

    // 规则二：只有父级**明确指定了别的行**开着，才关自己。
    //
    // 注意不能写成"我开着但父级没认领 = 关"——那是个竞态：滑开落定的瞬间
    // 父级的标记还没更新（真机上表现为"一露头就弹回去"）。
    // 判据必须是 openRowKey 有值且不是自己；null（没人在开）时什么都不做。
    LaunchedEffect(openRowKey) {
        if (openRowKey != null && openRowKey != rowKey && state.settledValue == RevealState.Open) {
            state.animateTo(RevealState.Closed)
        }
    }

    val offset = state.offset.takeIf { !it.isNaN() } ?: 0f

    Box(modifier = Modifier.fillMaxWidth()) {
        // 底层：左侧的删除按钮（露出的部分）
        TextButton(
            onClick = {
                scope.launch { state.animateTo(RevealState.Closed) }
                onDelete()
            },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(REVEAL_WIDTH),
            colors = ButtonDefaults.textButtonColors(
                contentColor = MaterialTheme.colorScheme.error,
            ),
        ) {
            Text("删除")
        }

        // 面层：行内容。拖动 + 跟手偏移。
        //
        // **offset 必须在 anchoredDraggable 之前（更外层）**：命中测试跟着
        // placement 走——写在里面的话，拖动层仍占着未平移的整行范围，
        // 把底下露出的删除按钮全盖住（视觉上按钮在、点它却没反应，真机实测）。
        //
        // **这里刻意不铺底色**：行内容自身是不透明的卡片（圆角）。早先铺了一层
        // 矩形底色来挡删除按钮，结果卡片圆角之外露出矩形的四个角——拖动时这一行
        // 被 zIndex 抬到邻行之上，那四个角就成了压在别人卡片上的"黑三角"
        // （2026-12-13 真机反馈）。卡片本身已经挡得住按钮，不需要这层。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offset.roundToInt(), 0) }
                // **不能按 isDragging 条件性挂这条手势**（早先那样做过）：拖动一开始
                // isDragging 翻转，链上少一个 element，整条行的手势节点被更新/重建，
                // 拖动句柄当场失效——真机表现是"长按有触觉，但拖不动"（2026-12-14）。
                // 横向手势与拖动本来就不抢：长按期间纵向由 handle 消费，横向由这里
                // 先到 slop，两者互斥。所以始终挂着。
                .anchoredDraggable(
                    state = state,
                    orientation = Orientation.Horizontal,
                    flingBehavior = AnchoredDraggableDefaults.flingBehavior(
                        state = state,
                        positionalThreshold = { totalDistance -> totalDistance * 0.5f },
                    ),
                ),
        ) {
            content()
        }
    }
}

/**
 * 删整个维度的确认框。
 *
 * **维度不是实体**（`tag.namespace` 就是维度本身），所以"删维度"只能是
 * "删光它下面的标签"——把数量报出来，用户才知道这一下会动多少条记录上的标签。
 * 记录本身不删，这一点也要说清楚，否则容易被读成"删记录"。
 */
@Composable
private fun ConfirmDeleteNamespaceDialog(
    namespace: String,
    tagCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("删除维度「$namespace」？") },
        text = {
            Text(
                if (tagCount > 0) {
                    "该维度下的 $tagCount 个标签会从所有挂过它们的记录上移除（记录本身保留）。删除后无法恢复。"
                } else {
                    "该维度下已经没有标签了。删除后无法恢复。"
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("删除")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

/**
 * 改名 / 合并对话框（标签管理）。
 *
 * 两件事在一个框里，因为它们是同一类动作：**这个标签的身份要不要变**——
 * 改成新名字（记录不动），或者并进同维度的另一个标签（引用转移、本标签消失）。
 *
 * 合并要**二次确认**：点候选只是选中，再点「确认合并」才真做——
 * 合并会删掉一个标签，没有撤销，和删记录同一个级别的动作。
 */
@Composable
private fun TagManageDialog(
    state: TagOrderUiState,
    viewModel: TagOrderViewModel,
) {
    val tag = state.managing ?: return

    AlertDialog(
        onDismissRequest = viewModel::cancelManaging,
        title = { Text("改名 / 合并「${tag.value}」") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 错误必须**贴着顶部**：放在内容末尾的话，候选一多就被挤出
                // 弹窗可视区（真机实测：点了"保存新名字"看着毫无反应）
                ErrorLine(state.error)

                val pending = state.pendingMerge
                if (pending != null) {
                    // 二次确认页
                    Text(
                        text = "把「${tag.value}」合并到「${pending.value}」？" +
                            "引用它的记录会改挂到「${pending.value}」，本标签被删除。这一步无法撤销。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text(
                        text = "改名：只换名字，引用它的记录不受影响。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = state.renameInput,
                        onValueChange = viewModel::onRenameInputChange,
                        label = { Text("新名字") },
                        singleLine = true,
                    )
                    TextButton(onClick = viewModel::submitRename) {
                        Text("保存新名字")
                    }

                    if (state.mergeCandidates.isNotEmpty()) {
                        HorizontalDivider()
                        Text(
                            text = "合并到同维度的其他标签（引用转移、本标签删除）：",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        state.mergeCandidates.forEach { target ->
                            TextButton(onClick = { viewModel.askMergeInto(target) }) {
                                Text("#${target.value}")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val pending = state.pendingMerge
            if (pending != null) {
                TextButton(onClick = viewModel::confirmMerge) {
                    Text("确认合并")
                }
                TextButton(onClick = viewModel::cancelPendingMerge) {
                    Text("返回")
                }
            } else {
                TextButton(onClick = viewModel::cancelManaging) {
                    Text("关闭")
                }
            }
        },
    )
}

// =====================================================================
// 可调布局参数（手调区）
// =====================================================================

/** 维度层 ⇄ 值层切换动画的时长。太慢像卡住，太快看不出是"退了一层"。 */
private const val LEVEL_SLIDE_MS = 260

/** 行高。**固定值**：拖动位移靠它换算成"跨了几行"，改它要一起改 [ROW_GAP]。 */
private val ROW_HEIGHT = 48.dp

/** 行间距。与行高一起构成"步距"（拖动的量化单位）。 */
private val ROW_GAP = 8.dp

/** 滑开后露出的删除按钮宽度。 */
private val REVEAL_WIDTH = 96.dp
