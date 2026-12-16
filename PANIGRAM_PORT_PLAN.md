# PaniGram port on the current Telegram Android UI base

This branch is the clean integration base for PaniGram's independent backend and the current upstream Android UI source.

## Non-negotiable architecture

- PaniGram registration and login remain the only account entry point.
- PaniGram user identity, sessions, chats, messages, profiles, gifts and PaniStars are stored and served by the PaniGram backend.
- Telegram MTProto authentication, Telegram user sessions and Telegram account data must not be used for PaniGram accounts.
- Telegram UI code is reused under its GPL-2.0-or-later license. PaniGram branding and app identity remain separate.

## Port sequence

1. Keep the PaniGram authentication gate and persist its bearer session independently of Telegram's account storage.
2. Replace the Telegram account bootstrap and data-controller dependencies with PaniGram session state.
3. Adapt the upstream chat list, conversation view, profile, contacts, settings and attachment flows to PaniGram API models.
4. Port groups, media uploads, push notifications, gifts and the owner tools against the PaniGram backend.
5. Build and test each integration milestone before publishing an APK.

## Current milestone

PaniGramSession provides app-private storage for the PaniGram bearer token, public ID and username. PaniGramApiClient provides an asynchronous HTTP boundary for registration, login, session validation, logout, profiles, direct/group chat creation, chat listing, message retrieval and sending. PaniGramModels adds typed, Telegram-independent representations for server profiles, chats, members and messages so later UI adapters do not confuse PaniGram public IDs with Telegram numeric IDs. PaniGramRepository now composes the API client, session storage and typed models into an application-facing boundary for register/login, profile and chat loading, direct/group creation, message pagination/sending and logout. It persists a session only after validating the token and public user identity returned by the server. These layers do not use Telegram ConnectionsManager, MTProto or Telegram account state. The Group creation filters duplicate usernames and excludes the authenticated owner because the backend inserts that owner membership itself. JVM unit tests now cover canonical profile, chat/member and message/attachment JSON parsing. UI/network integration is not complete yet; do not treat this branch as a testable APK until the Telegram account flow has been removed from the launch path and the PaniGram-backed screens compile and pass runtime checks.

## Upstream baseline

Based on TelegramMessenger/Telegram-Android commit 4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7 (December 8, 2026).


## Independent authentication UI milestone

- Added `PaniGramAuthActivity`, a standalone login/registration Activity backed only by `PaniGramRepository`.
- Login and registration validate username/password constraints before network requests.
- Registration accepts a profile display name; successful auth returns the PaniGram public ID via Activity result.
- Existing bearer sessions are validated against `GET /v1/me` and reused when valid. A 401 clears the expired local session through the repository; network errors leave the session intact.
- The Activity is registered as non-exported in the manifest.
- It does **not** route into `LaunchActivity`, create a Telegram account, or fabricate Telegram user state. The launcher aliases now target `PaniGramHomeActivity`, which opens this auth screen when no valid PaniGram session exists.
- The new Activity has not yet been compiled or run on a device.


## PaniGram-native messaging UI milestone

- Added `PaniGramHomeActivity`: loads the authenticated user's PaniGram chat list, displays direct/group conversations, supports creating a direct chat by username, creating a group from usernames, manual refresh, and server logout.
- Added `PaniGramChatActivity`: loads messages from the PaniGram API, sends text messages, and requests incremental updates using the last server message ID.
- Added `PaniGramProfileActivity`: displays the authenticated PaniGram profile, allows copying the public PaniGram ID, and edits the profile bio through the PaniGram API.
- Added PaniStars wallet/catalog/inventory API calls and `PaniGramWalletActivity`: shows balance, recent ledger entries, catalog items and owned gifts; supports deterministic purchases, collectible transfers by PaniGram ID, and server-validated upgrades.
- Both screens use the upstream Telegram `ActionBar` and theme color primitives while keeping PaniGram IDs/models separate from `TLRPC`, `MessagesController`, and MTProto.
- Registered the home, chat, profile, wallet and auth activities as non-exported.
- Returning from a conversation refreshes the chat list.
- The conversation view preserves the reader's scroll position during incremental polling and now removes its empty-state placeholder when the first polled message arrives.
- The chat composer remains usable during background polling; it is disabled only while an outgoing message is being submitted.
- The chat list now preserves its vertical reading position when periodic refresh rebuilds the rows.
- Background message polling no longer disables the composer; only the refresh control is disabled during a load, while the composer is disabled only during an outgoing send.
- Local logout clears the device's stored PaniGram token even when the network is unavailable; server-side revocation is attempted first and may be deferred until token expiry if offline.
- The home screen now tells the user when local logout succeeded but the server could not confirm remote session revocation.
- Attachments are currently display metadata only; upload/download UI and storage are not implemented. Push notifications are not implemented.
- The launcher now enters the PaniGram-native host instead of Telegram's account bootstrap. These activities still require successful compilation and device runtime testing.


## Current integration limits and validation

- App label resources now identify the application as PaniGram.
- Profile biography updates use POST rather than PATCH because Android's standard `HttpURLConnection` does not reliably support PATCH; the Worker accepts both methods for compatibility.
- Added a CI workflow to compile the Android library and run PaniGram model tests. A successful CI run is still required before treating these Java changes as build-verified.
- The PaniGram home/chat/profile/wallet activities are registered and the launcher aliases target `PaniGramHomeActivity`. The Telegram account bootstrap is no longer the app's launcher entry point; remaining work is to compile, test and continue porting upstream Telegram UI components without creating fake Telegram account state.
- Text chat works at the API/repository/UI layer in source, but has not yet been device-tested. File upload/storage, push notifications, read receipts, and an admin interface remain unfinished.
- Gift purchase/transfer/upgrade actions call the independent PaniGram backend. The visible catalog depends on records imported into the backend and is intentionally empty until real catalog data is added.


## Latest conversation UI pass

- Added local message timestamps and a long-press copy action to PaniGram message rows. The outgoing checkmark is currently a visual placeholder and does not claim server delivery/read receipt state.
- Moved manual message refresh into the conversation ActionBar overflow menu.
- Reworked the message composer into a rounded Telegram-style input surface with a compact send control.
- Added a separate GitHub Actions workflow to build the current universal debug APK and publish it as a downloadable workflow artifact. The APK build is intentionally tied to the exact commit that triggered it; later source commits are built by later workflow runs.
- The debug APK is a test build, not a release-signed production build. It still needs installation and runtime testing on an Android device.
- CI checkout now initializes recursive Git submodules, including the native libraries required by the Telegram CMake build. The previous APK attempt failed before compilation because these native submodules were missing; the corrected run is in progress.

## App entry point

- The default and alternate launcher icon aliases now target `PaniGramHomeActivity`, so the app entry point no longer opens Telegram's phone-login flow. The independent PaniGram auth screen is launched by the PaniGram home host when no valid PaniGram session exists.


## Telegram interface parity target (current work)

The product target is a full Telegram-Android-style interface, not merely a dark theme or a similar chat list. The upstream Telegram source is the visual and interaction reference, while all identity, chat, message, profile, wallet and gift data must remain owned by PaniGram.

Recent source changes:
- The home dialog list uses Telegram's `RecyclerListView` with a PaniGram-only adapter and PaniGram models.
- Dialog rows now display the latest message/activity time using Telegram's chat-date theme color, with reserved space so the time does not overlap the title or preview.
- The conversation timeline now uses `RecyclerListView` and a PaniGram-only message adapter; it keeps server cursor polling, incremental appends, bottom-follow behavior and a usable composer during background refresh.
- The profile now uses Telegram's `AvatarDrawable` and `TextCell` primitives for its identity header and settings rows, with a scrollable content area for smaller screens.
- Home actions (new chat, group, profile, PaniStars, refresh and logout) are available through the upstream `ActionBar` overflow submenu and the new navigation drawer.
- Added a PaniGram navigation drawer with animated open/close, dimmed outside-tap dismissal, Android Back dismissal, and left-edge/right-to-left swipe gestures. Drawer destinations call the existing PaniGram-backed screens/actions; they do not create Telegram account objects.
- Added local chat search over conversation titles and last-message previews, with a clear no-results state; filtering runs on the already-loaded PaniGram chat list.
- Message bubbles use Telegram theme color keys and a RecyclerListView-backed PaniGram-only adapter; they are still a native port, not Telegram's coupled `ChatMessageCell`.
- The Android compile workflow no longer serializes every run behind a stale concurrency group; each push can validate independently.

Important architectural boundary:
- Telegram's `DialogsActivity`, `ChatActivity`, `DialogCell`, `ChatMessageCell` and `ChatActivityEnterView` are coupled to `BaseFragment`, Telegram account state, `TLRPC`, `MessagesController`, `MessagesStorage` and/or MTProto.
- Instantiating those screens with fabricated Telegram users, dialogs or messages would violate the independent-account design and is not an acceptable shortcut.
- Therefore, exact parity requires a deliberate PaniGram-native port of the remaining view/layout/gesture/animation behavior, replacing Telegram data/controller dependencies with PaniGram repositories. Reusing an upstream visual primitive is not equivalent to completing that port.

Parity is not complete yet. Remaining major work includes the Telegram-style main navigation/drawer and dialogs row behavior, full conversation header and composer/attachment affordances, message bubble layouts and interactions, profile/settings navigation, group creation/details, media viewing/upload, notifications, and runtime verification on Android. Do not mark the app as full Telegram-interface parity or start the final APK build until these are implemented and tested.
