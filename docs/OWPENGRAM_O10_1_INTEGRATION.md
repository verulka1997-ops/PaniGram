# OwpenGram O10.1 reference integration for PaniGram

## Decision: reuse mechanics, not the server protocol

OwpenGram Server O10.1 is a self-hosted Telegram-compatible MTProto server written in Go. Its Android client is a Telegram Android fork that speaks that server's MTProto protocol. PaniGram's current implementation is intentionally different: its accounts, sessions, chats, messages, wallet and gifts are owned by the PaniGram REST/Worker backend and must not silently authenticate to or depend on Telegram/OwpenGram MTProto.

Therefore O10.1 is an implementation reference for feature behavior and operational patterns, not a drop-in replacement for `backend/worker`. Replacing the current Worker with OwpenGram would require a protocol and data-model migration and would violate the current PaniGram architecture unless explicitly redesigned.

## O10.1 capabilities confirmed from its release notes and source

- iPhone client support for avatars, photos, files and gifts.
- Session expiry / automatic termination of inactive sessions.
- Background Android accounts and wake-up before incoming calls.
- Email-only registration option.
- Admin activity statistics.
- Server-side Star Gift catalog and collectible attribute-pool administration.
- Collectible gift revisions, unique gift instances, model/pattern/backdrop attributes, supply limits and upgrade command replay semantics.
- Gift lifecycle states and constraints, including active/converted/burned/exported, transfer/resale timing, ownership and listing/sale/offer records.

Relevant upstream references:
- https://github.com/owpengram/owpengram-server/releases/tag/O10.1
- https://github.com/owpengram/owpengram-server
- https://github.com/owpengram/owpengram-android-client

## PaniGram parity plan

Keep all runtime operations on PaniGram APIs and D1. Use O10.1 as a behavioral reference for the following:

1. Catalog: distinguish ordinary gifts from collectible-enabled gifts; retain catalog revisions and supply/availability.
2. Upgrade: persist an immutable upgrade result; choose model, pattern and backdrop from published weighted pools; enforce supply and one-time conversion.
3. Instance identity: each collectible has a stable unique ID/slug/serial number and a single owner.
4. Lifecycle: explicitly represent active, upgraded/converted, transferred and burned states; reject invalid repeat operations.
5. Ledger: every Stars debit/credit and gift mutation must be atomic, idempotent and auditable.
6. Client: show ordinary gifts and collectibles from PaniGram API responses, not fabricated local data or Telegram TLRPC state.
7. Admin: expose safe catalog sync/publish controls and operational diagnostics without exposing secrets.

## Non-negotiable PaniGram rules

- No Telegram login, Telegram account session, MTProto calls, or OwpenGram account dependency for normal PaniGram use.
- No real-money redemption or blockchain dependency; PaniStars remain an internal test currency unless product requirements are changed.
- Preserve the requested non-upgradable ordinary gift set (rose, heart, teddy bear, diamond, ring) and only enable upgrades for gifts explicitly marked upgradeable by the PaniGram catalog.
- Keep owner test balance grant one-time and idempotent; never replenish on each login.
- Do not claim feature parity until server migrations, API tests, Android compile and real-device purchase/transfer/upgrade tests pass.

## Current baseline

This integration branch starts from the existing PaniGram gift/PaniStars implementation branch at commit `34c726511e932607059eaeb3448aa6f1edc5e067` (PR #4). The baseline already contains the independent Worker gift routes, D1 migrations, Android wallet/catalog UI, and catalog sync tooling. This document records the compatibility boundary and the O10.1-derived acceptance criteria before further implementation work.
