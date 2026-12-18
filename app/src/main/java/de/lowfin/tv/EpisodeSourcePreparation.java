package de.lowfin.tv;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import androidx.media3.common.*;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.*;
import androidx.media3.exoplayer.source.preload.*;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.upstream.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Prepare one cached MP4's tracks using the existing player's loop, capabilities and allocator. */
@androidx.media3.common.util.UnstableApi
final class EpisodeSourcePreparation implements AutoCloseable {
    static final long MAX_READ_BYTES=8L*1024*1024;
    static final class Gate implements TransferListener {
        final AtomicLong bytes=new AtomicLong();
        volatile boolean claimed,closed,failed;
        volatile String failureReason="";
        volatile String actualUrl;
        volatile PlaybackStartupTrace trace;
        void claim(String url,PlaybackStartupTrace trace){actualUrl=url;this.trace=trace;claimed=true;}
        DataSource upstream(DataSource delegate){return new Forward(delegate){
            @Override public long open(DataSpec spec) throws IOException {
                if(!claimed||actualUrl==null){failed=true;failureReason="uncached-range";throw new IOException("Preparation requires cached data");}
                return delegate.open(spec.withUri(Uri.parse(actualUrl)));
            }
        };}
        DataSource bounded(DataSource delegate){delegate.addTransferListener(this);return new Forward(delegate){
            @Override public long open(DataSpec spec) throws IOException {check();try{return delegate.open(spec);}catch(IOException error){if(!claimed){failed=true;if(failureReason.isEmpty())failureReason="cache-read-error";}throw error;}}
            @Override public int read(byte[] buffer,int offset,int length) throws IOException {
                if(length==0)return 0;
                check();int allowed=claimed?length:(int)Math.min(length,MAX_READ_BYTES-bytes.get());
                if(allowed<=0){failed=true;failureReason="read-budget";throw new IOException("Preparation read budget reached");}
                try{int count=delegate.read(buffer,offset,allowed);if(!claimed&&count>0)bytes.addAndGet(count);return count;}
                catch(IOException error){if(!claimed){failed=true;if(failureReason.isEmpty())failureReason="cache-read-error";}throw error;}
            }
            private void check() throws IOException {if(closed&&!claimed)throw new IOException("Preparation cancelled");}
        };}
        DefaultLoadErrorHandlingPolicy retryPolicy(){return new DefaultLoadErrorHandlingPolicy(6){
            // Loader captures this budget when its task starts, before the handoff.
            // Suppress speculative retries through the delay decision, not a zero stored budget.
            @Override public long getRetryDelayMsFor(LoadErrorHandlingPolicy.LoadErrorInfo info){return claimed?super.getRetryDelayMsFor(info):C.TIME_UNSET;}
        };}
        @Override public void onTransferInitializing(DataSource source,DataSpec spec,boolean network){PlaybackStartupTrace t=trace;if(claimed&&t!=null)t.onTransferInitializing(source,spec,network);}
        @Override public void onTransferStart(DataSource source,DataSpec spec,boolean network){}
        @Override public void onBytesTransferred(DataSource source,DataSpec spec,boolean network,int bytes){PlaybackStartupTrace t=trace;if(claimed&&t!=null)t.onBytesTransferred(source,spec,network,bytes);}
        @Override public void onTransferEnd(DataSource source,DataSpec spec,boolean network){}
    }
    private static class Forward implements DataSource {
        final DataSource delegate;Forward(DataSource delegate){this.delegate=delegate;}
        @Override public void addTransferListener(TransferListener listener){delegate.addTransferListener(listener);}
        @Override public long open(DataSpec spec) throws IOException{return delegate.open(spec);}
        @Override public int read(byte[] buffer,int offset,int length) throws IOException{return delegate.read(buffer,offset,length);}
        @Override public Uri getUri(){return delegate.getUri();}
        @Override public Map<String,List<String>> getResponseHeaders(){return delegate.getResponseHeaders();}
        @Override public void close() throws IOException{delegate.close();}
    }
    final Gate gate=new Gate();
    private final EpisodePreloader.Source description;
    private final ExoPlayer player;
    private final DefaultTrackSelector selector;
    private PreloadMediaSource source;
    private final Handler playback,main;
    private final AtomicBoolean closed=new AtomicBoolean();
    private volatile boolean ready,failed;
    private final long began=android.os.SystemClock.elapsedRealtime();
    private volatile long preparedMs=-1;
    private final Runnable timeout=this::close;
    static boolean eligible(long remaining,long bufferedAhead,long heapFree) {
        return remaining>5000&&remaining<=20000&&bufferedAhead>=10000&&heapFree>=48L*1024*1024;
    }
    EpisodeSourcePreparation(Context context,ExoPlayer player,Allocator allocator,VideoCache cache,EpisodePreloader.Source description) {
        this.description=description;this.player=player;playback=new Handler(player.getPlaybackLooper());main=new Handler(player.getApplicationLooper());
        BandwidthMeter meter=DefaultBandwidthMeter.getSingletonInstance(context);
        selector=new DefaultTrackSelector(context.getApplicationContext());selector.setParameters(player.getTrackSelectionParameters());selector.init(()->{},meter);
        RendererCapabilities[] capabilities=new RendererCapabilities[player.getRendererCount()];
        for(int i=0;i<capabilities.length;i++)capabilities[i]=player.getRenderer(i).getCapabilities();
        try {
        DefaultMediaSourceFactory factory=new DefaultMediaSourceFactory(cache.preparedSource(description.api,description.revision,gate),LocalPlayback.extractors(false))
            .setLoadErrorHandlingPolicy(gate.retryPolicy());
        source=new PreloadMediaSource.Factory(factory,new PreloadMediaSource.PreloadControl(){
            @Override public boolean onSourcePrepared(PreloadMediaSource media){return !closed.get();}
            @Override public boolean onTracksSelected(PreloadMediaSource media){synchronized(EpisodeSourcePreparation.this){if(closed.get())return false;preparedMs=Math.max(0,android.os.SystemClock.elapsedRealtime()-began);ready=true;main.removeCallbacks(timeout);main.postDelayed(timeout,30000);}return false;}
            @Override public boolean onContinueLoadingRequested(PreloadMediaSource media,long bufferedUs){return !ready&&!closed.get();}
            @Override public void onUsedByPlayer(PreloadMediaSource media){}
            @Override public void onPreloadError(PreloadException error,PreloadMediaSource media){failed=true;if(!gate.claimed)close();}
        },selector,meter,capabilities,allocator,player.getPlaybackLooper()).createMediaSource(new MediaItem.Builder().setMediaId(description.item).setUri(description.url).build());
        main.postDelayed(timeout,5000);source.preload(0);
        }catch(RuntimeException failure){close();throw failure;}
    }
    synchronized MediaSource take(ExoPlayer current,String scope,String item,String revision,String url,long position,PlaybackStartupTrace trace) {
        if(!ready||failed||gate.failed||closed.get()||gate.claimed||current!=player||position!=0||!description.api.account.scope().equals(scope)||!description.item.equals(item)||!description.revision.equals(revision))return null;
        gate.claim(url,trace);main.removeCallbacks(timeout);return source;
    }
    org.json.JSONObject status(){return Json.obj("ready",ready&&!closed.get()&&!gate.failed,"failed",failed||gate.failed,"failureReason",gate.failureReason,"closed",closed.get(),"claimed",gate.claimed,"bytes",gate.bytes.get(),"preparedMs",preparedMs);}
    @Override public synchronized void close() {
        if(!closed.compareAndSet(false,true))return;
        gate.closed=true;main.removeCallbacks(timeout);if(source!=null)source.releasePreloadMediaSource();playback.post(selector::release);
    }
}
