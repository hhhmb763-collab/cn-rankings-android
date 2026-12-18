package io.github.hhhmb763collab.cnrankings

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class UpdateInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String?,
)

object Updater {
    private const val LATEST_API =
        "https://api.github.com/repos/hhhmb763-collab/cn-rankings-android/releases/latest"

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "0.0.0"

    /** 返回新版信息；已是最新版返回 null；网络/接口异常抛错，调用方中文提示。 */
    suspend fun check(current: String): UpdateInfo? = withContext(Dispatchers.IO) {
        val conn = URL(LATEST_API).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 20000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "cn-rankings-android")
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw IllegalStateException("GitHub 接口 HTTP $code")
        val json = JSONObject(body)
        val tag = json.optString("tag_name").removePrefix("v").trim()
        if (tag.isEmpty() || compareVersions(tag, current) <= 0) return@withContext null
        val assets = json.optJSONArray("assets")
        var apkUrl = ""
        var size = 0L
        var sha: String? = null
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                    apkUrl = a.optString("browser_download_url")
                    size = a.optLong("size", 0)
                    sha = a.optString("digest").removePrefix("sha256:")
                        .takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }?.lowercase()
                    break
                }
            }
        }
        if (apkUrl.isEmpty()) throw IllegalStateException("最新版没有安装包")
        UpdateInfo(
            version = tag,
            notes = json.optString("body").trim(),
            apkUrl = apkUrl,
            sizeBytes = size,
            sha256 = sha,
        )
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = a.split(".").map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val pb = b.split(".").map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = (pa.getOrElse(i) { 0 }) - (pb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /**
     * 下载到缓存目录并校验大小与 sha256（有 digest 时）。
     * onProgress(已下载字节, 总字节)；协程取消即中止下载并删半成品。
     */
    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Long, Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "cn-rankings-${info.version}.apk")
        val tmp = File(dir, "cn-rankings-${info.version}.apk.part")
        tmp.delete()
        val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "cn-rankings-android")
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("下载 HTTP $code")
            val total = if (info.sizeBytes > 0) info.sizeBytes else conn.contentLengthLong
            var done = 0L
            var lastReport = 0L
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (done - lastReport >= 128 * 1024 || done == total) {
                            lastReport = done
                            withContext(Dispatchers.Main) { onProgress(done, total) }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        } finally {
            conn.disconnect()
        }
        if (info.sizeBytes > 0 && tmp.length() != info.sizeBytes) {
            tmp.delete()
            throw IllegalStateException("安装包大小校验失败，请重试")
        }
        if (info.sha256 != null) {
            val digest = MessageDigest.getInstance("SHA-256")
            tmp.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (hex != info.sha256) {
                tmp.delete()
                throw IllegalStateException("安装包校验失败，请重试")
            }
        }
        target.delete()
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        target
    }
}
