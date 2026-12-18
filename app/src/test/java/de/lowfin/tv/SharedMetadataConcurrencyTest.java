package de.lowfin.tv;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=30)
public class SharedMetadataConcurrencyTest {
    @Test public void visibleAccountReadsProceedDuringAnUncommittedSharedWrite() throws Exception {exercise(true);}
    @Test public void concurrentReadersNeverObserveARolledBackSharedUpdate() throws Exception {exercise(false);}
    private void exercise(boolean commit) throws Exception {
        Context context=RuntimeEnvironment.getApplication();String server="https://"+UUID.randomUUID()+".example";
        Account a=new Account(server,"one","token","One","device"),b=new Account(server,"two","token","Two","device");
        SharedMetadata shared=SharedMetadata.open(context,a.serverScope());
        try(Library first=new Library(context,a);Library second=new Library(context,b)) {
            first.put(Json.obj("Id","visible","Type","Movie","Name","Before","UserData",Json.obj("Played",true)));
            second.put(Json.obj("Id","visible","Type","Movie","UserData",Json.obj("Played",false)));
            first.put(Json.obj("Id","restricted","Type","Movie","Name","Hidden"));
            // Warm both WAL read handles before a batch acquires the shared writer monitor.
            assertNotNull(first.item("visible"));assertNotNull(second.item("visible"));
            ExecutorService threads=Executors.newFixedThreadPool(2);CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
            Future<?> writer=threads.submit(()->shared.transaction(()-> {
                shared.put(Json.obj("Id","visible","Name","After"),false);entered.countDown();
                try{if(!release.await(5,TimeUnit.SECONDS))throw new IllegalStateException("Test release timed out");}catch(InterruptedException stopped){Thread.currentThread().interrupt();throw new IllegalStateException(stopped);}
                if(!commit)throw new IllegalStateException("Rollback test");
            }));
            try {
                assertTrue(entered.await(2,TimeUnit.SECONDS));
                Future<?> reader=threads.submit(()-> {
                    JSONObject single=first.item("visible");assertEquals("Before",single.optString("Name"));assertTrue(Json.played(single));
                    List<JSONObject> batch=second.browse("Movie",null,null,0,50);assertEquals(1,batch.size());assertEquals("Before",batch.get(0).optString("Name"));assertFalse(Json.played(batch.get(0)));assertNull(second.item("restricted"));
                });
                // This must complete while the writer still owns its monitor and SQLite transaction.
                reader.get(2,TimeUnit.SECONDS);assertEquals(1,release.getCount());
                release.countDown();
                if(commit)writer.get(2,TimeUnit.SECONDS);else assertThrows(ExecutionException.class,()->writer.get(2,TimeUnit.SECONDS));
                assertEquals(commit?"After":"Before",first.item("visible").optString("Name"));
                assertEquals(commit?"After":"Before",second.item("visible").optString("Name"));
            }finally{release.countDown();threads.shutdownNow();assertTrue(threads.awaitTermination(5,TimeUnit.SECONDS));}
        }finally{shared.close();}
    }
    @Test public void closedSharedReadHandleReopensWithoutLosingStoredMetadata() {
        SharedMetadata store=SharedMetadata.open(RuntimeEnvironment.getApplication(),UUID.randomUUID().toString());
        try {
            store.put(Json.obj("Id","item","Name","Persisted"),false);SQLiteDatabase old=store.getReadableDatabase();store.close();assertFalse(old.isOpen());
            assertEquals("Persisted",store.get("item").optString("Name"));assertNotSame(old,store.getReadableDatabase());
        }finally{store.close();}
    }
}
