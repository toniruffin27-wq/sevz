package com.sourceai.sevz;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * 0.1.30 Priority 3: Android Keystore AES-256-GCM encrypted storage for SEVZ's stored runtime token.
 * The plaintext token is never written to SharedPreferences or logs.
 */
final class RuntimeTokenStore {
    private RuntimeTokenStore() {}
    static final String ALIAS = "sevz_runtime_token_v1";
    static final String PREFS = "sevz_runtime_sec";
    static final String KEY_BLOB = "token_gcm_b64";
    static final int IV_LEN = 12;
    static final int TAG_BITS = 128;

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        }
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return g.generateKey();
    }

    /** Pure-Java AES-GCM envelope pack/unpack (also unit-tested on plain JVM with any 256-bit SecretKey). */
    static byte[] encryptWith(SecretKey k, String plain) throws Exception {
        if (k == null || plain == null) throw new IllegalArgumentException("null key/plain");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, k);
        byte[] iv = c.getIV();
        byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] out = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, out, 0, iv.length);
        System.arraycopy(ct, 0, out, iv.length, ct.length);
        return out;
    }

    static String decryptWith(SecretKey k, byte[] blob) throws Exception {
        if (k == null || blob == null || blob.length <= IV_LEN) throw new IllegalArgumentException("bad blob");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(TAG_BITS, blob, 0, IV_LEN));
        return new String(c.doFinal(blob, IV_LEN, blob.length - IV_LEN), StandardCharsets.UTF_8);
    }

    static boolean save(Context c, String token) {
        if (c == null) return false;
        SharedPreferences p = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (token == null || token.trim().isEmpty()) {
            p.edit().remove(KEY_BLOB).apply();
            return true;
        }
        try {
            byte[] enc = encryptWith(key(), token.trim());
            p.edit().putString(KEY_BLOB, Base64.encodeToString(enc, Base64.NO_WRAP)).apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static String load(Context c) {
        if (c == null) return null;
        String b64 = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BLOB, null);
        if (b64 == null || b64.isEmpty()) return null;
        try {
            return decryptWith(key(), Base64.decode(b64, Base64.NO_WRAP));
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean hasToken(Context c) {
        if (c == null) return false;
        String b64 = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BLOB, null);
        return b64 != null && !b64.isEmpty();
    }

    static void clear(Context c) {
        if (c == null) return;
        c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_BLOB).apply();
    }
}
