package org.telegram.messenger;

import android.content.Context;
import android.content.SharedPreferences;

/** Stores the independent PaniGram session separately from Telegram account storage. */
public final class PaniGramSession {
    private static final String PREFS = "panigram_session";
    private static final String KEY_TOKEN = "token";
    private static final String KEY_PUBLIC_ID = "public_id";
    private static final String KEY_USERNAME = "username";

    private PaniGramSession() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void save(Context context, String token, String publicId, String username) {
        prefs(context).edit().putString(KEY_TOKEN, token).putString(KEY_PUBLIC_ID, publicId).putString(KEY_USERNAME, username).apply();
    }

    public static String token(Context context) { return prefs(context).getString(KEY_TOKEN, null); }
    public static String publicId(Context context) { return prefs(context).getString(KEY_PUBLIC_ID, null); }
    public static String username(Context context) { return prefs(context).getString(KEY_USERNAME, null); }
    public static boolean isLoggedIn(Context context) { String value = token(context); return value != null && !value.isEmpty(); }
    public static void clear(Context context) { prefs(context).edit().clear().apply(); }
}
