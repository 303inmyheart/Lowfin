package de.lowfin.tv;

import android.os.SystemClock;
import androidx.media3.datasource.*;
import org.json.JSONObject;
import java.util.concurrent.atomic.*;
import java.util.function.LongSupplier;

/** Numeric, local startup milestones only. No URLs, item IDs, titles or per-frame polling. */
@androidx.media3.common.util.UnstableApi
final class PlaybackStartupTrace implements TransferListener {
    enum Step { OPEN, FIRST_BYTES, TRACKS, AUDIO_FORMAT, VIDEO_FORMAT, AUDIO_DECODER, VIDEO_DECODER, READY }
    private final long began;
    private final LongSupplier clock;
    private final AtomicLongArray steps=new AtomicLongArray(Step.values().length);
    private final AtomicBoolean finished=new AtomicBoolean();
    private final AtomicLong introNetworkBytes=new AtomicLong(),introLocalBytes=new AtomicLong();
    private volatile long introBegan=-1,introElapsed=-1;
    private volatile long rendered=-1,callback=-1,audioInit=-1,videoInit=-1;
    private volatile int firstBytesNetwork=-1,width=-1,height=-1,reuse=-1,reasons=-1;
    PlaybackStartupTrace(long began){this(began,SystemClock::elapsedRealtime);}
    PlaybackStartupTrace(long began,LongSupplier clock){this.began=began;this.clock=clock;for(int i=0;i<steps.length();i++)steps.set(i,-1);}
    private boolean first(Step step){return steps.compareAndSet(step.ordinal(),-1,Math.max(0,clock.getAsLong()-began));}
    void mark(Step step){first(step);}
    void videoFormat(int width,int height,int reuse,int reasons){if(first(Step.VIDEO_FORMAT)){this.width=width;this.height=height;this.reuse=reuse;this.reasons=reasons;}}
    void decoder(boolean video,long duration){if(first(video?Step.VIDEO_DECODER:Step.AUDIO_DECODER)){if(video)videoInit=duration;else audioInit=duration;}}
    boolean rendered(long timestamp){if(!finished.compareAndSet(false,true))return false;rendered=timestamp>=began?timestamp-began:-1;callback=Math.max(0,clock.getAsLong()-began);return true;}
    DataSource.Factory wrap(DataSource.Factory factory){return ()->{DataSource data=factory.createDataSource();data.addTransferListener(this);return data;};}
    void beginIntroSeek(){introNetworkBytes.set(0);introLocalBytes.set(0);introElapsed=-1;introBegan=clock.getAsLong();}
    void finishIntroSeek(){long began=introBegan;introBegan=-1;if(began>=0)introElapsed=Math.max(0,clock.getAsLong()-began);}
    JSONObject snapshot(){
        JSONObject out=new JSONObject();try {
            for(Step step:Step.values())out.put(step.name().toLowerCase(java.util.Locale.ROOT)+"Ms",steps.get(step.ordinal()));
            out.put("renderedMs",rendered).put("callbackMs",callback).put("callbackDelayMs",rendered>=0&&callback>=rendered?callback-rendered:-1);
            out.put("introSeekMs",introElapsed).put("introNetworkBytes",introNetworkBytes.get()).put("introLocalBytes",introLocalBytes.get());
            out.put("audioInitMs",audioInit).put("videoInitMs",videoInit).put("firstBytesNetwork",firstBytesNetwork);
            out.put("videoWidth",width).put("videoHeight",height).put("decoderReuseResult",reuse).put("decoderDiscardReasons",reasons);
        }catch(org.json.JSONException impossible){throw new IllegalStateException(impossible);}
        return out;
    }
    @Override public void onTransferInitializing(DataSource source,DataSpec spec,boolean network){if(!finished.get())mark(Step.OPEN);}
    @Override public void onTransferStart(DataSource source,DataSpec spec,boolean network){}
    @Override public void onBytesTransferred(DataSource source,DataSpec spec,boolean network,int bytes){
        if(introBegan>=0&&bytes>0)(network?introNetworkBytes:introLocalBytes).addAndGet(bytes);
        if(!finished.get()&&bytes>0&&steps.compareAndSet(Step.FIRST_BYTES.ordinal(),-1,Math.max(0,clock.getAsLong()-began)))firstBytesNetwork=network?1:0;
    }
    @Override public void onTransferEnd(DataSource source,DataSpec spec,boolean network){}
}
