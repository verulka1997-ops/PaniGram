package org.telegram.messenger;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class PaniGramModelsTest {

    @Test
    public void acceptsOnlyWellFormedAttachmentMimeTypes() {
        assertEquals("application/pdf",
                PaniGramApiClient.sanitizeAttachmentMimeType("application/pdf"));
        assertEquals("image/png",
                PaniGramApiClient.sanitizeAttachmentMimeType("image/png"));
        assertEquals("application/octet-stream",
                PaniGramApiClient.sanitizeAttachmentMimeType(null));
        assertEquals("application/octet-stream",
                PaniGramApiClient.sanitizeAttachmentMimeType("text/plain\r\nX-Injected: yes"));
        assertEquals("application/octet-stream",
                PaniGramApiClient.sanitizeAttachmentMimeType("invalid"));
    }

    @Test
    public void sanitizesAttachmentFileNamesForMultipartHeaders() {
        assertEquals("report.pdf",
                PaniGramApiClient.sanitizeAttachmentFileName("report.pdf"));
        assertEquals("bad_rname_n.pdf",
                PaniGramApiClient.sanitizeAttachmentFileName("bad\\rname\\n.pdf"));
        assertEquals("a_b.txt",
                PaniGramApiClient.sanitizeAttachmentFileName("a/b.txt"));
    }

    @Test
    public void preservesUnicodeAttachmentFileNames() {
        assertEquals("отчёт_июнь.pdf",
                PaniGramApiClient.sanitizeAttachmentFileName("отчёт/июнь.pdf"));
    }

    @Test
    public void stripsActualHeaderControlCharactersAndQuotesFromAttachmentNames() {
        assertEquals("bad__name_.pdf",
                PaniGramApiClient.sanitizeAttachmentFileName("bad\r\nname\".pdf"));
        assertEquals("line_break.txt",
                PaniGramApiClient.sanitizeAttachmentFileName("line\nbreak.txt"));
    }

    @Test
    public void usesFallbackForEmptyOrPathLikeAttachmentNames() {
        assertEquals("attachment", PaniGramApiClient.sanitizeAttachmentFileName(null));
        assertEquals("attachment", PaniGramApiClient.sanitizeAttachmentFileName("   "));
        assertEquals("attachment", PaniGramApiClient.sanitizeAttachmentFileName(".."));
    }

    @Test
    public void parsesProfileFromCanonicalAuthResponse() throws Exception {
        JSONObject response = new JSONObject(
                "{\"user\":{\"id\":\"PG123\",\"username\":\"alice\",\"displayName\":\"Alice\",\"avatarUrl\":\"https://cdn.example/a.png\"}}");

        PaniGramModels.Profile profile = PaniGramModels.Profile.fromResponse(response);

        assertEquals("PG123", profile.publicId);
        assertEquals("alice", profile.username);
        assertEquals("Alice", profile.displayName);
        assertEquals("https://cdn.example/a.png", profile.avatarUrl);
        assertEquals("", profile.bio);
    }

    @Test
    public void prefersPublicIdWhenProfileResponseAlsoContainsDatabaseId() throws Exception {
        JSONObject response = new JSONObject(
                "{\"user\":{\"id\":17,\"public_id\":\"PG8X72AB\",\"username\":\"alice\",\"display_name\":\"Alice\"},\"profile\":{\"bio\":\"Hello\"}}");

        PaniGramModels.Profile profile = PaniGramModels.Profile.fromResponse(response);

        assertEquals("PG8X72AB", profile.publicId);
        assertEquals("alice", profile.username);
        assertEquals("Alice", profile.displayName);
        assertEquals("Hello", profile.bio);
    }

    @Test
    public void parsesChatMembersWithoutTelegramNumericIds() throws Exception {
        JSONObject response = new JSONObject(
                "{\"chats\":[{\"id\":\"chat_1\",\"type\":\"group\",\"title\":\"Team\",\"updatedAt\":10,\"lastMessage\":\"Hi\",\"lastMessageAt\":9,\"members\":[{\"id\":\"PG123\",\"username\":\"alice\",\"displayName\":\"Alice\",\"role\":\"owner\"}]}]}");

        List<PaniGramModels.Chat> chats = PaniGramModels.Chat.listFromResponse(response);

        assertEquals(1, chats.size());
        PaniGramModels.Chat chat = chats.get(0);
        assertEquals("chat_1", chat.publicId);
        assertEquals("group", chat.type);
        assertEquals("Team", chat.title);
        assertEquals(1, chat.members.size());
        assertEquals("PG123", chat.members.get(0).publicId);
        assertEquals("owner", chat.members.get(0).role);
    }

    @Test
    public void parsesMessagesAndAttachmentMetadata() throws Exception {
        JSONObject response = new JSONObject(
                "{\"messages\":[{\"id\":42,\"publicId\":\"msg_42\",\"body\":\"Hello\",\"attachmentUrl\":\"https://cdn.example/file\",\"attachmentName\":\"file.pdf\",\"attachmentMime\":\"application/pdf\",\"createdAt\":123,\"senderId\":\"PG123\",\"senderUsername\":\"alice\",\"senderName\":\"Alice\"}]}");

        List<PaniGramModels.Message> messages = PaniGramModels.Message.listFromResponse(response);

        assertEquals(1, messages.size());
        PaniGramModels.Message message = messages.get(0);
        assertEquals(42L, message.serverId);
        assertEquals("msg_42", message.publicId);
        assertEquals("Hello", message.body);
        assertEquals("file.pdf", message.attachmentName);
        assertEquals("PG123", message.senderId);
    }
}
