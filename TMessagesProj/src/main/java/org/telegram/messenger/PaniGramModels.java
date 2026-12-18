package org.telegram.messenger;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Typed, Telegram-independent representations of PaniGram server data.
 * UI adapters should consume these models instead of treating PaniGram IDs as Telegram IDs.
 */
public final class PaniGramModels {
    private PaniGramModels() {}

    public static final class Member {
        public final String publicId;
        public final String username;
        public final String displayName;
        public final String avatarUrl;
        public final String role;

        private Member(JSONObject json) {
            publicId = json.optString("id", "");
            username = json.optString("username", "");
            displayName = json.optString("displayName", username);
            avatarUrl = nullable(json, "avatarUrl");
            role = json.optString("role", "member");
        }

        public static Member fromJson(JSONObject json) {
            return new Member(json == null ? new JSONObject() : json);
        }
    }

    public static final class Chat {
        public final String publicId;
        public final String type;
        public final String title;
        public final String lastMessage;
        public final long updatedAt;
        public final long lastMessageAt;
        public final int unreadCount;
        public final boolean pinned;
        public final boolean muted;
        public final List<Member> members;

        private Chat(JSONObject json) {
            publicId = json.optString("id", "");
            type = json.optString("type", "direct");
            title = nullable(json, "title");
            lastMessage = nullable(json, "lastMessage");
            updatedAt = json.optLong("updatedAt", 0L);
            lastMessageAt = json.optLong("lastMessageAt", 0L);
            unreadCount = Math.max(0, json.optInt("unreadCount", 0));
            pinned = json.optBoolean("pinned", false);
            muted = json.optBoolean("muted", false);
            JSONArray array = json.optJSONArray("members");
            ArrayList<Member> parsed = new ArrayList<>();
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.optJSONObject(i);
                    if (item != null) parsed.add(Member.fromJson(item));
                }
            }
            members = Collections.unmodifiableList(parsed);
        }

        public static Chat fromJson(JSONObject json) {
            return new Chat(json == null ? new JSONObject() : json);
        }

        public static List<Chat> listFromResponse(JSONObject response) {
            JSONArray array = response == null ? null : response.optJSONArray("chats");
            if (array == null) return Collections.emptyList();
            ArrayList<Chat> parsed = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) parsed.add(fromJson(item));
            }
            return Collections.unmodifiableList(parsed);
        }
    }

    public static final class Message {
        public final long serverId;
        public final String publicId;
        public final String body;
        public final String attachmentUrl;
        public final String attachmentName;
        public final String attachmentMime;
        public final long createdAt;
        public final String senderId;
        public final String senderUsername;
        public final String senderName;

        private Message(JSONObject json) {
            serverId = json.optLong("id", 0L);
            publicId = json.optString("publicId", "");
            body = json.optString("body", "");
            attachmentUrl = nullable(json, "attachmentUrl");
            attachmentName = nullable(json, "attachmentName");
            attachmentMime = nullable(json, "attachmentMime");
            createdAt = json.optLong("createdAt", 0L);
            senderId = json.optString("senderId", "");
            senderUsername = json.optString("senderUsername", "");
            senderName = json.optString("senderName", senderUsername);
        }

        public static Message fromJson(JSONObject json) {
            return new Message(json == null ? new JSONObject() : json);
        }

        public static List<Message> listFromResponse(JSONObject response) {
            JSONArray array = response == null ? null : response.optJSONArray("messages");
            if (array == null) return Collections.emptyList();
            ArrayList<Message> parsed = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item != null) parsed.add(fromJson(item));
            }
            return Collections.unmodifiableList(parsed);
        }
    }

    public static final class Profile {
        public final String publicId;
        public final String username;
        public final String displayName;
        public final String avatarUrl;
        public final String bio;
        public final boolean premium;

        private Profile(JSONObject response) {
            JSONObject user = response.optJSONObject("user");
            JSONObject profile = response.optJSONObject("profile");
            if (user == null) user = new JSONObject();
            if (profile == null) profile = new JSONObject();
            // The profile endpoint includes both the internal numeric DB id and
            // the public PaniGram ID. Prefer the public identifier whenever present.
            publicId = user.optString("public_id", user.optString("id", ""));
            username = user.optString("username", "");
            displayName = user.optString("displayName", user.optString("display_name", username));
            String resolvedAvatarUrl = nullable(profile, "avatarUrl");
            if (resolvedAvatarUrl == null) resolvedAvatarUrl = nullable(profile, "avatar_url");
            if (resolvedAvatarUrl == null) resolvedAvatarUrl = nullable(user, "avatarUrl");
            if (resolvedAvatarUrl == null) resolvedAvatarUrl = nullable(user, "avatar_url");
            avatarUrl = resolvedAvatarUrl;
            bio = profile.optString("bio", "");
            premium = user.optBoolean("premium", true);
        }

        public static Profile fromResponse(JSONObject response) {
            return new Profile(response == null ? new JSONObject() : response);
        }
    }

    private static String nullable(JSONObject json, String key) {
        if (!json.has(key) || json.isNull(key)) return null;
        String value = json.optString(key, "");
        return value.isEmpty() ? null : value;
    }
}
