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
