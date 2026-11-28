# Changelog

## v1.2.0 (Build 3)
### Playback Engine & Format Coverage
- Migrated core playback to **AndroidX Media3** + **NextLib FFmpeg extensions** (`MediaCodec` zero-copy `SurfaceView` first, FFmpeg audio/software fallback) for smooth 4K HEVC 10-bit MKV seeking, AVI ADTS AAC audio, AC3/DTS, and high-bitrate offline playback.
- Fixed surface-invalidation black-screen-with-audio regressions after long pauses or app reopen and prevented unintended auto-exit transitions.

### Video Library, Filters & Automatic Series Grouping
- Removed the `Continue Watching` hero carousel and compacted video list/grid card layout with dot/underscore scene-filename cleanup (keeping raw filenames in Rename and File Info) and thin `#2F80FF` thumbnail progress bars.
- Upgraded filter chips to **`All` | `Continue` | `Recent` | `Unwatched` | `Series` | `4K`**:
  - `Continue`: in-progress videos (`> 0%` and `< 90%`) sorted by most recently watched with remaining time labels.
  - `Recent`: videos added/modified in the last 7 days sorted newest-first.
  - `Unwatched` & automatic **Watched** tracking (`>= 90%` progress or completion, watched checkmark badges, plus manual `Mark as watched` / `Mark as unwatched`).
  - `4K`: accurate `width >= 3840 || height >= 2160` UHD/DCI detection (excludes 1440p QHD).
- Added automatic **Series Episode Detection & Virtual Folders** (`S01E01`, `Season 1 Episode 1`, `Ep 01`, `Ep.1`, `E01`, `- 01 -`, `[01]`, `Part 1`) grouping `>= 2` episodes across folders with strict Season/Episode ordering, **Resume Next Episode** CTA, and sequential next-episode playback.

### Full Offline Music & Audio App Experience
- Added structured Audio library sub-tabs: **Songs** (`Shuffle All`, `Play All`, A–Z quick jump rail), **Folders**, **Favorites** (1-tap heart toggle), **Playlists** (create, rename, delete, reorder, remove), and **Recent**.
- Added embedded album artwork loading (with electric-blue waveform fallback), format & bitrate pills (`MP3`, `FLAC`, `M4A`, `OPUS`, etc.), batch multi-select (`Share`, `Add to Playlist`, `Lock in Private Folder`, `Delete`), and per-track actions (`Play Next`, `Add to Queue`, `Set as Ringtone`).
- Upgraded `AudioPlayerScreen` and the persistent Mini Now-Playing Dock with album artwork, marquee title/artist, Next track control, elapsed & remaining (`-mm:ss`) timestamps, 5-band Equalizer presets (`Normal`, `Bass Boost`, `Pop`, `Rock`, `Vocal`, `Classical`), Sleep Timer, Background Play, Bluetooth lip-sync, and editable `Up Next` queue.

### Zero-Wipe Private Vault & MX-Style File Management
- Relocated Private Vault storage to persistent `/storage/emulated/0/.OVSPlayVault/` (falling back to `Android/media/com.ovsplay.app/.vault/`) so locked media survives full app uninstall/reinstall, with automatic legacy migration and device-lock recovery.
- Added MX Player-style multi-select, drag-to-select rows, bottom action bar, and same-volume atomic move/rename, alongside streamlined 3-tab navigation (`Videos`, `Folders`, `Audio`) with discrete `Private Folder` access in `⋮` (and optional bottom-bar toggle in App Settings).

### Updates, Security & Release Hygiene
- Added silent cold-launch GitHub `version.json` checks, live `⋮` notification dot badge, highlighted `Update Available` action opening the browser release download, clear offline/retry messaging in `About & Updates`, refreshed v1.2.0 capability summary, R8 minification/resource shrinking, and bumped `versionCode = 3` (`v1.2.0`).
