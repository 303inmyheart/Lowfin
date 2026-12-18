package de.lowfin.tv;

import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
public class PlaybackMetadataTest {
    @Test public void delayedStartupWriteCannotOverwriteALaterStopAndDetachesMutableMetadata() throws Exception {
        try(Library library=new Library(RuntimeEnvironment.getApplication(),UUID.randomUUID().toString());
            Library other=new Library(RuntimeEnvironment.getApplication(),UUID.randomUUID().toString())) {
            ExecutorService writer=Executors.newSingleThreadExecutor();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicInteger completed=new AtomicInteger();
            writer.execute(()->{entered.countDown();try{release.await();}catch(InterruptedException stopped){Thread.currentThread().interrupt();}});
            try {
                assertTrue(entered.await(2,TimeUnit.SECONDS));
                JSONObject item=Json.obj("Id","episode","Type","Episode","Name","Original","UserData",Json.obj("Played",false,"PlaybackPositionTicks",0));
                Runnable startup=PlaybackMetadata.snapshot(library,item,completed::incrementAndGet);writer.execute(startup);
                item.put("Name","Mutated");Json.object(item,"UserData").put("Played",true);
                assertNull(library.item("episode"));assertEquals(0,completed.get());
                // Same ordered executor as cleanupSession; no playback-start writer may follow this stop.
                Runnable stop=PlaybackMetadata.snapshot(library,Json.obj("Id","episode","UserData",Json.obj("Played",true,"PlaybackPositionTicks",0)),completed::incrementAndGet);
                writer.execute(stop);release.countDown();writer.submit(()->{}).get(5,TimeUnit.SECONDS);
                JSONObject result=library.item("episode");assertEquals("Original",result.optString("Name"));assertTrue(Json.played(result));assertEquals(0,Json.position(result));assertEquals(2,completed.get());assertNull(other.item("episode"));
            }finally{release.countDown();writer.shutdownNow();assertTrue(writer.awaitTermination(5,TimeUnit.SECONDS));}
        }
    }
    @Test public void snapshotKeepsOriginalResumeAndNeverWritesToARetiredCache() throws Exception {
        try(Library library=new Library(RuntimeEnvironment.getApplication(),UUID.randomUUID().toString())) {
            JSONObject item=Json.obj("Id","episode","Type","Episode","UserData",Json.obj("Played",false,"PlaybackPositionTicks",900000000L));
            Runnable saved=PlaybackMetadata.snapshot(library,item,null);Json.object(item,"UserData").put("PlaybackPositionTicks",0);saved.run();
            assertEquals(90000,Json.position(library.item("episode")));
            Runnable late=PlaybackMetadata.snapshot(library,Json.obj("Id","late","Type","Movie"),null);library.clearAndRetirePrecache();late.run();assertNull(library.item("late"));assertEquals(0,library.count());
        }
    }
}
