# PaniGram Worker

The production API runs at `https://panigram-api.verulka1997.workers.dev`.

The maintainable Worker source is now version-controlled under `backend/worker/`:
- `src/index.js`, `src/gifts.js`, `src/messaging.js`
- D1 schema and migrations `0002`–`0004`
- `wrangler.toml`, deployment and validation workflows

## Production bindings

- D1 database binding: `DB`
- Database ID: `d6bf927f-46d2-4df5-9569-422be4d73d28`
- No R2 bucket binding is configured.

## Current API

Authentication, profiles, chats, messages, PaniStars, gift catalog, inventory, purchase, transfer and deterministic upgrade/crafting routes are implemented in the Worker source.

The Android attachment client currently references `POST /v1/chats/:chatId/attachments`, but the production Worker has no corresponding upload/download route and no R2 binding. Attachments must remain unavailable until private object storage is explicitly provisioned and the authenticated membership-checked endpoints are implemented.

## Economy rules

- PaniStars are internal, non-cash app credits. They are not TON, Gram, Telegram Stars purchases, or withdrawable money.
- All accounts receive the PaniGram Premium entitlement.
- New accounts receive a one-time 1,000 PaniStars test grant.
- The account named `sexxy` receives a one-time top-up to 1,000,000 PaniStars. The unique ledger operation prevents repeat grants on later logins.
- The gift shop lists base, unupgraded gifts only. Collectible variants are created through explicit deterministic upgrade recipes.
- No blockchain, Fragment, real-money payments, auctions, resale, or random-chance mechanics are enabled.

The Telegram gift catalog is intentionally not populated with fabricated records. Verified Telegram gift metadata and permitted artwork must be imported before the shop can show the original gift set.
