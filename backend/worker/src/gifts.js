const encoder = new TextEncoder();

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });
}

function randomId(size = 18) {
  const bytes = crypto.getRandomValues(new Uint8Array(size));
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

async function currentUser(request, db) {
  const match = (request.headers.get("authorization") || "").match(/^Bearer\s+([A-Za-z0-9_-]{30,})$/);
  if (!match) return null;
  const digest = await crypto.subtle.digest("SHA-256", encoder.encode(match[1]));
  const tokenHash = btoa(String.fromCharCode(...new Uint8Array(digest)))
    .replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
  const now = Math.floor(Date.now() / 1000);
  return await db.prepare(
    `SELECT u.id, u.public_id, u.username FROM sessions s
     JOIN users u ON u.id = s.user_id
     WHERE s.token_hash = ? AND s.expires_at > ?`,
  ).bind(tokenHash, now).first();
}

async function bodyJson(request) {
  try { return await request.json(); } catch { return null; }
}

function parseId(value) {
  const n = Number(value);
  return Number.isSafeInteger(n) && n > 0 ? n : null;
}

async function requireUser(request, env) {
  const user = await currentUser(request, env.DB);
  return user ? { user } : { response: json({ error: "unauthorized", message: "Нужно войти в аккаунт." }, 401) };
}

async function getWallet(userId, db) {
  return await db.prepare("SELECT balance FROM wallets WHERE user_id = ?").bind(userId).first();
}

async function walletResponse(userId, db) {
  const wallet = await getWallet(userId, db);
  const transactions = await db.prepare(
    "SELECT amount, type, description, created_at FROM wallet_transactions WHERE user_id = ? ORDER BY id DESC LIMIT 30",
  ).bind(userId).all();
  return json({ currency: "PaniStars", balance: wallet?.balance ?? 0, transactions: transactions.results || [] });
}

async function catalog(db) {
  const rows = await db.prepare(
    `SELECT id, telegram_gift_id AS telegramGiftId,
            telegram_star_count AS telegramStarCount,
            telegram_upgrade_star_count AS telegramUpgradeStarCount,
            telegram_total_count AS telegramTotalCount,
            telegram_remaining_count AS telegramRemainingCount,
            telegram_unique_variant_count AS telegramUniqueVariantCount,
            sticker_file_id AS stickerFileId, slug, name, description,
            image_url AS imageUrl, animation_url AS animationUrl,
            price_pani_stars AS pricePaniStars, is_collectible AS isCollectible,
            rarity, attributes_json AS attributesJson, source
     FROM gift_catalog WHERE is_active = 1 AND is_collectible = 0 ORDER BY price_pani_stars, id`,
  ).all();
  return json({ items: (rows.results || []).map((item) => ({
    ...item,
    isCollectible: Boolean(item.isCollectible),
    attributes: safeJson(item.attributesJson),
    attributesJson: undefined,
  })) });
}

function safeJson(value) {
  try { return JSON.parse(value || "{}"); } catch { return {}; }
}


async function recipes(db) {
  const upgrades = await db.prepare(
    `SELECT r.id, r.input_gift_id AS inputGiftId, r.output_gift_id AS outputGiftId,
            r.cost_pani_stars AS costPaniStars,
            src.slug AS inputSlug, src.name AS inputName, src.image_url AS inputImageUrl,
            dst.slug AS outputSlug, dst.name AS outputName, dst.image_url AS outputImageUrl
     FROM gift_upgrade_recipes r
     JOIN gift_catalog src ON src.id = r.input_gift_id
     JOIN gift_catalog dst ON dst.id = r.output_gift_id
     WHERE r.is_active = 1 AND src.is_active = 1 AND dst.is_active = 1
     ORDER BY r.id`,
  ).all();
  const craftRows = await db.prepare(
    `SELECT r.id, r.slug, r.name, r.output_gift_id AS outputGiftId,
            r.cost_pani_stars AS costPaniStars,
            g.slug AS outputSlug, g.name AS outputName, g.image_url AS outputImageUrl
     FROM craft_recipes r JOIN gift_catalog g ON g.id = r.output_gift_id
     WHERE r.is_active = 1 AND g.is_active = 1 ORDER BY r.id`,
  ).all();
  const craft = [];
  for (const recipe of craftRows.results || []) {
    const inputs = await db.prepare(
      `SELECT i.gift_id AS giftId, i.quantity, g.slug, g.name, g.image_url AS imageUrl
       FROM craft_recipe_inputs i JOIN gift_catalog g ON g.id = i.gift_id
       WHERE i.recipe_id = ? ORDER BY i.gift_id`,
    ).bind(recipe.id).all();
    craft.push({ ...recipe, inputs: inputs.results || [] });
  }
  return json({ upgrades: upgrades.results || [], craft });
}

async function ensureOwnerStarterGift(user, db) {
  if (String(user?.username || "").toLowerCase() !== "sexxy") return;
  const operationId = `sexxy-starter-gift:${user.id}`;
  const existing = await db.prepare(
    "SELECT id FROM gift_instances WHERE creation_operation_id = ?",
  ).bind(operationId).first();
  if (existing) return;

  const baseGift = await db.prepare(
    "SELECT id FROM gift_catalog WHERE is_active = 1 AND is_collectible = 0 ORDER BY price_pani_stars, id LIMIT 1",
  ).first();
  if (!baseGift) return;

  const now = Math.floor(Date.now() / 1000);
  await db.prepare(
    `INSERT OR IGNORE INTO gift_instances
     (public_id, gift_id, owner_user_id, unique_number, is_collectible,
      metadata_json, status, creation_operation_id, created_at, updated_at)
     VALUES (?, ?, ?, NULL, 0, '{}', 'active', ?, ?, ?)`,
  ).bind(crypto.randomUUID(), baseGift.id, user.id, operationId, now, now).run();
}

async function inventory(user, db) {
  await ensureOwnerStarterGift(user, db);
  const userId = user.id;
  const rows = await db.prepare(
    `SELECT gi.id AS instanceId, gi.public_id AS publicId, gi.gift_id AS giftId,
            gi.unique_number AS uniqueNumber, gi.is_collectible AS isCollectible,
            gi.metadata_json AS metadataJson,
            gi.created_at AS createdAt, gc.telegram_gift_id AS telegramGiftId,
            gc.slug, gc.name, gc.description, gc.image_url AS imageUrl,
            gc.animation_url AS animationUrl, gc.rarity,
            gc.attributes_json AS catalogAttributesJson
     FROM gift_instances gi JOIN gift_catalog gc ON gc.id = gi.gift_id
     WHERE gi.owner_user_id = ? AND gi.status = 'active'
     ORDER BY gi.created_at DESC`,
  ).bind(userId).all();
  return json({ gifts: (rows.results || []).map((item) => ({
    ...item,
    isCollectible: Boolean(item.isCollectible),
    metadata: safeJson(item.metadataJson),
    attributes: safeJson(item.catalogAttributesJson),
    metadataJson: undefined,
    catalogAttributesJson: undefined,
  })) });
}

async function purchase(request, env, user) {
  const body = await bodyJson(request);
  const giftId = parseId(body?.giftId);
  if (!giftId) return json({ error: "invalid_gift_id" }, 400);
  const gift = await env.DB.prepare(
    "SELECT id, price_pani_stars, is_collectible FROM gift_catalog WHERE id = ? AND is_active = 1 AND is_collectible = 0",
  ).bind(giftId).first();
  if (!gift) return json({ error: "gift_not_found" }, 404);

  const now = Math.floor(Date.now() / 1000);
  const op = randomId();
  const instance = randomId();
  try {
    const results = await env.DB.batch([
      env.DB.prepare(
        `INSERT INTO gift_instances
         (public_id, gift_id, owner_user_id, is_collectible, creation_operation_id, created_at, updated_at)
         SELECT ?, id, ?, is_collectible, ?, ?, ? FROM gift_catalog
         WHERE id = ? AND is_active = 1`,
      ).bind(instance, user.id, op, now, now, giftId),
      env.DB.prepare(
        `INSERT INTO wallet_transactions (user_id, amount, type, description, operation_id, created_at)
         SELECT ?, ?, 'gift_purchase', 'Покупка подарка', ?, ?
         WHERE EXISTS (SELECT 1 FROM gift_instances WHERE creation_operation_id = ?) AND ? > 0`,
      ).bind(user.id, -gift.price_pani_stars, op, now, op, gift.price_pani_stars),
    ]);
    if (!results[0]?.meta?.changes) return json({ error: "gift_not_found" }, 404);
    return json({ ok: true, instanceId: instance, wallet: await getWallet(user.id, env.DB) });
  } catch (error) {
    if (String(error?.message || error).includes("insufficient_pani_stars")) {
      return json({ error: "insufficient_pani_stars", message: "Недостаточно PaniStars." }, 409);
    }
    throw error;
  }
}

async function transfer(request, env, user) {
  const body = await bodyJson(request);
  const instanceId = parseId(body?.instanceId);
  const recipient = typeof body?.recipientPublicId === "string" ? body.recipientPublicId.trim().toUpperCase() : "";
  if (!instanceId || !/^[A-Z0-9]{8,20}$/.test(recipient)) return json({ error: "invalid_input" }, 400);
  const target = await env.DB.prepare("SELECT id FROM users WHERE public_id = ?").bind(recipient).first();
  if (!target) return json({ error: "recipient_not_found" }, 404);
  if (target.id === user.id) return json({ error: "cannot_transfer_to_self" }, 400);

  const op = randomId();
  const now = Math.floor(Date.now() / 1000);
  const results = await env.DB.batch([
    env.DB.prepare(
      `UPDATE gift_instances SET owner_user_id = ?, last_operation_id = ?, updated_at = ?
       WHERE id = ? AND owner_user_id = ? AND status = 'active' AND is_collectible = 1`,
    ).bind(target.id, op, now, instanceId, user.id),
    env.DB.prepare(
      `INSERT INTO gift_transfers (instance_id, from_user_id, to_user_id, operation_id, created_at)
       SELECT ?, ?, ?, ?, ? WHERE EXISTS (
         SELECT 1 FROM gift_instances WHERE id = ? AND owner_user_id = ? AND last_operation_id = ?
       )`,
    ).bind(instanceId, user.id, target.id, op, now, instanceId, target.id, op),
  ]);
  if (!results[0]?.meta?.changes) return json({ error: "gift_not_owned_or_unavailable" }, 404);
  return json({ ok: true });
}

async function upgrade(request, env, user) {
  const body = await bodyJson(request);
  const instanceId = parseId(body?.instanceId);
  if (!instanceId) return json({ error: "invalid_instance_id" }, 400);
  const item = await env.DB.prepare(
    "SELECT id, gift_id, is_collectible FROM gift_instances WHERE id = ? AND owner_user_id = ? AND status = 'active'",
  ).bind(instanceId, user.id).first();
  if (!item) return json({ error: "gift_not_owned_or_unavailable" }, 404);
  if (item.is_collectible) return json({ error: "gift_already_collectible" }, 409);
  const recipe = await env.DB.prepare(
    `SELECT r.output_gift_id, r.cost_pani_stars, out.is_collectible
     FROM gift_upgrade_recipes r JOIN gift_catalog out ON out.id = r.output_gift_id
     WHERE r.input_gift_id = ? AND r.is_active = 1 AND out.is_active = 1 LIMIT 1`,
  ).bind(item.gift_id).first();
  if (!recipe) return json({ error: "upgrade_unavailable" }, 409);
  const op = randomId();
  const serial = "PG-" + randomId(6).toUpperCase();
  const now = Math.floor(Date.now() / 1000);
  try {
    const results = await env.DB.batch([
      env.DB.prepare(
        `UPDATE gift_instances SET gift_id = ?, is_collectible = ?, unique_number = ?,
         last_operation_id = ?, updated_at = ?
         WHERE id = ? AND owner_user_id = ? AND gift_id = ? AND status = 'active'
           AND EXISTS (SELECT 1 FROM gift_upgrade_recipes WHERE input_gift_id = ? AND output_gift_id = ? AND is_active = 1)`,
      ).bind(recipe.output_gift_id, recipe.is_collectible, serial, op, now,
        instanceId, user.id, item.gift_id, item.gift_id, recipe.output_gift_id),
      env.DB.prepare(
        `INSERT INTO wallet_transactions (user_id, amount, type, description, operation_id, created_at)
         SELECT ?, ?, 'gift_upgrade', 'Улучшение подарка', ?, ?
         WHERE EXISTS (SELECT 1 FROM gift_instances WHERE id = ? AND last_operation_id = ?) AND ? > 0`,
      ).bind(user.id, -recipe.cost_pani_stars, op, now, instanceId, op, recipe.cost_pani_stars),
    ]);
    if (!results[0]?.meta?.changes) return json({ error: "upgrade_unavailable" }, 409);
    return json({ ok: true, uniqueNumber: serial, wallet: await getWallet(user.id, env.DB) });
  } catch (error) {
    if (String(error?.message || error).includes("insufficient_pani_stars")) {
      return json({ error: "insufficient_pani_stars", message: "Недостаточно PaniStars." }, 409);
    }
    throw error;
  }
}

async function craft(request, env, user) {
  const body = await bodyJson(request);
  const recipeId = parseId(body?.recipeId);
  const ids = Array.isArray(body?.instanceIds) ? body.instanceIds.map(parseId) : [];
  if (!recipeId || !ids.length || ids.some((id) => !id) || new Set(ids).size !== ids.length || ids.length > 4) {
    return json({ error: "invalid_input" }, 400);
  }
  const recipe = await env.DB.prepare(
    "SELECT id, output_gift_id, cost_pani_stars FROM craft_recipes WHERE id = ? AND is_active = 1",
  ).bind(recipeId).first();
  if (!recipe) return json({ error: "recipe_not_found" }, 404);

  const required = await env.DB.prepare(
    "SELECT gift_id, quantity FROM craft_recipe_inputs WHERE recipe_id = ?",
  ).bind(recipeId).all();
  const selected = await env.DB.prepare(
    `SELECT id, gift_id, is_collectible FROM gift_instances
     WHERE owner_user_id = ? AND status = 'active' AND id IN (${ids.map(() => "?").join(",")})`,
  ).bind(user.id, ...ids).all();
  const expected = new Map((required.results || []).map((r) => [r.gift_id, r.quantity]));
  const actual = new Map();
  for (const item of selected.results || []) actual.set(item.gift_id, (actual.get(item.gift_id) || 0) + 1);
  if (selected.results?.length !== ids.length ||
      selected.results.some((item) => !item.is_collectible) ||
      expected.size !== actual.size ||
      [...expected].some(([giftId, count]) => actual.get(giftId) !== count)) {
    return json({ error: "craft_inputs_do_not_match" }, 409);
  }

  const op = randomId();
  const outputPublicId = randomId();
  const outputUniqueNumber = "PG-" + randomId(6).toUpperCase();
  const now = Math.floor(Date.now() / 1000);
  try {
    const statements = [
      env.DB.prepare(
        "INSERT INTO craft_operations (id, user_id, recipe_id, expected_count, status, created_at) VALUES (?, ?, ?, ?, 'processing', ?)",
      ).bind(op, user.id, recipeId, ids.length, now),
      ...selected.results.map((item) => env.DB.prepare(
        `UPDATE gift_instances SET status = 'consumed', consumed_by_operation = ?, updated_at = ?
         WHERE id = ? AND owner_user_id = ? AND gift_id = ? AND status = 'active'`,
      ).bind(op, now, item.id, user.id, item.gift_id)),
      env.DB.prepare(
        `INSERT INTO gift_instances
         (public_id, gift_id, owner_user_id, unique_number, is_collectible, creation_operation_id, created_at, updated_at)
         SELECT ?, craft_recipes.output_gift_id, ?, ?, gift_catalog.is_collectible, ?, ?, ?
         FROM craft_recipes JOIN gift_catalog ON gift_catalog.id = craft_recipes.output_gift_id
         WHERE craft_recipes.id = ? AND craft_recipes.is_active = 1
           AND (SELECT COUNT(*) FROM gift_instances WHERE consumed_by_operation = ? AND status = 'consumed') = ?`,
      ).bind(outputPublicId, user.id, outputUniqueNumber, op, now, now, recipeId, op, ids.length),
      env.DB.prepare("UPDATE craft_operations SET status = 'completed' WHERE id = ?").bind(op),
      env.DB.prepare(
        `INSERT INTO wallet_transactions (user_id, amount, type, description, operation_id, created_at)
         SELECT ?, ?, 'gift_craft', 'Создание подарка', ?, ?
         WHERE EXISTS (SELECT 1 FROM craft_operations WHERE id = ? AND status = 'completed') AND ? > 0`,
      ).bind(user.id, -recipe.cost_pani_stars, op, now, op, recipe.cost_pani_stars),
    ];
    const results = await env.DB.batch(statements);
    if (!results[ids.length + 1]?.meta?.changes) return json({ error: "craft_failed" }, 409);
    return json({ ok: true, gift: { publicId: outputPublicId, uniqueNumber: outputUniqueNumber }, wallet: await getWallet(user.id, env.DB) });
  } catch (error) {
    if (String(error?.message || error).includes("insufficient_pani_stars")) {
      return json({ error: "insufficient_pani_stars", message: "Недостаточно PaniStars." }, 409);
    }
    if (String(error?.message || error).includes("craft_inputs_or_output_invalid")) {
      return json({ error: "craft_inputs_do_not_match" }, 409);
    }
    throw error;
  }
}

export async function handleGiftRequest(request, env) {
  const url = new URL(request.url);
  const path = url.pathname;
  if (request.method === "GET" && path === "/v1/gifts/catalog") return await catalog(env.DB);
  if (request.method === "GET" && path === "/v1/gifts/recipes") return await recipes(env.DB);
  if (!path.startsWith("/v1/wallet") && !path.startsWith("/v1/gifts/")) return null;

  const auth = await requireUser(request, env);
  if (auth.response) return auth.response;
  const user = auth.user;

  if (request.method === "GET" && path === "/v1/wallet") return await walletResponse(user.id, env.DB);
  if (request.method === "GET" && path === "/v1/gifts/inventory") return await inventory(user, env.DB);
  if (request.method === "POST" && path === "/v1/gifts/purchase") return await purchase(request, env, user);
  if (request.method === "POST" && path === "/v1/gifts/transfer") return await transfer(request, env, user);
  if (request.method === "POST" && path === "/v1/gifts/upgrade") return await upgrade(request, env, user);
  if (request.method === "POST" && path === "/v1/gifts/craft") return await craft(request, env, user);
  return json({ error: "not_found" }, 404);
}
