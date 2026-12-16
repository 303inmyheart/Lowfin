package de.lowfin.tv;

import okhttp3.mockwebserver.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
public class CachePruningTest {
    private static final String GONE="11111111111111111111111111111111",KEEP="22222222222222222222222222222222";
    private Library library;private MockWebServer server;private Api api;private String scope;
    private volatile int missingStatus=404;private volatile boolean malformed,filtered,late,timeout;
    @Before public void setup() throws Exception {
        scope="pruning-"+UUID.randomUUID();library=new Library(RuntimeEnvironment.getApplication(),scope);server=new MockWebServer();
        server.setDispatcher(new Dispatcher(){@Override public MockResponse dispatch(RecordedRequest request){
            String path=request.getRequestUrl().encodedPath();
            if(path.endsWith("/capabilities"))return ok(Json.obj("available",true,"apiVersion",1,"features",Json.arr("incrementalCache")));
            if(path.equals("/Items")){
                if(timeout)return new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE);
                if(malformed)return ok(Json.obj("Items",new JSONArray()));
                String ids=request.getRequestUrl().queryParameter("Ids");JSONArray values=new JSONArray();if(ids.contains(KEEP)&&!filtered)values.put(Json.obj("Id",KEEP));
                return ok(Json.obj("Items",values,"TotalRecordCount",values.length()));
            }
            if(path.equals("/Users/user/Items/"+KEEP))return ok(movie(KEEP));
            if(late)library.put(Json.arr(movie(GONE)),System.currentTimeMillis()+1000);
            return new MockResponse().setResponseCode(missingStatus);
        }});server.start();api=new Api(new Account(server.url("/").toString(),"user","token","User","device"));
        library.put(Json.arr(movie(GONE),movie(KEEP)),1);library.state("cacheCursor","anchor");library.state("lastSync","1");
    }
    private static JSONObject movie(String id){return Json.obj("Id",id,"Type","Movie","Name","Example","Genres",Json.arr("Horror"),"ImageTags",Json.obj("Primary","tag"));}
    private static MockResponse ok(JSONObject value){return new MockResponse().setHeader("Content-Type","application/json").setBody(value.toString());}
    @After public void close() throws Exception {library.close();server.shutdown();}
    @Test public void removesOnlyConfirmedEntriesSnapshotsAndProviderDataAndKeepsCursor() throws Exception {
        library.state("home-0",Json.arr(movie(GONE),movie(KEEP)).toString());library.state("homeRecommendations",Json.arr(Json.obj("Items",Json.arr(movie(GONE),movie(KEEP)))).toString());
        library.state("ratings-values-"+GONE,"scores");library.state("companion-ratings-"+GONE+"-fingerprint","scores");
        library.pruning.begin();assertTrue(library.pruning.step(api,128,()->true));assertNull(library.item(GONE));assertNotNull(library.item(KEEP));
        assertEquals("anchor",library.state("cacheCursor"));assertEquals("",library.state("ratings-values-"+GONE));assertEquals("",library.state("companion-ratings-"+GONE+"-fingerprint"));
        assertEquals(KEEP,new JSONArray(library.state("home-0")).getJSONObject(0).getString("Id"));assertEquals(1,new JSONArray(library.state("homeRecommendations")).getJSONObject(0).getJSONArray("Items").length());
        assertEquals(1,library.pruning.garbage(10).size());library.pruning.collected(GONE);assertTrue(library.pruning.garbage(10).isEmpty());assertTrue(library.pruning.deleted(GONE));
        assertFalse(library.pruning.step(api,128,()->true));assertFalse(library.pruning.pending());assertEquals("1",library.state("cacheDeletionVersion"));
        assertEquals(2,server.getRequestCount());
    }
    @Test public void malformedAndAuthorizationFailuresCannotDeleteOrAdvance() throws Exception {
        library.pruning.begin();malformed=true;assertThrows(Exception.class,()->library.pruning.step(api,128,()->true));assertNotNull(library.item(GONE));assertEquals("",library.state("cacheDeletionAfter"));
        malformed=false;missingStatus=503;assertThrows(Api.Failure.class,()->library.pruning.step(api,128,()->true));assertNotNull(library.item(GONE));assertTrue(library.pruning.garbage(10).isEmpty());
        missingStatus=403;assertThrows(Api.Failure.class,()->library.pruning.step(api,128,()->true));assertNotNull(library.item(GONE));
    }
    @Test public void timedOutValidationCannotDeleteOrAdvance() throws Exception {
        timeout=true;library.pruning.begin();Api bounded=new Api(api.account,api.http.newBuilder().callTimeout(150,java.util.concurrent.TimeUnit.MILLISECONDS).build());
        assertThrows(java.io.IOException.class,()->library.pruning.step(bounded,128,()->true));assertNotNull(library.item(GONE));assertEquals("",library.state("cacheDeletionAfter"));assertTrue(library.pruning.garbage(10).isEmpty());
    }
    @Test public void individualConfirmationProtectsItemsHiddenByListFilters() throws Exception {
        filtered=true;assertEquals(Collections.singleton(GONE),CachePruning.missing(api,Arrays.asList(GONE,KEEP)));assertNotNull(library.item(KEEP));
    }
    @Test public void resumesAfterRestartWithoutRecheckingEarlierPages() throws Exception {
        library.pruning.begin();library.pruning.step(api,1,()->true);assertEquals(GONE,library.state("cacheDeletionAfter"));library.close();library=new Library(RuntimeEnvironment.getApplication(),scope);
        assertTrue(library.pruning.pending());assertEquals(1,library.pruning.garbage(10).size());library.pruning.step(api,1,()->true);assertFalse(library.pruning.step(api,1,()->true));assertNotNull(library.item(KEEP));assertEquals(3,server.getRequestCount());
    }
    @Test public void staleResponsesCannotResurrectAndAuthoritativeChangesCanReadd() throws Exception {
        library.pruning.begin();library.pruning.step(api,128,()->true);library.put(movie(GONE));library.put(Json.arr(movie(GONE)),System.currentTimeMillis());assertNull(library.item(GONE));
        library.applyCacheChanges(Json.obj("cursor","next","changes",Json.arr(Json.obj("item",movie(GONE),"libraries",Json.arr("root")))));assertNotNull(library.item(GONE));assertFalse(library.pruning.deleted(GONE));assertTrue(library.pruning.garbage(10).isEmpty());
    }
    @Test public void newerLocalMetadataAndAnAbandonedAccountArePreserved() throws Exception {
        late=true;library.pruning.begin();library.pruning.step(api,128,()->true);assertNotNull(library.item(GONE));
        late=false;library.pruning.begin();assertThrows(java.util.concurrent.CancellationException.class,()->library.pruning.step(api,128,()->false));assertEquals("",library.state("cacheDeletionAfter"));assertNotNull(library.item(GONE));
    }
    @Test public void nativeFullSyncUsesTheSameGarbageQueueAndCanReintroduceMedia() throws Exception {
        library.completeSync(2);assertNull(library.item(GONE));assertEquals(2,library.pruning.garbage(10).size());
        library.putSnapshot(Json.arr(movie(GONE)),3);assertNotNull(library.item(GONE));assertFalse(library.pruning.deleted(GONE));assertTrue(library.pruning.deleted(KEEP));
    }
    @Test public void completedFullBaselineDoesNotNeedRedundantMembershipValidation() {
        library.pruning.begin();library.checkpointSync(0,"fresh-baseline",false);assertFalse(library.pruning.pending());assertEquals("1",library.state("cacheDeletionVersion"));assertNotNull(library.item(KEEP));
    }
    @Test public void upgradingAnExistingCacheStartsIdValidationWithoutAFullRebuild() throws Exception {
        LowfinApp app=(LowfinApp)RuntimeEnvironment.getApplication();CompanionApi companion=new CompanionApi(app,api,library);app.library=library;app.companion=companion;app.settings.edit().putBoolean("autoPrecache",true).apply();
        CacheChanges changes=new CacheChanges(app,companion,null);
        java.util.concurrent.ScheduledThreadPoolExecutor timer=new java.util.concurrent.ScheduledThreadPoolExecutor(1){@Override public java.util.concurrent.ScheduledFuture<?> schedule(Runnable task,long delay,java.util.concurrent.TimeUnit unit){return super.schedule(task,1,java.util.concurrent.TimeUnit.DAYS);}};
        org.robolectric.util.ReflectionHelpers.setField(changes,"worker",timer);
        try{
            org.robolectric.util.ReflectionHelpers.setField(changes,"active",true);org.robolectric.util.ReflectionHelpers.setField(changes,"notBefore",0L);
            java.lang.reflect.Method tick=CacheChanges.class.getDeclaredMethod("tick");tick.setAccessible(true);tick.invoke(changes);assertNull(library.item(GONE));assertNotNull(library.item(KEEP));
            tick.invoke(changes);assertFalse(library.pruning.pending());assertEquals("1",library.state("cacheDeletionVersion"));assertNull(Shadows.shadowOf(app).getNextStartedService());assertEquals("anchor",library.state("cacheCursor"));
        }finally{changes.close();}
    }
    @Test public void validatedEmptyCacheDoesNotTriggerAnEndlessFullPrecache() throws Exception {
        library.completeSync(2);library.state("cacheDeletionVersion","1");assertFalse(CacheChanges.needsBaseline(library));
    }
    @Test public void memoizedChecksStayBoundedAndObserveCommittedDeletionsAndReadds() throws Exception {
        assertFalse(library.pruning.deleted(GONE));android.util.LruCache<String,Boolean> memo=org.robolectric.util.ReflectionHelpers.getField(library.pruning,"tombstones");int hits=memo.hitCount();
        for(int i=0;i<100;i++)assertFalse(library.pruning.deleted(GONE));assertEquals(hits+100,memo.hitCount());
        library.completeSync(2);assertTrue(library.pruning.deleted(GONE));
        library.applyCacheChanges(Json.obj("cursor","readded","changes",Json.arr(Json.obj("item",movie(GONE),"libraries",Json.arr("root")))));assertFalse(library.pruning.deleted(GONE));
        for(int i=0;i<1000;i++)library.pruning.deleted(String.format(java.util.Locale.ROOT,"%032x",i));assertEquals(512,memo.size());
    }
    @Test public void memoizedChecksNeverEscapeAnUncommittedOrRolledBackWrite() throws Exception {
        assertFalse(library.pruning.deleted(GONE));
        synchronized(library){android.database.sqlite.SQLiteDatabase db=library.getWritableDatabase();db.beginTransaction();try{library.pruning.remove(db,Collections.singleton(GONE),Long.MAX_VALUE);assertTrue(library.pruning.deleted(GONE));}finally{db.endTransaction();}}
        assertFalse(library.pruning.deleted(GONE));assertNotNull(library.item(GONE));library.completeSync(2);assertTrue(library.pruning.deleted(GONE));
        synchronized(library){android.database.sqlite.SQLiteDatabase db=library.getWritableDatabase();db.beginTransaction();try{library.pruning.revive(movie(GONE));assertFalse(library.pruning.deleted(GONE));}finally{db.endTransaction();}}
        assertTrue(library.pruning.deleted(GONE));
    }
    @Test public void artworkGarbageRetainsReferencesWithoutBulkyPlaybackAndCastMetadata() throws Exception {
        JSONObject rich=movie(GONE).put("Overview","x".repeat(50000)).put("People",Json.arr(Json.obj("Name","Example actor"))).put("MediaSources",Json.arr(Json.obj("Path","example"))).put("ParentLogoItemId",KEEP).put("ParentLogoImageTag","logo");
        library.put(Json.arr(rich),1);library.completeSync(2);JSONObject queued=library.pruning.garbage(10).stream().filter(j->GONE.equals(j.optString("Id"))).findFirst().get();
        assertFalse(queued.has("Overview"));assertFalse(queued.has("People"));assertFalse(queued.has("MediaSources"));assertEquals(KEEP,queued.getString("ParentLogoItemId"));assertEquals("logo",queued.getString("ParentLogoImageTag"));assertEquals("tag",queued.getJSONObject("ImageTags").getString("Primary"));assertTrue(queued.toString().length()<1000);
    }
    @Test public void pendingCleanupIndexIsAddedToExistingVersionNineCachesWithoutRebuild() {
        library.getWritableDatabase().execSQL("DROP INDEX cache_removed_pending");library.close();library=new Library(RuntimeEnvironment.getApplication(),scope);
        assertEquals(9,library.getReadableDatabase().getVersion());assertNotNull(library.item(KEEP));
        try(android.database.Cursor plan=library.getReadableDatabase().rawQuery("EXPLAIN QUERY PLAN SELECT json FROM cache_removed WHERE pending=1 LIMIT 8",null)){
            StringBuilder details=new StringBuilder();while(plan.moveToNext())details.append(plan.getString(3));assertTrue(details.toString(),details.toString().contains("cache_removed_pending"));
        }
    }
    @Test public void indexedRatingRemovalKeepsNeighboringIdsAndUnrelatedKeys() throws Exception {
        for(String prefix:new String[]{"ratings-","companion-ratings-"}){library.state(prefix+GONE+"-a","gone");library.state(prefix+GONE+"-b","gone");library.state(prefix+KEEP+"-a","keep");library.state(prefix+GONE+".","keep-boundary");}
        library.pruning.begin();library.pruning.step(api,128,()->true);
        for(String prefix:new String[]{"ratings-","companion-ratings-"}){assertEquals("",library.state(prefix+GONE+"-a"));assertEquals("",library.state(prefix+GONE+"-b"));assertEquals("keep",library.state(prefix+KEEP+"-a"));assertEquals("keep-boundary",library.state(prefix+GONE+"."));}
    }

    @Test public void cleanupBacklogDrainsBeforeAnotherNetworkPoll() throws Exception {
        JSONArray old=new JSONArray();for(int i=3;i<63;i++)old.put(movie(String.format(java.util.Locale.ROOT,"%032x",i)));library.put(old,1);library.completeSync(2);
        LowfinApp app=(LowfinApp)RuntimeEnvironment.getApplication();CompanionApi companion=new CompanionApi(app,api,library);app.library=library;app.companion=companion;app.settings.edit().putBoolean("autoPrecache",true).apply();
        Images images=new Images(app,api,api.account.scope());CacheChanges changes=new CacheChanges(app,companion,images);
        java.util.concurrent.ScheduledThreadPoolExecutor timer=new java.util.concurrent.ScheduledThreadPoolExecutor(1){@Override public java.util.concurrent.ScheduledFuture<?> schedule(Runnable task,long delay,java.util.concurrent.TimeUnit unit){return super.schedule(task,1,java.util.concurrent.TimeUnit.DAYS);}};
        org.robolectric.util.ReflectionHelpers.setField(changes,"worker",timer);
        try{org.robolectric.util.ReflectionHelpers.setField(changes,"active",true);org.robolectric.util.ReflectionHelpers.setField(changes,"notBefore",0L);java.lang.reflect.Method tick=CacheChanges.class.getDeclaredMethod("tick");tick.setAccessible(true);
            tick.invoke(changes);assertEquals(30,library.pruning.garbage(128).size());assertEquals(0,server.getRequestCount());
            tick.invoke(changes);assertTrue(library.pruning.garbage(128).isEmpty());assertEquals(1,server.getRequestCount());
        }finally{changes.close();images.close();}
    }

    @Test public void artworkChecksDoNotWaitForMetadataWriterAndRespectRemoval() throws Exception {
        java.util.concurrent.ExecutorService reader=java.util.concurrent.Executors.newSingleThreadExecutor();
        try{
            synchronized(library){assertFalse(reader.submit(()->library.pruning.artworkDeleted(KEEP)).get(2,java.util.concurrent.TimeUnit.SECONDS));}
            android.database.sqlite.SQLiteDatabase db=library.getWritableDatabase();db.beginTransaction();
            try{library.pruning.remove(db,Collections.singleton(GONE),Long.MAX_VALUE);db.setTransactionSuccessful();}finally{db.endTransaction();}
            assertTrue(reader.submit(()->library.pruning.artworkDeleted(GONE)).get(2,java.util.concurrent.TimeUnit.SECONDS));
            assertFalse(library.pruning.artworkDeleted(KEEP));
            library.clearAndRetirePrecache();assertTrue(library.pruning.artworkDeleted(KEEP));
        }finally{reader.shutdownNow();}
    }

}
