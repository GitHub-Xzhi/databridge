package org.xzhi.databridge.bridge

import java.net.URLEncoder

/** HTTP 桥 URL 相关的纯函数（可在纯 JVM 单元测试里验证）。 */
object BridgeUrl {
    /** 对外公开的路径前缀（与 Go 服务的 -public 默认值一致）。 */
    const val PUBLIC_ROOT = "/storage/emulated/0"

    /** 默认允许访问的路径前缀：Android/data。 */
    const val ANDROID_DATA_ROOT = "/storage/emulated/0/Android/data"

    /**
     * 拼出本地 HTTP 文件地址：
     * `http://127.0.0.1:<port>/t/<token>/storage/emulated/0/...`
     *
     * @param publicPath 以 [PUBLIC_ROOT] 开头的公开路径，例如
     *   `/storage/emulated/0/Android/data/cc.vod.mov/.../video_0.ts`
     */
    fun fileUrl(port: Int, token: String, publicPath: String): String {
        val normalized = if (publicPath.startsWith("/")) publicPath else "/$publicPath"
        return "http://127.0.0.1:$port/t/$token${encodePath(normalized)}"
    }

    /** 逐段做百分号编码（空格等），保留路径分隔斜杠。 */
    fun encodePath(path: String): String =
        path.split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
}