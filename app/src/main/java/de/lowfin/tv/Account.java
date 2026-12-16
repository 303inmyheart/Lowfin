package de.lowfin.tv;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.List;

final class Account {
    final String server,user,token,name,device;
    private volatile String cachedScope;
    Account(String server,String user,String token,String name,String device) {
        this.server=server.replaceAll("/+$", ""); this.user=user; this.token=token; this.name=name; this.device=device;
    }
    static String device(Context c) {
        android.content.SharedPreferences p=c.getSharedPreferences("account",0);
        String id=p.getString("device",null);
        if(id==null) { id=java.util.UUID.randomUUID().toString(); p.edit().putString("device",id).apply(); }
        return id;
    }
    static SecretKey key() throws Exception {
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if(!ks.containsAlias("lowfin-session")) {
            KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder("lowfin-session",KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()); g.generateKey();
        }
        return (SecretKey)ks.getKey("lowfin-session",null);
    }
    void save(Context c) throws Exception {
        android.content.SharedPreferences prefs=c.getSharedPreferences("account",0);
        JSONArray accounts=new JSONArray();
        for(Account saved:saved(c)) if(!same(saved,this)) accounts.put(saved.json());
        accounts.put(json());
        android.content.SharedPreferences.Editor edit=prefs.edit();
        encrypt(edit,"accounts",accounts.toString());
        encrypt(edit,"session",json().toString());
        edit.apply();
    }
    void activate(Context c) throws Exception {
        android.content.SharedPreferences.Editor edit=c.getSharedPreferences("account",0).edit();
        encrypt(edit,"session",json().toString());edit.apply();
    }
    static Account load(Context c) {
        android.content.SharedPreferences p=c.getSharedPreferences("account",0);
        try {
            if(!p.contains("session")) return null;
            String saved=decrypt(p,"session");
            if(saved==null) { // Migrate the original single-account encrypted session.
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(p.getString("iv",""),Base64.NO_WRAP)));
                saved=new String(cipher.doFinal(Base64.decode(p.getString("session",""),Base64.NO_WRAP)),StandardCharsets.UTF_8);
            }
            return from(new JSONObject(saved));
        } catch(Exception e) { clear(c); return null; }
    }
    static void clear(Context c) { c.getSharedPreferences("account",0).edit().remove("session").remove("sessionIv").remove("iv").apply(); }
    static List<Account> saved(Context c) {
        List<Account> result=new ArrayList<>();
        android.content.SharedPreferences prefs=c.getSharedPreferences("account",0);
        try {
            String stored=decrypt(prefs,"accounts");
            if(stored!=null) { JSONArray array=new JSONArray(stored); for(int i=0;i<array.length();i++) { Account a=from(array.optJSONObject(i)); if(a!=null&&!contains(result,a)) result.add(a); } }
        } catch(Exception ignored) { /* Older installs only stored the active session. */ }
        Account active=load(c); if(active!=null&&!contains(result,active)) result.add(0,active);
        return result;
    }
    private static boolean contains(List<Account> accounts,Account candidate) { for(Account account:accounts) if(same(account,candidate)) return true; return false; }
    private static boolean same(Account a,Account b) { return a.server.equalsIgnoreCase(b.server)&&a.user.equalsIgnoreCase(b.user); }
    private JSONObject json() { return Json.obj("server",server,"user",user,"token",token,"name",name,"device",device); }
    private static Account from(JSONObject j) {
        if(j==null)return null;String server=j.optString("server"),user=j.optString("user"),token=j.optString("token");
        if(server.isEmpty()||user.isEmpty()||token.isEmpty())return null;
        return new Account(server,user,token,j.optString("name",user),j.optString("device"));
    }
    private static void encrypt(android.content.SharedPreferences.Editor edit,String name,String value) throws Exception {
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());
        byte[] data=cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
        edit.putString(name+"Iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)).putString(name,Base64.encodeToString(data,Base64.NO_WRAP));
    }
    private static String decrypt(android.content.SharedPreferences prefs,String name) throws Exception {
        String encoded=prefs.getString(name,null),iv=prefs.getString(name+"Iv",null);if(encoded==null||iv==null)return null;
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(encoded,Base64.NO_WRAP)),StandardCharsets.UTF_8);
    }
    String serverScope() {
        try { byte[] b=MessageDigest.getInstance("SHA-256").digest(server.getBytes(StandardCharsets.UTF_8));StringBuilder s=new StringBuilder(64);char[] hex="0123456789abcdef".toCharArray();for(byte x:b){s.append(hex[(x&255)>>>4]);s.append(hex[x&15]);}return s.substring(0,24); }
        catch(Exception e) { throw new IllegalStateException(e); }
    }
    String scope() {
        String ready=cachedScope; if(ready!=null) return ready;
        try { byte[] b=MessageDigest.getInstance("SHA-256").digest((server+"|"+user).getBytes(StandardCharsets.UTF_8));
            StringBuilder s=new StringBuilder(64); char[] hex="0123456789abcdef".toCharArray(); for(byte x:b) { s.append(hex[(x&255)>>>4]); s.append(hex[x&15]); } cachedScope=s.substring(0,24); return cachedScope;
        } catch(Exception e) { throw new IllegalStateException(e); }
    }
}
