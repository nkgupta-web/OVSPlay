package com.ovsplay.app.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ovsplay.app.BuildConfig
import com.ovsplay.app.R
import com.ovsplay.app.core.branding.BrandConfig
import com.ovsplay.app.core.updater.UpdateCheckState
import com.ovsplay.app.ui.components.BrandWordmark
import com.ovsplay.app.ui.theme.LocalDesignStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val FEEDBACK_EMAIL = "nkapksupport@gmail.com"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(
    updateState: UpdateCheckState,
    useTextureViewDebug: Boolean = false,
    playerDebugOptionsUnlocked: Boolean = false,
    onUnlockDebugOptions: () -> Unit = {},
    onToggleTextureViewDebug: (Boolean) -> Unit = {},
    onCopyDebugLog: () -> String = { "" },
    onCheckForUpdates: () -> Unit,
    onDownloadAndInstall: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }
    var isPreparingApkShare by remember { mutableStateOf(false) }
    var versionTapCount by remember { mutableIntStateOf(0) }

    BackHandler(onBack = onBack)

    fun shareInstalledApk() {
        val splitDirs = context.applicationInfo.splitSourceDirs
        if (!splitDirs.isNullOrEmpty()) {
            Toast.makeText(
                context,
                "Split build detected — sharing download link instead",
                Toast.LENGTH_LONG
            ).show()
            val linkIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "OVSPlay v${BuildConfig.VERSION_NAME}")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Download OVSPlay (4K MKV & HEVC Offline Video Player):\nhttps://github.com/nkgupta-web/OVSPlay/releases/latest"
                )
            }
            runCatching {
                context.startActivity(Intent.createChooser(linkIntent, "Share OVSPlay"))
            }.onFailure {
                Toast.makeText(context, "No app found to share link.", Toast.LENGTH_SHORT).show()
            }
            return
        }

        if (isPreparingApkShare) return
        isPreparingApkShare = true
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val sourceApk = File(context.applicationInfo.sourceDir)
                    require(sourceApk.exists() && sourceApk.canRead()) {
                        "Installed APK file is unavailable."
                    }
                    val shareDir = File(context.cacheDir, "shared_apk").apply { mkdirs() }
                    val targetApk = File(shareDir, "OVSPlay_v${BuildConfig.VERSION_NAME}.apk")
                    sourceApk.copyTo(targetApk, overwrite = true)
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        targetApk
                    )
                }
            }
            isPreparingApkShare = false
            result.onSuccess { apkUri ->
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.android.package-archive"
                    putExtra(Intent.EXTRA_STREAM, apkUri)
                    putExtra(Intent.EXTRA_SUBJECT, "OVSPlay v${BuildConfig.VERSION_NAME}")
                    clipData = ClipData.newUri(
                        context.contentResolver,
                        "OVSPlay_v${BuildConfig.VERSION_NAME}.apk",
                        apkUri
                    )
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(sendIntent, "Share OVSPlay"))
                }.onFailure {
                    Toast.makeText(context, "No compatible app found to share APK.", Toast.LENGTH_SHORT).show()
                }
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    err.message ?: "Unable to prepare APK for sharing.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun sendFeedbackEmail() {
        val emailBody = buildString {
            appendLine("App: OVSPlay")
            appendLine("App Version: ${BuildConfig.VERSION_NAME}")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine()
            append("Message:\n")
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, "OVSPlay v${BuildConfig.VERSION_NAME} Feedback / Bug Report")
            putExtra(Intent.EXTRA_TEXT, emailBody)
        }
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "No email app installed on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.about_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }

        val designStyle = LocalDesignStyle.current
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Hero Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ovsplay_logo_new),
                        contentDescription = BrandConfig.APP_NAME,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(76.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    BrandWordmark(
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        ovsColor = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = BrandConfig.TAGLINE,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable {
                                if (playerDebugOptionsUnlocked) {
                                    Toast.makeText(context, "Debug diagnostics enabled", Toast.LENGTH_SHORT).show()
                                } else {
                                    versionTapCount++
                                    if (versionTapCount >= 7) {
                                        versionTapCount = 0
                                        onUnlockDebugOptions()
                                        Toast.makeText(context, "Developer diagnostics unlocked", Toast.LENGTH_SHORT).show()
                                    } else if (versionTapCount >= 4) {
                                        Toast.makeText(
                                            context,
                                            "${7 - versionTapCount} more taps to unlock diagnostics",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} • Offline-first",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 2. Check for Updates Card
            val latestRel = updateState.latestRelease
            val hasUpdate = updateState.isUpdateAvailable && latestRel != null
            val updateSubtitle = when {
                updateState.isChecking -> "Checking GitHub releases..."
                hasUpdate ->
                    "Version ${latestRel?.versionName} is ready — Tap to open GitHub download"
                updateState.lastCheckFailed && !updateState.statusMessage.isNullOrBlank() ->
                    updateState.statusMessage
                updateState.lastCheckSucceeded && !updateState.statusMessage.isNullOrBlank() ->
                    updateState.statusMessage
                else -> "Tap to check for updates • Current v${BuildConfig.VERSION_NAME}"
            }

            if (hasUpdate) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Update Available (v${latestRel.versionName})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Text(
                                    text = "NEW",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        if (latestRel.releaseNotes.isNotBlank()) {
                            Text(
                                text = latestRel.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onOpenReleaseUrl(latestRel.apkDownloadUrl?.takeIf { it.isNotBlank() } ?: latestRel.htmlUrl) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Download v${latestRel.versionName} in Browser")
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(designStyle.cardCornerRadius))
                    .clickable {
                        onCheckForUpdates()
                    },
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        hasUpdate -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        updateState.lastCheckFailed -> MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                        else -> MaterialTheme.colorScheme.outline
                    }
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (updateState.isChecking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = if (updateState.isUpdateAvailable) {
                                        Icons.Rounded.SystemUpdate
                                    } else {
                                        Icons.Rounded.Refresh
                                    },
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Check for updates",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (updateState.isUpdateAvailable) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = updateSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                updateState.isUpdateAvailable -> MaterialTheme.colorScheme.primary
                                updateState.lastCheckFailed -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 3. Why OVSPlay Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "WHY OVSPLAY",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Built for smooth offline 4K HEVC & legacy MKV/AVI playback, a full music library with 5-band EQ, automatic series grouping, and a zero-wipe Private Vault — all inside a pure AMOLED #000000 interface.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 4. Key Capabilities (Full-text non-truncated cards)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AboutFeatureCard(
                    icon = Icons.Rounded.HighQuality,
                    title = "4K & Legacy Codec Engine",
                    subtitle = "Smooth Media3 + NextLib playback for 4K HEVC 10-bit, HDR, MKV, MP4, AVI, AC3/DTS, and high-bitrate files with anti-freeze seek recovery.",
                    modifier = Modifier.fillMaxWidth()
                )
                AboutFeatureCard(
                    icon = Icons.Rounded.Lock,
                    title = "Zero-Wipe Private Vault & 1-Sec Move",
                    subtitle = "Persistent /storage/emulated/0/.OVSPlayVault/ with device-lock recovery, MX Player-style multi-select, and instant same-volume move/rename.",
                    modifier = Modifier.fillMaxWidth()
                )
                AboutFeatureCard(
                    icon = Icons.Rounded.GraphicEq,
                    title = "Full Offline Music & Audio Player",
                    subtitle = "Built-in MP3/FLAC/M4A/OPUS music library with Playlists, Favorites, 5-Band Equalizer + Bass Boost, Sleep Timer, Background Play, and lockscreen/Bluetooth controls.",
                    modifier = Modifier.fillMaxWidth()
                )
                AboutFeatureCard(
                    icon = Icons.Rounded.VideoLibrary,
                    title = "Smart Library & Series Grouping",
                    subtitle = "Automatic TV/Web Series episode grouping (S01E01, Ep 01), Continue / Recent / Unwatched / 4K filters, and pure AMOLED #000000 interface.",
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 5. Built With Card (Chips only)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "BUILT WITH",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "Media3 + NextLib",
                            "Jetpack Compose",
                            "Material 3",
                            "Kotlin Flow",
                            "DataStore",
                            "Keystore AES-256"
                        ).forEach { tech ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    text = tech,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 6. Privacy-First Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "PRIVACY-FIRST",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.about_privacy_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 7. Support & Feedback Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(designStyle.cardCornerRadius),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "SUPPORT & FEEDBACK",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                    )

                    SupportActionRow(
                        icon = Icons.Rounded.Share,
                        title = "Share OVSPlay",
                        subtitle = if (isPreparingApkShare) {
                            "Preparing APK file..."
                        } else {
                            "Send application file to friends"
                        },
                        isLoading = isPreparingApkShare,
                        onClick = ::shareInstalledApk
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    SupportActionRow(
                        icon = Icons.Rounded.Email,
                        title = "Feedback & Bug Report",
                        subtitle = FEEDBACK_EMAIL,
                        onClick = ::sendFeedbackEmail
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    SupportActionRow(
                        icon = Icons.Rounded.Description,
                        title = "Open Source & Privacy",
                        subtitle = "Licenses and local data policy",
                        onClick = { showLicensesDialog = true }
                    )
                }
            }

            if (playerDebugOptionsUnlocked) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(designStyle.cardCornerRadius),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.BugReport,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "PLAYER DIAGNOSTICS (DEBUG)",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = "Use TextureView video output",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (useTextureViewDebug) {
                                        "Active: TextureView (GLES)"
                                    } else {
                                        "Active: SurfaceView (Recommended default for 4K HEVC)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = useTextureViewDebug,
                                onCheckedChange = onToggleTextureViewDebug
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val text = onCopyDebugLog()
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("OVSPlay Debug Log", text))
                                Toast.makeText(context, "Debug log copied to clipboard", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Copy debug log (last 300 events)")
                        }
                    }
                }
            }

            // 8. Minimal Brand Footer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                BrandWordmark(
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    ovsColor = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = BrandConfig.TAGLINE,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "© 2026 ${BrandConfig.APP_NAME}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Open Source & Privacy") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Local Data Policy",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "OVSPlay indexes media locally on your device, encrypts Private Vault PINs offline in AndroidKeyStore (AES-256-GCM), and never uploads telemetry or usage data. Network access is strictly limited to update checks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "AndroidX Media3",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "AndroidX Media3 (ExoPlayer & Extractors) — Apache License 2.0",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "NextLib & FFmpeg",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "FFmpeg native libraries built under GNU LGPL v3.0+ (without --enable-gpl); NextLib Media3 extension wrapper published under GNU GPL v3.0",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Jetpack Compose & AndroidX",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Jetpack Compose & AndroidX — Apache License 2.0",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Kotlin Coroutines",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Kotlin Coroutines — Apache License 2.0",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    val latest = updateState.latestRelease
    if (showUpdateDialog && latest != null) {
        AppUpdateDialog(
            updateState = updateState,
            dismissLabel = "Close",
            onDownloadAndInstall = onDownloadAndInstall,
            onOpenReleaseUrl = onOpenReleaseUrl,
            onDismiss = { showUpdateDialog = false }
        )
    }
}

@Composable
fun AppUpdateDialog(
    updateState: UpdateCheckState,
    dismissLabel: String = "Later",
    onDownloadAndInstall: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val latest = updateState.latestRelease ?: return
    val isForced = latest.forceUpdate

    AlertDialog(
        onDismissRequest = {
            if (!isForced && !updateState.isDownloading) {
                onDismiss()
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text("Update Available: v${latest.versionName}")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = latest.releaseNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (updateState.isDownloading) {
                    val pct = updateState.downloadProgressPercent ?: 0
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Downloading APK... $pct%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                updateState.downloadError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = latest.apkDownloadUrl?.takeIf { it.isNotBlank() } ?: latest.htmlUrl
                    onOpenReleaseUrl(target)
                    if (!isForced) onDismiss()
                }
            ) {
                Text("Download in Browser")
            }
        },
        dismissButton = {
            Row {
                if (!isForced) {
                    TextButton(
                        onClick = onDismiss
                    ) {
                        Text(dismissLabel)
                    }
                }
            }
        }
    )
}

@Composable
private fun AboutFeatureCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val designStyle = LocalDesignStyle.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(designStyle.cardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SupportActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    isLoading: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !isLoading, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}