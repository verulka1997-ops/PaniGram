CREATE TABLE IF NOT EXISTS gift_assets (
  asset_key TEXT PRIMARY KEY,
  content_type TEXT NOT NULL,
  data BLOB NOT NULL,
  source_slug TEXT,
  created_at INTEGER NOT NULL
);
