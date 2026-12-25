package org.xzhi.databridge

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.xzhi.databridge.bridge.BridgeManager
import org.xzhi.databridge.bridge.BridgeState
import org.xzhi.databridge.bridge.BridgeUrl
import org.xzhi.databridge.data.BridgePrefs
import org.xzhi.databridge.data.HistoryEntry
import org.xzhi.databridge.mx.MxPlayer
import org.xzhi.databridge.prep.HardLinkGroup
import org.xzhi.databridge.prep.HardLinkManager
import org.xzhi.databridge.prep.PrepManager
import org.xzhi.databridge.prep.PrepResult
import org.xzhi.databridge.root.DirEntry
import org.xzhi.databridge.root.RootShell
import org.xzhi.databridge.service.BridgeService
import java.io.File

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

/** 播放副本准备器的状态。 */
data class PrepState(
    val running: Boolean = false,
    val step: String = "",
    val result: PrepResult? = null,
    val error: String? = null,
)

/** 硬链接管理页状态。 */
data class HardLinksState(
    val loading: Boolean = false,
    val busy: Boolean = false,
    val groups: List<HardLinkGroup> = emptyList(),
    val error: String? = null,
)

/** 设置页展示的配置快照。 */
data class SettingsState(
    val port: Int,
    val token: String,
    val allowAllStorage: Boolean,
    val autoStartOnBoot: Boolean,
    val daemonEnabled: Boolean,
)

/**
 * 主界面 ViewModel：持有 root 状态、HTTP 桥状态与一次性提示消息。
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = BridgePrefs(app)

    /** HTTP 桥运行状态（直接暴露 BridgeManager 的 StateFlow）。 */
    val bridgeState: StateFlow<BridgeState> = BridgeManager.state

    var rootStatus by mutableStateOf(RootStatus.UNKNOWN)
        private set

    /** 目录浏览状态：优先恢复上次成功打开的目录。 */
    var browser by mutableStateOf(
        BrowserState(path = prefs.lastBrowserPath ?: BridgeUrl.ANDROID_DATA_ROOT),
    )
        private set

    private var browserLoaded = false

    /** 一次性提示消息（Snackbar 用）。 */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: MutableSharedFlow<String> get() = _messages

    /** 通过 HTTP 桥播放过的文件历史（含显示别名，最新的在前）。 */
    var history by mutableStateOf(prefs.historyEntries)
        private set

    init {
        checkRoot()
        // App 被杀死后服务可能仍在后台运行，启动时探测一下并接管状态。
        viewModelScope.launch {
            withContext(Dispatchers.IO) { BridgeManager.recover(getApplication()) }
        }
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

    /** 首次进入浏览页时加载上次打开过的目录（没有记录时加载 Android/data 根目录）。 */
    fun ensureBrowserLoaded() {
        if (browserLoaded) return
        browserLoaded = true
        browse(browser.path)
    }

    /** 读取指定目录内容（通过 root 的 ls，不受 FUSE 限制）。 */
    fun browse(path: String) {
        // 显式打开目录后，切换回浏览页时不再重复触发首次加载。
        browserLoaded = true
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
                // 记住成功打开的目录，下次进来直接恢复。
                prefs.lastBrowserPath = path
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

    /** 通过完整路径快速打开目录。 */
    fun openPath(raw: String) {
        val trimmed = raw.trim()
        val path = if (trimmed.length > 1) trimmed.trimEnd('/') else trimmed
        if (!path.startsWith("/") || path == "/") {
            postMessage("请输入以 / 开头的完整目录路径")
            return
        }
        browse(path)
    }

    /**
     * 跳转到历史播放文件所在的目录（通过 [browse] 加载，由界面切到浏览页）。
     * @return 路径有效并已发起加载时返回 true。
     */
    fun openHistoryDirectory(publicPath: String): Boolean {
        val dir = publicPath.substringBeforeLast('/', "")
        if (dir.isEmpty()) return false
        browse(dir)
        return true
    }

    // ---------- HTTP 桥播放 ----------

    /**
     * 把浏览器里某个文件的公开完整路径（以 /storage/emulated/0 开头）拼成 HTTP 桥地址；
     * 服务未运行时返回 null（此时地址没有意义）。
     */
    fun httpUrlFor(publicPath: String): String? {
        val state = bridgeState.value
        if (!state.running || state.port <= 0) return null
        return BridgeUrl.fileUrl(state.port, prefs.token, publicPath)
    }

    /**
     * 用 HTTP 桥 + MX Player 播放某个公开完整路径的文件：
     * 服务没启动会先启动并等待就绪，再拼出带令牌的本机地址交给 MX Player；
     * 同时把该文件记入首页的历史播放列表。
     */
    fun playWithBridge(publicPath: String) {
        viewModelScope.launch {
            if (MxPlayer.findInstalled(getApplication()) == null) {
                postMessage("未安装 MX Player")
                return@launch
            }
            history = prefs.rememberPlayed(publicPath)
            if (!bridgeState.value.running) {
                postMessage("正在启动本地服务…")
                startBridge()
                withTimeoutOrNull(30_000L) {
                    bridgeState.first { it.running || it.error != null }
                }
            }
            val state = bridgeState.value
            if (!state.running) {
                postMessage(state.error?.let { "启动本地服务失败：$it" } ?: "启动本地服务超时，请回首页查看状态")
                return@launch
            }
            val url = BridgeUrl.fileUrl(state.port, prefs.token, publicPath)
            if (!MxPlayer.play(getApplication(), Uri.parse(url), publicPath.substringAfterLast('/'))) {
                postMessage("无法拉起 MX Player")
            }
        }
    }

    /** 设置历史播放条目的显示别名；传空字符串删除别名。 */
    fun setHistoryAlias(path: String, alias: String) {
        history = prefs.setHistoryAlias(path, alias)
    }

    /** 删除一条历史播放记录。 */
    fun removeHistory(path: String) {
        history = prefs.removeHistory(path)
    }

    /** 清空全部历史播放记录。 */
    fun clearHistory() {
        history = prefs.clearHistory()
    }

    // ---------- 播放副本准备器（B 方案） ----------

    /** 准备器的界面状态。 */
    var prep by mutableStateOf(PrepState())
        private set

    // ---------- 设置 ----------

    /** 设置页的配置快照（与 SharedPreferences 同步）。 */
    var settings by mutableStateOf(
        SettingsState(
            port = prefs.port,
            token = prefs.token,
            allowAllStorage = prefs.allowAllStorage,
            autoStartOnBoot = prefs.autoStartOnBoot,
            daemonEnabled = prefs.daemonEnabled,
        ),
    )
        private set

    /** 设置监听端口；若服务正在运行则提示需要重启生效。 */
    fun setPort(port: Int) {
        prefs.port = port
        settings = settings.copy(port = port)
        notifyRestartIfRunning()
    }

    /** 设置是否放开整个内部存储。 */
    fun setAllowAllStorage(allow: Boolean) {
        prefs.allowAllStorage = allow
        settings = settings.copy(allowAllStorage = allow)
        notifyRestartIfRunning()
    }

    /** 设置是否开机自启。 */
    fun setAutoStartOnBoot(auto: Boolean) {
        prefs.autoStartOnBoot = auto
        settings = settings.copy(autoStartOnBoot = auto)
    }

    /** 设置是否开启后台守护进程。 */
    fun setDaemonEnabled(enabled: Boolean) {
        prefs.daemonEnabled = enabled
        settings = settings.copy(daemonEnabled = enabled)
        notifyRestartIfRunning()
    }

    /** 重新生成访问令牌。 */
    fun regenerateToken() {
        val token = prefs.regenerateToken()
        settings = settings.copy(token = token)
        notifyRestartIfRunning()
    }

    private fun notifyRestartIfRunning() {
        val state = bridgeState.value
        if (state.running || state.starting) {
            postMessage("已保存，重启服务后生效")
        }
    }

    /** 为当前目录下的 m3u8 生成播放副本（硬链接到 Download/数据桥）。 */
    fun preparePlaylist(fileName: String) {
        if (prep.running) return
        if (MxPlayer.findInstalled(getApplication()) == null) {
            postMessage("未安装 MX Player")
            return
        }
        val m3u8Path = "${browser.path}/$fileName"
        prep = PrepState(running = true, step = "正在读取播放列表…")
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    PrepManager.prepare(getApplication(), m3u8Path) { step ->
                        prep = prep.copy(step = step)
                    }
                }
            }
            prep = outcome.fold(
                onSuccess = { PrepState(result = it) },
                onFailure = { PrepState(error = it.message ?: "准备播放副本失败") },
            )
        }
    }

    /** 关闭准备器结果/错误弹窗。 */
    fun dismissPrep() {
        if (!prep.running) prep = PrepState()
    }

    // ---------- 硬链接管理 ----------

    /** 硬链接管理页状态。 */
    var hardLinks by mutableStateOf(HardLinksState())
        private set

    /** 扫描 Download/数据桥 下已准备的播放副本及哪些文件是硬链接。 */
    fun loadHardLinks() {
        if (hardLinks.loading || hardLinks.busy) return
        hardLinks = hardLinks.copy(loading = true, error = null)
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) { runCatching { HardLinkManager.scan() } }
            hardLinks = outcome.fold(
                onSuccess = { hardLinks.copy(loading = false, groups = it, error = null) },
                onFailure = { hardLinks.copy(loading = false, error = it.message ?: "读取硬链接失败") },
            )
        }
    }

    /** 删除一个硬链接/副本文件（不影响原始视频）。 */
    fun deleteHardLinkFile(publicPath: String) {
        if (hardLinks.busy) return
        hardLinks = hardLinks.copy(busy = true)
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    if (!HardLinkManager.deleteFile(publicPath)) {
                        error("删除失败，请确认已授予 root 权限")
                    }
                }
            }
            hardLinks = if (outcome.isSuccess) {
                val groups = hardLinks.groups.mapNotNull { group ->
                    val files = group.files.filterNot { it.publicPath == publicPath }
                    if (files.isEmpty()) null else group.copy(files = files)
                }
                hardLinks.copy(busy = false, groups = groups)
            } else {
                hardLinks.copy(busy = false)
            }
            postMessage(outcome.fold(onSuccess = { "已删除" }, onFailure = { it.message ?: "删除失败" }))
        }
    }

    /** 删除整个播放副本目录（其中的硬链接与副本文件一并移除）。 */
    fun deleteHardLinkGroup(publicDir: String) {
        if (hardLinks.busy) return
        hardLinks = hardLinks.copy(busy = true)
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    if (!HardLinkManager.deleteGroup(publicDir)) {
                        error("删除失败，请确认已授予 root 权限")
                    }
                }
            }
            hardLinks = if (outcome.isSuccess) {
                hardLinks.copy(
                    busy = false,
                    groups = hardLinks.groups.filterNot { it.publicDir == publicDir },
                )
            } else {
                hardLinks.copy(busy = false)
            }
            postMessage(outcome.fold(onSuccess = { "已删除整个副本" }, onFailure = { it.message ?: "删除失败" }))
        }
    }

    /** 用 MX Player 按文件路径打开已准备好的 m3u8 副本。 */
    fun playPrepared() {
        val result = prep.result ?: return
        val file = File(result.m3u8Path)
        if (!MxPlayer.play(getApplication(), Uri.fromFile(file), file.name)) {
            postMessage("无法拉起 MX Player")
        }
    }
}