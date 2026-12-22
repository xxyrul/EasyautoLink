package dev.caraalink.update

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Pure version comparison, GitHub release JSON parsing, SHA-256 checksum verification,
 * and APK signing certificate verification against the currently installed app.
 */
object UpdateVerifier {

    private val SHA256_REGEX = Regex("\\b([a-fA-F0-9]{64})\\b")
    private val BODY_SHA_REGEX = Regex("(?i)sha[-_ ]?256\\s*[:=]\\s*`?([a-fA-F0-9]{64})`?")

    /**
     * Compares dotted numeric versions and optional semver pre-release tags:
     * - 1.10.0 > 1.9.9
     * - 1.3.1 > 1.3
     * - 2.0.0 > 2.0.0-beta.1
     * - 2.0.0-beta.2 > 2.0.0-beta.1
     * - 2.0.1-beta.1 > 2.0.0
     */
    fun isNewer(latest: String, installed: String): Boolean {
        val a = parseVersion(latest)
        val b = parseVersion(installed)
        for (i in 0 until maxOf(a.core.size, b.core.size)) {
            val diff = a.core.getOrElse(i) { 0 } - b.core.getOrElse(i) { 0 }
            if (diff != 0) return diff > 0
        }
        val aPre = a.prerelease
        val bPre = b.prerelease
        if (aPre == null && bPre == null) return false
        if (aPre == null) return true  // stable beats prerelease of same core version
        if (bPre == null) return false // prerelease never beats stable of same core version
        return comparePrerelease(aPre, bPre) > 0
    }

    private data class ParsedVersion(val core: List<Int>, val prerelease: String?)

    private fun parseVersion(raw: String): ParsedVersion {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore('+')
        val dash = clean.indexOf('-')
        val coreStr = if (dash >= 0) clean.substring(0, dash) else clean
        val preStr = if (dash >= 0) clean.substring(dash + 1).takeIf { it.isNotBlank() } else null
        val coreParts = coreStr.split('.').map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        return ParsedVersion(coreParts, preStr)
    }

    private fun comparePrerelease(a: String, b: String): Int {
        val aParts = a.split('.')
        val bParts = b.split('.')
        for (i in 0 until maxOf(aParts.size, bParts.size)) {
            val ap = aParts.getOrNull(i) ?: return -1
            val bp = bParts.getOrNull(i) ?: return 1
            val ai = ap.toIntOrNull()
            val bi = bp.toIntOrNull()
            val cmp = when {
                ai != null && bi != null -> ai.compareTo(bi)
                ai != null -> -1 // numeric identifiers have lower precedence than non-numeric
                bi != null -> 1
                else -> ap.compareTo(bp, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    /** Handles both `/releases/latest` (JSON object) and `/releases` (JSON array). */
    fun selectLatestRelease(jsonBody: String, includePrereleases: Boolean): ReleaseInfo? {
        val parsed = JSONTokener(jsonBody.trim()).nextValue()
        return when (parsed) {
            is JSONObject -> {
                if (parsed.optBoolean("draft", false)) return null
                if (!includePrereleases && parsed.optBoolean("prerelease", false)) return null
                parseReleaseObject(parsed)
            }
            is JSONArray -> {
                var best: ReleaseInfo? = null
                for (i in 0 until parsed.length()) {
                    val obj = parsed.optJSONObject(i) ?: continue
                    if (obj.optBoolean("draft", false)) continue
                    if (!includePrereleases && obj.optBoolean("prerelease", false)) continue
                    val candidate = parseReleaseObject(obj)
                    if (best == null || isNewer(candidate.version, best.version)) {
                        best = candidate
                    }
                }
                best
            }
            else -> null
        }
    }

    fun parseReleaseObject(json: JSONObject): ReleaseInfo {
        val tagName = json.optString("tag_name", "")
        val version = tagName.trim().removePrefix("v").removePrefix("V")
        val title = json.optString("name", "").ifBlank { "EasyautoLink $tagName" }
        val notes = json.optString("body", "").trim()
        val publishedAt = json.optString("published_at", "")
        val htmlUrl = json.optString("html_url", "")
        val isPrerelease = json.optBoolean("prerelease", false)

        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize = 0L
        var digestSha: String? = null
        var shaAssetUrl: String? = null

        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "").takeIf { it.isNotBlank() } ?: continue
                if (apkUrl == null && name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = url
                    apkName = name
                    apkSize = asset.optLong("size", 0L)
                    val digest = asset.optString("digest", "")
                    if (digest.startsWith("sha256:", ignoreCase = true)) {
                        digestSha = digest.substringAfter(':').trim().lowercase().takeIf { it.length == 64 }
                    }
                } else if (name.endsWith(".sha256", ignoreCase = true) || name.endsWith(".sha256sum", ignoreCase = true)) {
                    if (apkName == null || name.startsWith(apkName, ignoreCase = true) || shaAssetUrl == null) {
                        shaAssetUrl = url
                    }
                }
            }
        }

        val bodySha = BODY_SHA_REGEX.find(notes)?.groupValues?.getOrNull(1)?.lowercase()
        val expectedSha = digestSha ?: bodySha

        return ReleaseInfo(
            version = version,
            tagName = tagName,
            title = title,
            notes = notes,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            apkUrl = apkUrl,
            apkName = apkName,
            apkSizeBytes = apkSize,
            expectedSha256 = expectedSha,
            sha256AssetUrl = shaAssetUrl,
            isPrerelease = isPrerelease,
        )
    }

    /** Parses `sha256sum` output (`<64-hex>  EasyautoLink.apk`) or a plain 64-hex digest string. */
    fun parseSha256Text(text: String, expectedFileName: String? = null): String? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (!expectedFileName.isNullOrBlank()) {
            lines.firstOrNull { it.contains(expectedFileName, ignoreCase = true) }?.let { line ->
                SHA256_REGEX.find(line)?.groupValues?.getOrNull(1)?.let { return it.lowercase() }
            }
        }
        return lines.firstNotNullOfOrNull { line -> SHA256_REGEX.find(line)?.groupValues?.getOrNull(1)?.lowercase() }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).toHex()
    }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().toHex()
    }

    fun verifyChecksum(actualHex: String, expectedHex: String?): ChecksumStatus {
        val expected = expectedHex?.trim()?.lowercase()
        if (expected.isNullOrBlank() || expected.length != 64) return ChecksumStatus.MISSING
        return if (actualHex.trim().lowercase() == expected) ChecksumStatus.MATCHED else ChecksumStatus.MISMATCH
    }

    /**
     * Confirms the downloaded APK carries a signing certificate matching the installed app.
     * Prevents installing tampered or differently-signed updates.
     */
    fun verifyApkSignatureMatchesInstalled(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists() || apkFile.length() == 0L) return false
        val pm = context.packageManager
        val installedPkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }.getOrNull()
        } ?: return false

        val archivePkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } ?: return false

        val installedSigners = installedPkg.signingInfo?.apkContentsSigners
            ?.map { sha256Hex(it.toByteArray()) }
            ?.toSet()
            .orEmpty()
        val archiveSigners = archivePkg.signingInfo?.apkContentsSigners
            ?.map { sha256Hex(it.toByteArray()) }
            ?.toSet()
            .orEmpty()

        if (installedSigners.isEmpty() || archiveSigners.isEmpty()) return false
        return archiveSigners == installedSigners || installedSigners.any { it in archiveSigners }
    }

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (b in this@toHex) {
            val v = b.toInt() and 0xFF
            append(HEX[v ushr 4])
            append(HEX[v and 0x0F])
        }
    }

    private const val HEX = "0123456789abcdef"
}
