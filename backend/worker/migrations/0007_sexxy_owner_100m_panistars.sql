PRAGMA foreign_keys = ON;

-- One-time non-cash test balance for the explicitly requested PaniGram owner account.
-- This only tops up an existing "sexxy" account; it never creates credentials or
-- grants the balance to another username. The operation id prevents repeat grants.
INSERT OR IGNORE INTO wallet_transactions
  (user_id, amount, type, description, operation_id, created_at)
  SELECT u.id, 100000000 - w.balance, 'owner_test_grant',
         'Тестовый баланс владельца: 100 000 000 PaniStars',
         'sexxy-100m:' || u.id, CAST(strftime('%s','now') AS INTEGER)
  FROM users u
  JOIN wallets w ON w.user_id = u.id
  WHERE LOWER(u.username) = 'sexxy'
    AND w.balance < 100000000
    AND NOT EXISTS (
      SELECT 1 FROM wallet_transactions wt
      WHERE wt.operation_id = 'sexxy-100m:' || u.id
    );
