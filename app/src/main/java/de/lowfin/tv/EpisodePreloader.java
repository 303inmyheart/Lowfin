package de.lowfin.tv;

import androidx.media3.datasource.*;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.ContentMetadataMutations;
import okhttp3.*;
import org.json.*;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.regex.*;

/** A single cancellable disk writer. It never starts playback or opens a live stream. */
@androidx.media3.common.util.UnstableApi
final class EpisodePreloader implements AutoCloseable {
    interface Request {JSONObject create(JSONObject item) throws Exception;}
    interface Events {void record(int state,long bytes,long elapsed,long budget);}
    private final Api parent;
    private final VideoCache cache;
    private final Request request;
    private final Events events;
    private final java.util.function.Predicate<JSONObject> skipIntro;
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1));
    private Job active;
    private String attempted="";
    private int attempts;
    private long retryAt;
    private boolean closed;
    private static long now(){return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());}
    private static final long RATE=1024*1024,MAX_TIME=60000;
    static final class Metadata {
        static final long MAX_AGE_MS=10000;
        private final JSONObject item;private final long requestedAt;
        Metadata(JSONObject item,long requestedAt) throws JSONException {this.item=new JSONObject(item.toString());this.requestedAt=requestedAt;}
        boolean valid(String id,long time){return time>=requestedAt&&time-requestedAt<=MAX_AGE_MS&&id.equals(item.optString("Id"));}
        JSONObject value(String id,long time) {
            if(!valid(id,time))return null;
            try{return new JSONObject(item.toString());}catch(JSONException invalid){return null;}
        }
    }
    static final class Source {
        final String item,revision,url;final Api api;
        Source(String item,String revision,String url,Api api){this.item=item;this.revision=revision;this.url=url;this.api=api;}
    }
    private static final Pattern RANGE=Pattern.compile("bytes (\\d+)-(\\d+)/(\\d+)");
    private static final class Job {
        final String from,series;final long began=now();
        final JSONObject current;final boolean stopAtSeasonEnd;
        volatile boolean cancelled,done,ready;
        volatile long bytes,budget,size,introEnd,headBytes,tailBytes,indexBytes;
        volatile boolean indexReady;
        volatile JSONObject next;
        volatile Source preparedSource;
        volatile Metadata metadata;volatile boolean metadataCancelled;boolean metadataAttempted;
        Api api;Future<?> future,metadataFuture;
        Job(String from,String series,JSONObject current,boolean stop){this.from=from;this.series=series;this.current=current;this.stopAtSeasonEnd=stop;}
    }
    EpisodePreloader(Api api,VideoCache cache,Request request,Events events){this(api,cache,request,events,item->false);}
    EpisodePreloader(Api api,VideoCache cache,Request request,Events events,java.util.function.Predicate<JSONObject> skipIntro){parent=api;this.cache=cache;this.request=request;this.events=events;this.skipIntro=skipIntro;}
    synchronized void start(String from,String series,int seconds) {start(from,series,seconds,null,false);}
    synchronized void start(JSONObject current,int seconds,boolean stop) {start(current.optString("Id"),current.optString("SeriesId"),seconds,current,stop);}
    private synchronized void start(String from,String series,int seconds,JSONObject current,boolean stop) {
        if(closed||from.isEmpty()||series.isEmpty())return;
        long now=now();
        if(active!=null&&active.from.equals(from))return;
        if(!attempted.equals(from)){attempted=from;attempts=0;retryAt=0;}
        if(attempts>=2||now<retryAt)return;
        cancel();attempts++;Job job=new Job(from,series,current,stop);active=job;
        OkHttpClient transport=parent.http.newBuilder().dispatcher(new Dispatcher()).connectTimeout(3,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS).callTimeout(10,TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).addNetworkInterceptor(chain-> {
                okhttp3.Request call=chain.request();boolean media=call.url().encodedPath().endsWith("/stream");String range=call.header("Range");
                if(media&&range==null)throw new IOException("Unbounded preload request refused");
                Response response=chain.proceed(call);
                if(media&&!validRange(response,range,job.size)){response.close();throw new IOException("Preload range unavailable or changed");}
                return response;
            }).build();
        job.api=new Api(parent.account,transport);
        try {job.future=worker.submit(()->run(job,EpisodePreloadPolicy.seconds(seconds)));}
        catch(RejectedExecutionException error){active=null;job.cancelled=true;}
    }
    static boolean validRange(Response response,String requested,long expectedSize) {
        if(response.code()!=206||requested==null||expectedSize<=0)return false;
        Matcher actual=RANGE.matcher(response.header("Content-Range",""));
        if(!actual.matches())return false;
        try {
            String[] wanted=requested.substring("bytes=".length()).split("-",-1);if(wanted.length!=2||wanted[1].isEmpty())return false;
            long start=Long.parseLong(actual.group(1)),end=Long.parseLong(actual.group(2)),total=Long.parseLong(actual.group(3));
            return total==expectedSize&&start==Long.parseLong(wanted[0])&&end>=start&&end<=Long.parseLong(wanted[1])&&end<total;
        }catch(RuntimeException error){return false;}
    }
    private void run(Job job,int seconds) {
        events.record(1,0,0,0);
        try {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            Runtime runtime=Runtime.getRuntime();if(runtime.maxMemory()-runtime.totalMemory()+runtime.freeMemory()<16*EpisodePreloadPolicy.MB)return;
            job.budget=cache.preloadBudget();if(job.budget<EpisodePreloadPolicy.MB)return;
            check(job);
            JSONArray list=Json.array(job.api.get("/Shows/"+job.series+"/Episodes","UserId",parent.account.user,"StartItemId",job.from,"Limit",2,"Fields","Overview,ParentId"),"Items");
            JSONObject next=EpisodePreloadPolicy.next(list,job.from,job.series);if(next==null)return;
            JSONObject full=job.api.item(next.optString("Id"));check(job);
            if(!"Episode".equals(full.optString("Type"))||!job.series.equals(full.optString("SeriesId"))||!next.optString("Id").equals(full.optString("Id")))return;
            if(job.stopAtSeasonEnd&&SeriesPlayback.stop(true,true,job.current,full))return;
            JSONObject body=request.create(full);body.put("IsPlayback",false);body.put("AutoOpenLiveStream",false);body.put("EnableTranscoding",false);
            JSONObject info=job.api.post("/Items/"+full.optString("Id")+"/PlaybackInfo",body,"UserId",parent.account.user);check(job);
            JSONObject source=Json.array(info,"MediaSources").optJSONObject(0);
            if(!Json.str(info,"ErrorCode").isEmpty()||!EpisodePreloadPolicy.local(source)||!source.optBoolean("SupportsDirectPlay"))return;
            String revision=EpisodePreloadPolicy.revision(full.optString("Id"),source);
            long introEnd=0;
            if(skipIntro.test(full)) {
                long duration=source.optLong("RunTimeTicks");if(duration<=0)duration=full.optLong("RunTimeTicks");
                try {introEnd=EpisodePreloadPolicy.introEnd(Json.array(job.api.get("/MediaSegments/"+full.optString("Id")),"Items"),duration/10000,seconds);}
                catch(Exception unavailable){/* Segment APIs are optional; retain ordinary bounded preloading. */}
                check(job);
            }
            boolean mp4=EpisodePreloadPolicy.mp4(source,full);
            long[] ranges=EpisodePreloadPolicy.ranges(source,seconds,mp4?Mp4PreloadIndex.dataBudget(job.budget):job.budget,introEnd);job.introEnd=introEnd;job.headBytes=ranges[0];job.tailBytes=ranges[2];if(ranges[0]<=0)return;
            job.size=source.optLong("Size");job.next=full;
            String url=job.api.url("/Videos/"+full.optString("Id")+"/stream","Static",true,"MediaSourceId",source.optString("Id"),"DeviceId",parent.account.device).toString();
            if(mp4)job.preparedSource=new Source(full.optString("Id"),revision,url,parent);
            // Explicit bounded reads: no utility fallback to an unbounded whole-file GET.
            byte[] buffer=new byte[64*1024];read(job,revision,url,0,ranges[0],buffer);
            if(ranges[2]>0)read(job,revision,url,ranges[1],ranges[2],buffer);
            if(mp4)try {
                Mp4PreloadIndex.Range index=Mp4PreloadIndex.locate(job.size,(position,length)-> {
                    byte[] header=new byte[length];read(job,revision,url,position,length,buffer,header);return header;
                });
                if(index!=null){job.indexBytes=index.length;read(job,revision,url,index.offset,index.length,buffer);job.indexReady=true;}
            }catch(CancellationException cancelled){throw cancelled;}
            catch(Exception unavailable){/* Keep useful head/tail data when the optional index cannot be cached. */}
            check(job);job.ready=true;
        }catch(Exception error){if(!job.cancelled)events.record(5,job.bytes,now()-job.began,job.budget);}
        finally {job.done=true;events.record(job.cancelled?3:job.ready?2:4,job.bytes,now()-job.began,job.budget);}
    }
    private void read(Job job,String revision,String url,long position,long length,byte[] buffer) throws Exception {
        read(job,revision,url,position,length,buffer,null);
    }
    private void read(Job job,String revision,String url,long position,long length,byte[] buffer,byte[] capture) throws Exception {
        if(position<0||length<=0||position>job.size-length||length>job.budget-job.bytes)throw new IOException("Preload byte budget exceeded");
        check(job);CacheDataSource data=cache.preloadSource(job.api,revision);if(data==null)throw new IOException("Preload cache unavailable");
        DataSpec spec=new DataSpec.Builder().setUri(url).setPosition(position).setLength(length).build();
        String key=data.getCacheKeyFactory().buildCacheKey(spec);
        if(capture==null&&data.getCache().getCachedBytes(key,position,length)==length){job.bytes+=length;return;}
        long start=now(),loaded=0;
        try {
            data.open(spec);
            // Publish the validated whole-file length before the first cache write.
            // Cancellation may leave useful spans, but must never leave a lengthless head.
            ContentMetadataMutations metadata=new ContentMetadataMutations();ContentMetadataMutations.setContentLength(metadata,job.size);
            data.getCache().applyContentMetadataMutations(key,metadata);
            while(loaded<length) {
                check(job);int count=data.read(buffer,0,(int)Math.min(buffer.length,length-loaded));
                if(count<0)throw new IOException("Preload ended before the requested range");
                if(capture!=null)System.arraycopy(buffer,0,capture,(int)loaded,count);
                loaded+=count;job.bytes+=count;
                long wait=loaded*1000/RATE-(now()-start);
                while(wait>0){check(job);Thread.sleep(Math.min(50,wait));wait=loaded*1000/RATE-(now()-start);}
            }
        }finally {data.close();}
    }
    private static void check(Job job) {
        if(job.cancelled||Thread.currentThread().isInterrupted()||now()-job.began>MAX_TIME)throw new CancellationException();
    }
    synchronized JSONObject candidate(String from) {
        Job job=active;
        if(job==null||!job.ready||job.cancelled||!job.from.equals(from)||now()-job.began>=120000)return null;
        JSONObject fresh=job.metadata==null?null:job.metadata.value(job.next.optString("Id"),now());
        return fresh==null?job.next:fresh;
    }
    /** One optional read-only refresh near the effective end, on the existing preload worker. */
    synchronized void refreshMetadata(String from,long remaining,boolean playing,long bufferedAhead) {
        Job job=active;
        if(closed||job==null||!job.ready||job.cancelled||job.metadataAttempted||!job.from.equals(from)
            ||!playing||remaining<=0||remaining>5000||bufferedAhead<remaining)return;
        job.metadataAttempted=true;
        try {job.metadataFuture=worker.submit(()-> {
            long requestedAt=now();
            try {
                if(job.cancelled||job.metadataCancelled||Thread.currentThread().isInterrupted())return;
                Api lookup=new Api(parent.account,job.api.http.newBuilder().callTimeout(2,TimeUnit.SECONDS).build());
                JSONObject full=lookup.item(job.next.optString("Id"));if(job.cancelled||job.metadataCancelled||Thread.currentThread().isInterrupted())return;
                if(!job.next.optString("Id").equals(full.optString("Id"))||!job.series.equals(full.optString("SeriesId"))||!"Episode".equals(full.optString("Type")))return;
                job.metadata=new Metadata(full,requestedAt);
            }catch(Exception unavailable){/* Actual playback keeps its ordinary fresh lookup. */}
        });}catch(RejectedExecutionException unavailable){/* Never delay the active player's handoff. */}
    }
    synchronized Metadata metadata(String from,JSONObject candidate) {
        Job job=active;
        return job!=null&&!job.cancelled&&job.ready&&job.from.equals(from)&&candidate!=null&&job.next.optString("Id").equals(candidate.optString("Id"))
            &&job.metadata!=null&&job.metadata.valid(candidate.optString("Id"),now())?job.metadata:null;
    }
    synchronized Source source(String from) {Job job=active;return job!=null&&job.ready&&!job.cancelled&&job.from.equals(from)&&now()-job.began<120000?job.preparedSource:null;}
    synchronized JSONObject status() {
        Job job=active;return Json.obj("running",job!=null&&!job.done&&!job.cancelled,"ready",job!=null&&job.ready,"bytes",job==null?0:job.bytes,"budget",job==null?0:job.budget,"attempts",attempts,"introEndMs",job==null?0:job.introEnd,"headBytes",job==null?0:job.headBytes,"tailBytes",job==null?0:job.tailBytes,"metadataReady",job!=null&&job.metadata!=null&&job.metadata.valid(job.next.optString("Id"),now()),"indexBytes",job==null?0:job.indexBytes,"indexReady",job!=null&&job.indexReady);
    }
    /** Stop speculative I/O, but keep a completed bounded result for handoff. */
    synchronized void stopDownloading() {
        if(active!=null&&!active.ready)cancel();
        else if(active!=null&&active.metadataFuture!=null&&!active.metadataFuture.isDone()) {
            active.metadataCancelled=true;active.metadataFuture.cancel(true);active.api.http.dispatcher().cancelAll();worker.purge();
        }
    }
    synchronized void cancel() {
        Job job=active;if(job==null)return;active=null;job.cancelled=true;retryAt=now()+10000;
        if(job.future!=null)job.future.cancel(true);if(job.metadataFuture!=null)job.metadataFuture.cancel(true);if(job.api!=null)job.api.http.dispatcher().cancelAll();worker.purge();
    }
    synchronized void reset(){cancel();attempted="";attempts=0;retryAt=0;}
    @Override public synchronized void close(){closed=true;cancel();worker.shutdownNow();}
}
