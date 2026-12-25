package org.xzhi.databridge.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.xzhi.databridge.data.BridgePrefs

/**
 * 开机（及应用更新）广播接收器：
 * 开启了「开机自动启动」时拉起 HTTP 桥前台服务。
 * Android 14+ 允许 BOOT_COMPLETED 接收器启动前台服务。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            ACTION_QUICKBOOT_POWERON,
            -> {
                if (BridgePrefs(context).autoStartOnBoot) {
                    BridgeService.start(context)
                }
            }
        }
    }

    companion object {
        /** 部分厂商（HTC 等）的快速开机广播。 */
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}