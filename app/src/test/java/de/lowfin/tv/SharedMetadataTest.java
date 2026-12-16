package de.lowfin.tv;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.json.*;
import java.util.UUID;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class SharedMetadataTest {
    private Library first,second,otherServer;
    @Before public void setup(){String server="https://"+UUID.randomUUID()+".example";first=new Library(RuntimeEnvironment.getApplication(),new Account(server,"one","token","One","device"));second=new Library(RuntimeEnvironment.getApplication(),new Account(server,"two","token","Two","device"));otherServer=new Library(RuntimeEnvironment.getApplication(),new Account(server+"/other","one","token","One","device"));}
    @After public void close(){first.close();second.close();otherServer.close();}
    @Test public void metadataIsReusedOnlyAfterAnAuthorizedItemIsStored() {
        first.put(Json.obj("Id","film","Type","Movie","Overview","Shared description","UserData",Json.obj("Played",true,"IsFavorite",true)));
        assertNull(second.item("film"));
        second.put(Json.obj("Id","film","Type","Movie","UserData",Json.obj("Played",false)));
        assertEquals("Shared description",second.item("film").optString("Overview"));
        assertFalse(Json.object(second.item("film"),"UserData").optBoolean("Played"));
        assertFalse(Json.object(second.item("film"),"UserData").optBoolean("IsFavorite"));
        assertTrue(Json.object(first.item("film"),"UserData").optBoolean("Played"));
        otherServer.put(Json.obj("Id","film","Type","Movie"));assertFalse(otherServer.item("film").has("Overview"));
    }
    @Test public void sharedUpdatesReachOtherUsersAndCredentialsRemainLocal() {
        first.put(Json.obj("Id","film","Type","Movie","ImageTags",Json.obj("Primary","old"),"MediaSources",Json.arr(Json.obj("DirectStreamUrl","private"))));
        second.put(Json.obj("Id","film","Type","Movie"));
        assertFalse(second.item("film").has("MediaSources"));
        second.put(Json.obj("Id","film","Type","Movie","ImageTags",Json.obj("Primary","new")));
        assertEquals("new",Json.object(first.item("film"),"ImageTags").optString("Primary"));
    }
    @Test public void deletingOneUsersEntryKeepsOtherUsersMetadata() throws Exception {
        first.put(Json.obj("Id","film","Type","Movie","Overview","Shared"));second.put(Json.obj("Id","film","Type","Movie"));
        first.completeSync(System.currentTimeMillis()+1000);
        assertNull(first.item("film"));assertEquals("Shared",second.item("film").optString("Overview"));assertTrue(second.sharedRetained("film"));
    }
    @Test public void accountRowsStoreOnlyPersonalDataAndIndexes() throws Exception {
        first.put(Json.obj("Id","film","Type","Movie","Overview","Large shared value","UserData",Json.obj("PlaybackPositionTicks",123)));
        try(android.database.Cursor row=first.getReadableDatabase().rawQuery("SELECT json FROM items WHERE id='film'",null)){assertTrue(row.moveToFirst());JSONObject stored=new JSONObject(row.getString(0));assertFalse(stored.has("Overview"));assertEquals(123,Json.object(stored,"UserData").optInt("PlaybackPositionTicks"));}
    }
    @Test public void existingCacheMigratesWithoutLosingResumeOrDetailFields() throws Exception {
        Account account=new Account("https://"+UUID.randomUUID()+".example","legacy","token","Legacy","device");
        Library legacy=new Library(RuntimeEnvironment.getApplication(),account.scope());
        legacy.put(Json.obj("Id","episode","Type","Episode","Overview","Existing description","UserData",Json.obj("PlaybackPositionTicks",90000000)));
        legacy.close();Library migrated=new Library(RuntimeEnvironment.getApplication(),account);
        try{while(migrated.migrateSharedMetadata()){}assertEquals("Existing description",migrated.item("episode").optString("Overview"));assertEquals(90000000,Json.object(migrated.item("episode"),"UserData").optLong("PlaybackPositionTicks"));}
        finally{migrated.close();}
    }

}
