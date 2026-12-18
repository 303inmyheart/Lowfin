package de.lowfin.tv;

import androidx.media3.datasource.*;
import androidx.media3.datasource.cache.*;
import okhttp3.mockwebserver.*;
import okio.Buffer;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class EpisodePreloadTest {
    private MockWebServer server; private VideoCache cache; private Api api; private EpisodePreloader loader;
    private byte[] media=new byte[256*1024];
    private String fixtureSeason="";
    private volatile boolean badRange,blockMetadata,missingSourceRuntime,slowMedia,wrongMetadata,blockItemRefresh;
    private final CountDownLatch metadata=new CountDownLatch(1),release=new CountDownLatch(1),refreshEntered=new CountDownLatch(1),refreshRelease=new CountDownLatch(1);
    private JSONObject source(){JSONObject value=Json.obj("Id","source","Container","mp4","Protocol","File","Size",media.length,"Bitrate",32768,"RunTimeTicks",640000000L,"SupportsDirectPlay",true,"LiveStreamId",JSONObject.NULL);if(missingSourceRuntime)value.remove("RunTimeTicks");return value;}
    private JSONObject episode(String id){return Json.obj("Id",id,"SeriesId","series","Type","Episode","IndexNumber",1,"RunTimeTicks",640000000L,"SeasonId",fixtureSeason.isEmpty()?JSONObject.NULL:fixtureSeason);}
    @Before public void setup() throws Exception {
        for(int i=0;i<media.length;i++)media[i]=(byte)(i%251);
        server=new MockWebServer();server.setDispatcher(new Dispatcher(){@Override public MockResponse dispatch(RecordedRequest r) throws InterruptedException {
            String path=r.getRequestUrl().encodedPath();
            if(path.equals("/Shows/series/Episodes")){metadata.countDown();if(blockMetadata)release.await(5,TimeUnit.SECONDS);return json(Json.obj("Items",new JSONArray().put(episode("first")).put(episode("second"))));}
            if(path.equals("/MediaSegments/second"))return json(Json.obj("Items",new JSONArray().put(Json.obj("Type","Intro","StartTicks",0,"EndTicks",200000000L))));
            if(path.equals("/Users/user/Items/second")){if(blockItemRefresh){refreshEntered.countDown();refreshRelease.await(5,TimeUnit.SECONDS);}return json(wrongMetadata?Json.obj("Id","second","SeriesId","other","Type","Episode"):episode("second"));}
            if(path.equals("/Items/second/PlaybackInfo"))return json(Json.obj("ErrorCode",JSONObject.NULL,"MediaSources",new JSONArray().put(source())));
            if(path.equals("/Videos/second/stream")) {
                String range=r.getHeader("Range");int start=0,end=media.length-1;
                if(range!=null){String[] parts=range.substring(6).split("-",-1);start=Integer.parseInt(parts[0]);if(!parts[1].isEmpty())end=Math.min(end,Integer.parseInt(parts[1]));}
                MockResponse response=new MockResponse().setBody(new Buffer().write(media,start,end-start+1));
                if(slowMedia)response.throttleBody(1024,50,TimeUnit.MILLISECONDS);
                return range==null||badRange?response:response.setResponseCode(206).setHeader("Content-Range","bytes "+start+"-"+end+"/"+media.length);
            }
            return new MockResponse().setResponseCode(404);
        }});server.start();cache=new VideoCache(RuntimeEnvironment.getApplication(),8L*1024*1024);
        api=new Api(new Account(server.url("/").toString(),"user","token","User","device"));
        loader=new EpisodePreloader(api,cache,item->new JSONObject(),(state,bytes,elapsed,budget)->{});
    }
    private static MockResponse json(JSONObject value){return new MockResponse().setHeader("Content-Type","application/json").setBody(value.toString());}
    @After public void teardown() throws Exception {release.countDown();refreshRelease.countDown();loader.close();cache.close();server.shutdown();}
    private void waitDone() throws Exception {long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);while(loader.status().optBoolean("running")&&System.nanoTime()<until)Thread.sleep(10);assertFalse(loader.status().optBoolean("running"));}
    @Test public void largeMoovOutsideTheTailIsCachedBeforeTrackPreparationWithoutStartingPlayback() throws Exception {
        loader.close();cache.close();media=SourcePreparationFixture.largeLateIndex();cache=new VideoCache(RuntimeEnvironment.getApplication(),256L*1024*1024);
        String revision=EpisodePreloadPolicy.revision("second",source());String url=api.url("/Videos/second/stream","Static",true,"MediaSourceId","source","DeviceId",api.account.device).toString();
        long[] oldRanges=EpisodePreloadPolicy.ranges(source(),15,cache.preloadBudget());
        seedRange(revision,url,0,oldRanges[0]);seedRange(revision,url,oldRanges[1],oldRanges[2]);
        androidx.media3.exoplayer.DefaultLoadControl oldControl=new androidx.media3.exoplayer.DefaultLoadControl();
        androidx.media3.exoplayer.ExoPlayer oldPlayer=new androidx.media3.exoplayer.ExoPlayer.Builder(RuntimeEnvironment.getApplication()).setLoadControl(oldControl).build();EpisodeSourcePreparation oldPrepared=null;
        int seeded=server.getRequestCount();
        try {
            oldPrepared=new EpisodeSourcePreparation(RuntimeEnvironment.getApplication(),oldPlayer,oldControl.getAllocator(),cache,new EpisodePreloader.Source("second",revision,url,api));
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);while(!oldPrepared.status().optBoolean("ready")&&!oldPrepared.status().optBoolean("failed")&&System.nanoTime()<deadline){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(10);}
            assertTrue(oldPrepared.status().toString(),oldPrepared.status().optBoolean("failed"));assertFalse(oldPrepared.status().optBoolean("ready"));
            assertEquals("uncached-range",oldPrepared.status().optString("failureReason"));assertEquals(seeded,server.getRequestCount());
        }finally{if(oldPrepared!=null)oldPrepared.close();oldPlayer.release();}
        loader=new EpisodePreloader(api,cache,item->new JSONObject(),(state,bytes,elapsed,budget)->{});loader.start("first","series",15);
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);while(loader.status().optBoolean("running")&&System.nanoTime()<until)Thread.sleep(10);
        assertFalse(loader.status().optBoolean("running"));assertNotNull(loader.candidate("first"));assertTrue(loader.status().toString(),loader.status().optBoolean("indexReady"));
        assertTrue(loader.status().optLong("indexBytes")>EpisodePreloadPolicy.TAIL_BYTES);assertTrue(loader.status().optLong("bytes")<=loader.status().optLong("budget"));
        int before=server.getRequestCount();androidx.media3.exoplayer.DefaultLoadControl control=new androidx.media3.exoplayer.DefaultLoadControl();
        androidx.media3.exoplayer.ExoPlayer player=new androidx.media3.exoplayer.ExoPlayer.Builder(RuntimeEnvironment.getApplication()).setLoadControl(control).build();EpisodeSourcePreparation prepared=null;
        try {
            prepared=new EpisodeSourcePreparation(RuntimeEnvironment.getApplication(),player,control.getAllocator(),cache,loader.source("first"));
            until=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);while(!prepared.status().optBoolean("ready")&&!prepared.status().optBoolean("failed")&&System.nanoTime()<until){org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();Thread.sleep(10);}
            assertTrue(prepared.status().toString(),prepared.status().optBoolean("ready"));assertEquals(before,server.getRequestCount());assertEquals(androidx.media3.common.Player.STATE_IDLE,player.getPlaybackState());
        }finally{if(prepared!=null)prepared.close();player.release();}
        for(int i=0;i<before;i++){RecordedRequest request=server.takeRequest();assertFalse(request.getPath().contains("Sessions"));if(request.getPath().contains("/stream"))assertTrue(request.getHeader("Range").matches("bytes=\\d+-\\d+"));}
    }
    private void seedRange(String revision,String url,long position,long length) throws Exception {
        CacheDataSource data=cache.preloadSource(api,revision);DataSpec spec=new DataSpec.Builder().setUri(url).setPosition(position).setLength(length).build();
        try {data.open(spec);ContentMetadataMutations metadata=new ContentMetadataMutations();ContentMetadataMutations.setContentLength(metadata,media.length);data.getCache().applyContentMetadataMutations(data.getCacheKeyFactory().buildCacheKey(spec),metadata);byte[] buffer=new byte[65536];while(data.read(buffer,0,buffer.length)!=-1){}}
        finally{data.close();}
    }
    @Test public void mp4PreparationRecognizesProbeAliasesAndBlankSourceContainerFallback() {
        assertTrue(EpisodePreloadPolicy.mp4(Json.obj("Container","mov,mp4,m4a,3gp,3g2,mj2"),new JSONObject()));
        assertTrue(EpisodePreloadPolicy.mp4(Json.obj("Container"," MP4 "),new JSONObject()));
        assertTrue(EpisodePreloadPolicy.mp4(Json.obj("Container",""),Json.obj("Container","mp4")));
        assertTrue(EpisodePreloadPolicy.mp4(Json.obj("Container",JSONObject.NULL),Json.obj("Container","mp4")));
        assertFalse(EpisodePreloadPolicy.mp4(Json.obj("Container",JSONObject.NULL),Json.obj("Container",JSONObject.NULL)));
        assertFalse(EpisodePreloadPolicy.mp4(Json.obj("Container","mkv"),Json.obj("Container","mp4")));
        assertFalse(EpisodePreloadPolicy.mp4(new JSONObject(),new JSONObject()));
    }
    @Test public void sourcePreparationDescriptorIsScopedToTheCompletedCurrentPreload() throws Exception {
        assertNull(loader.source("first"));loader.start("first","series",15);waitDone();EpisodePreloader.Source next=loader.source("first");assertNotNull(next);
        assertEquals("second",next.item);assertEquals(EpisodePreloadPolicy.revision("second",source()),next.revision);assertSame(api,next.api);
        assertNull(loader.source("other"));loader.cancel();assertNull(loader.source("first"));
    }
    @Test public void metadataHintExpiresAndCannotBeReusedForAnotherItemOrMutatedByItsCaller() throws Exception {
        JSONObject original=episode("second");EpisodePreloader.Metadata hint=new EpisodePreloader.Metadata(original,100);
        original.put("Id","changed");JSONObject chosen=hint.value("second",5000);assertNotNull(chosen);chosen.put("Id","changed");
        assertEquals("second",hint.value("second",5000).optString("Id"));assertNull(hint.value("other",5000));
        assertNull(hint.value("second",99));assertNull(hint.value("second",10101));
    }
    @Test public void nearEndMetadataRefreshIsOneReadOnlyRequestAndCapturedBeforeCancellation() throws Exception {
        loader.start("first","series",15);waitDone();int before=server.getRequestCount();
        loader.refreshMetadata("first",6000,true,10000);loader.refreshMetadata("first",4000,false,10000);loader.refreshMetadata("first",4000,true,3000);
        assertEquals(before,server.getRequestCount());
        loader.refreshMetadata("first",4000,true,10000);
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);while(!loader.status().optBoolean("metadataReady")&&System.nanoTime()<until)Thread.sleep(10);
        assertTrue(loader.status().optBoolean("metadataReady"));assertEquals(before+1,server.getRequestCount());
        loader.refreshMetadata("first",3000,true,10000);JSONObject candidate=loader.candidate("first");EpisodePreloader.Metadata hint=loader.metadata("first",candidate);
        assertNotNull(hint);assertNull(loader.metadata("other",candidate));assertNull(loader.metadata("first",episode("other")));
        loader.cancel();assertNull(loader.metadata("first",candidate));assertNotNull(hint.value("second",TimeUnit.NANOSECONDS.toMillis(System.nanoTime())));
        for(int i=0;i<before+1;i++){RecordedRequest request=server.takeRequest();assertFalse(request.getPath().contains("Sessions"));if(i==before){assertEquals("GET",request.getMethod());assertTrue(request.getPath().startsWith("/Users/user/Items/second"));}}
    }
    @Test public void changedSeriesMetadataCannotReplaceTheChosenEpisode() throws Exception {
        loader.start("first","series",15);waitDone();int before=server.getRequestCount();wrongMetadata=true;
        loader.refreshMetadata("first",4000,true,10000);
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(server.getRequestCount()==before&&System.nanoTime()<until)Thread.sleep(10);
        assertEquals(before+1,server.getRequestCount());assertNull(loader.metadata("first",loader.candidate("first")));
        assertEquals("series",loader.candidate("first").optString("SeriesId"));
    }
    @Test public void pressureCancelsPendingMetadataWithoutDiscardingTheReadyVideo() throws Exception {
        loader.start("first","series",15);waitDone();blockItemRefresh=true;loader.refreshMetadata("first",4000,true,10000);
        assertTrue(refreshEntered.await(3,TimeUnit.SECONDS));loader.stopDownloading();refreshRelease.countDown();
        assertNotNull(loader.candidate("first"));assertFalse(loader.status().optBoolean("metadataReady"));assertNull(loader.metadata("first",loader.candidate("first")));
    }
    @Test public void policyUsesOutroAndRequiresHealthyCurrentBuffer() throws Exception {
        JSONArray segments=new JSONArray().put(Json.obj("Type","Outro","StartTicks",9000000000L,"EndTicks",10000000000L));
        assertEquals(900000,EpisodePreloadPolicy.end(1000000,segments,true));assertEquals(1000000,EpisodePreloadPolicy.end(1000000,segments,false));
        assertTrue(EpisodePreloadPolicy.eligible(850000,1000000,10000,900000,true,30));
        assertFalse(EpisodePreloadPolicy.eligible(850000,1000000,9999,900000,true,30));
        assertFalse(EpisodePreloadPolicy.eligible(850000,0,10000,900000,true,30));
        assertFalse(EpisodePreloadPolicy.eligible(850000,1000000,10000,900000,false,30));
        assertEquals(30,EpisodePreloadPolicy.seconds(999));assertEquals(60,EpisodePreloadPolicy.seconds(60));
    }
    @Test public void rangesStayBoundedAndRevisionTracksSourceChanges() throws Exception {
        JSONObject source=source().put("Size",1000000000L).put("Bitrate",100000000);
        long[] ranges=EpisodePreloadPolicy.ranges(source,60,64L*1024*1024);
        assertTrue(ranges[0]+ranges[2]<=32L*1024*1024);assertTrue(ranges[1]>=ranges[0]);assertEquals(source.getLong("Size"),ranges[1]+ranges[2]);
        assertEquals(0,EpisodePreloadPolicy.ranges(source,30,0)[0]);
        String revision=EpisodePreloadPolicy.revision("second",source);assertEquals(64,revision.length());
        assertNotEquals(revision,EpisodePreloadPolicy.revision("second",source.put("Size",1000000001L)));
        assertEquals("",EpisodePreloadPolicy.revision("second",source.put("IsRemote",true)));
        assertNull(EpisodePreloadPolicy.next(new JSONArray().put(episode("wrong")).put(episode("second")),"first","series"));
        assertNull(EpisodePreloadPolicy.next(new JSONArray().put(episode("first")).put(episode("second").put("SeriesId","other")),"first","series"));
    }
    @Test public void boundedPreloadIsReusedWithoutTruncatingRealPlaybackOrStartingSession() throws Exception {
        loader.start("first","series",15);waitDone();assertNotNull(loader.candidate("first"));
        int before=server.getRequestCount();assertEquals(5,before);
        for(int i=0;i<before;i++) {
            RecordedRequest r=server.takeRequest();assertFalse(r.getPath().contains("Sessions"));
            if(r.getPath().contains("PlaybackInfo")){JSONObject body=new JSONObject(r.getBody().readUtf8());assertFalse(body.getBoolean("IsPlayback"));assertFalse(body.getBoolean("AutoOpenLiveStream"));assertFalse(body.getBoolean("EnableTranscoding"));}
            if(r.getPath().contains("/stream"))assertTrue(r.getHeader("Range").matches("bytes=\\d+-\\d+"));
        }
        String url=api.url("/Videos/second/stream","Static",true,"MediaSourceId","source","DeviceId","device","PlaySessionId","actual").toString();
        VideoCache.ReadStats stats=new VideoCache.ReadStats();
        DataSource data=cache.factory(api,false,false,EpisodePreloadPolicy.revision("second",source()),stats).createDataSource();
        ByteArrayOutputStream result=new ByteArrayOutputStream();try {long length=data.open(new DataSpec.Builder().setUri(url).build());assertTrue(length==media.length||length==androidx.media3.common.C.LENGTH_UNSET);byte[] buffer=new byte[8192];int n;while((n=data.read(buffer,0,buffer.length))!=-1)result.write(buffer,0,n);}finally{data.close();}
        assertArrayEquals(media,result.toByteArray());assertTrue(stats.cachedBytes.get()>0);assertEquals(before+1,server.getRequestCount());
    }
    @Test public void knownOpeningIntroExtendsHeadWithinTheSameBudget() throws Exception {
        JSONArray segments=new JSONArray().put(Json.obj("Type","Intro","StartTicks",0,"EndTicks",450000000L));
        long end=EpisodePreloadPolicy.introEnd(segments,120000,30);assertEquals(45000,end);
        long[] ordinary=EpisodePreloadPolicy.ranges(source(),30,1024*1024),extended=EpisodePreloadPolicy.ranges(source(),30,1024*1024,end);
        assertTrue(extended[0]>ordinary[0]);assertTrue(extended[0]+extended[2]<=1024*1024);assertEquals(0,EpisodePreloadPolicy.introEnd(segments,10000,30));
        segments=new JSONArray().put(Json.obj("Type","Intro","StartTicks",900000000L,"EndTicks",1100000000L));assertEquals(0,EpisodePreloadPolicy.introEnd(segments,120000,30));
    }
    @Test public void enabledIntroSkipExtendsPreloadUsingOptionalSegmentData() throws Exception {
        loader.close();loader=new EpisodePreloader(api,cache,item->new JSONObject(),(a,b,c,d)->{},item->true);
        loader.start("first","series",15);waitDone();assertNotNull(loader.candidate("first"));assertEquals(6,server.getRequestCount());
        long[] ordinary=EpisodePreloadPolicy.ranges(source(),15,cache.preloadBudget());
        assertTrue(loader.status().optLong("bytes")>ordinary[0]+ordinary[2]);
    }
    @Test public void keepingPremiereIntroUsesNormalHeadWithoutSegmentLookup() throws Exception {
        android.content.SharedPreferences settings=RuntimeEnvironment.getApplication().getSharedPreferences("intro-test",0);
        settings.edit().putBoolean("skipIntro",true).putBoolean("keepSeasonPremiereIntro",true).commit();
        loader.close();loader=new EpisodePreloader(api,cache,item->new JSONObject(),(a,b,c,d)->{},item->PlaybackPolicy.autoSkip("Intro",item,settings));
        loader.start("first","series",15);waitDone();assertNotNull(loader.candidate("first"));assertEquals(5,server.getRequestCount());
    }
    @Test public void resourcePressureRetainsCompletedPreloadWithoutAnotherAttempt() throws Exception {
        loader.start("first","series",15);waitDone();assertNotNull(loader.candidate("first"));int requests=server.getRequestCount();
        loader.stopDownloading();loader.start("first","series",15);assertNotNull(loader.candidate("first"));assertEquals(requests,server.getRequestCount());assertEquals(1,loader.status().optInt("attempts"));
        loader.reset();assertNull(loader.candidate("first"));
    }
    @Test public void resourcePressureStillCancelsAnIncompletePreload() throws Exception {
        blockMetadata=true;loader.start("first","series",15);assertTrue(metadata.await(5,TimeUnit.SECONDS));
        loader.stopDownloading();release.countDown();assertNull(loader.candidate("first"));assertFalse(loader.status().optBoolean("running"));
    }
    @Test public void introPrefetchUsesItemRuntimeWhenSourceRuntimeIsMissing() throws Exception {
        missingSourceRuntime=true;loader.close();loader=new EpisodePreloader(api,cache,item->new JSONObject(),(a,b,c,d)->{},item->true);
        loader.start("first","series",15);waitDone();assertNotNull(loader.candidate("first"));assertEquals(20000,loader.status().optLong("introEndMs"));
        assertTrue(loader.status().optLong("headBytes")>EpisodePreloadPolicy.ranges(source(),15,cache.preloadBudget())[0]);
    }
    @Test public void interruptedHeadRetainsWholeFileLengthForSubsequentPlayback() throws Exception {
        slowMedia=true;loader.close();CountDownLatch cancelled=new CountDownLatch(1);
        loader=new EpisodePreloader(api,cache,item->new JSONObject(),(state,bytes,elapsed,budget)->{if(state==3)cancelled.countDown();});
        loader.start("first","series",15);
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(loader.status().optLong("bytes")<8192&&loader.status().optBoolean("running")&&System.nanoTime()<until)Thread.sleep(10);
        long partial=loader.status().optLong("bytes");assertTrue(partial>=8192);assertTrue(partial<EpisodePreloadPolicy.ranges(source(),15,cache.preloadBudget())[0]);
        loader.stopDownloading();assertTrue(cancelled.await(3,TimeUnit.SECONDS));assertNull(loader.candidate("first"));slowMedia=false;
        String url=api.url("/Videos/second/stream","Static",true,"MediaSourceId","source","DeviceId","device","PlaySessionId","actual-after-cancel").toString();
        VideoCache.ReadStats stats=new VideoCache.ReadStats();
        DataSource data=cache.factory(api,false,false,EpisodePreloadPolicy.revision("second",source()),stats).createDataSource();
        ByteArrayOutputStream result=new ByteArrayOutputStream();
        try {
            assertEquals("A partial cached head must not hide the finite stream length",media.length,data.open(new DataSpec.Builder().setUri(url).build()));
            byte[] buffer=new byte[8192];int count;while((count=data.read(buffer,0,buffer.length))!=-1)result.write(buffer,0,count);
        }finally{data.close();}
        assertArrayEquals(media,result.toByteArray());assertTrue(stats.cachedBytes.get()>0);
    }
    private String playbackUrl(){return api.url("/Videos/second/stream","Static",true,"MediaSourceId","source","PlaySessionId","repair-test").toString();}
    private void seedLegacyPartialEntry() throws Exception {
        CacheDataSource data=cache.preloadSource(api,EpisodePreloadPolicy.revision("second",source()));
        DataSpec spec=new DataSpec.Builder().setUri(playbackUrl()).setLength(8192).build();
        try {data.open(spec);byte[] buffer=new byte[8192];int count=0,n;while(count<buffer.length&&(n=data.read(buffer,count,buffer.length-count))>0)count+=n;assertEquals(buffer.length,count);}
        finally {data.close();}
        String key=data.getCacheKeyFactory().buildCacheKey(spec);
        ContentMetadataMutations mutation=new ContentMetadataMutations();ContentMetadataMutations.setContentLength(mutation,-1);
        data.getCache().applyContentMetadataMutations(key,mutation);
        assertEquals(8192,data.getCache().getCachedBytes(key,0,8192));
    }
    @Test public void legacyPartialLengthIsRepairedOnceWithAnAuthenticatedSingleByteRequest() throws Exception {
        seedLegacyPartialEntry();int before=server.getRequestCount();server.takeRequest();
        String revision=EpisodePreloadPolicy.revision("second",source());
        assertTrue(cache.repairLength(api,playbackUrl(),revision,media.length));assertEquals(before+1,server.getRequestCount());
        RecordedRequest validation=server.takeRequest();assertEquals("bytes=0-0",validation.getHeader("Range"));assertEquals(api.authorization(),validation.getHeader("Authorization"));
        assertTrue(cache.repairLength(api,playbackUrl(),revision,media.length));assertEquals(before+1,server.getRequestCount());
        VideoCache.ReadStats stats=new VideoCache.ReadStats();
        DataSource data=cache.factory(api,false,false,revision,stats).createDataSource();
        try {assertEquals(media.length,data.open(new DataSpec.Builder().setUri(playbackUrl()).build()));byte[] first=new byte[4096];assertEquals(first.length,data.read(first,0,first.length));assertArrayEquals(java.util.Arrays.copyOf(media,first.length),first);}
        finally {data.close();}
        assertEquals(4096,stats.cachedBytes.get());assertEquals(before+1,server.getRequestCount());
        data=cache.factory(api,false,false,revision,null).createDataSource();
        try {assertEquals(4096,data.open(new DataSpec.Builder().setUri(playbackUrl()).setPosition(media.length-4096).build()));byte[] tail=new byte[4096];int read=0;while(read<tail.length){int n=data.read(tail,read,tail.length-read);assertTrue(n>0);read+=n;}assertArrayEquals(java.util.Arrays.copyOfRange(media,media.length-4096,media.length),tail);}
        finally {data.close();}
    }
    @Test public void unavailableLegacyRepairBypassesCacheWithoutDeletingIt() throws Exception {
        seedLegacyPartialEntry();badRange=true;String revision=EpisodePreloadPolicy.revision("second",source());
        assertFalse(cache.repairLength(api,playbackUrl(),revision,media.length));
        VideoCache.ReadStats stats=new VideoCache.ReadStats();DataSource data=cache.factory(api,false,false,revision,stats,false).createDataSource();
        try {assertEquals(media.length,data.open(new DataSpec.Builder().setUri(playbackUrl()).build()));byte[] first=new byte[4096];assertEquals(first.length,data.read(first,0,first.length));assertArrayEquals(java.util.Arrays.copyOf(media,first.length),first);}
        finally {data.close();}
        assertEquals(0,stats.cachedBytes.get());badRange=false;
        assertTrue(cache.repairLength(api,playbackUrl(),revision,media.length));
        data=cache.factory(api,false,false,revision,stats).createDataSource();
        try {assertEquals(media.length,data.open(new DataSpec.Builder().setUri(playbackUrl()).build()));assertEquals(4096,data.read(new byte[4096],0,4096));}finally{data.close();}
        assertEquals(4096,stats.cachedBytes.get());
    }
    @Test public void missingCacheAndUntrustedLengthDoNotTriggerValidationRequests() throws Exception {
        String revision=EpisodePreloadPolicy.revision("second",source());
        assertTrue(cache.repairLength(api,playbackUrl(),revision,media.length));assertEquals(0,server.getRequestCount());
        seedLegacyPartialEntry();int before=server.getRequestCount();
        assertFalse(cache.repairLength(api,playbackUrl(),revision,media.length+1));assertEquals(before+1,server.getRequestCount());
        String external="https://example.invalid/Videos/second/stream?Static=true";
        CacheDataSource cached=cache.preloadSource(api,revision);ContentMetadataMutations wrong=new ContentMetadataMutations();ContentMetadataMutations.setContentLength(wrong,1);
        cached.getCache().applyContentMetadataMutations(cached.getCacheKeyFactory().buildCacheKey(new DataSpec.Builder().setUri(external).build()),wrong);
        assertFalse(cache.repairLength(api,external,revision,media.length));assertEquals(before+1,server.getRequestCount());
        cache.close();cache=new VideoCache(RuntimeEnvironment.getApplication(),0);
        assertTrue(cache.repairLength(api,playbackUrl(),revision,media.length));assertEquals(before+1,server.getRequestCount());
    }
    @Test public void configuredSeasonBoundaryStopsBeforeMediaNegotiationOrDownload() throws Exception {
        fixtureSeason="following-season";JSONObject current=episode("first").put("SeasonId","previous-season");
        loader.start(current,15,true);waitDone();assertNull(loader.candidate("first"));
        assertEquals(2,server.getRequestCount());assertEquals(0,loader.status().optLong("bytes"));
    }
    @Test public void sameSeasonContinuesPreloadingWhenSeasonStopIsEnabled() throws Exception {
        fixtureSeason="same";loader.start(episode("first"),15,true);waitDone();assertNotNull(loader.candidate("first"));assertEquals(5,server.getRequestCount());
    }
    @Test public void cacheOffMakesNoSpeculativeApiCalls() throws Exception {
        loader.close();cache.close();cache=new VideoCache(RuntimeEnvironment.getApplication(),0);loader=new EpisodePreloader(api,cache,item->new JSONObject(),(a,b,c,d)->{});
        loader.start("first","series",30);waitDone();assertEquals(0,server.getRequestCount());assertNull(loader.candidate("first"));
    }
    @Test public void ignoredRangesAreRejectedAndNeverTriggerUnboundedRetry() throws Exception {
        badRange=true;loader.start("first","series",15);waitDone();assertNull(loader.candidate("first"));assertEquals(4,server.getRequestCount());
        RecordedRequest r=null;for(int i=0;i<4;i++)r=server.takeRequest();assertNotNull(r.getHeader("Range"));
    }
    @Test public void cancellationDoesNotCancelParentCallsOrOfferStaleEpisode() throws Exception {
        blockMetadata=true;loader.start("first","series",15);assertTrue(metadata.await(5,TimeUnit.SECONDS));
        okhttp3.Call parent=api.http.newCall(new okhttp3.Request.Builder().url(server.url("/unrelated")).build());
        loader.cancel();release.countDown();assertFalse(parent.isCanceled());assertNull(loader.candidate("first"));
        try(okhttp3.Response response=parent.execute()){assertEquals(404,response.code());}
    }
    @Test public void mismatchedRangesCannotPoisonTheCache() {
        okhttp3.Request request=new okhttp3.Request.Builder().url("http://localhost/").build();
        okhttp3.Response response=new okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1).code(206).message("Partial").header("Content-Range","bytes 1-9/100").build();
        assertFalse(EpisodePreloader.validRange(response,"bytes=0-9",100));
        response=response.newBuilder().header("Content-Range","bytes 0-9/101").build();assertFalse(EpisodePreloader.validRange(response,"bytes=0-9",100));
        response=response.newBuilder().header("Content-Range","bytes 0-9/100").build();assertTrue(EpisodePreloader.validRange(response,"bytes=0-9",100));assertFalse(EpisodePreloader.validRange(response,"bytes=0-",100));
    }
}
