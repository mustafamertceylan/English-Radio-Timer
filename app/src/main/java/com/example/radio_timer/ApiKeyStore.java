package com.example.radio_timer;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Tur 6: YZ API anahtarı, Android Keystore'daki AES/GCM anahtarıyla şifrelenip ayrı bir tercih dosyasında
 * ({@link #PREF_FILE}, yedeklemeden hariç) saklanır. Anahtar loglanmaz. Şifre çözülemezse (ör. başka cihaza
 * geri yüklenmiş veri) anahtar yokmuş gibi davranılır.
 */
public final class ApiKeyStore {
    private static final String TAG = "ApiKeyStore";
    static final String PREF_FILE = "ai_secure";
    private static final String KEY_BLOB = "gemini_key";
    private static final String ALIAS = "radio_timer_ai_key";
    private static final String TRANSFORM = "AES/GCM/NoPadding";

    private ApiKeyStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE);
    }

    public static boolean hasKey(@NonNull Context c) {
        return prefs(c).contains(KEY_BLOB);
    }

    /** Boş/null anahtar siler. */
    public static boolean save(@NonNull Context c, @Nullable String apiKey) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            prefs(c).edit().remove(KEY_BLOB).apply();
            return true;
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORM);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey());
            byte[] iv = cipher.getIV();
            byte[] ct = cipher.doFinal(apiKey.trim().getBytes(StandardCharsets.UTF_8));
            byte[] blob = new byte[1 + iv.length + ct.length];
            blob[0] = (byte) iv.length;
            System.arraycopy(iv, 0, blob, 1, iv.length);
            System.arraycopy(ct, 0, blob, 1 + iv.length, ct.length);
            prefs(c).edit().putString(KEY_BLOB, Base64.encodeToString(blob, Base64.NO_WRAP)).apply();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "Anahtar şifrelenemedi: " + e.getClass().getSimpleName());
            return false;
        }
    }

    @Nullable
    public static String load(@NonNull Context c) {
        String s = prefs(c).getString(KEY_BLOB, null);
        if (s == null) return null;
        try {
            byte[] blob = Base64.decode(s, Base64.NO_WRAP);
            int ivLen = blob[0];
            Cipher cipher = Cipher.getInstance(TRANSFORM);
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, blob, 1, ivLen));
            byte[] pt = cipher.doFinal(blob, 1 + ivLen, blob.length - 1 - ivLen);
            return new String(pt, StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.w(TAG, "Anahtar çözülemedi: " + e.getClass().getSimpleName());
            return null;
        }
    }

    /** Ayarlarda gösterim: "AIza••••7Qk". */
    @NonNull
    public static String masked(@Nullable String key) {
        if (key == null || key.length() < 8) return "••••";
        return key.substring(0, 4) + "••••••••" + key.substring(key.length() - 3);
    }

    private static SecretKey secretKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        KeyStore.Entry entry = ks.getEntry(ALIAS, null);
        if (entry instanceof KeyStore.SecretKeyEntry) return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return gen.generateKey();
    }
}
