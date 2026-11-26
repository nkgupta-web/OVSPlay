package com.ovsplay.app.core.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.FileProvider
import com.ovsplay.app.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val htmlUrl: String
)

data class UpdateCheckState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val isChecking: Boolean = false,
    val isUpdateAvailable: Boolean = false,
    val latestRelease: GitHubReleaseInfo? = null,
    val statusMessage: String? = null,
    val isDownloading: Boolean = false,
    val downloadProgressPercent: Int? = null,
    val downloadError: String? = null
)

/**
 * GitHub Releases update checker & APK installer strictly targeting
 * https://api.github.com/repos/nkgupta-web/OVSPlay/releases/latest.
 * Fails silently on offline launch checks and never collects analytics or telemetry.
 */
class GitHubUpdateManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(UpdateCheckState())
    val state: StateFlow<UpdateCheckState> = _state.asStateFlow()

    @Volatile
    private var lastCheckedAtMs: Long = 0L

    fun checkSilentlyOnLaunch() {
        val now = System.currentTimeMillis()
        if (now - lastCheckedAtMs < AUTO_CHECK_INTERVAL_MS && _state.value.latestRelease != null) {
            return
        }
        scope.launch {
            performCheck(userInitiated = false)
        }
    }

    fun checkManually() {
        scope.launch {
            performCheck(userInitiated = true)
        }
    }

    private suspend fun performCheck(userInitiated: Boolean) {
        if (_state.value.isChecking) return
        _state.update {
            it.copy(
                isChecking = true,
                statusMessage = if (userInitiated) "Checking GitHub Releases..." else it.statusMessage,
                downloadError = null
            )
        }

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val url = URL(LATEST_RELEASE_API_URL)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "OVSPlay/${BuildConfig.VERSION_NAME}")
                    connectTimeout = 8_000
                    readTimeout = 8_000
                }
                try {
                    val code = conn.responseCode
                    if (code == 404) {
                        return@runCatching null
                    }
                    if (code !in 200..299) {
                        throw IllegalStateException("GitHub returned HTTP $code")
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    parseReleaseJson(body)
                } finally {
                    conn.disconnect()
                }
            }
        }

        result.onSuccess { release ->
            lastCheckedAtMs = System.currentTimeMillis()
            if (release == null) {
                _state.update {
                    it.copy(
                        isChecking = false,
                        isUpdateAvailable = false,
                        latestRelease = null,
                        statusMessage = "Up to date • v${BuildConfig.VERSION_NAME}"
                    )
                }
            } else {
                val updateAvailable = compareVersions(BuildConfig.VERSION_NAME, release.versionName) < 0
                _state.update {
                    it.copy(
                        isChecking = false,
                        isUpdateAvailable = updateAvailable,
                        latestRelease = release,
                        statusMessage = if (updateAvailable) {
                            "v${release.versionName} is available"
                        } else {
                            "v${BuildConfig.VERSION_NAME} is up to date"
                        }
                    )
                }
            }
        }.onFailure { err ->
            _state.update {
                it.copy(
                    isChecking = false,
                    statusMessage = if (userInitiated) {
                        err.message ?: "Unable to reach GitHub Releases (offline?)"
                    } else {
                        it.statusMessage
                    }
                )
            }
        }
    }

    fun downloadAndInstallLatestApk() {
        val release = _state.value.latestRelease ?: return
        val apkUrl = release.apkDownloadUrl
        if (apkUrl.isNullOrBlank()) {
            openReleasePageInBrowser(release.htmlUrl)
            return
        }
        if (_state.value.isDownloading) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !appContext.packageManager.canRequestPackageInstalls()
        ) {
            runCatching {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(permIntent)
            }
            _state.update {
                it.copy(downloadError = "Allow \"Install unknown apps\" for OVSPlay, then tap Install again.")
            }
            return
        }

        scope.launch {
            _state.update {
                it.copy(isDownloading = true, downloadProgressPercent = 0, downloadError = null)
            }

            val downloadResult = withContext(Dispatchers.IO) {
                runCatching {
                    val downloadsDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                        ?: appContext.cacheDir
                    downloadsDir.mkdirs()
                    val apkFile = File(downloadsDir, "OVSPlay-${release.versionName}.apk")
                    if (apkFile.exists()) apkFile.delete()

                    val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        setRequestProperty("User-Agent", "OVSPlay/${BuildConfig.VERSION_NAME}")
                        connectTimeout = 15_000
                        readTimeout = 30_000
                    }
                    try {
                        if (conn.responseCode !in 200..299) {
                            throw IllegalStateException("Download failed (HTTP ${conn.responseCode})")
                        }
                        val totalBytes = conn.contentLengthLong
                        var downloadedBytes = 0L
                        val buf = ByteArray(16 * 1024)
                        conn.inputStream.use { input ->
                            FileOutputStream(apkFile).use { output ->
                                while (true) {
                                    val read = input.read(buf)
                                    if (read <= 0) break
                                    output.write(buf, 0, read)
                                    downloadedBytes += read
                                    if (totalBytes > 0L) {
                                        val pct = ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                        _state.update { st -> st.copy(downloadProgressPercent = pct) }
                                    }
                                }
                            }
                        }
                    } finally {
                        conn.disconnect()
                    }
                    apkFile
                }
            }

            downloadResult.onSuccess { apkFile ->
                _state.update { it.copy(isDownloading = false, downloadProgressPercent = 100) }
                launchApkInstaller(apkFile)
            }.onFailure { err ->
                _state.update {
                    it.copy(
                        isDownloading = false,
                        downloadProgressPercent = null,
                        downloadError = err.message ?: "APK download failed."
                    )
                }
            }
        }
    }

    private fun launchApkInstaller(apkFile: File) {
        runCatching {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appContext.startActivity(installIntent)
        }.onFailure { err ->
            _state.update {
                it.copy(downloadError = err.message ?: "Unable to launch package installer.")
            }
        }
    }

    fun openReleasePageInBrowser(url: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
        }
    }

    private fun parseReleaseJson(rawJson: String): GitHubReleaseInfo {
        val obj = JSONObject(rawJson)
        val tagName = obj.optString("tag_name", "").trim()
        val versionName = tagName.removePrefix("v").removePrefix("V").trim()
        val notes = obj.optString("body", "").trim().ifBlank { "Bug fixes and performance improvements." }
        val htmlUrl = obj.optString("html_url", RELEASES_PAGE_URL)

        var apkUrl: String? = null
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val dl = asset.optString("browser_download_url", "")
                if (name.endsWith(".apk", ignoreCase = true) && dl.isNotBlank()) {
                    apkUrl = dl
                    break
                }
            }
        }
        return GitHubReleaseInfo(
            tagName = tagName.ifBlank { versionName },
            versionName = versionName.ifBlank { BuildConfig.VERSION_NAME },
            releaseNotes = notes,
            apkDownloadUrl = apkUrl,
            htmlUrl = htmlUrl
        )
    }

    companion object {
        private const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/nkgupta-web/OVSPlay/releases/latest"
        private const val RELEASES_PAGE_URL =
            "https://github.com/nkgupta-web/OVSPlay/releases"
        private const val AUTO_CHECK_INTERVAL_MS = 6 * 60 * 60_000L

        internal fun compareVersions(current: String, target: String): Int {
            val cParts = normalizeParts(current)
            val tParts = normalizeParts(target)
            val maxLen = maxOf(cParts.size, tParts.size)
            for (i in 0 until maxLen) {
                val c = cParts.getOrElse(i) { 0 }
                val t = tParts.getOrElse(i) { 0 }
                if (c != t) return c.compareTo(t)
            }
            return 0
        }

        private fun normalizeParts(ver: String): List<Int> {
            return ver.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .split('.')
                .map { it.toIntOrNull() ?: 0 }
        }
    }
}
