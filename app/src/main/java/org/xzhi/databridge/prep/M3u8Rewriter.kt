package org.xzhi.databridge.prep

/**
 * m3u8 重写器（纯函数，可单测）：
 * - 把非注释行的分片路径统一改成「仅文件名」（分片与 m3u8 放在同一目录）；
 * - 收集需要硬链接到目标目录的源文件列表（按目标文件名去重）。
 */
object M3u8Rewriter {

    /** 一个需要链接到目标目录的分片。 */
    data class Link(val sourcePath: String, val targetName: String)

    /** 重写结果。 */
    data class Result(val content: String, val links: List<Link>)

    /**
     * @param m3u8Path 原始 m3u8 的公开路径（用于把相对分片路径补全成绝对路径）
     * @param content  原始 m3u8 文本
     */
    fun rewrite(m3u8Path: String, content: String): Result {
        val sourceDir = m3u8Path.substringBeforeLast('/', "")
        val links = LinkedHashMap<String, Link>() // targetName -> Link，保持出现顺序
        val outLines = ArrayList<String>()

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim()
            when {
                line.isEmpty() || line.startsWith("#") -> outLines.add(rawLine)

                line.startsWith("http://", ignoreCase = true) ||
                    line.startsWith("https://", ignoreCase = true) -> outLines.add(line)

                else -> {
                    val clean = line.substringBefore('?').substringBefore('#')
                    val name = clean.substringAfterLast('/')
                    if (name.isEmpty()) {
                        outLines.add(line)
                    } else {
                        val source = if (clean.startsWith("/")) {
                            clean
                        } else if (sourceDir.isEmpty()) {
                            clean
                        } else {
                            "$sourceDir/$clean"
                        }
                        links.putIfAbsent(name, Link(source, name))
                        outLines.add(name)
                    }
                }
            }
        }
        return Result(outLines.joinToString("\n") + "\n", links.values.toList())
    }
}