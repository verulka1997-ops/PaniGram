# OwpenGram Web Client — PaniGram integration notes

## What we use as a reference

The upstream web client is a Telegram Web K fork built around MTProto API layer 233. Its gift and wallet screens are useful as a behavior and UI reference, but they are coupled to OwpenGram/Telegram TL objects and the web client's session managers. They are not drop-in modules for PaniGram's independent REST + Cloudflare D1 backend.

Reference components:
- `src/components/popups/starGiftUpgrade.tsx` — upgrade preview, attribute animation, and upgrade confirmation.
- `src/components/popups/starGiftInfo.tsx` — gift details and collectible attributes.
- `src/components/stargifts/stargiftsGrid.tsx` — gift catalogue presentation.
- `src/components/stargifts/profileList.tsx` — gifts shown on a user's profile.
- `src/components/popups/stars.tsx` and `src/components/wallet/index.tsx` — Stars balance and wallet presentation.

## PaniGram adaptation boundary

PaniGram keeps its own accounts, sessions, balances, gift instances, and server operations. Normal app usage must not depend on OwpenGram or Telegram servers.

| Web-client behavior | PaniGram-owned API |
| --- | --- |
| Stars balance and recent transactions | `GET /v1/wallet` |
| Base gift catalogue | `GET /v1/gifts/catalog` |
| Collectible catalogue | `GET /v1/gifts/collectibles` |
| Gift details and owned inventory | `GET /v1/gifts/inventory` |
| Purchase a base gift | `POST /v1/gifts/purchase` |
| Upgrade an owned gift | `POST /v1/gifts/upgrade` |
| Transfer an owned gift | `POST /v1/gifts/transfer` |
| Profile gift display | `GET /v1/gifts/profile`, `POST /v1/gifts/profile-state` |
| Craft collectible gifts | `GET /v1/gifts/recipes`, `POST /v1/gifts/craft` |

## Implementation decisions

- Use upstream source to understand screen flow and terminology; do not copy source files wholesale.
- Keep PaniStars and all balances on PaniGram's own backend.
- Keep collectible attributes and gift ownership in PaniGram's database.
- Upgrades use an explicit model, pattern and backdrop selection. The server validates each selection against the imported catalogue and owns the final collectible record.
- The Android UI should show the result returned by PaniGram rather than inventing Telegram state.
- Paid upgrades do not use chance-based rolls; users see and confirm the exact attributes before spending PaniStars.

## Licensing

The OwpenGram web client is GPL-3.0. This integration note records behavior and file references only; it does not copy its implementation. Any future code reuse or derivative distribution must preserve the applicable GPL-3.0 notices and source-availability obligations.
