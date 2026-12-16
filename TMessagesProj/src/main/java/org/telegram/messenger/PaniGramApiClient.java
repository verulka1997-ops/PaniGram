package org.telegram.messenger;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * HTTP boundary for the independent PaniGram service.
 *
 * This deliberately does not use Telegram ConnectionsManager, MTProto, or Telegram account state.
 */
public final class PaniGramApiClient {
    public static final String BASE_URL = "https://panigram-api.verulka1997.workers.dev";

    public interface Callback {
        void onResult(JSONObject response);
        void onError(int statusCode, String message);
    }

    private static final PaniGramApiClient INSTANCE = new PaniGramApiClient();
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private PaniGramApiClient() {}

    public static PaniGramApiClient getInstance() {
        return INSTANCE;
    }

    public void register(String username, String password, String displayName, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("username", username);
            body.put("password", password);
            body.put("displayName", displayName == null ? username : displayName);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/auth/register", null, body, callback);
    }

    public void login(String username, String password, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("username", username);
            body.put("password", password);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/auth/login", null, body, callback);
    }

    public void me(String token, Callback callback) {
        request("GET", "/v1/me", token, null, callback);
    }

    public void logout(String token, Callback callback) {
        request("POST", "/v1/auth/logout", token, new JSONObject(), callback);
    }

    public void getWallet(String token, Callback callback) {
        request("GET", "/v1/wallet", token, null, callback);
    }

    public void getGiftCatalog(Callback callback) {
        request("GET", "/v1/gifts/catalog", null, null, callback);
    }

    public void getGiftInventory(String token, Callback callback) {
        request("GET", "/v1/gifts/inventory", token, null, callback);
    }

    public void purchaseGift(String token, long giftId, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("giftId", giftId);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/gifts/purchase", token, body, callback);
    }

    public void transferGift(String token, long instanceId, String recipientPublicId,
                             Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("instanceId", instanceId);
            body.put("recipientPublicId", recipientPublicId);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/gifts/transfer", token, body, callback);
    }

    public void upgradeGift(String token, long instanceId, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("instanceId", instanceId);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/gifts/upgrade", token, body, callback);
    }

    public void getMyProfile(String token, Callback callback) {
        request("GET", "/v1/profile/me", token, null, callback);
    }

    public void updateMyProfile(String token, String bio, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("bio", bio == null ? "" : bio);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("PATCH", "/v1/profile/me", token, body, callback);
    }

    public void getChats(String token, Callback callback) {
        request("GET", "/v1/chats", token, null, callback);
    }

    public void createGroupChat(String token, String title, org.json.JSONArray usernames, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("title", title);
            body.put("usernames", usernames == null ? new org.json.JSONArray() : usernames);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/chats/group", token, body, callback);
    }

    public void createDirectChat(String token, String username, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("username", username);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/chats/direct", token, body, callback);
    }

    public void getMessages(String token, String chatId, Callback callback) {
        getMessages(token, chatId, 0L, callback);
    }

    public void getMessages(String token, String chatId, long afterServerId, Callback callback) {
        if (afterServerId < 0L) {
            deliverError(callback, 0, "Invalid message cursor");
            return;
        }
        request("GET", "/v1/chats/" + pathSegment(chatId) + "/messages?after=" + afterServerId,
                token, null, callback);
    }

    public void sendMessage(String token, String chatId, String message, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("body", message);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/chats/" + pathSegment(chatId) + "/messages", token, body, callback);
    }

    private String pathSegment(String value) {
        if (value == null || !value.matches("[A-Za-z0-9_-]{1,80}")) {
            throw new IllegalArgumentException("Invalid PaniGram resource ID");
        }
        return value;
    }

    private void request(String method, String path, String token, JSONObject body, Callback callback) {
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(BASE_URL + path);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod(method);
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setUseCaches(false);
                connection.setRequestProperty("Accept", "application/json");
                if (token != null && !token.isEmpty()) {
                    connection.setRequestProperty("Authorization", "Bearer " + token);
                }
                if (body != null) {
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                    try (OutputStream output = connection.getOutputStream()) {
                        output.write(bytes);
                    }
                }

                int status = connection.getResponseCode();
                InputStream stream = status >= 200 && status < 400
                        ? connection.getInputStream() : connection.getErrorStream();
                String responseText = readFully(stream);
                JSONObject response = responseText.isEmpty() ? new JSONObject() : new JSONObject(responseText);

                if (status >= 200 && status < 300) {
                    deliverResult(callback, response);
                } else {
                    String message = response.optString("message",
                            response.optString("error", "PaniGram server error"));
                    deliverError(callback, status, message);
                }
            } catch (Exception e) {
                deliverError(callback, 0, e.getMessage() == null ? "Network error" : e.getMessage());
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private String readFully(InputStream stream) throws Exception {
        if (stream == null) return "";
        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line);
        }
        return result.toString();
    }

    private void deliverResult(Callback callback, JSONObject response) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onResult(response));
    }

    private void deliverError(Callback callback, int statusCode, String message) {
        if (callback == null) return;
        mainHandler.post(() -> callback.onError(statusCode,
                message == null || message.isEmpty() ? "Unknown error" : message));
    }
}
