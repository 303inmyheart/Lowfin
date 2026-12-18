One-second synthetic H.264 MP4 fixtures with AAC, Opus or both audio tracks, generated with FFmpeg testsrc and sine filters. No external media or personal metadata is included. These fixtures exercise track preparation and media-period handoff without starting a decoder.

`late-opus.mp4` retains its index at the end. The test helper expands its media padding and index padding in memory to reproduce an index extending beyond the ordinary cached tail without storing a large binary fixture.
