# Roadmap

Maintain low-end Android TV performance, remote navigation, optional Companion integration, accessible settings and privacy-safe releases. Preserve compatibility, persistent caches and existing playback behavior.

## Playback-speed synchronization (released in Lowfin 1.8 / Companion 0.8.3)

- Store the global playback speed in Companion per authenticated Jellyfin user and synchronize it across Lowfin devices through the existing Settings → Playback option.
- Preserve the local setting as a fallback when a compatible Companion is unavailable. Keep the 1.00× default, pitch preservation and normal-speed Live TV behavior.

## Shared cache and multi-user accounts (Lowfin 1.8)

- Shared media metadata and artwork per Jellyfin server across local Lowfin users, with incremental migration of existing caches. Track visible libraries and Jellyfin user data (resume position, watched state and favorites) per user; newly granted libraries reuse already cached metadata after access is confirmed. Shared entries and artwork remain while another saved account references them.
- Keep encrypted, previously authenticated Jellyfin accounts on the device and provide a remote-friendly account switcher with profile images in the sidebar. Account switching must not send a server logout or mix account-scoped state.

## Cache deletion reconciliation (local testing)

- Validate cached IDs after Companion resets/history gaps and once for existing caches, preserving healthy metadata/artwork without a full baseline.
- Require individual 404 confirmation, persist progress and deletion cleanup, and fence late responses/downloads.
- Remove stale snapshots/ratings and owned artwork, retaining shared images and normal playback.
- Bound maintenance work with indexed provider deletions, a transaction-safe tombstone memo, compact cleanup records and coalesced artwork sweeps.

## Per-series season-end autoplay (local testing)

- Add an optional stop at season boundaries, including preloaded/outro handoffs, while preserving manual Next and normal completion reporting.
- Store choices per user/series in Companion with visibility checks and optimistic concurrency; retain account-scoped local preferences without a compatible plugin.

## Next-episode disk preloading (local testing)

- Prefetch bounded file-start and file-index ranges shortly before the next episode, without a second player or decoder.
- Retain the ended player for compatible automatic handoffs, with source-scoped listeners/calibration and a full-rebuild fallback; preserve completed preloads across resource-pressure notifications.
- Overlap fresh Companion checks with actual-start metadata/negotiation for fixed-position restarts, while keeping prior reports ordered and normal resume authoritative.
- Avoid loading-bar flashes on short automatic handoffs while retaining a timed reveal, immediate error/rebuffer feedback and cancellation. Omit only proven unnecessary encoder-cleanup requests.
- Profile first data, track/format discovery, decoder initialization and render/callback timestamps before changing further buffer or decoder policies.
- Bypass terminal-outro EOF seeks only with a ready successor and normal stop semantics; preserve post-credit content and measure the complete user-visible transition.
- Load segments in parallel and handle initial intros from the new prepared timeline, preserving premiere exceptions and cold opens. Measure intro-related network/cache transfers and content readiness separately from the first frame.
- Preserve verified file lengths across cancelled preloads; repair legacy partial-cache entries on demand and bypass unverified entries without deleting the cache.
- Verify range reuse, cancellation, cache limits and real episode transitions on low-end devices. Decoder initialization and actual playback negotiation still occur at handoff; gapless playback is not guaranteed.

## Companion index efficiency (Companion 0.8)

- Reuse unchanged media facts and per-user container summaries; batch native permission-scoped episode queries and update affected parents only.
- Coalesce duplicate metadata deliveries while preserving durable history, image changes and cursor reset behavior.
- Verify warm scans, access changes, events during scans, unavailable media and unchanged loudness profiles with regression and isolated-server tests. Verified with regression tests, isolated-server checks and owner production-library testing.

## Audio loudness (Lowfin 1.6 / Companion 0.8)

- Implement server-side per-source/per-audio-track measurement and a persistent, fingerprint-validated cache.
- Run through Jellyfin's scheduled-task manager, automatically on new/changed media and manually on demand; retain daily reconciliation and cancellation.
- Integrate default-on medium-strength local PCM leveling and track-aware background calibration without delaying playback.
- Verify multiple tracks/versions, interruption, file replacement, invalid data, channel linking, peak limiting and seek reset. Verified with regression tests, owner playback testing and on-device calibration diagnostics.
- Live TV: evaluate local real-time leveling separately. Do not pre-scan or persist whole-program measurements for endless channel streams.
