package org.xzhi.databridge.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.xzhi.databridge.MainViewModel
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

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

    Scaffold(
        containerColor = colors.surface,
        snackbarHost = { SnackbarHost(state = snackbarHostState) },
        topBar = { SmallTopAppBar(title = "数据桥") },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            HomeScreen(
                state = bridgeState,
                rootStatus = viewModel.rootStatus,
                onStart = viewModel::startBridge,
                onStop = viewModel::stopBridge,
                onRequestRoot = viewModel::checkRoot,
            )
        }
    }
}