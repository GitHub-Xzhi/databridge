package org.xzhi.databridge

import android.app.Application
import android.os.StrictMode
import com.topjohnwu.superuser.Shell

/**
 * 应用入口：初始化 libsu 的默认 root Shell 配置，并关闭 file:// URI 暴露检查。
 * libsu 的默认 Builder 会在首次调用 Shell.getShell() 时触发 root 授权弹窗。
 */
class DataBridgeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 准备器会把 Download/数据桥 下的 m3u8 用 file:// 交给 MX Player，
        // Android 7+ 默认会拦 FileUriExposedException，这里清空 VM 策略放行。
        StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().build())

        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setContext(this)
                .setTimeout(10),
        )
    }
}