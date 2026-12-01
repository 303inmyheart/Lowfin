package de.lowfin.tv;

import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
public class SeriesPlaybackTest {
    private JSONObject episode(String season,int number){return Json.obj("Type","Episode","Id","episode-"+number,"SeriesId","series","SeasonId",season,"ParentIndexNumber",number);}
    private Account account(String user){return new Account("http://localhost/",user,"token","User","device");}
    @Test public void onlyEnabledAutomaticCrossSeasonPlaybackStops() {
        JSONObject current=episode("season-one",1),same=episode("season-one",1),next=episode("season-two",2);
        assertFalse(SeriesPlayback.stop(true,true,current,same));assertTrue(SeriesPlayback.stop(true,true,current,next));
        assertFalse(SeriesPlayback.stop(false,true,current,next));assertFalse(SeriesPlayback.stop(true,false,current,next));
        assertFalse(SeriesPlayback.stop(true,true,current,null));
        assertFalse(SeriesPlayback.stop(true,true,Json.obj("Type","Movie"),next));
    }
    @Test public void seasonIdentityWinsAndNumbersAreFallbackIncludingSpecials() throws Exception {
        JSONObject current=episode("one",1),same=episode("one",99),next=episode("two",1);
        assertFalse(SeriesPlayback.stop(true,true,current,same));assertTrue(SeriesPlayback.stop(true,true,current,next));
        current.remove("SeasonId");same.remove("SeasonId");current.put("ParentIndexNumber",0);same.put("ParentIndexNumber",0);
        assertFalse(SeriesPlayback.stop(true,true,current,same));same.put("ParentIndexNumber",1);assertTrue(SeriesPlayback.stop(true,true,current,same));
        current.remove("ParentIndexNumber");same.remove("ParentIndexNumber");current.put("ParentId","season");same.put("ParentId","season");assertFalse(SeriesPlayback.stop(true,true,current,same));
    }
    @Test public void unknownSeasonAndUnexpectedSeriesCannotBypassAnEnabledRule() throws Exception {
        JSONObject current=episode("one",1),next=episode("one",1);next.put("SeriesId","different");assertTrue(SeriesPlayback.stop(true,true,current,next));
        next=Json.obj("Type","Episode","SeriesId","series");assertTrue(SeriesPlayback.stop(true,true,current,next));
        current.remove("SeasonId");current.put("ParentIndexNumber",-1);next.put("ParentIndexNumber",-1);assertTrue(SeriesPlayback.stop(true,true,current,next));
    }
    @Test public void localChoicePersistsAndIsIsolatedByUserServerAndSeries() throws Exception {
        SeriesPlayback first=new SeriesPlayback(RuntimeEnvironment.getApplication(),account("first"),null);
        assertFalse(first.refresh("show"));assertTrue(first.save("show",true));
        SeriesPlayback restarted=new SeriesPlayback(RuntimeEnvironment.getApplication(),account("first"),null);
        assertTrue(restarted.refresh("show"));assertFalse(restarted.refresh("other"));
        assertFalse(new SeriesPlayback(RuntimeEnvironment.getApplication(),account("second"),null).refresh("show"));
        Account elsewhere=new Account("http://localhost:9000/","first","token","User","device");assertFalse(new SeriesPlayback(RuntimeEnvironment.getApplication(),elsewhere,null).refresh("show"));
        assertFalse(restarted.save("show",false));assertFalse(first.cached("show"));
    }
    @Test public void companionChoiceIsAuthoritativeAndFailedWritesKeepTheLastConfirmedChoice() throws Exception {
        okhttp3.mockwebserver.MockWebServer server=new okhttp3.mockwebserver.MockWebServer();
        java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean(),offline=new java.util.concurrent.atomic.AtomicBoolean();
        server.setDispatcher(new okhttp3.mockwebserver.Dispatcher(){@Override public okhttp3.mockwebserver.MockResponse dispatch(okhttp3.mockwebserver.RecordedRequest request) {
            if(offline.get())return new okhttp3.mockwebserver.MockResponse().setResponseCode(503);
            JSONObject value;
            if(request.getPath().endsWith("/capabilities"))value=Json.obj("available",true,"apiVersion",1,"features",Json.arr("seriesPlayback"));
            else {if("PUT".equals(request.getMethod()))try{stop.set(new JSONObject(request.getBody().readUtf8()).getBoolean("stopAtSeasonEnd"));}catch(Exception error){return new okhttp3.mockwebserver.MockResponse().setResponseCode(400);}
                value=Json.obj("revision",1,"stopAtSeasonEnd",stop.get());}
            return new okhttp3.mockwebserver.MockResponse().setHeader("Content-Type","application/json").setBody(value.toString());
        }});server.start();
        Account account=new Account(server.url("/").toString(),"user","token","User","device");Library library=new Library(RuntimeEnvironment.getApplication(),account.scope());
        try {
            SeriesPlayback local=new SeriesPlayback(RuntimeEnvironment.getApplication(),account,null);local.save("show",true);
            CompanionApi client=new CompanionApi(RuntimeEnvironment.getApplication(),new Api(account),library);
            SeriesPlayback settings=new SeriesPlayback(RuntimeEnvironment.getApplication(),account,client);
            assertFalse(settings.refresh("show"));assertFalse(settings.cached("show"));
            assertTrue(settings.save("show",true));assertTrue(stop.get());
            offline.set(true);assertTrue(settings.refresh("show"));
            try{settings.save("show",false);fail("Server failure must not report a successful change");}catch(Api.Failure expected){}
            assertTrue(settings.cached("show"));
            for(int n=0,count=server.getRequestCount();n<count;n++)assertNotNull(server.takeRequest().getHeader("Authorization"));
        }finally{library.close();server.shutdown();}
    }
    @Test public void olderCompanionKeepsTheLocalFeatureWithoutCallingUnsupportedEndpoints() throws Exception {
        okhttp3.mockwebserver.MockWebServer server=new okhttp3.mockwebserver.MockWebServer();server.enqueue(new okhttp3.mockwebserver.MockResponse().setBody(Json.obj("available",true,"apiVersion",1,"features",new JSONArray()).toString()));server.start();
        Account account=new Account(server.url("/").toString(),"user","token","User","device");Library library=new Library(RuntimeEnvironment.getApplication(),account.scope());
        try {CompanionApi client=new CompanionApi(RuntimeEnvironment.getApplication(),new Api(account),library);SeriesPlayback settings=new SeriesPlayback(RuntimeEnvironment.getApplication(),account,client);
            assertFalse(settings.refresh("show"));assertTrue(settings.save("show",true));assertEquals(1,server.getRequestCount());
        }finally{library.close();server.shutdown();}
    }

}
