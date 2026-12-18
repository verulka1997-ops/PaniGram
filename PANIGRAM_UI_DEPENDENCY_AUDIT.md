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

## Focused UI migration: upstream visual parity first

The requested next milestone is visual parity with the current official Telegram Android source already used as this repository's upstream baseline (commit `4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7`, app version `13.4.6`). The upstream screens are present in this checkout; the missing work is adapting their presentation and interactions to PaniGram-owned models.

### Verified native-screen coupling

- `DialogsActivity(Bundle)` calls `loadDialogs(getAccountInstance())`, loads stories and pinned dialogs through `MessagesController`, and filters dialogs using Telegram account state.
- `ChatActivity(Bundle)` initializes from Telegram peer identifiers and uses `MessagesController`, `MessageObject`, `SendMessagesHelper`, media controllers and Telegram account services for conversation state and sending.
- `ProfileActivity(Bundle)` resolves Telegram user/chat IDs and uses `MessagesController`, `TLRPC`, image/media controllers and account services for profile actions.
- `SettingsActivity` is the upstream settings screen, but its account/profile actions are likewise tied to Telegram account state.
- `PaniGramNavigationActivity` currently opens `PaniGramDialogsFragment` after PaniGram authentication.
- `PaniGramBaseFragment.getAccountInstance()` deliberately throws, so launching an upstream screen directly would fail as soon as it touches account state. Removing this guard or supplying a fabricated Telegram account is not an acceptable shortcut.

### Implementation boundary

Keep the original upstream screens and their Telegram account pipeline out of PaniGram's runtime. Port the visual composition and interaction behavior into PaniGram-owned screens, using upstream source as the exact reference and reusing only components that are safe without Telegram account state.

All data passed to PaniGram views must remain typed `PaniGramModels` data and all actions must terminate at `PaniGramRepository`. No fake `TLRPC` users, dialogs or messages; no `UserConfig` account; no MTProto fallback.

### UI-first migration order

1. **Global shell and theme:** match upstream status/navigation bars, action bars, typography, theme keys, spacing, icon assets, edge-to-edge insets, touch feedback and fragment transitions.
2. **Dialogs screen:** port upstream list geometry, folder strip, search field, avatar/name/preview/time/unread/pinned row appearance, separators, empty states, drawer, floating action button, swipe gestures and animations. Keep the PaniGram dialog adapter as the data boundary.
3. **Conversation screen:** port upstream header, date separators, incoming/outgoing bubble geometry, message metadata, composer panel, attachment affordances, scroll physics, contextual menus, selection and reply affordances. Bind each rendered row to PaniGram message models.
4. **Profile and settings:** port upstream profile header/avatar layout, information rows, media tabs and settings cell hierarchy; keep profile edits and preferences PaniGram-backed.
5. **Parity validation:** compare screen captures at matching viewport sizes and theme modes; check scrolling, keyboard/insets, transitions, dialogs, long-press and navigation. Compile and run on device before claiming parity.

The milestone is **visual and interaction parity**, not a Telegram account client. A screen is not complete merely because it resembles Telegram: every visible action must either work through PaniGram services or be clearly unavailable until its PaniGram endpoint exists.
