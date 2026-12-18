# PaniGram backend API contract

This document records the deployed, bundled Worker JavaScript observed in a Cloudflare export on 2026-12-16. It is not the original modular Worker project or its deployment configuration. The route inventory is a snapshot of the deployed implementation, not a promise that every Android UI feature is already available.

## Authentication and sessions

| Method | Route | Authentication |
|---|---|---|
| POST | `/v1/auth/register` | none |
| POST | `/v1/auth/login` | none |
| GET | `/v1/me` | Bearer session |
| POST | `/v1/auth/logout` | Bearer session |
| GET | `/health` | none |
| GET | `/health/db` | none |

Passwords are derived with PBKDF2-HMAC-SHA-256 (100,000 iterations) and per-user salts. Session tokens are stored as SHA-256 hashes and expire after 30 days.

## Profiles

| Method | Route | Authentication | Current behavior |
|---|---|---|---|
| GET | `/v1/profile/me` | Bearer session | Returns user and profile bio/avatar URL |
| POST or PATCH | `/v1/profile/me` | Bearer session | Updates bio (maximum 160 characters) |

The deployed handler does not accept an avatar upload or an avatar URL update. The Android profile screen must not imply that avatar editing is complete.

## Chats and messages

| Method | Route | Authentication | Current behavior |
|---|---|---|---|
| GET | `/v1/chats` | Bearer session | Lists chats and member summaries |
| POST | `/v1/chats/direct` | Bearer session | Creates or returns a direct chat by username |
| POST | `/v1/chats/group` | Bearer session | Creates a group with a title and usernames |
| GET | `/v1/chats/{chatId}/messages?after={id}` | Bearer session | Returns up to 100 newer messages |
| POST | `/v1/chats/{chatId}/messages` | Bearer session | Sends a text message (up to 4,000 characters) |

The message cursor is the numeric database message ID. Public chat IDs are opaque strings and must be URL-encoded/validated by the Android client.

## PaniStars and gifts

| Method | Route | Authentication |
|---|---|---|
| GET | `/v1/wallet` | Bearer session |
| GET | `/v1/gifts/catalog` | none |
| GET | `/v1/gifts/recipes` | none |
| GET | `/v1/gifts/inventory` | Bearer session |
| POST | `/v1/gifts/purchase` | Bearer session |
| POST | `/v1/gifts/transfer` | Bearer session |
| POST | `/v1/gifts/upgrade` | Bearer session |
| POST | `/v1/gifts/craft` | Bearer session |

## Known client/server gaps

These are confirmed by comparing the Android API client with the exported Worker handler:

1. **Attachments:** Android sends multipart data to `POST /v1/chats/{chatId}/attachments`, but the deployed Worker has no matching route. File sending therefore cannot work end-to-end yet. The database message query already exposes attachment metadata fields, but a storage binding and upload/download handlers are still needed.
2. **Avatars:** the Android profile can display an avatar URL, but the deployed Worker only updates the bio. There is no avatar upload or URL mutation route.
3. **Push notifications:** no push-token registration or notification delivery routes are present in this Worker snapshot.
4. **Realtime delivery:** Android currently refreshes chat lists/messages by polling; no WebSocket or realtime subscription route is present.

## Integration rule

Keep PaniGram IDs and data models separate from Telegram's MTProto/TLRPC identifiers. Do not pass PaniGram IDs into Telegram account, peer, or message controllers. Any native Telegram UI integration must use a dedicated PaniGram data adapter and must not silently fall back to Telegram login or Telegram servers.
