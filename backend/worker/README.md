# PaniGram API (first milestone)

This Worker is the first backend milestone: account registration, login, session validation, and logout.

## Required Cloudflare resources

- One Cloudflare Worker named `panigram-api`
- One D1 database named `panigram-db`
- D1 binding name: `DB`

Before deploying with Wrangler, replace the placeholder `database_id` in `wrangler.toml` with the ID shown by Cloudflare.

## Initialize the database

Run the SQL in `schema.sql` against the D1 database.

## Routes

- `GET /health` — service health check
- `POST /v1/auth/register` — create account; JSON: `{"username":"name","password":"at-least-10-chars","displayName":"Name"}`
- `POST /v1/auth/login` — login; JSON: `{"username":"name","password":"..."}`
- `GET /v1/me` — current profile; requires `Authorization: Bearer <token>`
- `POST /v1/auth/logout` — revoke current session

Registration rules: username is 3–24 Latin letters, digits, or underscores; password is 10–128 characters.

Passwords are stored as PBKDF2-HMAC-SHA-256 hashes with per-user random salts. Session tokens are random and only their SHA-256 hashes are stored in D1. The raw session token is returned only at login/registration.

## Important

This is an initial authentication milestone, not a finished messenger. Before public launch, add request rate limiting, email/account recovery, abuse controls, monitoring, and a reviewed privacy/security policy. Do not commit credentials or Cloudflare API tokens to this repository.
