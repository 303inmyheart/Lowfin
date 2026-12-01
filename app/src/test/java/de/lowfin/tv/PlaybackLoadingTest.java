package de.lowfin.tv;

import android.os.*;
import android.view.View;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.time.Duration;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
@LooperMode(LooperMode.Mode.PAUSED)
public class PlaybackLoadingTest {
    private View indicator;private PlaybackLoading loading;
    @Before public void setup(){indicator=new View(RuntimeEnvironment.getApplication());loading=new PlaybackLoading(new Handler(Looper.getMainLooper()),indicator);}
    @After public void close(){loading.close();}
    private void advance(long ms){Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    @Test public void shortHandoffNeverShowsTheIndicatorEvenWhenReadyPrecedesFirstFrame(){
        loading.begin(true);advance(200);loading.buffering();advance(200);loading.ready(true);assertEquals(View.GONE,indicator.getVisibility());
        loading.firstFrame();advance(1500);assertEquals(View.GONE,indicator.getVisibility());
    }
    @Test public void slowMetadataOrNegotiationShowsTheIndicatorAfterOneSecond(){
        loading.begin(true);advance(999);assertEquals(View.GONE,indicator.getVisibility());advance(1);assertEquals(View.VISIBLE,indicator.getVisibility());
        loading.firstFrame();assertEquals(View.GONE,indicator.getVisibility());
    }
    @Test public void bufferingDoesNotRestartTheOriginalDeadline(){
        loading.begin(true);advance(700);loading.buffering();advance(299);assertEquals(View.GONE,indicator.getVisibility());advance(1);assertEquals(View.VISIBLE,indicator.getVisibility());
    }
    @Test public void readyWithoutAFirstVideoFrameStillRevealsALongWait(){
        loading.begin(true);loading.ready(true);advance(1000);assertEquals(View.VISIBLE,indicator.getVisibility());
    }
    @Test public void audioOnlyReadyDoesNotWaitForANonexistentVideoFrame(){
        loading.begin(true);loading.ready(false);advance(2000);assertEquals(View.GONE,indicator.getVisibility());
    }
    @Test public void aRealRebufferAfterTheFirstFrameIsVisibleImmediately(){
        loading.begin(true);loading.firstFrame();loading.buffering();assertEquals(View.VISIBLE,indicator.getVisibility());
        loading.ready(true);assertEquals(View.GONE,indicator.getVisibility());
    }
    @Test public void automaticIntroAfterFirstPictureRetainsTheOriginalHandoffDeadline(){
        loading.begin(true);advance(200);loading.firstFrame();advance(200);loading.introSeek();loading.buffering();
        advance(599);assertEquals(View.GONE,indicator.getVisibility());advance(1);assertEquals(View.VISIBLE,indicator.getVisibility());
        loading.ready(true);loading.introReady(true);assertEquals(View.GONE,indicator.getVisibility());
    }
    @Test public void firstPictureDuringAnIntroSeekCannotHideAnOngoingLongWait(){
        loading.begin(true);loading.introSeek();advance(200);loading.firstFrame();advance(800);assertEquals(View.VISIBLE,indicator.getVisibility());
        loading.ready(true);loading.introReady(true);assertEquals(View.GONE,indicator.getVisibility());
    }
    @Test public void introReadyBeforeFirstPictureStillWaitsForThatPicture(){
        loading.begin(true);loading.introSeek();loading.ready(true);loading.introReady(false);advance(1000);assertEquals(View.VISIBLE,indicator.getVisibility());
        loading.firstFrame();assertEquals(View.GONE,indicator.getVisibility());
    }
    @Test public void laterIntrosDoNotObtainANewQuietWindow(){
        loading.begin(true);loading.firstFrame();advance(2000);loading.introSeek();loading.buffering();assertEquals(View.VISIBLE,indicator.getVisibility());
    }
    @Test public void normalManualStartsRetainImmediateFeedback(){
        loading.begin(false);assertEquals(View.VISIBLE,indicator.getVisibility());loading.ready(true);assertEquals(View.GONE,indicator.getVisibility());
    }
    @Test public void errorOrStopCancelsPendingRevealAndANewHandoffGetsItsOwnDeadline(){
        loading.begin(true);advance(600);loading.stop();advance(800);assertEquals(View.GONE,indicator.getVisibility());
        loading.begin(true);advance(600);loading.begin(true);advance(600);assertEquals(View.GONE,indicator.getVisibility());advance(400);assertEquals(View.VISIBLE,indicator.getVisibility());
    }
    @Test public void closingPreventsDelayedOrSubsequentBufferEventsFromShowingTheIndicator(){
        loading.begin(true);loading.close();advance(2000);loading.buffering();loading.introSeek();loading.begin(false);assertEquals(View.GONE,indicator.getVisibility());
    }
}
