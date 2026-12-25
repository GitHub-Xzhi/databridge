package org.xzhi.databridge

import android.app.Application
import com.topjohnwu.superuser.Shell

/**
 * 应用入口：初始化 libsu 的默认 root Shell 配置。
 * 这里的默认 Builder 会在首次调用 Shell.getShell() 时触发 root 授权弹窗。
 */
class DataBridgeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Shell.setDefaultBuilder(
            Shell.Builder.create()
                .setContext(this)
                .setTimeout(10),
        )
    }
}