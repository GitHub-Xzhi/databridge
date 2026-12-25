package org.xzhi.databridge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.xzhi.databridge.BuildConfig
import org.xzhi.databridge.R
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 源代码地址（占位，后续可替换为实际仓库地址）。 */
const val SOURCE_CODE_URL = "https://github.com/GitHub-Xzhi/databridge"

/**
 * 关于页：作者、版本、源代码地址与开源协议。
 */
@Composable
fun AboutScreen(onOpenUrl: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    var showLicense by remember { mutableStateOf(false) }
    val licenseText = remember {
        context.resources.openRawResource(R.raw.apache_license_2_0)
            .bufferedReader()
            .use { it.readText() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_stat_bridge),
                            contentDescription = null,
                            tint = colors.onPrimaryContainer,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "数据桥",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "DataBridge · 版本 ${BuildConfig.VERSION_NAME}",
                            fontSize = 13.sp,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
                Text(
                    text = "在 root 手机上起一个只监听本机的 HTTP 服务，把 Android/data 里的媒体文件交给 MX Player 播放；" +
                        "也可以把 m3u8 分片硬链接到 Download/数据桥，直接按文件路径播放。",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                )
            }
        }

        item(key = "info") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallTitle("信息")
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(title = "应用名称", summary = "数据桥（DataBridge）")
                    BasicComponent(title = "包名", summary = BuildConfig.APPLICATION_ID)
                    BasicComponent(
                        title = "版本",
                        summary = "${BuildConfig.VERSION_NAME}（版本号 ${BuildConfig.VERSION_CODE}）",
                    )
                    BasicComponent(title = "作者", summary = "Xzhi")
                    ArrowPreference(
                        title = "源代码",
                        summary = SOURCE_CODE_URL,
                        onClick = { onOpenUrl(SOURCE_CODE_URL) },
                    )
                    ArrowPreference(
                        title = "开源协议",
                        summary = "Apache License 2.0",
                        onClick = { showLicense = true },
                    )
                }
            }
        }
    }

    if (showLicense) {
        OverlayDialog(
            show = true,
            title = "Apache License 2.0",
            onDismissRequest = { showLicense = false },
            content = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = licenseText,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = colors.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    text = "关闭",
                    onClick = { showLicense = false },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            },
        )
    }
}