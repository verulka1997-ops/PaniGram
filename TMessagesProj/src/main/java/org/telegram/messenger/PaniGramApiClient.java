package org.telegram.messenger;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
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

    // Lazy holder keeps pure sanitizers/model tests usable in the local JVM:
    // Android's main Looper is not available in a plain unit-test process.
    private static final class Holder {
        private static final PaniGramApiClient INSTANCE = new PaniGramApiClient();
    }

    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler;

    static String sanitizeAttachmentMimeType(String mimeType) {
        if (mimeType == null || !mimeType.matches(
                "[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+")) {
            return "application/octet-stream";
        }
        return mimeType;
    }

    static String sanitizeAttachmentFileName(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) return "attachment";
        // Preserve user-visible Unicode names (including Cyrillic), while
        // excluding path separators, quotes and control/header characters.
        String safe = fileName.replaceAll("[^\\p{L}\\p{N}._ -]", "_")
                .replace("\r", "_").replace("\n", "_");
        safe = safe.trim();
        return safe.isEmpty() || ".".equals(safe) || "..".equals(safe)
                ? "attachment" : safe;
    }

    private PaniGramApiClient() {
        mainHandler = new Handler(Looper.getMainLooper());
    }

    public static PaniGramApiClient getInstance() {
        return Holder.INSTANCE;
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

    public void getAppConfig(String token, Callback callback) {
        request("GET", "/v1/app/config", token, null, callback);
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

    public void getCollectibleCatalog(Callback callback) {
        request("GET", "/v1/gifts/collectibles", null, null, callback);
    }

    public void getGiftProfile(String publicId, Callback callback) {
        String safeId = publicId == null ? "" : publicId.trim();
        request("GET", "/v1/gifts/profile?publicId=" + android.net.Uri.encode(safeId),
                null, null, callback);
    }

    public void getGiftInventory(String token, Callback callback) {
        request("GET", "/v1/gifts/inventory", token, null, callback);
    }

    public void purchaseGift(String token, long giftId, boolean collectible, Callback callback) {
        purchaseGift(token, giftId, collectible, null, null, callback);
    }

    public void purchaseGift(String token, long giftId, boolean collectible,
                             String recipientPublicId, String giftMessage, Callback callback) {
        purchaseGift(token, giftId, collectible, recipientPublicId, giftMessage, false, callback);
    }

    public void purchaseGift(String token, long giftId, boolean collectible,
                             String recipientPublicId, String giftMessage,
                             boolean prepayUpgrade, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("giftId", giftId);
            if (recipientPublicId != null && !recipientPublicId.trim().isEmpty()) {
                body.put("recipientPublicId", recipientPublicId.trim());
                body.put("giftMessage", giftMessage == null ? "" : giftMessage.trim());
            }
            if (prepayUpgrade) body.put("prepayUpgrade", true);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", collectible ? "/v1/gifts/collectibles/purchase" : "/v1/gifts/purchase",
                token, body, callback);
    }

    public void updateGiftProfileState(String token, long instanceId, boolean saved,
                                        boolean pinned, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("instanceId", instanceId);
            body.put("saved", saved);
            body.put("pinned", pinned);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/gifts/profile-state", token, body, callback);
    }

    public void convertGift(String token, long instanceId, Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("instanceId", instanceId);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/gifts/convert", token, body, callback);
    }

    public void upgradeGift(String token, long instanceId, boolean keepOriginalDetails,
                             Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("instanceId", instanceId);
            body.put("keepOriginalDetails", keepOriginalDetails);
            body.put("selectionMode", "server_random");
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/gifts/upgrade", token, body, callback);
    }

    /** Legacy overload retained for source compatibility; the server now owns random selection. */
    public void upgradeGift(String token, long instanceId, boolean keepOriginalDetails,
                             int modelIndex, int patternIndex, int backdropIndex,
                             Callback callback) {
        upgradeGift(token, instanceId, keepOriginalDetails, callback);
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
        request("POST", "/v1/profile/me", token, body, callback);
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
        if (!isValidResourceId(chatId)) {
            deliverError(callback, 0, "Некорректный идентификатор чата");
            return;
        }
        if (afterServerId < 0L) {
            deliverError(callback, 0, "Invalid message cursor");
            return;
        }
        request("GET", "/v1/chats/" + pathSegment(chatId) + "/messages?after=" + afterServerId,
                token, null, callback);
    }

    /**
     * Uploads a user-selected document to the independent PaniGram attachment endpoint.
     * The server must validate membership and enforce its own size/type limits.
     */
    public void uploadAttachment(Context context, String token, String chatId,
                                 Uri uri, Callback callback) {
        if (context == null || uri == null || token == null || token.isEmpty()
                || !isValidResourceId(chatId)) {
            deliverError(callback, 0, "Некорректные данные вложения");
            return;
        }
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                ContentResolver resolver = context.getContentResolver();
                String fileName = "attachment";
                long declaredSize = -1L;
                try (Cursor cursor = resolver.query(uri, null, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst()) {
                        int nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                        if (nameColumn >= 0) fileName = cursor.getString(nameColumn);
                        int sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE);
                        if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) {
                            declaredSize = cursor.getLong(sizeColumn);
                        }
                    }
                }
                if (fileName == null || fileName.trim().isEmpty()) fileName = "attachment";
                if (declaredSize > 20L * 1024L * 1024L) {
                    throw new IllegalArgumentException("Максимальный размер файла — 20 МБ");
                }
                String mime = sanitizeAttachmentMimeType(resolver.getType(uri));
                String boundary = "PaniGram-" + UUID.randomUUID().toString().replace("-", "");
                URL url = new URL(BASE_URL + "/v1/chats/" + pathSegment(chatId) + "/attachments");
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(60000);
                connection.setDoOutput(true);
                connection.setChunkedStreamingMode(8192);
                connection.setRequestProperty("Authorization", "Bearer " + token);
                connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
                connection.setRequestProperty("Accept", "application/json");
                try (InputStream input = resolver.openInputStream(uri);
                     DataOutputStream output = new DataOutputStream(connection.getOutputStream())) {
                    if (input == null) throw new IllegalStateException("Не удалось открыть файл");
                    output.writeBytes("--" + boundary + "\r\n");
                    String safeFileName = sanitizeAttachmentFileName(fileName);
                    output.write(("Content-Disposition: form-data; name=\"file\"; filename=\""
                            + safeFileName + "\"\r\n").getBytes(StandardCharsets.UTF_8));
                    output.write(("Content-Type: " + mime + "\r\n\r\n")
                            .getBytes(StandardCharsets.UTF_8));
                    byte[] buffer = new byte[8192];
                    int read;
                    long total = 0L;
                    while ((read = input.read(buffer)) != -1) {
                        total += read;
                        if (total > 20L * 1024L * 1024L) {
                            throw new IllegalArgumentException("Максимальный размер файла — 20 МБ");
                        }
                        output.write(buffer, 0, read);
                    }
                    output.writeBytes("\r\n--" + boundary + "--\r\n");
                    output.flush();
                }
                int status = connection.getResponseCode();
                InputStream stream = status >= 200 && status < 400
                        ? connection.getInputStream() : connection.getErrorStream();
                String responseText = readFully(stream);
                JSONObject response = responseText.isEmpty() ? new JSONObject() : new JSONObject(responseText);
                if (status >= 200 && status < 300) deliverResult(callback, response);
                else deliverError(callback, status, response.optString("message",
                        response.optString("error", "Не удалось загрузить файл")));
            } catch (Exception e) {
                deliverError(callback, 0, e.getMessage() == null
                        ? "Не удалось загрузить файл" : e.getMessage());
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    public void sendMessage(String token, String chatId, String message, Callback callback) {
        if (!isValidResourceId(chatId)) {
            deliverError(callback, 0, "Некорректный идентификатор чата");
            return;
        }
        if (token == null || token.isEmpty()) {
            deliverError(callback, 0, "Требуется авторизация PaniGram");
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put("body", message);
        } catch (Exception e) {
            deliverError(callback, 0, e.getMessage());
            return;
        }
        request("POST", "/v1/chats/" + pathSegment(chatId) + "/messages", token, body, callback);
    }

    private boolean isValidResourceId(String value) {
        return value != null && value.matches("[A-Za-z0-9_-]{1,80}");
    }

    private String pathSegment(String value) {
        if (!isValidResourceId(value)) {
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
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(12000);
                connection.setUseCaches(false);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("Connection", "close");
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
