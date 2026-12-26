package org.xzhi.databridge.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.xzhi.databridge.BuildConfig
import org.xzhi.databridge.R
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 源代码地址。 */
const val SOURCE_CODE_URL = "https://github.com/GitHub-Xzhi/databridge"

/** 作者主页地址。 */
const val AUTHOR_HOMEPAGE_URL = "https://github.com/GitHub-Xzhi"

/** Apache 2.0 许可证全文地址。 */
private const val APACHE_LICENSE_2_0_URL = "https://www.apache.org/licenses/LICENSE-2.0"

/** 开源许可证条目：组件名称、版本、作者与可跳转的许可证。 */
private data class OpenSourceComponent(
    val name: String,
    val version: String,
    val author: String,
    val license: String,
    val licenseUrl: String,
)

/** 第三方开源组件清单（参考密匣关于页的开源许可证样式）。 */
private val OPEN_SOURCE_COMPONENTS: List<OpenSourceComponent> = listOf(
    OpenSourceComponent(
        name = "MIUIX",
        version = "0.9.4",
        author = "compose-miuix-ui contributors",
        license = "Apache License 2.0",
        licenseUrl = APACHE_LICENSE_2_0_URL,
    ),
    OpenSourceComponent(
        name = "Jetpack Compose / Compose Multiplatform",
        version = "1.12.0",
        author = "The Android Open Source Project / JetBrains s.r.o.",
        license = "Apache License 2.0",
        licenseUrl = APACHE_LICENSE_2_0_URL,
    ),
    OpenSourceComponent(
        name = "AndroidX Activity",
        version = "1.13.1",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        licenseUrl = APACHE_LICENSE_2_0_URL,
    ),
    OpenSourceComponent(
        name = "AndroidX Lifecycle",
        version = "2.11.1",
        author = "The Android Open Source Project",
        license = "Apache License 2.0",
        licenseUrl = APACHE_LICENSE_2_0_URL,
    ),
    OpenSourceComponent(
        name = "Kotlin 标准库",
        version = "2.4.20",
        author = "JetBrains s.r.o. and Kotlin Programming Language contributors",
        license = "Apache License 2.0",
        licenseUrl = APACHE_LICENSE_2_0_URL,
    ),
    OpenSourceComponent(
        name = "kotlinx.coroutines",
        version = "1.10.2",
        author = "JetBrains s.r.o.",
        license = "Apache License 2.0",
        licenseUrl = APACHE_LICENSE_2_0_URL,
    ),
    OpenSourceComponent(
        name = "libsu",
        version = "6.0.0",
        author = "topjohnwu",
        license = "Apache License 2.0",
        licenseUrl = APACHE_LICENSE_2_0_URL,
    ),
)

/**
 * 关于页：作者、版本、源代码、作者主页与开源许可证。
 */
@Composable
fun AboutScreen(onOpenUrl: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    var showLicenses by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "header") {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_app_icon),
                        contentDescription = "数据桥图标",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp)),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "数据桥",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "版本：${BuildConfig.VERSION_NAME}",
                        fontSize = 13.sp,
                        color = colors.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "作者：Xzhi",
                        fontSize = 13.sp,
                        color = colors.onSurfaceVariantSummary,
                    )
                }
                Text(
                    text = "在 root 手机上起一个只监听本机的 HTTP 服务，把 Android/data 里的媒体文件交给 MX Player 播放；" +
                        "也可以把 m3u8 分片硬链接到 Download/数据桥，直接按文件路径播放。",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
                )
            }
        }

        item(key = "info") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallTitle("信息")
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "源代码",
                        summary = SOURCE_CODE_URL,
                        onClick = { onOpenUrl(SOURCE_CODE_URL) },
                    )
                    ArrowPreference(
                        title = "作者主页",
                        summary = AUTHOR_HOMEPAGE_URL,
                        onClick = { onOpenUrl(AUTHOR_HOMEPAGE_URL) },
                    )
                    ArrowPreference(
                        title = "开源许可证",
                        summary = "第三方开源组件许可清单",
                        onClick = { showLicenses = true },
                    )
                }
            }
        }
    }

    if (showLicenses) {
        OpenSourceLicensesSheet(
            onDismiss = { showLicenses = false },
            onOpenUrl = onOpenUrl,
        )
    }
}

/** 开源许可证面板：展示第三方组件清单，点击组件卡片可在浏览器打开许可证全文。 */
@Composable
private fun OpenSourceLicensesSheet(
    onDismiss: () -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    OverlayBottomSheet(
        show = true,
        title = "开源许可证",
        onDismissRequest = onDismiss,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items = OPEN_SOURCE_COMPONENTS, key = { it.name }) { component ->
                Card(
                    onClick = { onOpenUrl(component.licenseUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = component.name,
                                modifier = Modifier.weight(1f),
                                style = MiuixTheme.textStyles.body1,
                                color = colors.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = component.version,
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariantSummary,
                            )
                        }
                        Text(
                            text = component.author,
                            style = MiuixTheme.textStyles.body2,
                            color = colors.onSurfaceVariantSummary,
                        )
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clip(RoundedCornerShape(50))
                                .background(colors.primaryContainer)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = component.license,
                                fontSize = 12.sp,
                                color = colors.onPrimaryContainer,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            item(key = "close") {
                TextButton(
                    text = "关闭",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
