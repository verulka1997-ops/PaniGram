# PaniGram Worker

The production API currently runs at `https://panigram-api.verulka1997.workers.dev`.

## Deployed bindings

The latest Cloudflare settings export reports one binding:

- `DB`: Cloudflare D1 database `d6bf927f-46d2-4df5-9569-422be4d73d28`.

No R2 bucket binding is currently configured. Do not deploy attachment-upload code that assumes `env.BUCKET` (or any other R2 binding) until the bucket is provisioned and bound to this Worker.

## API surface observed in the deployed Worker

- Authentication: `POST /v1/auth/register`, `POST /v1/auth/login`, `POST /v1/auth/logout`, `GET /v1/me`.
- Profile: `GET /v1/profile/me`, `POST /v1/profile/me`.
- Chats: `GET /v1/chats`, `POST /v1/chats/direct`, `POST /v1/chats/group`, `GET|POST /v1/chats/:id/messages`.
- Wallet and gifts: `GET /v1/wallet`, `GET /v1/gifts/catalog`, `GET /v1/gifts/inventory`, `POST /v1/gifts/purchase`, `POST /v1/gifts/transfer`, `POST /v1/gifts/upgrade`, plus recipes/crafting routes in the Worker.

## Known integration gap

The Android client currently attempts `POST /v1/chats/:id/attachments`, but the deployed Worker has no matching handler. The server must authenticate the caller, verify chat membership, enforce upload size/type limits, store bytes in object storage (prefer R2 rather than D1), and create a chat message containing attachment metadata before the Android upload control can be considered functional.

The Worker source export workflow stores a short-lived artifact. Treat the deployed bundle as a recovery snapshot, not as maintainable source. Keep future source changes in a reviewed, version-controlled Worker project before deploying them.
