package de.lowfin.tv;

import android.util.Log;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps the playback-speed preference account-scoped, with Companion sync and a local offline fallback. */
final class PlaybackSpeedSync {
    private final LowfinApp app;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread thread=new Thread(r,"LowfinPlaybackSpeed");thread.setPriority(Thread.NORM_PRIORITY-1);return thread;});
    private long generation;
    PlaybackSpeedSync(LowfinApp app) { this.app=app; }

    synchronized void accountChanged() {
        final Account account=app.account;final long request=++generation;
        if(account==null)return;
        PlaybackOptions.ensureAccountSetting(app.settings,account);
        worker.execute(()->synchronize(account,request));
    }

    synchronized void setSpeedPercent(int percent) {
        final Account account=app.account;if(account==null)return;
        PlaybackOptions.saveSpeedPercent(app.settings,account,percent);
        app.settings.edit().putBoolean(PlaybackOptions.speedPendingKey(account),true).apply();
        final long request=++generation;
        worker.execute(()->upload(account,percent,request));
    }

    private void synchronize(Account account,long request) {
        if(!current(account,request))return;
        if(app.settings.getBoolean(PlaybackOptions.speedPendingKey(account),false)) {
            upload(account,PlaybackOptions.speedPercent(app.settings,account),request);return;
        }
        CompanionApi companion=companion(account);if(companion==null)return;
        try {
            if(!companion.playbackSpeed())return;
            org.json.JSONObject remote=companion.getPlaybackSpeed();
            if(!current(account,request))return;
            if(remote.optBoolean("configured")) {
                int value=remote.optInt("speedPercent",PlaybackOptions.SPEED_DEFAULT);
                if(value<PlaybackOptions.SPEED_MIN||value>PlaybackOptions.SPEED_MAX||value%PlaybackOptions.SPEED_STEP!=0)return;
                PlaybackOptions.saveSpeedPercent(app.settings,account,value);
            } else upload(account,PlaybackOptions.speedPercent(app.settings,account),request);
        } catch(Exception error) { if(current(account,request)) Log.i("LowfinPlaybackSpeed","Companion sync deferred: "+error.getClass().getSimpleName()); }
    }

    private void upload(Account account,int value,long request) {
        if(!current(account,request))return;
        CompanionApi companion=companion(account);if(companion==null)return;
        try {
            if(!companion.playbackSpeed())return;
            companion.playbackSpeed(value);
            if(current(account,request)&&PlaybackOptions.speedPercent(app.settings,account)==value)
                app.settings.edit().putBoolean(PlaybackOptions.speedPendingKey(account),false).apply();
        } catch(Exception error) { if(current(account,request)) Log.i("LowfinPlaybackSpeed","Companion update deferred: "+error.getClass().getSimpleName()); }
    }

    private CompanionApi companion(Account account) {
        CompanionApi value=app.companion;
        return app.account!=null&&app.account.scope().equals(account.scope())?value:null;
    }
    private synchronized boolean current(Account account,long request) {
        return generation==request&&app.account!=null&&app.account.scope().equals(account.scope());
    }
}
