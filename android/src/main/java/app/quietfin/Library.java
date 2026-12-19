package app.quietfin;

import android.content.SharedPreferences;
import android.util.Base64;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import javax.crypto.*;
import javax.crypto.spec.*;
import org.json.*;

final class Library {
    private final SharedPreferences storage;
    private SecretKeySpec key;
    private byte[] salt;
    JSONObject data;

    Library(SharedPreferences storage) { this.storage = storage; }
    boolean protectedMode() { return storage.contains("salt"); }
    boolean hasPin() { return protectedMode() && storage.getBoolean("pin",false); }
    String hint() {
        String digits=storage.getString("hint","");
        return hasPin() && digits.matches("[0-9]{2}") ? digits : "";
    }
    void setHint(String pin, boolean enabled) {
        storage.edit().putString("hint",enabled ? pin.substring(0,1)+pin.substring(pin.length()-1) : null).apply();
    }
    private String encode(byte[] bytes) { return Base64.encodeToString(bytes, Base64.NO_WRAP); }
    private byte[] decode(String name) { return Base64.decode(storage.getString(name, ""), Base64.DEFAULT); }

    private SecretKeySpec derive(String password) throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 600000, 256);
        return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(), "AES");
    }

    void open(String password) throws GeneralSecurityException, JSONException {
        String content = storage.getString("library", "{}");
        if (protectedMode()) {
            salt = decode("salt");
            SecretKeySpec candidate = derive(password);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, candidate, new GCMParameterSpec(128, decode("iv")));
            content = new String(cipher.doFinal(decode("library")), StandardCharsets.UTF_8);
            key = candidate;
        }
        data = new JSONObject(content);
        for (String name : new String[]{"tabs", "saved", "history"}) {
            if (!data.has(name)) data.put(name, new JSONArray());
        }
        if (!data.has("details")) data.put("details", new JSONObject());
        if (!data.has("times")) data.put("times", new JSONArray());
        JSONArray times = data.optJSONArray("times");
        while (times.length() < data.optJSONArray("history").length()) times.put(0);
    }

    String field(String url,String field,String fallback) {
        JSONObject entry = data.optJSONObject("details").optJSONObject(url);
        return entry == null ? fallback : entry.optString(field,fallback);
    }

    void update(String url,String field,String value) {
        JSONObject details = data.optJSONObject("details");
        JSONObject entry = details.optJSONObject(url);
        if (entry == null) entry = new JSONObject();
        try { entry.put(field,value); details.put(url,entry); }
        catch (JSONException error) { throw new IllegalStateException(error); }
    }

    void protect(String password) throws GeneralSecurityException {
        salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        key = derive(password);
        save();
    }

    boolean unprotect(String pin) throws GeneralSecurityException {
        if (!hasPin() || key == null || !key.equals(derive(pin))) return false;
        key = null;
        salt = null;
        save();
        return true;
    }

    void close() { key = null; data = null; }

    void save() {
        if (data == null) return;
        java.util.Set<String> retained = new java.util.HashSet<>();
        for (String name : new String[]{"tabs","saved","history"}) {
            JSONArray urls = data.optJSONArray(name);
            for (int index=0;index<urls.length();index++) retained.add(urls.optString(index));
        }
        java.util.Iterator<String> keys = data.optJSONObject("details").keys();
        while (keys.hasNext()) if (!retained.contains(keys.next())) keys.remove();
        SharedPreferences.Editor edit = storage.edit();
        String content = data.toString();
        if (key != null) {
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, key);
                content = encode(cipher.doFinal(content.getBytes(StandardCharsets.UTF_8)));
                edit.putBoolean("pin",true).putString("salt", encode(salt)).putString("iv", encode(cipher.getIV()));
            } catch (GeneralSecurityException error) { throw new IllegalStateException(error); }
        } else {
            edit.remove("pin").remove("hint").remove("salt").remove("iv");
        }
        edit.putString("library", content).apply();
    }
}
