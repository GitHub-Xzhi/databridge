package org.xzhi.databridge

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.xzhi.databridge.bridge.BridgeManager
import org.xzhi.databridge.bridge.BridgeState
import org.xzhi.databridge.bridge.BridgeUrl
import org.xzhi.databridge.root.DirEntry
import org.xzhi.databridge.root.RootShell
import org.xzhi.databridge.service.BridgeService

/** root 权限状态。 */
enum class RootStatus { UNKNOWN, CHECKING, GRANTED, DENIED }

/** 文件浏览状态。 */
data class BrowserState(
    val path: String = BridgeUrl.ANDROID_DATA_ROOT,
    val entries: List<DirEntry> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
) {
    /** 上一级路径；已经在 Android/data 根目录时为 null。 */
    val parentPath: String?
        get() = if (path == BridgeUrl.ANDROID_DATA_ROOT || !path.startsWith(BridgeUrl.ANDROID_DATA_ROOT)) {
            null
        } else {
            path.substringBeforeLast('/')
        }

    val canGoUp: Boolean get() = parentPath != null

    /** 顶栏标题：根目录显示 Android/data，其余显示当前目录名。 */
    val title: String
        get() = if (path == BridgeUrl.ANDROID_DATA_ROOT) "Android/data" else path.substringAfterLast('/')
}

/**
 * 主界面 ViewModel：持有 root 状态、HTTP 桥状态与一次性提示消息。
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    /** HTTP 桥运行状态（直接暴露 BridgeManager 的 StateFlow）。 */
    val bridgeState: StateFlow<BridgeState> = BridgeManager.state

    var rootStatus by mutableStateOf(RootStatus.UNKNOWN)
        private set

    /** Android/data 目录浏览状态。 */
    var browser by mutableStateOf(BrowserState())
        private set

    private var browserLoaded = false

    /** 一次性提示消息（Snackbar 用）。 */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: MutableSharedFlow<String> get() = _messages

    init {
        checkRoot()
    }

    /** 检查/申请 root 权限；首次会弹出系统的 root 授权对话框。 */
    fun checkRoot() {
        if (rootStatus == RootStatus.CHECKING) return
        rootStatus = RootStatus.CHECKING
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { RootShell.ensureRoot() }
            rootStatus = if (ok) RootStatus.GRANTED else RootStatus.DENIED
        }
    }

    /** 启动 HTTP 桥前台服务。 */
    fun startBridge() {
        BridgeService.start(getApplication())
    }

    /** 停止 HTTP 桥前台服务。 */
    fun stopBridge() {
        BridgeService.stop(getApplication())
    }

    /** 发一条 Snackbar 提示。 */
    fun postMessage(text: String) {
        _messages.tryEmit(text)
    }

    // ---------- 文件浏览 ----------

    /** 首次进入浏览页时加载 Android/data 根目录。 */
    fun ensureBrowserLoaded() {
        if (browserLoaded) return
        browserLoaded = true
        browse(BridgeUrl.ANDROID_DATA_ROOT)
    }

    /** 读取指定目录内容（通过 root 的 ls，不受 FUSE 限制）。 */
    fun browse(path: String) {
        browser = browser.copy(path = path, loading = true, error = null)
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { RootShell.listDir(path) }
            // 快速连续切换目录时，丢弃已经过期的结果。
            if (browser.path != path) return@launch
            if (result == null) {
                browser = browser.copy(loading = false, error = "无法读取目录，请确认已授予 root 权限")
            } else {
                // 目录在前、文件在后，名称升序。
                val sorted = result.sortedWith(compareBy<DirEntry> { !it.isDirectory }.thenBy { it.name })
                browser = browser.copy(entries = sorted, loading = false, error = null)
            }
        }
    }

    /** 进入子目录。 */
    fun enterDirectory(name: String) {
        browse("${browser.path}/$name")
    }

    /** 返回上一级目录。 */
    fun browserGoUp() {
        val parent = browser.parentPath ?: return
        browse(parent)
    }

    /** 刷新当前目录。 */
    fun refreshBrowser() {
        browse(browser.path)
    }
}