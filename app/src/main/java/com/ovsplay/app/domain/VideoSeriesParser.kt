package com.ovsplay.app.domain

import com.ovsplay.app.core.preferences.ResumePositionEntry
import com.ovsplay.app.core.preferences.UserPreferencesRepository
import com.ovsplay.app.domain.model.VideoItem
import java.util.Locale

data class ParsedEpisodeMatch(
    val seriesKey: String,
    val seriesTitle: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String
)

data class VideoSeriesEpisode(
    val video: VideoItem,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeLabel: String,
    val cleanEpisodeTitle: String
)

data class VideoSeriesGroup(
    val seriesKey: String,
    val title: String,
    val episodes: List<VideoSeriesEpisode>,
    val totalSizeBytes: Long,
    val latestModifiedSec: Long
) {
    val coverVideo: VideoItem get() = episodes.first().video

    val seasonCount: Int
        get() = episodes.map { it.seasonNumber }.distinct().size

    val uniqueEpisodeCount: Int
        get() = episodes.map { it.seasonNumber to it.episodeNumber }.distinct().size

    val badgeText: String
        get() = if (seasonCount <= 1) {
            val season = episodes.firstOrNull()?.seasonNumber ?: 1
            String.format(Locale.US, "S%02d • %d Episodes", season, uniqueEpisodeCount)
        } else {
            "$seasonCount Seasons • $uniqueEpisodeCount Episodes"
        }

    fun pickResumeEpisode(
        watchedUris: Set<String>,
        progressByUri: Map<String, ResumePositionEntry>
    ): VideoSeriesEpisode {
        // 1. Most recently played in-progress episode (< 90% and not marked watched)
        val inProgress = episodes
            .mapNotNull { ep ->
                val uri = ep.video.contentUri.toString()
                if (uri in watchedUris) return@mapNotNull null
                val entry = progressByUri[uri] ?: return@mapNotNull null
                val dur = ep.video.durationMs.takeIf { it > 0L } ?: entry.durationMs
                if (entry.positionMs > 0L && !UserPreferencesRepository.isResumeFinished(entry.positionMs, dur)) {
                    ep to entry.updatedAtMs
                } else {
                    null
                }
            }
            .maxByOrNull { it.second }
            ?.first
        if (inProgress != null) return inProgress

        // 2. First unwatched episode in Season/Episode order
        val firstUnwatched = episodes.firstOrNull { ep ->
            ep.video.contentUri.toString() !in watchedUris
        }
        return firstUnwatched ?: episodes.first()
    }
}

object VideoSeriesParser {

    private val VIDEO_EXTENSIONS = setOf(
        "mkv", "mp4", "avi", "webm", "mov", "flv", "wmv", "ts", "m2ts",
        "vob", "mpg", "mpeg", "3gp", "ogv", "m4v"
    )

    private val GENERIC_FOLDER_NAMES = setOf(
        "download", "downloads", "telegram", "telegram video", "telegram videos",
        "whatsapp video", "whatsapp", "movies", "movie", "videos", "video",
        "dcim", "camera", "screenrecordings", "recordings", "media", "storage", "0"
    )

    private val NON_EPISODE_NUMBERS = setOf(240, 360, 480, 720, 1080, 1440, 2160, 4320)

    private val PATTERN_SEASON_EPISODE = Regex(
        """(?i)(?:^|[\s._\-\[\(])S(?:eason)?[\s._-]*(\d{1,2})[\s._\-xX]*E(?:p(?:isode)?)?[\s._-]*(\d{1,4})(?=$|[\s._\-\]\):])"""
    )
    private val PATTERN_SEASON_WORD_EPISODE = Regex(
        """(?i)(?:^|[\s._\-\[\(])Season[\s._-]*(\d{1,2})[\s._\-]*(?:Episode|Ep\.?)[\s._-]*(\d{1,4})(?=$|[\s._\-\]\):])"""
    )
    private val PATTERN_X_FORMAT = Regex(
        """(?i)(?:^|[\s._\-\[\(])(\d{1,2})[xX](\d{2,3})(?=$|[\s._\-\]\):])"""
    )
    private val PATTERN_EP_WORD = Regex(
        """(?i)(?:^|[\s._\-\[\(])(?:Episode|Ep\.?)[\s._-]*(\d{1,4})(?=$|[\s._\-\]\):])"""
    )
    private val PATTERN_E_NUM = Regex(
        """(?i)(?:^|[\s._\-\[\(])E(\d{2,4})(?=$|[\s._\-\]\):])"""
    )
    private val PATTERN_PART = Regex(
        """(?i)(?:^|[\s._\-\[\(])(?:Part|Pt\.?)[\s._-]*(\d{1,3})(?=$|[\s._\-\]\):])"""
    )
    private val PATTERN_DASH_NUM = Regex(
        """(?:^|\s)[-\u2013]\s*(\d{1,3})(?=$|\s|[\[\(\.\-_])"""
    )
    private val PATTERN_BRACKET_NUM = Regex(
        """[\[\(](?:E|Ep\.?\s*)?(\d{1,3})[\]\)]"""
    )

    private val TRAILING_SEASON_TAG = Regex(
        """(?i)[\s._-]*(?:Season|S)[\s._-]*\d{1,2}\s*$"""
    )

    /**
     * Converts messy dot/underscore scene-release filenames into clean display titles
     * without altering underlying MediaStore/file displayName.
     */
    fun formatCleanVideoTitle(rawName: String): String {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) return rawName
        val noExt = stripKnownExtension(trimmed)
        val dotCount = noExt.count { it == '.' }
        val underscoreCount = noExt.count { it == '_' }

        var cleaned = noExt
        if (underscoreCount > 0) {
            cleaned = cleaned.replace('_', ' ')
        }
        // Replace dots used as word separators (preserve decimals like 5.1 or 2.0)
        if (dotCount >= 1) {
            cleaned = cleaned.replace(Regex("""(?<!\d)\.|\.(?!\d)"""), " ")
        }
        cleaned = cleaned
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '_', '.')

        return cleaned.ifBlank { noExt.ifBlank { rawName } }
    }

    fun stripKnownExtension(name: String): String {
        val lastDot = name.lastIndexOf('.')
        if (lastDot <= 0 || lastDot >= name.length - 1) return name
        val ext = name.substring(lastDot + 1).lowercase(Locale.US)
        return if (ext in VIDEO_EXTENSIONS) name.substring(0, lastDot) else name
    }

    fun parseEpisode(video: VideoItem): ParsedEpisodeMatch? {
        return parseEpisodeFromName(
            rawName = video.displayName.ifBlank { video.title },
            fallbackFolderName = video.folderName
        )
    }

    fun parseEpisodeFromName(
        rawName: String,
        fallbackFolderName: String? = null
    ): ParsedEpisodeMatch? {
        val base = stripKnownExtension(rawName.trim())
        if (base.isBlank()) return null

        var matchedSeason = 1
        var matchedEpisode: Int? = null
        var matchRange: IntRange? = null

        val sxe = PATTERN_SEASON_EPISODE.find(base)
            ?: PATTERN_SEASON_WORD_EPISODE.find(base)
            ?: PATTERN_X_FORMAT.find(base)
        if (sxe != null) {
            val s = sxe.groupValues[1].toIntOrNull()
            val e = sxe.groupValues[2].toIntOrNull()
            if (s != null && s in 0..99 && e != null && isValidEpisodeNumber(e)) {
                matchedSeason = s.coerceAtLeast(1)
                matchedEpisode = e
                matchRange = sxe.range
            }
        }

        if (matchedEpisode == null) {
            val epMatch = PATTERN_EP_WORD.find(base)
                ?: PATTERN_E_NUM.find(base)
                ?: PATTERN_PART.find(base)
            if (epMatch != null) {
                val e = epMatch.groupValues[1].toIntOrNull()
                if (e != null && isValidEpisodeNumber(e)) {
                    matchedEpisode = e
                    matchRange = epMatch.range
                }
            }
        }

        if (matchedEpisode == null) {
            val dashOrBracket = PATTERN_DASH_NUM.find(base) ?: PATTERN_BRACKET_NUM.find(base)
            if (dashOrBracket != null) {
                val e = dashOrBracket.groupValues[1].toIntOrNull()
                if (e != null && isValidEpisodeNumber(e) && e <= 999) {
                    // Reject leading numeric titles with tiny brackets like "2001" if year
                    matchedEpisode = e
                    matchRange = dashOrBracket.range
                }
            }
        }

        val epNumber = matchedEpisode ?: return null
        val range = matchRange ?: return null

        val rawPrefix = base.substring(0, range.first)
        var seriesTitle = formatCleanVideoTitle(rawPrefix)
            .replace(TRAILING_SEASON_TAG, "")
            .trim(' ', '-', '_', '.', ':', '[', '(')

        if (seriesTitle.isBlank() && !fallbackFolderName.isNullOrBlank()) {
            val cleanFolder = formatCleanVideoTitle(fallbackFolderName)
            if (cleanFolder.lowercase(Locale.US) !in GENERIC_FOLDER_NAMES) {
                seriesTitle = cleanFolder
            }
        }

        if (seriesTitle.length < 2) return null

        val seriesKey = normalizeSeriesKey(seriesTitle)
        if (seriesKey.length < 2) return null

        val rawSuffix = base.substring((range.last + 1).coerceAtMost(base.length))
        val cleanSuffix = formatCleanVideoTitle(rawSuffix)
        val epTitle = if (cleanSuffix.isNotBlank()) cleanSuffix else formatEpisodeLabel(matchedSeason, epNumber)

        return ParsedEpisodeMatch(
            seriesKey = seriesKey,
            seriesTitle = seriesTitle,
            seasonNumber = matchedSeason,
            episodeNumber = epNumber,
            episodeTitle = epTitle
        )
    }

    fun groupSeries(videos: List<VideoItem>): List<VideoSeriesGroup> {
        val grouped = LinkedHashMap<String, MutableList<Pair<VideoItem, ParsedEpisodeMatch>>>()
        for (video in videos) {
            val parsed = parseEpisode(video) ?: continue
            grouped.getOrPut(parsed.seriesKey) { mutableListOf() }.add(video to parsed)
        }

        return grouped.entries
            .asSequence()
            .filter { (_, items) -> items.size >= 2 }
            .map { (key, items) ->
                val displayTitle = items
                    .groupingBy { it.second.seriesTitle }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key
                    ?: items.first().second.seriesTitle

                val sortedEpisodes = items
                    .map { (video, parsed) ->
                        VideoSeriesEpisode(
                            video = video,
                            seasonNumber = parsed.seasonNumber,
                            episodeNumber = parsed.episodeNumber,
                            episodeLabel = formatEpisodeLabel(parsed.seasonNumber, parsed.episodeNumber),
                            cleanEpisodeTitle = parsed.episodeTitle
                        )
                    }
                    .sortedWith(
                        compareBy<VideoSeriesEpisode>(
                            { it.seasonNumber },
                            { it.episodeNumber },
                            { it.video.title.lowercase(Locale.US) }
                        )
                    )

                VideoSeriesGroup(
                    seriesKey = key,
                    title = displayTitle,
                    episodes = sortedEpisodes,
                    totalSizeBytes = sortedEpisodes.sumOf { it.video.sizeBytes },
                    latestModifiedSec = sortedEpisodes.maxOfOrNull { it.video.dateModifiedSec } ?: 0L
                )
            }
            .sortedByDescending { it.latestModifiedSec }
            .toList()
    }

    fun formatEpisodeLabel(seasonNumber: Int, episodeNumber: Int): String =
        String.format(Locale.US, "S%02dE%02d", seasonNumber.coerceAtLeast(1), episodeNumber)

    private fun isValidEpisodeNumber(n: Int): Boolean {
        if (n <= 0 || n > 2000) return false
        if (n in 1900..2099) return false
        if (n in NON_EPISODE_NUMBERS) return false
        return true
    }

    private fun normalizeSeriesKey(title: String): String {
        return title
            .lowercase(Locale.US)
            .replace(Regex("""\b(19|20)\d{2}\b"""), " ")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
    }
}
