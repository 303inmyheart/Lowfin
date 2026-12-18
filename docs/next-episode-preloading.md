# Next-episode disk preloading

Playback settings provide an on/off switch and 15, 30 or 60-second approximate targets. The default is on with 30 seconds. Automatic next episode and the video cache must also be enabled.

A single background worker caches the beginning of the original file and a small tail range for container indexes. The byte budget is the smallest of 32 MiB, one eighth of the configured video-cache capacity and available disk headroom. It uses a 64 KiB transfer buffer, background thread priority and a transfer cap of 1 MiB/s. Variable bitrates and the byte limit can reduce the actual duration cached.

Preparation begins within 60 seconds of the effective end (120 seconds for the 60-second target), including an automatically skipped outro, once current playback has at least ten seconds buffered or its remaining duration buffered. Buffering, memory pressure, leaving the player or starting another source cancels speculative work. Each source allows at most two attempts with a cancellation cooldown. Media requests have bounded byte ranges, a read timeout and a maximum job duration. Servers that ignore ranges are rejected without an unbounded retry.

Only local, finite direct-play files qualify. Live TV, remote sources, HLS and transcoding retain their existing behavior. If automatic intro skipping applies to the next episode, an optional segment lookup extends the contiguous head target through a known opening intro. The byte cap still applies: long intros or high bitrates may exhaust it before reaching the desired post-intro interval. Missing segments leave ordinary preloading intact. The existing keep-season-premiere-intro setting is respected. No estimated byte seek is used.

Embedded audio tracks remain in the original file; the real playback request selects its tracks normally. Speculative PlaybackInfo requests use IsPlayback=false and disable opening live streams and transcoding. They never report a playback start, progress or stop.

Cache keys isolate accounts and source fingerprints. The actual player reuses cached ranges across playback sessions, validates current metadata and negotiates actual playback normally. For automatic transitions with a completed preload, Lowfin retains the ended player when its audio pipeline matches and no video effects are enabled. It replaces the sole media source, removes retired episode listeners, clears track overrides and refreshes source-scoped extractors, session state and audio calibration. Live TV, HLS, changed audio pipelines, manual transitions and video effects retain the full rebuild path. A playback error on a reused player triggers one full rebuild before ordinary compatibility fallbacks. Decoder retention remains Media3/device-dependent; this does not guarantee a gapless transition.

Buffering and memory callbacks stop incomplete downloads but retain a completed bounded preload, avoiding redundant preparation. Explicit resets, leaving playback and source changes still discard its handoff state. Playback and rebuffer thresholds are unchanged.

## Actual-start coordination

For an explicitly restarted, preloaded episode, fresh Companion preparation is submitted as soon as the real transition begins. It runs on the existing serial reports executor, behind the previous episode's stop/cleanup, while fresh item metadata and PlaybackInfo are requested on the existing network worker. No new executor or speculative playback session is added.

This path uses only item identity for Companion preparation, reads fresh rules and requires position zero. It joins that result before player preparation or a playback-start report. A changed restart-position contract or Companion failure fails closed and cleans up the negotiated server session. Queued work for abandoned loads is cancelled without interrupting earlier reports.

Ordinary resume, Live TV, forced server playback and non-preloaded starts retain position-dependent ordering. Diagnostics distinguish total Companion preparation time (including earlier reports) from its remaining wait after negotiation.

A completed preload may refresh the selected episode's item metadata once during the final five seconds before the effective end, provided current playback is healthy and its remaining interval is buffered. The existing worker performs this read-only lookup with a two-second timeout. An automatic restart can use the identity-checked result for at most ten seconds from request start; manual transitions, missing/expired results and failures retain the ordinary item lookup. Actual PlaybackInfo/session negotiation and Companion rule preparation always run at the real start. The short-lived hint is copied before use, never persisted, and does not change resume decisions. Buffering or memory pressure cancels a pending refresh while retaining the completed video preload.

## Handoff loading feedback and cleanup

Short automatic, preloaded transitions keep the loading bar hidden for up to one second. Repeated buffering/ready callbacks do not extend that deadline. The first video frame cancels the pending reveal; a ready audio-only source completes without waiting for a video frame. A long wait still reveals the bar even if track preparation reported ready before any video appeared. Playback errors cancel the delay and retain immediate error messages. Later rebuffering and ordinary/manual starts retain immediate feedback. Release and new loads remove pending reveals, and the hidden bar does not animate.

The native/Companion stop report is always retained. For a known finite, local, direct-play VideoFile without a live-stream handle, cleanup omits the redundant active-encoder DELETE. Unknown sources, disc types, live streams and non-direct playback retain cleanup, as do abandoned or failed negotiations. Jellyfin's [static streaming implementation](https://raw.githubusercontent.com/jellyfin/jellyfin/v12.4/Jellyfin.Api/Controllers/VideosController.cs) serves ordinary file sources without an encoder; DVD/Blu-ray and non-file paths require conservative handling.

## Terminal outro transitions

An active, automatically skipped outro that reaches the actual player duration can hand off directly to a completed next-episode preload when autoplay is enabled. The retained player is paused while negotiating its successor, avoiding the old seek-to-EOF buffering and renderer-drain wait. The selected candidate is captured once, so an expiring preload cannot change between the eligibility check and handoff.

The existing native/Companion stop pipeline receives the same end position that the previous seek-to-end path would have produced. That override is consumed once and cannot become the next episode's resume position. No separate watched action or global completion override is introduced. Companion rules continue to govern watched state.

Outros ending before the file end (including content after credits), manual/nonautomatic skips, movies, unseekable/unknown-duration sources, disabled autoplay, absent preloads and final episodes keep their existing behavior. A separate full-transition clock starts at a terminal outro or Next action, before old-file seeking, lookup and cleanup, rather than measuring only the new source's startup.

## Initial intro handling

Segment metadata is loaded concurrently with actual-start metadata/negotiation on the existing I/O pool, using a bounded optional request and the existing cached fallback. It is not fetched a second time after player preparation. Segment arrival, timeline changes and READY events trigger immediate checks rather than waiting solely for the periodic segment tick.

For preloaded direct-play episodes, an active automatically skipped intro may seek before the first frame once the new source's own timeline reports a positive duration and seekability. The retained old player's timeline is excluded by a prepared-generation fence. The first-episode intro exception, manual skip offers, cold-open content before later intros and safeguards for unknown/unseekable sources remain in force. Existing segment IDs prevent duplicate seeks. Fatal/stopped/ended player states reject late startup-seek attempts. A short automatic intro seek shares the original one-second loading-bar deadline even if an earlier picture arrived; readiness and first-frame callbacks cannot hide an ongoing long intro seek. Later intros retain immediate rebuffer feedback.

Diagnostics record intro-seek readiness and, for intros covering the requested start position, the full transition through that readiness (excluding intentionally played cold opens), plus cache/local and network bytes transferred during the seek. Preload status exposes the intro interval and head/tail byte budgets. Missing source runtime can use the item's runtime to size an approximate preload; playback seeks still require the actual prepared timeline. These measurements distinguish a fast first frame from later intro-related buffering.

## Startup profiling

When local diagnostics are enabled, a numeric startup trace records the first data-source opening, first transferred bytes (cache/local or network), track discovery, audio/video format callbacks, decoder initialization and readiness. It compares Media3's actual first-frame timestamp with delivery of the callback on the app thread, so UI scheduling delay is not mistaken for decoding or network latency. Decoder reuse/discard flags and video dimensions help explain format-dependent restarts.

The trace uses existing Media3 transfer/analytics callbacks, stops observing transfers after the first frame and performs no periodic sampling. It stores no URI, media title, account, item identifier or audio/video samples. Disabled diagnostics leave the data-source factory unwrapped. Later seeks or format changes do not replace the first startup milestones. This instrumentation provides evidence for further optimization; it does not lower buffer thresholds or force decoder retention.

The restricted activity dump also retains the last eight startup traces in memory, including checkpoints after metadata, negotiation, Companion preparation, data-source creation and player preparation. It records local/network bytes before the first frame and the complete transition time from the previous episode. This makes an intermittent slow handoff inspectable after later transitions without enabling continuous logging. The history ends with the player activity and remains hidden when diagnostics are disabled.

Additional checkpoints separate stream-URI construction, library metadata persistence, cache revision generation, cache-length validation and data-source factory creation. These record monotonic numeric timestamps only when diagnostics are enabled, with no change to startup ordering or extra network requests.

Startup metadata is copied on the existing background startup worker. After the UI generation check accepts that startup, its detached snapshot is queued on the existing single cache writer, before any subsequent stop snapshot can be queued by that UI thread. Playback preparation does not wait for SQLite persistence. Superseded startups and failures before acceptance do not enqueue stale snapshots; clearing the cache retains the existing retired-writer fence. Cache-write failures do not prevent playback. The trace distinguishes snapshot creation, queue submission and actual write completion, which may occur after the first frame. Tests cover a blocked writer, subsequent stop/watched state, detached mutable JSON, account isolation and retired caches.

Audio traces retain the actual Media3 reuse result and discard-reason mask, current/previous sample rate, channel count and maximum compressed packet size, and whether initialization data changed. Encoding and decoder family are numeric; labels, initialization bytes and decoder names are not retained. A missing evaluation remains unknown rather than being classified as compatible. These diagnostics do not override the [Media3 1.8.0 compatibility rules](https://github.com/androidx/media/blob/1.8.0/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/mediacodec/MediaCodecInfo.java), including the Opus flush workaround.

## Bounded decoder input reserve

Direct-play episodes with autoplay and next-episode preloading enabled can reserve compressed H.264 input capacity when configuring their sole video decoder. For known dimensions up to Full HD, Lowfin uses Media3's codec-specific input estimate, adding at most 1 MiB per input buffer and never raising the requested size above 2 MiB. Existing larger capacities are preserved. Unknown sizes, secure/DRM formats, other codecs and insufficient heap/system memory retain Media3's original size. The limits concern compressed input buffers, not the decoder's total native memory use.

This changes configuration capacity, not the codec reuse decision: resolution, codec compatibility and all other reuse checks still apply. A larger successor packet can still require a decoder restart. A video decoder initialization failure after actually increasing capacity triggers one retry with standard capacity for the remainder of that player activity. Other error fallbacks are retained. Live TV, HLS, movies and disabled preloading retain the ordinary renderer path; installed video extensions also retain upstream renderer selection. Restricted diagnostics expose baseline/configured bytes and whether the reserve was disabled by a fallback.

## Local diagnostics

When local diagnostics are enabled, query the existing restricted activity dump with `--lowfin-preload`. It exposes numeric running/ready state, transferred bytes, budget, attempt count, handoff state, player reuse state and actual cached playback bytes. It contains no media titles, account IDs, paths, URLs or credentials. A positive cached-playback-byte counter after transition proves cache reads; the handoff flag alone does not.

Regression tests cover limits, outro timing, insufficient current buffering, authoritative next-episode selection, source isolation, read-only negotiation, bounded range validation, cancellation, disabled caching and complete later playback from partially cached files. Device playback transitions remain subject to owner testing.

The implementation uses the supported [Media3 media-source/playlist APIs](https://developer.android.com/media/media3/exoplayer/playlists). It does not enable decoder prewarming or queue speculative playback sessions.

## Preparing the next MP4's tracks

With a completed local MP4 disk preload, Lowfin can prepare one `PreloadMediaSource` during the final 20–5 seconds before the effective end. It uses the actual player's playback loop, renderer capabilities and allocator, plus a separate track selector. No second player or decoder is created. The target is track selection only, not a duration of extra buffered playback. At least ten seconds of current buffering, 48 MiB of heap headroom and 64 MiB above Android's system threshold are required; video effects and enabled default subtitles retain the ordinary path.

Speculative reads are cache-only and capped at 8 MiB. Preparation has a five-second timeout; a ready source expires after 30 seconds if unused. Missing ranges, pressure, rebuffering, source changes, stopping and leaving the player cancel preparation. A failed or unavailable preparation falls back to disk preloading and normal source creation.

For MP4 files, the disk preload also locates the top-level `moov` index using at most twelve bounded header reads. Declared media payloads are skipped rather than scanned. An index of at most 8 MiB is cached within the existing overall byte and time limits; space for it is reserved from the video head/tail budget. This covers indexes extending beyond the fixed tail range. Unsupported layouts, oversized indexes and unsuccessful reads retain the ordinary fallback. The media extractor and its duration/seeking logic are unchanged. Restricted diagnostics expose index size/readiness and distinguish missing cached ranges from the speculative read limit.

A synthetic large-tail-index regression compares both paths: head/tail alone cannot prepare tracks without a cache miss, while index-aware preloading prepares them without another HTTP request or starting playback.

Fresh PlaybackInfo and Companion preparation still run at the real start. The prepared source is accepted once only if the existing player is retained and account scope, item, source fingerprint and position zero match. Cache-length validation failures and changed playback requirements retain normal source creation. After acceptance, network cache misses use the freshly negotiated playback URI. Speculative ownership is retired only after the actual media period has been bound, leaving that period alive for playback. Existing error recovery retains the one-time full player rebuild.

Restricted diagnostics expose `nextSourcePreparation` with readiness, read bytes and preparation duration, and `preparedSourceUsed` after a successful handoff. Tests cover no speculative HTTP, read limits, identity/revision isolation, cached AAC/Opus files with multiple audio tracks, transfer of track groups and safe release while the actual period remains active.

When diagnostics are enabled, a bounded decision history records why preparation was deferred or attempted, including buffer/heap/system headroom and candidate availability. It survives the next handoff as `previousSourcePreparation`, so skipped preparation remains explainable after the source is cleared. Setup failures include exception type and method symbols only, without exception messages or source paths. MP4-family detection accepts normalized names and comma-separated probe aliases, with a fallback from a blank source container to the item's container.

## Interrupted preloads and file length

A validated bounded response confirms the whole-file byte length before the first cache write. If cancellation preserves only a partial head, later playback still receives a finite input length; timestamp extractors can inspect the tail and discover duration and seeking normally. Runtime is not fabricated from server metadata.

For entries created before this fix, actual startup checks local cache metadata against the freshly negotiated source size. Only an existing unknown/mismatched entry triggers an authenticated, nonredirecting `bytes=0-0` request to the server's finite static file route. Its response must confirm the expected total length before metadata is repaired. Healthy entries and absent/disabled caches cause no validation request. The check runs on the existing background startup worker with a five-second upper limit. If validation fails, that playback uses the ordinary uncached source; existing cached data is retained. Live, HLS and disc playback do not use this repair path.

Regression coverage includes cancelled partial writes, legacy-length recovery, cache reuse and tail seeking after repair, incorrect totals, unsupported ranges, external origins and cache-disabled paths.

## Stop at season boundaries

The series detail page's **Series autoplay** dialog offers **Stop autoplay at the end of a season**, off by default. It affects automatic transitions, including terminal-outro and preloaded handoffs. Manual Next and manually starting another season remain available. Preloading also respects the boundary. Season IDs take precedence over season numbers; if a chosen stop rule cannot confirm the same season, automatic playback stops conservatively.

A compatible Companion advertises `seriesPlayback` and stores the preference per authenticated user and visible series. Lowfin reads it in parallel with playback startup and waits for that result before an automatic transition if necessary. Temporary read failures retain the last confirmed choice; failed remote writes show an error without changing the saved local choice. Older/absent plugins use account-scoped local settings. No existing choice is silently uploaded to override a server preference.

The setting does not activate completion/resume rules or modify Jellyfin user data. Other clients are unaffected. The server endpoints `GET/PUT /Lowfin/Companion/v1/series/{seriesId}/playback` use a separate revision-checked preference record; PUT accepts `expectedRevision` and `stopAtSeasonEnd`.
