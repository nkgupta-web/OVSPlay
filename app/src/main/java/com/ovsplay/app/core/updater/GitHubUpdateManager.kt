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
    val versionCode: Int = 0,
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val htmlUrl: String,
    val forceUpdate: Boolean = false
)

data class UpdateCheckState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val isChecking: Boolean = false,
    val isUpdateAvailable: Boolean = false,
    val latestRelease: GitHubReleaseInfo? = null,
    val statusMessage: String? = null,
    val lastCheckSucceeded: Boolean = false,
    val lastCheckFailed: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgressPercent: Int? = null,
    val downloadError: String? = null,
    val isLaunchPromptDismissed: Boolean = false
) {
    val shouldShowLaunchPrompt: Boolean
        get() = isUpdateAvailable &&
            latestRelease != null &&
            (!isLaunchPromptDismissed || latestRelease.forceUpdate)
}

/**
 * Lightweight version.json auto-update checker & APK installer strictly targeting
 * https://raw.githubusercontent.com/nkgupta-web/OVSPlay/main/version.json.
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

    fun dismissLaunchPrompt() {
        if (_state.value.latestRelease?.forceUpdate == true) return
        _state.update { it.copy(isLaunchPromptDismissed = true) }
    }

    private suspend fun performCheck(userInitiated: Boolean) {
        if (_state.value.isChecking) return
        _state.update {
            it.copy(
                isChecking = true,
                statusMessage = if (userInitiated) "Checking for updates..." else it.statusMessage,
                downloadError = null
            )
        }

        val result = withContext(Dispatchers.IO) {
            runCatching {
                val requestUrl = if (userInitiated) {
                    "$VERSION_MANIFEST_URL?t=${System.currentTimeMillis()}"
                } else {
                    VERSION_MANIFEST_URL
                }
                val url = URL(requestUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    useCaches = false
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-cache")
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
                        throw IllegalStateException("Update check returned HTTP $code")
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    parseVersionManifestJson(body)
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
                        lastCheckSucceeded = false,
                        lastCheckFailed = userInitiated,
                        statusMessage = if (userInitiated) {
                            "Unable to reach update manifest — Tap to retry"
                        } else {
                            null
                        }
                    )
                }
            } else {
                val updateAvailable =
                    (release.versionCode > 0 && release.versionCode > BuildConfig.VERSION_CODE) ||
                        compareVersions(BuildConfig.VERSION_NAME, release.versionName) < 0
                _state.update {
                    it.copy(
                        isChecking = false,
                        isUpdateAvailable = updateAvailable,
                        latestRelease = release,
                        lastCheckSucceeded = true,
                        lastCheckFailed = false,
                        isLaunchPromptDismissed = if (userInitiated && updateAvailable) false else it.isLaunchPromptDismissed,
                        statusMessage = if (updateAvailable) {
                            "v${release.versionName} is available"
                        } else {
                            "Up to date • v${BuildConfig.VERSION_NAME}"
                        }
                    )
                }
            }
        }.onFailure {
            _state.update {
                it.copy(
                    isChecking = false,
                    lastCheckSucceeded = false,
                    lastCheckFailed = userInitiated,
                    statusMessage = if (userInitiated) {
                        "Offline or unable to check — Tap to retry"
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun openUpdateInBrowser() {
        val release = _state.value.latestRelease
        val target = release?.apkDownloadUrl?.takeIf { it.isNotBlank() }
            ?: release?.htmlUrl?.takeIf { it.isNotBlank() }
            ?: RELEASES_PAGE_URL
        openReleasePageInBrowser(target)
    }

    fun downloadAndInstallLatestApk() {
        val release = _state.value.latestRelease
        val apkUrl = release?.apkDownloadUrl
        if (apkUrl.isNullOrBlank()) {
            openUpdateInBrowser()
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

    private fun parseVersionManifestJson(rawJson: String): GitHubReleaseInfo {
        val obj = JSONObject(rawJson)
        val versionCode = obj.optInt("versionCode", 0)
        val rawVersionName = obj.optString("versionName", "").trim()
        val versionName = rawVersionName.removePrefix("v").removePrefix("V").trim()
            .ifBlank { BuildConfig.VERSION_NAME }
        val apkUrl = obj.optString("apkUrl", "").trim().takeIf { it.isNotBlank() }
        val notes = obj.optString("releaseNotes", "").trim()
            .ifBlank { "Bug fixes and performance improvements." }
        val forceUpdate = obj.optBoolean("forceUpdate", false)
        val tagName = "v$versionName"

        return GitHubReleaseInfo(
            versionCode = versionCode,
            tagName = tagName,
            versionName = versionName,
            releaseNotes = notes,
            apkDownloadUrl = apkUrl,
            htmlUrl = RELEASES_PAGE_URL,
            forceUpdate = forceUpdate
        )
    }

    companion object {
        private const val VERSION_MANIFEST_URL =
            "https://raw.githubusercontent.com/nkgupta-web/OVSPlay/main/version.json"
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
