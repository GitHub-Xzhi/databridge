package org.xzhi.databridge.root

import com.topjohnwu.superuser.Shell

/** 目录项（`ls` 的输出行）。 */
data class DirEntry(val name: String, val isDirectory: Boolean)

/**
 * root 命令的薄封装（libsu）。
 * 所有方法都是阻塞调用，请在协程的 Dispatchers.IO 里调用。
 */
object RootShell {

    /** 尝试获取 root Shell；可能触发系统 root 授权弹窗，耗时数秒。 */
    fun ensureRoot(): Boolean = try {
        Shell.getShell().isRoot
    } catch (_: Throwable) {
        false
    }

    /**
     * 执行单条 shell 命令，成功返回 stdout 行列表；失败返回 null。
     * 命令中的路径参数请先用 [quote] 转义。
     */
    fun run(command: String): List<String>? {
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val result = Shell.cmd(command).to(out, err).exec()
        return if (result.isSuccess) out else null
    }

    /** 列出目录内容（仅一层）；目录名以 `/` 结尾作为标记。失败返回 null。 */
    fun listDir(path: String): List<DirEntry>? {
        val out = run("ls -1pA ${quote(path)}") ?: return null
        return out.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
            .map { if (it.endsWith("/")) DirEntry(it.dropLast(1), true) else DirEntry(it, false) }
            .toList()
    }

    /** 读取文本文件（逐行返回后以 \n 拼回）。失败返回 null。 */
    fun readText(path: String): String? =
        run("cat ${quote(path)}")?.joinToString("\n")

    /**
     * 把一段 shell 脚本通过 stdin 交给 root shell 执行（类似 source），返回 stdout 行列表；失败返回 null。
     * 注意：脚本里不要写 exit，否则会结束 libsu 的常驻 shell。
     */
    fun runScript(script: String): List<String>? {
        val out = mutableListOf<String>()
        val err = mutableListOf<String>()
        val result = Shell.cmd(script.byteInputStream()).to(out, err).exec()
        return if (result.isSuccess) out else null
    }

    /** 把字符串包成 POSIX shell 单引号字面量。 */
    fun quote(arg: String): String = "'" + arg.replace("'", "'\"'\"'") + "'"
}