package dev.localplan.notebook;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

final class Vault {
    private final SharedPreferences prefs;
    private final String alias;
    Vault(Context c) { this(c,"session"); }
    Vault(Context c,String name) {
        prefs=c.getSharedPreferences(name,Context.MODE_PRIVATE);
        alias="localplan."+name+".v1";
    }
    private SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(alias)) return (SecretKey)ks.getKey(alias,null);
        KeyGenerator gen = KeyGenerator.getInstance("AES","AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes("GCM").setEncryptionPaddings("NoPadding").build());
        return gen.generateKey();
    }
    JSONObject read() throws Exception {
        String data = prefs.getString("data",null);
        if (data == null) return new JSONObject();
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.NO_WRAP)));
        return new JSONObject(new String(c.doFinal(Base64.decode(data,Base64.NO_WRAP)),"UTF-8"));
    }
    void save(JSONObject obj) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key());
        if (!prefs.edit().putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP))
            .putString("data",Base64.encodeToString(c.doFinal(obj.toString().getBytes("UTF-8")),Base64.NO_WRAP)).commit())
            throw new java.io.IOException("บันทึกเซสชันไม่ได้");
    }
    void clear() throws Exception {
        if (!prefs.edit().clear().commit()) throw new java.io.IOException("ลบเซสชันไม่ได้");
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null); ks.deleteEntry(alias);
    }
}
