package de.lowfin.tv;

import org.json.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Finite file preloading only: no extra decoder, playback session or transcoder. */
final class EpisodePreloadPolicy {
    static final long MB=1024L*1024,MAX_BYTES=32*MB,TAIL_BYTES=2*MB;
    static int seconds(int value){return value==15||value==60?value:30;}
    static boolean mp4(JSONObject source,JSONObject item) {
        String container=source==null?"":Json.str(source,"Container");if(container.trim().isEmpty()&&item!=null)container=Json.str(item,"Container");
        for(String name:container.toLowerCase(java.util.Locale.ROOT).split(","))if(name.trim().equals("mp4")||name.trim().equals("mov")||name.trim().equals("m4v"))return true;
        return false;
    }
    static long end(long duration,JSONArray segments,boolean skipOutro) {
        long end=duration;
        if(skipOutro)for(int i=0;i<segments.length();i++){JSONObject segment=segments.optJSONObject(i);if(segment==null||!"Outro".equalsIgnoreCase(segment.optString("Type")))continue;long start=segment.optLong("StartTicks")/10000,stop=segment.optLong("EndTicks")/10000;if(start>0&&stop>start&&start<end)end=start;}
        return end;
    }
    static boolean eligible(long position,long duration,long bufferedAhead,long effectiveEnd,boolean playing,int seconds) {
        long remaining=effectiveEnd-position;
        return playing&&duration>0&&position>=10000&&remaining>0&&remaining<=Math.max(60000,seconds(seconds)*2000L)&&bufferedAhead>=Math.min(10000,remaining);
    }
    static JSONObject next(JSONArray episodes,String current,String series) {
        if(episodes.length()<2)return null;JSONObject first=episodes.optJSONObject(0),next=episodes.optJSONObject(1);
        return first!=null&&next!=null&&current.equals(first.optString("Id"))&&"Episode".equals(next.optString("Type"))&&!next.optString("Id").isEmpty()&&!current.equals(next.optString("Id"))&&series.equals(next.optString("SeriesId"))?next:null;
    }
    static boolean local(JSONObject source) {
        return source!=null&&!source.optString("Id").isEmpty()&&source.optLong("Size")>0&&"File".equalsIgnoreCase(source.optString("Protocol"))&&!source.optBoolean("IsRemote")&&!source.optBoolean("RequiresOpening")&&Json.str(source,"LiveStreamId").isEmpty();
    }
    static long introEnd(JSONArray segments,long duration,int seconds) {
        long end=0;
        for(int i=0;i<segments.length();i++) {
            JSONObject segment=segments.optJSONObject(i);if(segment==null||!"Intro".equalsIgnoreCase(segment.optString("Type")))continue;
            long start=segment.optLong("StartTicks")/10000,stop=segment.optLong("EndTicks")/10000;
            if(start>=0&&start<=seconds(seconds)*1000L&&stop>start&&stop<duration)end=Math.max(end,stop);
        }
        return end;
    }
    static long[] ranges(JSONObject source,int seconds,long budget) {return ranges(source,seconds,budget,0);}
    static long[] ranges(JSONObject source,int seconds,long budget,long introEndMs) {
        long size=source.optLong("Size");if(size<=0||budget<MB)return new long[]{0,0,0};
        long total=Math.min(MAX_BYTES,Math.max(0,budget)),tail=Math.min(TAIL_BYTES,Math.min(size/8,total/8));
        long rate=source.optLong("Bitrate",source.optLong("BitRate"));
        long ticks=source.optLong("RunTimeTicks");if(rate<=0&&ticks>0)rate=(long)Math.min(1_000_000_000d,size*80_000_000d/ticks);
        if(rate<=0)return new long[]{0,0,0};
        long head=Math.min(size,Math.min(total-tail,(long)Math.ceil(Math.min(rate,1_000_000_000L)*(seconds(seconds)+Math.max(0,introEndMs)/1000d)/8d)));
        long offset=Math.max(head,size-tail);return new long[]{head,offset,Math.max(0,size-offset)};
    }
    static String revision(String id,JSONObject source) {
        if(!local(source))return "";
        try {
            String value=id+"|"+source.optString("Id")+"|"+source.optString("Path")+"|"+source.optString("ETag")+"|"+source.optLong("Size")+"|"+source.optLong("RunTimeTicks");
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));StringBuilder result=new StringBuilder();for(byte b:digest)result.append(Character.forDigit((b&255)>>>4,16)).append(Character.forDigit(b&15,16));return result.toString();
        }catch(Exception e){throw new IllegalStateException(e);}
    }
}
