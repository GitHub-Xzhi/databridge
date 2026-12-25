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
import org.xzhi.databridge.root.RootShell
import org.xzhi.databridge.service.BridgeService

/** root 权限状态。 */
enum class RootStatus { UNKNOWN, CHECKING, GRANTED, DENIED }

/**
 * 主界面 ViewModel：持有 root 状态、HTTP 桥状态与一次性提示消息。
 */
class MainViewModel(app: Application) : AndroidViewModel(app) {

    /** HTTP 桥运行状态（直接暴露 BridgeManager 的 StateFlow）。 */
    val bridgeState: StateFlow<BridgeState> = BridgeManager.state

    var rootStatus by mutableStateOf(RootStatus.UNKNOWN)
        private set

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
}