package de.lowfin.tv;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.*;
import java.io.IOException;
import java.util.*;

/** Resumable ID-only reconciliation. No missing entry is inferred from a failed request. */
final class CachePruning {
    private final Library library;
    CachePruning(Library library){this.library=library;}
    static void schema(SQLiteDatabase db){db.execSQL("CREATE TABLE IF NOT EXISTS cache_removed (id TEXT PRIMARY KEY,json TEXT NOT NULL,pending INTEGER NOT NULL DEFAULT 1)");}
    private final android.util.LruCache<String,Boolean> tombstones=new android.util.LruCache<>(512);
    static void pendingIndex(SQLiteDatabase db){db.execSQL("CREATE INDEX IF NOT EXISTS cache_removed_pending ON cache_removed(id) WHERE pending=1");}
    /** Artwork reads use SQLite's committed WAL snapshot instead of waiting for the Library writer monitor. */
    boolean artworkDeleted(String id) {
        if(library.retired())return true;
        try(Cursor row=library.getReadableDatabase().rawQuery("SELECT 1 FROM cache_removed WHERE id=?",new String[]{id})){return row.moveToFirst()||library.retired();}
    }
    boolean deleted(String id){synchronized(library){
        if(library.retired())return true;SQLiteDatabase db=library.getReadableDatabase();boolean transaction=db.inTransaction();
        if(!transaction){Boolean saved=tombstones.get(id);if(saved!=null)return saved;}
        boolean removed;try(Cursor row=db.rawQuery("SELECT 1 FROM cache_removed WHERE id=?",new String[]{id})){removed=row.moveToFirst();}
        if(!transaction)tombstones.put(id,removed);return removed;
    }}
    void revive(JSONObject item){synchronized(library){if(library.retired())return;String id=item.optString("Id");tombstones.remove(id);library.getWritableDatabase().delete("cache_removed","id=?",new String[]{id});}}
    void begin(){synchronized(library){if(library.retired())return;SQLiteDatabase db=library.getWritableDatabase();db.beginTransaction();try{library.state("cacheDeletionPending","true");library.state("cacheDeletionAfter","");db.setTransactionSuccessful();}finally{db.endTransaction();}}}
    boolean pending(){return "true".equals(library.state("cacheDeletionPending"));}
    private List<String> page(int limit){
        List<String> ids=new ArrayList<>();try(Cursor rows=library.getReadableDatabase().rawQuery("SELECT id FROM items WHERE type IN ('Movie','Series','Season','Episode','BoxSet','Video') AND id>? ORDER BY id LIMIT ?",new String[]{library.state("cacheDeletionAfter"),""+limit})){while(rows.moveToNext())ids.add(rows.getString(0));}return ids;
    }
    /** One bounded request plus definitive individual 404 checks for missing IDs. */
    boolean step(Api api,int limit,java.util.function.BooleanSupplier current) throws Exception {
        List<String> ids=page(limit);long began=System.currentTimeMillis();
        if(ids.isEmpty()){synchronized(library){if(!current.getAsBoolean()||library.retired())return false;SQLiteDatabase db=library.getWritableDatabase();db.beginTransaction();try{library.state("cacheDeletionPending","false");library.state("cacheDeletionVersion","1");library.state("cacheDeletionAfter","");db.setTransactionSuccessful();}finally{db.endTransaction();}}return false;}
        Set<String> missing=missing(api,ids,current);
        if(!current.getAsBoolean())return true;
        synchronized(library){if(library.retired())return false;SQLiteDatabase db=library.getWritableDatabase();db.beginTransaction();try{
            remove(db,missing,began);
            library.state("cacheDeletionAfter",ids.get(ids.size()-1));db.setTransactionSuccessful();
        }finally{db.endTransaction();}}
        return true;
    }
    static Set<String> missing(Api api,List<String> ids) throws Exception {return missing(api,ids,()->true);}
    private static Set<String> missing(Api api,List<String> ids,java.util.function.BooleanSupplier current) throws Exception {
        if(ids.isEmpty()||ids.size()>128)throw new IllegalArgumentException("Invalid cache validation batch");
        Set<String> requested=new LinkedHashSet<>();Map<String,String> normalized=new HashMap<>();
        for(String id:ids){String canonical=Json.normalizedId(id);if(canonical.isEmpty()||normalized.put(canonical,id)!=null)throw new IOException("Invalid cached ID");requested.add(id);}
        JSONObject response=api.get("/Items","UserId",api.account.user,"Ids",String.join(",",ids),"Recursive",true,"Limit",ids.size(),"EnableImages",false,"EnableUserData",false,"EnableTotalRecordCount",true,"CollapseBoxSetItems",false);
        JSONArray items=response.getJSONArray("Items");if(items.length()>ids.size()||response.getInt("TotalRecordCount")!=items.length())throw new IOException("Incomplete cache validation response");
        Set<String> found=new HashSet<>();
        for(int i=0;i<items.length();i++){String canonical=Json.normalizedId(items.getJSONObject(i).getString("Id"));if(!normalized.containsKey(canonical)||!found.add(canonical))throw new IOException("Unexpected cache validation item");requested.remove(normalized.get(canonical));}
        if(!current.getAsBoolean())throw new java.util.concurrent.CancellationException();
        Set<String> removed=new LinkedHashSet<>();
        for(String id:requested) {
            if(!current.getAsBoolean())throw new java.util.concurrent.CancellationException();
            try{JSONObject item=api.item(id);if(!Json.normalizedId(id).equals(Json.normalizedId(item.getString("Id"))))throw new IOException("Unexpected cache item");}
            catch(Api.Failure error){if(error.status!=404)throw error;removed.add(id);}
        }
        return removed;
    }
    /** Caller owns the transaction. Preserve newer local responses arriving during validation. */
    void remove(SQLiteDatabase db,Set<String> ids,long before) throws JSONException {
        Set<String> removed=new HashSet<>();
        for(String id:ids){String json;try(Cursor row=db.rawQuery("SELECT json,stamp FROM items WHERE id=?",new String[]{id})){if(!row.moveToFirst()||row.getLong(1)>before)continue;JSONObject full=library.item(id);json=full==null?row.getString(0):full.toString();}
            ContentValues tombstone=new ContentValues();tombstone.put("id",id);tombstone.put("json",artworkRecord(id,json).toString());tombstones.remove(id);tombstone.put("pending",1);db.insertWithOnConflict("cache_removed",null,tombstone,SQLiteDatabase.CONFLICT_REPLACE);
            library.releaseShared(id);
            db.delete("items","id=?",new String[]{id});db.delete("members","item=?",new String[]{id});db.delete("genres","item=?",new String[]{id});db.delete("cache_artwork","item=?",new String[]{id});db.delete("companion","companion_item=?",new String[]{id});
            db.delete("state","key IN (?,?,?)",new String[]{"ratings-values-"+id,"cover-tags-v2-"+id,"cover-tag-labels-v1-"+id});
            // Prefix ranges use the existing state primary-key index; instr() scanned every saved value.
            for(String prefix:new String[]{"ratings-"+id,"companion-ratings-"+id})db.delete("state","key>=? AND key<?",new String[]{prefix+"-",prefix+"."});
            removed.add(id);
        }
        if(removed.isEmpty())return;
        List<String[]> snapshots=new ArrayList<>();try(Cursor rows=db.rawQuery("SELECT key,value FROM state WHERE value LIKE '%\"Id\"%'",null)){while(rows.moveToNext())snapshots.add(new String[]{rows.getString(0),rows.getString(1)});}
        for(String[] row:snapshots){try{Object value=new JSONTokener(row[1]).nextValue();if(value instanceof JSONObject&&removed.contains(((JSONObject)value).optString("Id"))){db.delete("state","key=?",new String[]{row[0]});continue;}if(prune(value,removed))library.state(row[0],value.toString());}catch(JSONException ignored){}}
    }
    private static JSONObject artworkRecord(String id,String json) {
        JSONObject lean=Json.obj("Id",id);
        try{JSONObject item=new JSONObject(json);for(String field:new String[]{"Type","ImageTags","BackdropImageTags","SeriesId","SeriesPrimaryImageTag","ParentLogoItemId","ParentLogoImageTag","SeriesLogoImageTag","ParentBackdropItemId","ParentBackdropImageTags"})if(item.has(field))lean.put(field,item.get(field));}catch(JSONException invalid){}
        return lean;
    }
    private static boolean prune(Object value,Set<String> ids) throws JSONException {
        boolean changed=false;
        if(value instanceof JSONArray){JSONArray items=(JSONArray)value;for(int i=items.length()-1;i>=0;i--){Object item=items.opt(i);if(item instanceof JSONObject&&ids.contains(((JSONObject)item).optString("Id"))){items.remove(i);changed=true;}else changed|=prune(item,ids);}}
        else if(value instanceof JSONObject){JSONObject item=(JSONObject)value;Iterator<String> keys=item.keys();while(keys.hasNext())changed|=prune(item.opt(keys.next()),ids);}
        return changed;
    }
    List<JSONObject> garbage(int limit) {
        List<JSONObject> result=new ArrayList<>();if(library.retired())return result;
        try(Cursor rows=library.getReadableDatabase().rawQuery("SELECT id,json FROM cache_removed WHERE pending=1 LIMIT ?",new String[]{""+limit})){while(rows.moveToNext()){String id=rows.getString(0);try{JSONObject item=new JSONObject(rows.getString(1));item.put("Id",id);result.add(item);}catch(JSONException invalid){result.add(Json.obj("Id",id));}}}return result;
    }
    void collected(String id){synchronized(library){if(library.retired())return;ContentValues done=new ContentValues();done.put("pending",0);done.put("json",Json.obj("Id",id).toString());library.getWritableDatabase().update("cache_removed",done,"id=?",new String[]{id});}}
}
