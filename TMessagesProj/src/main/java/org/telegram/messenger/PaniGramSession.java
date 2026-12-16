package org.telegram.messenger;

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
 * Stores the independent PaniGram session separately from Telegram account storage.
 * Bearer credentials are encrypted with an AES-GCM key held by Android Keystore.
 */
public final class PaniGramSession {
    private static final String PREFS = "panigram_session";
    private static final String KEY_ALIAS = "PaniGramSessionAesKey";
    private static final String KEY_TOKEN_LEGACY = "token";
    private static final String KEY_TOKEN_CIPHERTEXT = "token_ciphertext";
    private static final String KEY_TOKEN_IV = "token_iv";
    private static final String KEY_PUBLIC_ID = "public_id";
    private static final String KEY_USERNAME = "username";
    private static final int GCM_TAG_LENGTH_BITS = 128;

    private PaniGramSession() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void save(Context context, String token, String publicId, String username) {
        if (token == null || token.isEmpty()) {
            throw new IllegalArgumentException("PaniGram session token is empty");
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey());
            byte[] encrypted = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
            boolean stored = prefs(context).edit()
                    .putString(KEY_TOKEN_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .putString(KEY_TOKEN_IV, Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                    .remove(KEY_TOKEN_LEGACY)
                    .putString(KEY_PUBLIC_ID, publicId)
                    .putString(KEY_USERNAME, username)
                    .commit();
            if (!stored) {
                throw new IllegalStateException("Unable to persist encrypted PaniGram session");
            }
        } catch (Exception e) {
            throw new IllegalStateException("Unable to encrypt PaniGram session", e);
        }
    }

    /**
     * Reads the encrypted credential. A one-time migration encrypts credentials
     * written by older app versions before deleting the plaintext preference.
     */
    public static String token(Context context) {
        SharedPreferences preferences = prefs(context);
        String ciphertext = preferences.getString(KEY_TOKEN_CIPHERTEXT, null);
        String iv = preferences.getString(KEY_TOKEN_IV, null);
        if (ciphertext != null || iv != null) {
            // A partially written encrypted record is corrupt. Never fall back
            // to a legacy plaintext token when either encrypted field exists.
            if (ciphertext == null || iv == null) {
                clear(context);
                return null;
            }
            try {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(),
                        new GCMParameterSpec(GCM_TAG_LENGTH_BITS,
                                Base64.decode(iv, Base64.NO_WRAP)));
                byte[] plaintext = cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP));
                String decrypted = new String(plaintext, StandardCharsets.UTF_8);
                if (decrypted.isEmpty()) {
                    clear(context);
                    return null;
                }
                return decrypted;
            } catch (Exception e) {
                // A restored/corrupt encrypted preference must never fall back to
                // treating ciphertext as a credential or keep a broken local session.
                clear(context);
                return null;
            }
        }

        String legacyToken = preferences.getString(KEY_TOKEN_LEGACY, null);
        if (legacyToken == null || legacyToken.isEmpty()) return null;
        try {
            save(context, legacyToken,
                    preferences.getString(KEY_PUBLIC_ID, null),
                    preferences.getString(KEY_USERNAME, null));
            return legacyToken;
        } catch (Exception e) {
            clear(context);
            return null;
        }
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return (SecretKey) keyStore.getKey(KEY_ALIAS, null);
        }

        KeyGenerator generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }

    public static String publicId(Context context) {
        return prefs(context).getString(KEY_PUBLIC_ID, null);
    }

    public static String username(Context context) {
        return prefs(context).getString(KEY_USERNAME, null);
    }

    public static boolean isLoggedIn(Context context) {
        String value = token(context);
        return value != null && !value.isEmpty();
    }

    public static void clear(Context context) {
        // Remove the encrypted preferences before deleting the key. If key
        // deletion fails, no bearer token remains reachable through the app.
        prefs(context).edit().clear().commit();
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS);
            }
        } catch (Exception ignored) {
            // Local logout must still complete if Keystore cleanup is unavailable.
        }
    }
}
