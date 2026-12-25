package org.xzhi.databridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.xzhi.databridge.PrepState
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog

/**
 * 准备器的三个弹窗：进行中 / 完成 / 失败。
 */
@Composable
fun PrepDialogs(
    prep: PrepState,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
) {
    if (prep.running) {
        OverlayDialog(
            show = true,
            title = "准备播放副本",
            summary = prep.step.ifEmpty { "正在准备…" },
            onDismissRequest = null,
            content = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            },
        )
    }

    val result = prep.result
    if (result != null) {
        val summary = buildString {
            append("副本目录：\n${result.dstDir}\n\n")
            append("共 ${result.total} 个分片")
            if (result.failed.isNotEmpty()) {
                append("，其中 ${result.failed.size} 个准备失败（可能已在源目录被删除）")
            }
            append("\n\n若 MX Player 提示无法读取文件，请给它开启「所有文件访问权限」。")
        }
        OverlayDialog(
            show = true,
            title = "准备完成",
            summary = summary,
            onDismissRequest = onDismiss,
            content = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = "关闭",
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = "用 MX Player 打开",
                        onClick = {
                            onDismiss()
                            onPlay()
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            },
        )
    }

    val error = prep.error
    if (error != null) {
        OverlayDialog(
            show = true,
            title = "准备失败",
            summary = error,
            onDismissRequest = onDismiss,
            content = {
                TextButton(
                    text = "知道了",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            },
        )
    }
}