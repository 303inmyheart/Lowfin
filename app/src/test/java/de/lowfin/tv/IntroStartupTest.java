package de.lowfin.tv;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class IntroStartupTest {
    private JSONObject intro(long start,long end){return Json.obj("Type","Intro","StartTicks",start*10000,"EndTicks",end*10000);}
    @Test public void onlyAnActiveAutomaticIntroOnARealSeekableTimelineCanBeUsed(){
        JSONObject intro=intro(0,42000);JSONArray segments=new JSONArray().put(intro);
        assertSame(intro,IntroStartup.active(segments,0,100000,true,true));
        assertNull(IntroStartup.active(segments,0,100000,true,false));
        assertNull(IntroStartup.active(segments,0,100000,false,true));
        assertNull(IntroStartup.active(segments,0,0,true,true));
        assertNull(IntroStartup.active(segments,0,androidx.media3.common.C.TIME_UNSET,true,true));
        assertNull(IntroStartup.active(segments,42000,100000,true,true));
    }
    @Test public void laterIntrosDoNotDiscardTheColdOpen(){
        JSONObject intro=intro(15000,42000);JSONArray segments=new JSONArray().put(intro);
        assertNull(IntroStartup.active(segments,0,100000,true,true));assertNull(IntroStartup.active(segments,14999,100000,true,true));
        assertSame(intro,IntroStartup.active(segments,15000,100000,true,true));
    }
    @Test public void outrosAndMalformedSegmentsCannotTriggerAnInitialIntroSeek(){
        JSONArray segments=new JSONArray().put(Json.obj("Type","Outro","StartTicks",0,"EndTicks",1000000)).put(intro(5000,1000));
        assertNull(IntroStartup.active(segments,0,100000,true,true));
    }
    @Test public void failedStoppedAndEndedPlayersCannotBeSeekedByLateMetadata(){
        assertTrue(IntroStartup.preparing(androidx.media3.common.Player.STATE_BUFFERING));assertTrue(IntroStartup.preparing(androidx.media3.common.Player.STATE_READY));
        assertFalse(IntroStartup.preparing(androidx.media3.common.Player.STATE_IDLE));assertFalse(IntroStartup.preparing(androidx.media3.common.Player.STATE_ENDED));
    }
    @Test public void oldResponsesAndTheRetainedOldTimelineAreExcluded(){
        assertTrue(IntroStartup.current(4,4,4,false,false));
        assertFalse(IntroStartup.current(3,4,4,false,false));assertFalse(IntroStartup.current(4,4,3,false,false));
        assertFalse(IntroStartup.current(4,4,-1,false,false));assertFalse(IntroStartup.current(4,4,4,true,false));assertFalse(IntroStartup.current(4,4,4,false,true));
    }
}
