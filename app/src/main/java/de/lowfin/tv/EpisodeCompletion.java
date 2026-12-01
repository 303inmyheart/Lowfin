package de.lowfin.tv;

import org.json.JSONObject;

/** A terminal outro skip has the same stop position as seeking to the real end. */
final class EpisodeCompletion {
    private long terminalPosition=-1;
    static boolean canAdvance(JSONObject segment,long position,long duration,boolean seekable,boolean autoSkip,boolean autoNext,JSONObject item,boolean nextReady) {
        return autoSkip&&autoNext&&nextReady&&item!=null&&"Episode".equals(item.optString("Type"))
            &&segment!=null&&"Outro".equalsIgnoreCase(segment.optString("Type"))&&duration>0
            &&PlaybackPolicy.segmentTarget(segment,position,duration,seekable)==duration;
    }
    void finishAt(long duration){if(duration<=0)throw new IllegalArgumentException("Unknown end position");terminalPosition=duration;}
    boolean terminal(){return terminalPosition>=0;}
    long takeStopPosition(long actual){long result=terminalPosition>=0?terminalPosition:actual;terminalPosition=-1;return result;}
}
