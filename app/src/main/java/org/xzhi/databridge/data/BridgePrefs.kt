package org.xzhi.databridge.data

import android.content.Context
import java.security.SecureRandom

/**
 * 数据桥的本地配置（SharedPreferences）。
 * 目前放 HTTP 桥相关的设置：端口、访问令牌、允许范围、开机自启。
 */
class BridgePrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** HTTP 监听端口（只监听 127.0.0.1）；0 表示让服务挑随机端口。 */
    var port: Int
        get() = prefs.getInt(KEY_PORT, DEFAULT_PORT)
        set(value) = prefs.edit().putInt(KEY_PORT, value).apply()

    /** URL 访问令牌；首次读取时生成并持久化。 */
    var token: String
        get() {
            val existing = prefs.getString(KEY_TOKEN, null)
            if (!existing.isNullOrEmpty()) return existing
            val generated = generateToken()
            prefs.edit().putString(KEY_TOKEN, generated).apply()
            return generated
        }
        set(value) = prefs.edit().putString(KEY_TOKEN, value).apply()

    /** 是否把整个 /storage/emulated/0 放进允许范围（默认只允许 Android/data）。 */
    var allowAllStorage: Boolean
        get() = prefs.getBoolean(KEY_ALLOW_ALL_STORAGE, false)
        set(value) = prefs.edit().putBoolean(KEY_ALLOW_ALL_STORAGE, value).apply()

    /** 开机自动启动 HTTP 桥服务。 */
    var autoStartOnBoot: Boolean
        get() = prefs.getBoolean(KEY_AUTO_START, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_START, value).apply()

    /** 是否用守护进程模式运行本地服务（退出或划掉 App 后仍在后台看护并自动重启）。 */
    var daemonEnabled: Boolean
        get() = prefs.getBoolean(KEY_DAEMON, true)
        set(value) = prefs.edit().putBoolean(KEY_DAEMON, value).apply()

    /** 用 HTTP 桥播放过的文件完整路径，最新的在前。 */
    var history: List<String>
        get() = prefs.getString(KEY_HISTORY, null)
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            ?: emptyList()
        set(value) = prefs.edit().putString(KEY_HISTORY, value.joinToString("\n")).apply()

    /** 记住一次 HTTP 桥播放：去重后移到最前，超出上限的旧记录丢弃。 */
    fun rememberPlayed(path: String): List<String> {
        val updated = (listOf(path) + history.filterNot { it == path }).take(MAX_HISTORY)
        history = updated
        return updated
    }

    /** 上次成功打开的目录完整路径，下次进入浏览页时恢复。 */
    var lastBrowserPath: String?
        get() = prefs.getString(KEY_BROWSER_PATH, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_BROWSER_PATH, value).apply()

    /** 重新生成访问令牌并返回新值。 */
    fun regenerateToken(): String = generateToken().also { token = it }

    private fun generateToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val PREFS_NAME = "databridge"
        private const val KEY_PORT = "http_port"
        private const val KEY_TOKEN = "http_token"
        private const val KEY_ALLOW_ALL_STORAGE = "allow_all_storage"
        private const val KEY_AUTO_START = "auto_start_on_boot"
        private const val KEY_DAEMON = "daemon_enabled"
        private const val KEY_BROWSER_PATH = "last_browser_path"
        private const val KEY_HISTORY = "play_history"

        /** 历史播放最多保留的条数。 */
        private const val MAX_HISTORY = 30

        /** 默认端口。 */
        const val DEFAULT_PORT = 18080
    }
}