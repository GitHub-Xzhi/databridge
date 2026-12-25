package org.xzhi.databridge.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.xzhi.databridge.SettingsState
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置页：端口、允许范围、开机自启、访问令牌。
 */
@Composable
fun SettingsScreen(
    settings: SettingsState,
    bridgeRunning: Boolean,
    onPortChange: (Int) -> Unit,
    onAllowAllStorageChange: (Boolean) -> Unit,
    onAutoStartChange: (Boolean) -> Unit,
    onDaemonChange: (Boolean) -> Unit,
    onRegenerateToken: () -> Unit,
    onCopyToken: () -> Unit,
    onOpenHardLinks: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    // 输入框内容跟随已保存的端口同步（保存后或从别处修改后都会刷新）。
    var portText by remember(settings.port) { mutableStateOf(settings.port.toString()) }
    val parsedPort = portText.toIntOrNull()
    val portValid = parsedPort != null && parsedPort in 1024..65535 && parsedPort != settings.port

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "bridge") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallTitle("HTTP 桥")
                Card(modifier = Modifier.fillMaxWidth()) {
                    if (bridgeRunning) {
                        Text(
                            text = "服务正在运行：修改端口、允许范围或令牌后，需要先停止再启动服务才会生效。",
                            fontSize = 13.sp,
                            color = colors.primary,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                        )
                    }
                    BasicComponent(
                        title = "监听端口",
                        summary = "只监听 127.0.0.1，范围 1024–65535；修改后重启服务生效",
                        bottomAction = {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextField(
                                    value = portText,
                                    onValueChange = { input ->
                                        portText = input.filter { it.isDigit() }.take(5)
                                    },
                                    modifier = Modifier.weight(1f),
                                    label = "端口",
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                )
                                TextButton(
                                    text = "保存",
                                    onClick = { parsedPort?.let(onPortChange) },
                                    enabled = portValid,
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                )
                            }
                        },
                    )
                    SwitchPreference(
                        title = "允许访问整个内部存储",
                        summary = "关闭时只允许 Android/data；开启后 /storage/emulated/0 下的所有文件都能通过 HTTP 桥读取（重启服务生效）",
                        checked = settings.allowAllStorage,
                        onCheckedChange = onAllowAllStorageChange,
                    )
                    SwitchPreference(
                        title = "开机自动启动",
                        summary = "开机后自动拉起 HTTP 桥前台服务；部分系统还需要在系统设置里允许本应用「自启动」",
                        checked = settings.autoStartOnBoot,
                        onCheckedChange = onAutoStartChange,
                    )
                    SwitchPreference(
                        title = "后台守护进程",
                        summary = "开启后由守护进程看护本地服务：退出或划掉 App 后仍可在后台运行，异常退出会自动重启；在 App 里手动停止服务才会结束。关闭时退出或划掉 App 即停止服务（重启服务生效）",
                        checked = settings.daemonEnabled,
                        onCheckedChange = onDaemonChange,
                    )
                }
            }
        }

        item(key = "token") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallTitle("访问令牌")
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = "当前令牌",
                        summary = settings.token,
                    )
                    Text(
                        text = "地址形如 http://127.0.0.1:${settings.port}/t/<令牌>/storage/emulated/0/...，" +
                            "只有拿到令牌的请求才能读取文件。重新生成后旧地址立即失效（重启服务生效）。",
                        fontSize = 13.sp,
                        color = colors.onSurfaceVariantSummary,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = "复制令牌",
                            onClick = onCopyToken,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "重新生成",
                            onClick = onRegenerateToken,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
        }

        item(key = "other") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallTitle("其他")
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "硬链接管理",
                        summary = "查看播放副本里哪些文件是硬链接，并删除硬链接",
                        onClick = onOpenHardLinks,
                    )
                    ArrowPreference(
                        title = "关于",
                        summary = "作者、版本、源代码与开源协议",
                        onClick = onOpenAbout,
                    )
                }
            }
        }
    }
}