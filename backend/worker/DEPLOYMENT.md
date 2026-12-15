# PaniGram API deployment

The GitHub Actions workflow `.github/workflows/deploy-worker.yml` deploys this Worker from the `feature/panigram-independent-messenger` branch when files under `backend/worker/` change.

Required repository secret: `CLOUDFLARE_API_TOKEN`.

The D1 database `panigram-db` must contain the tables from `schema.sql` and the incremental migrations in `migrations/`. Before deploying the Gifts & PaniStars Worker update, manually run `migrations/0002_gifts_economy.sql` in the existing D1 database. Do not recreate the database or rerun the original schema as a substitute. The Worker uses the `DB` binding configured in `wrangler.toml`.

After deployment, verify `https://panigram-api.<your-workers-subdomain>.workers.dev/health` in the Cloudflare Worker overview. Use the exact workers.dev URL shown by Cloudflare; do not assume the account subdomain.
