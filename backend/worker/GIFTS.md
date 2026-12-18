# PaniGram Gifts & PaniStars

## Backend
- GET /v1/gifts/catalog — base gifts only, with Telegram metadata and collectible variant reference data.
- GET /v1/gifts/recipes — configured upgrade/craft recipes.
- GET /v1/wallet, GET /v1/gifts/inventory — account data.
- POST /v1/gifts/purchase — buys an unupgraded base gift using PaniStars.
- POST /v1/gifts/upgrade — generates a PaniGram collectible variant from the imported Telegram model, pattern and backdrop pools.
- POST /v1/gifts/transfer and POST /v1/gifts/craft — PaniGram-only operations.

## Full catalogue
Apply migrations 0002_gifts_economy.sql and 0005_telegram_gift_catalog.sql. Configure Worker secret CATALOG_SYNC_TOKEN and the five GitHub Actions secrets listed in catalog-sync/README.md. The sync workflow runs every six hours and can also be started manually.

The importer reads payments.getStarGifts and payments.getStarGiftUpgradeAttributes. Every imported entry is a base gift, never an already-upgraded collectible. Sold-out and auction-only gifts remain visible but cannot be purchased. Telegram's API returns its current catalogue; it does not guarantee every historical gift that is no longer returned.

For initial testing, Telegram Stars prices map 1:1 to internal PaniStars. This is only a test scale, not money or a redeemable balance. The sync process does not send, buy or upgrade anything on Telegram.


## Independence and owner test balance

Telegram is an optional one-time catalogue/asset source during import only. After a successful import, gift records, cached previews in the PaniGram D1 `gift_assets` table, purchases, inventory, transfers, upgrades, crafting, and PaniStars balances are served by PaniGram. Normal app use does not call Telegram servers. The `sexxy` owner account receives a one-time grant up to 1,000,000 PaniStars through migration `0004_entitlements_and_owner_stars.sql`; the operation ID prevents repeated logins from replenishing spent Stars.
