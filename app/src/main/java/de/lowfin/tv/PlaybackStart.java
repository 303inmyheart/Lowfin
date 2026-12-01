package de.lowfin.tv;

import java.util.concurrent.Future;

/** Overlap only a fixed-position episode restart; never speculate a resume decision. */
final class PlaybackStart {
    private final Future<CompanionApi.Prepared> companion;
    private final long initialPosition;
    private final boolean parallel;
    private CompanionApi.Prepared resolved;
    PlaybackStart(Future<CompanionApi.Prepared> companion,long initialPosition,boolean parallel) {
        if(parallel&&initialPosition!=0)throw new IllegalArgumentException("Parallel startup requires an explicit restart");
        this.companion=companion;this.initialPosition=initialPosition;this.parallel=parallel;
    }
    static boolean overlap(boolean prefetched,boolean restart,boolean live,boolean forced,String type) {
        return prefetched&&restart&&!live&&!forced&&"Episode".equals(type);
    }
    static boolean needsEncoderCleanup(boolean live,String method,org.json.JSONObject source,String liveStream) {
        return live||!"DirectPlay".equals(method)||liveStream!=null&&!liveStream.isEmpty()
            ||!EpisodePreloadPolicy.local(source)||source.optBoolean("IsInfiniteStream")||!"VideoFile".equals(source.optString("VideoType"));
    }
    long requestPosition() throws Exception {return parallel&&!companion.isDone()?initialPosition:complete().position;}
    CompanionApi.Prepared complete() throws Exception {
        if(resolved==null) {
            CompanionApi.Prepared value=companion.get();
            // Fail closed if Companion's restart contract ever changes.
            if(parallel&&value.position!=initialPosition)throw new IllegalStateException("Playback startup position changed");
            resolved=value;
        }
        return resolved;
    }
    void cancelPending() {if(!companion.isDone())companion.cancel(false);}
}
