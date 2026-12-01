package de.lowfin.tv;

import org.json.*;

/** A startup seek uses the actual prepared timeline, never just server runtime/container hints. */
final class IntroStartup {
    static JSONObject active(JSONArray segments,long position,long duration,boolean seekable,boolean automatic) {
        if(!automatic||!seekable||duration<=0)return null;
        for(int i=0;i<segments.length();i++) {
            JSONObject segment=segments.optJSONObject(i);
            if(segment!=null&&"Intro".equalsIgnoreCase(segment.optString("Type"))&&PlaybackPolicy.segmentTarget(segment,position,duration,seekable)>=0)return segment;
        }
        return null;
    }
    static boolean preparing(int state){return state==androidx.media3.common.Player.STATE_BUFFERING||state==androidx.media3.common.Player.STATE_READY;}
    static boolean current(int generation,int loadedGeneration,int preparedGeneration,boolean released,boolean live) {
        return generation==loadedGeneration&&preparedGeneration==generation&&!released&&!live;
    }
}
