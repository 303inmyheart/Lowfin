# Changelog

## 1.7

- Release Android build 117 after owner testing, with English/German controls, the existing update-compatible signing certificate and diagnostics disabled by default in public builds.

- Preserve the validated full file length before writing speculative cache data, so cancelled next-episode preloads cannot leave playback without duration or seeking. Repair older affected entries with a bounded authenticated one-byte range check; retain cached data and bypass it for that playback if validation is unavailable.

- Fetch segment metadata concurrently and apply active segments immediately on metadata/timeline/READY events. Allow initial intro seeks for preloaded direct-play episodes only after the new source has a real seekable timeline. Retain premiere/manual-skip rules, cold opens and unknown-duration guards; diagnose intro readiness and cache misses separately from the first frame. Use item runtime for approximate intro preloading when source runtime is absent.

- Bypass seek-to-EOF buffering for automatically skipped terminal episode outros when a successor is fully preloaded. Preserve normal native/Companion stop reporting at the equivalent end position, pause the retained player during handoff and keep post-credit content and fallback paths intact. Measure full transitions from the outro/Next action as well as new-source startup.

- Add diagnostics-only numeric startup milestones for first file/cache data, track/format discovery, decoder initialization and actual first-frame rendering versus UI callback delivery. Preserve first-start facts, exclude identifiers/URLs and leave buffering/decoder policies unchanged.

- Hide loading-bar flashes during short automatic, preloaded episode handoffs; reveal after one second if no first frame arrives. Keep immediate error/rebuffer feedback and cancel stale callbacks. Omit redundant encoder cleanup only for positively identified finite local direct-play video files; retain stop reporting and conservative cleanup for other paths.

- Overlap fresh Companion preparation with metadata and PlaybackInfo during actual starts of explicitly restarted, preloaded episodes. Preserve previous-report ordering and authoritative resume decisions, join before playback, and cancel abandoned queued preparation without interrupting reports.

- Retain the single ended player for compatible automatic, preloaded episode transitions. Replace its source without accumulating items or listeners, refresh audio calibration/track selection, and retry once with a fresh player on reuse failure. Preserve completed preloads across resource-pressure notifications while cancelling incomplete downloads. Keep all playback/rebuffer thresholds unchanged.

- Add bounded next-episode disk preloading for direct-play files. Offer 15/30/60-second targets (30 by default), capped at 32 MiB and one eighth of the video cache. Cancel on buffering or resource pressure, validate byte ranges and isolate source revisions. Keep a single player and normal playback reporting.

## 1.6.1

- Prevent provisional, zero-width and narrow rating measurements from permanently inflating the detail/screen-saver layout. Measure unconstrained rows at their natural width and retain hidden-rating spacing only for the same final width.

- Keep rapid library Continue Watching navigation on its logical card while rows scroll, recycle or refresh. Gate header focus behind a fresh deliberate Up press, preserve pending targets, consume confirmation during transitions and retain access to headers in empty libraries.

- Replace the library-only started-episodes grid with a Continue Watching tab containing separate Resume and Next Up shelves. Keep library filters, caches, More pages and remembered positions independent of home exclusions and home-row switches.
- Hide rating values, provider icons and placeholders when no configured local or authorized Companion provider can supply them. Retain cached scores and layout space, including detail/screensaver height and fixed banner/feature-shelf slot geometry.

## 1.6

- Release Android build 114 with the existing signing identity, English/German UI and diagnostics disabled by default in public builds. Add opt-in numeric audio diagnostics to verify Companion calibration and PCM processing without exposing media or account information.

- Preselect a visible manual Intro Skip offer while player controls are hidden. OK skips immediately without pausing or opening controls; consume held repeats and release, revalidate the segment before seeking, and preserve confirmation behavior in open controls.
- Explain unsuccessful TS timestamp discovery once per media playback in a native, dismissible English/German notice. Distinguish unknown stream length, exhausted search budget and unusable timing; suggest the existing server playback option without switching automatically.
- Adapt finite transport-stream timestamp discovery from Media3's normal window through 512 KiB, 2 MiB and at most 4 MiB only when duration is missing, including files mislabeled as MP4. Never retry unknown-length inputs, network failures or streams that have emitted samples. Keep missing timestamps unseekable and guard manual skip/chapter seeks. Cover varied tails, missing PCRs and the retry limit with synthetic regression fixtures.
- Restore duration detection and seeking for file-based transport streams with long audio-only tails, including streams mislabeled as MP4. Retain Live TV behavior. Prevent automatic segment skips and manual seek actions from resetting unseekable sources to the beginning.

- Add default-on, medium-strength local PCM volume leveling for file playback, with linked peak limiting, optional strength/off controls and asynchronous per-track Companion calibration. Keep Live TV unchanged.
- Match measurements to media source, embedded audio track and stereo/native processing profile; use local leveling when calibration is absent or ambiguous. Preserve ordinary playback reporting and avoid startup waits.

## 1.5.3

- Restore the selected home shelf directly when returning from media details or More, without animating from the top through preceding rows. Keep ordinary D-pad scrolling animations enabled.

- Read related local rating-cache entries together, skip identical permanent-score writes and persist newly fetched cache/provider values in one transaction. Retain legacy-cache repair, provider selections and uncached episode ratings.

## 1.5.2

- Keep the picked row visible while reordering long settings lists, including movement back upwards and cancelling the current move.
- Share this behavior across home rows, sidebar shortcuts and server-backed library ordering. Avoid redundant row layout requests and repeated child-index scans while moving entries.

- Reuse the sidebar order editor for home rows: pick up with OK, move with Up/Down and drop with OK. Save once when finished; Back cancels the current move and disabled rows retain their saved positions.

- Avoid rebinding library cards for changes to invisible playback metadata. Keep held confirm gestures intact during those refreshes and resolve clicks/context actions against the latest list snapshot; retain full updates for artwork, progress and season counts.

- Add default-on, account-scoped recently-added feature shelves for each video library, with descriptions and ratings, individual library switches and stable freely configurable home ordering. Group added episodes/seasons into series, batch missing metadata and keep bounded background refreshes behind Continue watching/Next up.

## 1.5.1

- Show movie genres alongside the year in the player, centered beneath the proportionally scaled logo. Bound long metadata to three lines and retain the existing episode caption and Live TV layout.

- Prioritize fresh Continue watching and Next up before recommendation/genre work and secondary home-cache writes; coalesce in-flight home refreshes and release deferred work even after a failed primary request. Keep the hourly launcher job idempotent with a bounded flex window instead of starting a duplicate refresh at app launch. Add numeric startup-overlay completion diagnostics.

- Compare native progress columns before reconciling inactive Companion resume states; skip unchanged metadata JSON rewrites while retaining revision/sequence fences, visibility updates and genuine progress resets.

- Disable video stream copy for explicit file-playback server recovery so a rejected decoder bitstream is actually re-encoded instead of merely remuxed into HLS. Preserve ordinary direct playback and Live TV negotiation.

- Focus interactive custom-dialog content after its first layout so weighted letter grids do not initially select an invisible scroll container; preserve an already selected input/control.

- Cache the discovery banner’s static information separately from its animated, color-filtered backdrop while visible; release both bounded graphics layers when inactive and avoid oversized textures.

- Ask newly configured installations whether to enable library precaching after sign-in. Block automatic full and Companion-driven precaching until a choice is made; preserve existing installations and allow later changes in Library and cache settings.

## 1.5 — FIRE OS FIX

**FIRE OS FIX:** Fix stale/flashing focus outlines, inconsistent or clipped dialogs, switch rendering and in-app update signature checks on older Fire TV / Fire OS devices.

- Reuse memoized artwork disk hashes from immutable image identities before building full URLs, preserving existing cache filenames, tag invalidation and fallback rules. Skip unchanged home/cast card text and accessibility-description writes during rebinding.

- Redraw the window during short focus animations and optional border pulses on legacy TV renderers to clear stale focus pixels. Reset cancelled transforms, alpha and pressed state when recycling media/cast cards.

- Keep the departing feature shelf visible while scrolling back to the paired Continue watching/Next up viewport, hiding it only after the transition settles.

- Focus Continue watching during the paired-shelf scroll rather than waiting for deceleration to finish. Fit all feature-row rating providers into one line using proportional text, icon and spacing sizes when required by the available display width; retain stable cached-score slots.

- Restore a home shelf’s horizontal selection directly during vertical navigation; retain animated scrolling for deliberate Left/Right input and reset unremembered recycled row offsets.

- Use the same bounded Lowfin dialog frame for custom controls, selection lists and messages on older TV frameworks, removing manufacturer-specific panel decorations while preserving selection, input and action callbacks. Clear inherited action-button width constraints, weights and margins.

- Begin home scroll animations after the destination viewport has been laid out when switching between banner, paired shelves and recommendation viewports, avoiding an old-size scroll followed by a reverse correction. Normalize custom-content dialog layout on older TV frameworks with bounded title/body/actions, retaining native controls and callbacks.

- Center the adjacent Continue watching and Next up shelves as a two-row home viewport after leaving the discovery banner, preserving row/card navigation and saved custom ordering. Hide other home shelves in this viewport and derive its height from measured rows. Retire cached card focus shapes on older Android renderers and suppress redundant native focus highlights for custom cards/banner.

- Keep complete dashboard message/header text without ellipses or protocol truncation, with a bounded automatically scrolling reading area (page advances when animations are off). Consume the full OK/Enter press, repeats and release to dismiss only the notice, including over native Lowfin dialogs.

- Lower only the active player audio to 25% for three seconds when a dashboard notification cue starts, then restore its previous level. Keep mute/user volume changes, repeated messages, player replacement and shutdown safe. Scale notice display time with word/character count (4–60 seconds), treating an explicit server timeout as a minimum within that cap.

- Play the optional dashboard notification cue from a bundled short audio sample through the TV media output, without audio-focus requests or volume changes. Allow time for asynchronous loading and output buffering instead of releasing a system tone immediately.

- Keep native switch semantics with explicitly drawn, accent-aware indicators and unclipped focus outlines in Fire OS dialogs; retain start-aligned switch labels. Restore stored metadata/artwork counts and database/artwork/total sizes in Library and cache without rescanning covers; disable Stop preloading when no preload is running.

- Display Jellyfin dashboard messages as a compact native Lowfin notice in the upper corner, both while browsing and during playback. Preserve D-pad focus and playback, bound long text/display times, replace older notices, and clean up on leaving the screen. Add a quiet optional notification tone, off by default, under Appearance → Dashboard notifications with English/German text.

- Support Jellyfin dashboard pause, resume and stop through the authenticated playback-session WebSocket, with keep-alives, reconnects and lifecycle cleanup. Show season artwork and any season overview above the episode grid.
- Retire old sidebar focus shapes and native button elevation animations on focus changes to avoid stale outline fragments on older Fire OS renderers.
- Accept verified legacy archive signer information on Fire OS builds that omit modern SigningInfo, retaining exact signer, checksum, package and version validation.

## 1.4

- Anonymize repository/test documentation and source archives, retire internal diagnostics and the obsolete drawer screenshot, preserve the release APK/signature, and add publication privacy checks.

- Publish version 1.4 (internal build 109) from a manually triggered GitHub Actions release build, with the existing signing identity, public diagnostics default off, APK checksum and updater metadata. Add a seven-screen README showcase. Avoid unchanged library-card title, subtitle and accessibility-description writes.

- Restore initial home spacing below the banner so the second shelf heading stays outside the viewport while the first media card remains fully visible in HD/4K. Avoid redundant shelf text writes and layout-parameter submissions when dimensions are unchanged. Prepare local device screenshots and a showcase gallery for later publication.

- Integrate detail ratings as transparent metadata groups: muted provider labels, larger values and fine separators replace individual chips, while all providers remain in one horizontal row. Spread reserved banner rating slots across the exact description width without stretching text/icons or shifting slots as scores load.

- Remove the redundant home-page heading and its spacer. Use compact provider ratings in media details to retain a single row, preserving provider labels, icons, values and display preferences.

- Integrate detail actions with quieter translucent accent surfaces, centered icon/label groups and a clear high-contrast Play/Resume focus. Unify ratings across details, the home banner and feature rows with subtle borderless surfaces, keeping provider icons, values and reserved-row geometry.
- Preserve the last committed media identity when a scrolling library layout temporarily focuses the RecyclerView itself; keep the selected column instead of accepting Android’s geometric fallback. Add numeric bounded grid-key/target/focus diagnostics.

- Keep a logical library-grid span anchor through rapid/offscreen navigation, pending adapter positions and shortened final rows. Fence pending targets by stable media IDs, preserve existing footer/header return paths and prevent confirmation from activating an unavailable old card. Retire delayed entry-focus actions after deliberate navigation.
- Restyle series controls as compact native tabs with an accent underline and the letter shortcut as a quiet vector/text control. Keep the library title and both series tabs in the started-episode view; provide explicit header directions and restore all required focus flags when enabling the controls.

- Reduce repeated EPG presence requests by checking remaining channels together, with bounded probes, cancellation and explicit handling of incomplete responses. Batch unchanged library freshness updates within the existing transaction, preserving rich metadata, ordering and rollback. Parse guide programme dates once before sorting and reuse them during focus/current-programme coloring.

- Replace bulky Previous/Next page buttons throughout media lists, libraries and programme dialogs with centered compact accent chevrons, a quiet page number and accessible button names. Keep valid-direction visibility and remote/grid return focus.
- Add native seekbars for TV guide channels per page (10–50, default 25) and library/episode entries per page (50–150, default 60). Single presses move one unit; sustained input is rate-limited and accelerates in stages, resetting on release, focus loss or direction change. Save commits; Cancel preserves the existing setting.
- Recycle TV guide rows instead of inflating the whole chosen page. Keep temporal focus through offscreen/rapid navigation, and prepare channel timelines off the UI thread.
- Hide channels without current/upcoming guide data in the programme guide by default, with an opt-out in Live TV settings. Keep the ordinary tuner list complete and retain channels with temporary gaps in the selected window. Fill filtered pages, preserve lookahead/cursors and treat failed/truncated presence queries explicitly.
- Capture library page size per screen for consistent server/cache offsets, letter jumps, detail returns and size-scoped started-episode snapshots. Retain the saved media focus until refreshed server data has actually committed, while respecting subsequent user navigation.

- Add a TV guide button inside the existing Live TV channel screen. Open a native two-hour channel/programme grid with proportional time slots, seven-day date selection, current-time marker, descriptions and channel playback. Keep deterministic time-aligned D-pad navigation, bounded channel/programme requests, missing-data/retry handling, lifecycle cancellation and English/German text.

- Redesign settings submenus with category context on the left and compact, left-aligned native controls on the right. Group playback by video, audio, subtitles, episode skipping, player controls and buffers; separate cache cleanup, background work and launcher settings. Preserve values, native switches, provider artwork, focus pulse and nested scroll/focus restoration.
- Add Appearance → Sidebar layout with separate staged editors for menu entries and libraries. Menu order is stored per account/device; library order reads and writes Jellyfin's native per-user OrderedViews and follows server ordering in other clients. Keep hidden entries, unrelated fresh user configuration and GUID formats intact; detect stale orders/library changes and offer reload. Moving/canceling does not write to the server.
- Refresh library views on normal foreground/sidebar visits at most once a minute, avoid unchanged cache/launcher writes, and fence older responses after a saved order. Preserve the deferred direct-playback launch path. Restore sidebar focus by stable navigation/library IDs rather than translated or duplicate labels.
- Redesign the settings overview as a three-column category grid with twelve matching accent-colored vector icons. Preserve native submenus, first-open Home focus and exact category return focus. Bound D-pad navigation to rows/columns; open the sidebar only at the left edge and return to the same tile. Scale tiles/icons in HD and 4K, expose accessible grid coordinates, and retain existing animation/focus-pulse preferences.
- Wait for the first attached media card when an initial nonempty library result precedes its layout, rather than prematurely focusing the page controls. Preserve intentional navigation to the sidebar/pager and fence stale callbacks by screen generation.
- Add Settings → App updates with optional daily GitHub checks and notifications, manual checks, readable release notes, and separately initiated APK download/installation. Scheduled checks never download an APK or start installation. Verify checksum, package, Android compatibility, signer and a strictly newer internal version before installation; retain the Android confirmation fallback.
- Keep the manual update-check button focused while checking and on request failure; ignore repeated presses through the existing updater request guard. Use the public AndroidX TV notification extender for compatibility with older TVs.
- Prepare a local `update.json` sidecar for public release packaging so repeated display names still compare internal build numbers. No upload or GitHub workflow is started by preparing these files.
- Batch existing metadata reads in bounded groups of 64 during list writes, retaining per-item merge order for repeated IDs within/across batches, genre indexing and the atomic metadata/membership transaction.
- Retain pending home-row focus until vertical motion has settled, and recover an absent horizontal target only when scrolling is idle. This avoids losing the selection when replaced animations or row layouts detach the requested card.
- Commit refreshed library metadata and membership in one transaction instead of two, retaining persistence-before-display and existing cache/account guards. Record the persistence stage separately in optional diagnostics.
- Avoid redundant detail title, metadata, overview and play-count text writes during state refreshes; compute the selected statistics text once instead of briefly assigning the Jellyfin fallback before Tracearr text. Keep action rebuilding and focus/state handling unchanged.
- Open series cards from libraries, favorites and other lists on the series detail page first; seasons remain available through View seasons. Preserve direct playback actions and Back navigation.
- Exclude series-library tabs from automatic/rapid grid focus recovery alongside the letter shortcut. A deliberate Up from the first media row reaches the tabs; Down returns to the originating media column.
- Add optional, bounded in-memory diagnostics through Android's private ADB provider dump: load/queue/UI timings, HTTP durations/status codes, UI frame distributions, player events and executor/memory snapshots. Include English/German settings, clear/disable controls and no network listener or credential/media-title capture.
- Enable diagnostics by default in local builds and disable it by default in public builds using `lowfinPublicRelease=true`; retain explicit user preferences. Add a local public-release build script and apply the public default to manual CI builds.
- Move Favorites and Watch later above the libraries in the sidebar, preserving translations, focus restoration and consistent navigation spacing.

## 1.3

- Verify English coverage for all 473 English/German resources, conditional UI labels and translating settings helpers. English remains the default; add regressions for focus-pulse and Watch later/favorites labels. All 500 Android unit tests and release lint pass for the locally built release.
- Include the static ambient gradient in the existing home/detail backdrop layer, avoiding repeated full-screen shader work during foreground animations without allocating another layer. Retain normal rendering above 1080p and accent updates.
- Replace memory-cached artwork directly instead of clearing its drawable first; retain clearing for missing artwork and asynchronous loads.
- Exclude the letter shortcut from automatic library focus recovery and horizontal searches while cards are active; enable it only for a deliberate Up from the first row and disable it again on return.
- Add an optional accent-colored focus-outline pulse in Appearance, off by default and governed by UI animations. Only a visible focused control schedules work; focus loss, hidden/background windows and detachment stop it. Existing focus geometry and navigation are preserved.
- Reveal discovery-banner covers by symmetric center scaling and fading instead of upward movement; keep the pivot centered after resizing and preserve animation switches.
- Align banner ratings with the description column, retaining provider names/icons and readable values with slightly smaller text and padding. Preserve fixed slots, one row, HD/4K scaling and unchanged screensaver badge sizes.
- Skip unchanged banner text assignments and avoid replaying cover reveals on metadata-only refreshes.

- Resolve repeated launcher artwork once per publication, including failed lookups shared across preview rows and Watch Next. Retry failures in the next publication; image-tag changes and explicit cover-cache deletion invalidate the temporary results.
- Avoid a redundant filesystem file-type check when loading cached artwork. Existing size validation, HD fallback and access timestamps remain unchanged.

- Reuse the fully initialized SQLite database handle for reads, allowing its WAL connection pool to serve readers while metadata batches hold the helper monitor. Preserve lazy opening, writer serialization and close/reopen behavior; add blocked-monitor regression coverage.

- Prevent rapid/repeated vertical grid navigation from jumping to the letter shortcut. A deliberate Up at the top still opens it; Down returns to the originating column.

- Restrict Companion resume queries to indexed native candidates plus managed resume IDs before joining metadata. Device profiling measured a 6.3-second local candidate lookup; preserve visibility, sorting, pagination and library filters with differential and query-plan tests.

- Avoid temporary decimal strings when comparing same-type integral metadata values; retain mixed-number normalization, precision and invalid-number handling. Reuse the focus-animation interpolator and read its enable switches once per focus event.

- Show fresh Next Up results before writing their persistent cache; defer shelf snapshot writes to the cache worker. Resume retains its native-data write before Companion reconciliation to preserve watched/resume semantics.
- Reuse the current Companion capability probe during session validation instead of forcing a second discovery request alongside startup resume loading. Explicit settings refreshes still force discovery.
- Log home-shelf queue, network and reconciliation timings separately, without titles or credentials.

- Simplify opaque ambient-gradient rendering into separate color and grain passes, retaining the original composed path for alpha/filter effects. Device tracing identified synchronous GPU shader compilation blocking UI drawing. Preserve all eight patterns and fine dithering.

- Batch current-media lookups across the five Android TV recommendation rows, preserving row boundaries, duplicate media across channels, dynamic headings and missing-item fallbacks.
- Batch cached library-snapshot reads for Android TV publishing; retain library selections, round-robin mixing, media-type filtering and database fallback.
- Displayed version: 1.3; Android integer versionCode: 108. Includes all unpublished optimization rounds.
- Avoid duplicate base-channel updates in one Android TV publication. Preserve first-channel ordering, legacy role migration, dynamic names, external-title repair and channel IDs.
- Read cached Companion tag facts in bounded SQL batches instead of separate queries per fact. Keep existing account scope, metadata-generation fencing, persistence and missing-fact fallback.
- Add regressions for channel write counts/title repair and state reads across batches, accounts, duplicate/missing keys and parameterized SQL inputs.
- Avoid clearing and immediately restoring known Companion badges when rebinding the same cover. Recycled and invalidated items still clear stale badges.
- Avoid rewriting unchanged reserved rating placeholders during focus changes; preserve reserved sizes and stale-result guards.
- Reuse cover-overlay font metrics and the language-label validation pattern; avoid temporary HDR lookup lists.
- Add tests for redundant invalidations/text writes, recycled artwork, strict label validation and HDR/language filtering.

## 1.2.20

- Limit Companion cache-update notices to one per minute during sustained updates, accumulating the intervening entry counts. Metadata and artwork processing remain immediate.
- Preserve foreground, settings and account-lifecycle guards; test sustained bursts and disabling during the notification cooldown.

## 1.2.19

- Removed a remaining UI-thread wait on the Companion cover-tag persistence lock when an asynchronous batch completes. Retry deadlines carry their metadata generation so stale responses cannot delay updated tags.
- Added regression coverage for completion during blocked persistence and stale batch retries. Navigation stalls were confirmed in Android input logs; this fix does not establish that every stall has the same cause.

## 1.2.18

- Avoid rebuilding sidebar buttons for unchanged library and Live TV availability responses. Metadata/artwork changes still update home library cards; renamed/reordered libraries still refresh navigation.
- Render ordinary home descriptions without invoking the HTML parser; preserve formatting/entities/whitespace through a bounded formatted-text cache.
- Replace per-cover GUID regex compilation with equivalent allocation-light validation for cover tags and invalidation IDs.

## 1.2.17

- Replace the single current-programme popup with a compact channel programme guide on long OK: now and upcoming shows, local times and day headings.
- Open programme descriptions with OK and return to the selected row; load additional entries in bounded pages with correct Previous/Next visibility.
- Add refresh/retry controls, account/dialog lifecycle guards and English/German labels. The main Live TV page remains a channel list.

## 1.2.16

- Long-press a Live TV channel to show its currently airing programme, local start/end times, episode title and description in a native Lowfin dialog. Short press still starts playback.
- Hide the sidebar Live TV entry when the signed-in user has no available channels. Probe one channel in the background and retain the last successful result during temporary server failures.
- Add English/German loading, unavailable and empty-guide messages; preserve compact dialog sizing and scrolling.

## 1.2.15

- Add device-local frame-rate limits (automatic/30/60 FPS), audio channel limits (automatic/2.0/5.1/7.1) and trailer resolution selection. Stereo downmix retains priority.
- Add an independent subtitle language, configurable banner rotation/interval and seek step/hold acceleration. Seek button labels follow the selected step.
- Keep existing defaults and consistent settings control/helper spacing; include English and German labels.

## 1.2.14

- Display all Companion cover tag categories in compact, frame-aligned monochrome pills: resolution, HDR variants, 3D, video/audio formats and language/subtitle codes.
- Respect server tag selection, the local tag visibility switch and the local HDR setting. Dense tag lists use a bounded overflow indicator.
- Persist named tag facts independently of images and refresh them through existing Companion invalidations. Legacy Companion clients remain supported.

## 1.2.13

- Center the episode caption directly under the series logo in the player. Share a fixed 200 dp frame with proportional centered artwork and a centered title fallback; long captions can use two lines. Live TV and movie headers retain their existing layout.

- Complete English UI audit, including the season-number input hint; English remains the default with German selectable.
- Publish locally built releases without automatic push-triggered workflows. Companion source, changelog and Jellyfin update feed live in a separate repository.

## 1.2.12

- Keep cover-tag binding and request batching independent from background database persistence locks. Persist newly fetched tag facts in one transaction and avoid rewriting facts already read from disk.
- Replace the screensaver’s once-per-second polling with an idle-deadline timer; disabled and already-visible screensavers need no idle polling. Settings changes still take effect immediately.

## 1.2.11

- Removed the extra Jellyfin community/critic rating block from the screensaver. Only the existing external rating row remains, respecting the selected providers and visible ratings.

## 1.2.10

- Added local, accent-tinted vector icons to the genre overview, covering the genres inspected on the TV and their German/English aliases. No image requests or additional image cache are needed.
- Omitted the malformed `['Gaming']` tile from the overview while retaining the normal Gaming genre. Jellyfin metadata remains unchanged.
- Genre card focus, filtering, counts and navigation are preserved. The temporary same-signer genre diagnostic was removed from the TV after read-only inspection.

## 1.2.9

- Added an optional native in-app screensaver for movies and series: backdrop fades, slow zoom, proportional logos with title fallback, overview and ratings. Companion cover labels never appear.
- Screensaver settings include enable/disable, every idle delay from 1–20 minutes, slide interval and an independent account-scoped library selection. The TV stays awake only while the screensaver is visible; remote dismissal consumes the full key press and restores the previous focus. Playback and leaving the app stop the saver.
- Added independent account-scoped library selection for the home banner, including restricted offline fallback and invalidation of old banner history after a selection change.
- Unified settings spacing for controls, headings and helper text, removing duplicated legacy spacer Views.

## 1.2.8

- Fixed random movie window shrinking again when shared dialog styling ran on attachment. Its explicit width now survives styling and content fitting.
- Expanded the window to a moderate 660 dp bounded by display width with 24 dp side margins, with larger reel titles, accent heading and a softly illuminated selection band.
- Added a regression test that opens the actual styled dialog and verifies its width after attachment.

## Companion 0.5.1

- Fixed cover-index scheduled task showing 0% until completion. Added progress for scan, per-user summaries and persistence, plus progress while waiting for an active background rebuild.
- Added start/completion/cancellation/error logs and 15-second diagnostic phase/counter logs; dashboard status includes the current phase and counters.
- 78 Companion tests passed, including progress publication and concurrent rebuild regression coverage.

## 1.2.7

- Redesigned the random movie animation with a wider, screen-bounded window, larger titles, soft accent selection and a restrained winner reveal. The selected movie can use two title lines. Duration, cancellation and automatic detail navigation remain unchanged.

## 1.2.6 / Companion 0.5.0

- Add a persistent server-side DVD/5.1/HDR fact index and user-scoped series/season DVD summaries. Serve indexed values instead of computing them on client requests.
- Update affected entries from Jellyfin events and reconcile every 24 hours through a registered scheduled task; expose index timestamps/status in the plugin dashboard.
- Draw an optional HDR badge only when HDR playback is enabled on that Lowfin device. Keep episode ratings uncached and preserve source images/cover files.
- Retry pending initial index results automatically without persisting unknown values as zero; extend tag metadata to HDR without rebuilding artwork.
- Preserve the remembered home card when metadata refreshes a restored shelf before it reacquires focus.


## 1.2.5 / Companion 0.4.1

- Show the release year with runtime and genres in the discovery banner.
- Display episode-specific IMDb/OMDb and TMDB scores on episode details, with fresh on-demand requests and no memory/disk rating cache. Keep movie/series caching unchanged.
- Show DVD on series/season covers when a strict majority of available episodes is SD/DVD resolution. Use user-scoped database counts and invalidate parent tag facts on episode metadata delivery.


## 1.2.4

- Align the home discovery banner with the full shelf content width.
- Give banner ratings a dedicated full-width bottom row at their original size; extend the overview to four lines. Preserve poster proportions, controls and rating cache behavior.


## 1.2.3 / Companion 0.4.0

- Add optional DVD (SD/DVD resolution) and 5.1 (six-channel audio track) tags controlled by the Companion dashboard and a per-TV Appearance switch.
- Draw the minimalist transparent tags in native artwork-frame coordinates, retaining visibility when 4:3 episode images crop to 16:9 and scaling with HD/4K UI density.
- Batch authenticated tag facts only for requested media, cache them per account, invalidate on plugin metadata delivery and reject stale results/recycled-view callbacks. Preserve original image URLs and artwork cache.


## 1.2.2

- Use the existing monochrome MDBList provider vector in the shared rating badge renderer. Display it in the discovery banner, genre and watched-film recommendation shelves, and detail pages; preserve proportional icon fitting and reserved score widths.

## 1.2.1

- Add runtime and up to three genres beneath the discovery-banner identity, and compact provider-icon rating badges below its synopsis. Reuse existing source switches, optional Companion providers and the persistent on-demand rating cache. Reserve badge widths to keep the layout stable while scores arrive; omit unavailable facts and disabled rating sources.
- Remove the visible previous/next/OK hint while retaining its accessibility description and all native remote controls. Keep proportional poster/logo frames. Debounce banner rating work until visible, cancel queued work on hide/detach and reject late callbacks after hiding or switching films. Existing non-banner rating layouts remain unchanged.

## 1.2.0

- Show only the existing animated Lowfin logo during startup; remove its status caption and extra wrapper. Preserve fresh Resume/Next Up readiness, the optional switch, remote dismissal and bounded offline fallback.
- Refresh identical media metadata by updating its freshness stamp only, preserving JSON, row identity, genre membership and detail data instead of replacing every item/index. Compare all incoming fields including nested playback changes and explicit nulls; retain partial-DTO merge semantics and ignore local Companion decoration.
- Batch restored home-row metadata lookups across shelves, deduplicating IDs while preserving row/card order, missing-item fallbacks, account scope, fresh-response guards and selected focus.
- Batch Companion resume reconciliation for native/cached candidates after accepting current state. Preserve plugin ordering, missing native-item decoration, manual fences, watched visibility and selected-library isolation. No playback-report or server API changes.
- Check baseline existence with SELECT 1 LIMIT 1 instead of counting the complete library on every incremental cycle; skip home-snapshot parsing for empty journal batches that only advance the cursor. Keep cache completion, history-gap behavior and persistent artwork intact.
- Snapshot artwork timestamps once before eviction sorting, preserving stable oldest-first order and existing size/clear guards. Reuse the static hash alphabet; leave cache keys and limits unchanged.

## 1.1.3

- Add an optional native movie-discovery home banner with backdrop, fitted logo/title, 2:3 poster, overview, 15-second rotation and a bounded 20-movie history. Left/right browse; OK opens details. Reorder it with existing home shelves. Pause rotation/zoom offscreen and respect the animation switch; reuse existing authenticated image and metadata caches. Disabled by default.
- Keep banner poster drawables fully opaque while animating View opacity; verify actual artwork pixels as well as download completion.
- Add a reversible startup-logo option under Appearance, enabled by default. Wait for fresh Continue Watching and Next Up responses plus visible shelf artwork, rather than accepting cached rows alone. Keep underlying loading concurrent, preserve initial card focus and avoid replaying on detail returns. Allow remote dismissal and a 15-second offline/error fallback.

## 1.1.2

- Add an opt-in Prevent sleep during precache switch under Library and Cache. Keep the foreground UI awake only during a full precache or active incremental artwork work; release afterward and preserve player-owned wake behavior. No new permission or global TV setting changes.
- Restore the home shelf, selected media or More card and horizontal layout after returning from details/list views. Keep prior genre/recommendation selections on immediate return instead of randomizing them again; continue fresh Resume/Next Up loading and ID-based selection recovery when their ordering changes. Store data/layout state without retaining old view hierarchies.

## 1.1.1

- Refresh Continue Watching and Next Up concurrently on two reserved workers so a slow resume/Companion response or busy recommendation workers do not delay the other shelf. Preserve cached rows, Companion rules, account/screen guards and launcher publishing.
- Add a reversible plugin update notification switch under Library and Cache, enabled by default and shown only with incremental Companion support. Notify only for committed new plugin batches, group nearby deliveries, suppress empty/reset/baseline checks and discard notices on backgrounding, account retirement or disablement. Image information announcements do not claim completed artwork downloads.

## 1.1.0

- Let detail actions share the full content-grid width evenly while keeping compact height, spacing and bounded remote navigation; all available actions stay in one row.

- Reuse the start page’s resume/next-up/recommendation/view snapshots for launcher publication instead of fetching them a second time. Keep independent hourly launcher refreshes and dynamic channel-name notifications; remove the unused recently-added fetch.
- Batch launcher and watch-later metadata lookups in groups of 128; preserve order, missing-item fallbacks, account scope and Companion decoration.
- Avoid a redundant Companion capability request when the persistent playback outbox is empty. Pending-report replay, normal discovery and playback ordering remain intact.
- Format ordinary rating scores without per-badge Formatter/ICU initialization, preserving decimal rounding, scales and existing display strings.
- Reuse unchanged accent gradients, artwork card backgrounds, actor focus rings and arrow paths; retain color rotation and transparent live-TV artwork. Shelf progress bars no longer inflate an unused animated spinner.
- Add bounded startup main-loop sampling in the separate diagnostic APK. Document variable Android renderer waits without claiming they are fixed.

## 1.0.9

- Compare complete library metadata directly instead of serializing full JSON snapshots. Retain nested playback fields, ordered arrays, null distinctions and large-integer precision. Ignore object key order to avoid unnecessary updates.
- Reuse home comparison field lists and compare nested presentation metadata without JSON serialization.

## 1.0.8

- Reuse unchanged detail-rating badge views, icons and backgrounds; keep existing same-item scores visible during refresh, update changed/missing/provider-selected values, and retain stale-result guards on item switches. Provider requests and cache semantics remain unchanged.
- Copy home-shelf lists only when plugin changes actually match entries; keep unrelated rows untouched while refreshing all matching occurrences and nonvisual action metadata.
- Remove experimental wording from DE/EN noise-reduction settings. Preserve processing-error and rate-based performance fallback from 1.0.7.

## 1.0.7

- Fix denoise performance fallback falsely triggered by decoder lifetime drop totals at episode changes. Require at least three drops/second within a 1–10 second report interval, at least 12 drops and five seconds of settled, actively playing READY state. Recheck playback state before delayed fallback; keep processing-error fallback. Log the fallback reason.
- Defer general UI allocation optimizations and experimental-label removal at user request while prioritizing playback.

## 1.0.6

- Preserve the no-argument effect-processor factory builder constructor that Media3 1.8.0 accesses by reflection. Fix immediate denoise fallback in optimized release builds.
- Extend on-device diagnostics to exercise the actual optimized Media3 reflected builder, methods and graph factory before GPU pixel verification.

## 1.0.5

- Use fixed 104 × 38 dp detail actions, 11 sp captions, 14 dp icons and 6 dp gaps; all eight optional actions fit the HD content width. Keep labels to two lines and move the selected audio-track description into accessibility text and its existing checked dialog.
- Add optional experimental local video noise reduction, disabled by default: one five-sample, edge-aware GPU pass, no temporal frame history or server conversion. Limit to known SDR files up to 1080p, exclude live/HDR/encrypted/unknown formats, and retry without the filter on video-processing errors or substantial dropped frames.

## 1.0.4

- Scroll the detail page back to its top as soon as an action button gains focus from the cast row; respect existing scroll-animation preferences.

- Highlight focused primary detail actions with a bright surface, dark label/icon and a stronger outline; preserve accent-colored resting state and existing animation preferences.

- Keep right-arrow navigation inside the detail action row, including at its last button and under held/repeated keys. Preserve down-to-cast and existing left navigation, with or without Companion.

## 1.0.3

- Separate watch-later and Jellyfin favorites on details, with reversible membership labels, selected indicators and accessible action descriptions.
- Give every detail action its own scalable vector symbol. Watched actions offer the inverse watched/unwatched action, including after returning from playback.
- Remove queued movies after actual playback end or a playback-confirmed unwatched-to-watched transition; respect effective Companion status, retain episodes/series and previously watched films until replayed, and fence stale reports against explicit re-additions.

## 1.0.2

- Hand initial library focus to the first media card before enabling the letter shortcut; retain detail-return and alphabet-jump selection.
- Persist full-precache completion after metadata and artwork succeed; disable and dim manual preload until covers or the full precache are explicitly cleared. Incremental Companion updates remain enabled.
- Style dialog list rows before first layout, including newly attached/recycled genre entries, for consistent centered 13 sp labels.

## 1.0.1

- Restore the selected grid media ID, fallback index and saved viewport after returning from details. Fence stale restoration callbacks and preserve user navigation and paging/letter-jump focus.
- Bound focus/action zoom by clipping ancestors so outlines stay inside visible containers; retain zoom where space permits and existing animation switches.

## 1.0.0

- First 1.0 local release, consolidating the existing Lowfin client and optional Companion integration. Preserve existing signing identity, account/settings/cache data and stable TV channel IDs.
- Reuse per-control focus backgrounds across focus/accent changes while retaining exact colors, border dimensions, animations and navigation.
- Compare cast display fields directly instead of serializing both entire lists on each detail refresh; role, portrait, identity and ordering changes still refresh.
- Validate the schema-4-to-8 upgrade path for TVs still on 0.7.25, alongside existing migration, navigation, playback and Companion tests.
- Install the same release on TVs .128, .166 and .87; open Lowfin only on .128. GitHub publication remains paused.

## 0.10.29

- Skip writes for unchanged Android-TV preview/Watch Next programs by comparing actual provider values. Repair externally changed or missing rows; preserve channel IDs, dynamic label notifications and manual dismissal. Retain existing engagement times when no explicit engagement changed.
- Read the published artwork-byte count without waiting for image-cache maintenance/eviction locks.
- Add rate-limited slow remote-input diagnostics (queue age vs handler duration), without media names, entered text or credentials.

## 0.10.28

- Optional home library shelf with 16:9 library artwork, preferring Jellyfin Thumb then Backdrop; open the selected library directly. Reuse existing cached view metadata and image pipeline.
- Reorder every home shelf independently in Home settings using remote-operated move-up/down actions. Persist semantic row keys per account, retaining ordering across dynamic recommendation titles and temporarily hidden rows.
- Separate display positions from shelf identities throughout focus, scrolling, asynchronous updates and single-shelf descriptions; preserve existing default ordering when unconfigured.

## 0.10.27

- Center the existing stylized L behind the Lowfin wordmark in launcher icons and TV banners; refresh channel logos in place while preserving channel IDs.
- Remove opaque sender artwork frames and preserve alpha when decoding on-demand channel logos. Normal poster backgrounds and channel disk-cache exclusion remain unchanged.
- Hide the redundant Live TV caption below the sender logo in player controls.

## 0.10.26

- Add confirmed, account-scoped deletion of the entire library precache: metadata, artwork and derived lists. Preserve ratings, credentials, settings, watch-later entries and Companion rules/resume; fence late writers and restart cache workers safely.
- Record bounded private playback error diagnostics without URLs, tokens or exception messages. Log decoder initialization, buffering transitions and dropped-frame reports for stutter investigation; preserve playback/fallback behavior.

## 0.10.25

- Batch Companion decoration lookups in cached resume, library lists and launcher resume publication; preserve order, duplicates, account scopes and plugin-unavailable behavior.
- Skip hidden/unchanged status text updates; refresh sidebar status immediately on opening and release detached cache-status view references.
- Avoid placeholder resets and repeated chip text writes for warm/unchanged ratings. Keep stable rating geometry and fade only changed arriving values. No provider precache or cache-history reconciliation added.

## 0.10.24

- Center dialog titles, messages, list labels and action labels/groups. Keep input editing behavior.
- Balance content-sized dialogs with a 280 dp minimum width, 480 dp maximum width, 112 dp minimum content height and 70% maximum overall screen height, constrained further by available space. Long content scrolls with accessible buttons. Preserve transparency and the 0.10.23 optimizations.

## 0.10.23

- Size dialogs to their text and actions, with bounded width and wrap-content height. Long list/message/custom content scrolls within an 82% screen-height limit; keep title and buttons accessible.

- Avoid rebinding unchanged home shelves and restarting pending navigation; refresh nonvisual action metadata in place. Changed labels, progress, watched state and artwork still update normally.
- Memoize up to 256 artwork URL hashes without changing disk keys, image tags, account boundaries or image-cache budgets. Cache mixed-grid span lookups with normal RecyclerView invalidation.
- Reuse player end-time formatting by minute, locale and timezone; avoid rewriting unchanged transport/time labels. Preserve live duration, long videos, paused end time and seek previews.

## 0.10.22

- Compact shared Lowfin dialogs: narrower panels, smaller list rows and action padding; preserve wrapping and remote focus.
- Appearance: adjustable dialog background transparency from 0–100%, opaque by default, with remote-operated live preview and explicit Save/Cancel. Text and focus frames retain their opacity; no blur.

## 0.10.21

- Show recommendation/genre headings whenever their full height fits inside the home viewport, including while Next Up is focused. Hide only clipped headings; retain shelf geometry and navigation. Recheck on scroll, layout and recycled-holder binding.

## 0.10.20

- Keep recommendation/genre headings hidden until their shelf is selected, preserving layout and remote navigation.

- Reserve reusable, fixed-width rating slots on home genre/recommendation panels. Loading and missing scores no longer move the overview; source switches still apply. Warm memory scores appear immediately, cold provider requests remain debounced/on demand, with a short fade for arriving values. Detail ratings retain their compact wrapping behavior.
- Reuse rating chip views across focus changes instead of rebuilding icons and view hierarchies. Preserve animation switches and focus navigation.

## 0.10.19

- Home genre/recommendation information enters from below with a temporary rendering layer, respecting existing animation switches. Preserve row focus and selected media.
- Reuse a single GPU layer for static filtered backdrop and shades up to 1080p (bounded extra texture); larger displays retain normal rendering.
- Avoid redundant shelf viewport layout requests when navigating between rows in the same display mode. Retain scroll targets, paging, cached metadata and single-shelf behavior.

## 0.10.18

- Optional native smooth scrolling for home shelves and library grids under Appearance, off by default and respecting the UI animations master. Rapid remote input replaces the pending target; single-shelf genre/recommendation visibility is restored when scrolling settles. Existing paging, focus and row-end boundaries remain.
- Library header letter menu (#, A–Z) jumps across the complete scoped library using two count-only server queries, with cached-library fallback offline. Preserve first-medium focus when opening a library and focus the correct item on the target page.


## 0.10.17

- Reuse successfully enumerated device decoder capabilities for the process; temporary enumeration failures remain retryable. Keep per-playback account, source, audio, subtitle and HDR display checks fresh.
- Prepare the local video-cache index concurrently with metadata/stream negotiation after playback is requested. No media or next-episode downloads; disabled cache remains disabled. Keep start/rebuffer thresholds, memory limits, session reports, Companion ordering and live routing unchanged.
- Add phase timings for device-profile creation, data-source readiness and player construction to distinguish negotiation delays from buffering/decoder startup.


## 0.10.16

- Replace background compositions with eight new soft light-pool patterns for every existing accent color. Static GPU gradients and a shared 16 KiB noise tile reduce visible color banding without continuous animations or full-screen bitmap caches. Apply dithering to detail/home shading and player chrome gradients as well.
- Show Jellyfin character roles beneath cast names, hiding absent roles and clearing recycled labels. Preserve round portraits, person links and horizontal remote navigation.


## 0.10.15

- Playback settings: native HDR toggle, disabled by default. Negotiate HDR10 / HDR10+ / HLG only with compatible display and 10-bit decoder; preserve existing explicit server-fallback policy. Dolby Vision is not advertised. Live TV remains unchanged.
- Random movie opens All movies / Choose genre submenus; server and cached fallback both retain movie-only, library and genre filters. Existing title slot and detail navigation retained.


## 0.10.14

- Refresh Android TV channel logos once for the current Companion-style branding, retaining existing channel IDs and visibility. Retry failed logo writes rather than marking them complete.
- Read-only Scooby-Doo artwork diagnostics match tagged cache variants; filesystem modification times can also represent cache use and are not proof of downloads.


All Lowfin versions, starting with the first test version, **0.1.0**. Historical entries were reconstructed from the archived source READMEs and verification reports in `dist/`; no release dates have been inferred. Changes describe each version's implementation, not a guarantee that every TV or stream was tested.

## 0.10.13 — player timeline clearance and paused end time

- Move the seekbar and its time labels 12 dp upward relative to the bottom transport row, giving focused controls room without overlap.
- Keep the estimated finish time visible while paused and recalculate it from the current clock plus remaining media time using the existing 500 ms player UI tick.
- Extend the read-only on-device cache diagnostic to count persistent image files and bytes alongside metadata records.

## 0.10.12 — dialog labels and remote paging focus

- Remove the extra sidebar gap between Genres and Live TV.
- Reflow dialog action buttons into full-width rows when their translated labels cannot share a row; allow multiline labels and preserve original buttons, listeners and validation callbacks.
- Use unscaled, elevation-free focus styling with inset spacing for dialog actions and pagination buttons.
- Explicitly connect the final grid row to available page controls using Down, and return to the originating card with Up. Clamp horizontal/downward footer navigation and retain the existing conditional page visibility.

## 0.10.11 — playback settings, dialogs and pagination

- Remove the duplicate Intro/Outro master switch. Migrate its old effective state into the separate controls once, preserving existing disabled skipping and the season-premiere exception.
- Style all in-app dialogs with Lowfin panels, rounded accent borders, compact typography and remote focus styling while retaining native input, selection and dismissal behavior.
- Fit the person biography button to its label instead of stretching it across the information panel.
- Share conditional paging controls across paged screens. Request one lookahead item while retaining 60-item offsets; hide Previous on the first page and Next when no following item exists, including full final pages.

## 0.10.10 — consistent settings switches and accent arrows

- Use one accessible native TV switch style for boolean settings, providers, rating visibility/cache, genre pinning, library selection and Companion policy dialogs. Local changes retain focus without rebuilding the page.
- Add reversible per-channel publication switches. Disabling clears its preview/Watch Next cards; re-enabling restores them with the existing channel ID. Launcher visibility/approval remains controlled by Android/the launcher.
- Separate video-cache on/off from its size and restore the previous size when re-enabled.
- Draw More cards with a joined, rounded arrowhead in the active accent color; update existing cards when the accent changes.

## 0.10.9 — reduce startup and library work

- Persist a small, atomic artwork inventory instead of inspecting every cover file on every normal launch. Recount after the first upgrade, an interrupted cache mutation, corruption or an external directory change; debounce inventory writes while downloads are active.
- Share concurrent bitmap decoding for identical artwork. Keep recycled views protected from late image delivery and retain the existing low-memory image budget and sender-image policy.
- Omit chapter/media-source/stream payloads from library and begun-episode lists. Detailed metadata and playback still fetch the complete item; existing detailed cache fields are preserved.
- Add schema-8 indexes for case-insensitive library sorting, resume ordering, reverse membership and artwork retries. Preserve metadata, memberships, settings and Companion cursors during migration.
- Reuse immutable account-scope hashes and memoize decrypted provider keys in a bounded instance cache; encrypted preference changes/removals invalidate cached values, and disk storage remains encrypted.
- Write single metadata items transactionally, avoid rebuilding unchanged genre indexes, abandon cached home work after navigation, and remove formatter allocation from video-cache keys.

## 0.10.8 — preserve Companion-managed caches

- With a recognized incremental-cache plugin, keep an existing completed cache when the change cursor is missing or expires. Subscribe to the new server head without a full scan or requeuing all covers.
- Display a history-gap notice rather than claiming missed changes were verified. An explicit manual refresh remains available. Empty caches still receive their initial build; clients without the plugin retain periodic native refresh.
- Allow plugin changes during playback with a reduced artwork batch and background thread priority. Follow foreground activity lifecycle across the player; keep the cache settings status current.

## 0.10.7 — circular cast focus and horizontal navigation

- Replace the rectangular cast focus background with a thin accent ring around the portrait and an accent-colored name.
- Handle cast Left/Right before the detail-page sidebar shortcut. Keep focus inside the row at both ends and explicitly scroll to offscreen actors, including rapid key repeats.
- Add a 40-person remote-navigation regression test covering both ends and verifying the sidebar stays closed.

## 0.10.6 — cast and local filmography

- Add a virtualized cast row below title details with circular, density-scaled portraits and names. Actors and guest stars open a person page.
- Show Jellyfin biography, dates/locations where available, and paginated, clickable films/series visible to the current Jellyfin user. Cache person information and visited filmography pages locally; preserve navigation back to the person and originating cast row.
- Remove next-episode preloading completely, including its settings and background requests, at user request. Ordinary autoplay and video cache remain available.

## 0.10.5 — fixed detail-page title logos

- Display the Jellyfin film/series logo at the upper-right of details in a fixed 228 × 80 dp frame, fitting the entire image proportionally.
- Scale logo requests with display density so 4K UI does not enlarge a fixed 320-pixel source.
- Replace the text title only after the logo actually loads; retain readable text when metadata or an image is missing. Episodes can resolve their series logo from cached/server series metadata.

## 0.10.4 — companion-style branding and bounded next-episode preload

- Match the Companion's flat charcoal/white visual style with an editable two-part L and a lavender base; update square/adaptive icons and TV banners.
- Settings initially focus Home; returning from a settings page restores the parent category and scroll position.
- Optionally preload the next episode's direct file into the existing account-scoped video cache, default 8 MB / 30 seconds before outro or end, with configurable size/timing. No extra decoder or playback reports, no live/HLS/transcode prefetch, independent short-timeout requests, and current-stream/RAM/disk guards.
- Actual playback retains fresh Jellyfin and Companion negotiation; preloading reduces startup IO but does not promise a gapless decoder transition.

## 0.10.3 — responsive list navigation and source details

- Run library-card snapshot comparisons on AndroidX's shared background executor; home shelves compare only visible metadata, without serializing full playback DTOs. Apply individual updates instead of rebuilding the whole library grid, preserving stable IDs and explicit shelf focus restoration.
- Give foreground navigation two workers, independent of general home-content requests; separate cached season reads from network refreshes and discard queued work for abandoned screens.
- Show original video dimensions and file size in film/episode details, with separate compact lines for multiple versions and no fabricated values when metadata is missing.
- Record screen construction timings without item names or credentials for subsequent performance diagnosis.

## 0.10.2 — persistent cache checkpoints

- Commit the Companion change cursor after the full metadata and library-membership baseline, before the cover pass. Interrupted cover work persists independently and resumes without downloading all metadata again.
- Refuse to start a Companion baseline without a valid journal anchor; back off repeated failed full-sync attempts.
- Load live-TV artwork directly from Jellyfin on demand, using only the bounded in-memory image cache; exclude sender logos from full and incremental cover queues.
- Do not rewrite cached home snapshots on unchanged journal responses.

## 0.10.1 — faster TV-card startup and cache access

- Playback/resume launcher cards open the player immediately, avoiding home-page requests and a duplicate item-metadata fetch. The player resolves the current native/Companion resume position; open/detail links and account validation are preserved.
- Enable SQLite WAL for cached metadata readers during background writes, batch Companion resume reconciliation into one transaction, and move artwork inventory off the bitmap-decoding workers at background priority.
- Keep a normal home screen when returning from launcher playback. Add separate metadata, Companion, playback-negotiation and first-video-frame timings.
- Use proper German/English quantity forms: “1 Wiedergabe” / “2 Wiedergaben”, “1 play” / “2 plays”.

## 0.10.0 — Companion 0.3 server API providers

- Jellyfin dashboard provider credentials and global/selected-user sharing, enforced on authenticated server endpoints. Clients receive ratings and their own completed-play statistics without receiving keys.
- Retain provider/rating toggles while hiding superseded local keys/TXT/Tracearr controls and incremental-cache scheduling options by capability.
- Keep default-on local persistent rating cache; a new switch bypasses memory/disk reads and writes without deleting stored values.
- Show completed-play counts as “N Wiedergaben” / “N plays”. Simplify the plugin banner.

## 0.9.0 — Companion-driven incremental precache

- Optional Companion 0.2.0 metadata-change journal with authenticated long polling, persistent per-device cursors and small native DTO batches. Compatible clients use incremental updates instead of the normal timed full-library scan; initial/manual and safe recovery scans remain.
- Atomic cache metadata/membership/cursor updates and persistent changed-artwork queue with retry backoff. Existing completion rules, playback reporting, user scoping and native fallback are preserved.
- Reconcile complete Live-TV lists to remove obsolete local sender IDs. Diagnosis on TV .128 found exactly 54 obsolete sender entries returning HTTP 404; current M3U sender logos remained available.
- Prioritize cached home content before automatic full precache; stop touching every cached image timestamp during background checks. Add first-image and cached-shelf timing diagnostics.
- No GitHub publication. Plugin/server restart still requires user deployment; APKs are local release artifacts.

## Unreleased


- GitHub Actions builds on `main` pushes and manual runs: Android 11 unit/UI tests, Android Lint, a signed release APK (R8 and resource shrinking, debug disabled), checksums and build metadata.
- Downloadable APK and diagnostic artifacts, with the existing signing certificate when the repository signing secret is configured.
- Dedicated complete version history linked from both documentation languages.
- Release APKs preserve the existing signing certificate for installation updates; release lint is checked alongside debug lint.

## 0.8.1

- Makes Companion an explicit opt-in: unconfigured media use native Jellyfin playback with no independent resume. A deliberately enabled long-video rule remains supported; choosing Jellyfin default disables Companion for that item.
- Requests independent episode resume lists in the selected server-side library scope instead of mixing a global list through cached membership. Rejects mismatched scopes and uses only native scoped results with older plugins.
- Companion 0.1.1 respects Jellyfin home-library exclusions without deleting progress, while allowing resume in the explicitly opened library/detail page. Rules remain shared across devices using the same Jellyfin account.
- Refreshes Companion capability detection when reopening Lowfin. Migrates the scoped library cache to schema 6 while keeping existing metadata/settings.

## 0.8.0

- Adds optional Lowfin Companion 0.1.0 for Jellyfin 12.2.x: user/media completion rules (native default, precise custom percentage, remaining time, never automatically watched) and a general rule for long videos. Leaves Jellyfin’s global thresholds unchanged.
- Adds independent persistent resume with account-scoped local cache, durable coalesced playback outbox, sequence/lease ordering and explicit watched/reset fences. Keeps normal Jellyfin session reporting through a scoped gateway; Live TV and servers without the plugin keep existing playback routes.
- Integrates remote-friendly Smart Completion controls into movie/episode details and general long-video controls into Playback settings. Hides these options when the plugin is absent. Watched items with saved progress remain resumable in continue shelves and TV channels; Restart and episode autoplay explicitly start at zero.
- Packages the plugin DLL with a portable local meta.json, new Companion artwork, ZIP, checksums and installation/compatibility notes. Documents residual external-reset and ambiguous server-crash limitations rather than claiming cross-database exactly-once delivery.
- Prevents delayed initial Continue-row loading from stealing focus after the user explicitly navigates to another home shelf.

## 0.7.25

- Renames the provider settings page to API and embeds all Tracearr controls directly under a Tracearr heading. Removes the separate Tracearr page; common TXT import and recreation controls appear once.

## 0.7.24

- Adds optional Tracearr Public API v2 statistics scoped to the selected Jellyfin server and the authenticated user. Counts stopped, watched resume chains; series counts complete sets of currently available episodes, including specials. Server-side completion rules apply. Unknown or incomplete histories are never displayed as zero.
- Extends the existing API-key TXT template with TRACEARR_URL, TRACEARR_API_KEY and optional TRACEARR_SERVER_ID. Adds explicit file recreation and manual populated-field updates; blank fields preserve saved values and existing download files are never overwritten. API credentials remain encrypted.

## 0.7.23

- Adds Go to episode to episode long-press actions. Playback launched from an episode detail page returns the latest successfully opened episode, including autoplay; direct home/library playback keeps its original screen. Preserves the detail page navigation history.

## 0.7.22

- Adds a compact native Jellyfin PlayCount field to movie, episode and series detail pages. Labels it as plays including unfinished playback, rather than completed viewings; missing counts are shown as unavailable.

## 0.7.21

- Tunes background gradients to a middle strength between the initial subtle palette and the stronger palette, retaining visible hue with quieter contrast.

## 0.7.20

- Strengthens accent background gradients with approximately three times the peak tint and greater contrast between gradient stops, while keeping text surfaces dark.

## 0.7.19

- Adds eight subtle static background gradients per accent hue. Login, library and settings backgrounds share a randomly selected composition that updates together with the accent and remains stable while browsing.

## 0.7.18

- Reorganizes settings into dedicated home, genres, appearance, playback, live TV, library/cache, TV launcher, ratings, and account/language pages. Removes duplicated animation controls and moves preload options out of appearance. Preserves settings focus and submenu Back navigation.

## 0.7.17

- Keeps focus on the changed settings control and preserves its page scroll position when settings views refresh, including appearance, playback, genres and ratings.
- Adds an optional playback setting to keep intros in episode 1 of each season. Manual skipping remains available; outros and subsequent episodes retain the configured automatic skipping behavior.
- Keyboard confirmation advances through the login fields while keeping the keyboard open; the final field dismisses it and runs its action. Handles Next and numeric Enter as well as Done, and consumes held Enter repeats.
- Reduces the animated loading bar width from 240dp to 160dp for media, live TV and native trailers.
- Remote OK immediately pauses playback and opens hidden controls. Arrow keys first reveal hidden controls; their entire opening press, held repeats and key release are consumed before seeking/navigation is allowed on the next press. Applies to media and native trailers.

## 0.7.16

- Holding OK on a season poster opens a watched/unwatched action for the whole season. Successful server changes update the season card and locally cached episodes, including clearing resume positions.
- Preserves existing TV channel identities even when an OEM provider returns zero from an update; recovers channels by their stable provider key when a saved ID is missing, preserving launcher activation.
- Notifies channel collection, individual channel and channel-program observers after publishing, including updates with unchanged recommendation titles. Existing recommendation rows receive new titles and cards without recreation.
- Marking media watched/unwatched from detail pages or the long-press menu requests a fresh server recommendation/channel refresh.
- Adds a regression covering changed recommendations, missing saved IDs, zero update counts and preserved visibility. Updates the sidebar test for the removed Pin genres button.

## 0.7.15

- Removes the redundant Pin genres entry from the sidebar. Genre row configuration remains available in Settings.

## 0.7.14

- The bottom-left status distinguishes an initial cache build from refreshing an existing library. Refreshing displays that cached data remains available rather than a counter restarting from zero. Detailed per-run progress remains available in Settings and the background notification.

## 0.7.13

- Separates foreground disk reads/bitmap decoding from network downloads. Removes the image-cache monitor held across HTTP requests; slow preload requests no longer serialize all cover loads. Concurrent requests for the same artwork share one download.
- Preload and UI use matching density-aware artwork sizes. Existing 240px HD covers remain usable, and cache files survive loader/app restarts. Image requests have dedicated, bounded timeouts and do not share cancellation with playback/API calls.
- Restores saved cache status or existing artwork counts on startup instead of falsely displaying an empty cache. Automatic metadata refresh remains controlled by the configured interval; existing cache files are reused.
- Uses allocation-light image-key encoding, bounded bitmap decoding, atomic image writes, and cache-clear generation checks. At a full artwork budget, visible misses evict least-recently-used artwork while preload avoids churning the cache.
- Verified with 185 passing tests, debug/release lint and a signed release build. Installed as an update on the authorized Android 11 HD TV; 27,898 artwork files (524 MB) remained present after the update and a full app-process restart, and cached library pages rendered their covers.

## 0.7.12

- Automatic next-episode playback keeps player controls and title/logo overlays hidden during opening and startup. Remote input still opens controls normally; manually starting media or choosing Next episode retains the existing startup controls.
- Returning from buffering no longer reopens the player controls automatically.
- Home recommendation/pinned-genre focus details show up to three genres inline with the existing metadata, without adding height. Continue watching and Next up remain unchanged. Detail genres use the same compact separator and stay on one line; empty/duplicate names are filtered.
- Verified with 180 passing unit/UI tests, debug/release lint and a signed release build. Genre layout was checked in the HD preview; physical-TV autoplay verification remains pending.

## 0.7.11

- Sidebar gray background now follows keyboard/remote focus exclusively. The current page retains its brighter label but no longer displays a second persistent selection box after the cursor moves.
- Completing a trailer closes its player automatically and returns to the existing detail page.
- Playback position/duration and estimated end time above the seekbar use larger 15sp text, with a brighter end-time label.
- Seekbar focus uses an accent outline and tinted background, a larger white marker and a thicker brighter track. Shared by media and native trailer playback; focusing the bar does not seek.
- Regression tests cover exclusive sidebar highlighting and seekbar focus appearance/restoration. Verified with 180 passing unit/UI tests, debug/release lint and a signed release build; physical-TV verification remains pending.

## 0.7.10

- Native Media3 trailer playback replaces the YouTube WebView, with Lowfin transport, buffering animation, hardware-friendly video preference and a 720p ceiling. Public stream resolution follows Moonfin's approach; no Jellyfin credentials are sent to YouTube. YouTube availability and physical-TV playback still require device verification.
- Automatically creates an explanatory `Download/Lowfin-API-Keys.txt` only when no rating keys are configured. Imports stable UTF-8 contents into encrypted storage and deletes the file after verification; empty providers are optional. Includes manual TXT selection, failed-deletion recovery and Android 11 scoped-storage support.
- Sidebar focus no longer scales beyond its card frame, native pressed overlays are disabled, and the dimming overlay disappears immediately when closing the drawer.
- Enter/Done closes the keyboard; search, password login, season jump and key/cache dialogs also run their corresponding action.
- Verified with 178 passing unit/UI tests, debug/release lint and a signed release build. Physical-TV trailer availability remains unverified.

## 0.7.9

- Explicitly notify the Android TV channel collection after publishing changed headings and their recommendation cards, so channel-list observers can refresh cached “Because you watched” names.
- Persist the last notified label per existing channel ID; upgrades also refresh already-correct provider names once. Unchanged titles do not trigger additional collection notifications. Channel IDs, launcher visibility and ordering are preserved.
- Regression tests cover Bad Boys → Asterix with a cached launcher heading and unchanged recommendation item identity, plus the one-time upgrade refresh. Verified with 164 unit/UI tests, debug/release lint and a signed release build; the physical launcher still needs verification.

## 0.7.8

- Holding remote OK/Enter on home or library cards opens Continue, Restart, watched/unwatched, Watch later and favorite actions, plus series details for shows and episodes. Release after a hold never launches the normal click action; remotes without repeat events are supported.
- Continue on a show resolves Jellyfin Next Up, including resumable episodes; Restart resolves its first available episode. Watched and favorite actions update Jellyfin and the local metadata cache.
- Separate persistent device-local Watch later list for each account/server, accessible from the sidebar, independent of server favorites.
- Optional smoother screen/shelf/drawer transitions, focus scaling and saved-action feedback. Settings → Home screen and appearance provides a separate smooth-navigation switch and the UI animation master switch; previous animation preferences are retained.
- English and German translations for new actions/settings. Verified with 162 unit/UI tests, debug/release lint and a signed release build. Physical remote/TV performance still needs device verification.

## 0.7.7

- Continue Watching movies use 16:9 Thumb/backdrop artwork, matching episodes and the More card. Library movie posters retain 2:3 frames.
- Optional 2160p playback limit with the corresponding 3840-pixel width; density-aware artwork requests improve sharpness on higher-density TV displays. UI dimensions continue to use Android dp/sp scaling.
- Additional optional streaming bitrate limits: 16, 25, 40 and 60 Mbit/s. Existing HD defaults are preserved.
- Verified with 153 unit/UI tests, debug/release lint and a signed release build; physical 4K TV playback has not been verified.

## 0.7.6

- Live TV identity displays the Jellyfin channel logo, preferring Logo artwork and falling back to Primary. Missing images retain the channel name.
- Player channel picker shows proportional logos in fixed-size frames beside channel names and numbers, with recycled rows and cached artwork.

## 0.7.5

- Series logo and episode identity appear at top left, with a fixed proportional logo frame and text fallback.
- Position/duration above the timeline on the left; estimated finish clock time on the right while playing.
- Options precedes Next episode at the far right beneath the timeline.
- Live TV displays elapsed viewing time instead of a media position.

## 0.7.4

- Home entry focuses the first Continue watching item instead of its More card after asynchronous loading.
- Bouncing buffering animation also covers opening streams.
- Player options sit below the timeline beside transport controls. Up/down navigation selects timeline/play; Menu opens options.
- Held remote seeking previews an accelerating target starting at 5 seconds and commits once on release; Back cancels the preview.
- Series-only library tab lists resumable episodes scoped to that library, with direct resume and account-scoped offline caching.

## 0.7.3

- Animated slim buffering bar with a softly bouncing accent gradient. Animation stops when hidden, detached or the player leaves the foreground. Error messages remain readable.

## 0.7.2

- Left navigation moves between detail actions; the sidebar opens only at the first action.
- Slightly richer curated accent colors and backdrop saturation.
- Backdrop artwork and gradients fill the screen, with padding applied to foreground content.

## 0.7.1

- Detail actions share a compact horizontal row with consistent button sizing and remote scrolling.
- Embedded audio can be selected before playback, including the correct media version and file stream index. Direct playback applies the selection locally after tracks are discovered.

## 0.7.0

- English UI by default regardless of TV language, with a persistent German option in Settings and before sign-in. Includes navigation, dialogs, player, trailers, errors and TV channel names.
- Separate genre-row settings: account-scoped individual genre toggles, overall visibility and single-focused-row view.
- Home/appearance settings for Continue watching and Next up visibility, 0–5 recommendation rows, poster columns, roulette duration, fixed/random muted accents and foreground-time color intervals.
- Automatic library preloading and refresh interval settings.
- Advanced playback settings for separate intro/outro automation, default subtitles, audio language, seek step, controls timeout and separate adaptive VOD/live RAM ceilings.
- Disabled rows are skipped by remote navigation; recommendation limits also apply to Android TV cards.
- Prevented late ratings callbacks from overwriting a newer ratings rendering.

## 0.6.0

- Removed the Lowfin prefix from Android TV row names while preserving channel IDs.
- Separate account-scoped movie/show library selection for TV channels, mixing cards across selected libraries.
- Redesigned movie roulette with real library titles, a highlighted winner and automatic detail-page opening.
- Curated pool of twelve muted accent colors: new selection at startup and after an hour of foreground use; background time is excluded.
- Permanent on-demand OMDb/MDBList/TMDB ratings storage, including previously loaded seven-day entries. Changing visible sources reuses stored values; library preloading does not fetch ratings.

## 0.5.3

- Restricted watched-movie recommendations to movie baselines and movie results; discarded actor, director and liked-only categories, including stale cached data.
- Added five dynamically named watched-movie Android TV channels whose cards open movie details.
- Applied the genre-style focused row, backdrop, description and ratings view to recommendations.
- Corrected held-key row navigation, Android automatic scrolling, asynchronous row updates and off-screen poster focus.
- Standard TV channel order: Continue watching, Next up, Movies, Shows. Migrated older reversed channel roles without removing IDs or visibility settings.

## 0.5.2

- Added five cached **Because you watched** movie rows below Next up and above pinned genres.
- Used Jellyfin watched-movie recommendations, with similar-movie fallback for other watched titles; unavailable rows are skipped.
- Added 2:3 recommendation cards, detail-page links and Show more grids.
- New LowFin logo: a subtle large L behind the readable wordmark, with normal/adaptive launcher icons, TV banners, PNGs and editable SVG sources.

## 0.5.1

- Smaller genre posters and descriptions/ratings constrained to the HD display.
- Repaired navigation to off-screen cards and the last genre row while retaining card position.
- Disabled default and forced subtitles at playback start; switched live subtitles and audio locally without reopening the live session.
- Stabilized the adaptive buffer's refill target and memory reserve; prevented duplicate reconnect watchdog timers.

## 0.5.0

- Added a live-only stream resolver following Moonfin's opened HTTP source, direct stream and active Jellyfin route preference.
- Explicitly opened unopened live sources, handled reverse-proxy paths and retained negotiated sessions during route fallback; authentication stays scoped to the configured server.
- Bundled Jellyfin's FFmpeg audio decoder for live fallback, including MP2, with local stereo downmix; allowed TS non-IDR entry frames.
- Added encrypted OMDb, MDBList and TMDB API-key settings and individually selectable rating sources.
- Added compact rating badges to genre focus views and details, with on-demand provider lookups and the original seven-day cache.
- Added an exit confirmation; removed the redundant menu button and placed Random movie/Live TV above libraries in the sidebar.

## 0.4.2

- Excluded continuous live streams from the seekable disk cache and shortened live startup/rebuffer thresholds.
- Added a bounded reconnect watchdog and a manual Reconnect stream action; continuous streams no longer appear to end at a known file size.
- Put Show more cards at each row's end; removed Recently added from the app home screen.
- Kept Random movie and Pin genres in the sidebar only, retaining the selected movie-library scope.
- Extended roulette to at least four seconds with a short muted winner animation and automatic detail navigation; cancellation prevents opening.

## 0.4.1

- Revised Back behavior through menus/details to Home before exiting.
- Corrected sidebar focus, Up/Down boundaries and restoration to the previous card when closing the menu.
- Preserved horizontal card selection when changing rows, bounded by the destination row's size.
- Increased movie/show/season grids to eight columns for smaller posters; episode images span two columns.
- Enforced 2:3 poster and 16:9 thumbnail/channel frames; centered cropping for mismatched artwork and contained channel logos.

## 0.4.0

- Collapsible sidebar opens from the first card with Left and closes with Right/Back, with optional lightweight animation.
- Sidebar movie roulette automatically opens the selected film's details.
- Added account-scoped pinned genre rows, with Horror/Thriller defaults and cached random movie selections.
- Added the single-focused-row home view with movie backdrop, metadata and description; bounded horizontal navigation stays in the current row.
- Standardized home movie/show posters and episode thumbnails, including cropped old 4:3 episode images.
- Added in-app YouTube trailers via the official iframe player in Android System WebView, with transport controls and embedding/error handling.

## 0.3.1

- Fixed library-loading stalls and frozen Settings by moving database reads off the UI thread.
- Backfilled the genre index in batches of at most 50 titles after database upgrades, retaining existing metadata, memberships and sign-in.
- Separated library navigation, cache queries and slower content/server work so the sidebar can load independently.
- Added regression checks for incremental indexing, locked database/settings access and busy content workers.

## 0.3.0

- Redesigned lightweight player controls with timeline, pause, seek, next episode, channel selection and an Options menu.
- Added configurable disk video caching with a 500 MB default and adaptive RAM ceilings of 48 MB for VOD and 32 MB for live TV, retaining memory reserve.
- Added partially desaturated, darkened movie/show detail backdrops.
- Made season posters smaller, with six columns and direct season-number navigation.
- Cropped old 4:3 episode artwork into consistent 16:9 thumbnails.
- Added global genre browsing/filtering and movie roulette scoped to the current movie library, with offline cached fallback and automatic detail navigation.

## 0.2.0

- Reworked compact detail pages with poster, metadata, playback/status actions and overview.
- Corrected 2:3 poster presentation and native episode-artwork proportions; preferred genuine thumbnails/backdrops for landscape home cards.
- Added a virtualized season poster grid with four seasons per row, numerical ordering and direct season-number selection.
- Extended artwork preloading to thumbnail/backdrop variants used by home cards.

## 0.1.0 — First test version

- Native Java/Media3 Android TV client for low-end HD devices, with monochrome styling and small optional focus animations.
- Username/password sign-in, encrypted session-token persistence and automatic sign-in.
- Library/sidebar navigation, movies, shows, episodes, large season collections, global search, favorites and watched/unwatched actions.
- Continue watching, Next up and Recently added home rows with progress and playback links.
- Direct local playback, configurable resolution/bitrate, optional server fallback, stereo downmix, track/version/chapter selection and automatic next episodes.
- Channel-only Live TV browsing, automatic stream opening, player channel changes, optional program/recording actions and stream cleanup.
- Intro/outro auto-skip through Jellyfin MediaSegments, with manual controls for other segments.
- Persistent account/server-scoped SQLite metadata and artwork preloading, bounded storage and background refresh.
- Android TV Continue watching, Next up, movie/show channels and Watch Next integration with account-scoped links and local artwork.
- Normal/adaptive launcher icons, TV banner and editable design sources.

- Cache diagnostics: keep the latest 50 Companion metadata deliveries (local receipt time, item title/type and series/episode identifiers) atomically with the cache cursor. Ordinary navigation and empty polls do not alter this audit. Historical item save timestamps do not prove a Companion delivery; server event timestamps are not exposed by Companion 0.3.
