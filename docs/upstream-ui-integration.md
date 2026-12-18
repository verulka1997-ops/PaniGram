# PaniGram upstream Telegram UI integration

## Current state

The application is based on the upstream Telegram Android source, but the independent PaniGram account flow is not yet a full port of Telegram's screen/navigation stack.

- The enabled launcher aliases now target `org.telegram.ui.PaniGramNavigationActivity`, which hosts Telegram's `ActionBarLayout` and opens `PaniGramDialogsFragment`.
- `PaniGramHomeActivity`, `PaniGramChatActivity`, `PaniGramProfileActivity`, and `PaniGramWalletActivity` are Android `Activity` implementations. They reuse selected Telegram UI primitives (ActionBar, RecyclerListView, theme colors, cells), but they are not Telegram `BaseFragment` screens.
- The upstream `LaunchActivity` remains declared exported and retains Telegram-specific intent filters and account/MTProto startup behavior. It must not be used as the PaniGram account/data bootstrap.
- `PaniGramRepository` and `PaniGramApiClient` form a separate HTTP/data boundary. They do not create TLRPC models or write Telegram account state.

## Required architecture for the full native UI

1. Keep PaniGram authentication and bearer-session validation independent of Telegram `UserConfig`, MTProto, and Telegram account activation.
2. Port PaniGram dialogs, chat, profile, and settings screens onto `PaniGramBaseFragment` and into Telegram's `BaseFragment` navigation model so the upstream ActionBar, transitions, fragment stack, menus, and layout behavior are used naturally.
3. Build PaniGram-specific adapters/models over `PaniGramRepository`. Do not pass PaniGram IDs or messages into Telegram `MessagesController`, `MessagesStorage`, `ConnectionsManager`, or TLRPC APIs.
4. Replace Telegram-specific entry/deep-link routes with explicit PaniGram routes where supported. Do not silently open Telegram account screens for a PaniGram session.
5. Keep notifications and background services tied to PaniGram sessions and APIs; audit upstream services before enabling them.
6. Verify all flows on-device: cold launch, login, dialogs, open chat, back stack, rotation, process recreation, notification tap, and logout.

## Current gaps

- The dialog list and text conversation are now hosted by `PaniGramDialogsFragment` and `PaniGramChatFragment` inside the native `ActionBarLayout` navigation stack. The chat fragment uses the independent PaniGram repository and message models. Profile, wallet, and auth screens are still separate Activities and have not yet been ported.
- `BaseFragment` now has an explicit backend-isolation constructor. `PaniGramBaseFragment` uses it to avoid reading `UserConfig.selectedAccount`, generating IDs through Telegram's `ConnectionsManager`, or invoking Telegram request/storage cancellation during fragment destruction. It also throws if a PaniGram screen attempts to obtain `AccountInstance`. This is the first safe migration seam; existing PaniGram Activities have not yet been ported to it.
- The upstream Telegram launcher/deep-link activity still exists and needs an explicit route audit.
- File attachment upload is called by Android but is not implemented by the deployed Worker.
- Profile editing currently saves only biography; avatar upload/preview and other account settings are not complete.

## Acceptance criteria

Do not call the integration complete until the PaniGram account can navigate the native Telegram-style screen stack end-to-end while every account, dialog, message, profile, and notification request uses the independent PaniGram backend. A successful APK build alone is not evidence that these requirements are met.


## Latest native-screen migration

- `PaniGramDialogsFragment`, `PaniGramChatFragment`, `PaniGramProfileFragment`, and `PaniGramWalletFragment` now share the upstream `ActionBarLayout` fragment stack.
- The dialogs overflow menu exposes profile and PaniStars/gifts. The wallet fragment reads balance, transaction history, gift catalog, and inventory from the independent PaniGram API, and supports catalog purchases.
- The older profile and wallet Activities remain in the tree as legacy entry points; the native navigation flow no longer needs to open them.
- Remaining work includes native settings, group creation and management, attachment upload/download backend, richer avatar/profile editing, notification/deep-link routing, and full UI parity checks.
- No successful compile or device runtime verification is claimed until the GitHub Actions compile job and APK smoke test complete.


## Account, chats, groups and settings migration

- The dialogs overflow menu now provides profile, PaniStars/gifts, settings, direct-chat creation, and group creation.
- Direct chats are created through the independent `PaniGramRepository.createDirectChat` API; groups use `createGroupChat` with deduplicated usernames and the server assigning the current account as owner.
- `PaniGramSettingsFragment` provides native navigation to profile and wallet, app information, and local sign-out. Local session data is cleared even when remote token revocation cannot be confirmed.
- The current chat fragment sends text and polls while open. Attachment upload is not enabled in the fragment because the recovered production Worker bundle does not implement the client attachment endpoint. The old Activity has a client upload call, but that does not make the server route available.
- Push notifications, group member administration, avatar binary upload, and background delivery still require server-side implementation and/or provider configuration. These must not be represented as complete.
- The current screens use Telegram's native fragment navigation, ActionBar and RecyclerListView components, but several screen layouts are still PaniGram-specific rather than pixel-identical upstream Telegram screens. A complete visual parity pass and device QA remain required.


## Additional native-flow work (2026-12-17)

- The dialogs menu now routes to PaniGram settings and provides creation dialogs for direct conversations and groups through the independent repository API.
- Settings now includes profile/wallet navigation, app information, and a sign-out flow that clears the local PaniGram session.
- The native chat composer now has an Android document picker and invokes the existing authenticated attachment-upload client. The recovered production Worker does not yet expose the corresponding `POST /v1/chats/:id/attachments` route, so the UI reports the server's 404 rather than claiming the file was delivered.
- The native wallet screen now supports catalog purchases, collectible transfers, and gift upgrades. It also retains a partial-data warning when one of the parallel wallet/catalog/inventory requests fails.
- Compile check for the current Java changes is tracked by GitHub Actions run 49910942706. It is still queued; no successful compile is asserted at this point.


## Launcher integration follow-up (2026-12-17)

- The default and alternate launcher icon aliases now target `PaniGramNavigationActivity`, keeping all icon variants on the same independent-account entry flow.
- The fragment-backed dialogs screen now includes a Telegram-style left navigation drawer with profile, chats, new chat, new group, PaniStars and settings destinations.
- Dialogs refresh from the PaniGram API while the screen is active; chat messages continue incremental polling while the conversation is active. Both polling loops stop when their fragments are paused or destroyed.
- The attachment picker is wired into the conversation composer, but the deployed Worker still has no upload route and no R2 binding. File transfer remains blocked on provisioning private object storage and deploying the authenticated server route.
- The compile workflow now keeps only the newest branch run, cancelling stale queued runs so the latest commit can receive a result. The latest Java changes still require a successful CI compile and Android device testing.
