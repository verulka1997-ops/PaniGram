# PaniGram port on the current Telegram Android UI base

## Product target

PaniGram is an independent messenger using the Telegram Android open-source client as its UI and interaction reference. The target is to preserve as much of the upstream Android layout, animations, navigation, gestures, menus and components as practical, while replacing account identity and all messaging data operations with PaniGram services.

The target is not a Telegram account client, Telegram skin, or a mockup. It must not authenticate against Telegram or send PaniGram messages through MTProto.

## Licensing and branding

- The upstream Telegram Android source is licensed under GNU GPL v2 or later.
- Preserve upstream copyright and license notices and comply with the corresponding-source obligations when distributing modified builds.
- Use PaniGram name and its own app identity; do not use Telegram's standard logo or imply that PaniGram is an official Telegram app.
- The repository includes the upstream license text. Any distributed modified APK must be accompanied by the required source and license information.

## Non-negotiable architecture

- PaniGram registration and login are the only account entry point.
- PaniGram user identity, sessions, chats, messages, profiles, gifts and PaniStars belong to the PaniGram backend.
- Telegram MTProto authentication, Telegram user sessions and Telegram account data are not used for PaniGram accounts.
- PaniGram screens use PaniGram models and repository operations. They must not fabricate `TLRPC` users, dialogs or messages to satisfy Telegram controllers.
- Reuse upstream UI primitives directly when they do not require Telegram account state. Port coupled screens into PaniGram-owned adapters and fragments where necessary.

## Implemented foundation

- `PaniGramSession`: app-private storage for PaniGram bearer token, public ID and username.
- `PaniGramApiClient`: asynchronous HTTP boundary for the independent Worker API.
- `PaniGramModels`: typed server models for profiles, chats, members and messages.
- `PaniGramRepository`: register/login, session validation, profile, direct/group chat creation, chat listing, message pagination/sending, wallet and gift operations.
- `PaniGramAuthActivity`: independent username/password registration and login.
- `PaniGramNavigationActivity`: native Telegram navigation container hosting PaniGram fragments.
- `PaniGramDialogsFragment`: PaniGram chat list, search, drawer, refresh, direct/group creation and navigation; All/Personal/Groups folder tabs filter the independent PaniGram chat models without Telegram account state.
- `PaniGramChatFragment`: PaniGram message list, text composer, incremental polling and document picker.
- `PaniGramProfileFragment`, `PaniGramSettingsFragment`, `PaniGramWalletFragment`: profile, settings, PaniStars and gifts.
- Expired HTTP 401 sessions are cleared by the active PaniGram screens.
- JVM model tests cover profile, chat/member and message/attachment parsing.

## Remaining work, grouped by system

1. **Upstream UI port:** port the upstream dialog rows, folder navigation, conversation header, message bubbles, composer, contextual menus, profile and settings behavior into PaniGram-owned views. Preserve upstream dimensions, spacing, typography, theme keys, transitions and gestures without calling Telegram account controllers.
2. **Messaging behavior:** add pagination, reliable background refresh, optimistic send reconciliation, delivery/read state, replies, edits, forwarding, reactions and robust empty/error states.
3. **Media:** implement private server-side upload/download, image/video/audio previews, document handling, file limits and cleanup. The current Android attachment route is not implemented by the Worker.
4. **Groups and contacts:** group details, members, roles, invite links, contact discovery and moderation, all based on PaniGram IDs.
5. **Notifications:** register devices and deliver/reroute push notifications for PaniGram messages without relying on Telegram push/account infrastructure.
6. **Economy and administration:** complete gift lifecycle, catalog administration, PaniStars ledger integrity and owner/admin endpoints.
7. **Quality:** compile, run unit tests, install on real Android devices, test account isolation and network failures, then build a release candidate.

## Current truth about completeness

The PaniGram launcher and independent authentication path are in place, and the native PaniGram-backed fragments provide a working foundation. They are not yet a full visual or behavioral port of every Telegram Android screen. The coupled upstream screens cannot be made independent by changing only a title or adapter.

A successful CI run is required before treating the current source as compile-verified. Device runtime testing is required before claiming that the app works end-to-end. No final APK should be built or presented as complete while the UI port and backend requirements above remain unfinished.

## Upstream baseline

Based on TelegramMessenger/Telegram-Android commit `4a0740dc2a41e53bbb563eee9dafdcf3999bb8d7` (December 8, 2026).
