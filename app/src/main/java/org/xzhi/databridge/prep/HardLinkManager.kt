package org.xzhi.databridge.prep

import org.xzhi.databridge.bridge.BridgeUrl
import org.xzhi.databridge.root.RootShell

/** 播放副本目录里的一个文件。 */
data class HardLinkFile(
    /** 文件名。 */
    val name: String,
    /** 公开完整路径（/storage/emulated/0/...）。 */
    val publicPath: String,
    /** 文件 inode 的硬链接数（stat %h）；大于 1 表示是硬链接。 */
    val linkCount: Int,
    /** 文件大小（字节）。 */
    val sizeBytes: Long,
) {
    /** 是否硬链接（与其它路径共用同一份数据）。 */
    val isHardLink: Boolean get() = linkCount > 1
}

/** 一个播放副本目录（对应一个准备过的 m3u8）。 */
data class HardLinkGroup(
    /** 目录名，例如播放列表名。 */
    val name: String,
    /** 目录公开完整路径（/storage/emulated/0/Download/数据桥/...）。 */
    val publicDir: String,
    /** 目录下的文件列表。 */
    val files: List<HardLinkFile>,
) {
    /** 其中硬链接文件的数量。 */
    val hardLinkCount: Int get() = files.count { it.isHardLink }
}

/**
 * 硬链接管理：扫描 Download/数据桥 下准备器产生的播放副本，
 * 通过 stat 的硬链接数判断哪些文件是硬链接，并支持删除单个硬链接或整个副本目录。
 * 删除只作用于副本目录，不会删除原始视频文件。
 */
object HardLinkManager {
    /** 准备器的公开输出根目录。 */
    const val OUTPUT_ROOT: String = PrepManager.OUTPUT_ROOT

    /** /storage/emulated/0 对应的底层真实路径前缀。 */
    private const val BACKING_ROOT = "/data/media/0"

    /**
     * 扫描所有播放副本目录（阻塞，需在 IO 线程调用，且需要 root）。
     * @throws IllegalStateException 无法执行扫描时抛出，message 可直接展示
     */
    fun scan(): List<HardLinkGroup> {
        val root = PrepManager.toBackingPath(OUTPUT_ROOT)
        val script = """
            root=${RootShell.quote(root)}
            if [ -d "${'$'}root" ]; then
              for d in "${'$'}root"/*; do
                [ -d "${'$'}d" ] || continue
                printf 'D|%s\n' "${'$'}d"
                for f in "${'$'}d"/*; do
                  [ -f "${'$'}f" ] || continue
                  stat -c 'F|%h|%s|%n' "${'$'}f" 2>/dev/null || printf 'F|1|0|%s\n' "${'$'}f"
                done
              done
            fi
        """.trimIndent()
        val out = RootShell.runScript(script)
            ?: throw IllegalStateException("无法读取硬链接目录，请确认已授予 root 权限")
        return parseScanOutput(out)
    }

    /** 把一个文件（硬链接或副本）从 Download/数据桥 中删除；目录空了顺手删掉目录。 */
    fun deleteFile(publicPath: String): Boolean {
        val parts = managedRelativeParts(publicPath) ?: return false
        if (parts.size != 2) return false
        val backingPath = PrepManager.toBackingPath("$OUTPUT_ROOT/${parts[0]}/${parts[1]}")
        val backingDir = PrepManager.toBackingPath("$OUTPUT_ROOT/${parts[0]}")
        val cmd = "rm -f ${RootShell.quote(backingPath)}; rmdir ${RootShell.quote(backingDir)} 2>/dev/null; true"
        return RootShell.run(cmd) != null
    }

    /** 删除整个播放副本目录（其中的硬链接与副本文件一并移除）。 */
    fun deleteGroup(publicDir: String): Boolean {
        val trimmed = publicDir.trimEnd('/')
        val parts = managedRelativeParts(trimmed) ?: return false
        if (parts.size != 1) return false
        val backingDir = PrepManager.toBackingPath("$OUTPUT_ROOT/${parts[0]}")
        return RootShell.run("rm -rf ${RootShell.quote(backingDir)}") != null
    }

    /**
     * 解析扫描脚本输出（纯函数，可单测）：
     * - `D|目录绝对路径` 开始一个新分组；
     * - `F|硬链接数|大小|文件绝对路径` 是该分组下的文件（路径可包含 `|`）。
     */
    fun parseScanOutput(lines: List<String>): List<HardLinkGroup> {
        val groups = LinkedHashMap<String, MutableList<HardLinkFile>>()
        var currentDir: String? = null
        var currentBackingDir: String? = null
        for (raw in lines) {
            val line = raw.trimEnd('\r', '\n')
            when {
                line.startsWith("D|") -> {
                    val backingDir = line.removePrefix("D|").trimEnd('/')
                    if (backingDir.isEmpty()) continue
                    val publicDir = toPublicPath(backingDir)
                    currentDir = publicDir
                    currentBackingDir = backingDir
                    groups.getOrPut(publicDir) { mutableListOf() }
                }

                line.startsWith("F|") -> {
                    val dir = currentDir ?: continue
                    val dirBacking = currentBackingDir ?: continue
                    val parts = line.split('|', limit = 4)
                    if (parts.size < 4) continue
                    val backingPath = parts[3]
                    // 只接受当前目录的直接子文件，忽略格式异常的输出。
                    if (backingPath.substringBeforeLast('/', "") != dirBacking) continue
                    val name = backingPath.substringAfterLast('/')
                    if (name.isEmpty()) continue
                    groups[dir]?.add(
                        HardLinkFile(
                            name = name,
                            publicPath = toPublicPath(backingPath),
                            linkCount = parts[1].toIntOrNull() ?: 1,
                            sizeBytes = parts[2].toLongOrNull() ?: 0L,
                        ),
                    )
                }
            }
        }
        return groups.mapNotNull { (publicDir, files) ->
            if (files.isEmpty()) {
                null
            } else {
                HardLinkGroup(
                    name = publicDir.substringAfterLast('/'),
                    publicDir = publicDir,
                    files = files.sortedBy { it.name },
                )
            }
        }.sortedBy { it.name }
    }

    /** 把受管理的相对路径拆成路径段；越界或包含非法段时返回 null。 */
    private fun managedRelativeParts(path: String): List<String>? {
        if (!path.startsWith("$OUTPUT_ROOT/")) return null
        val parts = path.removePrefix("$OUTPUT_ROOT/").split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
        return parts
    }

    /** 把 /data/media/0/... 的底层路径映射回 /storage/emulated/0/... 公开路径。 */
    private fun toPublicPath(backingPath: String): String =
        if (backingPath.startsWith(BACKING_ROOT)) {
            BridgeUrl.PUBLIC_ROOT + backingPath.removePrefix(BACKING_ROOT)
        } else {
            backingPath
        }
}
