# PaniGram upstream UI dependency audit

This audit records the first concrete dependency pass over the upstream UI. It is intentionally conservative: the presence of a screen in the source tree does not mean it is already backed by PaniGram.

## Launch path

- `LaunchActivity.onCreate` selects `UserConfig.selectedAccount`, tests `UserConfig.isClientActivated()`, and chooses the Telegram phone-login fragment or `MainTabsActivity`.
- Later launch setup calls `checkCurrentAccount()`, reads `ConnectionsManager.getConnectionState()`, and registers Telegram `NotificationCenter` observers.
- Therefore, changing only the launcher label or showing a PaniGram login form would not make the application independent. A successful PaniGram login would still fall into Telegram's account lifecycle.

## Primary screen coupling

| Screen | Important upstream dependencies found | Consequence |
| --- | --- | --- |
| `MainTabsActivity` | `MessagesController`, `MessagesStorage`, `UserConfig`, Telegram dialog filters, unread counts, Telegram notifications | The home tabs are not a standalone view over an arbitrary chat list. |
| `DialogsActivity` | `MessagesController`, `MessagesStorage`, `ConnectionsManager`, `TLRPC.Dialog`, `TLRPC.Chat`, Telegram notification events, pinned dialogs and filters | Replacing only the list adapter is insufficient; list state, actions, search and unread state all expect Telegram data. |
| `ChatActivity` | `TLRPC.User/Chat/Message`, `MessagesController`, `MessagesStorage`, `ConnectionsManager`, typing/read/send events and Telegram media objects | A PaniGram conversation needs a dedicated data adapter for loading, pagination, sending, delivery state, media and identity. |
| `ProfileActivity` | `TLRPC.User/Chat`, `MessagesController`, `MessagesStorage`, `ConnectionsManager`, Telegram profile/media APIs | The profile screen must be adapted to PaniGram profile and group-member models, not populated with fabricated Telegram objects. |

## Safe integration boundary already present

- `PaniGramSession`: app-private bearer-session storage.
- `PaniGramApiClient`: HTTP-only backend client.
- `PaniGramModels`: typed server models.
- `PaniGramRepository`: application-facing operations that preserve PaniGram IDs and never create TLRPC identities.
- `PaniGramModelsTest`: JVM tests for profile, chat/member and message parsing.

## Required next architectural step

Keep the upstream visual widgets and interaction patterns where practical, but create PaniGram-native screen/data implementations for the chat list and conversation before routing the launch flow into them. The upstream screens above are deeply coupled to Telegram's controllers and cannot be made independent by swapping account IDs or manufacturing fake Telegram users/messages.

## Not yet implemented

- PaniGram auth Activity and launch routing.
- PaniGram-native home/chat-list fragment.
- PaniGram-native conversation fragment.
- PaniGram profile screen adapter.
- Media upload/download API and attachment UI.
- Push notifications for PaniGram messages.
- PaniGram-specific gifts/PaniStars UI on this upstream branch.
- Build and runtime verification.

No APK should be presented as complete until these items are implemented and tested.
