package org.telegram.messenger;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.LinkedHashSet;

/**
 * Typed application boundary for the independent PaniGram backend.
 *
 * This class intentionally exposes PaniGram models and IDs only. It must not
 * manufacture TLRPC objects, write UserConfig, or invoke MTProto controllers.
 */
public final class PaniGramRepository {
    public interface Result<T> {
        void onSuccess(T value);
        void onError(int statusCode, String message);
    }

    private static final PaniGramRepository INSTANCE = new PaniGramRepository();
    private final PaniGramApiClient api = PaniGramApiClient.getInstance();

    private PaniGramRepository() {}

    public static PaniGramRepository getInstance() {
        return INSTANCE;
    }

    public boolean hasSession(android.content.Context context) {
        return PaniGramSession.isLoggedIn(context);
    }

    public String currentPublicId(android.content.Context context) {
        return PaniGramSession.publicId(context);
    }

    /** Validates a locally stored bearer session against the PaniGram server. */
    public void validateSession(android.content.Context context,
                                Result<PaniGramModels.Profile> callback) {
        String token = PaniGramSession.token(context);
        if (token == null || token.isEmpty()) {
            callback.onError(401, "Требуется войти в PaniGram");
            return;
        }
        api.me(token, new PaniGramApiClient.Callback() {
            @Override
            public void onResult(JSONObject response) {
                JSONObject user = response.optJSONObject("user");
                if (user == null || user.optString("id", "").isEmpty()) {
                    callback.onError(0, "Сервер не подтвердил сессию PaniGram");
                    return;
                }
                callback.onSuccess(PaniGramModels.Profile.fromResponse(response));
            }

            @Override
            public void onError(int statusCode, String message) {
                if (statusCode == 401) {
                    PaniGramSession.clear(context.getApplicationContext());
                }
                callback.onError(statusCode, message);
            }
        });
    }

    public void register(android.content.Context context, String username, String password,
                         String displayName, Result<PaniGramModels.Profile> callback) {
        api.register(username, password, displayName, sessionCallback(context, callback));
    }

    public void login(android.content.Context context, String username, String password,
                      Result<PaniGramModels.Profile> callback) {
        api.login(username, password, sessionCallback(context, callback));
    }

    private PaniGramApiClient.Callback sessionCallback(android.content.Context context,
                                                         Result<PaniGramModels.Profile> callback) {
        return new PaniGramApiClient.Callback() {
            @Override
            public void onResult(JSONObject response) {
                String token = response.optString("token", "");
                JSONObject user = response.optJSONObject("user");
                if (user == null || token.isEmpty()) {
                    callback.onError(0, "Некорректный ответ сервера PaniGram");
                    return;
                }
                String publicId = user.optString("id", user.optString("public_id", ""));
                String username = user.optString("username", "");
                if (publicId.isEmpty() || username.isEmpty()) {
                    callback.onError(0, "Сервер не вернул идентификатор пользователя");
                    return;
                }

                // Do not persist a newly issued bearer token until the server
                // independently confirms that it resolves to the same account.
                api.me(token, new PaniGramApiClient.Callback() {
                    @Override
                    public void onResult(JSONObject sessionResponse) {
                        JSONObject verifiedUser = sessionResponse.optJSONObject("user");
                        if (verifiedUser == null
                                || !publicId.equals(verifiedUser.optString("id",
                                        verifiedUser.optString("public_id", "")))
                                || !username.equalsIgnoreCase(
                                        verifiedUser.optString("username", ""))) {
                            callback.onError(0,
                                    "Сервер не подтвердил созданную сессию PaniGram");
                            return;
                        }
                        try {
                            PaniGramSession.save(context.getApplicationContext(),
                                    token, publicId, username);
                        } catch (RuntimeException storageError) {
                            callback.onError(0,
                                    "Не удалось безопасно сохранить сессию на этом устройстве");
                            return;
                        }
                        callback.onSuccess(PaniGramModels.Profile.fromResponse(sessionResponse));
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        callback.onError(statusCode, message);
                    }
                });
            }

            @Override
            public void onError(int statusCode, String message) {
                callback.onError(statusCode, message);
            }
        };
    }

    /**
     * Refreshes server-controlled app settings and keeps the last good response
     * locally so the app can continue using it while offline.
     */
    public void refreshAppConfig(android.content.Context context, Result<JSONObject> callback) {
        String token = PaniGramSession.token(context);
        if (token == null || token.isEmpty()) return;
        api.getAppConfig(token, new PaniGramApiClient.Callback() {
            @Override
            public void onResult(JSONObject response) {
                try {
                    if (response.optInt("configVersion", 0) <= 0
                            || response.optJSONObject("features") == null
                            || response.optJSONObject("currency") == null) {
                        if (callback != null) callback.onError(0, "Некорректная конфигурация PaniGram");
                        return;
                    }
                    context.getApplicationContext().getSharedPreferences(
                            "panigram_remote_config", android.content.Context.MODE_PRIVATE)
                            .edit().putString("last_good_config", response.toString()).apply();
                    if (callback != null) callback.onSuccess(response);
                } catch (Exception error) {
                    if (callback != null) callback.onError(0, "Не удалось сохранить настройки PaniGram");
                }
            }

            @Override
            public void onError(int statusCode, String message) {
                if (callback != null) callback.onError(statusCode, message);
            }
        });
    }

    public String remoteCurrencyLabel(android.content.Context context) {
        JSONObject currency = cachedAppConfig(context).optJSONObject("currency");
        return "Stars";
    }

    /** Returns the last successfully downloaded config, or an empty object on first launch. */
    public JSONObject cachedAppConfig(android.content.Context context) {
        String raw = context.getApplicationContext().getSharedPreferences(
                "panigram_remote_config", android.content.Context.MODE_PRIVATE)
                .getString("last_good_config", "{}");
        try {
            return new JSONObject(raw);
        } catch (Exception ignored) {
            return new JSONObject();
        }
    }

    public void loadProfile(android.content.Context context, Result<PaniGramModels.Profile> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        api.getMyProfile(token, mapped(callback, PaniGramModels.Profile::fromResponse));
    }

    public void updateProfile(android.content.Context context, String bio, Result<Boolean> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (bio == null || bio.length() > 160) {
            callback.onError(0, "Описание профиля должно быть не длиннее 160 символов");
            return;
        }
        api.updateMyProfile(token, bio, mapped(callback, response -> response.optBoolean("ok", false)));
    }

    public void loadChats(android.content.Context context, Result<List<PaniGramModels.Chat>> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        api.getChats(token, mapped(callback, PaniGramModels.Chat::listFromResponse));
    }

    public void loadWallet(android.content.Context context, Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        api.getWallet(token, mapped(callback, response -> response));
    }

    public void loadGiftCatalog(Result<JSONObject> callback) {
        api.getGiftCatalog(mapped(callback, response -> response));
    }

    public void loadCollectibleCatalog(Result<JSONObject> callback) {
        api.getCollectibleCatalog(mapped(callback, response -> response));
    }

    public void loadGiftProfile(String publicId, Result<JSONObject> callback) {
        if (publicId == null || !publicId.trim().matches("[A-Za-z0-9]{8,20}")) {
            callback.onError(0, "Некорректный PaniGram ID");
            return;
        }
        api.getGiftProfile(publicId, mapped(callback, response -> response));
    }

    public void loadGiftInventory(android.content.Context context, Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        api.getGiftInventory(token, mapped(callback, response -> response));
    }

    /** Legacy wallet screen entry point: purchases a regular PaniGram gift. */
    public void purchaseGift(android.content.Context context, long giftId,
                             Result<JSONObject> callback) {
        purchaseGift(context, giftId, false, callback);
    }

    public void purchaseGift(android.content.Context context, long giftId, boolean collectible,
                             Result<JSONObject> callback) {
        purchaseGift(context, giftId, collectible, null, null, callback);
    }

    public void purchaseGift(android.content.Context context, long giftId, boolean collectible,
                             String recipientPublicId, String giftMessage,
                             Result<JSONObject> callback) {
        purchaseGift(context, giftId, collectible, recipientPublicId, giftMessage, false, callback);
    }

    public void purchaseGift(android.content.Context context, long giftId, boolean collectible,
                             String recipientPublicId, String giftMessage, boolean prepayUpgrade,
                             Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (giftId <= 0L) {
            callback.onError(0, "Некорректный идентификатор подарка");
            return;
        }
        if (recipientPublicId != null && !recipientPublicId.trim().matches("[A-Z0-9a-z]{8,20}")) {
            callback.onError(0, "Проверь PaniGram ID получателя");
            return;
        }
        api.purchaseGift(token, giftId, collectible, recipientPublicId, giftMessage,
                prepayUpgrade, mapped(callback, response -> response));
    }

    public void updateGiftProfileState(android.content.Context context, long instanceId,
                                       boolean saved, boolean pinned,
                                       Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (instanceId <= 0L || (pinned && !saved)) {
            callback.onError(0, "Некорректные параметры профиля подарка");
            return;
        }
        api.updateGiftProfileState(token, instanceId, saved, pinned,
                mapped(callback, response -> response));
    }

    public void convertGift(android.content.Context context, long instanceId,
                             Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (instanceId <= 0L) {
            callback.onError(0, "Некорректный идентификатор подарка");
            return;
        }
        api.convertGift(token, instanceId, mapped(callback, response -> response));
    }

    public void upgradeGift(android.content.Context context, long instanceId,
                             Result<JSONObject> callback) {
        upgradeGift(context, instanceId, false, callback);
    }

    /** Upgrade a gift; the independent PaniGram server rolls its attributes. */
    public void upgradeGift(android.content.Context context, long instanceId,
                             boolean keepOriginalDetails,
                             Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (instanceId <= 0L) {
            callback.onError(0, "Некорректный идентификатор подарка");
            return;
        }
        api.upgradeGift(token, instanceId, keepOriginalDetails,
                mapped(callback, response -> response));
    }

    public void upgradeGift(android.content.Context context, long instanceId,
                             boolean keepOriginalDetails, int modelIndex,
                             int patternIndex, int backdropIndex,
                             Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (instanceId <= 0L || modelIndex < 0 || patternIndex < 0 || backdropIndex < 0) {
            callback.onError(0, "Некорректные параметры улучшения подарка");
            return;
        }
        api.upgradeGift(token, instanceId, keepOriginalDetails, modelIndex,
                patternIndex, backdropIndex, mapped(callback, response -> response));
    }

    public void transferGift(android.content.Context context, long instanceId,
                             String recipientPublicId, Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (instanceId <= 0L || recipientPublicId == null
                || !recipientPublicId.matches("[A-Z0-9]{8,20}")) {
            callback.onError(0, "Проверь ID подарка и PaniGram ID получателя");
            return;
        }
        api.transferGift(token, instanceId, recipientPublicId, mapped(callback, response -> response));
    }

    public void createDirectChat(android.content.Context context, String username,
                                 Result<String> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        api.createDirectChat(token, username, mapped(callback,
                response -> response.optString("id", "")));
    }

    public void createGroupChat(android.content.Context context, String title, JSONArray usernames,
                                Result<String> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (title == null || title.trim().isEmpty()) {
            callback.onError(0, "Укажите название группы");
            return;
        }
        // The backend adds the current account as owner. Sending it again in
        // the member list would create a duplicate membership row.
        String ownUsername = PaniGramSession.username(context);
        LinkedHashSet<String> uniqueMembers = new LinkedHashSet<>();
        if (usernames != null) {
            for (int i = 0; i < usernames.length(); i++) {
                String candidate = usernames.optString(i, "").trim();
                if (!candidate.isEmpty() && (ownUsername == null
                        || !candidate.equalsIgnoreCase(ownUsername))) {
                    uniqueMembers.add(candidate);
                }
            }
        }
        if (uniqueMembers.isEmpty()) {
            callback.onError(0, "Добавьте хотя бы одного участника");
            return;
        }
        JSONArray safeUsernames = new JSONArray();
        for (String member : uniqueMembers) safeUsernames.put(member);
        api.createGroupChat(token, title.trim(), safeUsernames, mapped(callback,
                response -> response.optString("id", "")));
    }

    public void loadMessages(android.content.Context context, String chatId, long afterServerId,
                             Result<List<PaniGramModels.Message>> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (!validId(chatId) || afterServerId < 0L) {
            callback.onError(0, "Некорректный идентификатор чата или курсор сообщений");
            return;
        }
        api.getMessages(token, chatId, afterServerId,
                mapped(callback, PaniGramModels.Message::listFromResponse));
    }

    public void uploadAttachment(android.content.Context context, String chatId,
                                 android.net.Uri uri, Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (!validId(chatId) || uri == null) {
            callback.onError(0, "Некорректный чат или файл");
            return;
        }
        api.uploadAttachment(context.getApplicationContext(), token, chatId, uri,
                mapped(callback, response -> response));
    }

    public void sendMessage(android.content.Context context, String chatId, String body,
                            Result<JSONObject> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        if (!validId(chatId) || body == null || body.trim().isEmpty() || body.trim().length() > 4000) {
            callback.onError(0, "Сообщение должно содержать от 1 до 4000 символов");
            return;
        }
        api.sendMessage(token, chatId, body, mapped(callback, response -> response));
    }

    public void logout(android.content.Context context, Result<Boolean> callback) {
        String token = requireToken(context, callback);
        if (token == null) return;
        api.logout(token, new PaniGramApiClient.Callback() {
            @Override
            public void onResult(JSONObject response) {
                PaniGramSession.clear(context.getApplicationContext());
                callback.onSuccess(true);
            }

            @Override
            public void onError(int statusCode, String message) {
                // Local logout must remain possible while offline. The server-side
                // bearer token may remain valid until expiry if revocation failed,
                // but this device immediately forgets its copy.
                PaniGramSession.clear(context.getApplicationContext());
                callback.onSuccess(false);
            }
        });
    }

    private <T> String requireToken(android.content.Context context, Result<T> callback) {
        String token = PaniGramSession.token(context);
        if (token == null || token.isEmpty()) {
            callback.onError(401, "Требуется войти в PaniGram");
            return null;
        }
        return token;
    }

    private interface Mapper<T> {
        T map(JSONObject response);
    }

    private <T> PaniGramApiClient.Callback mapped(Result<T> callback, Mapper<T> mapper) {
        return new PaniGramApiClient.Callback() {
            @Override
            public void onResult(JSONObject response) {
                try {
                    T value = mapper.map(response);
                    if (value == null || (value instanceof String && ((String) value).isEmpty())) {
                        callback.onError(0, "Сервер вернул неполные данные PaniGram");
                    } else {
                        callback.onSuccess(value);
                    }
                } catch (Exception e) {
                    callback.onError(0, e.getMessage() == null
                            ? "Не удалось обработать ответ PaniGram" : e.getMessage());
                }
            }

            @Override
            public void onError(int statusCode, String message) {
                callback.onError(statusCode, message);
            }
        };
    }

    private boolean validId(String value) {
        return value != null && value.matches("[A-Za-z0-9_-]{1,80}");
    }
}
