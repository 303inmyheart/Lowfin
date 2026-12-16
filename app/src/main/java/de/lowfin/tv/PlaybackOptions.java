package de.lowfin.tv;

import android.content.SharedPreferences;
import org.json.*;

/** Device-local user limits shared by server negotiation and native track selection. */
final class PlaybackOptions {
    static final int SPEED_MIN=50,SPEED_MAX=200,SPEED_STEP=5,SPEED_DEFAULT=100;
    static int speedPercent(SharedPreferences p) {int v=p.getInt("playbackSpeedPercent",SPEED_DEFAULT);return v>=SPEED_MIN&&v<=SPEED_MAX&&v%SPEED_STEP==0?v:SPEED_DEFAULT;}
    static String speedKey(Account account) {return "playbackSpeedPercent-"+account.scope();}
    static String speedPendingKey(Account account) {return "playbackSpeedPending-"+account.scope();}
    static void ensureAccountSetting(SharedPreferences p,Account account) {
        if(account==null||p.contains(speedKey(account)))return;
        boolean migrated=p.getBoolean("playbackSpeedLegacyMigrated",false);int value=migrated?SPEED_DEFAULT:speedPercent(p);
        p.edit().putInt(speedKey(account),value).putBoolean("playbackSpeedLegacyMigrated",true).apply();
    }
    static int speedPercent(SharedPreferences p,Account account) {return account==null?speedPercent(p):valid(p.getInt(speedKey(account),SPEED_DEFAULT));}
    static void saveSpeedPercent(SharedPreferences p,Account account,int value) {if(account!=null)p.edit().putInt(speedKey(account),valid(value)).apply();}
    private static int valid(int v) {return v>=SPEED_MIN&&v<=SPEED_MAX&&v%SPEED_STEP==0?v:SPEED_DEFAULT;}
    static float speed(SharedPreferences p,boolean live) {return live?1f:speedPercent(p)/100f;}
    static float speed(SharedPreferences p,Account account,boolean live) {return live?1f:speedPercent(p,account)/100f;}
    static String speedLabel(int percent) {return java.lang.String.format(java.util.Locale.forLanguageTag(I18n.language()),I18n.resource(R.string.playback_speed_value),percent/100f);}
    static void applySpeed(androidx.media3.common.Player player,SharedPreferences p,boolean live) {player.setPlaybackParameters(new androidx.media3.common.PlaybackParameters(speed(p,live),1f));}
    static void applySpeed(androidx.media3.common.Player player,SharedPreferences p,Account account,boolean live) {player.setPlaybackParameters(new androidx.media3.common.PlaybackParameters(speed(p,account,live),1f));}
    static int fps(SharedPreferences p) { int v=p.getInt("videoFps",30);return v==0||v==30||v==60?v:30; }
    static int channels(SharedPreferences p) { if(p.getBoolean("stereo",true)) return 2;int v=p.getInt("audioChannels",6);return v==0||v==2||v==6||v==8?v:6; }
    static int trailerHeight(SharedPreferences p) {int v=p.getInt("trailerHeight",720);return v==0||v==480||v==720||v==1080||v==2160?v:720;}
    static void negotiate(JSONObject request,SharedPreferences p) throws JSONException {
        int channels=channels(p),fps=fps(p);
        if(channels==0) request.remove("MaxAudioChannels");else request.put("MaxAudioChannels",channels);
        JSONObject profile=request.getJSONObject("DeviceProfile");
        JSONArray trans=Json.array(profile,"TranscodingProfiles");for(int i=0;i<trans.length();i++) {JSONObject t=trans.getJSONObject(i);if(channels==0)t.remove("MaxAudioChannels");else t.put("MaxAudioChannels",""+channels);}
        JSONArray codecs=Json.array(profile,"CodecProfiles");for(int i=0;i<codecs.length();i++) {JSONObject codec=codecs.getJSONObject(i);JSONArray conditions=Json.array(codec,"Conditions"),updated=new JSONArray();for(int n=0;n<conditions.length();n++) {JSONObject condition=conditions.getJSONObject(n);String key=condition.optString("Property");int limit="AudioChannels".equals(key)?channels:"VideoFramerate".equals(key)?fps:-1;if(limit==0)continue;if(limit>0)condition.put("Value",""+limit);updated.put(condition);}codec.put("Conditions",updated);}
    }
}
