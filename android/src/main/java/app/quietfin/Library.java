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
    }

    void protect(String password) throws GeneralSecurityException {
        salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        key = derive(password);
        save();
    }

    void close() { key = null; data = null; }

    void save() {
        if (data == null) return;
        SharedPreferences.Editor edit = storage.edit();
        String content = data.toString();
        if (key != null) {
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE, key);
                content = encode(cipher.doFinal(content.getBytes(StandardCharsets.UTF_8)));
                edit.putString("salt", encode(salt)).putString("iv", encode(cipher.getIV()));
            } catch (GeneralSecurityException error) { throw new IllegalStateException(error); }
        }
        edit.putString("library", content).apply();
    }
}
