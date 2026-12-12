package com.ovsplay.app.core.preferences

import android.content.Context
import android.os.Build
import android.os.Environment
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
import com.ovsplay.app.playback.engine.SubtitleAppearanceOverrides
import com.ovsplay.app.playback.model.AspectRatioMode
import com.ovsplay.app.ui.theme.AccentCatalog
import com.ovsplay.app.ui.theme.AccentOption
import com.ovsplay.app.ui.theme.AnimationLevel
import com.ovsplay.app.ui.theme.AppFontScale
import com.ovsplay.app.ui.theme.AppIconVariant
import com.ovsplay.app.ui.theme.BackgroundTheme
import com.ovsplay.app.ui.theme.DesignPreset
import com.ovsplay.app.ui.theme.IconStyle
import com.ovsplay.app.ui.theme.LayoutPreset
import com.ovsplay.app.ui.theme.NavStylePreference
import com.ovsplay.app.ui.theme.PlayerControlButtonStyle
import com.ovsplay.app.ui.theme.PlayerMoreButtonStyle
import com.ovsplay.app.ui.theme.PlayerSeekbarStyle
import com.ovsplay.app.ui.theme.PlayerSeekbarThumbStyle
import com.ovsplay.app.ui.theme.ThumbnailShape
import com.ovsplay.app.ui.theme.ThumbnailSize
import com.ovsplay.app.ui.theme.UiDensity
import java.io.File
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

enum class VaultAutoLockDelay(val delayMs: Long, val label: String) {
    IMMEDIATE(0L, "Immediate"),
    SEC_30(30_000L, "30 seconds"),
    MIN_1(60_000L, "1 minute"),
    MIN_5(300_000L, "5 minutes"),
    NEVER(-1L, "While app stays open");

    companion object {
        fun fromDelayMs(delayMs: Long): VaultAutoLockDelay =
            entries.firstOrNull { it.delayMs == delayMs } ?: IMMEDIATE
    }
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
    ORIGINAL("Normal", 0f, listOf(0f, 0f, 0f, 0f, 0f)),
    BASS_BOOST("Bass Boost", 1f, listOf(7f, 5f, 0f, 1f, 2f)),
    POP("Pop", 1f, listOf(-1f, 3f, 4f, 2f, -1f)),
    ROCK("Rock", 1f, listOf(5f, 2f, -1f, 3f, 5f)),
    CLEAR_VOICE("Vocal", 2f, listOf(-3f, 0f, 5f, 4f, 1f)),
    CLASSICAL("Classical", 0f, listOf(3f, 1f, 0f, 2f, 4f)),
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

data class PerFilePlaybackPrefs(
    val uriString: String,
    val speed: Float? = null,
    val audioTrackId: Int? = null,
    val subtitleTrackId: Int? = null,
    val subtitleDelayMs: Long? = null,
    val decoderModeName: String? = null,
    val externalAudioUri: String? = null,
    val externalSubtitleUri: String? = null,
    val embeddedAudioDelayMs: Long? = null,
    val externalAudioDelayMs: Long? = null,
    val updatedAtMs: Long = 0L
)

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
    val savedAtMs: Long,
    val externalAudioUri: String? = null,
    val externalSubtitleUri: String? = null,
    val audioDelayMs: Long = 0L
)

data class UserPlaylist(
    val id: String,
    val name: String,
    val itemUris: List<String>,
    val createdAtMs: Long
)

enum class AccentPreset(val label: String, val colorHex: Long) {
    ELECTRIC_BLUE("Electric Blue", 0xFF2F80FF),
    CYBER_CYAN("Cyan", 0xFF00E5FF),
    VIOLET_PULSE("Violet", 0xFF8B5CF6),
    SOLAR_AMBER("Warm Amber", 0xFFFF8A3D),
    EMERALD_MINT("Emerald", 0xFF22C55E)
}

data class BadgePreferences(
    val showResHdr: Boolean = true,
    val showDuration: Boolean = true,
    val showNew: Boolean = true,
    val showSize: Boolean = true
)

data class AppearanceSettings(
    val designPreset: DesignPreset = DesignPreset.MODERN,
    val accentOption: AccentOption = AccentOption.ELECTRIC_COBALT,
    val accentHex: Long = AccentCatalog.DEFAULT_ACCENT_HEX,
    val useDynamicColor: Boolean = false,
    val backgroundTheme: BackgroundTheme = BackgroundTheme.PURE_AMOLED,
    val videosLayout: LayoutPreset = LayoutPreset.DASHBOARD,
    val foldersLayout: LayoutPreset = LayoutPreset.LIST,
    val audioLayout: LayoutPreset = LayoutPreset.LIST,
    val gridColumns: Int = 0,
    val thumbnailSize: ThumbnailSize = ThumbnailSize.MEDIUM,
    val badges: BadgePreferences = BadgePreferences(),
    val showTopBarLogo: Boolean = true,
    val showTopBarBrandName: Boolean = true,
    val cardCornerRadiusDp: Int? = null,
    val uiDensity: UiDensity = UiDensity.COMFORTABLE,
    val iconStyle: IconStyle = IconStyle.ROUNDED,
    val navStylePreference: NavStylePreference? = null,
    val thumbnailShape: ThumbnailShape = ThumbnailShape.ROUNDED_14,
    val animationLevel: AnimationLevel = AnimationLevel.SMOOTH,
    val fontScale: AppFontScale = AppFontScale.DEFAULT,
    val appIconVariant: AppIconVariant = AppIconVariant.DEFAULT,
    val showLivePreview: Boolean = true,
    val playerSeekbarStyle: PlayerSeekbarStyle? = null,
    val playerControlStyle: PlayerControlButtonStyle? = null,
    val playerSeekbarThumbStyle: PlayerSeekbarThumbStyle? = null,
    val playerMoreButtonStyle: PlayerMoreButtonStyle? = null,
    val isInitialized: Boolean = false
)

data class UserSettings(
    val themeMode: AppThemeMode = AppThemeMode.AMOLED,
    val accentColorHex: Long = AccentPreset.ELECTRIC_BLUE.colorHex,
    val appearance: AppearanceSettings = AppearanceSettings(),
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
    val autoRotateEnabled: Boolean = false,
    val autoPipOnExit: Boolean = true,
    val backgroundPlayEnabled: Boolean = false,
    val defaultOrientation: PlayerOrientationPreference = PlayerOrientationPreference.LOCKED_CURRENT,
    val soundSettings: SoundSettings = SoundSettings(),
    val bluetoothAutoSyncEnabled: Boolean = true,
    val bluetoothAudioDelayMs: Long = -150L,
    val appLockBiometricEnabled: Boolean = false,
    val vaultAutoLockDelayMs: Long = 0L,
    val hasAcknowledgedVaultWarning: Boolean = false,
    val hasShownAllFilesPrompt: Boolean = false,
    val vaultFailedPinAttempts: Int = 0,
    val vaultLockoutUntilEpochMs: Long = 0L,
    val lockedFolderKeys: Set<String> = emptySet(),
    val lockedMediaUris: Set<String> = emptySet(),
    val encryptedPinPayload: String? = null,
    val resumePlaybackAutomatically: Boolean = true,
    val showContinueWatching: Boolean = true,
    val showRecentlyPlayed: Boolean = true,
    val showFoldersSection: Boolean = true,
    val showVaultInBottomBar: Boolean = false,
    val safTreeUris: Set<String> = emptySet(),
    val hiddenMediaUris: Set<String> = emptySet(),
    val favoriteAudioUris: Set<String> = emptySet(),
    val watchedVideoUris: Set<String> = emptySet(),
    val recentAudioUris: List<String> = emptyList(),
    val forcedSoftwareDecoderUris: Set<String> = emptySet(),
    val forcedHwCompatDecoderUris: Set<String> = emptySet(),
    val playlists: List<UserPlaylist> = emptyList(),
    val hideShortAudioClips: Boolean = true,
    val excludedAudioFolderKeys: Set<String> = emptySet(),
    val subtitleStyle: SubtitleAppearanceOverrides = SubtitleAppearanceOverrides()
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
        val AUTO_ROTATE_ENABLED = booleanPreferencesKey("auto_rotate_enabled")
        val AUTO_PIP_ON_EXIT = booleanPreferencesKey("auto_pip_on_exit")
        val BACKGROUND_PLAY_ENABLED = booleanPreferencesKey("background_play_enabled")
        val DEFAULT_ORIENTATION = stringPreferencesKey("default_orientation")
        val SOUND_PROFILE = stringPreferencesKey("sound_profile")
        val AUDIO_CHANNEL_MODE = stringPreferencesKey("audio_channel_mode")
        val SOUND_PREAMP_DB = floatPreferencesKey("sound_preamp_db")
        val SOUND_BANDS_CSV = stringPreferencesKey("sound_bands_csv")
        val BT_AUTO_SYNC_ENABLED = booleanPreferencesKey("bt_auto_sync_enabled")
        val BT_AUDIO_DELAY_MS = longPreferencesKey("bt_audio_delay_ms")
        val APP_LOCK_BIOMETRIC = booleanPreferencesKey("app_lock_biometric")
        val VAULT_AUTO_LOCK_DELAY_MS = longPreferencesKey("vault_auto_lock_delay_ms")
        val HAS_ACKNOWLEDGED_VAULT_WARNING = booleanPreferencesKey("has_acknowledged_vault_warning")
        val HAS_SHOWN_ALL_FILES_PROMPT = booleanPreferencesKey("has_shown_all_files_prompt")
        val VAULT_FAILED_PIN_ATTEMPTS = intPreferencesKey("vault_failed_pin_attempts")
        val VAULT_LOCKOUT_UNTIL_EPOCH_MS = longPreferencesKey("vault_lockout_until_epoch_ms")
        val LOCKED_FOLDER_KEYS = stringSetPreferencesKey("locked_folder_keys")
        val LOCKED_MEDIA_URIS = stringSetPreferencesKey("locked_media_uris")
        val ENCRYPTED_PIN_PAYLOAD = stringPreferencesKey("encrypted_pin_payload")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume")
        val SHOW_CONTINUE_WATCHING = booleanPreferencesKey("show_continue_watching")
        val SHOW_RECENTLY_PLAYED = booleanPreferencesKey("show_recently_played")
        val SHOW_FOLDERS = booleanPreferencesKey("show_folders")
        val SHOW_VAULT_IN_BOTTOM_BAR = booleanPreferencesKey("show_vault_in_bottom_bar")
        val SAF_TREE_URIS = stringSetPreferencesKey("saf_tree_uris")
        val HIDDEN_MEDIA_URIS = stringSetPreferencesKey("hidden_media_uris")
        val FAVORITE_AUDIO_URIS = stringSetPreferencesKey("favorite_audio_uris")
        val WATCHED_VIDEO_URIS = stringSetPreferencesKey("watched_video_uris")
        val RECENT_AUDIO_URIS_JSON = stringPreferencesKey("recent_audio_uris_json")
        val FORCED_SW_DECODER_URIS = stringSetPreferencesKey("forced_sw_decoder_uris")
        val FORCED_HW_COMPAT_DECODER_URIS = stringSetPreferencesKey("forced_hw_compat_decoder_uris")
        val PLAYLISTS_JSON = stringPreferencesKey("user_playlists_json")
        val HIDE_SHORT_AUDIO_CLIPS = booleanPreferencesKey("hide_short_audio_clips")
        val EXCLUDED_AUDIO_FOLDER_KEYS = stringSetPreferencesKey("excluded_audio_folder_keys")
        val RESUME_POSITIONS_JSON = stringPreferencesKey("playback_resume_positions_json")
        val PER_FILE_PLAYBACK_PREFS_JSON = stringPreferencesKey("per_file_playback_prefs_json")
        val ACTIVE_PLAYBACK_SNAPSHOT_JSON = stringPreferencesKey("active_playback_snapshot_json")
        val PERSISTED_EXTERNAL_AUDIO_URIS_JSON = stringPreferencesKey("persisted_external_audio_uris_json")
        val SUBTITLE_FONT_SCALE = floatPreferencesKey("subtitle_font_scale")
        val SUBTITLE_TEXT_COLOR_ARGB = longPreferencesKey("subtitle_text_color_argb")
        val SUBTITLE_BG_OPACITY = floatPreferencesKey("subtitle_bg_opacity")
        val SUBTITLE_BOTTOM_MARGIN_DP = intPreferencesKey("subtitle_bottom_margin_dp")

        // Appearance system
        val APPEARANCE_INITIALIZED = booleanPreferencesKey("appearance_initialized")
        val DESIGN_PRESET = stringPreferencesKey("appearance_design_preset")
        val ACCENT_OPTION = stringPreferencesKey("appearance_accent_option")
        val ACCENT_HEX = longPreferencesKey("appearance_accent_hex")
        val USE_DYNAMIC_COLOR = booleanPreferencesKey("appearance_use_dynamic_color")
        val BACKGROUND_THEME = stringPreferencesKey("appearance_background_theme")
        val VIDEOS_LAYOUT = stringPreferencesKey("appearance_videos_layout")
        val FOLDERS_LAYOUT = stringPreferencesKey("appearance_folders_layout")
        val AUDIO_LAYOUT = stringPreferencesKey("appearance_audio_layout")
        val GRID_COLUMNS = intPreferencesKey("appearance_grid_columns")
        val THUMBNAIL_SIZE = stringPreferencesKey("appearance_thumbnail_size")
        val BADGE_RES_HDR = booleanPreferencesKey("appearance_badge_res_hdr")
        val BADGE_DURATION = booleanPreferencesKey("appearance_badge_duration")
        val BADGE_NEW = booleanPreferencesKey("appearance_badge_new")
        val BADGE_SIZE = booleanPreferencesKey("appearance_badge_size")
        val SHOW_TOP_BAR_LOGO = booleanPreferencesKey("appearance_show_top_bar_logo")
        val SHOW_TOP_BAR_BRAND_NAME = booleanPreferencesKey("appearance_show_top_bar_brand_name")
        val CARD_CORNER_RADIUS_DP = intPreferencesKey("appearance_card_corner_radius_dp")
        val UI_DENSITY = stringPreferencesKey("appearance_ui_density")
        val ICON_STYLE = stringPreferencesKey("appearance_icon_style")
        val NAV_STYLE_PREF = stringPreferencesKey("appearance_nav_style_pref")
        val THUMBNAIL_SHAPE = stringPreferencesKey("appearance_thumbnail_shape")
        val ANIMATION_LEVEL = stringPreferencesKey("appearance_animation_level")
        val FONT_SCALE = stringPreferencesKey("appearance_font_scale")
        val APP_ICON_VARIANT = stringPreferencesKey("appearance_app_icon_variant")
        val SHOW_LIVE_PREVIEW = booleanPreferencesKey("appearance_show_live_preview")
        val PLAYER_SEEKBAR_STYLE = stringPreferencesKey("appearance_player_seekbar_style")
        val PLAYER_CONTROL_STYLE = stringPreferencesKey("appearance_player_control_style")
        val PLAYER_SEEKBAR_THUMB_STYLE = stringPreferencesKey("appearance_player_seekbar_thumb_style")
        val PLAYER_MORE_BUTTON_STYLE = stringPreferencesKey("appearance_player_more_button_style")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map(::parseUserSettings)

    private fun parseUserSettings(prefs: Preferences): UserSettings {
        val rawBands = prefs[Keys.SOUND_BANDS_CSV]
            ?.split(',')
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.size == 5 }
            ?: listOf(0f, 0f, 0f, 0f, 0f)

        val legacyThemeMode = prefs[Keys.THEME_MODE]?.let {
            runCatching { AppThemeMode.valueOf(it) }.getOrDefault(AppThemeMode.AMOLED)
        } ?: AppThemeMode.AMOLED
        val legacyAccentHex = prefs[Keys.ACCENT_COLOR] ?: AccentPreset.ELECTRIC_BLUE.colorHex

        val designPreset = prefs[Keys.DESIGN_PRESET]?.let {
            runCatching { DesignPreset.valueOf(it) }.getOrNull()
        } ?: DesignPreset.MODERN

        val accentOption = prefs[Keys.ACCENT_OPTION]?.let {
            runCatching { AccentOption.valueOf(it) }.getOrNull()
        } ?: mapLegacyAccentHex(legacyAccentHex)

        val accentHex = prefs[Keys.ACCENT_HEX]
            ?: prefs[Keys.ACCENT_COLOR]
            ?: accentOption.colorHex

        val useDynamicColor = prefs[Keys.USE_DYNAMIC_COLOR] ?: false

        val rawBg = prefs[Keys.BACKGROUND_THEME]?.let {
            runCatching { BackgroundTheme.valueOf(it) }.getOrNull()
        } ?: when (legacyThemeMode) {
            AppThemeMode.AMOLED -> BackgroundTheme.PURE_AMOLED
            AppThemeMode.DARK -> BackgroundTheme.GRAPHITE_DARK
            AppThemeMode.LIGHT -> BackgroundTheme.CLEAN_LIGHT
        }
        val backgroundTheme = rawBg

        val videosLayout = prefs[Keys.VIDEOS_LAYOUT]?.let {
            runCatching { LayoutPreset.valueOf(it) }.getOrNull()
        } ?: com.ovsplay.app.ui.theme.designStyleFor(designPreset).defaultLayout
        val foldersLayout = prefs[Keys.FOLDERS_LAYOUT]?.let {
            runCatching { LayoutPreset.valueOf(it) }.getOrNull()
        } ?: LayoutPreset.LIST
        val audioLayout = prefs[Keys.AUDIO_LAYOUT]?.let {
            runCatching { LayoutPreset.valueOf(it) }.getOrNull()
        } ?: LayoutPreset.LIST
        val gridColumns = (prefs[Keys.GRID_COLUMNS] ?: 0).let { if (it in 2..4) it else 0 }
        val thumbnailSize = prefs[Keys.THUMBNAIL_SIZE]?.let {
            runCatching { ThumbnailSize.valueOf(it) }.getOrNull()
        } ?: ThumbnailSize.MEDIUM

        val cardCornerRadiusDp = prefs[Keys.CARD_CORNER_RADIUS_DP]?.takeIf { it in setOf(8, 12, 16, 20, 24) }
        val uiDensity = prefs[Keys.UI_DENSITY]?.let {
            runCatching { UiDensity.valueOf(it) }.getOrNull()
        } ?: UiDensity.COMFORTABLE
        val iconStyle = prefs[Keys.ICON_STYLE]?.let {
            runCatching { IconStyle.valueOf(it) }.getOrNull()
        } ?: IconStyle.ROUNDED
        val navStylePreference = prefs[Keys.NAV_STYLE_PREF]?.let {
            runCatching { NavStylePreference.valueOf(it) }.getOrNull()
        }
        val thumbnailShape = ThumbnailShape.fromPreferenceName(prefs[Keys.THUMBNAIL_SHAPE]) ?: ThumbnailShape.ROUNDED_14
        val animationLevel = prefs[Keys.ANIMATION_LEVEL]?.let {
            runCatching { AnimationLevel.valueOf(it) }.getOrNull()
        } ?: AnimationLevel.SMOOTH
        val fontScale = AppFontScale.fromPreferenceName(prefs[Keys.FONT_SCALE]) ?: AppFontScale.DEFAULT
        val appIconVariant = prefs[Keys.APP_ICON_VARIANT]?.let {
            runCatching { AppIconVariant.valueOf(it) }.getOrNull()
        } ?: AppIconVariant.DEFAULT
        val showLivePreview = prefs[Keys.SHOW_LIVE_PREVIEW] ?: true
        val playerSeekbarStyle = prefs[Keys.PLAYER_SEEKBAR_STYLE]?.let {
            runCatching { PlayerSeekbarStyle.valueOf(it) }.getOrNull()
        }
        val playerControlStyle = prefs[Keys.PLAYER_CONTROL_STYLE]?.let {
            runCatching { PlayerControlButtonStyle.valueOf(it) }.getOrNull()
        }
        val playerSeekbarThumbStyle = prefs[Keys.PLAYER_SEEKBAR_THUMB_STYLE]?.let {
            runCatching { PlayerSeekbarThumbStyle.valueOf(it) }.getOrNull()
        }
        val playerMoreButtonStyle = prefs[Keys.PLAYER_MORE_BUTTON_STYLE]?.let {
            runCatching { PlayerMoreButtonStyle.valueOf(it) }.getOrNull()
        }

        val appearance = AppearanceSettings(
            designPreset = designPreset,
            accentOption = accentOption,
            accentHex = accentHex,
            useDynamicColor = useDynamicColor,
            backgroundTheme = backgroundTheme,
            videosLayout = videosLayout,
            foldersLayout = foldersLayout,
            audioLayout = audioLayout,
            gridColumns = gridColumns,
            thumbnailSize = thumbnailSize,
            badges = BadgePreferences(
                showResHdr = prefs[Keys.BADGE_RES_HDR] ?: true,
                showDuration = prefs[Keys.BADGE_DURATION] ?: true,
                showNew = prefs[Keys.BADGE_NEW] ?: true,
                showSize = prefs[Keys.BADGE_SIZE] ?: true
            ),
            showTopBarLogo = prefs[Keys.SHOW_TOP_BAR_LOGO] ?: true,
            showTopBarBrandName = prefs[Keys.SHOW_TOP_BAR_BRAND_NAME] ?: true,
            cardCornerRadiusDp = cardCornerRadiusDp,
            uiDensity = uiDensity,
            iconStyle = iconStyle,
            navStylePreference = navStylePreference,
            thumbnailShape = thumbnailShape,
            animationLevel = animationLevel,
            fontScale = fontScale,
            appIconVariant = appIconVariant,
            showLivePreview = showLivePreview,
            playerSeekbarStyle = playerSeekbarStyle,
            playerControlStyle = playerControlStyle,
            playerSeekbarThumbStyle = playerSeekbarThumbStyle,
            playerMoreButtonStyle = playerMoreButtonStyle,
            isInitialized = prefs[Keys.APPEARANCE_INITIALIZED] ?: false
        )

        return UserSettings(
            themeMode = legacyThemeMode,
            accentColorHex = accentHex,
            appearance = appearance,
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
            autoRotateEnabled = prefs[Keys.AUTO_ROTATE_ENABLED] ?: false,
            autoPipOnExit = prefs[Keys.AUTO_PIP_ON_EXIT] ?: true,
            backgroundPlayEnabled = prefs[Keys.BACKGROUND_PLAY_ENABLED] ?: false,
            defaultOrientation = prefs[Keys.DEFAULT_ORIENTATION]?.let {
                runCatching { PlayerOrientationPreference.valueOf(it) }
                    .getOrDefault(PlayerOrientationPreference.LOCKED_CURRENT)
            } ?: PlayerOrientationPreference.LOCKED_CURRENT,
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
            vaultAutoLockDelayMs = prefs[Keys.VAULT_AUTO_LOCK_DELAY_MS] ?: 0L,
            hasAcknowledgedVaultWarning = prefs[Keys.HAS_ACKNOWLEDGED_VAULT_WARNING] ?: false,
            hasShownAllFilesPrompt = prefs[Keys.HAS_SHOWN_ALL_FILES_PROMPT] ?: false,
            vaultFailedPinAttempts = prefs[Keys.VAULT_FAILED_PIN_ATTEMPTS] ?: 0,
            vaultLockoutUntilEpochMs = prefs[Keys.VAULT_LOCKOUT_UNTIL_EPOCH_MS] ?: 0L,
            lockedFolderKeys = prefs[Keys.LOCKED_FOLDER_KEYS]?.toSet() ?: emptySet(),
            lockedMediaUris = prefs[Keys.LOCKED_MEDIA_URIS]?.toSet() ?: emptySet(),
            encryptedPinPayload = prefs[Keys.ENCRYPTED_PIN_PAYLOAD],
            resumePlaybackAutomatically = prefs[Keys.AUTO_RESUME] ?: true,
            showContinueWatching = prefs[Keys.SHOW_CONTINUE_WATCHING] ?: true,
            showRecentlyPlayed = prefs[Keys.SHOW_RECENTLY_PLAYED] ?: true,
            showFoldersSection = prefs[Keys.SHOW_FOLDERS] ?: true,
            showVaultInBottomBar = prefs[Keys.SHOW_VAULT_IN_BOTTOM_BAR] ?: false,
            safTreeUris = prefs[Keys.SAF_TREE_URIS]?.toSet() ?: emptySet(),
            hiddenMediaUris = prefs[Keys.HIDDEN_MEDIA_URIS]?.toSet() ?: emptySet(),
            favoriteAudioUris = prefs[Keys.FAVORITE_AUDIO_URIS]?.toSet() ?: emptySet(),
            watchedVideoUris = prefs[Keys.WATCHED_VIDEO_URIS]?.toSet() ?: emptySet(),
            recentAudioUris = parseStringList(prefs[Keys.RECENT_AUDIO_URIS_JSON]),
            forcedSoftwareDecoderUris = prefs[Keys.FORCED_SW_DECODER_URIS]?.toSet() ?: emptySet(),
            forcedHwCompatDecoderUris = prefs[Keys.FORCED_HW_COMPAT_DECODER_URIS]?.toSet() ?: emptySet(),
            playlists = parsePlaylists(prefs[Keys.PLAYLISTS_JSON]),
            hideShortAudioClips = prefs[Keys.HIDE_SHORT_AUDIO_CLIPS] ?: true,
            excludedAudioFolderKeys = prefs[Keys.EXCLUDED_AUDIO_FOLDER_KEYS]?.toSet() ?: emptySet(),
            subtitleStyle = SubtitleAppearanceOverrides(
                fontScale = prefs[Keys.SUBTITLE_FONT_SCALE],
                textColorArgb = prefs[Keys.SUBTITLE_TEXT_COLOR_ARGB],
                backgroundOpacity = prefs[Keys.SUBTITLE_BG_OPACITY],
                bottomMarginDp = prefs[Keys.SUBTITLE_BOTTOM_MARGIN_DP]
            )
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
        context.dataStore.edit {
            it[Keys.ACCENT_COLOR] = colorHex
            it[Keys.ACCENT_OPTION] = mapLegacyAccentHex(colorHex).name
        }
    }

    suspend fun resolveInitialSettings(appContext: Context): UserSettings {
        val currentPrefs = context.dataStore.data.first()
        if (currentPrefs[Keys.APPEARANCE_INITIALIZED] == true) {
            return parseUserSettings(currentPrefs)
        }

        val isUpgradeByPackage = runCatching {
            val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            info.firstInstallTime < info.lastUpdateTime
        }.getOrDefault(false)

        val hasExistingPrefsData = currentPrefs[Keys.ENCRYPTED_PIN_PAYLOAD] != null ||
                currentPrefs[Keys.RESUME_POSITIONS_JSON] != null ||
                currentPrefs[Keys.PLAYLISTS_JSON] != null ||
                currentPrefs[Keys.THEME_MODE] != null ||
                currentPrefs[Keys.ACCENT_COLOR] != null ||
                !currentPrefs[Keys.LOCKED_FOLDER_KEYS].isNullOrEmpty() ||
                !currentPrefs[Keys.LOCKED_MEDIA_URIS].isNullOrEmpty() ||
                !currentPrefs[Keys.SAF_TREE_URIS].isNullOrEmpty()

        val hasExistingVaultFiles = runCatching {
            val sharedVault = File(Environment.getExternalStorageDirectory(), ".OVSPlayVault")
            val internalVault = File(appContext.filesDir, "vault")
            (sharedVault.exists() && (sharedVault.listFiles()?.isNotEmpty() == true)) ||
                    (internalVault.exists() && (internalVault.listFiles()?.isNotEmpty() == true))
        }.getOrDefault(false)

        val defaults = computeInitialAppearanceDefaults(
            isExistingInstall = isUpgradeByPackage || hasExistingPrefsData || hasExistingVaultFiles,
            legacyThemeModeName = currentPrefs[Keys.THEME_MODE],
            legacyAccentHex = currentPrefs[Keys.ACCENT_COLOR]
        )

        var resolved = parseUserSettings(currentPrefs)
        context.dataStore.edit { prefs ->
            if (prefs[Keys.APPEARANCE_INITIALIZED] != true) {
                prefs[Keys.APPEARANCE_INITIALIZED] = true
                prefs[Keys.DESIGN_PRESET] = defaults.designPreset.name
                prefs[Keys.ACCENT_OPTION] = defaults.accentOption.name
                prefs[Keys.ACCENT_HEX] = defaults.accentHex
                prefs[Keys.ACCENT_COLOR] = defaults.accentHex
                prefs[Keys.USE_DYNAMIC_COLOR] = defaults.useDynamicColor
                prefs[Keys.BACKGROUND_THEME] = defaults.backgroundTheme.name
                prefs[Keys.VIDEOS_LAYOUT] = defaults.videosLayout.name
                prefs[Keys.FOLDERS_LAYOUT] = defaults.foldersLayout.name
                prefs[Keys.AUDIO_LAYOUT] = defaults.audioLayout.name
                prefs[Keys.GRID_COLUMNS] = defaults.gridColumns
                prefs[Keys.THUMBNAIL_SIZE] = defaults.thumbnailSize.name
                prefs[Keys.BADGE_RES_HDR] = defaults.badges.showResHdr
                prefs[Keys.BADGE_DURATION] = defaults.badges.showDuration
                prefs[Keys.BADGE_NEW] = defaults.badges.showNew
                prefs[Keys.BADGE_SIZE] = defaults.badges.showSize
                prefs[Keys.SHOW_TOP_BAR_LOGO] = defaults.showTopBarLogo
                prefs[Keys.SHOW_TOP_BAR_BRAND_NAME] = defaults.showTopBarBrandName
                prefs[Keys.UI_DENSITY] = defaults.uiDensity.name
                prefs[Keys.ICON_STYLE] = defaults.iconStyle.name
                prefs[Keys.THUMBNAIL_SHAPE] = defaults.thumbnailShape.name
                prefs[Keys.ANIMATION_LEVEL] = defaults.animationLevel.name
                prefs[Keys.FONT_SCALE] = defaults.fontScale.name
                prefs[Keys.APP_ICON_VARIANT] = defaults.appIconVariant.name
                prefs[Keys.SHOW_LIVE_PREVIEW] = defaults.showLivePreview
            }
            resolved = parseUserSettings(prefs)
        }
        return resolved
    }

    suspend fun updateDesignPreset(preset: DesignPreset) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.DESIGN_PRESET] = preset.name
            prefs.remove(Keys.CARD_CORNER_RADIUS_DP)
            prefs.remove(Keys.NAV_STYLE_PREF)
            prefs.remove(Keys.PLAYER_SEEKBAR_STYLE)
            prefs.remove(Keys.PLAYER_CONTROL_STYLE)
            prefs.remove(Keys.PLAYER_SEEKBAR_THUMB_STYLE)
            prefs.remove(Keys.PLAYER_MORE_BUTTON_STYLE)
        }
    }

    suspend fun updateAccentOption(accent: AccentOption) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.ACCENT_OPTION] = accent.name
            prefs[Keys.ACCENT_HEX] = accent.colorHex
            prefs[Keys.ACCENT_COLOR] = accent.colorHex
        }
    }

    suspend fun updateAccentHex(colorHex: Long) {
        val masked = 0xFF000000L or (colorHex and 0xFFFFFFL)
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.ACCENT_HEX] = masked
            prefs[Keys.ACCENT_COLOR] = masked
            prefs[Keys.ACCENT_OPTION] = mapLegacyAccentHex(masked).name
        }
    }

    suspend fun updateUseDynamicColor(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.USE_DYNAMIC_COLOR] = enabled
        }
    }

    suspend fun resetAccentColor() {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.USE_DYNAMIC_COLOR] = false
            prefs[Keys.ACCENT_OPTION] = AccentOption.ELECTRIC_COBALT.name
            prefs[Keys.ACCENT_HEX] = AccentCatalog.DEFAULT_ACCENT_HEX
            prefs[Keys.ACCENT_COLOR] = AccentCatalog.DEFAULT_ACCENT_HEX
        }
    }

    suspend fun updateBackgroundTheme(theme: BackgroundTheme) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.BACKGROUND_THEME] = theme.name
        }
    }

    suspend fun updateVideosLayout(layout: LayoutPreset) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.VIDEOS_LAYOUT] = layout.name
        }
    }

    suspend fun updateFoldersLayout(layout: LayoutPreset) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.FOLDERS_LAYOUT] = layout.name
        }
    }

    suspend fun updateAudioLayout(layout: LayoutPreset) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.AUDIO_LAYOUT] = layout.name
        }
    }

    suspend fun updateGridColumns(columns: Int) {
        val sanitized = if (columns in 2..4) columns else 0
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.GRID_COLUMNS] = sanitized
        }
    }

    suspend fun updateThumbnailSize(size: ThumbnailSize) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.THUMBNAIL_SIZE] = size.name
        }
    }

    suspend fun updateBadgePreferences(badges: BadgePreferences) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.BADGE_RES_HDR] = badges.showResHdr
            prefs[Keys.BADGE_DURATION] = badges.showDuration
            prefs[Keys.BADGE_NEW] = badges.showNew
            prefs[Keys.BADGE_SIZE] = badges.showSize
        }
    }

    suspend fun updateShowTopBarLogo(show: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.SHOW_TOP_BAR_LOGO] = show
        }
    }

    suspend fun updateShowTopBarBrandName(show: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.SHOW_TOP_BAR_BRAND_NAME] = show
        }
    }

    suspend fun updateCardCornerRadiusDp(radiusDp: Int?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            if (radiusDp == null) {
                prefs.remove(Keys.CARD_CORNER_RADIUS_DP)
            } else {
                prefs[Keys.CARD_CORNER_RADIUS_DP] = radiusDp
            }
        }
    }

    suspend fun updateUiDensity(density: UiDensity) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.UI_DENSITY] = density.name
        }
    }

    suspend fun updateIconStyle(style: IconStyle) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.ICON_STYLE] = style.name
        }
    }

    suspend fun updateNavStylePreference(nav: NavStylePreference?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            if (nav == null) {
                prefs.remove(Keys.NAV_STYLE_PREF)
            } else {
                prefs[Keys.NAV_STYLE_PREF] = nav.name
            }
        }
    }

    suspend fun updateThumbnailShape(shape: ThumbnailShape) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.THUMBNAIL_SHAPE] = shape.name
        }
    }

    suspend fun updateAnimationLevel(level: AnimationLevel) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.ANIMATION_LEVEL] = level.name
        }
    }

    suspend fun updateFontScale(scale: AppFontScale) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.FONT_SCALE] = scale.name
        }
    }

    suspend fun updateAppIconVariant(variant: AppIconVariant) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.APP_ICON_VARIANT] = variant.name
        }
    }

    suspend fun updateShowLivePreview(show: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.SHOW_LIVE_PREVIEW] = show
        }
    }

    suspend fun updatePlayerSeekbarStyle(style: PlayerSeekbarStyle?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            if (style == null) {
                prefs.remove(Keys.PLAYER_SEEKBAR_STYLE)
            } else {
                prefs[Keys.PLAYER_SEEKBAR_STYLE] = style.name
            }
        }
    }

    suspend fun updatePlayerControlStyle(style: PlayerControlButtonStyle?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            if (style == null) {
                prefs.remove(Keys.PLAYER_CONTROL_STYLE)
            } else {
                prefs[Keys.PLAYER_CONTROL_STYLE] = style.name
            }
        }
    }

    suspend fun updatePlayerSeekbarThumbStyle(style: PlayerSeekbarThumbStyle?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            if (style == null) {
                prefs.remove(Keys.PLAYER_SEEKBAR_THUMB_STYLE)
            } else {
                prefs[Keys.PLAYER_SEEKBAR_THUMB_STYLE] = style.name
            }
        }
    }

    suspend fun updatePlayerMoreButtonStyle(style: PlayerMoreButtonStyle?) {
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            if (style == null) {
                prefs.remove(Keys.PLAYER_MORE_BUTTON_STYLE)
            } else {
                prefs[Keys.PLAYER_MORE_BUTTON_STYLE] = style.name
            }
        }
    }

    suspend fun resetAppearanceToDefault() {
        val freshDefaults = computeInitialAppearanceDefaults(
            isExistingInstall = false,
            legacyThemeModeName = null,
            legacyAccentHex = null
        )
        context.dataStore.edit { prefs ->
            prefs[Keys.APPEARANCE_INITIALIZED] = true
            prefs[Keys.DESIGN_PRESET] = freshDefaults.designPreset.name
            prefs[Keys.ACCENT_OPTION] = freshDefaults.accentOption.name
            prefs[Keys.ACCENT_HEX] = freshDefaults.accentHex
            prefs[Keys.ACCENT_COLOR] = freshDefaults.accentHex
            prefs[Keys.USE_DYNAMIC_COLOR] = false
            prefs[Keys.BACKGROUND_THEME] = freshDefaults.backgroundTheme.name
            prefs.remove(Keys.CARD_CORNER_RADIUS_DP)
            prefs[Keys.UI_DENSITY] = UiDensity.COMFORTABLE.name
            prefs[Keys.ICON_STYLE] = IconStyle.ROUNDED.name
            prefs.remove(Keys.NAV_STYLE_PREF)
            prefs[Keys.THUMBNAIL_SHAPE] = ThumbnailShape.ROUNDED_14.name
            prefs[Keys.ANIMATION_LEVEL] = AnimationLevel.SMOOTH.name
            prefs[Keys.FONT_SCALE] = AppFontScale.DEFAULT.name
            prefs[Keys.APP_ICON_VARIANT] = AppIconVariant.DEFAULT.name
            prefs[Keys.SHOW_LIVE_PREVIEW] = true
            prefs.remove(Keys.PLAYER_SEEKBAR_STYLE)
            prefs.remove(Keys.PLAYER_CONTROL_STYLE)
            prefs.remove(Keys.PLAYER_SEEKBAR_THUMB_STYLE)
            prefs.remove(Keys.PLAYER_MORE_BUTTON_STYLE)
        }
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

    suspend fun updateShowVaultInBottomBar(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_VAULT_IN_BOTTOM_BAR] = enabled }
    }

    suspend fun toggleFavoriteAudioUri(uriString: String): Boolean {
        var isNowFavorite = false
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITE_AUDIO_URIS].orEmpty()
            isNowFavorite = uriString !in current
            prefs[Keys.FAVORITE_AUDIO_URIS] = if (isNowFavorite) current + uriString else current - uriString
        }
        return isNowFavorite
    }

    suspend fun setVideoWatched(uriString: String, watched: Boolean) {
        context.dataStore.edit { prefs ->
            val currentWatched = prefs[Keys.WATCHED_VIDEO_URIS].orEmpty()
            prefs[Keys.WATCHED_VIDEO_URIS] = if (watched) {
                currentWatched + uriString
            } else {
                currentWatched - uriString
            }
            if (!watched) {
                // Also clear finished/near-finished resume entry so Unwatched stays consistent
                val currentResumes = parseResumeEntries(prefs[Keys.RESUME_POSITIONS_JSON])
                val updatedResumes = currentResumes.filterNot { it.uriString == uriString }
                if (updatedResumes.size != currentResumes.size) {
                    prefs[Keys.RESUME_POSITIONS_JSON] = serializeResumeEntries(updatedResumes)
                }
            }
        }
    }

    suspend fun recordRecentAudioUri(uriString: String) {
        if (uriString.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = parseStringList(prefs[Keys.RECENT_AUDIO_URIS_JSON])
            val next = (listOf(uriString) + current.filterNot { it == uriString }).take(MAX_RECENT_AUDIO_ENTRIES)
            prefs[Keys.RECENT_AUDIO_URIS_JSON] = serializeStringList(next)
        }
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
                    snapshot.externalAudioUri?.let { put("externalAudioUri", it) }
                    snapshot.externalSubtitleUri?.let { put("externalSubtitleUri", it) }
                    put("audioDelayMs", snapshot.audioDelayMs)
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
                savedAtMs = obj.optLong("savedAtMs", 0L),
                externalAudioUri = obj.optString("externalAudioUri", "").takeIf { it.isNotBlank() },
                externalSubtitleUri = obj.optString("externalSubtitleUri", "").takeIf { it.isNotBlank() },
                audioDelayMs = obj.optLong("audioDelayMs", 0L).coerceIn(-5_000L, 5_000L)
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

    suspend fun updateBackgroundPlayEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_PLAY_ENABLED] = enabled }
    }

    suspend fun updateVaultAutoLockDelayMs(delayMs: Long) {
        context.dataStore.edit { it[Keys.VAULT_AUTO_LOCK_DELAY_MS] = delayMs }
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

    suspend fun markAllFilesPromptShown() {
        context.dataStore.edit { prefs ->
            prefs[Keys.HAS_SHOWN_ALL_FILES_PROMPT] = true
        }
    }

    suspend fun createPlaylistAndAdd(name: String, uriStrings: List<String>): UserPlaylist {
        val cleanName = name.trim().ifBlank { "My Playlist" }
        val distinctUris = uriStrings.distinct()
        val created = UserPlaylist(
            id = java.util.UUID.randomUUID().toString(),
            name = cleanName,
            itemUris = distinctUris,
            createdAtMs = System.currentTimeMillis()
        )
        context.dataStore.edit { prefs ->
            val current = parsePlaylists(prefs[Keys.PLAYLISTS_JSON]).toMutableList()
            current.add(0, created)
            prefs[Keys.PLAYLISTS_JSON] = serializePlaylists(current)
        }
        return created
    }

    suspend fun addUrisToPlaylist(playlistId: String, uriStrings: List<String>): UserPlaylist? {
        if (uriStrings.isEmpty()) return null
        var updatedTarget: UserPlaylist? = null
        context.dataStore.edit { prefs ->
            val current = parsePlaylists(prefs[Keys.PLAYLISTS_JSON])
            val next = current.map { playlist ->
                if (playlist.id == playlistId) {
                    val merged = (playlist.itemUris + uriStrings).distinct()
                    playlist.copy(itemUris = merged).also { updatedTarget = it }
                } else {
                    playlist
                }
            }
            prefs[Keys.PLAYLISTS_JSON] = serializePlaylists(next)
        }
        return updatedTarget
    }

    suspend fun renamePlaylist(playlistId: String, newName: String): UserPlaylist? {
        val cleanName = newName.trim().ifBlank { return null }
        var updatedTarget: UserPlaylist? = null
        context.dataStore.edit { prefs ->
            val current = parsePlaylists(prefs[Keys.PLAYLISTS_JSON])
            val next = current.map { playlist ->
                if (playlist.id == playlistId) {
                    playlist.copy(name = cleanName).also { updatedTarget = it }
                } else {
                    playlist
                }
            }
            prefs[Keys.PLAYLISTS_JSON] = serializePlaylists(next)
        }
        return updatedTarget
    }

    suspend fun deletePlaylist(playlistId: String) {
        context.dataStore.edit { prefs ->
            val current = parsePlaylists(prefs[Keys.PLAYLISTS_JSON])
            prefs[Keys.PLAYLISTS_JSON] = serializePlaylists(current.filterNot { it.id == playlistId })
        }
    }

    suspend fun removeUriFromPlaylist(playlistId: String, uriString: String) {
        context.dataStore.edit { prefs ->
            val current = parsePlaylists(prefs[Keys.PLAYLISTS_JSON])
            val next = current.map { playlist ->
                if (playlist.id == playlistId) {
                    playlist.copy(itemUris = playlist.itemUris.filterNot { it == uriString })
                } else {
                    playlist
                }
            }
            prefs[Keys.PLAYLISTS_JSON] = serializePlaylists(next)
        }
    }

    suspend fun updateHideShortAudioClips(hide: Boolean) {
        context.dataStore.edit { it[Keys.HIDE_SHORT_AUDIO_CLIPS] = hide }
    }

    suspend fun toggleExcludedAudioFolderKey(folderKey: String) {
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.EXCLUDED_AUDIO_FOLDER_KEYS]?.toMutableSet() ?: mutableSetOf()
            if (folderKey in current) current.remove(folderKey) else current.add(folderKey)
            prefs[Keys.EXCLUDED_AUDIO_FOLDER_KEYS] = current
        }
    }

    suspend fun exportPlaylistsJson(): String {
        val prefs = context.dataStore.data.first()
        val current = parsePlaylists(prefs[Keys.PLAYLISTS_JSON])
        return serializePlaylists(current)
    }

    suspend fun importPlaylistsJson(rawJson: String): Int {
        val imported = parsePlaylists(rawJson)
        if (imported.isEmpty()) return 0
        var addedOrUpdated = 0
        context.dataStore.edit { prefs ->
            val existing = parsePlaylists(prefs[Keys.PLAYLISTS_JSON])
            val merged = mergeImportedPlaylists(existing, imported)
            addedOrUpdated = imported.size
            prefs[Keys.PLAYLISTS_JSON] = serializePlaylists(merged)
        }
        return addedOrUpdated
    }

    suspend fun movePlaylistItem(playlistId: String, fromIndex: Int, toIndex: Int) {
        context.dataStore.edit { prefs ->
            val current = parsePlaylists(prefs[Keys.PLAYLISTS_JSON])
            val next = current.map { playlist ->
                if (playlist.id == playlistId &&
                    fromIndex in playlist.itemUris.indices &&
                    toIndex in playlist.itemUris.indices &&
                    fromIndex != toIndex
                ) {
                    val mutable = playlist.itemUris.toMutableList()
                    val moved = mutable.removeAt(fromIndex)
                    mutable.add(toIndex, moved)
                    playlist.copy(itemUris = mutable)
                } else {
                    playlist
                }
            }
            prefs[Keys.PLAYLISTS_JSON] = serializePlaylists(next)
        }
    }

    private fun parseStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeStringList(list: List<String>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun parsePlaylists(raw: String?): List<UserPlaylist> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val name = obj.optString("name", "").trim()
                    if (id.isBlank() || name.isBlank()) continue
                    val urisArr = obj.optJSONArray("uris")
                    val uris = buildList {
                        if (urisArr != null) {
                            for (j in 0 until urisArr.length()) {
                                urisArr.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                            }
                        }
                    }
                    add(
                        UserPlaylist(
                            id = id,
                            name = name,
                            itemUris = uris,
                            createdAtMs = obj.optLong("createdAt", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializePlaylists(playlists: List<UserPlaylist>): String {
        val arr = JSONArray()
        playlists.forEach { pl ->
            val obj = JSONObject().apply {
                put("id", pl.id)
                put("name", pl.name)
                put("createdAt", pl.createdAtMs)
                put("uris", JSONArray(pl.itemUris))
            }
            arr.put(obj)
        }
        return arr.toString()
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
        if (isResumeFinished(entry.positionMs, dur)) {
            return 0L
        }
        return entry.positionMs
    }

    suspend fun saveResumePosition(uriString: String, positionMs: Long, durationMs: Long) {
        context.dataStore.edit { prefs ->
            val existing = parseResumeEntries(prefs[Keys.RESUME_POSITIONS_JSON])
                .filterNot { it.uriString == uriString }
                .toMutableList()

            val isFinished = isResumeFinished(positionMs, durationMs)
            if (isFinished) {
                prefs[Keys.WATCHED_VIDEO_URIS] = prefs[Keys.WATCHED_VIDEO_URIS].orEmpty() + uriString
            }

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

    suspend fun clearResumePosition(uriString: String) {
        context.dataStore.edit { prefs ->
            val existing = parseResumeEntries(prefs[Keys.RESUME_POSITIONS_JSON])
            val filtered = existing.filterNot { it.uriString == uriString }
            if (filtered.size != existing.size) {
                prefs[Keys.RESUME_POSITIONS_JSON] = serializeResumeEntries(filtered)
            }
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

    suspend fun getPerFilePlaybackPrefs(uriString: String): PerFilePlaybackPrefs? {
        val prefs = context.dataStore.data.first()
        val raw = prefs[Keys.PER_FILE_PLAYBACK_PREFS_JSON] ?: return null
        return parsePerFilePlaybackPrefs(raw).firstOrNull { it.uriString == uriString }
    }

    suspend fun updateSubtitleAppearance(overrides: SubtitleAppearanceOverrides) {
        context.dataStore.edit { prefs ->
            if (overrides.fontScale != null) {
                prefs[Keys.SUBTITLE_FONT_SCALE] = overrides.fontScale.coerceIn(0.75f, 2.0f)
            } else {
                prefs.remove(Keys.SUBTITLE_FONT_SCALE)
            }
            if (overrides.textColorArgb != null) {
                prefs[Keys.SUBTITLE_TEXT_COLOR_ARGB] = overrides.textColorArgb
            } else {
                prefs.remove(Keys.SUBTITLE_TEXT_COLOR_ARGB)
            }
            if (overrides.backgroundOpacity != null) {
                prefs[Keys.SUBTITLE_BG_OPACITY] = overrides.backgroundOpacity.coerceIn(0f, 1f)
            } else {
                prefs.remove(Keys.SUBTITLE_BG_OPACITY)
            }
            if (overrides.bottomMarginDp != null) {
                prefs[Keys.SUBTITLE_BOTTOM_MARGIN_DP] = overrides.bottomMarginDp.coerceIn(0, 120)
            } else {
                prefs.remove(Keys.SUBTITLE_BOTTOM_MARGIN_DP)
            }
        }
    }

    suspend fun updatePerFilePlaybackPrefs(
        uriString: String,
        speed: Float? = null,
        clearSpeed: Boolean = false,
        audioTrackId: Int? = null,
        updateAudioTrack: Boolean = false,
        subtitleTrackId: Int? = null,
        updateSubtitleTrack: Boolean = false,
        subtitleDelayMs: Long? = null,
        updateSubtitleDelay: Boolean = false,
        decoderModeName: String? = null,
        updateDecoderMode: Boolean = false,
        externalAudioUri: String? = null,
        updateExternalAudioUri: Boolean = false,
        externalSubtitleUri: String? = null,
        updateExternalSubtitleUri: Boolean = false,
        embeddedAudioDelayMs: Long? = null,
        updateEmbeddedAudioDelay: Boolean = false,
        externalAudioDelayMs: Long? = null,
        updateExternalAudioDelay: Boolean = false
    ) {
        context.dataStore.edit { prefs ->
            val currentList = parsePerFilePlaybackPrefs(prefs[Keys.PER_FILE_PLAYBACK_PREFS_JSON])
            val prev = currentList.firstOrNull { it.uriString == uriString }
            val merged = mergePerFilePlaybackPrefs(
                prev = prev,
                uriString = uriString,
                speed = speed,
                clearSpeed = clearSpeed,
                audioTrackId = audioTrackId,
                updateAudioTrack = updateAudioTrack,
                subtitleTrackId = subtitleTrackId,
                updateSubtitleTrack = updateSubtitleTrack,
                subtitleDelayMs = subtitleDelayMs,
                updateSubtitleDelay = updateSubtitleDelay,
                decoderModeName = decoderModeName,
                updateDecoderMode = updateDecoderMode,
                externalAudioUri = externalAudioUri,
                updateExternalAudioUri = updateExternalAudioUri,
                externalSubtitleUri = externalSubtitleUri,
                updateExternalSubtitleUri = updateExternalSubtitleUri,
                embeddedAudioDelayMs = embeddedAudioDelayMs,
                updateEmbeddedAudioDelay = updateEmbeddedAudioDelay,
                externalAudioDelayMs = externalAudioDelayMs,
                updateExternalAudioDelay = updateExternalAudioDelay,
                nowMs = System.currentTimeMillis()
            )
            val updated = upsertPerFilePlaybackPrefs(currentList, merged)
            prefs[Keys.PER_FILE_PLAYBACK_PREFS_JSON] = serializePerFilePlaybackPrefs(updated)
        }
    }

    suspend fun recordPersistedExternalAudioUri(
        uriString: String,
        totalPersistedCount: Int,
        protectedUris: Set<String> = emptySet(),
        maxPersisted: Int = com.ovsplay.app.playback.engine.ExternalAudioSupport.MAX_PERSISTED_AUDIO_URIS
    ): List<String> {
        var toRelease = emptyList<String>()
        context.dataStore.edit { prefs ->
            val current = parseStringListJson(prefs[Keys.PERSISTED_EXTERNAL_AUDIO_URIS_JSON])
            val (retained, pruned) = com.ovsplay.app.playback.engine.ExternalAudioSupport.planPersistedUriPruning(
                existingNewestFirst = current,
                newUri = uriString,
                totalPersistedCount = totalPersistedCount,
                protectedUris = protectedUris,
                maxPersisted = maxPersisted
            )
            toRelease = pruned
            prefs[Keys.PERSISTED_EXTERNAL_AUDIO_URIS_JSON] = serializeStringListJson(retained)
        }
        return toRelease
    }

    suspend fun removePersistedExternalAudioUri(uriString: String) {
        context.dataStore.edit { prefs ->
            val current = parseStringListJson(prefs[Keys.PERSISTED_EXTERNAL_AUDIO_URIS_JSON])
            val updated = current.filterNot { it == uriString }
            prefs[Keys.PERSISTED_EXTERNAL_AUDIO_URIS_JSON] = serializeStringListJson(updated)
        }
    }

    private fun parseStringListJson(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val value = array.optString(i, "")
                    if (value.isNotBlank()) add(value)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeStringListJson(entries: List<String>): String {
        val array = JSONArray()
        entries.forEach { array.put(it) }
        return array.toString()
    }

    companion object {
        private const val MAX_RESUME_ENTRIES = 100
        private const val MAX_RECENT_AUDIO_ENTRIES = 50
        internal const val MAX_PER_FILE_PREFS_ENTRIES = 300
        private const val MIN_RESUME_SAVE_MS = 2_000L
        private const val COMPLETION_THRESHOLD_MS = 3_000L

        internal fun mergeImportedPlaylists(
            existing: List<UserPlaylist>,
            imported: List<UserPlaylist>
        ): List<UserPlaylist> {
            val byId = existing.associateBy { it.id }.toMutableMap()
            for (pl in imported) {
                val prev = byId[pl.id]
                byId[pl.id] = if (prev != null) {
                    prev.copy(
                        name = pl.name,
                        itemUris = (prev.itemUris + pl.itemUris).distinct()
                    )
                } else {
                    pl
                }
            }
            return byId.values.sortedByDescending { it.createdAtMs }
        }

        internal fun isResumeFinished(positionMs: Long, durationMs: Long): Boolean {
            if (durationMs <= 0L) return false
            return positionMs >= (durationMs - COMPLETION_THRESHOLD_MS).coerceAtLeast(0L) ||
                    positionMs * 100L >= durationMs * 90L
        }

        internal fun mapLegacyAccentHex(hex: Long?): AccentOption = when (hex) {
            0xFF8B5CF6, 0xFF7C4DFF, 0xFFD946EF -> AccentOption.CYBER_VIOLET
            0xFF2F80FF, 0xFF2979FF -> AccentOption.ELECTRIC_COBALT
            0xFF14B8A6, 0xFF00E5FF -> AccentOption.ARCTIC_CYAN
            0xFF22C55E, 0xFF00E676, 0xFF10B981 -> AccentOption.EMERALD_MINT
            0xFFFFB300, 0xFFFACC15 -> AccentOption.MOLTEN_GOLD
            0xFFFF8A3D, 0xFFFF9100, 0xFFFF6D3F -> AccentOption.SUNSET_CORAL
            0xFFFF5A5F, 0xFFF43F5E -> AccentOption.ROSE_CRIMSON
            0xFFA3E635 -> AccentOption.NEON_LIME
            0xFFE879F9 -> AccentOption.ORCHID_MAGENTA
            0xFFE2E8F0 -> AccentOption.TITANIUM_SILVER
            else -> AccentOption.ELECTRIC_COBALT
        }

        internal fun computeInitialAppearanceDefaults(
            isExistingInstall: Boolean,
            legacyThemeModeName: String?,
            legacyAccentHex: Long?
        ): AppearanceSettings {
            if (isExistingInstall) {
                val bg = when (legacyThemeModeName?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }) {
                    AppThemeMode.DARK -> BackgroundTheme.GRAPHITE_DARK
                    AppThemeMode.LIGHT -> BackgroundTheme.CLEAN_LIGHT
                    else -> BackgroundTheme.PURE_AMOLED
                }
                val accentOpt = if (legacyAccentHex != null) mapLegacyAccentHex(legacyAccentHex) else AccentOption.ELECTRIC_COBALT
                return AppearanceSettings(
                    designPreset = DesignPreset.CLASSIC,
                    accentOption = accentOpt,
                    accentHex = legacyAccentHex ?: accentOpt.colorHex,
                    backgroundTheme = bg,
                    videosLayout = LayoutPreset.LIST,
                    foldersLayout = LayoutPreset.LIST,
                    audioLayout = LayoutPreset.LIST,
                    thumbnailSize = ThumbnailSize.MEDIUM,
                    badges = BadgePreferences(),
                    showTopBarLogo = true,
                    showTopBarBrandName = true,
                    isInitialized = true
                )
            }
            return AppearanceSettings(
                designPreset = DesignPreset.MODERN,
                accentOption = AccentOption.ELECTRIC_COBALT,
                accentHex = AccentCatalog.DEFAULT_ACCENT_HEX,
                backgroundTheme = BackgroundTheme.PURE_AMOLED,
                videosLayout = LayoutPreset.DASHBOARD,
                foldersLayout = LayoutPreset.LIST,
                audioLayout = LayoutPreset.LIST,
                thumbnailSize = ThumbnailSize.MEDIUM,
                badges = BadgePreferences(),
                showTopBarLogo = true,
                showTopBarBrandName = true,
                isInitialized = true
            )
        }

        internal fun mergePerFilePlaybackPrefs(
            prev: PerFilePlaybackPrefs?,
            uriString: String,
            speed: Float? = null,
            clearSpeed: Boolean = false,
            audioTrackId: Int? = null,
            updateAudioTrack: Boolean = false,
            subtitleTrackId: Int? = null,
            updateSubtitleTrack: Boolean = false,
            subtitleDelayMs: Long? = null,
            updateSubtitleDelay: Boolean = false,
            decoderModeName: String? = null,
            updateDecoderMode: Boolean = false,
            externalAudioUri: String? = null,
            updateExternalAudioUri: Boolean = false,
            externalSubtitleUri: String? = null,
            updateExternalSubtitleUri: Boolean = false,
            embeddedAudioDelayMs: Long? = null,
            updateEmbeddedAudioDelay: Boolean = false,
            externalAudioDelayMs: Long? = null,
            updateExternalAudioDelay: Boolean = false,
            nowMs: Long = System.currentTimeMillis()
        ): PerFilePlaybackPrefs {
            val resolvedSpeed = when {
                clearSpeed -> null
                speed != null -> speed.coerceIn(0.25f, 4.0f)
                else -> prev?.speed
            }
            val resolvedAudio = if (updateAudioTrack) audioTrackId else prev?.audioTrackId
            val resolvedSub = if (updateSubtitleTrack) subtitleTrackId else prev?.subtitleTrackId
            val resolvedSubDelay = if (updateSubtitleDelay) subtitleDelayMs else prev?.subtitleDelayMs
            val resolvedDecoder = if (updateDecoderMode) decoderModeName else prev?.decoderModeName
            val resolvedExtAudio = if (updateExternalAudioUri) externalAudioUri else prev?.externalAudioUri
            val resolvedExtSub = if (updateExternalSubtitleUri) externalSubtitleUri else prev?.externalSubtitleUri
            val resolvedEmbDelay = if (updateEmbeddedAudioDelay) {
                embeddedAudioDelayMs?.coerceIn(-5_000L, 5_000L)
            } else {
                prev?.embeddedAudioDelayMs
            }
            val resolvedExtDelay = if (updateExternalAudioDelay) {
                externalAudioDelayMs?.coerceIn(-5_000L, 5_000L)
            } else {
                prev?.externalAudioDelayMs
            }
            return PerFilePlaybackPrefs(
                uriString = uriString,
                speed = resolvedSpeed,
                audioTrackId = resolvedAudio,
                subtitleTrackId = resolvedSub,
                subtitleDelayMs = resolvedSubDelay,
                decoderModeName = resolvedDecoder,
                externalAudioUri = resolvedExtAudio,
                externalSubtitleUri = resolvedExtSub,
                embeddedAudioDelayMs = resolvedEmbDelay,
                externalAudioDelayMs = resolvedExtDelay,
                updatedAtMs = nowMs
            )
        }

        internal fun upsertPerFilePlaybackPrefs(
            existing: List<PerFilePlaybackPrefs>,
            updatedEntry: PerFilePlaybackPrefs,
            maxEntries: Int = MAX_PER_FILE_PREFS_ENTRIES
        ): List<PerFilePlaybackPrefs> {
            val filtered = existing.filterNot { it.uriString == updatedEntry.uriString }
            val hasAnySetting = updatedEntry.speed != null ||
                    updatedEntry.audioTrackId != null ||
                    updatedEntry.subtitleTrackId != null ||
                    updatedEntry.subtitleDelayMs != null ||
                    updatedEntry.decoderModeName != null ||
                    updatedEntry.externalAudioUri != null ||
                    updatedEntry.externalSubtitleUri != null ||
                    updatedEntry.embeddedAudioDelayMs != null ||
                    updatedEntry.externalAudioDelayMs != null
            val next = if (hasAnySetting) listOf(updatedEntry) + filtered else filtered
            return next
                .sortedByDescending { it.updatedAtMs }
                .take(maxEntries)
        }

        internal fun parsePerFilePlaybackPrefs(raw: String?): List<PerFilePlaybackPrefs> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                buildList(array.length()) {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val uri = obj.optString("uri", "")
                        if (uri.isBlank()) continue
                        val speed = if (obj.has("speed") && !obj.isNull("speed")) {
                            obj.optDouble("speed", Double.NaN).takeIf { !it.isNaN() }?.toFloat()
                        } else {
                            null
                        }
                        val audioId = if (obj.has("audioId") && !obj.isNull("audioId")) {
                            obj.optInt("audioId")
                        } else {
                            null
                        }
                        val subId = if (obj.has("subId") && !obj.isNull("subId")) {
                            obj.optInt("subId")
                        } else {
                            null
                        }
                        val subDelay = if (obj.has("subDelayMs") && !obj.isNull("subDelayMs")) {
                            obj.optLong("subDelayMs")
                        } else {
                            null
                        }
                        val decoder = obj.optString("decoder", "").takeIf { it.isNotBlank() }
                        val extAudioUri = obj.optString("extAudioUri", "").takeIf { it.isNotBlank() }
                        val extSubUri = obj.optString("extSubUri", "").takeIf { it.isNotBlank() }
                        val embAudioDelay = if (obj.has("embAudioDelayMs") && !obj.isNull("embAudioDelayMs")) {
                            obj.optLong("embAudioDelayMs").coerceIn(-5_000L, 5_000L)
                        } else {
                            null
                        }
                        val extAudioDelay = if (obj.has("extAudioDelayMs") && !obj.isNull("extAudioDelayMs")) {
                            obj.optLong("extAudioDelayMs").coerceIn(-5_000L, 5_000L)
                        } else {
                            null
                        }
                        add(
                            PerFilePlaybackPrefs(
                                uriString = uri,
                                speed = speed,
                                audioTrackId = audioId,
                                subtitleTrackId = subId,
                                subtitleDelayMs = subDelay,
                                decoderModeName = decoder,
                                externalAudioUri = extAudioUri,
                                externalSubtitleUri = extSubUri,
                                embeddedAudioDelayMs = embAudioDelay,
                                externalAudioDelayMs = extAudioDelay,
                                updatedAtMs = obj.optLong("updatedAt", 0L).coerceAtLeast(0L)
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        internal fun serializePerFilePlaybackPrefs(entries: List<PerFilePlaybackPrefs>): String {
            val array = JSONArray()
            for (entry in entries) {
                val obj = JSONObject().apply {
                    put("uri", entry.uriString)
                    entry.speed?.let { put("speed", it.toDouble()) }
                    entry.audioTrackId?.let { put("audioId", it) }
                    entry.subtitleTrackId?.let { put("subId", it) }
                    entry.subtitleDelayMs?.let { put("subDelayMs", it) }
                    entry.decoderModeName?.let { put("decoder", it) }
                    entry.externalAudioUri?.let { put("extAudioUri", it) }
                    entry.externalSubtitleUri?.let { put("extSubUri", it) }
                    entry.embeddedAudioDelayMs?.let { put("embAudioDelayMs", it) }
                    entry.externalAudioDelayMs?.let { put("extAudioDelayMs", it) }
                    put("updatedAt", entry.updatedAtMs)
                }
                array.put(obj)
            }
            return array.toString()
        }
    }
}