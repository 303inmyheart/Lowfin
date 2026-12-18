package de.lowfin.tv;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import org.json.*;
import java.util.*;

/** Server-scoped public metadata. Visibility and all unknown/user-specific fields stay in Library. */
final class SharedMetadata extends SQLiteOpenHelper {
    private static final Map<String,SharedMetadata> stores=new HashMap<>();
    static synchronized SharedMetadata open(Context context,String scope) {
        SharedMetadata store=stores.get(scope);
        if(store==null){store=new SharedMetadata(context.getApplicationContext(),scope);stores.put(scope,store);}return store;
    }
    private static final Set<String> FIELDS=new HashSet<>(Arrays.asList(
        "Name","OriginalTitle","SortName","Type","Overview","Genres","Tags","Studios","People","ProviderIds",
        "ProductionYear","PremiereDate","EndDate","DateCreated","DateLastMediaAdded","RunTimeTicks",
        "OfficialRating","CommunityRating","CriticRating","Taglines","Status","AirDays","AirTime",
        "ParentId","SeriesId","SeriesName","SeasonId","SeasonName","IndexNumber","IndexNumberEnd","ParentIndexNumber",
        "ImageTags","BackdropImageTags","PrimaryImageAspectRatio","SeriesPrimaryImageTag","SeriesThumbImageTag",
        "SeriesLogoImageTag","ParentLogoItemId","ParentLogoImageTag","ParentThumbItemId","ParentThumbImageTag",
        "ParentBackdropItemId","ParentBackdropImageTags","Width","Height","VideoType","Video3DFormat","Container"));
    private SharedMetadata(Context context,String scope){super(context,"metadata-"+scope+".db",null,2);setWriteAheadLoggingEnabled(true);}
    // Let WAL readers use the open handle without acquiring the batch writer's Java monitor.
    private volatile SQLiteDatabase openedDatabase;
    @Override public SQLiteDatabase getReadableDatabase() {
        SQLiteDatabase db=openedDatabase;if(db!=null&&db.isOpen())return db;
        db=super.getReadableDatabase();openedDatabase=db;return db;
    }
    @Override public SQLiteDatabase getWritableDatabase(){SQLiteDatabase db=super.getWritableDatabase();openedDatabase=db;return db;}
    @Override public synchronized void close(){openedDatabase=null;super.close();}
    public void onCreate(SQLiteDatabase db){db.execSQL("CREATE TABLE metadata(id TEXT PRIMARY KEY,json TEXT NOT NULL)");refs(db);}
    public void onUpgrade(SQLiteDatabase db,int before,int after){refs(db);}
    private void refs(SQLiteDatabase db){db.execSQL("CREATE TABLE IF NOT EXISTS owners(item TEXT,user TEXT,PRIMARY KEY(item,user))");}
    synchronized void transaction(Runnable work){SQLiteDatabase db=getWritableDatabase();db.beginTransaction();try{work.run();db.setTransactionSuccessful();}finally{db.endTransaction();}}
    synchronized void retain(String id,String user){ContentValues v=new ContentValues();v.put("item",id);v.put("user",user);getWritableDatabase().insertWithOnConflict("owners",null,v,SQLiteDatabase.CONFLICT_IGNORE);}
    synchronized void release(String id,String user){SQLiteDatabase db=getWritableDatabase();db.delete("owners","item=? AND user=?",new String[]{id,user});}
    synchronized void forgetUnused(String id){getWritableDatabase().execSQL("DELETE FROM metadata WHERE id=? AND NOT EXISTS(SELECT 1 FROM owners WHERE item=?)",new Object[]{id,id});}
    synchronized boolean retained(String id){try(Cursor row=getReadableDatabase().rawQuery("SELECT 1 FROM owners WHERE item=? LIMIT 1",new String[]{id})){return row.moveToFirst();}}
    static JSONObject local(JSONObject item) {
        JSONObject result=new JSONObject();Iterator<String> keys=item.keys();
        while(keys.hasNext()){String key=keys.next();if(!FIELDS.contains(key)&&!key.equals("LowfinCompanion"))try{result.put(key,item.get(key));}catch(JSONException ignored){}}
        return result;
    }
    JSONObject get(String id) {
        try(Cursor row=getReadableDatabase().rawQuery("SELECT json FROM metadata WHERE id=?",new String[]{id})){
            return row.moveToFirst()?new JSONObject(row.getString(0)):new JSONObject();
        }catch(JSONException invalid){return new JSONObject();}
    }
    synchronized void put(JSONObject item,boolean missingOnly) {
        String id=item.optString("Id");if(id.isEmpty())return;
        JSONObject value=get(id);String before=value.toString();
        for(String field:FIELDS)if(item.has(field)&&(!missingOnly||!value.has(field)))try{value.put(field,item.get(field));}catch(JSONException ignored){}
        String json=value.toString();if(json.equals(before))return;
        ContentValues values=new ContentValues();values.put("id",id);values.put("json",json);
        getWritableDatabase().insertWithOnConflict("metadata",null,values,SQLiteDatabase.CONFLICT_REPLACE);
    }
    List<JSONObject> hydrateAll(List<JSONObject> items) {
        Map<String,JSONObject> metadata=new HashMap<>();
        for(int start=0;start<items.size();start+=128){List<JSONObject> batch=items.subList(start,Math.min(start+128,items.size()));String[] ids=new String[batch.size()];for(int i=0;i<ids.length;i++)ids[i]=batch.get(i).optString("Id");
            try(Cursor rows=getReadableDatabase().rawQuery("SELECT id,json FROM metadata WHERE id IN ("+String.join(",",Collections.nCopies(ids.length,"?"))+")",ids)){while(rows.moveToNext())try{metadata.put(rows.getString(0),new JSONObject(rows.getString(1)));}catch(JSONException invalid){throw new IllegalStateException(invalid);}}
        }
        List<JSONObject> result=new ArrayList<>(items.size());for(JSONObject local:items)result.add(merge(metadata.getOrDefault(local.optString("Id"),new JSONObject()),local));return result;
    }
    JSONObject hydrate(JSONObject local) { return merge(get(local.optString("Id")),local); }
    private static JSONObject merge(JSONObject result,JSONObject local) {
        Iterator<String> keys=local.keys();
        while(keys.hasNext()){String key=keys.next();try{if(!FIELDS.contains(key)||!result.has(key))result.put(key,local.get(key));}catch(JSONException ignored){}}
        return result;
    }
}
