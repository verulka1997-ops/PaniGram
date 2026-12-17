# PaniGram legacy MTProto/NFT catalogue importer (reserved for later phase)

This legacy reader is reserved for the later NFT/unique-gift phase. It is not part of the current regular-gift import. It is read-only: it does not purchase, send, upgrade, transfer, or inspect private chats.

## Later NFT phase only\n\nDo not run this workflow during the current regular-gift phase. The regular gifts are imported separately through the Bot API.\n\n## Data flow
1. payments.getStarGifts(hash=0) loads gift types returned by Telegram.
2. payments.getStarGiftUpgradeAttributes(gift_id) loads possible models, patterns and backdrops.
3. The importer posts batches to POST /internal/catalog/sync.
4. PaniGram stores every imported gift as a base, unupgraded item. The collectible attributes are reference metadata only until a PaniGram user chooses Upgrade.

This is the current catalogue returned by Telegram's official API, not a promise that every historical item ever released remains available.

## GitHub Actions secrets
- TG_API_ID
- TG_API_HASH
- TG_SESSION_STRING — dedicated, authorized catalog-reader account session; do not use an everyday personal account.
- PANIGRAM_API_URL — deployed Worker base URL.
- CATALOG_SYNC_TOKEN — one long random secret; the deploy workflow installs it as the Worker secret and the sync workflow uses the same value.

Never commit or send these values in chat. PaniGram user accounts remain independent from Telegram.

Apply migrations 0002_gifts_economy.sql and 0005_telegram_gift_catalog.sql before syncing.

## Setup
In GitHub open Settings → Secrets and variables → Actions and add the secrets above. Set `PANIGRAM_API_URL` to the deployed Worker URL. Never put the Telegram session string in source files or chat messages. The dedicated catalog-reader session is used only by this importer.

## Test prices
For testing, base prices and upgrade prices map 1:1 from Telegram Stars to internal PaniStars. This is only an in-app test scale; PaniStars are not money and cannot be withdrawn. Upgrade prices are stored separately from base prices.
