package org.xzhi.databridge.bridge

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.xzhi.databridge.data.BridgePrefs
import org.xzhi.databridge.root.RootShell
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** HTTP 桥的运行状态。 */
data class BridgeState(
    val starting: Boolean = false,
    val running: Boolean = false,
    val port: Int = 0,
    val error: String? = null,
)

/**
 * HTTP 桥服务的进程管理（单例）。
 *
 * 通过 `su -c` 以 root 身份启动打包在 jniLibs 里的 Go 本地 HTTP 服务
 * （libdatabridge_http.so），从它的标准输出读取 `LISTEN <addr>` 拿到实际端口；
 * 停止时先请求 `POST /t/<token>/__shutdown` 优雅退出，再兜底杀进程。
 */
object BridgeManager {
    /** 二进制在 APK 的 lib/arm64-v8a 下，安装后位于 applicationInfo.nativeLibraryDir。 */
    const val NATIVE_NAME = "libdatabridge_http.so"

    private const val LISTEN_PREFIX = "LISTEN "
    private const val START_TIMEOUT_MS = 30_000L
    private const val STOP_WAIT_MS = 1_500L

    private val lock = Any()

    private val _state = MutableStateFlow(BridgeState())
    val state: StateFlow<BridgeState> = _state.asStateFlow()

    private var process: Process? = null
    private var activeToken: String = ""

    /** 启动时请求的端口；服务还在启动阶段（state.port 为 0）时，停止流程用它尝试优雅关闭。 */
    private var activePort: Int = 0

    /** 服务二进制路径。 */
    fun binaryFile(context: Context): File =
        File(context.applicationContext.applicationInfo.nativeLibraryDir, NATIVE_NAME)

    /** 是否正在运行或启动中。 */
    fun isActive(): Boolean = process?.isAlive == true || _state.value.starting

    /**
     * 启动本地 HTTP 服务（阻塞，需在 IO 线程调用）。
     * @return 是否成功拿到端口并进入运行状态。
     */
    fun start(context: Context): Boolean = synchronized(lock) {
        val app = context.applicationContext
        if (process?.isAlive == true) return _state.value.running

        _state.value = BridgeState(starting = true)

        val binary = binaryFile(app)
        if (!binary.isFile || !binary.canExecute()) {
            _state.value = BridgeState(error = "本地服务二进制不存在或不可执行：${binary.absolutePath}")
            return false
        }
        if (!RootShell.ensureRoot()) {
            _state.value = BridgeState(error = "没有拿到 root 权限")
            return false
        }

        // 先清掉可能残留的旧服务进程：App 被覆盖安装、进程被杀或系统重启前台服务时，
        // 旧的 root 子进程不会跟着退出，继续占用端口会导致新实例绑定失败。
        killStaleProcesses()

        val prefs = BridgePrefs(app)
        val token = prefs.token
        val port = prefs.port.coerceIn(0, 65535)
        val allow = if (prefs.allowAllStorage) BridgeUrl.PUBLIC_ROOT else BridgeUrl.ANDROID_DATA_ROOT

        // root 直接读 /data/media/0，不受 Android 11+ 对 Android/data 的 FUSE 限制。
        val args = mutableListOf(
            RootShell.quote(binary.absolutePath),
            "-addr", RootShell.quote("127.0.0.1:$port"),
            "-token", RootShell.quote(token),
            "-allow", RootShell.quote(allow),
        )
        // 守护进程模式：由 Go 服务的 -daemon 看护 HTTP 子进程，App 退出后仍保持运行并自动重启。
        // 非守护模式：把 App 的 PID 交给服务，App 进程退出后服务自行停止，不留孤儿进程。
        if (prefs.daemonEnabled) {
            args += "-daemon"
        } else {
            args += listOf("-parent", android.os.Process.myPid().toString())
        }
        val command = "exec " + args.joinToString(" ")

        val stderr = StringBuilder()
        val latch = CountDownLatch(1)
        // 在读取线程里写入，主线程经 latch 之后读取，涉及跨线程可见性。
        val listenPort = intArrayOf(0)

        return try {
            val proc = ProcessBuilder("su", "-c", command).start()
            process = proc
            activeToken = token
            activePort = port

            // 读 stdout：等待 `LISTEN 127.0.0.1:<port>`。
            Thread {
                try {
                    BufferedReader(InputStreamReader(proc.inputStream)).useLines { lines ->
                        lines.forEach { line ->
                            if (line.startsWith(LISTEN_PREFIX)) {
                                listenPort[0] = line.substringAfterLast(':').trim().toIntOrNull() ?: 0
                                latch.countDown()
                            }
                        }
                    }
                } catch (_: Throwable) {
                    // 进程被结束时流会关闭，忽略即可
                }
            }.apply {
                name = "databridge-http-stdout"
                isDaemon = true
                start()
            }

            // 读 stderr：启动失败时作为错误信息展示。
            Thread {
                try {
                    BufferedReader(InputStreamReader(proc.errorStream)).useLines { lines ->
                        lines.forEach { line ->
                            synchronized(stderr) { stderr.appendLine(line) }
                        }
                    }
                } catch (_: Throwable) {
                    // 同上
                }
            }.apply {
                name = "databridge-http-stderr"
                isDaemon = true
                start()
            }

            val deadline = System.currentTimeMillis() + START_TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                if (latch.await(50, TimeUnit.MILLISECONDS)) break
                if (!proc.isAlive) break
            }

            if (listenPort[0] <= 0 || !proc.isAlive) {
                proc.destroyForcibly()
                process = null
                activePort = 0
                val message = synchronized(stderr) { stderr.toString().trim() }
                _state.value = BridgeState(error = startErrorMessage(port, message))
                false
            } else {
                _state.value = BridgeState(running = true, port = listenPort[0])
                true
            }
        } catch (t: Throwable) {
            process = null
            activePort = 0
            _state.value = BridgeState(error = t.message ?: "启动本地服务失败")
            false
        }
    }

    /** 停止本地 HTTP 服务（阻塞，需在 IO 线程调用）。 */
    fun stop() = synchronized(lock) {
        val proc = process
        val port = _state.value.port.takeIf { it > 0 } ?: activePort
        val token = activeToken
        if (port > 0 && token.isNotEmpty()) {
            // 先让 Go 服务自己优雅退出；守护进程模式下 HTTP 子进程退出后守护进程也会跟着退出。
            runCatching { postShutdown(port, token) }
        }
        if (proc != null) {
            try {
                proc.waitFor(STOP_WAIT_MS, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            if (proc.isAlive) {
                proc.destroy()
                try {
                    proc.waitFor(500, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            if (proc.isAlive) proc.destroyForcibly()
        } else if (port > 0 && token.isNotEmpty()) {
            // 服务不是当前进程拉起的（例如退出 App 后由守护进程留在后台）：等端口关闭。
            val deadline = System.currentTimeMillis() + STOP_WAIT_MS
            while (System.currentTimeMillis() < deadline && ping(port, token)) {
                runCatching { Thread.sleep(50) }
            }
        }
        // 兜底：如果还有本服务进程在响应（例如守护进程/子进程没退干净），直接清掉残留进程。
        if (port > 0 && token.isNotEmpty() && ping(port, token)) {
            killStaleProcesses()
        }
        process = null
        activeToken = ""
        activePort = 0
        _state.value = BridgeState()
    }

    /** 在后台线程停止服务；供不支持从后台启动 Service 的兜底路径使用。 */
    fun stopAsync() {
        Thread({ stop() }, "databridge-stop").start()
    }

    /**
     * 探测并接管已经在后台运行的服务（例如退出 App 后由守护进程保留的实例）。
     * 这样重新打开 App 时首页能显示「运行中」，也能直接手动停止。
     */
    fun recover(context: Context): Boolean = synchronized(lock) {
        if (process?.isAlive == true || _state.value.running || _state.value.starting) {
            return _state.value.running
        }
        val prefs = BridgePrefs(context.applicationContext)
        val port = prefs.port
        if (port !in 1..65535) return false
        val token = prefs.token
        if (!ping(port, token)) return false
        activeToken = token
        activePort = port
        _state.value = BridgeState(running = true, port = port)
        true
    }

    /**
     * 杀掉残留的旧 DataBridge 服务进程。
     * 用单次 grep 批量扫描 /proc/<pid>/cmdline 与 comm，避免逐个进程 fork 外部命令
     * 导致启动要等上数秒；不依赖各机型 toybox ps 的参数支持。
     */
    private fun killStaleProcesses() {
        val matched = buildList {
            RootShell.run("grep -lF ${RootShell.quote(NATIVE_NAME)} /proc/[0-9]*/cmdline 2>/dev/null")
                ?.let(::addAll)
            RootShell.run("grep -lF ${RootShell.quote("libdatabridge")} /proc/[0-9]*/comm 2>/dev/null")
                ?.let(::addAll)
        }
        val pids = matched.mapNotNull { line ->
            Regex("^/proc/(\\d+)/").find(line.trim())?.groupValues?.get(1)?.toIntOrNull()
        }.distinct()
        if (pids.isEmpty()) return
        RootShell.run("kill -9 " + pids.joinToString(" "))
        // 给内核一点时间回收监听套接字，避免紧接着的新进程绑定失败。
        runCatching { Thread.sleep(150) }
    }

    /** 把 Go 服务的启动错误转成更容易理解的提示；识别不了就原样展示。 */
    private fun startErrorMessage(port: Int, raw: String): String = when {
        raw.isEmpty() -> "本地服务未能启动（等待超时或进程提前退出）"
        raw.contains("address already in use", ignoreCase = true) ->
            "端口 127.0.0.1:$port 已被占用：请关闭占用该端口的程序，或在「设置」里更换端口后重试。"
        else -> raw
    }

    /** 请求 Go 服务的 __shutdown 接口（仅本机回环）。 */
    private fun postShutdown(port: Int, token: String) {
        val conn = URL("http://127.0.0.1:$port/t/$token/__shutdown")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 500
            conn.readTimeout = 500
            conn.connect()
            conn.responseCode
        } finally {
            conn.disconnect()
        }
    }

    /** 探测本机 HTTP 服务是否存活（GET /t/<token>/__ping 返回 200）。 */
    private fun ping(port: Int, token: String): Boolean {
        val conn = URL("http://127.0.0.1:$port/t/$token/__ping")
            .openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 300
            conn.readTimeout = 300
            conn.connect()
            conn.responseCode == 200
        } catch (_: Throwable) {
            false
        } finally {
            conn.disconnect()
        }
    }
}