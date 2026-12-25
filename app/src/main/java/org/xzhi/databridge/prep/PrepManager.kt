package org.xzhi.databridge.prep

import android.content.Context
import org.xzhi.databridge.bridge.BridgeUrl
import org.xzhi.databridge.root.RootShell
import java.io.File

/** 播放副本准备结果（全部为 /storage/emulated/0 公开路径）。 */
data class PrepResult(
    /** 输出目录，例如 /storage/emulated/0/Download/数据桥/xxx */
    val dstDir: String,
    /** 重写后的 m3u8 路径 */
    val m3u8Path: String,
    /** 需要准备的分片总数 */
    val total: Int,
    /** 链接/复制失败的分片名 */
    val failed: List<String>,
)

/**
 * m3u8 播放副本准备器：
 * 用 root 把分片硬链接（失败则复制）到 Download/数据桥/<播放列表名>/，
 * 并把 m3u8 里的分片路径改写成同目录下的相对文件名，让 MX Player 可以直接按文件路径打开。
 */
object PrepManager {
    /** 准备器的公开输出根目录。 */
    const val OUTPUT_ROOT = BridgeUrl.PUBLIC_ROOT + "/Download/数据桥"

    /** /storage/emulated/0 在底层文件系统里的真实路径，root 操作走这里更稳。 */
    private const val BACKING_ROOT = "/data/media/0"

    /** 把 /storage/emulated/0/... 的公开路径转成 /data/media/0/... 的真实路径。 */
    fun toBackingPath(publicPath: String): String =
        if (publicPath.startsWith(BridgeUrl.PUBLIC_ROOT)) {
            BACKING_ROOT + publicPath.removePrefix(BridgeUrl.PUBLIC_ROOT)
        } else {
            publicPath
        }

    /**
     * 为一个 m3u8 生成播放副本（阻塞，需在 IO 线程调用）。
     * @param m3u8Path 原始 m3u8 的公开路径
     * @param onStep   进度文案回调
     * @throws IllegalStateException 失败时抛出，message 可直接展示
     */
    fun prepare(context: Context, m3u8Path: String, onStep: (String) -> Unit = {}): PrepResult {
        val fileName = m3u8Path.substringAfterLast('/')
        if (!fileName.lowercase().endsWith(".m3u8")) {
            throw IllegalStateException("只能为 .m3u8 文件生成播放副本")
        }
        val baseName = fileName.dropLast(".m3u8".length).ifEmpty { "playlist" }

        onStep("正在读取播放列表…")
        val original = RootShell.readText(toBackingPath(m3u8Path))
            ?: throw IllegalStateException("无法读取播放列表：$m3u8Path")

        val rewritten = M3u8Rewriter.rewrite(m3u8Path, original)
        if (rewritten.links.isEmpty()) {
            throw IllegalStateException("播放列表里没有可准备的分片")
        }

        // 重写后的 m3u8 先写到应用缓存，再交给 root 复制到输出目录。
        val cacheDir = File(context.cacheDir, "prep").apply { mkdirs() }
        val cacheM3u8 = File(cacheDir, fileName)
        cacheM3u8.writeText(rewritten.content)

        val dstDirBacking = "$BACKING_ROOT/Download/数据桥/$baseName"
        val dstM3u8Backing = "$dstDirBacking/$fileName"

        onStep("正在准备 ${rewritten.links.size} 个分片（硬链接，不占额外空间）…")
        val script = buildString {
            appendLine("mkdir -p ${RootShell.quote(dstDirBacking)}")
            for (link in rewritten.links) {
                val src = RootShell.quote(toBackingPath(link.sourcePath))
                val dst = RootShell.quote("$dstDirBacking/${link.targetName}")
                // 已存在则跳过（重复准备很快）；硬链接失败（如跨分区）退回复制。
                appendLine(
                    "if [ ! -e $dst ]; then " +
                        "ln $src $dst 2>/dev/null || cp $src $dst 2>/dev/null || echo ${RootShell.quote("FAIL ${link.targetName}")}; fi",
                )
            }
        }
        val out = RootShell.runScript(script) ?: throw IllegalStateException("执行分片准备脚本失败")
        val failed = out.filter { it.startsWith("FAIL ") }.map { it.removePrefix("FAIL ").trim() }

        onStep("正在写入播放列表…")
        val copied = RootShell.run(
            "cp -f ${RootShell.quote(cacheM3u8.absolutePath)} ${RootShell.quote(dstM3u8Backing)}",
        ) != null
        cacheM3u8.delete()
        if (!copied) throw IllegalStateException("写入播放列表失败")

        return PrepResult(
            dstDir = "$OUTPUT_ROOT/$baseName",
            m3u8Path = "${BridgeUrl.PUBLIC_ROOT}/Download/数据桥/$baseName/$fileName",
            total = rewritten.links.size,
            failed = failed,
        )
    }
}