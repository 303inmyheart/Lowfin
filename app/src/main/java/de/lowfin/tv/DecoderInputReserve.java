package de.lowfin.tv;

import android.app.ActivityManager;
import android.content.Context;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo;
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer;
import org.json.JSONObject;

/** Reserve compressed input capacity at configuration time; never override codec reuse checks. */
@androidx.media3.common.util.UnstableApi
final class DecoderInputReserve extends MediaCodecVideoRenderer {
    static final int MB=1024*1024,MAX_EXTRA=MB,MAX_INPUT=2*MB;
    static final class State {
        volatile int baseline=-1,configured=-1;
        boolean used(){return baseline>0&&configured>baseline;}
        JSONObject snapshot(){return Json.obj("baselineBytes",baseline,"configuredBytes",configured);}
    }
    private final Context context;
    private final State state;
    DecoderInputReserve(Builder builder,Context context,State state){super(builder);this.context=context.getApplicationContext();this.state=state;}
    static boolean eligible(boolean live,boolean hls,String type,String method,boolean preload,boolean autoplay,boolean disabled) {
        return !disabled&&!live&&!hls&&"Episode".equals(type)&&"DirectPlay".equals(method)&&preload&&autoplay;
    }
    static boolean retryStandard(androidx.media3.common.PlaybackException error,State state,boolean disabled) {
        if(disabled||state==null||!state.used()||error.errorCode!=androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
            ||!(error instanceof androidx.media3.exoplayer.ExoPlaybackException))return false;
        Format format=((androidx.media3.exoplayer.ExoPlaybackException)error).rendererFormat;
        return format!=null&&MimeTypes.isVideo(format.sampleMimeType);
    }
    static int capacity(Format format,boolean secure,int baseline,int estimated,long heapFree,long ramHeadroom) {
        if(secure||format.drmInitData!=null||!MimeTypes.VIDEO_H264.equals(format.sampleMimeType)
            ||format.width<=0||format.height<=0||Math.max(format.width,format.height)>1920||Math.min(format.width,format.height)>1080
            ||baseline<=0||estimated<=baseline||heapFree<32L*MB||ramHeadroom<32L*MB)return baseline;
        // Keep unknown/workaround values and existing larger capacities untouched.
        return (int)Math.max(baseline,Math.min((long)estimated,Math.min(MAX_INPUT,(long)baseline+MAX_EXTRA)));
    }
    @Override protected CodecMaxValues getCodecMaxValues(MediaCodecInfo codec,Format format,Format[] formats) {
        CodecMaxValues original=super.getCodecMaxValues(codec,format,formats);
        int input=original.inputSize;
        if(formats.length==1)try {
            Runtime runtime=Runtime.getRuntime();ActivityManager.MemoryInfo memory=new ActivityManager.MemoryInfo();
            ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
            if(manager!=null){manager.getMemoryInfo(memory);if(!memory.lowMemory)input=capacity(format,codec.secure,input,getCodecMaxInputSize(codec,format),
                runtime.maxMemory()-runtime.totalMemory()+runtime.freeMemory(),memory.availMem-memory.threshold);}
        }catch(RuntimeException unavailable){/* Retain Media3's configuration when memory cannot be checked. */}
        state.baseline=original.inputSize;state.configured=input;
        return input==original.inputSize?original:new CodecMaxValues(original.width,original.height,input);
    }
}
