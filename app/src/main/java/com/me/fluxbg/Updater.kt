package com.me.fluxbg

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

internal object Updater {
    const val REPO = "Kurtis-Lam/fluxbg"
    const val LATEST_RELEASE_URL = "https://api.github.com/repos/$REPO/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO/releases/latest"
    private const val MAX_REDIRECTS = 5

    data class Release(
        val version: String,
        val tag: String,
        val apkUrl: String,
        val pageUrl: String,
        val notes: String,
        val sizeBytes: Long
    )

    fun normalizeVersion(raw: String?): String {
        val s = raw?.trim().orEmpty()
        return if (s.startsWith("v", ignoreCase = true)) s.substring(1).trim() else s
    }

    private fun parseParts(raw: String?): IntArray {
        var s = normalizeVersion(raw)
        val dash = s.indexOf('-')
        if (dash >= 0) s = s.substring(0, dash)
        if (s.isEmpty()) return intArrayOf(0)
        return s.split('.').map { it.trim().toIntOrNull() ?: 0 }.toIntArray()
    }

    fun compareVersions(a: String?, b: String?): Int {
        val pa = parseParts(a)
        val pb = parseParts(b)
        val len = maxOf(pa.size, pb.size)
        for (i in 0 until len) {
            val va = if (i < pa.size) pa[i] else 0
            val vb = if (i < pb.size) pb[i] else 0
            if (va != vb) return if (va < vb) -1 else 1
        }
        return 0
    }

    fun isUpdateRequired(currentVersion: String?, latestVersion: String?): Boolean {
        val cur = normalizeVersion(currentVersion)
        val latest = normalizeVersion(latestVersion)
        if (cur.isEmpty() || latest.isEmpty()) return false
        return compareVersions(cur, latest) < 0
    }

    fun parseRelease(json: String): Release {
        val obj = JSONObject(json)
        val tag = obj.optString("tag_name", "").trim()
        val version = normalizeVersion(tag)
        if (version.isEmpty()) throw IOException("Release has no tag_name.")
        val pageUrl = obj.optString("html_url", RELEASES_PAGE_URL).trim().ifEmpty { RELEASES_PAGE_URL }
        val notes = obj.optString("body", "").trim()

        var apkUrl = ""
        var sizeBytes = -1L
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                if (name.lowercase(Locale.ROOT).endsWith(".apk") && url.startsWith("https://")) {
                    apkUrl = url
                    sizeBytes = asset.optLong("size", -1L)
                    break
                }
            }
        }
        return Release(version, tag, apkUrl, pageUrl, notes, sizeBytes)
    }

    fun fetchLatest(): Release {
        val conn = (URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "fluxbg-Android")
            val code = conn.responseCode
            val stream = if (code < 400) conn.inputStream else conn.errorStream
            val buf = ByteArrayOutputStream()
            stream?.use { it.copyTo(buf) }
            if (code !in 200..299) {
                throw IOException("GitHub returned HTTP $code")
            }
            return parseRelease(buf.toString("UTF-8"))
        } finally {
            conn.disconnect()
        }
    }

    fun downloadApk(url: String, dest: File, onProgress: (Int, Long, Long) -> Unit) {
        if (!url.startsWith("https://")) throw IOException("Invalid APK download URL.")
        val parent = dest.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw IOException("Could not create update folder.")
        }
        val tmp = File(parent, "${dest.name}.part")
        var currentUrl = url
        var conn: HttpURLConnection? = null
        try {
            for (hop in 0..MAX_REDIRECTS) {
                if (!currentUrl.startsWith("https://")) {
                    throw IOException("Refusing non-HTTPS redirect.")
                }
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15000
                    readTimeout = 60000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "fluxbg-Android")
                }
                val code = conn.responseCode
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    val next = conn.getHeaderField("Location")
                    conn.disconnect()
                    conn = null
                    if (next.isNullOrEmpty()) throw IOException("Redirect missing Location header.")
                    currentUrl = URL(URL(currentUrl), next).toString()
                    continue
                }
                if (code !in 200..299) {
                    throw IOException("Download failed (HTTP $code).")
                }
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { output ->
                        val buf = ByteArray(16384)
                        var done = 0L
                        var lastPct = -1
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            done += n
                            val pct = if (total > 0) minOf(100, ((done * 100) / total).toInt()) else -1
                            if (pct != lastPct || total <= 0) {
                                lastPct = pct
                                onProgress(pct, done, total)
                            }
                        }
                        output.flush()
                    }
                }
                if (dest.exists() && !dest.delete()) {
                    throw IOException("Could not replace previous update file.")
                }
                if (!tmp.renameTo(dest)) {
                    throw IOException("Could not finalize downloaded APK.")
                }
                return
            }
            throw IOException("Too many redirects while downloading APK.")
        } catch (e: IOException) {
            if (tmp.exists()) tmp.delete()
            throw e
        } finally {
            conn?.disconnect()
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return ""
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}
