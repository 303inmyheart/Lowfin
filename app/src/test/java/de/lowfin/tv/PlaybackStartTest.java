package de.lowfin.tv;

import org.junit.Test;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

public class PlaybackStartTest {
    @Test public void onlyKnownFiniteStaticVideoFilesSkipEncoderCleanup() throws Exception {
        org.json.JSONObject file=Json.obj("Id","source","Protocol","File","Size",1000000,"VideoType","VideoFile");
        assertFalse(PlaybackStart.needsEncoderCleanup(false,"DirectPlay",file,null));
        assertTrue(PlaybackStart.needsEncoderCleanup(true,"DirectPlay",file,null));
        assertTrue(PlaybackStart.needsEncoderCleanup(false,"Transcode",file,null));
        assertTrue(PlaybackStart.needsEncoderCleanup(false,"DirectStream",file,null));
        assertTrue(PlaybackStart.needsEncoderCleanup(false,"DirectPlay",file,"live"));
        assertTrue(PlaybackStart.needsEncoderCleanup(false,"DirectPlay",null,null));
        assertTrue(PlaybackStart.needsEncoderCleanup(false,"DirectPlay",file.put("VideoType","Dvd"),null));
        assertTrue(PlaybackStart.needsEncoderCleanup(false,"DirectPlay",file.put("VideoType","BluRay"),null));
        file.remove("VideoType");assertTrue(PlaybackStart.needsEncoderCleanup(false,"DirectPlay",file,null));
        assertTrue(PlaybackStart.needsEncoderCleanup(false,"DirectPlay",file.put("VideoType","VideoFile").put("IsRemote",true),null));
        assertTrue(PlaybackStart.needsEncoderCleanup(false,"DirectPlay",file.put("IsRemote",false).put("IsInfiniteStream",true),null));
    }
    @Test public void overlapOnlyAppliesToPrefetchedExplicitEpisodeRestarts() {
        assertTrue(PlaybackStart.overlap(true,true,false,false,"Episode"));
        assertFalse(PlaybackStart.overlap(false,true,false,false,"Episode"));
        assertFalse(PlaybackStart.overlap(true,false,false,false,"Episode"));
        assertFalse(PlaybackStart.overlap(true,true,true,false,"Episode"));
        assertFalse(PlaybackStart.overlap(true,true,false,true,"Episode"));
        assertFalse(PlaybackStart.overlap(true,true,false,false,"Movie"));
    }
    @Test public void metadataAndNegotiationCanFinishWhilePriorReportsRemainOrdered() throws Exception {
        ExecutorService reports=Executors.newSingleThreadExecutor(),network=Executors.newSingleThreadExecutor();
        CountDownLatch previousStopped=new CountDownLatch(1),negotiated=new CountDownLatch(1);
        List<String> events=Collections.synchronizedList(new ArrayList<>());AtomicBoolean started=new AtomicBoolean();
        try {
            reports.submit(()->{try{previousStopped.await();events.add("previous-stop");}catch(InterruptedException e){Thread.currentThread().interrupt();}});
            Future<CompanionApi.Prepared> companion=reports.submit(()->{events.add("companion-state");return new CompanionApi.Prepared(null,0);});
            PlaybackStart startup=new PlaybackStart(companion,0,true);
            Future<?> playback=network.submit(()->{try {
                events.add("metadata");assertEquals(0,startup.requestPosition());events.add("negotiated");negotiated.countDown();
                startup.complete();events.add("start");started.set(true);
            }catch(Exception e){throw new RuntimeException(e);}});
            assertTrue(negotiated.await(3,TimeUnit.SECONDS));assertFalse(started.get());assertFalse(companion.isDone());
            previousStopped.countDown();playback.get(3,TimeUnit.SECONDS);
            assertTrue(events.indexOf("negotiated")<events.indexOf("previous-stop"));
            assertTrue(events.indexOf("previous-stop")<events.indexOf("companion-state"));assertTrue(events.indexOf("companion-state")<events.indexOf("start"));
        }finally{previousStopped.countDown();reports.shutdownNow();network.shutdownNow();}
    }
    @Test public void resumeNegotiationWaitsForTheAuthoritativeCompanionPosition() throws Exception {
        CompletableFuture<CompanionApi.Prepared> companion=new CompletableFuture<>();PlaybackStart startup=new PlaybackStart(companion,1000,false);
        ExecutorService network=Executors.newSingleThreadExecutor();CountDownLatch entered=new CountDownLatch(1);
        try {
            Future<Long> request=network.submit(()->{entered.countDown();return startup.requestPosition();});
            assertTrue(entered.await(3,TimeUnit.SECONDS));assertFalse(request.isDone());
            CompanionApi.Prepared resolved=new CompanionApi.Prepared(null,3456);companion.complete(resolved);
            assertEquals(3456L,(long)request.get(3,TimeUnit.SECONDS));assertSame(resolved,startup.complete());
        }finally{network.shutdownNow();}
    }
    @Test public void restartPositionContractMismatchFailsBeforePlaybackStarts() throws Exception {
        CompletableFuture<CompanionApi.Prepared> companion=new CompletableFuture<>();
        PlaybackStart startup=new PlaybackStart(companion,0,true);
        assertEquals(0,startup.requestPosition());
        companion.complete(new CompanionApi.Prepared(null,900));
        assertThrows(IllegalStateException.class,startup::requestPosition);
        assertThrows(IllegalStateException.class,startup::complete);
        assertThrows(IllegalArgumentException.class,()->new PlaybackStart(new CompletableFuture<>(),1000,true));
    }
    @Test public void failedCompanionPreparationCannotSilentlyBecomeNativePlayback() {
        CompletableFuture<CompanionApi.Prepared> failed=new CompletableFuture<>();failed.completeExceptionally(new IllegalStateException("Unavailable"));
        PlaybackStart startup=new PlaybackStart(failed,0,true);
        assertThrows(ExecutionException.class,startup::requestPosition);
        ExecutionException error=assertThrows(ExecutionException.class,startup::complete);assertTrue(error.getCause() instanceof IllegalStateException);
    }
    @Test public void cancellationLeavesEarlierReportsRunningAndCancelsQueuedPreparation() throws Exception {
        ExecutorService reports=Executors.newSingleThreadExecutor();CountDownLatch running=new CountDownLatch(1),release=new CountDownLatch(1);
        AtomicBoolean interrupted=new AtomicBoolean(),prepared=new AtomicBoolean();
        try {
            Future<?> previous=reports.submit(()->{running.countDown();try{release.await();}catch(InterruptedException e){interrupted.set(true);}});
            assertTrue(running.await(3,TimeUnit.SECONDS));
            Future<CompanionApi.Prepared> pending=reports.submit(()->{prepared.set(true);return new CompanionApi.Prepared(null,0);});
            PlaybackStart startup=new PlaybackStart(pending,0,true);startup.cancelPending();assertTrue(pending.isCancelled());
            release.countDown();previous.get(3,TimeUnit.SECONDS);reports.submit(()->{}).get(3,TimeUnit.SECONDS);
            assertFalse(interrupted.get());assertFalse(prepared.get());assertThrows(CancellationException.class,startup::complete);
        }finally{release.countDown();reports.shutdownNow();}
    }
}
