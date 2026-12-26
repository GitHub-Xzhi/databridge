package org.xzhi.databridge.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.xzhi.databridge.RootStatus
import org.xzhi.databridge.bridge.BridgeState
import org.xzhi.databridge.data.HistoryEntry
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.ExpandLess
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

/** 首页提示弹窗里的「说明」文案。 */
const val HOME_NOTES_TEXT = "• 服务只监听本机回环地址 127.0.0.1，不对外网开放。\n" +
    "• 每个地址都带有随机访问令牌，其他 App 不知道令牌就无法读取。\n" +
    "• 默认只允许访问 Android/data，可在设置里放开到整个内部存储。"

/** 首页提示弹窗里的「怎么用」步骤。 */
val HOME_USAGE_STEPS: List<String> = listOf(
    "授予 root 权限并启动上面的服务（首次启动会弹出 root 授权）。",
    "到「浏览」里进入 Android/data，点开存放视频的目录。",
    "点击 .m3u8 或视频文件，选择「用 MX Player 播放（HTTP 桥）」。",
    "也可以选「准备播放副本」：把分片硬链接到 Download/数据桥，让 MX Player 可以直接按文件路径打开。",
)

/** 服务状态圆点颜色。 */
private val ColorRunning = Color(0xFF2BAE66)
private val ColorStarting = Color(0xFFE3A008)

/**
 * 首页：展示 HTTP 桥的运行状态，提供启动/停止入口，并说明使用步骤。
 */
@Composable
fun HomeScreen(
    state: BridgeState,
    rootStatus: RootStatus,
    history: List<HistoryEntry>,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRequestRoot: () -> Unit,
    onOpenBrowser: () -> Unit,
    onPlayHistory: (String) -> Unit,
    onHistoryAliasChange: (String, String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenHistoryDir: (String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    // 正在编辑别名的历史条目路径；为 null 表示弹窗关闭。
    var aliasTarget by rememberSaveable { mutableStateOf<String?>(null) }
    // 等待确认删除的历史条目路径；为 null 表示弹窗关闭。
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    // 是否显示「清空历史播放」确认弹窗。
    var clearConfirm by rememberSaveable { mutableStateOf(false) }
    // 当前滑开操作按钮的历史条目路径；同一时间只展开一条。
    var openHistoryRow by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "status") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallTitle("本地 HTTP 服务")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusDot(state)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = statusTitle(state),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = statusDetail(state),
                                fontSize = 13.sp,
                                color = if (state.error != null) colors.error else colors.onSurfaceVariantSummary,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    if (state.running || state.starting) {
                        Button(
                            onClick = onStop,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                color = colors.errorContainer,
                                contentColor = colors.onErrorContainer,
                            ),
                        ) {
                            Text("停止服务")
                        }
                    } else if (rootStatus == RootStatus.DENIED) {
                        // 未授权 root 时无法启动服务，主按钮改为重新申请授权。
                        Button(
                            onClick = onRequestRoot,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text("重新授权")
                        }
                    } else {
                        Button(
                            onClick = onStart,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text("启动服务")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = rootStatusText(rootStatus),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = if (rootStatus == RootStatus.DENIED) colors.error else colors.onSurfaceVariantSummary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                    )
                }
            }
        }

        item(key = "history") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                var expanded by rememberSaveable { mutableStateOf(true) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallTitle(
                        text = "历史播放",
                        modifier = Modifier.weight(1f),
                    )
                    if (history.isNotEmpty()) {
                        TextButton(
                            text = "清空",
                            onClick = { clearConfirm = true },
                            minHeight = 32.dp,
                            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                    Icon(
                        imageVector = if (expanded) MiuixIcons.ExpandLess else MiuixIcons.ExpandMore,
                        contentDescription = if (expanded) "收起历史播放" else "展开历史播放",
                        tint = colors.onSurfaceVariantSummary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (expanded) {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        if (history.isEmpty()) {
                            Text(
                                text = "用「MX Player 播放（HTTP 桥）」打开过的文件会记录在这里",
                                fontSize = 13.sp,
                                color = colors.onSurfaceVariantSummary,
                                lineHeight = 19.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        } else {
                            history.forEach { entry ->
                                SwipeableHistoryRow(
                                    entry = entry,
                                    collapsed = openHistoryRow != entry.path,
                                    onReveal = { openHistoryRow = entry.path },
                                    onClosed = {
                                        if (openHistoryRow == entry.path) openHistoryRow = null
                                    },
                                    onPlay = {
                                        openHistoryRow = null
                                        onPlayHistory(entry.path)
                                    },
                                    onOpenDir = {
                                        openHistoryRow = null
                                        onOpenHistoryDir(entry.path)
                                    },
                                    onEditAlias = {
                                        openHistoryRow = null
                                        aliasTarget = entry.path
                                    },
                                    onDelete = {
                                        openHistoryRow = null
                                        deleteTarget = entry.path
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.running) {
            item(key = "browse_shortcut") {
                TextButton(
                    text = "去浏览 Android/data →",
                    onClick = onOpenBrowser,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    // 清空全部历史播放的确认弹窗。
    if (clearConfirm) {
        val aliasNote = if (history.any { it.alias.isNotBlank() }) "已设置的别名也会一并删除。" else ""
        OverlayDialog(
            show = true,
            title = "清空历史播放",
            onDismissRequest = { clearConfirm = false },
        ) {
            Text(
                text = "确定清空全部历史播放记录吗？$aliasNote",
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = colors.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = { clearConfirm = false },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "清空",
                    onClick = {
                        clearConfirm = false
                        onClearHistory()
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(
                        color = colors.errorContainer,
                        textColor = colors.onErrorContainer,
                    ),
                )
            }
        }
    }

    // 删除单条历史播放的确认弹窗。
    val deleteEntry = deleteTarget?.let { target -> history.firstOrNull { it.path == target } }
    if (deleteEntry != null) {
        val aliasNote = if (deleteEntry.alias.isNotBlank()) "该条目设置的别名也会一并删除。" else ""
        OverlayDialog(
            show = true,
            title = "删除历史记录",
            onDismissRequest = { deleteTarget = null },
        ) {
            Text(
                text = "确定从历史播放中删除「${deleteEntry.displayName}」吗？$aliasNote",
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = colors.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = { deleteTarget = null },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "删除",
                    onClick = {
                        deleteTarget = null
                        onDeleteHistory(deleteEntry.path)
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(
                        color = colors.errorContainer,
                        textColor = colors.onErrorContainer,
                    ),
                )
            }
        }
    }

    // 别名编辑弹窗：支持新增、修改和删除显示别名。
    val aliasEntry = aliasTarget?.let { target -> history.firstOrNull { it.path == target } }
    if (aliasEntry != null) {
        var aliasInput by remember(aliasEntry.path) { mutableStateOf(aliasEntry.alias) }
        OverlayDialog(
            show = true,
            title = if (aliasEntry.alias.isBlank()) "设置别名" else "编辑别名",
            onDismissRequest = { aliasTarget = null },
        ) {
            Text(
                text = "原文件：${aliasEntry.fileName}",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = colors.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(8.dp))
            TextField(
                value = aliasInput,
                onValueChange = { aliasInput = it.replace("\n", "") },
                label = "显示别名",
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = { aliasTarget = null },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "保存",
                    onClick = {
                        onHistoryAliasChange(aliasEntry.path, aliasInput)
                        aliasTarget = null
                    },
                    enabled = aliasInput.trim().isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
            if (aliasEntry.alias.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                TextButton(
                    text = "删除别名",
                    onClick = {
                        onHistoryAliasChange(aliasEntry.path, "")
                        aliasTarget = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(
                        color = colors.errorContainer,
                        textColor = colors.onErrorContainer,
                    ),
                )
            }
        }
    }
}

/**
 * 可左右滑动露出操作按钮的历史播放条目：
 * 左滑露出右侧「删除」，右滑露出左侧「目录」「别名」。
 */
@Composable
private fun SwipeableHistoryRow(
    entry: HistoryEntry,
    collapsed: Boolean,
    onReveal: () -> Unit,
    onClosed: () -> Unit,
    onPlay: () -> Unit,
    onOpenDir: () -> Unit,
    onEditAlias: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current
    val actionWidth = 76.dp
    val leftActionsWidth = actionWidth * 2
    val deletePx = with(density) { actionWidth.toPx() }
    val leftActionsPx = with(density) { leftActionsWidth.toPx() }
    val offsetState = remember(entry.path) { mutableFloatStateOf(0f) }
    // 当前手势的起始状态：1 = 左侧按钮已展开，-1 = 右侧删除已展开，0 = 关闭状态。
    // 已展开时只允许往回收起，避免左滑关闭时顺势把「删除」按钮滑出来。
    var dragMode by remember(entry.path) { mutableStateOf(0) }
    val flingVelocity = with(density) { 300.dp.toPx() }
    val dragState = rememberDraggableState { delta ->
        val next = offsetState.floatValue + delta
        offsetState.floatValue = when (dragMode) {
            1 -> next.coerceIn(0f, leftActionsPx)
            -1 -> next.coerceIn(-deletePx, 0f)
            else -> next.coerceIn(-deletePx, leftActionsPx)
        }
    }

    // 其他条目滑开时收起当前条目。
    LaunchedEffect(collapsed, entry.path) {
        if (collapsed && offsetState.floatValue != 0f) {
            animateSwipeTo(offsetState, 0f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .draggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                onDragStarted = {
                    dragMode = when {
                        offsetState.floatValue > 0f -> 1
                        offsetState.floatValue < 0f -> -1
                        else -> 0
                    }
                },
                onDragStopped = { velocity ->
                    val current = offsetState.floatValue
                    val target = when {
                        // 已展开左侧「目录/别名」：向左回拖一段或快速左滑即关闭。
                        dragMode == 1 -> {
                            if (current >= leftActionsPx * 0.8f && velocity >= 0f) leftActionsPx else 0f
                        }
                        // 已展开右侧「删除」：向右回拖一段或快速右滑即关闭。
                        dragMode == -1 -> {
                            if (current <= -deletePx * 0.8f && velocity <= 0f) -deletePx else 0f
                        }
                        current <= -deletePx * 0.3f || (velocity < -flingVelocity && current < 0f) -> -deletePx
                        current >= leftActionsPx * 0.28f || (velocity > flingVelocity && current > 0f) -> leftActionsPx
                        else -> 0f
                    }
                    dragMode = 0
                    if (target != 0f) {
                        onReveal()
                        animateSwipeTo(offsetState, target)
                    } else {
                        animateSwipeTo(offsetState, 0f)
                        onClosed()
                    }
                },
            ),
    ) {
        // 右滑露出的左侧两个按钮：目录跳转 + 别名编辑。
        Row(
            modifier = Modifier.matchParentSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SwipeActionButton(
                icon = MiuixIcons.Folder,
                label = "目录",
                backgroundColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
                onClick = onOpenDir,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(actionWidth),
            )
            SwipeActionButton(
                icon = MiuixIcons.Edit,
                label = "别名",
                backgroundColor = colors.secondaryContainer,
                contentColor = colors.onSecondaryContainer,
                onClick = onEditAlias,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(actionWidth),
            )
        }
        // 左滑露出的右侧删除按钮。
        Row(
            modifier = Modifier.matchParentSize(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SwipeActionButton(
                icon = MiuixIcons.Delete,
                label = "删除",
                backgroundColor = colors.errorContainer,
                contentColor = colors.onErrorContainer,
                onClick = onDelete,
                modifier = Modifier
                    .fillMaxHeight()
                    .width(actionWidth),
            )
        }
        BasicComponent(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetState.floatValue.roundToInt(), 0) }
                .background(colors.surfaceContainer),
            title = entry.displayName,
            summary = if (entry.alias.isBlank()) {
                entry.directory
            } else {
                "${entry.fileName} · ${entry.directory}"
            },
            onClick = {
                // 滑开状态下点条目先收起，不直接播放。
                if (offsetState.floatValue != 0f) onClosed() else onPlay()
            },
        )
    }
}

/** 滑动露出的操作按钮。 */
@Composable
private fun SwipeActionButton(
    icon: ImageVector,
    label: String,
    backgroundColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(backgroundColor)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor,
        )
    }
}

/** 以弹性动画把滑动偏移量移到目标值。 */
private suspend fun animateSwipeTo(state: MutableFloatState, target: Float) {
    val anim = Animatable(state.floatValue)
    anim.animateTo(
        targetValue = target,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
    ) {
        state.floatValue = value
    }
}

@Composable
private fun StatusDot(state: BridgeState) {
    val color = when {
        state.error != null -> MiuixTheme.colorScheme.error
        state.running -> ColorRunning
        state.starting -> ColorStarting
        else -> MiuixTheme.colorScheme.outline
    }
    Box(
        modifier = Modifier
            .size(12.dp)
            .clip(CircleShape)
            .background(color),
    )
}

private fun statusTitle(state: BridgeState): String = when {
    state.error != null -> "启动失败"
    state.running -> "运行中"
    state.starting -> "正在启动…"
    else -> "已停止"
}

private fun statusDetail(state: BridgeState): String = when {
    state.error != null -> state.error.orEmpty()
    state.running -> String.format(Locale.US, "127.0.0.1:%d · 仅本机可访问", state.port)
    state.starting -> "正在申请 root 并拉起本地 Go 服务"
    else -> "服务未运行，点击下方按钮启动"
}

private fun rootStatusText(status: RootStatus): String = when (status) {
    RootStatus.UNKNOWN -> "Root 权限：未检测"
    RootStatus.CHECKING -> "Root 权限：检测中…"
    RootStatus.GRANTED -> "Root 权限：已授权"
    RootStatus.DENIED -> "Root 权限：未授权，无法读取 Android/data"
}

/** 提示弹窗里的带序号步骤行。 */
@Composable
fun StepRow(index: Int, text: String) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = index.toString(),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onPrimaryContainer,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            fontSize = 14.sp,
            color = colors.onSurface,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f),
        )
    }
}