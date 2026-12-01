package de.lowfin.tv;

import android.content.SharedPreferences;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;

/** Retain one completed player (including terminal outro skips) for a verified automatic episode handoff. */
@androidx.media3.common.util.UnstableApi
final class EpisodePlayerReuse {
    static String profile(SharedPreferences settings,boolean audioDisabled) {
        boolean normalization=!audioDisabled&&settings.getBoolean("audioNormalization",true);
        return settings.getBoolean("stereo",true)+":"+normalization+":"+(normalization?Math.max(1,Math.min(3,settings.getInt("audioNormalizationStrength",2))):0);
    }
    static boolean retain(boolean automatic,boolean prefetched,boolean ended,boolean direct,boolean videoEffects) {
        return automatic&&prefetched&&ended&&direct&&!videoEffects;
    }
    static boolean compatible(String built,String current,boolean live,boolean hls,String method,boolean videoEffects) {
        return built!=null&&built.equals(current)&&!live&&!hls&&"DirectPlay".equals(method)&&!videoEffects;
    }
    static void replace(ExoPlayer player,MediaSource.Factory sources,MediaItem media,long position) {
        // Replace rather than append: never accumulate old episodes or prepare a second player.
        player.setMediaSource(sources.createMediaSource(media),position);
        player.prepare();player.setPlayWhenReady(true);
    }
}
