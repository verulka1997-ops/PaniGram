-- Telegram catalog availability and source sync metadata.
-- All imported catalog rows are base gifts; upgrades happen only to owned PaniGram instances.
ALTER TABLE gift_catalog ADD COLUMN telegram_sold_out INTEGER NOT NULL DEFAULT 0 CHECK (telegram_sold_out IN (0, 1));
ALTER TABLE gift_catalog ADD COLUMN telegram_is_auction INTEGER NOT NULL DEFAULT 0 CHECK (telegram_is_auction IN (0, 1));
ALTER TABLE gift_catalog ADD COLUMN telegram_require_premium INTEGER NOT NULL DEFAULT 0 CHECK (telegram_require_premium IN (0, 1));
ALTER TABLE gift_catalog ADD COLUMN catalog_sync_at INTEGER;
CREATE INDEX IF NOT EXISTS idx_gift_catalog_telegram_sync ON gift_catalog(source, catalog_sync_at);

-- Remove the earlier automatic demo gift; the owner acquires gifts manually from the shop.
DELETE FROM gift_instances WHERE creation_operation_id LIKE 'sexxy-starter-gift:%';
