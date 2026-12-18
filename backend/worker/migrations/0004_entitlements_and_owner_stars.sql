PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS user_entitlements (
  user_id INTEGER PRIMARY KEY,
  premium_enabled INTEGER NOT NULL DEFAULT 1 CHECK (premium_enabled IN (0, 1)),
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

-- Premium is an app-level entitlement, independent from Telegram/Fragment.
INSERT OR IGNORE INTO user_entitlements (user_id, premium_enabled, created_at, updated_at)
  SELECT id, 1, CAST(strftime('%s','now') AS INTEGER), CAST(strftime('%s','now') AS INTEGER)
  FROM users;

-- Ensure every existing account has a wallet and exactly one welcome grant.
INSERT OR IGNORE INTO wallets (user_id, balance, created_at, updated_at)
  SELECT id, 0, CAST(strftime('%s','now') AS INTEGER), CAST(strftime('%s','now') AS INTEGER)
  FROM users;

INSERT OR IGNORE INTO wallet_transactions
  (user_id, amount, type, description, operation_id, created_at)
  SELECT u.id, 1000, 'test_grant', 'Стартовый тестовый баланс PaniStars',
         'welcome:' || u.id, CAST(strftime('%s','now') AS INTEGER)
  FROM users u
  WHERE NOT EXISTS (
    SELECT 1 FROM wallet_transactions wt
    WHERE wt.user_id = u.id AND wt.type = 'test_grant'
  );

-- The owner test account gets a one-time balance top-up to exactly 1,000,000 PaniStars.
-- The unique operation_id prevents repeated logins from replenishing spent Stars.
INSERT OR IGNORE INTO wallet_transactions
  (user_id, amount, type, description, operation_id, created_at)
  SELECT u.id, 1000000 - w.balance, 'owner_test_grant',
         'Тестовый баланс владельца: 1 000 000 PaniStars',
         'sexxy-million:' || u.id, CAST(strftime('%s','now') AS INTEGER)
  FROM users u
  JOIN wallets w ON w.user_id = u.id
  WHERE LOWER(u.username) = 'sexxy'
    AND w.balance < 1000000
    AND NOT EXISTS (
      SELECT 1 FROM wallet_transactions wt
      WHERE wt.operation_id = 'sexxy-million:' || u.id
    );
