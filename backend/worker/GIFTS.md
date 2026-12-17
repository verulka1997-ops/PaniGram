# PaniGram Gifts & PaniStars (backend milestone)

This migration adds the first server-side foundation for the internal PaniGram gift economy. It is intentionally independent from Telegram user accounts. Telegram gift identifiers and catalog metadata can be imported as reference data; ownership, balances, purchases, upgrades, crafting, and transfers are all PaniGram records.

## Apply the migration

Run `migrations/0002_gifts_economy.sql` against the existing `panigram-db` D1 database. Do not recreate the database or rerun the original schema as a substitute.

Existing users receive a one-time test balance of 1,000 PaniStars. New registrations also receive 1,000 PaniStars. This is test-only balance and is not redeemable for money.

## API

- `GET /v1/gifts/catalog` — active catalog entries, including imported Telegram gift IDs and available catalog metadata.
- `GET /v1/gifts/recipes` — active upgrade and crafting recipes with their input/output gift details.
- `GET /v1/wallet` — authenticated balance and recent ledger entries.
- `GET /v1/gifts/inventory` — authenticated user's active gifts.
- `POST /v1/gifts/purchase` — JSON `{"giftId":1}`.
- `POST /v1/gifts/transfer` — JSON `{"instanceId":1,"recipientPublicId":"PUBLICID"}`.
- `POST /v1/gifts/upgrade` — JSON `{"instanceId":1}`; requires an active row in `gift_upgrade_recipes`.
- `POST /v1/gifts/craft` — JSON `{"recipeId":1,"instanceIds":[1,2,3]}`; requires matching active `craft_recipes` and `craft_recipe_inputs`; recipes may require multiple different collectible gift types.

All user-specific routes require the existing bearer session. Wallet changes are recorded in an append-only transaction ledger; a database trigger rejects debits that exceed the current balance. Craft completion is checked in the database transaction. Craft recipes are deterministic in this implementation: the required inputs and result are defined in advance, with no paid random-chance mechanic. Crafted collectibles receive a PaniGram unique serial.

## Catalog data

The migration deliberately does not invent Telegram gift names, art, or rarity data. Populate `gift_catalog` only from a verified catalog/data source and use media only where PaniGram has permission to display it. `telegram_gift_id` stores the upstream reference, not a Telegram account link. The official Bot API `getAvailableGifts` exposes the catalog available to bots, including sticker and upgrade metadata; it is not the same as the full MTProto user catalog. A dedicated catalog bot token could be stored as a Cloudflare secret for synchronization without linking PaniGram user accounts. The full MTProto catalog requires a Telegram user session, which this project will not request. Upgrade and craft recipes are separately configured in their respective tables.

The Android PaniGram wallet screen now supports base-gift purchases, inventory, explicit upgrades, and collectible display. The shop intentionally lists only unupgraded base gifts; the API rejects direct purchases of collectible variants and requires an active upgrade recipe whose output is collectible. The current verified catalog is still empty: import real Telegram metadata and permitted sticker artwork before enabling the shop. Do not populate it with invented names or artwork, and do not request a personal Telegram session. Once the first verified base gift is imported, the `sexxy` account receives one idempotent, unupgraded starter instance on its next inventory load so the owner can test the upgrade flow.
