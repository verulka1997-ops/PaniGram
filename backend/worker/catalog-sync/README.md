# PaniGram Telegram gift catalog sync

This reader imports Telegram's official MTProto gift catalogue and upgrade-attribute metadata. It is read-only: it does not purchase, send, upgrade, transfer, or inspect private chats.

## Data flow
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
- PANIGRAM_CATALOG_SYNC_TOKEN — must match the Worker secret CATALOG_SYNC_TOKEN.

Never commit or send these values in chat. PaniGram user accounts remain independent from Telegram.

Apply migrations 0002_gifts_economy.sql and 0005_telegram_gift_catalog.sql before syncing.

## Test prices
For testing, base prices and upgrade prices map 1:1 from Telegram Stars to internal PaniStars. This is only an in-app test scale; PaniStars are not money and cannot be withdrawn. Upgrade prices are stored separately from base prices.
