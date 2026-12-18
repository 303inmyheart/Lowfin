package de.lowfin.tv;

import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class DecoderInputReserveTest {
    private static final long FREE=64L*DecoderInputReserve.MB;
    private Format format(String mime,int width,int height){return new Format.Builder().setSampleMimeType(mime).setWidth(width).setHeight(height).build();}
    private int capacity(Format format,int base,int estimate){return DecoderInputReserve.capacity(format,false,base,estimate,FREE,FREE);}
    @Test public void onlyAnActuallyIncreasedVideoInitializationFailureRetriesOnce() {
        DecoderInputReserve.State state=new DecoderInputReserve.State();state.baseline=150000;state.configured=691200;
        androidx.media3.exoplayer.ExoPlaybackException video=androidx.media3.exoplayer.ExoPlaybackException.createForRenderer(new IllegalStateException(),"video",0,
            format(MimeTypes.VIDEO_H264,1280,720),androidx.media3.common.C.FORMAT_HANDLED,false,androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED);
        assertTrue(DecoderInputReserve.retryStandard(video,state,false));assertFalse(DecoderInputReserve.retryStandard(video,state,true));
        assertFalse(DecoderInputReserve.retryStandard(video,null,false));state.configured=state.baseline;
        assertFalse(DecoderInputReserve.retryStandard(video,state,false));state.configured=691200;
        androidx.media3.exoplayer.ExoPlaybackException audio=androidx.media3.exoplayer.ExoPlaybackException.createForRenderer(new IllegalStateException(),"audio",1,
            new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).build(),androidx.media3.common.C.FORMAT_HANDLED,false,androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED);
        assertFalse(DecoderInputReserve.retryStandard(audio,state,false));
        assertFalse(DecoderInputReserve.retryStandard(new androidx.media3.common.PlaybackException("error",null,androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED),state,false));
    }
    @Test public void largerEpisodePacketsFitWithinTheCodecEstimateWithoutBypassingSizeChecks() {
        int reserved=capacity(format(MimeTypes.VIDEO_H264,1280,720),150000,691200);
        assertEquals(691200,reserved);assertTrue(500000<=reserved);assertTrue(800000>reserved);
    }
    @Test public void unknownSizesAndExistingLargerBuffersArePreserved() {
        Format format=format(MimeTypes.VIDEO_H264,1280,720);
        assertEquals(-1,capacity(format,-1,691200));assertEquals(150000,capacity(format,150000,-1));
        assertEquals(900000,capacity(format,900000,691200));
    }
    @Test public void bothAdditionalAndTotalCapacityAreBoundedWithoutShrinkingExistingBuffers() {
        Format format=format(MimeTypes.VIDEO_H264,1920,1080);
        assertEquals(100000+DecoderInputReserve.MAX_EXTRA,capacity(format,100000,Integer.MAX_VALUE));
        assertEquals(DecoderInputReserve.MAX_INPUT,capacity(format,1500000,Integer.MAX_VALUE));
        assertEquals(3000000,capacity(format,3000000,Integer.MAX_VALUE));
    }
    @Test public void lowMemoryAndUncertainFormatsDoNotIncreaseCapacity() {
        Format format=format(MimeTypes.VIDEO_H264,1280,720);
        assertEquals(150000,DecoderInputReserve.capacity(format,false,150000,691200,16L*DecoderInputReserve.MB,FREE));
        assertEquals(150000,DecoderInputReserve.capacity(format,false,150000,691200,FREE,16L*DecoderInputReserve.MB));
        assertEquals(150000,DecoderInputReserve.capacity(format,true,150000,691200,FREE,FREE));
        assertEquals(150000,capacity(format(MimeTypes.VIDEO_H264,-1,720),150000,691200));
        assertEquals(150000,capacity(format(MimeTypes.VIDEO_H264,3840,2160),150000,691200));
        assertEquals(150000,capacity(format(MimeTypes.VIDEO_H265,1280,720),150000,691200));
    }
    @Test public void onlyAutoplayDirectEpisodesWithPreloadingUseTheReserve() {
        assertTrue(DecoderInputReserve.eligible(false,false,"Episode","DirectPlay",true,true,false));
        assertFalse(DecoderInputReserve.eligible(true,false,"Episode","DirectPlay",true,true,false));
        assertFalse(DecoderInputReserve.eligible(false,true,"Episode","DirectPlay",true,true,false));
        assertFalse(DecoderInputReserve.eligible(false,false,"Movie","DirectPlay",true,true,false));
        assertFalse(DecoderInputReserve.eligible(false,false,"Episode","Transcode",true,true,false));
        assertFalse(DecoderInputReserve.eligible(false,false,"Episode","DirectPlay",false,true,false));
        assertFalse(DecoderInputReserve.eligible(false,false,"Episode","DirectPlay",true,false,false));
        assertFalse(DecoderInputReserve.eligible(false,false,"Episode","DirectPlay",true,true,true));
    }
}
