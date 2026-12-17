PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS wallets (
  user_id INTEGER PRIMARY KEY,
  balance INTEGER NOT NULL DEFAULT 0 CHECK (balance >= 0),
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS wallet_transactions (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  user_id INTEGER NOT NULL,
  amount INTEGER NOT NULL CHECK (amount <> 0),
  type TEXT NOT NULL,
  description TEXT,
  operation_id TEXT UNIQUE,
  created_at INTEGER NOT NULL,
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_wallet_transactions_user_created
  ON wallet_transactions(user_id, created_at DESC);

CREATE TRIGGER IF NOT EXISTS wallet_transactions_check_balance
BEFORE INSERT ON wallet_transactions
WHEN NEW.amount < 0
BEGIN
  SELECT CASE
    WHEN COALESCE((SELECT balance FROM wallets WHERE user_id = NEW.user_id), 0) < -NEW.amount
    THEN RAISE(ABORT, 'insufficient_pani_stars')
  END;
END;

CREATE TRIGGER IF NOT EXISTS wallet_transactions_apply
AFTER INSERT ON wallet_transactions
BEGIN
  INSERT INTO wallets (user_id, balance, created_at, updated_at)
    VALUES (NEW.user_id, NEW.amount, NEW.created_at, NEW.created_at)
    ON CONFLICT(user_id) DO UPDATE SET
      balance = balance + NEW.amount,
      updated_at = NEW.created_at;
END;

CREATE TABLE IF NOT EXISTS gift_catalog (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  telegram_gift_id TEXT UNIQUE,
  telegram_star_count INTEGER,
  telegram_upgrade_star_count INTEGER,
  telegram_total_count INTEGER,
  telegram_remaining_count INTEGER,
  telegram_unique_variant_count INTEGER,
  sticker_file_id TEXT,
  slug TEXT NOT NULL UNIQUE,
  name TEXT NOT NULL,
  description TEXT,
  image_url TEXT,
  animation_url TEXT,
  price_pani_stars INTEGER NOT NULL DEFAULT 0 CHECK (price_pani_stars >= 0),
  is_collectible INTEGER NOT NULL DEFAULT 0 CHECK (is_collectible IN (0, 1)),
  rarity TEXT,
  attributes_json TEXT NOT NULL DEFAULT '{}',
  source TEXT NOT NULL DEFAULT 'telegram_catalog',
  is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_gift_catalog_active
  ON gift_catalog(is_active, is_collectible);

CREATE TABLE IF NOT EXISTS gift_instances (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  public_id TEXT NOT NULL UNIQUE,
  gift_id INTEGER NOT NULL,
  owner_user_id INTEGER NOT NULL,
  unique_number TEXT,
  is_collectible INTEGER NOT NULL DEFAULT 0 CHECK (is_collectible IN (0, 1)),
  metadata_json TEXT NOT NULL DEFAULT '{}',
  status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active', 'consumed')),
  creation_operation_id TEXT UNIQUE,
  last_operation_id TEXT,
  consumed_by_operation TEXT,
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL,
  FOREIGN KEY (gift_id) REFERENCES gift_catalog(id),
  FOREIGN KEY (owner_user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_gift_instances_owner
  ON gift_instances(owner_user_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_gift_instances_gift
  ON gift_instances(gift_id, status);

CREATE TABLE IF NOT EXISTS gift_transfers (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  instance_id INTEGER NOT NULL,
  from_user_id INTEGER NOT NULL,
  to_user_id INTEGER NOT NULL,
  operation_id TEXT NOT NULL UNIQUE,
  created_at INTEGER NOT NULL,
  FOREIGN KEY (instance_id) REFERENCES gift_instances(id),
  FOREIGN KEY (from_user_id) REFERENCES users(id),
  FOREIGN KEY (to_user_id) REFERENCES users(id)
);

CREATE TABLE IF NOT EXISTS gift_upgrade_recipes (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  input_gift_id INTEGER NOT NULL,
  output_gift_id INTEGER NOT NULL,
  cost_pani_stars INTEGER NOT NULL DEFAULT 0 CHECK (cost_pani_stars >= 0),
  is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
  FOREIGN KEY (input_gift_id) REFERENCES gift_catalog(id),
  FOREIGN KEY (output_gift_id) REFERENCES gift_catalog(id),
  UNIQUE(input_gift_id, output_gift_id)
);

CREATE TABLE IF NOT EXISTS craft_recipes (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  slug TEXT NOT NULL UNIQUE,
  name TEXT NOT NULL,
  output_gift_id INTEGER NOT NULL,
  cost_pani_stars INTEGER NOT NULL DEFAULT 0 CHECK (cost_pani_stars >= 0),
  is_active INTEGER NOT NULL DEFAULT 1 CHECK (is_active IN (0, 1)),
  FOREIGN KEY (output_gift_id) REFERENCES gift_catalog(id)
);

CREATE TABLE IF NOT EXISTS craft_recipe_inputs (
  recipe_id INTEGER NOT NULL,
  gift_id INTEGER NOT NULL,
  quantity INTEGER NOT NULL CHECK (quantity > 0),
  PRIMARY KEY (recipe_id, gift_id),
  FOREIGN KEY (recipe_id) REFERENCES craft_recipes(id) ON DELETE CASCADE,
  FOREIGN KEY (gift_id) REFERENCES gift_catalog(id)
);

CREATE TABLE IF NOT EXISTS craft_operations (
  id TEXT PRIMARY KEY,
  user_id INTEGER NOT NULL,
  recipe_id INTEGER NOT NULL,
  expected_count INTEGER NOT NULL,
  status TEXT NOT NULL DEFAULT 'processing' CHECK (status IN ('processing', 'completed')),
  created_at INTEGER NOT NULL,
  FOREIGN KEY (user_id) REFERENCES users(id),
  FOREIGN KEY (recipe_id) REFERENCES craft_recipes(id)
);

CREATE TRIGGER IF NOT EXISTS craft_operation_validate_completion
BEFORE UPDATE OF status ON craft_operations
WHEN NEW.status = 'completed'
BEGIN
  SELECT CASE
    WHEN (SELECT COUNT(*) FROM gift_instances
          WHERE consumed_by_operation = NEW.id AND status = 'consumed') <> NEW.expected_count
      OR NOT EXISTS (SELECT 1 FROM gift_instances
                     WHERE creation_operation_id = NEW.id AND owner_user_id = NEW.user_id)
    THEN RAISE(ABORT, 'craft_inputs_or_output_invalid')
  END;
END;

-- Existing accounts receive a test balance. This is a non-cash test economy.
INSERT OR IGNORE INTO wallets (user_id, balance, created_at, updated_at)
  SELECT id, 0, CAST(strftime('%s','now') AS INTEGER), CAST(strftime('%s','now') AS INTEGER)
  FROM users;
INSERT INTO wallet_transactions (user_id, amount, type, description, created_at)
  SELECT u.id, 1000, 'test_grant', 'Стартовый тестовый баланс PaniStars',
         CAST(strftime('%s','now') AS INTEGER)
  FROM users u
  WHERE NOT EXISTS (
    SELECT 1 FROM wallet_transactions wt
    WHERE wt.user_id = u.id AND wt.type = 'test_grant'
  );
