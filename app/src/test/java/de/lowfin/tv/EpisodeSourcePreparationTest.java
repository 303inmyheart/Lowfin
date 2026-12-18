package de.lowfin.tv;

import android.os.Looper;
import androidx.media3.common.*;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.upstream.DefaultAllocator;
import okhttp3.mockwebserver.*;
import okio.Buffer;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class EpisodeSourcePreparationTest {
    @Test public void preparationRequiresBufferAndHeapHeadroomAndAnEarlyBoundedWindow() {
        assertTrue(EpisodeSourcePreparation.eligible(15000,10000,64L*1024*1024));
        assertFalse(EpisodeSourcePreparation.eligible(5000,10000,64L*1024*1024));
        assertFalse(EpisodeSourcePreparation.eligible(21000,10000,64L*1024*1024));
        assertFalse(EpisodeSourcePreparation.eligible(15000,9999,64L*1024*1024));
        assertFalse(EpisodeSourcePreparation.eligible(15000,10000,32L*1024*1024));
    }
    @Test public void normalRetryBudgetIsRestoredOnlyAfterTheActualHandoff() {
        EpisodeSourcePreparation.Gate gate=new EpisodeSourcePreparation.Gate();
        androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy policy=gate.retryPolicy();
        DataSpec spec=new DataSpec.Builder().setUri("https://example.invalid/stream").build();
        androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo error=new androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo(
            new androidx.media3.exoplayer.source.LoadEventInfo(1,spec,0),new androidx.media3.exoplayer.source.MediaLoadData(C.DATA_TYPE_MEDIA),new IOException("fixture"),1);
        assertEquals(6,policy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA));assertEquals(C.TIME_UNSET,policy.getRetryDelayMsFor(error));
        gate.claim("https://example.invalid/stream",null);assertEquals(6,policy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA));assertTrue(policy.getRetryDelayMsFor(error)>=0);
    }
    @Test public void speculativeUpstreamCannotOpenAndRealPlaybackUsesItsFreshUri() throws Exception {
        EpisodeSourcePreparation.Gate gate=new EpisodeSourcePreparation.Gate();DataSpec[] actual={null};
        DataSource raw=new DataSource(){
            @Override public long open(DataSpec spec){actual[0]=spec;return spec.length;}
            @Override public int read(byte[] b,int offset,int length){return -1;}
            @Override public android.net.Uri getUri(){return actual[0]==null?null:actual[0].uri;}
            @Override public void addTransferListener(TransferListener listener){}
            @Override public void close(){}
        };
        DataSource upstream=gate.upstream(raw);DataSpec old=new DataSpec.Builder().setUri("https://example.invalid/stream?Static=true").setPosition(2).setLength(3).build();
        try{upstream.open(old);fail("Speculative network access allowed");}catch(IOException expected){}assertNull(actual[0]);
        gate.claim("https://example.invalid/stream?Static=true&PlaySessionId=fresh",null);assertEquals(3,upstream.open(old));
        assertEquals("fresh",actual[0].uri.getQueryParameter("PlaySessionId"));assertEquals(2,actual[0].position);assertEquals(3,actual[0].length);upstream.close();
    }
    @Test public void preparationReadsAreBoundedAndClaimedPlaybackCanContinueBeyondTheBound() throws Exception {
        EpisodeSourcePreparation.Gate gate=new EpisodeSourcePreparation.Gate();byte[] bytes=new byte[(int)EpisodeSourcePreparation.MAX_READ_BYTES+1];
        DataSource source=gate.bounded(new ByteArrayDataSource(bytes));source.open(new DataSpec.Builder().setUri("https://example.invalid/stream").build());
        byte[] buffer=new byte[65536];while(gate.bytes.get()<EpisodeSourcePreparation.MAX_READ_BYTES)assertTrue(source.read(buffer,0,buffer.length)>0);
        try{source.read(buffer,0,1);fail("Preparation exceeded budget");}catch(IOException expected){}
        gate.claim("https://example.invalid/stream",null);gate.closed=true;assertEquals(1,source.read(buffer,0,1));source.close();
    }
    @Test public void aMissingCachedRangeDoesNotCauseAnyHttpRequest() throws Exception {
        MockWebServer server=new MockWebServer();server.start();VideoCache cache=new VideoCache(RuntimeEnvironment.getApplication(),1024*1024);
        try {
            Api api=new Api(new Account(server.url("/").toString(),"user","token","User","device"));
            DataSource source=cache.preparedSource(api,"revision",new EpisodeSourcePreparation.Gate()).createDataSource();
            try{source.open(new DataSpec.Builder().setUri(server.url("/Videos/next/stream?Static=true").toString()).build());fail("Uncached preparation allowed");}
            catch(IOException expected){}finally{source.close();}assertEquals(0,server.getRequestCount());
        }finally{cache.close();server.shutdown();}
    }
    @Test public void cachedAacAndOpusTracksPrepareWithoutStartingThePlayerOrRequestingMoreMedia() throws Exception {
        for(String audio:new String[]{"aac","opus","multi"}) {
            byte[] content;try(InputStream input=getClass().getResourceAsStream("/source-preparation/"+audio+".mp4")){assertNotNull(input);content=input.readAllBytes();}
            MockWebServer server=new MockWebServer();server.enqueue(new MockResponse().setBody(new Buffer().write(content)));server.start();
            VideoCache cache=new VideoCache(RuntimeEnvironment.getApplication(),1024*1024);DefaultLoadControl control=new DefaultLoadControl();ExoPlayer player=new ExoPlayer.Builder(RuntimeEnvironment.getApplication()).setLoadControl(control).build();EpisodeSourcePreparation preparation=null;
            try {
                Api api=new Api(new Account(server.url("/").toString(),"user","token","User","device"));String url=server.url("/Videos/next/stream?Static=true&MediaSourceId=source").toString();
                DataSource data=cache.factory(api,false,false,"revision",null).createDataSource();
                try{data.open(new DataSpec.Builder().setUri(url).build());byte[] buffer=new byte[4096];while(data.read(buffer,0,buffer.length)!=-1){}}
                finally{data.close();}
                int renderers=player.getRendererCount();preparation=new EpisodeSourcePreparation(RuntimeEnvironment.getApplication(),player,control.getAllocator(),cache,new EpisodePreloader.Source("next","revision",url,api));
                long until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(6);
                while(!preparation.status().optBoolean("ready")&&!preparation.status().optBoolean("failed")&&System.nanoTime()<until){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(10);}
                assertTrue(preparation.status().toString(),preparation.status().optBoolean("ready"));assertEquals(1,server.getRequestCount());
                assertEquals(Player.STATE_IDLE,player.getPlaybackState());assertEquals(renderers,player.getRendererCount());assertEquals(0,player.getMediaItemCount());
                assertNull(preparation.take(player,api.account.scope(),"other","revision",url,0,null));
                assertNull(preparation.take(player,api.account.scope(),"next","changed",url,0,null));
                assertNull(preparation.take(player,"other-scope","next","revision",url,0,null));
                assertNull(preparation.take(player,api.account.scope(),"next","revision",url,1,null));
                preparation.gate.failed=true;assertNull(preparation.take(player,api.account.scope(),"next","revision",url,0,null));preparation.gate.failed=false;
                assertNull(preparation.take(null,api.account.scope(),"next","revision",url,0,null));
                MediaSource ready=preparation.take(player,api.account.scope(),"next","revision",url,0,null);assertNotNull(ready);
                assertNull(preparation.take(player,api.account.scope(),"next","revision",url,0,null));
                EpisodeSourcePreparation claimed=preparation;java.util.concurrent.CountDownLatch handedOff=new java.util.concurrent.CountDownLatch(1);
                java.util.concurrent.atomic.AtomicReference<Throwable> failure=new java.util.concurrent.atomic.AtomicReference<>();
                android.os.Handler playback=new android.os.Handler(player.getPlaybackLooper());
                MediaSource.MediaSourceCaller[] caller={null};androidx.media3.exoplayer.source.MediaPeriod[] period={null};
                playback.post(()-> {
                    caller[0]=(source,timeline)-> {
                        if(period[0]!=null)return;
                        try {
                            period[0]=ready.createPeriod(new MediaSource.MediaPeriodId(timeline.getUidOfPeriod(0)),control.getAllocator(),0);
                            period[0].prepare(new androidx.media3.exoplayer.source.MediaPeriod.Callback(){
                                @Override public void onPrepared(androidx.media3.exoplayer.source.MediaPeriod prepared){
                                    // Release speculative ownership while keeping the actual period alive.
                                    claimed.close();playback.post(()-> {
                                        try {assertEquals(audio.equals("multi")?3:2,prepared.getTrackGroups().length);assertTrue(timeline.getWindow(0,new Timeline.Window()).durationUs>0);}
                                        catch(Throwable error){failure.set(error);}
                                        finally{ready.releasePeriod(prepared);ready.releaseSource(caller[0]);handedOff.countDown();}
                                    });
                                }
                                @Override public void onContinueLoadingRequested(androidx.media3.exoplayer.source.MediaPeriod prepared){}
                            },0);
                        }catch(Throwable error){failure.set(error);handedOff.countDown();}
                    };
                    ready.prepareSource(caller[0],null,androidx.media3.exoplayer.analytics.PlayerId.UNSET);
                });
                assertTrue("Prepared period was not transferred",handedOff.await(3,java.util.concurrent.TimeUnit.SECONDS));
                if(failure.get()!=null)throw new AssertionError(failure.get());assertEquals(1,server.getRequestCount());
            }finally{if(preparation!=null)preparation.close();player.release();cache.close();server.shutdown();}
        }
    }
}
