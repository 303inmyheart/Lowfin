package de.lowfin.tv;

import androidx.media3.datasource.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class PlaybackStartupTraceTest {
    @Test public void audioReinitializationRecordsActualReuseReasonWithoutFormatMetadataOrDecoderName() {
        AtomicLong clock=new AtomicLong(100);PlaybackStartupTrace trace=new PlaybackStartupTrace(100,clock::get);
        androidx.media3.common.Format oldFormat=new androidx.media3.common.Format.Builder().setSampleMimeType(androidx.media3.common.MimeTypes.AUDIO_AAC).setSampleRate(48000).setChannelCount(2).setMaxInputSize(1024).setLabel("private-track").build();
        androidx.media3.common.Format next=oldFormat.buildUpon().setMaxInputSize(2048).build();
        androidx.media3.exoplayer.DecoderReuseEvaluation evaluation=new androidx.media3.exoplayer.DecoderReuseEvaluation("private-decoder",oldFormat,next,0,androidx.media3.exoplayer.DecoderReuseEvaluation.DISCARD_REASON_MAX_INPUT_SIZE_EXCEEDED);
        clock.set(120);trace.audioFormat(next,evaluation);clock.set(160);trace.audioDecoder("c2.android.aac.decoder",23);
        org.json.JSONObject value=trace.snapshot();assertEquals(64,value.optInt("audioDiscardReasons"));assertEquals(0,value.optInt("audioReuseResult"));assertEquals(1024,value.optInt("oldAudioInputBytes"));assertEquals(2048,value.optInt("audioInputBytes"));assertEquals(48000,value.optInt("audioSampleRate"));assertEquals(2,value.optInt("audioChannels"));assertEquals(0,value.optInt("audioInitializationChanged"));assertEquals(1,value.optInt("audioDecoderType"));assertEquals(23,value.optInt("audioInitMs"));
        trace.audioFormat(oldFormat,null);trace.audioDecoder("ffmpeg",99);assertEquals(2048,trace.snapshot().optInt("audioInputBytes"));assertEquals(1,trace.snapshot().optInt("audioDecoderType"));assertFalse(value.toString().contains("private"));assertFalse(value.toString().contains("c2.android"));
    }
    @Test public void transitionHistoryRetainsOnlyEightRecentNumericTraces() {
        AtomicLong clock=new AtomicLong(1000);PlaybackStartupTrace.History history=new PlaybackStartupTrace.History();
        for(int i=0;i<10;i++) {
            PlaybackStartupTrace trace=new PlaybackStartupTrace(1000,clock::get);trace.transition(800);
            clock.set(1000+i);trace.mark(PlaybackStartupTrace.Step.METADATA);trace.rendered(1100+i);history.add(trace);
        }
        assertEquals(8,history.snapshot().length());
        assertEquals(2,history.snapshot().optJSONObject(0).optLong("metadataMs"));
        assertEquals(309,history.snapshot().optJSONObject(7).optLong("fullTransitionMs"));
        assertEquals(200,history.snapshot().optJSONObject(7).optLong("transitionLeadMs"));
        PlaybackStartupTrace cold=new PlaybackStartupTrace(1000,clock::get);cold.transition(-1);cold.rendered(1200);
        assertEquals(-1,cold.snapshot().optLong("fullTransitionMs"));
    }
    @Test public void startupTransferTotalsExcludePlaybackAfterFirstFrame() {
        AtomicLong clock=new AtomicLong(100);PlaybackStartupTrace trace=new PlaybackStartupTrace(100,clock::get);
        DataSpec spec=new DataSpec.Builder().setUri("https://example.invalid/stream").build();
        trace.onBytesTransferred(null,spec,false,400);trace.onBytesTransferred(null,spec,true,200);
        trace.rendered(150);trace.onBytesTransferred(null,spec,false,800);trace.onBytesTransferred(null,spec,true,800);
        assertEquals(400,trace.snapshot().optLong("startupLocalBytes"));assertEquals(200,trace.snapshot().optLong("startupNetworkBytes"));
    }
    @Test public void actualRenderingIsDistinguishedFromDelayedUiDelivery() {
        AtomicLong clock=new AtomicLong(1000);PlaybackStartupTrace trace=new PlaybackStartupTrace(1000,clock::get);
        clock.set(1120);trace.mark(PlaybackStartupTrace.Step.TRACKS);clock.set(1600);assertTrue(trace.rendered(1400));
        assertEquals(400,trace.snapshot().optLong("renderedMs"));assertEquals(200,trace.snapshot().optLong("callbackDelayMs"));assertEquals(120,trace.snapshot().optLong("tracksMs"));
        assertFalse(trace.rendered(1500));assertEquals(400,trace.snapshot().optLong("renderedMs"));
    }
    @Test public void firstMilestonesArePreservedAndOldFrameTimestampsAreRejected() {
        AtomicLong clock=new AtomicLong(10);PlaybackStartupTrace trace=new PlaybackStartupTrace(10,clock::get);
        clock.set(30);trace.mark(PlaybackStartupTrace.Step.TRACKS);clock.set(60);trace.mark(PlaybackStartupTrace.Step.TRACKS);
        trace.rendered(5);assertEquals(20,trace.snapshot().optLong("tracksMs"));assertEquals(-1,trace.snapshot().optLong("renderedMs"));assertEquals(-1,trace.snapshot().optLong("callbackDelayMs"));
    }
    @Test public void realDataSourceTransfersAreObservedWithoutPersistingTheirUri() throws Exception {
        AtomicLong clock=new AtomicLong(10);PlaybackStartupTrace trace=new PlaybackStartupTrace(10,clock::get);
        DataSource data=trace.wrap(()->new ByteArrayDataSource(new byte[]{1,2,3})).createDataSource();
        try {
            clock.set(30);data.open(new DataSpec.Builder().setUri("https://example.invalid/private-fixture").build());
            clock.set(50);assertEquals(3,data.read(new byte[3],0,3));
            assertEquals(20,trace.snapshot().optLong("openMs"));assertEquals(40,trace.snapshot().optLong("first_bytesMs"));assertEquals(0,trace.snapshot().optInt("firstBytesNetwork"));
            assertFalse(trace.snapshot().toString().contains("private-fixture"));assertFalse(trace.snapshot().toString().contains("https"));
        }finally{data.close();}
    }
    @Test public void networkAndCacheAreDistinguishedAndTransfersStopUpdatingAfterFrame() {
        AtomicLong clock=new AtomicLong(100);PlaybackStartupTrace trace=new PlaybackStartupTrace(100,clock::get);
        DataSpec spec=new DataSpec.Builder().setUri("https://example.invalid/stream").build();
        clock.set(120);trace.onBytesTransferred(null,spec,true,0);assertEquals(-1,trace.snapshot().optLong("first_bytesMs"));
        trace.onBytesTransferred(null,spec,true,1);assertEquals(1,trace.snapshot().optInt("firstBytesNetwork"));
        clock.set(150);trace.rendered(140);trace.onTransferInitializing(null,spec,false);trace.onBytesTransferred(null,spec,false,99);
        assertEquals(-1,trace.snapshot().optLong("openMs"));assertEquals(20,trace.snapshot().optLong("first_bytesMs"));
    }
    @Test public void introSeekCountsOnlyItsOwnCacheAndNetworkTransfers() {
        AtomicLong clock=new AtomicLong(100);PlaybackStartupTrace trace=new PlaybackStartupTrace(100,clock::get);
        DataSpec spec=new DataSpec.Builder().setUri("https://example.invalid/stream").build();trace.rendered(100);
        clock.set(200);trace.beginIntroSeek();trace.onBytesTransferred(null,spec,true,500);trace.onBytesTransferred(null,spec,false,1000);
        clock.set(350);trace.finishIntroSeek();trace.onBytesTransferred(null,spec,true,900);
        assertEquals(150,trace.snapshot().optLong("introSeekMs"));assertEquals(500,trace.snapshot().optLong("introNetworkBytes"));assertEquals(1000,trace.snapshot().optLong("introLocalBytes"));
    }
    @Test public void decoderEventsRecordNumericFormatAndReuseFactsOnly() {
        AtomicLong clock=new AtomicLong(0);PlaybackStartupTrace trace=new PlaybackStartupTrace(0,clock::get);
        clock.set(100);trace.videoFormat(1280,720,0,512);clock.set(200);trace.decoder(true,57);trace.decoder(false,12);
        assertEquals(1280,trace.snapshot().optInt("videoWidth"));assertEquals(512,trace.snapshot().optInt("decoderDiscardReasons"));assertEquals(57,trace.snapshot().optLong("videoInitMs"));assertEquals(200,trace.snapshot().optLong("video_decoderMs"));
        clock.set(500);trace.videoFormat(1920,1080,1,0);trace.decoder(true,99);assertEquals(1280,trace.snapshot().optInt("videoWidth"));assertEquals(57,trace.snapshot().optLong("videoInitMs"));
    }
}
