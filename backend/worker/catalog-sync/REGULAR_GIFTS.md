# PaniGram regular Telegram gift catalogue

This importer uses Telegram's official Bot API `getAvailableGifts`. It imports regular gifts only. Unique/NFT gift variants and their model/pattern/backdrop catalogues are deliberately excluded from this stage.

## Data flow
1. The scheduled/manual GitHub Action calls Telegram `getAvailableGifts`.
2. It imports the regular gift ID, Stars price, limited availability, upgrade price, sticker metadata and sticker file ID.
3. Sticker previews are served through the PaniGram Worker proxy. The Telegram bot token stays server-side and is never placed in an image URL.
4. PaniGram stores gifts as base, unupgraded items. Users purchase them for internal PaniStars and upgrade them inside PaniGram.

## Required GitHub Actions secrets
- `TELEGRAM_BOT_TOKEN`: token of the PaniGram catalogue bot, created/managed in Telegram.
- `PANIGRAM_API_URL` defaults to `https://panigram-api.verulka1997.workers.dev`.
- `CATALOG_SYNC_TOKEN` is optional; if omitted, the bot token is used for the private sync endpoint too.

Do not put tokens in source code or chat. The token must be added as a GitHub Actions secret and configured as a Worker secret by the deploy workflow.

## Limits
Bot API returns the gifts available to that bot. It does not expose the complete historical catalogue or all NFT model/pattern/backdrop data. NFT migration is a separate later phase. Some animated sticker formats may not render in every Android image widget; static thumbnail file IDs are preferred when Telegram provides them.
