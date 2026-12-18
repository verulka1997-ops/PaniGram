# PaniGram attachment API contract

The Android client now exposes a document picker and sends a multipart request to:

`POST /v1/chats/{chatId}/attachments`

Authentication:
- `Authorization: Bearer <session token>`
- `Content-Type: multipart/form-data`
- One required part named `file`.

Client-side upload limit: 20 MiB. This is only a usability guard; the server must enforce its own limit.

## Required server behavior

1. Authenticate the bearer token and resolve the account.
2. Validate the chat ID and confirm that the authenticated account is a member of that chat.
3. Enforce file size, allowed MIME types, safe filename handling, and upload rate limits.
4. Store the bytes in private object storage (for example Cloudflare R2), not in D1.
5. Persist a chat message containing attachment metadata and a storage key. Do not trust a client-supplied URL.
6. Return the created message in the normal PaniGram message schema, including `id`, `publicId`, `body`, `attachmentName`, `attachmentMime`, `attachmentUrl`, `createdAt`, `senderId`, `senderUsername`, and `senderName`.
7. Provide an authenticated download route that repeats the chat-membership check before streaming or redirecting to a short-lived signed object URL.

## Important status

The Android-side picker and multipart transport are implemented. The Cloudflare Worker source and R2 binding are not present in this Android repository, and the server route/storage binding have not yet been deployed. Until that server work is completed, upload requests will fail rather than silently pretending a file was sent.

The server should also add cleanup for abandoned uploads and a retention policy before public release.
