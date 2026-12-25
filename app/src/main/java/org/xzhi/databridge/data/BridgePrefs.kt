package org.xzhi.databridge.data

import android.content.Context
import java.security.SecureRandom
import java.util.Base64

/** 首页历史播放条目：文件完整路径 + 可选显示别名。 */
data class HistoryEntry(val path: String, val alias: String = "") {
    /** 原文件名。 */
    val fileName: String get() = path.substringAfterLast('/')

    /** 列表标题：有别名显示别名，否则显示原文件名。 */
    val displayName: String get() = alias.ifBlank { fileName }

    /** 文件所在目录的完整路径。 */
    val directory: String get() = path.substringBeforeLast('/', "")
}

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

    /** 历史播放条目（含显示别名），最新的在前。 */
    val historyEntries: List<HistoryEntry>
        get() {
            val aliases = historyAliases
            return history.map { HistoryEntry(it, aliases[it].orEmpty()) }
        }

    /** 历史播放的显示别名：完整路径 -> 别名。编码成 Base64 后存入 StringSet，避免路径/别名含特殊字符。 */
    private var historyAliases: Map<String, String>
        get() = prefs.getStringSet(KEY_HISTORY_ALIASES, null)
            ?.mapNotNull(::decodeAliasEntry)
            ?.toMap()
            ?: emptyMap()
        set(value) {
            val encoded = value.filterValues { it.isNotBlank() }
                .map { (path, alias) -> encodeAliasEntry(path, alias) }.toSet()
            prefs.edit().putStringSet(KEY_HISTORY_ALIASES, encoded).apply()
        }

    /** 记住一次 HTTP 桥播放：去重后移到最前，超出上限的旧记录及孤立别名丢弃。 */
    fun rememberPlayed(path: String): List<HistoryEntry> {
        val updated = (listOf(path) + history.filterNot { it == path }).take(MAX_HISTORY)
        history = updated
        val kept = updated.toSet()
        val aliases = historyAliases
        if (aliases.keys.any { it !in kept }) {
            historyAliases = aliases.filterKeys { it in kept }
        }
        return historyEntries
    }

    /** 设置或删除（alias 为空）某条历史播放的显示别名。 */
    fun setHistoryAlias(path: String, alias: String): List<HistoryEntry> {
        val trimmed = alias.trim()
        if (path in history) {
            val updated = historyAliases.toMutableMap()
            if (trimmed.isEmpty()) updated.remove(path) else updated[path] = trimmed
            historyAliases = updated
        }
        return historyEntries
    }

    /** 删除一条历史播放记录及其别名。 */
    fun removeHistory(path: String): List<HistoryEntry> {
        history = history.filterNot { it == path }
        val aliases = historyAliases
        if (path in aliases) historyAliases = aliases - path
        return historyEntries
    }

    /** 清空全部历史播放记录及其别名。 */
    fun clearHistory(): List<HistoryEntry> {
        history = emptyList()
        historyAliases = emptyMap()
        return historyEntries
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

    /** 把「路径 -> 别名」编码成一条 URL-safe Base64 字符串（`.` 分隔，不含特殊字符）。 */
    private fun encodeAliasEntry(path: String, alias: String): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        return encoder.encodeToString(path.toByteArray(Charsets.UTF_8)) + "." +
            encoder.encodeToString(alias.toByteArray(Charsets.UTF_8))
    }

    /** 解码 [encodeAliasEntry] 生成的条目；格式非法时返回 null。 */
    private fun decodeAliasEntry(raw: String): Pair<String, String>? {
        val sep = raw.indexOf('.')
        if (sep <= 0 || sep == raw.lastIndex) return null
        return try {
            val decoder = Base64.getUrlDecoder()
            val path = String(decoder.decode(raw.substring(0, sep)), Charsets.UTF_8)
            val alias = String(decoder.decode(raw.substring(sep + 1)), Charsets.UTF_8)
            if (path.isEmpty() || alias.isBlank()) null else path to alias
        } catch (_: IllegalArgumentException) {
            null
        }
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
        private const val KEY_HISTORY_ALIASES = "history_aliases"

        /** 历史播放最多保留的条数。 */
        private const val MAX_HISTORY = 30

        /** 默认端口。 */
        const val DEFAULT_PORT = 18080
    }
}