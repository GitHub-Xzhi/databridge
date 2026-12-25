package org.xzhi.databridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.xzhi.databridge.HardLinksState
import org.xzhi.databridge.prep.HardLinkFile
import org.xzhi.databridge.prep.HardLinkGroup
import org.xzhi.databridge.prep.HardLinkManager
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 硬链接管理页：列出 Download/数据桥 下已准备的播放副本，
 * 标明哪些文件是硬链接，并支持删除单个硬链接或整个副本目录。
 */
@Composable
fun HardLinksScreen(
    state: HardLinksState,
    onRefresh: () -> Unit,
    onDeleteFile: (String) -> Unit,
    onDeleteGroup: (String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    // 待确认删除的目标路径。
    var deleteFileTarget by remember { mutableStateOf<String?>(null) }
    var deleteGroupTarget by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "note") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "这里列出 ${HardLinkManager.OUTPUT_ROOT} 下的播放副本。" +
                        "「硬链接」文件与原始视频共用同一份数据，不会额外占用空间；" +
                        "删除硬链接只会移除副本目录里的文件，不会删除原视频。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        if (state.error != null) {
            item(key = "error") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = state.error,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colors.error,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                    )
                    TextButton(
                        text = "重试",
                        onClick = onRefresh,
                        enabled = !state.loading,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }

        if (state.loading && state.groups.isEmpty()) {
            item(key = "loading") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "正在扫描播放副本…",
                        fontSize = 14.sp,
                        color = colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else if (!state.loading && state.error == null && state.groups.isEmpty()) {
            item(key = "empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "还没有准备好的播放副本。\n在浏览页对 .m3u8 文件点击「准备播放副本」后会出现在这里。",
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        state.groups.forEach { group ->
            item(key = "group_${group.publicDir}") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = group.name,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 4.dp),
                        )
                        TextButton(
                            text = "删除全部",
                            onClick = { deleteGroupTarget = group.publicDir },
                            enabled = !state.busy,
                            minHeight = 32.dp,
                            insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            colors = ButtonDefaults.textButtonColors(
                                color = colors.errorContainer,
                                textColor = colors.onErrorContainer,
                            ),
                        )
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "共 ${group.files.size} 个文件，其中 ${group.hardLinkCount} 个硬链接",
                            fontSize = 12.sp,
                            color = colors.onSurfaceVariantSummary,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
                        )
                        group.files.forEach { file ->
                            BasicComponent(
                                title = file.name,
                                summary = fileSummary(file),
                                endActions = {
                                    TextButton(
                                        text = "删除",
                                        onClick = { deleteFileTarget = file.publicPath },
                                        enabled = !state.busy,
                                        minHeight = 32.dp,
                                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.textButtonColors(
                                            color = colors.errorContainer,
                                            textColor = colors.onErrorContainer,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    // 删除单个文件/硬链接的确认弹窗。
    val deleteFile = deleteFileTarget?.let { path ->
        state.groups.asSequence().flatMap { it.files.asSequence() }.firstOrNull { it.publicPath == path }
    }
    if (deleteFile != null) {
        val isLink = deleteFile.isHardLink
        OverlayDialog(
            show = true,
            title = if (isLink) "删除硬链接" else "删除文件",
            onDismissRequest = { deleteFileTarget = null },
        ) {
            Text(
                text = if (isLink) {
                    "确定删除硬链接「${deleteFile.name}」吗？\n只会移除副本目录里的这个链接，不会删除原视频。"
                } else {
                    "确定删除文件「${deleteFile.name}」吗？"
                },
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
                    onClick = { deleteFileTarget = null },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "删除",
                    onClick = {
                        val path = deleteFile.publicPath
                        deleteFileTarget = null
                        onDeleteFile(path)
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

    // 删除整个副本目录的确认弹窗。
    val deleteGroup = deleteGroupTarget?.let { dir -> state.groups.firstOrNull { it.publicDir == dir } }
    if (deleteGroup != null) {
        OverlayDialog(
            show = true,
            title = "删除整个副本",
            onDismissRequest = { deleteGroupTarget = null },
        ) {
            Text(
                text = "确定删除「${deleteGroup.name}」中的全部 ${deleteGroup.files.size} 个文件" +
                    "（其中 ${deleteGroup.hardLinkCount} 个硬链接）吗？\n只会移除副本目录里的文件，不会删除原视频。",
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
                    onClick = { deleteGroupTarget = null },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "删除",
                    onClick = {
                        val dir = deleteGroup.publicDir
                        deleteGroupTarget = null
                        onDeleteGroup(dir)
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
}

/** 文件行的说明文字：标明播放列表/硬链接/普通副本与大小。 */
private fun fileSummary(file: HardLinkFile): String {
    val kind = when {
        file.name.endsWith(".m3u8", ignoreCase = true) -> "播放列表"
        file.isHardLink -> "硬链接（${file.linkCount} 个链接）"
        else -> "普通副本"
    }
    return "$kind · ${formatSize(file.sizeBytes)}"
}

/** 把字节数格式化为易读大小。 */
internal fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
