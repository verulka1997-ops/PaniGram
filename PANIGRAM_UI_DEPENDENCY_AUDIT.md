# PaniGram upstream UI integration audit

## Current launch and account boundary

- Launcher aliases in `TMessagesProj/src/main/AndroidManifest.xml` target `PaniGramNavigationActivity`.
- `PaniGramNavigationActivity` creates Telegram's native `INavigationLayout` container and opens `PaniGramDialogsFragment`.
- The dialogs fragment starts `PaniGramAuthActivity` when no PaniGram session exists. Successful authentication returns to the PaniGram fragment stack.
- PaniGram identity and bearer-session state are stored by `PaniGramSession`; requests are made through `PaniGramApiClient` and `PaniGramRepository`.
- PaniGram screens use `PaniGramBaseFragment`, which is isolated from Telegram account state. They must not create fake `TLRPC` users, dialogs, or messages.
- The application label is already `PaniGram`. Telegram's standard app name and logo must not be used as PaniGram branding.

## What is currently implemented

| Area | Current PaniGram implementation | Remaining gap |
| --- | --- | --- |
| Authentication | Username/password registration and login; saved-session validation; expired-session cleanup | Production hardening, password reset and account recovery |
| Chat list | Native fragment, Telegram `ActionBar` / `RecyclerListView` primitives, search, drawer, refresh, direct/group creation, client-side All/Personal/Groups tabs | Exact upstream row layout, pinned/unread states, swipe gestures and full transition parity |
| Conversation | Native fragment, message list, text composer, polling, cursor updates, copy action, attachment picker | Full upstream bubble parity, reply/edit/forward/reactions, delivery/read state, voice/media flows |
| Profile | PaniGram profile, public ID copy, bio editing, Telegram avatar/theme primitives | Avatar upload, profile details and group-member views |
| Settings | Native PaniGram settings fragment and logout/security entry points | Full settings parity and backend-backed preference storage |
| PaniStars | Balance, ledger, catalog, inventory, purchase, transfer and upgrade UI | Production catalog validation, complete gift lifecycle and owner controls |
| Groups | Direct and group chat creation with username validation and duplicate filtering | Group details, member administration, invite links, roles and moderation |
| Attachments | Android document picker and multipart client request | Worker endpoint, private object storage, authenticated download and server-side limits |
| Notifications | Android notification permissions exist in the upstream project | PaniGram push delivery, device registration and notification routing |

## Why the upstream screens cannot simply be switched on

The original `DialogsActivity`, `ChatActivity`, `DialogCell`, `ChatMessageCell` and `ChatActivityEnterView` are not standalone visual widgets. Their behavior is coupled to Telegram account state, `TLRPC` models, `MessagesController`, `MessagesStorage`, `ConnectionsManager`, notification events and MTProto operations.

Replacing only their adapters or constructing fake Telegram models would make the UI appear connected while sending data through the wrong account stack. That shortcut is explicitly rejected for PaniGram.

The correct path is to port the upstream layout, drawing, gesture and animation behavior into PaniGram-owned views/adapters, keeping all data and actions behind `PaniGramRepository`. Where an upstream component can be safely reused without Telegram account state, reuse it directly.

## Backend blockers

- The Android repository contains no Cloudflare Worker source or deployable R2 binding configuration.
- The Android attachment client calls `POST /v1/chats/{chatId}/attachments`, but the deployed Worker currently has no matching handler.
- Push notifications, read receipts, delivery state, avatar binary upload and administrative APIs still need server implementation.
- File metadata in a message is not proof that the underlying file has been uploaded or can be downloaded securely.

Do not deploy guessed Worker changes or expose public, unauthenticated attachment URLs. The server must authenticate the session, verify chat membership, enforce file limits, store bytes privately and authorize downloads.

## Validation status

- A CI compile/test workflow exists and is configured to compile `:TMessagesProj:compileDebugJavaWithJavac` and run `:TMessagesProj:testDebugUnitTest`.
- The latest validation run must be checked in GitHub Actions; a queued or pending run is not a successful build.
- CI compilation is not equivalent to installation and runtime testing on an Android device.
- The previously shared APK is an older debug test build, not a final release.
- Do not label PaniGram as full Telegram-interface parity or produce a final APK until the port is compiled, tested, and the known backend blockers are resolved or clearly marked as unsupported.
