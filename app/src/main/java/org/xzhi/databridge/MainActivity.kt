package org.xzhi.databridge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.xzhi.databridge.data.BridgePrefs
import org.xzhi.databridge.service.BridgeService
import org.xzhi.databridge.ui.DataBridgeApp

/** 数据桥主界面。 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            DataBridgeApp()
        }
    }

    override fun onDestroy() {
        // 非守护模式：按返回键退出 App 时停掉前台服务与本地进程；切到后台（Home）不受影响。
        if (isFinishing && !BridgePrefs(applicationContext).daemonEnabled) {
            BridgeService.stop(applicationContext)
        }
        super.onDestroy()
    }
}