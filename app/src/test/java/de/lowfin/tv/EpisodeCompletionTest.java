package de.lowfin.tv;

import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class EpisodeCompletionTest {
    private JSONObject outro(){return Json.obj("Type","Outro","StartTicks",900000000L,"EndTicks",1000000000L);}
    private JSONObject episode(){return Json.obj("Type","Episode");}
    @Test public void onlyAnActiveTerminalOutroWithReadyNextAndEnabledAutomaticActionsCanAdvance(){
        assertTrue(EpisodeCompletion.canAdvance(outro(),90000,100000,true,true,true,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(outro(),89999,100000,true,true,true,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(outro(),100000,100000,true,true,true,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(outro(),90000,100000,true,false,true,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(outro(),90000,100000,true,true,false,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(outro(),90000,100000,true,true,true,episode(),false));
        assertFalse(EpisodeCompletion.canAdvance(outro(),90000,100000,true,true,true,Json.obj("Type","Movie"),true));
    }
    @Test public void postCreditScenesAreNeverDropped() throws Exception {
        assertFalse(EpisodeCompletion.canAdvance(outro().put("EndTicks",990000000L),90000,100000,true,true,true,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(outro().put("EndTicks",999990000L),90000,100000,true,true,true,episode(),true));
    }
    @Test public void unknownDurationUnseekableInputsAndOtherSegmentsRetainNormalBehaviour() throws Exception {
        assertFalse(EpisodeCompletion.canAdvance(outro(),90000,0,true,true,true,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(outro(),90000,100000,false,true,true,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(outro().put("Type","Intro"),90000,100000,true,true,true,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(outro().put("Type","Recap"),90000,100000,true,true,true,episode(),true));
        assertFalse(EpisodeCompletion.canAdvance(null,90000,100000,true,true,true,episode(),true));
    }
    @Test public void virtualEndIsUsedForExactlyOneStopAndCannotLeakIntoNextEpisode(){
        EpisodeCompletion end=new EpisodeCompletion();assertFalse(end.terminal());assertEquals(200,end.takeStopPosition(200));
        end.finishAt(100000);assertTrue(end.terminal());assertEquals(100000,end.takeStopPosition(90000));assertFalse(end.terminal());
        assertEquals(0,end.takeStopPosition(0));assertEquals(1234,end.takeStopPosition(1234));
        assertThrows(IllegalArgumentException.class,()->end.finishAt(0));
    }
}
