package org.xzhi.databridge.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.xzhi.databridge.MainActivity
import org.xzhi.databridge.R
import org.xzhi.databridge.bridge.BridgeManager
import org.xzhi.databridge.bridge.BridgeState
import org.xzhi.databridge.data.BridgePrefs

/**
 * HTTP 桥前台服务：
 * 负责把 [BridgeManager] 启动的本地服务挂在常驻通知上，避免 App 退到后台后被系统回收。
 */
class BridgeService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        // 监听桥状态，实时刷新通知文案（端口、错误信息等）。
        scope.launch {
            BridgeManager.state.collect { state ->
                if (state.running || state.starting || state.error != null) {
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action ?: ACTION_START) {
            ACTION_STOP -> handleStop()
            else -> handleStart()
        }
        // 非守护模式不依赖系统重建；退出或划掉 App 后由 App 主动停止服务。
        return if (BridgePrefs(this).daemonEnabled) START_STICKY else START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!BridgePrefs(this).daemonEnabled) {
            // 非守护模式：划掉 App 任务后不保留后台服务与本地进程。
            handleStop()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** 进入前台并启动本地服务；失败时撤掉通知并结束服务（错误状态保留在 BridgeManager.state 里）。 */
    private fun handleStart() {
        // 先把通知挂上去，满足前台服务 5 秒内必须调用 startForeground 的要求。
        val notification = buildNotification(BridgeState(starting = true))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        scope.launch {
            val ok = BridgeManager.start(this@BridgeService)
            if (!ok) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun handleStop() {
        scope.launch {
            BridgeManager.stop()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: BridgeState): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BridgeService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = when {
            state.error != null -> getString(R.string.notif_status_failed, state.error)
            state.running -> getString(R.string.notif_status_running, state.port)
            else -> getString(R.string.notif_status_starting)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentIntent)
            .addAction(0, getString(R.string.notif_action_stop), stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "bridge_service"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_START = "org.xzhi.databridge.action.START"
        const val ACTION_STOP = "org.xzhi.databridge.action.STOP"

        /** 启动 HTTP 桥前台服务。 */
        fun start(context: Context) {
            val intent = Intent(context, BridgeService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        /** 停止 HTTP 桥前台服务（会一并停掉本地进程）。 */
        fun stop(context: Context) {
            val app = context.applicationContext
            val intent = Intent(app, BridgeService::class.java).setAction(ACTION_STOP)
            try {
                app.startService(intent)
            } catch (_: Exception) {
                // Android 8+ 后台不允许启动 Service 时的兜底：直接停服务并异步结束本地进程。
                app.stopService(Intent(app, BridgeService::class.java))
                BridgeManager.stopAsync()
            }
        }
    }
}