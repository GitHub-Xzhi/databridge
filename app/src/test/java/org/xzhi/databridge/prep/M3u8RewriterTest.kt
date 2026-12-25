package org.xzhi.databridge.prep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3u8RewriterTest {

    @Test
    fun rewrite_absolutePaths_toRelativeNamesAndLinks() {
        val src = "/storage/emulated/0/Android/data/cc.vod.mov/files/video"
        val text = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXTINF:3.12,
            $src/video_0.ts
            #EXTINF:3.12,
            $src/video_1.ts
            #EXT-X-DISCONTINUITY
            #EXTINF:4.68,
            $src/video_2.ts
        """.trimIndent()

        val result = M3u8Rewriter.rewrite("$src/list.m3u8", text)

        assertEquals(
            listOf("$src/video_0.ts", "$src/video_1.ts", "$src/video_2.ts"),
            result.links.map { it.sourcePath },
        )
        assertEquals(listOf("video_0.ts", "video_1.ts", "video_2.ts"), result.links.map { it.targetName })
        assertTrue(result.content.contains("#EXTINF:3.12,\nvideo_0.ts"))
        assertTrue(result.content.contains("#EXT-X-DISCONTINUITY"))
        assertTrue(!result.content.contains("/storage/emulated/0"))
    }

    @Test
    fun rewrite_relativePaths_resolvedAgainstM3u8Dir() {
        val dir = "/storage/emulated/0/Download/a b"
        val text = "#EXTM3U\n#EXTINF:1,\nseg_0.ts\n#EXTINF:1,\nsub/seg_1.ts?token=1\n"

        val result = M3u8Rewriter.rewrite("$dir/index.m3u8", text)

        assertEquals(
            listOf("$dir/seg_0.ts", "$dir/sub/seg_1.ts"),
            result.links.map { it.sourcePath },
        )
        // 子目录里的分片扁平化到同一目录，只保留文件名
        assertEquals(listOf("seg_0.ts", "seg_1.ts"), result.links.map { it.targetName })
    }

    @Test
    fun rewrite_keepsRemoteLines_andDedupes() {
        val text = """
            #EXTM3U
            #EXTINF:1,
            https://cdn.example.com/a.ts
            #EXTINF:1,
            /sdcard/video_0.ts
            #EXTINF:1,
            /sdcard/video_0.ts
        """.trimIndent()

        val result = M3u8Rewriter.rewrite("/sdcard/x.m3u8", text)

        assertEquals(listOf("video_0.ts"), result.links.map { it.targetName })
        assertTrue(result.content.contains("https://cdn.example.com/a.ts"))
    }
}