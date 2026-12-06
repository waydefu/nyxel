# Architecture

Status: planned. No application code exists yet; update this file in the same PR that adds or moves a module.

## Stack (planned)

Kotlin, Jetpack Compose, Gradle (version catalog). Download core: `youtubedl-android` (bundles Python, yt-dlp, ffmpeg). minSdk 33, `arm64-v8a` only.

## Modules (planned)

| Area | Responsibility | Notes |
|---|---|---|
| Share entry | Receives `ACTION_SEND` text URLs; translucent dialog activity | `excludeFromRecents`; validate input is an http(s) URL |
| Format picker | Fetches info via yt-dlp, lists formats, remembers last choice | Rules in SPEC.md §3 |
| Download engine | WorkManager jobs wrapping yt-dlp; progress, pause/resume, concurrency, Wi-Fi constraint | Foreground work with notification |
| Storage | Writes to MediaStore (`Movies/Nyxel`, `Music/Nyxel`); file naming; duplicate check | Custom folder via SAF in phase 2 |
| Updater | Weekly yt-dlp update + manual trigger | Verify update source |
| Logging | Local rolling log, redaction, export | No network upload |
| Browser + login | WebView browser; cookie handoff to yt-dlp | Phase 3; cookies app-private, no backup |
| Player | Media3 playback service | Phase 5 |

## Boundaries

- Only the share entry and launcher activity are exported. Every other component is `exported="false"`.
- Site logic lives in yt-dlp only. The app never downloads or loads code other than yt-dlp updates from its official source.
- No network calls besides the user's download targets and the yt-dlp update source.
