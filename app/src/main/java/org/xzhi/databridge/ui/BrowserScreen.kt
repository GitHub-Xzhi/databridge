package org.xzhi.databridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.xzhi.databridge.BrowserState
import org.xzhi.databridge.root.DirEntry
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Android/data 目录浏览器：
 * 目录项直接进入，文件项弹出操作面板。
 */
@Composable
fun BrowserScreen(
    state: BrowserState,
    httpUrlFor: (fullPath: String) -> String?,
    onEntryClick: (DirEntry) -> Unit,
    onRefresh: () -> Unit,
    onPlay: (DirEntry) -> Unit,
    onPrepare: (DirEntry) -> Unit,
    onCopyText: (label: String, text: String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    var selectedFile by remember { mutableStateOf<DirEntry?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            state.loading && state.entries.isEmpty() -> CenterHint("正在读取目录…")

            state.error != null -> ErrorCard(
                message = state.error,
                onRetry = onRefresh,
            )

            state.entries.isEmpty() -> CenterHint("这个目录是空的")

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(items = state.entries, key = { it.name }) { entry ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent(
                            title = entry.name,
                            summary = entrySummary(entry),
                            startAction = {
                                Icon(
                                    imageVector = if (entry.isDirectory) MiuixIcons.Folder else MiuixIcons.File,
                                    contentDescription = null,
                                    tint = if (entry.isDirectory) colors.primary else colors.onSurfaceVariantSummary,
                                    modifier = Modifier.size(22.dp),
                                )
                            },
                            onClick = {
                                if (entry.isDirectory) {
                                    onEntryClick(entry)
                                } else {
                                    selectedFile = entry
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    // 文件操作面板：用 HTTP 桥播放、复制地址/路径。
    val file = selectedFile
    OverlayBottomSheet(
        show = file != null,
        title = file?.name,
        onDismissRequest = { selectedFile = null },
    ) {
        if (file != null) {
            val fullPath = "${state.path}/${file.name}"
            val url = httpUrlFor(fullPath)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (url != null) {
                    Text(
                        text = url,
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary,
                    )
                }
                TextButton(
                    text = "用 MX Player 播放（HTTP 桥）",
                    onClick = {
                        selectedFile = null
                        onPlay(file)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
                if (file.name.endsWith(".m3u8", ignoreCase = true)) {
                    TextButton(
                        text = "准备播放副本（硬链接到 Download）",
                        onClick = {
                            selectedFile = null
                            onPrepare(file)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
                TextButton(
                    text = if (url != null) "复制 HTTP 地址" else "复制 HTTP 地址（服务未运行）",
                    onClick = { onCopyText("HTTP 地址", url.orEmpty()) },
                    enabled = url != null,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = "复制路径",
                    onClick = { onCopyText("路径", fullPath) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CenterHint(text: String) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = message,
                    fontSize = 15.sp,
                    color = MiuixTheme.colorScheme.error,
                )
                TextButton(
                    text = "重试",
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** 文件条目副标题：按扩展名给出简单说明。 */
private fun entrySummary(entry: DirEntry): String {
    if (entry.isDirectory) return "文件夹"
    return when (val ext = entry.name.substringAfterLast('.', "").lowercase()) {
        "" -> "文件"
        "m3u8" -> "M3U8 播放列表"
        "ts" -> "TS 分片 · 视频"
        "mp4", "mkv", "avi", "mov", "flv", "webm", "m4v", "wmv", "3gp" -> "${ext.uppercase()} 视频"
        else -> "${ext.uppercase()} 文件"
    }
}