package org.xzhi.databridge.mx

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** 拉起 MX Player 的工具。 */
object MxPlayer {
    /** MX Player 的包名：Pro 版优先，其次免费版。 */
    private val PACKAGES = listOf(
        "com.mxtech.videoplayer.pro",
        "com.mxtech.videoplayer.ad",
    )

    /** 找出已安装的 MX Player 包名；未安装返回 null。 */
    fun findInstalled(context: Context): String? {
        val pm = context.packageManager
        return PACKAGES.firstOrNull { pkg ->
            try {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
    }

    /** 按扩展名猜 MIME 类型（MX Player 主要看 MIME 分发播放器）。 */
    fun mimeType(fileName: String): String =
        when (fileName.substringAfterLast('.', "").lowercase()) {
            "m3u8" -> "application/x-mpegURL"
            "ts" -> "video/mp2t"
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/avi"
            "mov" -> "video/quicktime"
            "flv" -> "video/x-flv"
            "webm" -> "video/webm"
            "wmv" -> "video/x-ms-wmv"
            "3gp" -> "video/3gpp"
            else -> "video/*"
        }

    /**
     * 让已安装的 MX Player 打开一个 URI（http:// 或 file://）。
     * @return 是否成功拉起
     */
    fun play(context: Context, uri: Uri, fileName: String): Boolean {
        val pkg = findInstalled(context) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setPackage(pkg)
            setDataAndType(uri, mimeType(fileName))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}