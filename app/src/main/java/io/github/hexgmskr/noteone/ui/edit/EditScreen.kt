package io.github.hexgmskr.noteone.ui.edit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.hexgmskr.noteone.ui.common.CheckCurve
import io.github.hexgmskr.noteone.ui.common.ErrorLine
import io.github.hexgmskr.noteone.ui.common.MorphGeometry
import io.github.hexgmskr.noteone.ui.common.MorphGlyph
import io.github.hexgmskr.noteone.ui.common.MorphTiming
import io.github.hexgmskr.noteone.ui.common.TagChipModel
import io.github.hexgmskr.noteone.ui.common.TagRow
import io.github.hexgmskr.noteone.ui.common.dismissKeyboardOnTap
import io.github.hexgmskr.noteone.ui.common.morphFrameAt
import io.github.hexgmskr.noteone.ui.common.toChipGroups
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * 新建 / 编辑记录页（同一套 UI，靠 [EditViewModel.isEditing] 区分标题与保存语义）。
 *
 * 「粘贴」是**用户主动点击**触发的前台剪贴板读取，不做后台自动监听——
 * Android 10+ 起后台读剪贴板受限，且自动读会打扰用户（spec 7.3）。
 *
 * **页面没有「取消」按钮**（2026-12-06 用户定）：退出走系统返回手势/返回键，
 * 由 MainActivity 的返回栈弹栈处理，和原来的 onBack 是同一个出口。
 * 保存收进顶栏右上角的对号，页面下方不再留任何操作元素——标签再多也挡不住操作。
 */
@Composable
fun EditScreen(
    viewModel: EditViewModel,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()
    val clipboardManager = LocalClipboardManager.current

    // 保存成功后返回列表。用 LaunchedEffect 确保只触发一次
    LaunchedEffect(state.saved) {
        if (state.saved) {
            viewModel.onSavedConsumed()
            onSaved()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // ---- 顶栏：固定，不参与滚动（2026-12-06 用户定）----
        //
        // 原来标题与「取消 / 保存」都在滚动容器里：标签一多，保存要一路滑到底才
        // 够得着。改成「标题钉住 + 保存收成右上角对号 + 取消删掉」之后，页面
        // 下方不再有任何操作元素（系统返回手势负责退出），标签再长也不挡事。
        //
        // **只钉标题这一行**：标签面板必须留在滚动区里——它是内容框行数判定的
        // 测量对象（onSizeChanged），挪出来会改变它拿到的约束，判定就废了。
        EditTopBar(
            title = if (viewModel.isEditing) "编辑记录" else "新建记录",
            isSaving = state.isSaving,
            canSave = state.canSave,
            onSave = viewModel::save,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                // 点空白收键盘只铺在滚动区：顶栏里有可点的图标，
                // detectTapGestures 铺到它上面会跟图标的点击抢事件。
                .dismissKeyboardOnTap()
                .padding(horizontal = PAGE_PADDING)
                .verticalScroll(rememberScrollState())
                .padding(bottom = PAGE_PADDING),
            // 不用 spacedBy：标签区上方要单独收一档（TAG_SECTION_GAP），其余区块
            // 之间保持 SECTION_GAP。间距逐个显式给，这种"某一处要例外"的需求
            // 才不会逼着去改全局值。
        ) {
            // 「粘贴」并入文本框，不单独占一行。
            //
            // 单独一行的粘贴按钮「显示效果大于功能重要程度」——它只是输入的一个
            // 快捷方式，却把下面的标签区整体往下挤。
            //
            // 用 trailingIcon 而不是叠在框上：Material 会为它预留内边距，文字永远
            // 不会压到按钮；自己叠一层则要手算留白，文本一长就撞上。
            // 代价是它落在右上而非右下（多行框的 trailingIcon 位置由 Material 决定），
            // 权衡下来「不占行 + 无碰撞」比「精确到右下角」更值。
            //
            // ---- 内容框行数：进页面时按标签区高度定一次，不再跟「新建标签」联动 ----
            //
            // 2026-12-06 用户定：解开原来与「新建标签」展开态的伸缩（那时是为了给
            // 展开的表单腾竖向空间），改成**首屏一次判定**：
            //   · 待选标签区高过 [TAG_AREA_TALL_THRESHOLD] → 矮框（2 行），空间让给标签
            //   · 未超过 → 高框（4 行），占住视野，标签少时不至于显得空
            //
            // 为什么不做成持续联动：展开/收起是低频动作，而"标签多不多"进页面就定了。
            // 持续联动会让内容框在每次点加号时都跟着动，反过来干扰输入。
            //
            // 判定必须同时满足「标签已载入」与「量到高度」：首帧 existingTags 还是
            // 空表（[EditUiState.existingTagsLoaded] = false），那时标签区只有标题行
            // 那么高，会把"标签很多"误判成"一个都没有"。
            val tagAreaThresholdPx =
                with(LocalDensity.current) { TAG_AREA_TALL_THRESHOLD.roundToPx() }

            // 初始值取**高框**：标签少的人首帧就是最终形态，一次都不跳；标签多的
            // 人会在数据到位时从 4 收到 2。收缩比反向的"长高"更不突兀——页面正在
            // 长满，内容框往下让一点，看着像给标签腾地方；而长高像页面自己跳了一下
            // （2026-12-06 用户选定这个方向）。
            //
            // 实测这个收缩**看不见**，但原因不是"太快"，是它落在进场动画的盲区里
            // （小米 14 / 99 个标签 / release）：
            //   点击后  22ms  findAll 返回（14ms）
            //           51ms  4 → 2 生效，标签区实测 547dp
            //          147ms  进场动画跑到 35%，内容才开始淡入（MORPH_CONTENT_START）
            // 收缩比"这一屏出现任何内容"早约 96ms，那几帧整页 alpha=0。
            // 余量 = 96ms：标签量涨到让 findAll 慢过这个值，收缩就会露出来。
            var contentLines by remember { mutableIntStateOf(CONTENT_LINES_TALL) }

            /** 按标签区高度定内容框行数。标签未载入前不判——那时高度只有标题行。 */
            fun applyContentLines(heightPx: Int) {
                if (!state.existingTagsLoaded || heightPx <= 0) return
                contentLines = contentLinesForTagArea(heightPx, tagAreaThresholdPx)
            }

            // 标签区高度一变就重算，而不是「判定一次锁死」。
            //
            // 锁死过一版，是错的：existingTagsLoaded 翻 true 的那一刻，标签区还没
            // 重新布局，量到的仍是标题行高度（约 24dp），于是把"二十行标签"判成
            // "标签少"并永久锁定，之后高度涨到上千 dp 也不再判（2026-12-06 实测）。
            // 跟随高度后，数据到位那次布局会重新判一次，结果才对。
            //
            // 代价：增删标签时内容框会跟着变一次。这是"标签多不多"这个事实的如实
            // 反映，不是动画——和原来跟「新建标签」展开联动是两件事。
            //
            // 无标签时高度不会变（没有 chip 可增删），onSizeChanged 不再回调，
            // 所以载入完成时补判一次。
            LaunchedEffect(state.existingTagsLoaded) {
                if (state.existingTagsLoaded && state.existingTags.isEmpty()) {
                    contentLines = CONTENT_LINES_TALL
                }
            }

            OutlinedTextField(
                value = state.content,
                onValueChange = viewModel::onContentChange,
                modifier = Modifier.fillMaxWidth(),
                // 行数钉死（min == max）：内容多了在框内滚动，框本身永不变高。
                minLines = contentLines,
                maxLines = contentLines,
                label = { Text("内容（链接或文本）") },
                placeholder = { Text("粘贴或输入要归档的内容") },
                trailingIcon = {
                    // 前台读剪贴板：只在用户点击时读，符合 Android 限制。
                    //
                    // 图标化（2026-12-06 用户定）：文字「粘贴」在框里比图形抢眼，
                    // 而它只是输入的一个快捷方式——剪贴板图标已经说明"从剪贴板拿"。
                    Box(
                        modifier = Modifier
                            .size(IN_FIELD_TOUCH)
                            .bareClickable {
                                viewModel.onPaste(clipboardManager.getText()?.text)
                            }
                            .semantics { contentDescription = "粘贴" },
                        contentAlignment = Alignment.Center,
                    ) {
                        PasteGlyph(
                            modifier = Modifier.size(ICON_GLYPH),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )

            // 标签区上沿 4dp、标题行下方 2dp（2026-12-06 用户定）。
            Spacer(Modifier.height(TAG_SECTION_GAP))
            TagPanel(
                state = state,
                viewModel = viewModel,
                // 内容框行数由**折叠态**高度决定（TagPanel 内部已扣掉展开的表单），
                // 见上面的首屏判定。
                onFoldedHeight = { applyContentLines(it) },
            )

            // 页面到此为止：错误提示在标签面板顶部，操作在顶栏（见 EditTopBar）。
        }
    }
}

/**
 * 编辑页顶栏：标题 + 保存对号，不参与滚动。
 *
 * 行高由对号的触控盒（[SAVE_TOUCH]）决定，比标题行高；下方间距
 * [TOP_BAR_BOTTOM_GAP] 补回来的那几 dp 就是差值，让整屏内容的起点与
 * "标题还在滚动区里"时几乎一致，不至于一进来就少了可用高度。
 */
@Composable
private fun EditTopBar(
    title: String,
    isSaving: Boolean,
    canSave: Boolean,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = PAGE_PADDING, end = PAGE_PADDING, top = PAGE_PADDING)
            .padding(bottom = TOP_BAR_BOTTOM_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        SaveAction(isSaving = isSaving, canSave = canSave, onClick = onSave)
    }
}

/**
 * 顶栏保存键：一枚静态对号，颜色跟状态走。
 *
 * **不做「保存中转圈」**（2026-12-06 用户定）：点下去就退回上一页，那圈转不完
 * 就被切走了，只会让图标闪一下。真正需要"转一圈再回来"的反馈放在标签的
 * 添加上（见 [AddTagGlyph]），那里动作留在原地、看得见结果。
 *
 * 不可保存时（内容为空）对号降到 38%：不隐藏、只变灰，位置保持稳定；
 * 保存进行中保持主色（`canSave` 此刻已经是 false），避免灰一下再跳回来。
 */
@Composable
private fun SaveAction(isSaving: Boolean, canSave: Boolean, onClick: () -> Unit) {
    val tint = if (canSave || isSaving) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
    }
    Box(
        modifier = Modifier
            .padding(end = ICON_AXIS_INSET - SAVE_TOUCH / 2)
            .size(SAVE_TOUCH)
            .bareClickable(enabled = canSave, onClick = onClick)
            .semantics { contentDescription = "保存" },
        contentAlignment = Alignment.Center,
    ) {
        CheckGlyph(modifier = Modifier.size(SAVE_GLYPH), tint = tint)
    }
}

/**
 * 图标钮的点击：**不要涟漪**。
 *
 * 2026-12-06 用户定：图标按下时浮出一个圆圈，把"一枚细线图形"变成"一枚图形 +
 * 一个圆"，反而破了简洁。这几个图标都是单次触发的小动作（粘贴、添加、保存、
 * 展开标签表单），点下去的反馈由动作本身给出（内容出现、表单展开、页面退出），
 * 不需要水波纹再报一次"你点到了"。
 *
 * 只对这四个图标生效，不动全局 `LocalIndication`——chip、按钮、多选态仍保留
 * 涟漪，那里需要"按下去有反应"的确认。
 */
@Composable
private fun Modifier.bareClickable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        onClick = onClick,
    )
}

/**
 * 图标按钮的点击区：**不要涟漪**。图形在盒子正中，两者同心（曾经的
 * `offset` 只挪图形不挪点击区，按下时圆圈与图形偏心，2026-12-06 修掉）。
 *
 * 盒子宽度是各个图标自己的事（[SAVE_TOUCH] / [PANEL_TOGGLE_TOUCH] /
 * [IN_FIELD_TOUCH]），横向位置由 `ICON_AXIS_INSET − 盒宽/2` 反推。
 */

/**
 * 对号：一笔画出的折线，圆头圆角，线宽同 [ICON_STROKE]。
 *
 * **必须一笔（Path + Stroke）而不是两段 drawLine**：两段的圆头端点在拐点会
 * 重叠，同一个颜色盖两遍，抗锯齿边缘被二次合成，拐点就比别处深一块
 * （2026-12-06 真机反馈"对号下面的拐点颜色不一样，比整体突出"）。
 * 单笔描边只合成一次，颜色是平的；`join = Round` 顺带把硬拐角磨圆。
 *
 * 不引 material-icons 的理由同 [PlusMinusToggle]：Filled 图标是实心面，
 * 和这里描边的加减号摆在一屏里，一个像粗字重、一个像细线。
 */
@Composable
private fun CheckGlyph(modifier: Modifier = Modifier, tint: Color) {
    Canvas(modifier) {
        val stroke = ICON_STROKE.toPx()
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.14f, h * 0.54f)
            lineTo(w * 0.40f, h * 0.80f)
            lineTo(w * 0.88f, h * 0.22f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * 值输入框尾部的「添加」键。
 *
 * 颜色跟「能不能加」走，和顶栏保存对号同一套逻辑（2026-12-06 用户定）：
 * 不可加时降到 38% 灰，可加时主色。**转圈期间保持主色**——那一刻输入框刚被
 * 清空、`canAdd` 已经变 false，不特殊处理的话图标会边转边褪成灰。
 *
 * **但点击不禁用**（和顶栏保存不同）：空输入时点一下会给出具体原因
 * （"维度名不能为空" / "标签值不能为空"），这比一个点不动的灰图标有用。
 * 顶栏保存没有这种话可说，那边才靠禁用挡。
 */
@Composable
private fun AddTagIconButton(
    canAdd: Boolean,
    spinning: Boolean,
    onClick: () -> Unit,
) {
    // 颜色**不跟 `spinning` 硬切**：morph 播完那一帧若直接从主色跳到灰，
    // 就是一次肉眼可见的颜色跳变（2026-12-09 用户真机反馈）。
    //
    // 但也不能在动画过程中褪——对号到位是这次动画的视觉锚点，那时变灰会
    // 削弱它。所以：动画期间 target 恒为主色，`spinning` 落下之后才开始渐隐。
    //
    // `animateColorAsState` 会保存当前中间值，所以这层渐变**可被打断**：
    // 用户开始打字（`canAdd` 翻 true）时，颜色从当前位置平滑转回主色，
    // 不会先跳到底再亮起。颜色只参与绘制，不影响任何交互逻辑。
    val tint by animateColorAsState(
        targetValue = if (canAdd || spinning) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        },
        animationSpec = tween(TINT_FADE_MS, easing = LinearOutSlowInEasing),
        label = "tagAddTint",
    )
    Box(
        modifier = Modifier
            .size(IN_FIELD_TOUCH)
            .bareClickable(onClick = onClick)
            .semantics { contentDescription = "添加标签" },
        contentAlignment = Alignment.Center,
    ) {
        // 对号 ⇄ 加载圈：**路径变形**，不是两枚图形淡入淡出交接。
        //
        // 走过的弯路（2026-12-06）：早先让对号的折线逐点插值成圆弧，折角被拉成
        // 圆弧采样点时线段互相穿过，看着像线条翻转。那是"没有路径可依附"的插值。
        //
        // 现在整条线始终依附在一条复合路径上，只移动窗口两端（tail / head）——
        // 线在路径上爬，形状不可能自交，两端还能各自带速度曲线。
        if (spinning) {
            MorphAddGlyph(tint = tint)
        } else {
            CheckGlyph(modifier = Modifier.size(ICON_GLYPH), tint = tint)
        }
    }
}

/**
 * 「添加」键的 morph 图标：对号 → 加载圈 → 对号，全程 768ms。
 *
 * `turns = 0`：添加只是"完成"反馈，没有等待态，不该转整圈——Spin 段只补
 * 241.9° 基础角（把弧头送到 L 才能拐弯）。
 *
 * 时间轴用 `withFrameNanos` 推进。一轮结束后 [morphFrameAt] 走 Rest 分支
 * （u ≥ 1 不经过 sin），停在精确的对号上，正好接上 `spinning = false`。
 */
@Composable
private fun MorphAddGlyph(tint: Color) {
    var elapsed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) elapsed += (now - last) / 1_000_000f
                last = now
            }
        }
    }
    MorphGlyph(
        frame = morphFrameAt(
            elapsedMs = elapsed.roundToInt(),
            turns = 0,
            curve = CheckCurve.Spring,
        ),
        // 画布 = 目标图形 ÷ SCALE（MorphGlyph 内部按 0.88 内缩）。
        // 不这么算，动画里的对号只有 11.72dp，而静止态 [CheckGlyph] 是 13.32dp，
        // 点下去会缩一下、动画结束又长回来（2026-12-09 真机反馈"变灰时大一圈"）。
        modifier = Modifier.size(ICON_GLYPH / MorphGeometry.SCALE),
        tint = tint,
    )
}

/**
 * 剪贴板图标：描边的板面 + 实心的夹子。
 *
 * 夹子压在板面上边、用实心——这是这个图标的通行读法；两块都描边的话，
 * 在 18dp 上会糊成一团。
 */
@Composable
private fun PasteGlyph(modifier: Modifier = Modifier, tint: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = ICON_STROKE.toPx()
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.20f, h * 0.18f),
            size = Size(w * 0.60f, h * 0.74f),
            cornerRadius = CornerRadius(w * 0.10f),
            style = Stroke(width = stroke),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.36f, h * 0.06f),
            size = Size(w * 0.28f, h * 0.20f),
            cornerRadius = CornerRadius(w * 0.05f),
        )
    }
}

/**
 * 标签面板（spec 7.3），三层：
 *
 *  1. **选已有** —— 按维度隐式分组陈列，点 chip 选中/取消
 *  2. **新建** —— 入口是「标签」标题行右侧的「+ / −」，展开后是维度 + 值
 *     两个输入框，夹在「已选区 ⇄ 待选区」那条分隔线里（见 [TagCreatorForm]）
 *  3. **模糊匹配** —— 值输入框下面列出归一化匹配到的已有标签，点一下选中
 *
 * 2 与 3 的顺序就是用户的操作顺序：先想"要不要建新的"，建的时候顺便被提示
 * "这个其实已经有了"。新建区在待选 chips **上方**，标签再多也不会被推出屏幕。
 *
 * **不显示维度名**（见 [io.github.hexgmskr.noteone.data.entity.toCompactDisplay]）：
 * 维度归属靠分组间距暗示。维度名只在新建区的输入框里露出——那正是
 * 「定义分类体系」的场合。
 */
@Composable
private fun TagPanel(
    state: EditUiState,
    viewModel: EditViewModel,
    modifier: Modifier = Modifier,
    /** 折叠态高度（总高 − 展开的表单高）。内容框行数只跟这个走。 */
    onFoldedHeight: (Int) -> Unit = {},
) {
    // 展开的「新建标签」表单会临时把面板撑高，但那是"正在填"，不是"标签多"。
    //
    // 2026-12-09 用户真机反馈：按加号展开表单，内容框从 4 行跳到 2 行——
    // 因为原来量的是**整个面板**，表单撑高被当成了"标签变多"。
    //
    // 现在用总高减表单高，得到与展开无关的折叠态高度。阈值语义不变，
    // 而且展开/收起动画期间两个量同步变化，差值稳定，不会逐帧抖。
    var formHeight by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier.onSizeChanged { size ->
            onFoldedHeight((size.height - formHeight).coerceAtLeast(0))
        },
    ) {
        // 间距不用 Column 的统一 spacedBy——面板里「chip 行 / 分隔线」之间要紧凑（PANEL_GAP），
        // 「新建标签」表单内部自成一套（TAG_FORM_GAP），一个值伺候不了两处。
        // 标题行右侧常驻「+ / −」开关（2026-12-06 用户两轮改版）。
        //
        // 第一轮：原来「+ 新建」挂在备选区末尾，标签一多就被推出屏幕，得滑到底
        // 才点得到。移到标题行后，位置只跟「标签区顶部」绑定，不随标签数量下移。
        // 第二轮：文字按钮改成加减号图标——标题行是标题的地盘，文字按钮会和
        // 「标签」抢视觉权重；图标只占一个符号位，而加/减本身就是「展开/收起」
        // 最省字的表达。
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("标签", style = MaterialTheme.typography.titleMedium)
            PlusMinusToggle(
                expanded = state.isTagCreatorExpanded,
                onClick = {
                    if (state.isTagCreatorExpanded) viewModel.collapseTagCreator()
                    else viewModel.expandTagCreator()
                },
            )
        }

        // 标题行下方 2dp（上 4 下 2，2026-12-06 用户定）。
        //
        // 比上沿更紧：标题行是这一组的表头，贴着下面的 chip / 分隔线看，才像
        // 「表头属于它下面这组」；与上方的区块间距拉开差别。
        Spacer(Modifier.height(TAG_HEADER_GAP))

        // 已选草稿——连续排布，维度间用小空隙暗示分组，点一下移除
        if (state.tags.isNotEmpty()) {
            TagRow(
                groups = state.sortedTags.toChipGroups({ it.namespace.trim() }) { draft ->
                    TagChipModel(label = "#${draft.value}", selected = true) {
                        viewModel.removeTag(draft)
                    }
                },
            )
            // 草稿行 → 横线仍用面板内间距：横线是面板内的分隔，不是区块边界。
            Spacer(Modifier.height(PANEL_GAP))
        }

        // 上分隔线：展开新建区时它「一分为二」，两行输入框从中间拉出来
        // （2026-12-06 用户改版）。
        //
        // 原来表单挂在**待选标签之后**：标签一多就被推到屏幕外，键盘弹起后
        // 输入框和「+ 添加标签」按钮还会同时被遮住，必须先收键盘才能点。
        // 挂到分隔线上以后，位置只跟「已选区 / 待选区的交界」绑定，与标签
        // 数量无关，键盘也够不着它。
        HorizontalDivider()

        TagCreatorForm(
            state = state,
            viewModel = viewModel,
            // 把表单自身高度报给 TagPanel，用于从总高里扣掉——
            // 展开它只是"正在填"，不该被算成"标签变多"。
            modifier = Modifier.onSizeChanged { formHeight = it.height },
        )

        // 错误提示放在面板里，而不是页面底部。
        //
        // 三种错误（维度/值非法、剪贴板为空、保存失败）都发生在内容框与标签
        // 面板之间，放这里离出事的位置最近；放页面底部的话，标签一多就得
        // 滚很远才看得到（2026-12-06 随之移上）。
        if (state.error != null) {
            Spacer(Modifier.height(PANEL_GAP))
            ErrorLine(state.error)
        }

        Spacer(Modifier.height(PANEL_GAP))

        // 第一层：已有标签，按维度隐式分组
        //
        // 空态提示只在「既没有已有标签、也还没加草稿」时出现。
        // 用户刚建好第一条草稿时不该再跟一句「还没有标签」——
        // 眼前就摆着 chip，那句话只会让人怀疑刚才那下是不是没生效。
        if (state.existingTags.isEmpty() && state.tags.isEmpty()) {
            Text(
                text = "还没有标签。点「标签」右侧的 + 填「维度 + 值」，就能建第一个。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            TagRow(
                groups = state.existingByNamespace.map { group ->
                    group.tags.map { tag ->
                        TagChipModel(
                            label = "#${tag.value}",
                            selected = state.isSelected(tag),
                            onClick = { viewModel.toggleExisting(tag) },
                        )
                    }
                },
            )
        }

    }
}

/**
 * 新建标签表单：维度 + 值两行，夹在标签区的分隔线之间。
 *
 * 2026-12-06 用户改版。原来它挂在**待选标签之后**——标签一多就被推出屏幕，
 * 键盘弹起后输入框和「+ 添加标签」按钮还会同时被遮住，必须先收键盘才点得到。
 * 现在夹在「已选区 ⇄ 待选区」那条分隔线里，首尾各一条线：展开时上下分开、
 * 收起时下条随块缩回，读起来就是"一条线一分为二、再合回去"。
 *
 * 「新建标签」四个字删了：位置本身已经说明这块是什么，标题只会白占一行。
 * 「添加」也收进值输入框的尾部，不再单独占一行——添动作紧贴它作用的那个框。
 *
 * 键盘上按「完成」等同点「添加」：连着建同一个维度的多个值时不用回手点按钮。
 * 维度输入框的"下一项"交给 Compose 默认的焦点下移，不为它单独写键盘动作。
 */
@Composable
private fun TagCreatorForm(
    state: EditUiState,
    viewModel: EditViewModel,
    modifier: Modifier = Modifier,
) {
    // 「添加」那一刻图标的转圈状态（对号 ⇄ 转圈箭头）。
    //
    // 放在表单这一层而不是图标内部：框尾的对号和键盘上的「完成」是同一个动作，
    // 两处都要播，状态就必须提到两者之上。
    var spinning by remember { mutableStateOf(false) }

    /**
     * 添加一条标签，**成功才播动画**。
     *
     * 失败（维度/值为空、重复）时给的是错误提示，这时候转圈会读成"加上了"，
     * 所以只在 [EditViewModel.addTagFromInputs] 返回 true 时启动。
     */
    fun submit() {
        if (!viewModel.addTagFromInputs()) return
        spinning = true
    }

    // 等一轮 morph 播完再收起（Enter 240 + Spin 228 + Exit 300 = 768ms）：
    // 动画本身是"正在加"的反馈，提前切回对号会看着像没做完。
    LaunchedEffect(spinning) {
        if (spinning) {
            delay(MorphTiming.totalMs(turns = 0).toLong())
            spinning = false
        }
    }

    AnimatedVisibility(
        visible = state.isTagCreatorExpanded,
        modifier = modifier,
        enter = expandVertically(tween(PANEL_ANIM_MS)) + fadeIn(tween(PANEL_ANIM_MS)),
        exit = shrinkVertically(tween(PANEL_ANIM_MS)) + fadeOut(tween(PANEL_ANIM_MS)),
    ) {
        // 一整个 Column 当一个布局单元：直接摆一串并列子节点会被叠在同一位置
        // （2026-10-03 真机踩过：分隔线、输入框、按钮叠成一坨）。
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(TAG_FORM_GAP))
            OutlinedTextField(
                value = state.namespaceInput,
                onValueChange = viewModel::onNamespaceChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("维度（如「长度」「主题」「手法」）") },
                placeholder = { Text("这条标签属于哪个维度") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            )

            Spacer(Modifier.height(TAG_FORM_GAP))
            OutlinedTextField(
                value = state.valueInput,
                onValueChange = viewModel::onValueChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("值") },
                placeholder = { Text("输入时会提示已有标签") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = { submit() },
                ),
                // 「添加」贴着它作用的那个框，不再另起一行。
                //
                // 用对号而不是加号：面板右上那个加号已经是"展开/收起"，再来一个
                // 加号会让人猜哪个才是"加进去"；而"确认这一条"本来就是对号的语义。
                // 和顶栏的保存对号同形不同色：这里是主色小号（局部提交），
                // 顶栏是主色大号（提交整页）。
                trailingIcon = {
                    AddTagIconButton(
                        canAdd = state.canAddTag,
                        spinning = spinning,
                        onClick = { submit() },
                    )
                },
            )

            // 第二层：模糊匹配提示
            if (state.suggestions.isNotEmpty()) {
                Spacer(Modifier.height(TAG_FORM_GAP))
                Column(verticalArrangement = Arrangement.spacedBy(TAG_FORM_GAP)) {
                    Text(
                        text = "已有这些，点一下直接选中：",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TagRow(
                        groups = listOf(
                            state.suggestions.map { tag ->
                                TagChipModel(
                                    label = "#${tag.value}",
                                    selected = state.isSelected(tag),
                                    onClick = { viewModel.toggleExisting(tag) },
                                )
                            },
                        ),
                    )
                }
            }

            Spacer(Modifier.height(TAG_FORM_BOTTOM_GAP))
            // 下分隔线：和下面对称。收起时随块一起缩上去，与上条重合。
            HorizontalDivider()
        }
    }
}

/**
 * 「新建标签」开关：折叠态画「+」，展开态画「−」。
 *
 * 用同一枚图标切态而不是换两个图标：竖线淡出就是减号，和下方表单的展开共用
 * 同一个时长（[PANEL_ANIM_MS]），看起来是一次连贯的形变。
 *
 * 没有引入 material-icons-extended：Compose core 的图标集合里有 Add、没有
 * Remove，两者分属不同包时线条粗细和端点会不齐。自绘一条 2dp 圆头线，加减
 * 共用同一笔，视觉上不打架，也不给依赖表加一项。
 */
@Composable
private fun PlusMinusToggle(expanded: Boolean, onClick: () -> Unit) {
    val verticalAlpha by animateFloatAsState(
        targetValue = if (expanded) 0f else 1f,
        animationSpec = tween(PANEL_ANIM_MS),
        label = "plusVertical",
    )
    val tint = MaterialTheme.colorScheme.onSurfaceVariant

    // 触控盒比图形大一圈：图形只有 18dp，手指按不准。
    // 右侧内边距把它的中心推到 [ICON_AXIS_INSET] 这条竖线上，与顶栏对号、
    // 输入框尾部两个图标对齐。
    Box(
        modifier = Modifier
            .padding(end = ICON_AXIS_INSET - PANEL_TOGGLE_TOUCH / 2)
            .size(PANEL_TOGGLE_TOUCH)
            .bareClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(PANEL_TOGGLE_GLYPH)) {
            val stroke = PANEL_TOGGLE_STROKE.toPx()
            val from = size.width * GLYPH_MARGIN_RATIO
            val to = size.width * (1f - GLYPH_MARGIN_RATIO)
            val mid = size.height / 2f

            drawLine(
                color = tint,
                start = Offset(from, mid),
                end = Offset(to, mid),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            if (verticalAlpha > 0f) {
                drawLine(
                    color = tint.copy(alpha = verticalAlpha),
                    start = Offset(size.width / 2f, from),
                    end = Offset(size.width / 2f, to),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

// =====================================================================
// 可调布局参数（编辑页）
//
// 想手调编辑页观感，改这里就够了，不用翻到 Composable 里找魔法数字。
// 改完 `./gradlew :app:assembleDebug` 重新装即可看到效果。
//
// 标签 chip 的观感参数（间距/圆角/内边距/字号/触控盒）不在这里——
// 那些是编辑页与列表页筛选条共用的，见 `ui/common/TagChips.kt`。
// =====================================================================

/** 页面四周留白。调大整体更松，调小更挤。 */
private val PAGE_PADDING = 16.dp

/** 标题与内容框之间、各区块之间的纵向间距。 */
private val SECTION_GAP = 12.dp

/**
 * 标签区的呼吸间距：内容框 → 标签标题行。
 *
 * 2026-12-06 用户定：上 4、下 2（下方见 [TAG_HEADER_GAP]）。原来是上沿 12dp、
 * 标题行下方 8dp / 4dp，标题看着浮在面板上面；先试 8 仍偏大，收到 4。
 *
 * 值与 [PANEL_GAP] 相同但**不复用**：这个管「标签区与邻居」，那个管「面板内部」，
 * 将来调其中一处不该连带另一处。
 */
private val TAG_SECTION_GAP = 4.dp

/** 标签标题行与下方内容（chip / 分隔线）的间距。比上沿 [TAG_SECTION_GAP] 更紧。 */
private val TAG_HEADER_GAP = 2.dp

/**
 * 待选标签区高度的阈值：超过它，内容框按矮框加载。
 *
 * 量的是**标签面板折叠态的整个高度**，含标题行（24dp）与分隔线（约 5dp）——
 * 调这个值时先减掉约 30dp 才是纯 chip 部分的高度。默认 128dp ≈ 两行半 chip。
 */
private val TAG_AREA_TALL_THRESHOLD = 128.dp

/** 内容框行数：标签区高过阈值时用矮框，把竖向空间让给标签。 */
private const val CONTENT_LINES_SHORT = 2

/** 内容框行数：标签区未超过阈值时用高框，占住视野、页面不至于空。 */
private const val CONTENT_LINES_TALL = 4

/**
 * 内容框行数判定：标签区高过阈值就用矮框，否则用高框。
 *
 * 抽成纯函数是为了让 JVM 单测能直接覆盖边界，不必在界面里量像素
 * （判定规则见 [ContentLinesTest]）。
 */
internal fun contentLinesForTagArea(tagAreaHeightPx: Int, thresholdPx: Int): Int =
    if (tagAreaHeightPx > thresholdPx) CONTENT_LINES_SHORT else CONTENT_LINES_TALL

/**
 * 标签面板内的紧凑纵向间距：标题 / 标签行 / 分隔线 / 新建入口之间。
 *
 * chip 的触控盒在视觉之外还有一圈留白（见 TagChips.CHIP_MIN_TOUCH），
 * 观感上的「行距」是「这个值 + 盒子那圈留白」，所以它比 [SECTION_GAP] 小得多。
 * 调大更松，调小更挤；调到 0.dp 也不会贴死，盒子那圈留白还在。
 */
private val PANEL_GAP = 4.dp

/**
 * 「新建标签」区展开/收起的动画时长。
 *
 * 两个状态（入口按钮 ⇄ 整个表单）用同一时长，纵向伸缩才是同步的——
 * 一个快一个慢会让首尾互相等待，看着像卡了一下。
 */
private const val PANEL_ANIM_MS = 200

/**
 * 新建标签表单的纵向间距：上分隔线↔维度框、维度框↔值框、值框↔匹配提示。
 *
 * 2026-12-06 用户两轮调：先按「值框↔下分隔线」那档统一到 6，看下来仍偏松，
 * 于是把**上半部分**收到 4 —— 表单贴着上分隔线开始，一进来就先看到两个框。
 */
private val TAG_FORM_GAP = 4.dp

/**
 * 表单下沿与下分隔线的间距。
 *
 * 比 [TAG_FORM_GAP] 松一倍：下分隔线是「表单 ⇄ 待选 chip」的分界，
 * 这条线以上是"在造标签"，以下是"已有标签"，留一点空把两者分开
 * （2026-12-06 用户定：在 6 的基础上再加 2）。
 */
private val TAG_FORM_BOTTOM_GAP = 8.dp

/**
 * 顶栏保存键的触控直径。
 *
 * 比标题行高（28dp）大一圈，好点；代价是顶栏高了 12dp，由
 * [TOP_BAR_BOTTOM_GAP] 抵掉一部分。
 */
private val SAVE_TOUCH = 40.dp

/** 顶栏保存对号的图形边长。比行内图标大一号——它是整页的主操作。 */
private val SAVE_GLYPH = 22.dp

/**
 * 顶栏与下方内容的间距。
 *
 * 取 [SECTION_GAP]（12dp）减去顶栏多出来的那 12dp 的一半左右，
 * 让「页面标题 → 内容框」的实际距离与标题还在滚动区时接近。
 */
private val TOP_BAR_BOTTOM_GAP = 4.dp

/** 行内小图标（粘贴、加号对号）的图形边长。 */
private val ICON_GLYPH = 18.dp

/**
 * 输入框尾部图标的**触控盒**边长。
 *
 * 它同时决定图标的横向位置：盒子在 M3 的尾部槽里右对齐，图形在盒子中心，
 * 所以「图形中心距输入框右边缘」= `M3 尾部槽的内边距 + 盒宽 / 2`。
 *
 * 实测（2026-12-06，小米 14 / 480dpi）：粘贴图标的盒子宽 **144px = 48dp**，
 * 盒子右边缘与输入框右边缘同为 1152px——**M3 1.4 的尾部槽不留内边距**。
 * 所以 48dp 的盒子中心正好在距右边缘 24dp 处，与顶栏对号、标题行加减号同轴，
 * 不需要任何补偿。若将来升级 M3 后这条轴偏移，先量盒右边缘与输入框右边缘的
 * 距离，再按 `2 × (ICON_AXIS_INSET − 该距离)` 收窄盒宽（收窄的只是弹簧圈，
 * 图形大小不变）。
 */
private val IN_FIELD_TOUCH = 48.dp

/** 行内小图标的线宽——与加减号同一笔，全屏图标粗细一致。 */
private val ICON_STROKE = 2.dp

/**
 * 右侧四个图标统一所在的竖轴：**图形中心距内容区右边缘**的距离。
 *
 * 2026-12-06 用户反馈"四个图标竖着看不整齐"。改前它们分在三处（距屏幕右边缘）：
 *
 * | 图标 | 位置 |
 * |---|---|
 * | 顶栏保存对号 | 36dp（内容右边缘 16 + 40dp 盒子的一半） |
 * | 标题行的 + / − | 28dp（16 + 24dp 盒子的一半） |
 * | 输入框尾部两个 | 40dp（16 + 48dp 尾部图标钮的一半，M3 1.4 不再额外留内边距） |
 *
 * 取 40dp（= 距内容区右边缘 24dp）：顶栏对号与 +/− 各让一点靠过来，
 * 输入框里那两个原地不动——它们被边框夹着，挪动反而会贴边。
 *
 * 两条页内图标的内边距由自己盒子的宽度反推：`ICON_AXIS_INSET − 盒宽 / 2`，
 * 所以这条轴只改这一个值就能整体左右移动。
 *
 * **输入框里那两个不再单独微调**：M3 的尾部槽位中心本来就落在这条轴上，
 * 之前给图形加了 `offset` 想"再对一下"，结果只挪了图形没挪点击区，
 * 按下时圆形水波纹与图标不同心、图标显得偏右（2026-12-06 用户实测指出）。
 *
 * **实测核对（2026-12-06，真机截图逐像素量）**：三个盒子中心分别是
 * 顶栏对号 1080.0px、粘贴 1079.5px、标签行加减号 1079.5px，距屏幕右边缘
 * 40.00 / 40.17 / 40.17dp——差值 0.5px = 0.17dp 属于像素取整，**这条轴是严格齐的**。
 *
 * 若仍觉得"差一点"，那不是位置，而是**图形尺寸差**：顶栏对号用 22dp 图形，
 * 行内两个是 18dp，墨迹左右边缘因此各多出 2dp（截图里对号 1053–1107，
 * 另两个 1058–1101）。对号本身又是斜线（右下那笔更长），视觉重心再偏右
 * 约 0.4dp。两者叠加会读成"对号更靠外"。要抹掉这种观感，只能把顶栏图形也
 * 收到 18dp，或让对号左移 0.5dp——**都是光学补偿，会牺牲几何一致**，故未做。
 */
private val ICON_AXIS_INSET = 24.dp

/**
 * 图标颜色从主色渐隐到 38% 灰的时长。
 *
 * 短于一次呼吸，但足够避开"动画停下、颜色同时跳灰"那一下硬切。
 * 提交后输入框已清空，用户下一次输入至少有几百毫秒，这个时长不会和它抢。
 */
private const val TINT_FADE_MS = 140

/**
 * 「+ / −」开关的触控直径。
 *
 * 刻意等于标题行的行高（titleMedium 24dp）：这个 Box 参与 Row 的高度测量，
 * 一旦大于 24dp 就把整行撑高——文字在行内居中，上下视觉留白随之各多出一截，
 * 看起来就像「标题行上下间距变大了」（2026-12-06 真机反馈，实测 +6dp/侧）。
 * 图形只有 [PANEL_TOGGLE_GLYPH]，点击容差由系统 touch slop 补。
 */
private val PANEL_TOGGLE_TOUCH = 24.dp

/** 加减号图形的边长。 */
private val PANEL_TOGGLE_GLYPH = 18.dp

/** 加减号的线宽——对齐 M3 图标默认的 2dp 粗细。 */
private val PANEL_TOGGLE_STROKE = 2.dp

/** 线端距图形边缘的比例：0.15 让加号的四个角留白均匀。 */
private const val GLYPH_MARGIN_RATIO = 0.15f
