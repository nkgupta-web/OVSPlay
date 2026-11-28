package com.ovsplay.app.core.permissions

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Represents the effective local media access level across Android 8-16.
 */
enum class MediaPermissionState {
    GRANTED_FULL,
    GRANTED_PARTIAL,
    DENIED
}

/**
 * Granular snapshot of current media permissions so UI and scanner know
 * exactly which MediaStore scopes and file-system fallback paths are readable.
 */
data class MediaPermissionStatus(
    val state: MediaPermissionState,
    val canReadVideos: Boolean,
    val canReadAudio: Boolean,
    val isPartialVisualAccess: Boolean,
    val hasAllFilesAccess: Boolean = false
)

/**
 * Handles runtime media permission checks and permission arrays for Android 8 (API 26)
 * through Android 16+, including Android 14+ (API 34+) selected-media access and All files access.
 */
object MediaPermissionHelper {

    fun hasAllFilesAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun getPermissionStatus(context: Context): MediaPermissionStatus {
        val allFiles = hasAllFilesAccess(context)
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val hasFullVideo = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO) || allFiles
                val hasPartialVisual = isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                val hasAudio = isGranted(context, Manifest.permission.READ_MEDIA_AUDIO) || allFiles

                val canReadVideos = hasFullVideo || hasPartialVisual
                val isPartialVisualOnly = !hasFullVideo && hasPartialVisual

                val state = when {
                    allFiles || (hasFullVideo && hasAudio) -> MediaPermissionState.GRANTED_FULL
                    canReadVideos || hasAudio -> MediaPermissionState.GRANTED_PARTIAL
                    else -> MediaPermissionState.DENIED
                }

                MediaPermissionStatus(
                    state = state,
                    canReadVideos = canReadVideos,
                    canReadAudio = hasAudio,
                    isPartialVisualAccess = isPartialVisualOnly,
                    hasAllFilesAccess = allFiles
                )
            }

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                val hasVideo = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO) || allFiles
                val hasAudio = isGranted(context, Manifest.permission.READ_MEDIA_AUDIO) || allFiles

                val state = when {
                    allFiles || (hasVideo && hasAudio) -> MediaPermissionState.GRANTED_FULL
                    hasVideo || hasAudio -> MediaPermissionState.GRANTED_PARTIAL
                    else -> MediaPermissionState.DENIED
                }

                MediaPermissionStatus(
                    state = state,
                    canReadVideos = hasVideo,
                    canReadAudio = hasAudio,
                    isPartialVisualAccess = false,
                    hasAllFilesAccess = allFiles
                )
            }

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                val hasStorage = isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE) || allFiles
                MediaPermissionStatus(
                    state = if (hasStorage) MediaPermissionState.GRANTED_FULL else MediaPermissionState.DENIED,
                    canReadVideos = hasStorage,
                    canReadAudio = hasStorage,
                    isPartialVisualAccess = false,
                    hasAllFilesAccess = allFiles
                )
            }

            else -> {
                val hasStorage = isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
                MediaPermissionStatus(
                    state = if (hasStorage) MediaPermissionState.GRANTED_FULL else MediaPermissionState.DENIED,
                    canReadVideos = hasStorage,
                    canReadAudio = hasStorage,
                    isPartialVisualAccess = false,
                    hasAllFilesAccess = hasStorage
                )
            }
        }
    }

    /**
     * Permissions to request for full (or user-selected on API 34+) media library access.
     */
    fun requiredMediaPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )

            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    /**
     * Permissions to re-trigger the Android 14+ system photo/video picker for partial access.
     */
    fun manageSelectedMediaPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
        } else {
            requiredMediaPermissions()
        }
    }

    fun shouldShowRationale(activity: Activity): Boolean {
        return requiredMediaPermissions().any { permission ->
            ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        }
    }

    fun createAppSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            createAppSettingsIntent(context)
        }
    }

    private fun isGranted(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED
    }
}
