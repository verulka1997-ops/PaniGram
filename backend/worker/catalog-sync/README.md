# PaniGram Telegram gifts and collectible templates

This importer reads Telegram's official gift-type catalogue and syncs it into
PaniGram. It never purchases, sends, upgrades, transfers, or reads private chats.

## What it imports

1. `payments.getStarGifts(hash=0)` reads the current gift-type catalogue using
   an MTProto bot authorization.
2. When an optional dedicated user-reader session is configured,
   `payments.getStarGiftUpgradeAttributes(gift_id)` imports the available
   collectible model, pattern, and backdrop templates.
3. Batches are sent to `POST /internal/catalog/sync`.
4. PaniGram creates its own internal gift inventory and collectible instances.
   These are PaniGram items, not TON/NFT blockchain assets.

The catalogue is the set Telegram currently returns. It is not a global index
of every historic unique collectible ever minted. Telegram does not expose a
single public endpoint that enumerates every unique instance across all users.

## Required GitHub Actions secrets

- `TG_API_ID` — Telegram API application ID.
- `TG_API_HASH` — Telegram API application hash.
- `TELEGRAM_BOT_TOKEN` — bot token used for the base catalogue.
- `CATALOG_SYNC_TOKEN` — long random secret shared with the Worker.

## Optional secret for full upgrade templates

- `TG_SESSION_STRING` — a dedicated, authorized, read-only catalogue-reader
  account session. Telegram currently restricts
  `payments.getStarGiftUpgradeAttributes` to user authorizations. Without
  this optional secret, base gifts still sync, but upgrade templates remain
  unavailable and PaniGram correctly disables upgrade for gifts without data.

Do not use a normal personal account session. Never commit secrets or paste
them into chat. A Telegram session string can grant access to the associated
account; store it only in GitHub Actions Secrets and revoke it if exposed.

## Getting the Telegram application credentials

Create an application at https://my.telegram.org under API development tools.
The API ID and hash belong in GitHub Actions Secrets, not source files.

Create a bot with @BotFather and store its token as
`TELEGRAM_BOT_TOKEN`. Do not send the token in chat.

## Sync and pricing

The workflow runs daily and can also be started manually from GitHub Actions.
Prices are copied to the internal PaniStars test scale 1:1 with Telegram Stars.
PaniStars are an in-app test currency, not money and not withdrawable.

The regular Bot API importer remains useful for sticker previews. The MTProto
sync deliberately sends a null image URL so it does not erase an image URL
already imported by the Bot API.

## Import known unique collectible gifts

The separate `sync_collectibles.py` importer resolves known unique-gift slugs
using the official Bot API `getUniqueGift` method. Add the exact slug/name from
a Telegram collectible gift link to the repository Actions variable
`TG_COLLECTIBLE_SLUGS` (comma- or newline-separated), then run the
catalogue workflow. The importer preserves Telegram's actual serial number,
model, symbol and backdrop where returned. It never invents missing attributes
or a sale price; entries without a real imported price remain unavailable for
purchase until a supported PaniGram listing flow is added.

This is a lookup of supplied slugs, not a global NFT crawler: Telegram does
not expose a universal endpoint listing every unique gift ever minted.
