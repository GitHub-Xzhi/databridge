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

        /** 默认端口。 */
        const val DEFAULT_PORT = 18080
    }
}