package org.xzhi.databridge.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.xzhi.databridge.MainViewModel
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.NavigationBarDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.icon.extended.Folder
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** 底部导航页签：首页。 */
private const val TAB_HOME = 0

/** 底部导航页签：浏览。 */
private const val TAB_BROWSER = 1

/** 底部导航页签：设置。 */
private const val TAB_SETTINGS = 2

/** 数据桥应用根组合：主题 + 壳 + 页面切换。 */
@Composable
fun DataBridgeApp(viewModel: MainViewModel = viewModel()) {
    // 默认 ThemeController 跟随系统浅色/深色。
    val controller = remember { ThemeController() }
    MiuixTheme(controller = controller) {
        AppScaffold(viewModel)
    }
}

@Composable
private fun AppScaffold(viewModel: MainViewModel) {
    val colors = MiuixTheme.colorScheme
    val context = LocalContext.current
    val bridgeState by viewModel.bridgeState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(TAB_HOME) }
    // 关于页、硬链接管理页是压栈在设置页之上的二级页面。
    var showAbout by rememberSaveable { mutableStateOf(false) }
    var showHardLinks by rememberSaveable { mutableStateOf(false) }
    val isSecondaryPage = showAbout || showHardLinks
    // 首页右上角提示图标打开的「说明」弹窗。
    var showNotes by rememberSaveable { mutableStateOf(false) }
    // 长按浏览页标题弹出的「打开目录」路径输入弹窗。
    var showPathDialog by rememberSaveable { mutableStateOf(false) }

    // Android 13+ 需要运行时申请通知权限，前台服务的常驻通知才会显示。
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    // 首次进入浏览页时才加载 Android/data 根目录。
    LaunchedEffect(tab) {
        if (tab == TAB_BROWSER) viewModel.ensureBrowserLoaded()
    }

    val browser = viewModel.browser
    BackHandler(enabled = isSecondaryPage) {
        if (showAbout) showAbout = false else showHardLinks = false
    }
    BackHandler(enabled = !isSecondaryPage && tab == TAB_BROWSER && browser.canGoUp) {
        viewModel.browserGoUp()
    }

    val copyText: (label: String, text: String) -> Unit = { label, text ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        viewModel.postMessage("已复制")
    }

    val openUrl: (String) -> Unit = { url ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            viewModel.postMessage("未找到可打开链接的浏览器")
        }
    }

    Scaffold(
        containerColor = colors.surface,
        snackbarHost = {
            SnackbarHost(state = snackbarHostState)
        },
        topBar = {
            if (showAbout) {
                SmallTopAppBar(
                    title = "关于",
                    navigationIcon = {
                        TopBarIcon(
                            icon = MiuixIcons.ChevronBackward,
                            description = "返回设置",
                            onClick = { showAbout = false },
                        )
                    },
                )
            } else if (showHardLinks) {
                SmallTopAppBar(
                    title = "硬链接管理",
                    navigationIcon = {
                        TopBarIcon(
                            icon = MiuixIcons.ChevronBackward,
                            description = "返回设置",
                            onClick = { showHardLinks = false },
                        )
                    },
                    actions = {
                        TopBarIcon(
                            icon = MiuixIcons.Refresh,
                            description = "刷新硬链接列表",
                            onClick = viewModel::loadHardLinks,
                        )
                    },
                )
            } else {
                Box {
                    SmallTopAppBar(
                        title = when (tab) {
                            TAB_HOME -> "数据桥"
                            TAB_BROWSER -> browser.title
                            else -> "设置"
                        },
                        navigationIcon = {
                            if (tab == TAB_BROWSER && browser.canGoUp) {
                                TopBarIcon(
                                    icon = MiuixIcons.ChevronBackward,
                                    description = "返回上一级",
                                    onClick = viewModel::browserGoUp,
                                )
                            }
                        },
                        actions = {
                            when (tab) {
                                TAB_HOME -> TopBarIcon(
                                    icon = MiuixIcons.Info,
                                    description = "说明",
                                    onClick = { showNotes = true },
                                )

                                TAB_BROWSER -> TopBarIcon(
                                    icon = MiuixIcons.Refresh,
                                    description = "刷新目录",
                                    onClick = viewModel::refreshBrowser,
                                )
                            }
                        },
                    )
                    // 浏览页标题与路径区域：长按弹出路径输入弹窗快速打开目录。
                    // 左右各留出 62dp，避开返回/刷新按钮。
                    if (tab == TAB_BROWSER) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                                .padding(start = 62.dp, end = 62.dp)
                                .pointerInput(Unit) {
                                    detectTapGestures(onLongPress = { showPathDialog = true })
                                },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    // 在内容区左右滑动切换三个页签；二级页面不参与切换。
                    .pointerInput(tab, isSecondaryPage) {
                        if (isSecondaryPage) return@pointerInput
                        var totalDrag = 0f
                        val threshold = 72.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                totalDrag += dragAmount
                                change.consume()
                            },
                            onDragEnd = {
                                when {
                                    totalDrag <= -threshold && tab < TAB_SETTINGS -> tab += 1
                                    totalDrag >= threshold && tab > TAB_HOME -> tab -= 1
                                }
                                totalDrag = 0f
                            },
                            onDragCancel = { totalDrag = 0f },
                        )
                    },
            ) {
                if (showAbout) {
                    AboutScreen(onOpenUrl = openUrl)
                } else if (showHardLinks) {
                    HardLinksScreen(
                        state = viewModel.hardLinks,
                        onRefresh = viewModel::loadHardLinks,
                        onDeleteFile = viewModel::deleteHardLinkFile,
                        onDeleteGroup = viewModel::deleteHardLinkGroup,
                    )
                } else when {
                    tab == TAB_HOME -> HomeScreen(
                        state = bridgeState,
                        rootStatus = viewModel.rootStatus,
                        history = viewModel.history,
                        onStart = viewModel::startBridge,
                        onStop = viewModel::stopBridge,
                        onRequestRoot = viewModel::checkRoot,
                        onOpenBrowser = { tab = TAB_BROWSER },
                        onPlayHistory = viewModel::playWithBridge,
                        onHistoryAliasChange = viewModel::setHistoryAlias,
                        onDeleteHistory = viewModel::removeHistory,
                        onClearHistory = viewModel::clearHistory,
                        onOpenHistoryDir = { path ->
                            if (viewModel.openHistoryDirectory(path)) tab = TAB_BROWSER
                        },
                    )

                    tab == TAB_BROWSER -> BrowserScreen(
                        state = browser,
                        httpUrlFor = viewModel::httpUrlFor,
                        onEntryClick = { viewModel.enterDirectory(it.name) },
                        onRefresh = viewModel::refreshBrowser,
                        onPlay = { viewModel.playWithBridge("${viewModel.browser.path}/${it.name}") },
                        onPrepare = { viewModel.preparePlaylist(it.name) },
                        onCopyText = copyText,
                    )

                    else -> SettingsScreen(
                        settings = viewModel.settings,
                        bridgeRunning = bridgeState.running || bridgeState.starting,
                        onPortChange = viewModel::setPort,
                        onAllowAllStorageChange = viewModel::setAllowAllStorage,
                        onAutoStartChange = viewModel::setAutoStartOnBoot,
                        onDaemonChange = viewModel::setDaemonEnabled,
                        onRegenerateToken = viewModel::regenerateToken,
                        onCopyToken = { copyText("访问令牌", viewModel.settings.token) },
                        onOpenHardLinks = {
                            viewModel.loadHardLinks()
                            showHardLinks = true
                        },
                        onOpenAbout = { showAbout = true },
                    )
                }
            }
            // 悬浮导航栏叠在内容之上，周边不铺底色，页面内容从胶囊四周透出；
            // FloatingNavigationBar 的 modifier 会落到内层 Row 上，所以外面再包一层 Box 负责贴底居中。
            // 二级页面不显示导航栏。
            if (!isSecondaryPage) {
                // 选中页签的图标使用与主按钮一致的主题蓝色作为激活色。
                val navItemColors = NavigationBarDefaults.navigationBarItemColors(
                    selectedContentColor = colors.primary,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    FloatingNavigationBar(
                        color = colors.surfaceContainer.copy(alpha = 0.86f),
                        showDivider = true,
                    ) {
                        FloatingNavigationBarItem(
                            selected = tab == TAB_HOME,
                            onClick = { tab = TAB_HOME },
                            icon = MiuixIcons.Home,
                            label = "首页",
                            colors = navItemColors,
                        )
                        FloatingNavigationBarItem(
                            selected = tab == TAB_BROWSER,
                            onClick = { tab = TAB_BROWSER },
                            icon = MiuixIcons.Folder,
                            label = "浏览",
                            colors = navItemColors,
                        )
                        FloatingNavigationBarItem(
                            selected = tab == TAB_SETTINGS,
                            onClick = { tab = TAB_SETTINGS },
                            icon = MiuixIcons.Settings,
                            label = "设置",
                            colors = navItemColors,
                        )
                    }
                }
            }
            // 弹窗必须挂在 Scaffold 的内容作用域里，才能挂到它的 DialogStates 宿主上显示；
            // 放在 Scaffold 外面时 OverlayDialog 只会写进无人渲染的默认状态列表，界面毫无反应。
            if (showNotes) {
                OverlayDialog(
                    show = true,
                    title = "使用说明",
                    onDismissRequest = { showNotes = false },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 460.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            text = "怎么用",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        HOME_USAGE_STEPS.forEachIndexed { index, step ->
                            StepRow(index + 1, step)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "说明",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = HOME_NOTES_TEXT,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    TextButton(
                        text = "知道了",
                        onClick = { showNotes = false },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }

            if (showPathDialog) {
                var pathInput by remember { mutableStateOf(viewModel.browser.path) }
                OverlayDialog(
                    show = true,
                    title = "打开目录",
                    onDismissRequest = { showPathDialog = false },
                ) {
                    Text(
                        text = "输入完整目录路径，例如 /storage/emulated/0/Android/data/...",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = colors.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextField(
                        value = pathInput,
                        onValueChange = { pathInput = it.replace("\n", "") },
                        label = "完整路径",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = "取消",
                            onClick = { showPathDialog = false },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = "确定",
                            onClick = {
                                showPathDialog = false
                                viewModel.openPath(pathInput)
                            },
                            enabled = pathInput.isNotBlank(),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }

            // 准备器的进行中 / 完成 / 失败弹窗。
            PrepDialogs(
                prep = viewModel.prep,
                onDismiss = viewModel::dismissPrep,
                onPlay = viewModel::playPrepared,
            )
        }
    }
}

/** 顶栏的小圆角图标按钮。 */
@Composable
private fun TopBarIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    IconButton(
        onClick = onClick,
        backgroundColor = colors.surfaceContainerHigh,
        minWidth = 36.dp,
        minHeight = 36.dp,
        modifier = Modifier
            .padding(end = 10.dp)
            .size(36.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(18.dp),
            tint = colors.onSurface,
        )
    }
}