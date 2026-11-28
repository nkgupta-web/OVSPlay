package com.ovsplay.app.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ovsplay.app.playback.model.AspectRatioMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ovsplay_preferences")

enum class AppThemeMode {
    AMOLED, DARK, LIGHT
}

enum class PlayerOrientationPreference(val label: String) {
    LOCKED_CURRENT("Locked"),
    AUTO("Auto"),
    LANDSCAPE("Landscape"),
    PORTRAIT("Portrait")
}

enum class PicturePreset(
    val label: String,
    val contrast: Float,
    val brightness: Float,
    val saturation: Float,
    val gamma: Float
) {
    ORIGINAL("Original", 1.0f, 0.0f, 1.0f, 1.0f),
    VIBRANT("Vibrant", 1.15f, 0.03f, 1.35f, 1.05f),
    CINEMA("Cinema", 1.12f, -0.04f, 0.92f, 0.95f),
    NIGHT("AMOLED Night", 0.90f, -0.14f, 0.82f, 0.85f),
    CUSTOM("Custom", 1.0f, 0.0f, 1.0f, 1.0f)
}

enum class SubtitleSizePreset(val label: String, val vlcRelFontSize: Int) {
    SMALL("Small", 20),
    NORMAL("Normal", 16),
    LARGE("Large", 12)
}

enum class SubtitleColorPreset(val label: String, val vlcColorInt: Int) {
    WHITE("White", 0xFFFFFF),
    YELLOW("Yellow", 0xFFFF00)
}

enum class AudioChannelMode(val label: String, val vlcStereoMode: Int) {
    STEREO("Stereo", 1),
    MONO("Mono", 6),
    LEFT("Left", 3),
    RIGHT("Right", 4)
}

enum class SoundProfilePreset(
    val label: String,
    val preampDb: Float,
    val bandsDb: List<Float>
) {
    ORIGINAL("Original", 0f, listOf(0f, 0f, 0f, 0f, 0f)),
    CLEAR_VOICE("Clear Voice", 2f, listOf(-3f, 0f, 5f, 4f, 1f)),
    BASS_BOOST("Bass Boost", 1f, listOf(7f, 5f, 0f, 1f, 2f)),
    CINEMA("Cinema", 2f, listOf(4f, 2f, 0f, 3f, 4f)),
    CUSTOM("Custom", 0f, listOf(0f, 0f, 0f, 0f, 0f))
}

data class SoundSettings(
    val profile: SoundProfilePreset = SoundProfilePreset.ORIGINAL,
    val channelMode: AudioChannelMode = AudioChannelMode.STEREO,
    val preampDb: Float = 0f,
    val bandsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f)
) {
    val isEqDefault: Boolean
        get() = profile == SoundProfilePreset.ORIGINAL &&
            kotlin.math.abs(preampDb) < 0.05f &&
            bandsDb.all { kotlin.math.abs(it) < 0.05f }

    companion object {
        val BAND_FREQUENCIES_HZ = listOf(60f, 230f, 910f, 3600f, 14000f)
        val BAND_LABELS = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
    }
}

data class PictureSettings(
    val preset: PicturePreset = PicturePreset.ORIGINAL,
    val contrast: Float = 1.0f,
    val brightness: Float = 0.0f,
    val saturation: Float = 1.0f,
    val gamma: Float = 1.0f
) {
    val isDefault: Boolean
        get() = preset == PicturePreset.ORIGINAL &&
            kotlin.math.abs(contrast - 1.0f) < 0.01f &&
            kotlin.math.abs(brightness) < 0.01f &&
            kotlin.math.abs(saturation - 1.0f) < 0.01f &&
            kotlin.math.abs(gamma - 1.0f) < 0.01f
}

data class ResumePositionEntry(
    val uriString: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long
)

data class ActivePlaybackSnapshot(
    val uriString: String,
    val title: String,
    val mimeType: String?,
    val durationMs: Long,
    val directFilePath: String?,
    val isAudioOnly: Boolean,
    val positionMs: Long,
    val speed: Float,
    val aspectRatioName: String,
    val softwareVolumePercent: Int,
    val audioTrackId: Int?,
    val subtitleTrackId: Int?,
    val subtitleDelayMs: Long,
    val useSoftwareDecoder: Boolean,
    val wasPlaying: Boolean,
    val isMinimized: Boolean,
    val savedAtMs: Long
)

enum class AccentPreset(val label: String, val colorHex: Long) {
    ELECTRIC_BLUE("Electric Blue", 0xFF2979FF),
    CYBER_CYAN("Cyan", 0xFF00E5FF),
    VIOLET_PULSE("Violet", 0xFF7C4DFF),
    SOLAR_AMBER("Warm Amber", 0xFFFF9100),
    EMERALD_MINT("Emerald", 0xFF00E676)
}

data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.AMOLED,
    val accentColorHex: Long = AccentPreset.ELECTRIC_BLUE.colorHex,
    val doubleTapSeekSeconds: Int = 10,
    val liveScrubEnabled: Boolean = false,
    val resumePlaybackAfterReturn: Boolean = false,
    val useTextureViewDebug: Boolean = false,
    val playerDebugOptionsUnlocked: Boolean = false,
    val enableBrightnessGesture: Boolean = true,
    val enableVolumeGesture: Boolean = true,
    val enableHorizontalSeekGesture: Boolean = true,
    val defaultPlaybackSpeed: Float = 1.0f,
    val lastAspectRatio: AspectRatioMode = AspectRatioMode.FIT,
    val subtitlesEnabled: Boolean = true,
    val subtitleSize: SubtitleSizePreset = SubtitleSizePreset.NORMAL,
    val subtitleColor: SubtitleColorPreset = SubtitleColorPreset.WHITE,
    val autoRotateEnabled: Boolean = false,
    val autoPipOnExit: Boolean = true,
    val defaultOrientation: PlayerOrientationPreference = PlayerOrientationPreference.LOCKED_CURRENT,
    val pictureSettings: PictureSettings = PictureSettings(),
    val soundSettings: SoundSettings = SoundSettings(),
    val bluetoothAutoSyncEnabled: Boolean = true,
    val bluetoothAudioDelayMs: Long = -150L,
    val appLockBiometricEnabled: Boolean = false,
    val hasAcknowledgedVaultWarning: Boolean = false,
    val vaultFailedPinAttempts: Int = 0,
    val vaultLockoutUntilEpochMs: Long = 0L,
    val lockedFolderKeys: Set<String> = emptySet(),
    val lockedMediaUris: Set<String> = emptySet(),
    val encryptedPinPayload: String? = null,
    val resumePlaybackAutomatically: Boolean = true,
    val showContinueWatching: Boolean = true,
    val showRecentlyPlayed: Boolean = true,
    val showFoldersSection: Boolean = true,
    val safTreeUris: Set<String> = emptySet(),
    val hiddenMediaUris: Set<String> = emptySet(),
    val forcedSoftwareDecoderUris: Set<String> = emptySet(),
    val forcedHwCompatDecoderUris: Set<String> = emptySet()
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = longPreferencesKey("accent_color")
        val DOUBLE_TAP_SEEK = intPreferencesKey("double_tap_seek")
        val LIVE_SCRUB_ENABLED = booleanPreferencesKey("live_scrub_enabled")
        val RESUME_AFTER_RETURN = booleanPreferencesKey("resume_playback_after_return")
        val USE_TEXTURE_VIEW_DEBUG = booleanPreferencesKey("use_texture_view_debug")
        val PLAYER_DEBUG_UNLOCKED = booleanPreferencesKey("player_debug_options_unlocked")
        val GESTURE_BRIGHTNESS = booleanPreferencesKey("gesture_brightness")
        val GESTURE_VOLUME = booleanPreferencesKey("gesture_volume")
        val GESTURE_SEEK = booleanPreferencesKey("gesture_seek")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val LAST_ASPECT_RATIO = stringPreferencesKey("last_aspect_ratio")
        val SUBTITLES_ENABLED = booleanPreferencesKey("subtitles_enabled")
        val SUBTITLE_SIZE = stringPreferencesKey("subtitle_size")
        val SUBTITLE_COLOR = stringPreferencesKey("subtitle_color")
        val AUTO_ROTATE_ENABLED = booleanPreferencesKey("auto_rotate_enabled")
        val AUTO_PIP_ON_EXIT = booleanPreferencesKey("auto_pip_on_exit")
        val DEFAULT_ORIENTATION = stringPreferencesKey("default_orientation")
        val PICTURE_PRESET = stringPreferencesKey("picture_preset")
        val PICTURE_CONTRAST = floatPreferencesKey("picture_contrast")
        val PICTURE_BRIGHTNESS = floatPreferencesKey("picture_brightness")
        val PICTURE_SATURATION = floatPreferencesKey("picture_saturation")
        val PICTURE_GAMMA = floatPreferencesKey("picture_gamma")
        val SOUND_PROFILE = stringPreferencesKey("sound_profile")
        val AUDIO_CHANNEL_MODE = stringPreferencesKey("audio_channel_mode")
        val SOUND_PREAMP_DB = floatPreferencesKey("sound_preamp_db")
        val SOUND_BANDS_CSV = stringPreferencesKey("sound_bands_csv")
        val BT_AUTO_SYNC_ENABLED = booleanPreferencesKey("bt_auto_sync_enabled")
        val BT_AUDIO_DELAY_MS = longPreferencesKey("bt_audio_delay_ms")
        val APP_LOCK_BIOMETRIC = booleanPreferencesKey("app_lock_biometric")
        val HAS_ACKNOWLEDGED_VAULT_WARNING = booleanPreferencesKey("has_acknowledged_vault_warning")
        val VAULT_FAILED_PIN_ATTEMPTS = intPreferencesKey("vault_failed_pin_attempts")
        val VAULT_LOCKOUT_UNTIL_EPOCH_MS = longPreferencesKey("vault_lockout_until_epoch_ms")
        val LOCKED_FOLDER_KEYS = stringSetPreferencesKey("locked_folder_keys")
        val LOCKED_MEDIA_URIS = stringSetPreferencesKey("locked_media_uris")
        val ENCRYPTED_PIN_PAYLOAD = stringPreferencesKey("encrypted_pin_payload")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume")
        val SHOW_CONTINUE_WATCHING = booleanPreferencesKey("show_continue_watching")
        val SHOW_RECENTLY_PLAYED = booleanPreferencesKey("show_recently_played")
        val SHOW_FOLDERS = booleanPreferencesKey("show_folders")
        val SAF_TREE_URIS = stringSetPreferencesKey("saf_tree_uris")
        val HIDDEN_MEDIA_URIS = stringSetPreferencesKey("hidden_media_uris")
        val FORCED_SW_DECODER_URIS = stringSetPreferencesKey("forced_sw_decoder_uris")
        val FORCED_HW_COMPAT_DECODER_URIS = stringSetPreferencesKey("forced_hw_compat_decoder_uris")
        val RESUME_POSITIONS_JSON = stringPreferencesKey("playback_resume_positions_json")
        val ACTIVE_PLAYBACK_SNAPSHOT_JSON = stringPreferencesKey("active_playback_snapshot_json")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val rawBands = prefs[Keys.SOUND_BANDS_CSV]
            ?.split(',')
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 5 }
            ?: listOf(0f, 0f, 0f, 0f, 0f)

        UserSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let {
                runCatching { AppThemeMode.valueOf(it) }.getOrDefault(AppThemeMode.AMOLED)
            } ?: AppThemeMode.AMOLED,
            accentColorHex = prefs[Keys.ACCENT_COLOR] ?: AccentPreset.ELECTRIC_BLUE.colorHex,
            doubleTapSeekSeconds = prefs[Keys.DOUBLE_TAP_SEEK] ?: 10,
            liveScrubEnabled = prefs[Keys.LIVE_SCRUB_ENABLED] ?: false,
            resumePlaybackAfterReturn = prefs[Keys.RESUME_AFTER_RETURN] ?: false,
            useTextureViewDebug = prefs[Keys.USE_TEXTURE_VIEW_DEBUG] ?: false,
            playerDebugOptionsUnlocked = prefs[Keys.PLAYER_DEBUG_UNLOCKED] ?: false,
            enableBrightnessGesture = prefs[Keys.GESTURE_BRIGHTNESS] ?: true,
            enableVolumeGesture = prefs[Keys.GESTURE_VOLUME] ?: true,
            enableHorizontalSeekGesture = prefs[Keys.GESTURE_SEEK] ?: true,
            defaultPlaybackSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1.0f,
            lastAspectRatio = prefs[Keys.LAST_ASPECT_RATIO]?.let {
                runCatching { AspectRatioMode.valueOf(it) }.getOrDefault(AspectRatioMode.FIT)
            } ?: AspectRatioMode.FIT,
            subtitlesEnabled = prefs[Keys.SUBTITLES_ENABLED] ?: true,
            subtitleSize = prefs[Keys.SUBTITLE_SIZE]?.let {
                runCatching { SubtitleSizePreset.valueOf(it) }.getOrDefault(SubtitleSizePreset.NORMAL)
            } ?: SubtitleSizePreset.NORMAL,
            subtitleColor = prefs[Keys.SUBTITLE_COLOR]?.let {
                runCatching { SubtitleColorPreset.valueOf(it) }.getOrDefault(SubtitleColorPreset.WHITE)
            } ?: SubtitleColorPreset.WHITE,
            autoRotateEnabled = prefs[Keys.AUTO_ROTATE_ENABLED] ?: false,
            autoPipOnExit = prefs[Keys.AUTO_PIP_ON_EXIT] ?: true,
            defaultOrientation = prefs[Keys.DEFAULT_ORIENTATION]?.let {
                runCatching { PlayerOrientationPreference.valueOf(it) }
                    .getOrDefault(PlayerOrientationPreference.LOCKED_CURRENT)
            } ?: PlayerOrientationPreference.LOCKED_CURRENT,
            pictureSettings = PictureSettings(
                preset = prefs[Keys.PICTURE_PRESET]?.let {
                    runCatching { PicturePreset.valueOf(it) }.getOrDefault(PicturePreset.ORIGINAL)
                } ?: PicturePreset.ORIGINAL,
                contrast = prefs[Keys.PICTURE_CONTRAST] ?: 1.0f,
                brightness = prefs[Keys.PICTURE_BRIGHTNESS] ?: 0.0f,
                saturation = prefs[Keys.PICTURE_SATURATION] ?: 1.0f,
                gamma = prefs[Keys.PICTURE_GAMMA] ?: 1.0f
            ),
            soundSettings = SoundSettings(
                profile = prefs[Keys.SOUND_PROFILE]?.let {
                    runCatching { SoundProfilePreset.valueOf(it) }.getOrDefault(SoundProfilePreset.ORIGINAL)
                } ?: SoundProfilePreset.ORIGINAL,
                channelMode = prefs[Keys.AUDIO_CHANNEL_MODE]?.let {
                    runCatching { AudioChannelMode.valueOf(it) }.getOrDefault(AudioChannelMode.STEREO)
                } ?: AudioChannelMode.STEREO,
                preampDb = prefs[Keys.SOUND_PREAMP_DB] ?: 0f,
                bandsDb = rawBands
            ),
            bluetoothAutoSyncEnabled = prefs[Keys.BT_AUTO_SYNC_ENABLED] ?: true,
            bluetoothAudioDelayMs = (prefs[Keys.BT_AUDIO_DELAY_MS] ?: -150L).coerceIn(-500L, 500L),
            appLockBiometricEnabled = prefs[Keys.APP_LOCK_BIOMETRIC] ?: false,
            hasAcknowledgedVaultWarning = prefs[Keys.HAS_ACKNOWLEDGED_VAULT_WARNING] ?: false,
            vaultFailedPinAttempts = prefs[Keys.VAULT_FAILED_PIN_ATTEMPTS] ?: 0,
            vaultLockoutUntilEpochMs = prefs[Keys.VAULT_LOCKOUT_UNTIL_EPOCH_MS] ?: 0L,
            lockedFolderKeys = prefs[Keys.LOCKED_FOLDER_KEYS]?.toSet() ?: emptySet(),
            lockedMediaUris = prefs[Keys.LOCKED_MEDIA_URIS]?.toSet() ?: emptySet(),
            encryptedPinPayload = prefs[Keys.ENCRYPTED_PIN_PAYLOAD],
            resumePlaybackAutomatically = prefs[Keys.AUTO_RESUME] ?: true,
            showContinueWatching = prefs[Keys.SHOW_CONTINUE_WATCHING] ?: true,
            showRecentlyPlayed = prefs[Keys.SHOW_RECENTLY_PLAYED] ?: true,
            showFoldersSection = prefs[Keys.SHOW_FOLDERS] ?: true,
            safTreeUris = prefs[Keys.SAF_TREE_URIS]?.toSet() ?: emptySet(),
            hiddenMediaUris = prefs[Keys.HIDDEN_MEDIA_URIS]?.toSet() ?: emptySet(),
            forcedSoftwareDecoderUris = prefs[Keys.FORCED_SW_DECODER_URIS]?.toSet() ?: emptySet(),
            forcedHwCompatDecoderUris = prefs[Keys.FORCED_HW_COMPAT_DECODER_URIS]?.toSet() ?: emptySet()
        )
    }

    val safTreeUrisFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[Keys.SAF_TREE_URIS]?.toSet() ?: emptySet()
    }

    val hiddenMediaUrisFlow: Flow<Set<String>> = context.dataStore.data.map { prefs ->
        prefs[Keys.HIDDEN_MEDIA_URIS]?.toSet() ?: emptySet()
    }

    val resumePositionsFlow: Flow<List<ResumePositionEntry>> = context.dataStore.data.map { prefs ->
        parseResumeEntries(prefs[Keys.RESUME_POSITIONS_JSON])
    }

    suspend fun updateThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateAccentColor(colorHex: Long) {
        context.dataStore.edit { it[Keys.ACCENT_COLOR] = colorHex }
    }

    suspend fun addSafTreeUri(uriString: String) {
        context.dataStore.edit { prefs ->
            val updated = prefs[Keys.SAF_TREE_URIS].orEmpty() + uriString
            prefs[Keys.SAF_TREE_URIS] = updated
        }
    }

    suspend fun removeSafTreeUri(uriString: String) {
        context.dataStore.edit { prefs ->
            val updated = prefs[Keys.SAF_TREE_URIS].orEmpty() - uriString
            prefs[Keys.SAF_TREE_URIS] = updated
        }
    }

    suspend fun hideMediaUri(uriString: String) {
        context.dataStore.edit { prefs ->
            val updated = prefs[Keys.HIDDEN_MEDIA_URIS].orEmpty() + uriString
            prefs[Keys.HIDDEN_MEDIA_URIS] = updated
        }
    }

    suspend fun unhideMediaUri(uriString: String) {
        context.dataStore.edit { prefs ->
            val updated = prefs[Keys.HIDDEN_MEDIA_URIS].orEmpty() - uriString
            prefs[Keys.HIDDEN_MEDIA_URIS] = updated
        }
    }

    suspend fun unhideMediaUris(uris: Set<String>) {
        if (uris.isEmpty()) return
        context.dataStore.edit { prefs ->
            val updated = prefs[Keys.HIDDEN_MEDIA_URIS].orEmpty() - uris
            prefs[Keys.HIDDEN_MEDIA_URIS] = updated
        }
    }

    suspend fun clearHiddenMediaUris() {
        context.dataStore.edit { prefs ->
            prefs[Keys.HIDDEN_MEDIA_URIS] = emptySet()
        }
    }

    suspend fun updateDefaultPlaybackSpeed(speed: Float) {
        context.dataStore.edit { it[Keys.DEFAULT_SPEED] = speed }
    }

    suspend fun updateAspectRatioMode(mode: AspectRatioMode) {
        context.dataStore.edit { it[Keys.LAST_ASPECT_RATIO] = mode.name }
    }

    suspend fun updateSubtitlesEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SUBTITLES_ENABLED] = enabled }
    }

    suspend fun updateSubtitleSize(size: SubtitleSizePreset) {
        context.dataStore.edit { it[Keys.SUBTITLE_SIZE] = size.name }
    }

    suspend fun updateSubtitleColor(color: SubtitleColorPreset) {
        context.dataStore.edit { it[Keys.SUBTITLE_COLOR] = color.name }
    }

    suspend fun updateDefaultOrientation(orientation: PlayerOrientationPreference) {
        context.dataStore.edit { it[Keys.DEFAULT_ORIENTATION] = orientation.name }
    }

    suspend fun updateAutoRotateEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ROTATE_ENABLED] = enabled }
    }

    suspend fun updateAutoPipOnExit(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PIP_ON_EXIT] = enabled }
    }

    suspend fun updateShowContinueWatching(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_CONTINUE_WATCHING] = enabled }
    }

    suspend fun updateDoubleTapSeekSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.DOUBLE_TAP_SEEK] = seconds }
    }

    suspend fun updateLiveScrubEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.LIVE_SCRUB_ENABLED] = enabled }
    }

    suspend fun updateResumePlaybackAfterReturn(enabled: Boolean) {
        context.dataStore.edit { it[Keys.RESUME_AFTER_RETURN] = enabled }
    }

    suspend fun updateUseTextureViewDebug(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_TEXTURE_VIEW_DEBUG] = enabled }
    }

    suspend fun unlockPlayerDebugOptions() {
        context.dataStore.edit { it[Keys.PLAYER_DEBUG_UNLOCKED] = true }
    }

    suspend fun setForceSoftwareDecoderForUri(uriString: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.FORCED_SW_DECODER_URIS].orEmpty()
            prefs[Keys.FORCED_SW_DECODER_URIS] = if (enabled) {
                current + uriString
            } else {
                current - uriString
            }
            if (enabled) {
                prefs[Keys.FORCED_HW_COMPAT_DECODER_URIS] = prefs[Keys.FORCED_HW_COMPAT_DECODER_URIS].orEmpty() - uriString
            }
        }
    }

    suspend fun setPerFileDecoderMode(uriString: String, modeName: String?) {
        context.dataStore.edit { prefs ->
            val sw = prefs[Keys.FORCED_SW_DECODER_URIS].orEmpty() - uriString
            val hwCompat = prefs[Keys.FORCED_HW_COMPAT_DECODER_URIS].orEmpty() - uriString
            prefs[Keys.FORCED_SW_DECODER_URIS] = if (modeName == "SW") sw + uriString else sw
            prefs[Keys.FORCED_HW_COMPAT_DECODER_URIS] = if (modeName == "HW_COMPAT") hwCompat + uriString else hwCompat
        }
    }

    suspend fun saveActivePlaybackSnapshot(snapshot: ActivePlaybackSnapshot?) {
        context.dataStore.edit { prefs ->
            if (snapshot == null) {
                prefs.remove(Keys.ACTIVE_PLAYBACK_SNAPSHOT_JSON)
            } else {
                val obj = JSONObject().apply {
                    put("uri", snapshot.uriString)
                    put("title", snapshot.title)
                    put("mimeType", snapshot.mimeType ?: "")
                    put("durationMs", snapshot.durationMs)
                    put("directPath", snapshot.directFilePath ?: "")
                    put("isAudioOnly", snapshot.isAudioOnly)
                    put("positionMs", snapshot.positionMs)
                    put("speed", snapshot.speed.toDouble())
                    put("aspectRatio", snapshot.aspectRatioName)
                    put("volumePct", snapshot.softwareVolumePercent)
                    put("audioTrackId", snapshot.audioTrackId ?: Int.MIN_VALUE)
                    put("subtitleTrackId", snapshot.subtitleTrackId ?: Int.MIN_VALUE)
                    put("subtitleDelayMs", snapshot.subtitleDelayMs)
                    put("useSwDecoder", snapshot.useSoftwareDecoder)
                    put("wasPlaying", snapshot.wasPlaying)
                    put("isMinimized", snapshot.isMinimized)
                    put("savedAtMs", snapshot.savedAtMs)
                }
                prefs[Keys.ACTIVE_PLAYBACK_SNAPSHOT_JSON] = obj.toString()
            }
        }
    }

    suspend fun loadActivePlaybackSnapshot(): ActivePlaybackSnapshot? {
        val prefs = context.dataStore.data.first()
        val raw = prefs[Keys.ACTIVE_PLAYBACK_SNAPSHOT_JSON] ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val uri = obj.optString("uri", "")
            if (uri.isBlank()) return@runCatching null
            ActivePlaybackSnapshot(
                uriString = uri,
                title = obj.optString("title", "Video"),
                mimeType = obj.optString("mimeType", "").takeIf { it.isNotBlank() },
                durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
                directFilePath = obj.optString("directPath", "").takeIf { it.isNotBlank() },
                isAudioOnly = obj.optBoolean("isAudioOnly", false),
                positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
                speed = obj.optDouble("speed", 1.0).toFloat(),
                aspectRatioName = obj.optString("aspectRatio", AspectRatioMode.FIT.name),
                softwareVolumePercent = obj.optInt("volumePct", 100).coerceIn(100, 200),
                audioTrackId = obj.optInt("audioTrackId", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE },
                subtitleTrackId = obj.optInt("subtitleTrackId", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE },
                subtitleDelayMs = obj.optLong("subtitleDelayMs", 0L),
                useSoftwareDecoder = obj.optBoolean("useSwDecoder", false),
                wasPlaying = obj.optBoolean("wasPlaying", false),
                isMinimized = obj.optBoolean("isMinimized", false),
                savedAtMs = obj.optLong("savedAtMs", 0L)
            )
        }.getOrNull()
    }

    suspend fun updateBrightnessGesture(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GESTURE_BRIGHTNESS] = enabled }
    }

    suspend fun updateVolumeGesture(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GESTURE_VOLUME] = enabled }
    }

    suspend fun updateHorizontalSeekGesture(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GESTURE_SEEK] = enabled }
    }

    suspend fun updateResumeAutomatically(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_RESUME] = enabled }
    }

    suspend fun updatePictureSettings(settings: PictureSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PICTURE_PRESET] = settings.preset.name
            prefs[Keys.PICTURE_CONTRAST] = settings.contrast
            prefs[Keys.PICTURE_BRIGHTNESS] = settings.brightness
            prefs[Keys.PICTURE_SATURATION] = settings.saturation
            prefs[Keys.PICTURE_GAMMA] = settings.gamma
        }
    }

    suspend fun updateSoundSettings(settings: SoundSettings) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SOUND_PROFILE] = settings.profile.name
            prefs[Keys.AUDIO_CHANNEL_MODE] = settings.channelMode.name
            prefs[Keys.SOUND_PREAMP_DB] = settings.preampDb
            prefs[Keys.SOUND_BANDS_CSV] = settings.bandsDb.joinToString(",")
        }
    }

    suspend fun updateBluetoothSync(enabled: Boolean, delayMs: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BT_AUTO_SYNC_ENABLED] = enabled
            prefs[Keys.BT_AUDIO_DELAY_MS] = delayMs.coerceIn(-500L, 500L)
        }
    }

    suspend fun savePrivatePinPayload(payload: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ENCRYPTED_PIN_PAYLOAD] = payload
            prefs[Keys.VAULT_FAILED_PIN_ATTEMPTS] = 0
            prefs[Keys.VAULT_LOCKOUT_UNTIL_EPOCH_MS] = 0L
        }
    }

    suspend fun markVaultWarningAcknowledged() {
        context.dataStore.edit { prefs ->
            prefs[Keys.HAS_ACKNOWLEDGED_VAULT_WARNING] = true
        }
    }

    suspend fun recordFailedPinAttempt(maxAttempts: Int = 5, lockoutDurationMs: Long = 30_000L) {
        context.dataStore.edit { prefs ->
            val nextAttempts = (prefs[Keys.VAULT_FAILED_PIN_ATTEMPTS] ?: 0) + 1
            if (nextAttempts >= maxAttempts) {
                prefs[Keys.VAULT_FAILED_PIN_ATTEMPTS] = 0
                prefs[Keys.VAULT_LOCKOUT_UNTIL_EPOCH_MS] = System.currentTimeMillis() + lockoutDurationMs
            } else {
                prefs[Keys.VAULT_FAILED_PIN_ATTEMPTS] = nextAttempts
            }
        }
    }

    suspend fun clearPinLockout() {
        context.dataStore.edit { prefs ->
            prefs[Keys.VAULT_FAILED_PIN_ATTEMPTS] = 0
            prefs[Keys.VAULT_LOCKOUT_UNTIL_EPOCH_MS] = 0L
        }
    }

    suspend fun updateAppLockBiometric(enabled: Boolean) {
        context.dataStore.edit { it[Keys.APP_LOCK_BIOMETRIC] = enabled }
    }

    suspend fun lockFolderKey(folderKey: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LOCKED_FOLDER_KEYS] = prefs[Keys.LOCKED_FOLDER_KEYS].orEmpty() + folderKey
        }
    }

    suspend fun unlockFolderKey(folderKey: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LOCKED_FOLDER_KEYS] = prefs[Keys.LOCKED_FOLDER_KEYS].orEmpty() - folderKey
        }
    }

    suspend fun lockMediaUri(uriString: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LOCKED_MEDIA_URIS] = prefs[Keys.LOCKED_MEDIA_URIS].orEmpty() + uriString
        }
    }

    suspend fun unlockMediaUri(uriString: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LOCKED_MEDIA_URIS] = prefs[Keys.LOCKED_MEDIA_URIS].orEmpty() - uriString
        }
    }

    suspend fun getResumePositionMs(uriString: String): Long {
        val prefs = context.dataStore.data.first()
        val raw = prefs[Keys.RESUME_POSITIONS_JSON] ?: return 0L
        val entry = parseResumeEntries(raw)
            .firstOrNull { it.uriString == uriString }
            ?: return 0L
        val dur = entry.durationMs
        if (dur > 0L && (entry.positionMs >= dur - COMPLETION_THRESHOLD_MS || entry.positionMs * 100L >= dur * 95L)) {
            return 0L
        }
        return entry.positionMs
    }

    suspend fun saveResumePosition(uriString: String, positionMs: Long, durationMs: Long) {
        context.dataStore.edit { prefs ->
            val existing = parseResumeEntries(prefs[Keys.RESUME_POSITIONS_JSON])
                .filterNot { it.uriString == uriString }
                .toMutableList()

            val isFinished = durationMs > 0L && (
                positionMs >= durationMs - COMPLETION_THRESHOLD_MS ||
                    positionMs * 100L >= durationMs * 95L
                )

            if (!isFinished && positionMs >= MIN_RESUME_SAVE_MS) {
                existing.add(
                    0,
                    ResumePositionEntry(
                        uriString = uriString,
                        positionMs = positionMs,
                        durationMs = durationMs,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
            }

            // LRU eviction to keep DataStore lightweight.
            val capped = existing
                .sortedByDescending { it.updatedAtMs }
                .take(MAX_RESUME_ENTRIES)

            prefs[Keys.RESUME_POSITIONS_JSON] = serializeResumeEntries(capped)
        }
    }

    private fun parseResumeEntries(raw: String?): List<ResumePositionEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val uri = obj.optString("uri", "")
                    if (uri.isBlank()) continue
                    add(
                        ResumePositionEntry(
                            uriString = uri,
                            positionMs = obj.optLong("posMs", 0L).coerceAtLeast(0L),
                            durationMs = obj.optLong("durMs", 0L).coerceAtLeast(0L),
                            updatedAtMs = obj.optLong("updatedAt", 0L).coerceAtLeast(0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeResumeEntries(entries: List<ResumePositionEntry>): String {
        val array = JSONArray()
        for (entry in entries) {
            val obj = JSONObject().apply {
                put("uri", entry.uriString)
                put("posMs", entry.positionMs)
                put("durMs", entry.durationMs)
                put("updatedAt", entry.updatedAtMs)
            }
            array.put(obj)
        }
        return array.toString()
    }

    companion object {
        private const val MAX_RESUME_ENTRIES = 100
        private const val MIN_RESUME_SAVE_MS = 2_000L
        private const val COMPLETION_THRESHOLD_MS = 3_000L
    }
}
