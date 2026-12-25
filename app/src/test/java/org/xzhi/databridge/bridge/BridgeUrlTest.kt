package org.xzhi.databridge.bridge

import org.junit.Assert.assertEquals
import org.junit.Test

class BridgeUrlTest {

    @Test
    fun fileUrl_shouldMapPublicPathWithToken() {
        val url = BridgeUrl.fileUrl(
            port = 18080,
            token = "abc123",
            publicPath = "/storage/emulated/0/Android/data/cc.vod.mov/files/video_0.ts",
        )
        assertEquals(
            "http://127.0.0.1:18080/t/abc123/storage/emulated/0/Android/data/cc.vod.mov/files/video_0.ts",
            url,
        )
    }

    @Test
    fun fileUrl_shouldEncodeSpacesAndKeepSlashes() {
        val url = BridgeUrl.fileUrl(
            port = 18080,
            token = "t",
            publicPath = "/storage/emulated/0/Download/数据桥 测试/my list.m3u8",
        )
        assertEquals(
            "http://127.0.0.1:18080/t/t/storage/emulated/0/Download/%E6%95%B0%E6%8D%AE%E6%A1%A5%20%E6%B5%8B%E8%AF%95/my%20list.m3u8",
            url,
        )
    }

    @Test
    fun encodePath_shouldPreserveRelativePrefix() {
        assertEquals("Android/data/a%20b", BridgeUrl.encodePath("Android/data/a b"))
    }

    @Test
    fun constants_shouldMatchPublicRoot() {
        assertEquals("/storage/emulated/0/Android/data", BridgeUrl.ANDROID_DATA_ROOT)
    }
}