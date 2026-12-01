package de.lowfin.tv;

import android.os.Handler;
import android.os.SystemClock;
import android.view.View;

/** A single delayed reveal for fast episode handoffs; no polling or hidden animation. */
final class PlaybackLoading implements AutoCloseable {
    static final long HANDOFF_DELAY_MS=1000;
    private final Handler main;
    private final View indicator;
    private boolean waiting,quietStartup,quietHandoff,introPending,closed;
    private long deadline;
    private final Runnable reveal=this::reveal;
    private void reveal(){if(!closed&&waiting)indicator.setVisibility(View.VISIBLE);}
    PlaybackLoading(Handler main,View indicator){this.main=main;this.indicator=indicator;indicator.setVisibility(View.GONE);}
    void begin(boolean quiet) {
        if(closed)return;
        stop();quietStartup=quiet;quietHandoff=quiet;waiting=true;deadline=SystemClock.elapsedRealtime()+(quiet?HANDOFF_DELAY_MS:0);showWhenNeeded();
    }
    void buffering(){if(closed)return;waiting=true;showWhenNeeded();}
    void ready(boolean hasVideo) {
        if(closed)return;
        if(quietStartup&&hasVideo){waiting=true;showWhenNeeded();}else stop();
    }
    void introSeek(){if(closed)return;introPending=true;if(quietHandoff){quietStartup=true;waiting=true;showWhenNeeded();}}
    void introReady(boolean frameSeen){introPending=false;if(frameSeen)stop();}
    void firstFrame(){if(!introPending)stop();}
    void stop(){main.removeCallbacks(reveal);waiting=false;quietStartup=false;introPending=false;indicator.setVisibility(View.GONE);}
    private void showWhenNeeded() {
        main.removeCallbacks(reveal);
        long delay=quietStartup?Math.max(0,deadline-SystemClock.elapsedRealtime()):0;
        if(delay==0)indicator.setVisibility(View.VISIBLE);
        else main.postDelayed(reveal,delay);
    }
    @Override public void close(){stop();closed=true;}
}
