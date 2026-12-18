package de.lowfin.tv;

import org.json.*;

/** Detached startup metadata, queued on the same single writer as later stop snapshots. */
final class PlaybackMetadata {
    static Runnable snapshot(Library library,JSONObject item,Runnable completed) throws JSONException {
        JSONObject saved=new JSONObject(item.toString());
        return ()-> {
            try {library.put(saved);}
            catch(RuntimeException unavailable){android.util.Log.w("LowfinPlayer","Playback metadata cache write unavailable: "+unavailable.getClass().getSimpleName());}
            finally {if(completed!=null)completed.run();}
        };
    }
}
