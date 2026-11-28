package com.eclipsevault.ficshelf.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import com.eclipsevault.ficshelf.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.coroutineContext

private const val REPOSITORY = "solah438-hub/FicShelf"
private const val API_URL = "https://api.github.com/repos/$REPOSITORY/releases/latest"
internal const val RELEASES_URL = "https://github.com/$REPOSITORY/releases"
private const val APK_NAME = "FicShelf.apk"
private const val MAX_APK_BYTES = 200L * 1024 * 1024
private const val MAX_RELEASE_BYTES = 2 * 1024 * 1024

internal data class GitHubRelease(
    val tag: String,
    val notes: String,
    val version: ReleaseVersion,
    val asset: ReleaseAsset?
)

internal data class ReleaseAsset(val url: URI, val size: Long, val digest: ByteArray)

internal class UpdateProblem(message: String) : IOException(message)

internal class GitHubUpdates(private val context: Context) {
    private val installedVersion = checkNotNull(ReleaseVersion.parse(BuildConfig.VERSION_NAME))

    suspend fun latest(): GitHubRelease? = withContext(Dispatchers.IO) {
        val response = open(URI(API_URL), "application/vnd.github+json")
        val release = try {
            if (response.responseCode == 404) return@withContext null
            if (response.responseCode == 403 || response.responseCode == 429) {
                throw UpdateProblem("GitHub limited update checks. Try again later.")
            }
            if (response.responseCode != 200) throw IOException("Release lookup failed")
            val bytes = response.inputStream.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    if (output.size() + count > MAX_RELEASE_BYTES) throw IOException("Release response is too large")
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
            JSONObject(bytes.toString(Charsets.UTF_8))
        } finally {
            response.disconnect()
        }

        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return@withContext null
        val tag = release.getString("tag_name")
        val version = ReleaseVersion.parse(tag)
            ?: throw UpdateProblem("The latest GitHub release has an unsupported version tag.")
        if (version <= installedVersion) return@withContext null
        val assets = release.getJSONArray("assets")
        val asset = (0 until assets.length())
            .map(assets::getJSONObject)
            .firstOrNull { it.optString("name") == APK_NAME && it.optString("state") == "uploaded" }
            ?.let { readAsset(tag, it) }

        val notes = if (release.isNull("body")) "" else release.optString("body").take(12_000)
        GitHubRelease(tag, notes, version, asset)
    }

    suspend fun download(release: GitHubRelease, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val asset = checkNotNull(release.asset)
        val directory = File(context.cacheDir, "app-updates").apply { mkdirs() }
        val partial = File.createTempFile("ficshelf-", ".apk", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val response = openDownload(asset.url)
            try {
                partial.outputStream().buffered().use { output ->
                    response.inputStream.buffered().use { input ->
                        var received = 0L
                        var lastPercent = 0
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count == -1) break
                            received += count
                            if (received > asset.size) throw IOException("APK exceeds the release asset size")
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            val percent = (received * 100 / asset.size).toInt()
                            if (percent > lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                        if (received != asset.size) throw IOException("APK download is incomplete")
                    }
                }
            } finally {
                response.disconnect()
            }

            if (!MessageDigest.isEqual(asset.digest, digest.digest())) {
                throw UpdateProblem("The APK failed its integrity check.")
            }
            verifyApk(partial, release.version)
            val apk = File(directory, APK_NAME)
            if (!partial.renameTo(apk)) throw IOException("Could not save the downloaded APK")
            apk
        } finally {
            partial.delete()
        }
    }

    private fun readAsset(tag: String, asset: JSONObject): ReleaseAsset? {
        val size = asset.optLong("size")
        val digest = asset.optString("digest")
        val expectedPath = "/$REPOSITORY/releases/download/$tag/$APK_NAME"
        val url = runCatching { URI(asset.getString("browser_download_url")) }.getOrNull() ?: return null
        if (!isHttpsHost(url, "github.com") || url.path != expectedPath) return null
        if (size !in 1..MAX_APK_BYTES || !digest.matches(Regex("sha256:[0-9a-fA-F]{64}"))) return null
        val bytes = digest.removePrefix("sha256:").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        return ReleaseAsset(url, size, bytes)
    }

    private fun openDownload(initialUrl: URI): HttpsURLConnection {
        var url = initialUrl
        repeat(5) {
            if (!isHttpsHost(url, "github.com") && !isHttpsHost(url, "release-assets.githubusercontent.com") &&
                !isHttpsHost(url, "objects.githubusercontent.com")
            ) {
                throw IOException("Unexpected APK download host")
            }
            val response = open(url, "application/octet-stream")
            try {
                val code = response.responseCode
                if (code == 200) return response
                val location = response.getHeaderField("Location")
                if (code !in listOf(301, 302, 303, 307, 308) || location == null) {
                    throw IOException("APK download failed")
                }
                url = url.resolve(location)
            } catch (error: Exception) {
                response.disconnect()
                throw error
            }
            response.disconnect()
        }
        throw IOException("Too many APK redirects")
    }

    private fun isHttpsHost(url: URI, host: String): Boolean =
        url.scheme == "https" && url.host == host && url.userInfo == null &&
            (url.port == -1 || url.port == 443)

    private fun open(url: URI, accept: String): HttpsURLConnection =
        (url.toURL().openConnection() as HttpsURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "FicShelf/${BuildConfig.VERSION_NAME}")
        }

    @Suppress("DEPRECATION")
    private fun verifyApk(file: File, expectedVersion: ReleaseVersion) {
        val manager = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val downloaded = manager.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw UpdateProblem("The downloaded file is not a readable Android APK.")
        val installed = manager.getPackageInfo(context.packageName, flags)

        if (downloaded.packageName != installed.packageName ||
            downloaded.versionName?.let(ReleaseVersion::parse) != expectedVersion ||
            PackageInfoCompat.getLongVersionCode(downloaded) <= PackageInfoCompat.getLongVersionCode(installed)
        ) {
            throw UpdateProblem("The downloaded APK does not match this FicShelf update.")
        }

        val installedSigners = signers(installed)
        if (installedSigners.isEmpty() || signers(downloaded) != installedSigners) {
            throw UpdateProblem("The APK was signed with a different key from the installed app.")
        }
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) {
        info.signingInfo?.apkContentsSigners.orEmpty().toSet()
    } else {
        info.signatures.orEmpty().toSet()
    }
}
