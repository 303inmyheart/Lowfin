package de.lowfin.tv;

import android.app.*;
import android.content.*;
import android.widget.*;
import org.json.*;

/** Account-scoped series autoplay preferences; no completion/resume ownership. */
final class SeriesPlayback {
    private final SharedPreferences preferences;
    private final CompanionApi companion;
    SeriesPlayback(Context context,Account account,CompanionApi companion) {
        preferences=context.getSharedPreferences("series-playback-"+account.scope(),0);this.companion=companion;
    }
    private static String key(String id){return id.replace("-","").toLowerCase(java.util.Locale.ROOT);}
    boolean cached(String series){return !series.isEmpty()&&preferences.getBoolean(key(series),false);}
    private boolean remember(String series,boolean stop){preferences.edit().putBoolean(key(series),stop).apply();return stop;}
    /** Background only. Keep the last confirmed choice if the server is temporarily unreachable. */
    boolean refresh(String series) {
        if(series.isEmpty())return false;
        try {if(companion!=null&&companion.seriesPlayback())return remember(series,companion.seriesPlayback(series).getBoolean("stopAtSeasonEnd"));}
        catch(Exception unavailable){/* Offline fallback is scoped to the same account and series. */}
        return cached(series);
    }
    boolean save(String series,boolean stop) throws Exception {
        if(series.isEmpty())throw new IllegalArgumentException("Missing series");
        if(companion!=null&&companion.seriesPlayback()) {
            JSONObject current=companion.seriesPlayback(series);
            JSONObject saved=companion.seriesPlayback(series,current,stop);
            return remember(series,saved.getBoolean("stopAtSeasonEnd"));
        }
        return remember(series,stop);
    }
    static boolean stop(boolean automatic,boolean enabled,JSONObject current,JSONObject next) {
        if(!automatic||!enabled||next==null||!"Episode".equals(current.optString("Type")))return false;
        if(!"Episode".equals(next.optString("Type")))return true;
        String series=Json.str(current,"SeriesId"),other=Json.str(next,"SeriesId");
        if(!series.isEmpty()&&!other.isEmpty()&&!key(series).equals(key(other)))return true;
        String season=season(current),following=season(next);
        if(!season.isEmpty()&&!following.isEmpty())return !key(season).equals(key(following));
        int number=current.optInt("ParentIndexNumber",-1),followingNumber=next.optInt("ParentIndexNumber",-1);
        if(number>=0&&followingNumber>=0)return number!=followingNumber;
        // Cannot prove this remains in the same season: respect the deliberate stop choice.
        return true;
    }
    private static String season(JSONObject item){String id=Json.str(item,"SeasonId");return id.isEmpty()?Json.str(item,"ParentId"):id;}
    static void menu(Activity activity,LowfinApp app,String series) {
        SeriesPlayback settings=new SeriesPlayback(activity,app.account,app.companion);final CompanionApi expected=app.companion;
        LinearLayout content=Ui.column(activity);content.setPadding(Ui.dp(activity,16),Ui.dp(activity,8),Ui.dp(activity,16),Ui.dp(activity,8));
        final AlertDialog dialog=LowfinDialog.builder(activity).setTitle(I18n.resource(R.string.series_playback_title)).setView(content).setNegativeButton(I18n.resource(R.string.companion_cancel),null).create();
        SettingSwitch toggle=Ui.toggle(activity,I18n.resource(R.string.series_stop_season),settings.cached(series),on->{});
        toggle.setEnabled(false);content.addView(toggle);Ui.space(content,12);content.addView(Ui.text(activity,I18n.resource(R.string.series_stop_season_hint),13,Ui.MUTED));
        dialog.show();
        app.navigationIo.execute(()-> {boolean stop=settings.refresh(series);activity.runOnUiThread(()-> {if(activity.isFinishing()||!dialog.isShowing()||app.companion!=expected)return;
            // Replace the loading placeholder without firing a save callback.
            content.removeView(toggle);SettingSwitch ready=Ui.toggle(activity,I18n.resource(R.string.series_stop_season),stop,on->{
                readySave(activity,app,settings,series,on,dialog,content,expected);
            });content.addView(ready,0);ready.requestFocus();
        });});
    }
    private static void readySave(Activity activity,LowfinApp app,SeriesPlayback settings,String series,boolean on,AlertDialog dialog,LinearLayout content,CompanionApi expected) {
        for(int i=0;i<content.getChildCount();i++)content.getChildAt(i).setEnabled(false);
        app.reports.execute(()-> {try {if(app.companion!=expected)return;settings.save(series,on);activity.runOnUiThread(dialog::dismiss);}
            catch(Exception error){activity.runOnUiThread(()->{dialog.dismiss();if(!activity.isFinishing())Toast.makeText(activity,I18n.resource(R.string.companion_error),Toast.LENGTH_LONG).show();});}});
    }
}
