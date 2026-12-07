package de.lowfin.tv;

import android.content.SharedPreferences;
import android.os.Looper;
import androidx.media3.common.*;
import androidx.media3.datasource.ByteArrayDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.DefaultExtractorsFactory;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public class EpisodePlayerReuseTest {
    @Test public void retentionRequiresAnAutomaticPreparedEndedFileWithoutEffects() {
        assertTrue(EpisodePlayerReuse.retain(true,true,true,true,false));
        assertFalse(EpisodePlayerReuse.retain(false,true,true,true,false));
        assertFalse(EpisodePlayerReuse.retain(true,false,true,true,false));
        assertFalse(EpisodePlayerReuse.retain(true,true,false,true,false));
        assertFalse(EpisodePlayerReuse.retain(true,true,true,false,false));
        assertFalse(EpisodePlayerReuse.retain(true,true,true,true,true));
    }
    @Test public void pipelineChangesAndNonFileTransportsRequireRebuild() {
        SharedPreferences settings=RuntimeEnvironment.getApplication().getSharedPreferences("reuse-profile",0);
        String original=EpisodePlayerReuse.profile(settings,false);
        assertTrue(EpisodePlayerReuse.compatible(original,original,false,false,"DirectPlay",false));
        assertFalse(EpisodePlayerReuse.compatible(original,original,true,false,"DirectPlay",false));
        assertFalse(EpisodePlayerReuse.compatible(original,original,false,true,"DirectPlay",false));
        assertFalse(EpisodePlayerReuse.compatible(original,original,false,false,"Transcode",false));
        assertFalse(EpisodePlayerReuse.compatible(original,original,false,false,"DirectPlay",true));
        settings.edit().putBoolean("stereo",false).commit();assertNotEquals(original,EpisodePlayerReuse.profile(settings,false));
        settings.edit().clear().putInt("audioNormalizationStrength",3).commit();assertNotEquals(original,EpisodePlayerReuse.profile(settings,false));
        settings.edit().clear().commit();assertNotEquals(original,EpisodePlayerReuse.profile(settings,true));
    }
    @Test public void sourceReplacementKeepsOnePlayerAndOneItemAcrossRepeatedTransitions() {
        ExoPlayer player=new ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build();
        DefaultMediaSourceFactory sources=new DefaultMediaSourceFactory(()->new ByteArrayDataSource(new byte[0]),new DefaultExtractorsFactory());
        try {
            for(int i=0;i<5;i++) {
                EpisodePlayerReuse.replace(player,sources,new MediaItem.Builder().setMediaId("episode-"+i).setUri("https://example.invalid/episode.mp4").build(),i*1000L);
                assertEquals(1,player.getMediaItemCount());assertEquals("episode-"+i,player.getCurrentMediaItem().mediaId);assertEquals(i*1000L,player.getCurrentPosition());assertTrue(player.getPlayWhenReady());
            }
        }finally{player.release();}
    }
    @Test public void retiredEpisodeListenersAreRemovedBeforeTheNewSourceBinds() {
        ExoPlayer player=new ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build();PlayerActivity activity=new PlayerActivity();AtomicInteger retired=new AtomicInteger();
        Player.Listener old=new Player.Listener(){@Override public void onPlaybackStateChanged(int state){retired.incrementAndGet();}};
        ReflectionHelpers.setField(activity,"player",player);ReflectionHelpers.setField(activity,"playbackListener",old);player.addListener(old);
        try {
            ReflectionHelpers.callInstanceMethod(activity,"detachPlaybackListeners");
            assertNull(ReflectionHelpers.getField(activity,"playbackListener"));
            DefaultMediaSourceFactory sources=new DefaultMediaSourceFactory(()->new ByteArrayDataSource(new byte[0]),new DefaultExtractorsFactory());
            EpisodePlayerReuse.replace(player,sources,MediaItem.fromUri("https://example.invalid/episode.mp4"),0);
            Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(0,retired.get());
        }finally{player.release();}
    }
    @Test public void globalSpeedAndPitchSurviveRepeatedEpisodeHandoffsAndLiveTvResetsOnlyThePlayer() {
        SharedPreferences settings=RuntimeEnvironment.getApplication().getSharedPreferences("speed-reuse",0);settings.edit().clear().putInt("playbackSpeedPercent",150).commit();
        ExoPlayer player=new ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build();
        DefaultMediaSourceFactory sources=new DefaultMediaSourceFactory(()->new ByteArrayDataSource(new byte[0]),new DefaultExtractorsFactory());
        try {
            for(int i=0;i<3;i++) {
                PlaybackOptions.applySpeed(player,settings,false);EpisodePlayerReuse.replace(player,sources,MediaItem.fromUri("https://example.invalid/episode-"+i+".mp4"),0);
                assertEquals(1.5f,player.getPlaybackParameters().speed,0);assertEquals(1f,player.getPlaybackParameters().pitch,0);assertEquals(1,player.getMediaItemCount());
            }
            PlaybackOptions.applySpeed(player,settings,true);assertEquals(1f,player.getPlaybackParameters().speed,0);assertEquals(150,PlaybackOptions.speedPercent(settings));
            PlaybackOptions.applySpeed(player,settings,false);assertEquals(1.5f,player.getPlaybackParameters().speed,0);
            settings.edit().putInt("playbackSpeedPercent",75).commit();PlaybackOptions.applySpeed(player,settings,false);assertEquals(.75f,player.getPlaybackParameters().speed,0);assertEquals(1f,player.getPlaybackParameters().pitch,0);
        }finally {player.release();settings.edit().clear().commit();}
    }
}
