# PaniGram upstream UI dependency audit

This audit distinguishes upstream Telegram screens from the PaniGram-native screens currently connected to the independent backend.

## Launch path: current state

- Launcher aliases in `AndroidManifest.xml` target `PaniGramHomeActivity`, not `LaunchActivity`.
- `PaniGramHomeActivity` checks the app-private PaniGram session and opens `PaniGramAuthActivity` when no session exists.
- Successful PaniGram authentication returns to the PaniGram home host, which loads chats through `PaniGramRepository`.
- This avoids routing a PaniGram login into Telegram's phone-login flow or fabricating a Telegram user/session.
- The upstream `LaunchActivity`, `MainTabsActivity` and their Telegram account bootstrap remain in the source tree; they have not been ported to PaniGram and are not the PaniGram launcher destination.

## Primary upstream screen coupling

| Screen | Important upstream dependencies found | Consequence |
| --- | --- | --- |
| `MainTabsActivity` | `MessagesController`, `MessagesStorage`, `UserConfig`, Telegram dialog filters, unread counts, Telegram notifications | Home tabs are not a standalone view over an arbitrary PaniGram chat list. |
| `DialogsActivity` | `MessagesController`, `MessagesStorage`, `ConnectionsManager`, `TLRPC.Dialog`, `TLRPC.Chat`, Telegram notification events, pinned dialogs and filters | Replacing only the list adapter is insufficient; list state, actions, search and unread state all expect Telegram data. |
| `ChatActivity` | `TLRPC.User/Chat/Message`, `MessagesController`, `MessagesStorage`, `ConnectionsManager`, typing/read/send events and Telegram media objects | PaniGram conversations need a dedicated data adapter for loading, pagination, sending, delivery state, media and identity. |
| `ProfileActivity` | `TLRPC.User/Chat`, `MessagesController`, `MessagesStorage`, `ConnectionsManager`, Telegram profile/media APIs | The profile screen must use PaniGram profile and group-member models, not fabricated Telegram objects. |

## PaniGram-native screens currently present

- `PaniGramAuthActivity`: independent username/password registration and login.
- `PaniGramHomeActivity`: PaniGram chat list, direct/group creation, profile/wallet entry points and logout.
- `PaniGramChatActivity`: text conversation view, incremental polling, send action and scroll-position preservation.
- `PaniGramProfileActivity`: PaniGram profile and biography editing.
- `PaniGramWalletActivity`: PaniStars balance, gift catalog/inventory and supported gift actions.

These screens use the upstream ActionBar/theme primitives in places, but are not yet a full port of the original Telegram layouts, animations, navigation and interaction patterns. The chat list and message bubbles remain custom-built views.

## Safe integration boundary

- `PaniGramSession`: app-private bearer-session storage.
- `PaniGramApiClient`: HTTP-only backend client.
- `PaniGramModels`: typed server models.
- `PaniGramRepository`: application-facing operations that preserve PaniGram IDs and never create TLRPC identities.
- `PaniGramModelsTest`: JVM tests for profile, chat/member and message parsing.

## Remaining integration work

- Port upstream chat-list visual components and interaction patterns onto PaniGram models without relying on Telegram controllers or TLRPC identities.
- Port upstream conversation UI behaviors and layout while retaining PaniGram message identity and backend operations.
- Adapt contacts, group member lists, profile details and settings to PaniGram data.
- Implement secure media upload/download and attachment UI; attachment metadata alone is not file transfer.
- Implement push notifications, delivery/read state and owner/admin tools.
- Compile and run on real Android devices; CI compile/test checks are not device runtime verification.

No APK should be presented as complete until the port is implemented, compiled, and runtime-tested.


## Launcher fragment integration update

The active default launcher now targets `PaniGramNavigationActivity`, whose native navigation stack opens `PaniGramDialogsFragment`. That fragment contains the PaniGram chat list, search, overflow actions, a left navigation drawer, and links to the native profile, wallet and settings fragments. It refreshes the chat list periodically only while resumed. `PaniGramChatFragment` uses the independent PaniGram message API, a native message list, text composer, file picker control, and active-screen incremental polling. These are native PaniGram-backed ports using upstream ActionBar, RecyclerListView, theme, avatar and cell primitives; exact full Telegram parity is still incomplete.
