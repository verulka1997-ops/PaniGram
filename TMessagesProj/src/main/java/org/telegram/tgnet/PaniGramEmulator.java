package org.telegram.tgnet;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.messenger.PaniGramSession;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "Private server" for the original Telegram UI.
 *
 * Every request the unmodified Telegram screens would send to Telegram's servers is intercepted in
 * {@link ConnectionsManager} and answered here with TL objects built from PaniGram API data. No
 * Telegram server is ever contacted. Unsupported methods answer with an RPC error so screens never
 * hang. All state about ownership/balances stays on the PaniGram server; this class only translates.
 */
public final class PaniGramEmulator {
    private static final PaniGramEmulator INSTANCE = new PaniGramEmulator();

    public static PaniGramEmulator getInstance() {
        return INSTANCE;
    }

    private volatile int activeState = 0; // 0 = unknown, 1 = PaniGram session present, 2 = none

    /**
     * PaniGram is a private server: the native Telegram network stack is never used, with or
     * without a signed-in user, so the app can never reach Telegram's servers.
     */
    public boolean isActive() {
        return true;
    }

    private boolean hasSession() {
        int state = activeState;
        if (state == 0) {
            boolean logged = false;
            try {
                logged = PaniGramSession.isLoggedIn(context());
            } catch (Throwable ignored) {
            }
            activeState = logged ? 1 : 2;
            return logged;
        }
        return state == 1;
    }

    /** Call after login/logout so the next request re-reads the session. */
    public void refreshActive() {
        activeState = 0;
        selfId = 0;
        chats = Collections.emptyList();
        history.clear();
        historyLoaded.clear();
    }

    // ---- id mapping -------------------------------------------------------------------------

    private final ConcurrentHashMap<Long, String> userPublicIds = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, PaniGramModels.Member> usersById = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, String> chatPublicIds = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> directChatByUserPublicId = new ConcurrentHashMap<>();

    /** Stable positive 40-bit id derived from a PaniGram public id. */
    public static long idFor(String publicId) {
        long h = 1125899906842597L;
        String s = publicId == null ? "" : publicId;
        for (int i = 0; i < s.length(); i++) {
            h = 31 * h + s.charAt(i);
        }
        return (Math.abs(h) % 1_000_000_000_000L) + 1_000_000L;
    }

    // ---- caches -----------------------------------------------------------------------------

    private volatile List<PaniGramModels.Chat> chats = Collections.emptyList();
    private final Map<String, ArrayList<PaniGramModels.Message>> history = new ConcurrentHashMap<>();
    private final Map<String, Boolean> historyLoaded = new ConcurrentHashMap<>();
    private PaniGramModels.Profile selfProfile;
    private long selfId;
    private String selfPublicId = "";
    private String selfUsername = "";

    private final PaniGramGifts gifts = new PaniGramGifts(this);

    void replyPublic(RequestDelegate d, RequestDelegateTimestamp dt, TLObject response) {
        reply(d, dt, response);
    }

    void failPublic(RequestDelegate d, RequestDelegateTimestamp dt, int code, String text) {
        fail(d, dt, code, text);
    }

    TLRPC.User buildSelfUserPublic() {
        return buildSelfUser();
    }

    PaniGramModels.Member memberForUserId(long userId) {
        return usersById.get(userId);
    }

    private Context context() {
        return ApplicationLoader.applicationContext;
    }

    private SharedPreferences prefs() {
        return context().getSharedPreferences("panigram_emulator", Context.MODE_PRIVATE);
    }

    private int readMax(String chatId) {
        return prefs().getInt("read_" + chatId, 0);
    }

    private void setReadMax(String chatId, int value) {
        prefs().edit().putInt("read_" + chatId, value).apply();
    }

    public void bindSession() {
        selfPublicId = PaniGramSession.publicId(context()) == null ? "" : PaniGramSession.publicId(context());
        selfUsername = PaniGramSession.username(context()) == null ? "" : PaniGramSession.username(context());
        selfId = idFor(selfPublicId);
    }

    public long getSelfId() {
        if (selfId == 0) bindSession();
        return selfId;
    }

    public void setSelfProfile(PaniGramModels.Profile profile) {
        selfProfile = profile;
    }

    // ---- TL builders ------------------------------------------------------------------------

    private String selfDisplayName() {
        if (selfProfile != null && selfProfile.displayName != null && !selfProfile.displayName.isEmpty()) {
            return selfProfile.displayName;
        }
        return selfUsername;
    }

    public TLRPC.User buildSelfUser() {
        if (selfId == 0) bindSession();
        TLRPC.TL_user user = new TLRPC.TL_user();
        user.id = selfId;
        user.self = true;
        user.premium = true;
        user.contact = false;
        user.first_name = selfDisplayName();
        user.last_name = "";
        user.username = selfUsername;
        user.phone = "";
        user.access_hash = selfId;
        user.status = new TLRPC.TL_userStatusOnline();
        ((TLRPC.TL_userStatusOnline) user.status).expires = (int) (System.currentTimeMillis() / 1000) + 300;
        user.flags = 1 | 2 | 8 | 32 | 1024; // access_hash, first_name, username, status, self
        return user;
    }

    private TLRPC.User buildUser(PaniGramModels.Member member) {
        long id = idFor(member.publicId);
        userPublicIds.put(id, member.publicId);
        usersById.put(id, member);
        if (member.publicId.equals(selfPublicId)) {
            return buildSelfUser();
        }
        TLRPC.TL_user user = new TLRPC.TL_user();
        user.id = id;
        user.contact = true;
        user.premium = true;
        user.first_name = member.displayName == null || member.displayName.isEmpty() ? member.username : member.displayName;
        user.last_name = "";
        user.username = member.username;
        user.access_hash = id;
        user.status = new TLRPC.TL_userStatusRecently();
        user.flags = 1 | 2 | 8 | 32 | 2048;
        return user;
    }

    private TLRPC.Chat buildChat(PaniGramModels.Chat chat) {
        long id = idFor(chat.publicId);
        chatPublicIds.put(id, chat.publicId);
        TLRPC.TL_chat tl = new TLRPC.TL_chat();
        tl.id = id;
        tl.title = chat.title == null || chat.title.isEmpty() ? "Группа" : chat.title;
        tl.photo = new TLRPC.TL_chatPhotoEmpty();
        tl.participants_count = Math.max(1, chat.members.size());
        tl.date = (int) (Math.max(chat.updatedAt, 1L));
        tl.version = 1;
        for (PaniGramModels.Member m : chat.members) {
            if (selfPublicId.equals(m.publicId) && "owner".equals(m.role)) {
                tl.creator = true;
            }
        }
        return tl;
    }

    private boolean isGroup(PaniGramModels.Chat chat) {
        return "group".equals(chat.type);
    }

    private PaniGramModels.Member otherMember(PaniGramModels.Chat chat) {
        for (PaniGramModels.Member m : chat.members) {
            if (!selfPublicId.equals(m.publicId)) return m;
        }
        return chat.members.isEmpty() ? null : chat.members.get(0);
    }

    private TLRPC.Peer peerFor(PaniGramModels.Chat chat) {
        if (isGroup(chat)) {
            TLRPC.TL_peerChat peer = new TLRPC.TL_peerChat();
            peer.chat_id = idFor(chat.publicId);
            return peer;
        }
        PaniGramModels.Member other = otherMember(chat);
        TLRPC.TL_peerUser peer = new TLRPC.TL_peerUser();
        peer.user_id = other == null ? selfId : idFor(other.publicId);
        return peer;
    }

    private TLRPC.Message buildMessage(PaniGramModels.Chat chat, PaniGramModels.Message m) {
        TLRPC.TL_message msg = new TLRPC.TL_message();
        msg.id = (int) m.serverId;
        long senderId = idFor(m.senderId);
        boolean out = selfPublicId.equals(m.senderId) || (selfUsername.length() > 0 && selfUsername.equalsIgnoreCase(m.senderUsername));
        if (out) senderId = getSelfId();
        TLRPC.TL_peerUser from = new TLRPC.TL_peerUser();
        from.user_id = senderId;
        msg.from_id = from;
        msg.peer_id = peerFor(chat);
        msg.out = out;
        msg.unread = !out && msg.id > readMax(chat.publicId);
        msg.date = (int) m.createdAt;
        String text = m.body == null ? "" : m.body;
        if (m.attachmentName != null && !m.attachmentName.isEmpty()) {
            text = text.isEmpty() ? m.attachmentName : text + "\n" + m.attachmentName;
        }
        msg.message = text;
        msg.flags = TLRPC.MESSAGE_FLAG_HAS_FROM_ID | (out ? 2 : 0);
        msg.dialog_id = dialogIdFor(chat);
        return msg;
    }

    private long dialogIdFor(PaniGramModels.Chat chat) {
        if (isGroup(chat)) return -idFor(chat.publicId);
        PaniGramModels.Member other = otherMember(chat);
        return other == null ? getSelfId() : idFor(other.publicId);
    }

    private ArrayList<PaniGramModels.Message> historyOf(String chatId) {
        ArrayList<PaniGramModels.Message> list = history.get(chatId);
        if (list == null) {
            list = new ArrayList<>();
            history.put(chatId, list);
        }
        return list;
    }

    private PaniGramModels.Chat chatByPeerAndId(long dialogId) {
        for (PaniGramModels.Chat chat : chats) {
            if (dialogIdFor(chat) == dialogId) return chat;
        }
        return null;
    }

    private TLRPC.Dialog buildDialog(PaniGramModels.Chat chat) {
        ArrayList<PaniGramModels.Message> list = historyOf(chat.publicId);
        TLRPC.TL_dialog dialog = new TLRPC.TL_dialog();
        dialog.peer = peerFor(chat);
        int top = list.isEmpty() ? 0 : (int) list.get(list.size() - 1).serverId;
        dialog.top_message = top;
        int readMax = readMax(chat.publicId);
        dialog.read_inbox_max_id = readMax;
        dialog.read_outbox_max_id = 0;
        int unread = 0;
        for (PaniGramModels.Message m : list) {
            boolean out = selfPublicId.equals(m.senderId) || (selfUsername.length() > 0 && selfUsername.equalsIgnoreCase(m.senderUsername));
            if (!out && (int) m.serverId > readMax) unread++;
        }
        dialog.unread_count = unread;
        dialog.pinned = chat.pinned;
        TLRPC.TL_peerNotifySettings settings = new TLRPC.TL_peerNotifySettings();
        if (chat.muted) {
            settings.flags |= 4;
            settings.mute_until = Integer.MAX_VALUE;
        }
        dialog.notify_settings = settings;
        dialog.id = dialogIdFor(chat);
        dialog.last_message_date = list.isEmpty() ? (int) chat.updatedAt : (int) list.get(list.size() - 1).createdAt;
        return dialog;
    }

    // ---- request dispatch -------------------------------------------------------------------

    /** @return true if the request was handled here and must not reach the native network. */
    public boolean handle(int account, TLObject req, RequestDelegate onComplete, RequestDelegateTimestamp onCompleteTimestamp) {
        if (!hasSession()) {
            fail(onComplete, onCompleteTimestamp, 401, "AUTH_KEY_UNREGISTERED");
            return true;
        }
        if (selfId == 0) bindSession();
        try {
            if (req instanceof org.telegram.tgnet.tl.TL_stars.getStarGifts) {
                gifts.handleGetStarGifts(onComplete, onCompleteTimestamp);
            } else if (req instanceof org.telegram.tgnet.tl.TL_stars.getSavedStarGifts) {
                gifts.handleGetSavedStarGifts((org.telegram.tgnet.tl.TL_stars.getSavedStarGifts) req, onComplete, onCompleteTimestamp);
            } else if (req instanceof org.telegram.tgnet.tl.TL_stars.getStarGiftUpgradePreview) {
                gifts.handleUpgradePreview((org.telegram.tgnet.tl.TL_stars.getStarGiftUpgradePreview) req, onComplete, onCompleteTimestamp);
            } else if (req instanceof TLRPC.TL_payments_getPaymentForm && gifts.handleGetPaymentForm((TLRPC.TL_payments_getPaymentForm) req, onComplete, onCompleteTimestamp)) {
                // handled by the gifts layer
            } else if (req instanceof org.telegram.tgnet.tl.TL_stars.TL_payments_sendStarsForm && gifts.handleSendStarsForm((org.telegram.tgnet.tl.TL_stars.TL_payments_sendStarsForm) req, onComplete, onCompleteTimestamp)) {
                // handled by the gifts layer
            } else if (req instanceof TLRPC.TL_upload_getFile && gifts.handleGetFile((TLRPC.TL_upload_getFile) req, onComplete, onCompleteTimestamp)) {
                // gift sticker bytes served from bundled assets
            } else if (req instanceof TLRPC.TL_help_getAppConfig) {
                reply(onComplete, onCompleteTimestamp, buildAppConfig());
            } else if (req instanceof TLRPC.TL_users_getUsers) {
                handleGetUsers((TLRPC.TL_users_getUsers) req, onComplete, onCompleteTimestamp);
            } else if (req instanceof TLRPC.TL_updates_getState) {
                reply(onComplete, onCompleteTimestamp, buildState(account));
            } else if (req instanceof TLRPC.TL_updates_getDifference) {
                TLRPC.TL_updates_differenceEmpty diff = new TLRPC.TL_updates_differenceEmpty();
                diff.date = (int) (System.currentTimeMillis() / 1000);
                diff.seq = 0;
                reply(onComplete, onCompleteTimestamp, diff);
            } else if (req instanceof TLRPC.TL_messages_getDialogs) {
                withChats(true, onComplete, onCompleteTimestamp, () -> reply(onComplete, onCompleteTimestamp, buildDialogs(false)));
            } else if (req instanceof TLRPC.TL_messages_getPinnedDialogs) {
                withChats(true, onComplete, onCompleteTimestamp, () -> reply(onComplete, onCompleteTimestamp, buildPeerDialogs(null, true, account)));
            } else if (req instanceof TLRPC.TL_messages_getPeerDialogs) {
                final TLRPC.TL_messages_getPeerDialogs r = (TLRPC.TL_messages_getPeerDialogs) req;
                withChats(true, onComplete, onCompleteTimestamp, () -> reply(onComplete, onCompleteTimestamp, buildPeerDialogs(r, false, account)));
            } else if (req instanceof TLRPC.TL_messages_getDialogFilters) {
                TLRPC.TL_messages_dialogFilters filters = new TLRPC.TL_messages_dialogFilters();
                reply(onComplete, onCompleteTimestamp, filters);
            } else if (req instanceof TLRPC.TL_messages_getHistory) {
                handleGetHistory((TLRPC.TL_messages_getHistory) req, onComplete, onCompleteTimestamp);
            } else if (req instanceof TLRPC.TL_messages_readHistory) {
                handleReadHistory((TLRPC.TL_messages_readHistory) req, onComplete, onCompleteTimestamp, account);
            } else if (req instanceof TLRPC.TL_messages_sendMessage) {
                handleSendMessage((TLRPC.TL_messages_sendMessage) req, onComplete, onCompleteTimestamp, account);
            } else if (req instanceof TLRPC.TL_users_getFullUser) {
                final TLRPC.TL_users_getFullUser r = (TLRPC.TL_users_getFullUser) req;
                withChats(false, onComplete, onCompleteTimestamp, () -> handleGetFullUser(r, onComplete, onCompleteTimestamp));
            } else if (req instanceof TLRPC.TL_contacts_resolveUsername) {
                handleResolveUsername((TLRPC.TL_contacts_resolveUsername) req, onComplete, onCompleteTimestamp);
            } else if (req instanceof TLRPC.TL_messages_createChat) {
                handleCreateChat((TLRPC.TL_messages_createChat) req, onComplete, onCompleteTimestamp);
            } else if (req instanceof TLRPC.TL_messages_getFullChat) {
                final TLRPC.TL_messages_getFullChat r = (TLRPC.TL_messages_getFullChat) req;
                withChats(false, onComplete, onCompleteTimestamp, () -> handleGetFullChat(r, onComplete, onCompleteTimestamp));
            } else if (req instanceof org.telegram.tgnet.tl.TL_stars.TL_payments_getStarsStatus) {
                handleStarsStatus((org.telegram.tgnet.tl.TL_stars.TL_payments_getStarsStatus) req, onComplete, onCompleteTimestamp);
            } else if (req instanceof TLRPC.TL_auth_logOut) {
                PaniGramRepository.getInstance().logout(context(), new PaniGramRepository.Result<Boolean>() {
                    @Override
                    public void onSuccess(Boolean value) {
                        stopPolling();
                        refreshActive();
                        reply(onComplete, onCompleteTimestamp, new TLRPC.TL_auth_loggedOut());
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        stopPolling();
                        refreshActive();
                        reply(onComplete, onCompleteTimestamp, new TLRPC.TL_auth_loggedOut());
                    }
                });
            } else if (req instanceof TLRPC.TL_contacts_getContacts) {
                withChats(false, onComplete, onCompleteTimestamp, () -> reply(onComplete, onCompleteTimestamp, buildContacts()));
            } else {
                fail(onComplete, onCompleteTimestamp, 400, "PANIGRAM_METHOD_NOT_SUPPORTED");
            }
        } catch (Throwable t) {
            fail(onComplete, onCompleteTimestamp, 500, "PANIGRAM_INTERNAL_ERROR");
        }
        return true;
    }

    private void reply(RequestDelegate d, RequestDelegateTimestamp dt, TLObject response) {
        Utilities.stageQueue.postRunnable(() -> {
            if (d != null) {
                d.run(response, null);
            } else if (dt != null) {
                dt.run(response, null, System.currentTimeMillis());
            }
        });
    }

    private void fail(RequestDelegate d, RequestDelegateTimestamp dt, int code, String text) {
        TLRPC.TL_error error = new TLRPC.TL_error();
        error.code = code;
        error.text = text;
        Utilities.stageQueue.postRunnable(() -> {
            if (d != null) {
                d.run(null, error);
            } else if (dt != null) {
                dt.run(null, error, System.currentTimeMillis());
            }
        });
    }

    private interface Done {
        void run();
    }

    /** Ensures the chat list (and optionally every chat's history) is loaded, then continues. */
    private void withChats(boolean withHistory, RequestDelegate d, RequestDelegateTimestamp dt, Done done) {
        PaniGramRepository.getInstance().loadChats(context(), new PaniGramRepository.Result<List<PaniGramModels.Chat>>() {
            @Override
            public void onSuccess(List<PaniGramModels.Chat> value) {
                chats = value;
                for (PaniGramModels.Chat chat : value) {
                    chatPublicIds.put(idFor(chat.publicId), chat.publicId);
                    for (PaniGramModels.Member m : chat.members) {
                        userPublicIds.put(idFor(m.publicId), m.publicId);
                        usersById.put(idFor(m.publicId), m);
                    }
                    if (!isGroup(chat)) {
                        PaniGramModels.Member other = otherMember(chat);
                        if (other != null) directChatByUserPublicId.put(other.publicId, chat.publicId);
                    }
                }
                if (!withHistory) {
                    done.run();
                    return;
                }
                loadHistories(new ArrayList<>(value), 0, done);
            }

            @Override
            public void onError(int statusCode, String message) {
                fail(d, dt, statusCode == 401 ? 401 : 500, statusCode == 401 ? "AUTH_KEY_UNREGISTERED" : "PANIGRAM_OFFLINE");
            }
        });
    }

    private void loadHistories(List<PaniGramModels.Chat> list, int index, Done done) {
        if (index >= list.size()) {
            done.run();
            return;
        }
        PaniGramModels.Chat chat = list.get(index);
        loadHistoryFull(chat.publicId, () -> loadHistories(list, index + 1, done));
    }

    private void loadHistoryFull(String chatId, Done done) {
        ArrayList<PaniGramModels.Message> list = historyOf(chatId);
        long after = list.isEmpty() ? 0L : list.get(list.size() - 1).serverId;
        PaniGramRepository.getInstance().loadMessages(context(), chatId, after, new PaniGramRepository.Result<List<PaniGramModels.Message>>() {
            @Override
            public void onSuccess(List<PaniGramModels.Message> value) {
                synchronized (list) {
                    for (PaniGramModels.Message m : value) {
                        if (list.isEmpty() || m.serverId > list.get(list.size() - 1).serverId) list.add(m);
                    }
                }
                if (value.size() >= 100 && list.size() < 5000) {
                    loadHistoryFull(chatId, done);
                } else {
                    historyLoaded.put(chatId, true);
                    done.run();
                }
            }

            @Override
            public void onError(int statusCode, String message) {
                done.run();
            }
        });
    }

    private TLRPC.TL_updates_state buildState(int account) {
        TLRPC.TL_updates_state state = new TLRPC.TL_updates_state();
        int pts = MessagesStorage.getInstance(account).getLastPtsValue();
        state.pts = Math.max(pts, 1);
        state.qts = 0;
        state.date = (int) (System.currentTimeMillis() / 1000);
        state.seq = 0;
        state.unread_count = 0;
        return state;
    }

    private static TLRPC.TL_jsonObjectValue jsonBool(String key, boolean v) {
        TLRPC.TL_jsonObjectValue o = new TLRPC.TL_jsonObjectValue();
        o.key = key;
        TLRPC.TL_jsonBool b = new TLRPC.TL_jsonBool();
        b.value = v;
        o.value = b;
        return o;
    }

    /** App config of the private server: Stars/gifts on, Fragment/TON wallet off, Premium for everyone. */
    private TLRPC.TL_help_appConfig buildAppConfig() {
        TLRPC.TL_jsonObject obj = new TLRPC.TL_jsonObject();
        obj.value.add(jsonBool("stars_purchase_blocked", false));
        obj.value.add(jsonBool("stargifts_blocked", false));
        obj.value.add(jsonBool("stars_gifts_enabled", true));
        obj.value.add(jsonBool("enable_gifts_in_profile", true));
        obj.value.add(jsonBool("premium_purchase_blocked", false));
        obj.value.add(jsonBool("wallet_available", false));
        obj.value.add(jsonBool("stargifts_fragment_resale_enabled", false));
        obj.value.add(jsonBool("stars_resale_ton_topup_enabled", false));
        TLRPC.TL_help_appConfig cfg = new TLRPC.TL_help_appConfig();
        cfg.hash = 1;
        cfg.config = obj;
        return cfg;
    }

    private void handleGetUsers(TLRPC.TL_users_getUsers req, RequestDelegate d, RequestDelegateTimestamp dt) {
        Vector<TLRPC.User> vector = new Vector<>(null);
        for (TLRPC.InputUser input : req.id) {
            if (input instanceof TLRPC.TL_inputUserSelf) {
                vector.objects.add(buildSelfUser());
            } else if (input != null) {
                PaniGramModels.Member member = usersById.get(input.user_id);
                if (input.user_id == getSelfId()) {
                    vector.objects.add(buildSelfUser());
                } else if (member != null) {
                    vector.objects.add(buildUser(member));
                }
            }
        }
        reply(d, dt, vector);
    }

    private void handleGetFullUser(TLRPC.TL_users_getFullUser req, RequestDelegate d, RequestDelegateTimestamp dt) {
        long id = req.id instanceof TLRPC.TL_inputUserSelf ? getSelfId() : req.id.user_id;
        TLRPC.User user;
        String about = "";
        if (id == getSelfId()) {
            user = buildSelfUser();
            if (selfProfile != null && selfProfile.bio != null) about = selfProfile.bio;
        } else {
            PaniGramModels.Member member = usersById.get(id);
            if (member == null) {
                fail(d, dt, 400, "USER_ID_INVALID");
                return;
            }
            user = buildUser(member);
        }
        TLRPC.TL_userFull full = new TLRPC.TL_userFull();
        full.id = id;
        full.user = user;
        full.about = about;
        full.settings = new TLRPC.TL_peerSettings();
        full.notify_settings = new TLRPC.TL_peerNotifySettings();
        full.can_pin_message = true;
        if (!about.isEmpty()) full.flags |= 2;
        TLRPC.TL_users_userFull result = new TLRPC.TL_users_userFull();
        result.full_user = full;
        result.users.add(user);
        reply(d, dt, result);
    }

    private void handleResolveUsername(TLRPC.TL_contacts_resolveUsername req, RequestDelegate d, RequestDelegateTimestamp dt) {
        final String username = req.username == null ? "" : req.username.replaceFirst("^@", "");
        if (username.equalsIgnoreCase(selfUsername)) {
            TLRPC.TL_contacts_resolvedPeer self = new TLRPC.TL_contacts_resolvedPeer();
            TLRPC.TL_peerUser peer = new TLRPC.TL_peerUser();
            peer.user_id = getSelfId();
            self.peer = peer;
            self.users.add(buildSelfUser());
            reply(d, dt, self);
            return;
        }
        if (!username.matches("[A-Za-z0-9_]{3,24}")) {
            fail(d, dt, 400, "USERNAME_INVALID");
            return;
        }
        PaniGramRepository.getInstance().createDirectChat(context(), username, new PaniGramRepository.Result<String>() {
            @Override
            public void onSuccess(String chatId) {
                withChats(false, d, dt, () -> {
                    for (PaniGramModels.Chat chat : chats) {
                        if (isGroup(chat)) continue;
                        PaniGramModels.Member other = otherMember(chat);
                        if (other != null && username.equalsIgnoreCase(other.username)) {
                            TLRPC.TL_contacts_resolvedPeer resolved = new TLRPC.TL_contacts_resolvedPeer();
                            TLRPC.TL_peerUser peer = new TLRPC.TL_peerUser();
                            peer.user_id = idFor(other.publicId);
                            resolved.peer = peer;
                            resolved.users.add(buildUser(other));
                            reply(d, dt, resolved);
                            return;
                        }
                    }
                    fail(d, dt, 400, "USERNAME_NOT_OCCUPIED");
                });
            }

            @Override
            public void onError(int statusCode, String message) {
                fail(d, dt, 400, "USERNAME_NOT_OCCUPIED");
            }
        });
    }

    private void handleCreateChat(TLRPC.TL_messages_createChat req, RequestDelegate d, RequestDelegateTimestamp dt) {
        final org.json.JSONArray usernames = new org.json.JSONArray();
        for (TLRPC.InputUser input : req.users) {
            PaniGramModels.Member member = input == null ? null : usersById.get(input.user_id);
            if (member != null && member.username != null && !member.username.isEmpty()) usernames.put(member.username);
        }
        final String title = req.title == null ? "" : req.title;
        PaniGramRepository.getInstance().createGroupChat(context(), title, usernames, new PaniGramRepository.Result<String>() {
            @Override
            public void onSuccess(String chatId) {
                withChats(false, d, dt, () -> {
                    for (PaniGramModels.Chat chat : chats) {
                        if (chat.publicId.equals(chatId)) {
                            TLRPC.TL_updates updates = new TLRPC.TL_updates();
                            updates.chats.add(buildChat(chat));
                            updates.users.add(buildSelfUser());
                            for (PaniGramModels.Member m : chat.members) updates.users.add(buildUser(m));
                            updates.date = (int) (System.currentTimeMillis() / 1000);
                            updates.seq = 0;
                            TLRPC.TL_messages_invitedUsers invited = new TLRPC.TL_messages_invitedUsers();
                            invited.updates = updates;
                            reply(d, dt, invited);
                            return;
                        }
                    }
                    fail(d, dt, 500, "PANIGRAM_CHAT_NOT_FOUND");
                });
            }

            @Override
            public void onError(int statusCode, String message) {
                fail(d, dt, 400, "PANIGRAM_CREATE_CHAT_FAILED");
            }
        });
    }

    private void handleGetFullChat(TLRPC.TL_messages_getFullChat req, RequestDelegate d, RequestDelegateTimestamp dt) {
        String publicId = chatPublicIds.get(req.chat_id);
        PaniGramModels.Chat chat = null;
        for (PaniGramModels.Chat c : chats) {
            if (c.publicId.equals(publicId)) chat = c;
        }
        if (chat == null) {
            fail(d, dt, 400, "CHAT_ID_INVALID");
            return;
        }
        TLRPC.TL_chatFull full = new TLRPC.TL_chatFull();
        full.id = req.chat_id;
        full.about = "";
        full.notify_settings = new TLRPC.TL_peerNotifySettings();
        TLRPC.TL_chatParticipants participants = new TLRPC.TL_chatParticipants();
        participants.chat_id = req.chat_id;
        participants.version = 1;
        TLRPC.TL_messages_chatFull result = new TLRPC.TL_messages_chatFull();
        result.users.add(buildSelfUser());
        for (PaniGramModels.Member m : chat.members) {
            long uid = idFor(m.publicId);
            TLRPC.ChatParticipant participant;
            if ("owner".equals(m.role)) {
                participant = new TLRPC.TL_chatParticipantCreator();
            } else if ("admin".equals(m.role)) {
                participant = new TLRPC.TL_chatParticipantAdmin();
            } else {
                participant = new TLRPC.TL_chatParticipant();
            }
            participant.user_id = uid;
            participant.inviter_id = getSelfId();
            participant.date = (int) chat.updatedAt;
            participants.participants.add(participant);
            result.users.add(buildUser(m));
        }
        full.participants = participants;
        result.full_chat = full;
        result.chats.add(buildChat(chat));
        reply(d, dt, result);
    }

    /** PaniStars balance and history rendered by Telegram's own Stars screens. */
    private void handleStarsStatus(org.telegram.tgnet.tl.TL_stars.TL_payments_getStarsStatus req, RequestDelegate d, RequestDelegateTimestamp dt) {
        if (req.ton) {
            // PaniGram has no TON/Fragment: the Toncoin balance is always empty.
            org.telegram.tgnet.tl.TL_stars.TL_payments_starsStatus ton = new org.telegram.tgnet.tl.TL_stars.TL_payments_starsStatus();
            ton.balance = new org.telegram.tgnet.tl.TL_stars.TL_starsTonAmount();
            reply(d, dt, ton);
            return;
        }
        PaniGramRepository.getInstance().loadWallet(context(), new PaniGramRepository.Result<JSONObject>() {
            @Override
            public void onSuccess(JSONObject wallet) {
                org.telegram.tgnet.tl.TL_stars.TL_payments_starsStatus status = new org.telegram.tgnet.tl.TL_stars.TL_payments_starsStatus();
                status.balance = org.telegram.tgnet.tl.TL_stars.StarsAmount.ofStars(wallet.optLong("balance", 0L));
                org.json.JSONArray txs = wallet.optJSONArray("transactions");
                if (txs != null) {
                    for (int i = 0; i < txs.length(); i++) {
                        JSONObject tx = txs.optJSONObject(i);
                        if (tx == null) continue;
                        org.telegram.tgnet.tl.TL_stars.TL_starsTransaction t = new org.telegram.tgnet.tl.TL_stars.TL_starsTransaction();
                        t.id = tx.optString("id", "panigram_" + i);
                        t.amount = org.telegram.tgnet.tl.TL_stars.StarsAmount.ofStars(tx.optLong("amount", 0L));
                        long created = tx.optLong("createdAt", System.currentTimeMillis() / 1000);
                        t.date = (int) (created > 100000000000L ? created / 1000 : created);
                        t.title = tx.optString("description", tx.optString("type", "PaniStars"));
                        t.peer = new org.telegram.tgnet.tl.TL_stars.TL_starsTransactionPeerUnsupported();
                        status.history.add(t);
                    }
                }
                reply(d, dt, status);
            }

            @Override
            public void onError(int statusCode, String message) {
                fail(d, dt, 400, "PANIGRAM_WALLET_UNAVAILABLE");
            }
        });
    }

    private TLRPC.messages_Dialogs buildDialogs(boolean pinnedOnly) {
        TLRPC.TL_messages_dialogs result = new TLRPC.TL_messages_dialogs();
        fillDialogs(result.dialogs, result.messages, result.chats, result.users, pinnedOnly, null);
        return result;
    }

    private void fillDialogs(ArrayList<TLRPC.Dialog> dialogs, ArrayList<TLRPC.Message> messages,
                             ArrayList<TLRPC.Chat> tlChats, ArrayList<TLRPC.User> users,
                             boolean pinnedOnly, List<Long> onlyDialogIds) {
        HashMap<Long, TLRPC.User> userMap = new HashMap<>();
        userMap.put(getSelfId(), buildSelfUser());
        for (PaniGramModels.Chat chat : chats) {
            if (pinnedOnly && !chat.pinned) continue;
            if (onlyDialogIds != null && !onlyDialogIds.contains(dialogIdFor(chat))) continue;
            ArrayList<PaniGramModels.Message> list = historyOf(chat.publicId);
            TLRPC.Dialog dialog = buildDialog(chat);
            if (list.isEmpty() && chat.lastMessage == null) {
                // Chats without messages still appear, like an empty Telegram chat.
            }
            dialogs.add(dialog);
            if (!list.isEmpty()) {
                messages.add(buildMessage(chat, list.get(list.size() - 1)));
            }
            if (isGroup(chat)) tlChats.add(buildChat(chat));
            for (PaniGramModels.Member m : chat.members) {
                userMap.put(idFor(m.publicId), buildUser(m));
            }
        }
        users.addAll(userMap.values());
        Collections.sort(dialogs, (a, b) -> {
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            return Integer.compare(b.last_message_date, a.last_message_date);
        });
        int pinnedNum = dialogs.size();
        for (TLRPC.Dialog dialog : dialogs) {
            if (dialog.pinned) dialog.pinnedNum = pinnedNum--;
        }
    }

    private TLRPC.TL_messages_peerDialogs buildPeerDialogs(TLRPC.TL_messages_getPeerDialogs req, boolean pinned, int account) {
        TLRPC.TL_messages_peerDialogs result = new TLRPC.TL_messages_peerDialogs();
        ArrayList<Long> ids = null;
        if (req != null) {
            ids = new ArrayList<>();
            for (TLRPC.InputDialogPeer p : req.peers) {
                if (p instanceof TLRPC.TL_inputDialogPeer && ((TLRPC.TL_inputDialogPeer) p).peer != null) {
                    TLRPC.InputPeer peer = ((TLRPC.TL_inputDialogPeer) p).peer;
                    if (peer.chat_id != 0) ids.add(-peer.chat_id);
                    else if (peer instanceof TLRPC.TL_inputPeerSelf) ids.add(getSelfId());
                    else ids.add(peer.user_id);
                }
            }
        }
        fillDialogs(result.dialogs, result.messages, result.chats, result.users, pinned, ids);
        result.state = buildState(account);
        return result;
    }

    private TLRPC.contacts_Contacts buildContacts() {
        TLRPC.TL_contacts_contacts result = new TLRPC.TL_contacts_contacts();
        HashMap<Long, TLRPC.User> map = new HashMap<>();
        for (PaniGramModels.Chat chat : chats) {
            if (isGroup(chat)) continue;
            PaniGramModels.Member other = otherMember(chat);
            if (other == null || selfPublicId.equals(other.publicId)) continue;
            long id = idFor(other.publicId);
            if (map.containsKey(id)) continue;
            map.put(id, buildUser(other));
            TLRPC.TL_contact contact = new TLRPC.TL_contact();
            contact.user_id = id;
            contact.mutual = true;
            result.contacts.add(contact);
        }
        result.users.addAll(map.values());
        result.saved_count = result.contacts.size();
        return result;
    }

    private PaniGramModels.Chat chatForPeer(TLRPC.InputPeer peer) {
        if (peer == null) return null;
        if (peer instanceof TLRPC.TL_inputPeerSelf) return null;
        if (peer.chat_id != 0) {
            String id = chatPublicIds.get(peer.chat_id);
            for (PaniGramModels.Chat chat : chats) {
                if (chat.publicId.equals(id)) return chat;
            }
            return null;
        }
        return chatByPeerAndId(peer.user_id);
    }

    private void handleGetHistory(TLRPC.TL_messages_getHistory req, RequestDelegate d, RequestDelegateTimestamp dt) {
        PaniGramModels.Chat chat = chatForPeer(req.peer);
        if (chat == null) {
            reply(d, dt, new TLRPC.TL_messages_messages());
            return;
        }
        loadHistoryFull(chat.publicId, () -> {
            ArrayList<PaniGramModels.Message> asc = new ArrayList<>(historyOf(chat.publicId));
            ArrayList<PaniGramModels.Message> desc = new ArrayList<>(asc);
            Collections.reverse(desc);
            int pos = 0;
            if (req.offset_id > 0) {
                while (pos < desc.size() && (int) desc.get(pos).serverId >= req.offset_id) pos++;
            }
            int start = Math.max(0, Math.min(desc.size(), pos + req.add_offset));
            int limit = req.limit <= 0 ? 20 : req.limit;
            TLRPC.TL_messages_messages result = new TLRPC.TL_messages_messages();
            HashMap<Long, TLRPC.User> userMap = new HashMap<>();
            userMap.put(getSelfId(), buildSelfUser());
            for (PaniGramModels.Member m : chat.members) userMap.put(idFor(m.publicId), buildUser(m));
            for (int i = start; i < desc.size() && result.messages.size() < limit; i++) {
                PaniGramModels.Message m = desc.get(i);
                int id = (int) m.serverId;
                if (req.max_id > 0 && id >= req.max_id) continue;
                if (req.min_id > 0 && id <= req.min_id) continue;
                result.messages.add(buildMessage(chat, m));
            }
            if (isGroup(chat)) result.chats.add(buildChat(chat));
            result.users.addAll(userMap.values());
            reply(d, dt, result);
        });
    }

    private void handleReadHistory(TLRPC.TL_messages_readHistory req, RequestDelegate d, RequestDelegateTimestamp dt, int account) {
        PaniGramModels.Chat chat = chatForPeer(req.peer);
        if (chat != null) setReadMax(chat.publicId, Math.max(readMax(chat.publicId), req.max_id));
        TLRPC.TL_messages_affectedMessages affected = new TLRPC.TL_messages_affectedMessages();
        affected.pts = Math.max(MessagesStorage.getInstance(account).getLastPtsValue(), 1);
        affected.pts_count = 0;
        reply(d, dt, affected);
    }

    private void handleSendMessage(TLRPC.TL_messages_sendMessage req, RequestDelegate d, RequestDelegateTimestamp dt, int account) {
        PaniGramModels.Chat chat = chatForPeer(req.peer);
        if (chat == null) {
            fail(d, dt, 400, "PEER_ID_INVALID");
            return;
        }
        final String text = req.message == null ? "" : req.message;
        PaniGramRepository.getInstance().sendMessage(context(), chat.publicId, text, new PaniGramRepository.Result<JSONObject>() {
            @Override
            public void onSuccess(JSONObject value) {
                // Re-read the chat to learn the server id/time of the new message.
                loadHistoryFull(chat.publicId, () -> {
                    ArrayList<PaniGramModels.Message> list = historyOf(chat.publicId);
                    if (list.isEmpty()) {
                        fail(d, dt, 500, "PANIGRAM_SEND_FAILED");
                        return;
                    }
                    PaniGramModels.Message last = list.get(list.size() - 1);
                    org.telegram.tgnet.tl.TL_update.TL_updateMessageID updateId = new org.telegram.tgnet.tl.TL_update.TL_updateMessageID();
                    updateId.id = (int) last.serverId;
                    updateId.random_id = req.random_id;
                    org.telegram.tgnet.tl.TL_update.TL_updateNewMessage updateNew = new org.telegram.tgnet.tl.TL_update.TL_updateNewMessage();
                    updateNew.message = buildMessage(chat, last);
                    updateNew.message.unread = false;
                    updateNew.pts = nextPts(account);
                    updateNew.pts_count = 1;
                    TLRPC.TL_updates updates = new TLRPC.TL_updates();
                    updates.updates.add(updateId);
                    updates.updates.add(updateNew);
                    updates.date = (int) (System.currentTimeMillis() / 1000);
                    updates.seq = 0;
                    updates.users.add(buildSelfUser());
                    if (isGroup(chat)) updates.chats.add(buildChat(chat));
                    reply(d, dt, updates);
                });
            }

            @Override
            public void onError(int statusCode, String message) {
                fail(d, dt, statusCode == 401 ? 401 : 400, "PANIGRAM_SEND_FAILED");
            }
        });
    }

    private int nextPts(int account) {
        return MessagesStorage.getInstance(account).getLastPtsValue() + 1;
    }

    // ---- live updates -----------------------------------------------------------------------

    private volatile boolean polling;

    /** Starts a light poll loop that turns new PaniGram messages into regular Telegram updates. */
    public void startPolling(final int account) {
        if (polling) return;
        polling = true;
        AndroidUtilities.runOnUIThread(new Runnable() {
            @Override
            public void run() {
                if (!polling) return;
                if (!PaniGramSession.isLoggedIn(context()) || !UserConfig.getInstance(account).isClientActivated()) {
                    AndroidUtilities.runOnUIThread(this, 4000);
                    return;
                }
                pollOnce(account, () -> AndroidUtilities.runOnUIThread(this, 4000));
            }
        }, 4000);
    }

    public void stopPolling() {
        polling = false;
    }

    private void pollOnce(final int account, final Done next) {
        PaniGramRepository.getInstance().loadChats(context(), new PaniGramRepository.Result<List<PaniGramModels.Chat>>() {
            @Override
            public void onSuccess(List<PaniGramModels.Chat> value) {
                chats = value;
                pollChat(account, new ArrayList<>(value), 0, new ArrayList<>(), next);
            }

            @Override
            public void onError(int statusCode, String message) {
                next.run();
            }
        });
    }

    private void pollChat(int account, List<PaniGramModels.Chat> list, int index, ArrayList<TLRPC.Update> acc, Done next) {
        if (index >= list.size()) {
            if (!acc.isEmpty()) {
                final TLRPC.TL_updates updates = new TLRPC.TL_updates();
                updates.updates.addAll(acc);
                updates.date = (int) (System.currentTimeMillis() / 1000);
                updates.seq = 0;
                updates.users.add(buildSelfUser());
                for (PaniGramModels.Chat chat : list) {
                    for (PaniGramModels.Member m : chat.members) updates.users.add(buildUser(m));
                    if (isGroup(chat)) updates.chats.add(buildChat(chat));
                }
                Utilities.stageQueue.postRunnable(() ->
                        MessagesController.getInstance(account).processUpdates(updates, false));
            }
            next.run();
            return;
        }
        final PaniGramModels.Chat chat = list.get(index);
        final ArrayList<PaniGramModels.Message> cache = historyOf(chat.publicId);
        final boolean known = historyLoaded.containsKey(chat.publicId);
        final long after = cache.isEmpty() ? 0L : cache.get(cache.size() - 1).serverId;
        if (!known) {
            // The first full load happens lazily through getDialogs/getHistory.
            pollChat(account, list, index + 1, acc, next);
            return;
        }
        PaniGramRepository.getInstance().loadMessages(context(), chat.publicId, after, new PaniGramRepository.Result<List<PaniGramModels.Message>>() {
            @Override
            public void onSuccess(List<PaniGramModels.Message> value) {
                int pts = MessagesStorage.getInstance(account).getLastPtsValue() + acc.size();
                for (PaniGramModels.Message m : value) {
                    if (!cache.isEmpty() && m.serverId <= cache.get(cache.size() - 1).serverId) continue;
                    cache.add(m);
                    boolean out = selfPublicId.equals(m.senderId) || (selfUsername.length() > 0 && selfUsername.equalsIgnoreCase(m.senderUsername));
                    if (out) continue; // our own sends were already delivered by sendMessage
                    org.telegram.tgnet.tl.TL_update.TL_updateNewMessage update = new org.telegram.tgnet.tl.TL_update.TL_updateNewMessage();
                    update.message = buildMessage(chat, m);
                    update.pts = ++pts;
                    update.pts_count = 1;
                    acc.add(update);
                }
                pollChat(account, list, index + 1, acc, next);
            }

            @Override
            public void onError(int statusCode, String message) {
                pollChat(account, list, index + 1, acc, next);
            }
        });
    }
}
