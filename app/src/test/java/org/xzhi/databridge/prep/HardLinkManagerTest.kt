package org.xzhi.databridge.prep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardLinkManagerTest {

    @Test
    fun parseScanOutput_groupsFilesAndMarksHardLinks() {
        val lines = listOf(
            "D|/data/media/0/Download/数据桥/list_a",
            "F|2|1048576|/data/media/0/Download/数据桥/list_a/video_0.ts",
            "F|1|2048|/data/media/0/Download/数据桥/list_a/list.m3u8",
            "D|/data/media/0/Download/数据桥/list_b",
            "F|3|4096|/data/media/0/Download/数据桥/list_b/seg_1.ts",
            "F|1|1024|/data/media/0/Download/数据桥/list_b/seg 2|extra.ts",
        )

        val groups = HardLinkManager.parseScanOutput(lines)

        assertEquals(listOf("list_a", "list_b"), groups.map { it.name })
        val a = groups[0]
        assertEquals("/storage/emulated/0/Download/数据桥/list_a", a.publicDir)
        assertEquals(1, a.hardLinkCount)
        val listM3u8 = a.files.first { it.name == "list.m3u8" }
        assertEquals("/storage/emulated/0/Download/数据桥/list_a/list.m3u8", listM3u8.publicPath)
        assertEquals(1, listM3u8.linkCount)
        assertFalse(listM3u8.isHardLink)
        val video = a.files.first { it.name == "video_0.ts" }
        assertEquals(2, video.linkCount)
        assertTrue(video.isHardLink)
        assertEquals(1048576L, video.sizeBytes)

        val b = groups[1]
        assertEquals(1, b.hardLinkCount)
        assertEquals(listOf("seg 2|extra.ts", "seg_1.ts"), b.files.map { it.name })
        assertEquals("/storage/emulated/0/Download/数据桥/list_b/seg 2|extra.ts", b.files[0].publicPath)
        assertTrue(b.files[1].isHardLink)
    }

    @Test
    fun parseScanOutput_ignoresEmptyDirectoriesAndInvalidLines() {
        val groups = HardLinkManager.parseScanOutput(
            listOf(
                "D|/data/media/0/Download/数据桥/empty",
                "F|1|10|/data/media/0/Download/数据桥/empty",
                "garbage",
                "F|1|1|/data/media/0/Download/数据桥/empty/only.ts",
            ),
        )
        assertEquals(1, groups.size)
        assertEquals("only.ts", groups[0].files.single().name)
    }
}
