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
            json_extract(attributes_json, '$.flags.soldOut') AS telegramSoldOut,
            json_extract(attributes_json, '$.flags.auction') AS telegramIsAuction,
            json_extract(attributes_json, '$.flags.requirePremium') AS telegramRequirePremium,
            sticker_file_id AS stickerFileId, slug, name, description,
            image_url AS imageUrl, animation_url AS animationUrl,
            price_pani_stars AS pricePaniStars, is_collectible AS isCollectible,
            rarity, attributes_json AS attributesJson, source
     FROM gift_catalog WHERE is_active = 1 AND is_collectible = 0 ORDER BY price_pani_stars, id`,
  ).all();
  return json({ items: (rows.results || []).map((item) => ({
    ...item,
    isCollectible: Boolean(item.isCollectible),
    telegramSoldOut: Boolean(item.telegramSoldOut),
    telegramIsAuction: Boolean(item.telegramIsAuction),
    telegramRequirePremium: Boolean(item.telegramRequirePremium),
    attributes: withCollectibleTemplates(safeJson(item.attributesJson), item.telegramUpgradeStarCount),
    attributesJson: undefined,
  })) });
}

function safeJson(value) {
  try { return JSON.parse(value || "{}"); } catch { return {}; }
}

// Telegram exposes collectible upgrade templates only to user-authorized MTProto
// clients. Until an authorized catalogue reader is configured, PaniGram provides
// clearly identified in-app templates so its own upgrade flow remains testable.
// These are PaniGram-native attributes, not claims about Telegram's exact variants.
function withCollectibleTemplates(attributes, upgradePrice) {
  const result = attributes && typeof attributes === "object" ? { ...attributes } : {};
  if (!(Number(upgradePrice) > 0)) return result;
  let generated = false;
  if (!Array.isArray(result.models) || result.models.length === 0) {
    result.models = [
      { id: "pg-model-classic", name: "Классическая", rarity: { permille: 500 } },
      { id: "pg-model-golden", name: "Золотая", rarity: { permille: 300 } },
      { id: "pg-model-prismatic", name: "Призматическая", rarity: { permille: 150 } },
      { id: "pg-model-cosmic", name: "Космическая", rarity: { permille: 50 } },
    ];
    generated = true;
  }
  if (!Array.isArray(result.patterns) || result.patterns.length === 0) {
    result.patterns = [
      { id: "pg-pattern-stars", name: "Звёзды", rarity: { permille: 400 } },
      { id: "pg-pattern-ornament", name: "Орнамент", rarity: { permille: 300 } },
      { id: "pg-pattern-sparkles", name: "Искры", rarity: { permille: 200 } },
      { id: "pg-pattern-geometry", name: "Геометрия", rarity: { permille: 100 } },
    ];
    generated = true;
  }
  if (!Array.isArray(result.backdrops) || result.backdrops.length === 0) {
    result.backdrops = [
      { id: "pg-backdrop-sapphire", name: "Сапфировый", rarity: { permille: 350 } },
      { id: "pg-backdrop-amethyst", name: "Аметистовый", rarity: { permille: 300 } },
      { id: "pg-backdrop-graphite", name: "Графитовый", rarity: { permille: 250 } },
      { id: "pg-backdrop-sunrise", name: "Рассвет", rarity: { permille: 100 } },
    ];
    generated = true;
  }
  if (generated) result.templateSource = "panigram_generated";
  return result;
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

async function inventory(user, db) {
  const userId = user.id;
  const rows = await db.prepare(
    `SELECT gi.id AS instanceId, gi.public_id AS publicId, gi.gift_id AS giftId,
            gi.unique_number AS uniqueNumber, gi.is_collectible AS isCollectible,
            gi.metadata_json AS metadataJson,
            gi.created_at AS createdAt, gc.telegram_gift_id AS telegramGiftId,
            gc.slug, gc.name, gc.description, gc.image_url AS imageUrl,
            gc.animation_url AS animationUrl, gc.rarity,
            gc.telegram_upgrade_star_count AS telegramUpgradeStarCount,
            gc.attributes_json AS catalogAttributesJson
     FROM gift_instances gi JOIN gift_catalog gc ON gc.id = gi.gift_id
     WHERE gi.owner_user_id = ? AND gi.status = 'active'
     ORDER BY gi.created_at DESC`,
  ).bind(userId).all();
  return json({ gifts: (rows.results || []).map((item) => ({
    ...item,
    isCollectible: Boolean(item.isCollectible),
    metadata: safeJson(item.metadataJson),
    attributes: withCollectibleTemplates(safeJson(item.catalogAttributesJson), item.telegramUpgradeStarCount),
    metadataJson: undefined,
    catalogAttributesJson: undefined,
  })) });
}

async function purchase(request, env, user) {
  const body = await bodyJson(request);
  const giftId = parseId(body?.giftId);
  if (!giftId) return json({ error: "invalid_gift_id" }, 400);
  const gift = await env.DB.prepare(
    "SELECT id, price_pani_stars, is_collectible, json_extract(attributes_json, '$.flags.soldOut') AS telegram_sold_out, json_extract(attributes_json, '$.flags.auction') AS telegram_is_auction, telegram_remaining_count FROM gift_catalog WHERE id = ? AND is_active = 1 AND is_collectible = 0",
  ).bind(giftId).first();
  if (!gift) return json({ error: "gift_not_found" }, 404);
  if (gift.telegram_sold_out || gift.telegram_is_auction || gift.telegram_remaining_count === 0) {
    return json({ error: "gift_unavailable", message: "Этот подарок сейчас недоступен для покупки." }, 409);
  }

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
    const created = await env.DB.prepare(
      "SELECT id, public_id FROM gift_instances WHERE public_id = ? AND owner_user_id = ?"
    ).bind(instance, user.id).first();
    if (!created) return json({ error: "gift_creation_failed" }, 500);
    return json({
      ok: true,
      instanceId: created.id,
      publicId: created.public_id,
      wallet: await getWallet(user.id, env.DB)
    });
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
       WHERE id = ? AND owner_user_id = ? AND status = 'active'`,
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

function weightedChoice(items) {
  const valid = (items || []).filter((item) => item && !item.crafted);
  if (!valid.length) return null;
  const weights = valid.map((item) => {
    const rarity = item.rarity || {};
    const value = Number(rarity.permille ?? rarity.value ?? item.rarityPermille ?? 0);
    return Number.isFinite(value) && value > 0 ? value : 1;
  });
  const total = weights.reduce((sum, value) => sum + value, 0);
  const random = new Uint32Array(1);
  crypto.getRandomValues(random);
  let cursor = (random[0] / 0x100000000) * total;
  for (let i = 0; i < valid.length; i++) {
    cursor -= weights[i];
    if (cursor < 0) return valid[i];
  }
  return valid[valid.length - 1];
}

function chooseCollectibleAttributes(source) {
  const models = (source.models || []).filter((item) => !item.crafted);
  const patterns = source.patterns || [];
  const backdrops = source.backdrops || [];
  if (!models.length || !patterns.length || !backdrops.length) return null;
  return { model: weightedChoice(models), pattern: weightedChoice(patterns), backdrop: weightedChoice(backdrops) };
}

async function upgrade(request, env, user) {
  const body = await bodyJson(request);
  const instanceId = parseId(body?.instanceId);
  if (!instanceId) return json({ error: "invalid_instance_id" }, 400);
  const item = await env.DB.prepare(
    `SELECT gi.id, gi.gift_id, gi.is_collectible, gc.telegram_upgrade_star_count, gc.attributes_json
     FROM gift_instances gi JOIN gift_catalog gc ON gc.id = gi.gift_id
     WHERE gi.id = ? AND gi.owner_user_id = ? AND gi.status = 'active'`,
  ).bind(instanceId, user.id).first();
  if (!item) return json({ error: "gift_not_owned_or_unavailable" }, 404);
  if (item.is_collectible) return json({ error: "gift_already_collectible" }, 409);

  const selected = chooseCollectibleAttributes(withCollectibleTemplates(safeJson(item.attributes_json), item.telegram_upgrade_star_count));
  if (!selected) return json({
    error: "upgrade_attributes_unavailable",
    message: "Для подарка ещё не загружены варианты улучшения. Обнови каталог и попробуй позже.",
  }, 409);

  let cost = Number(item.telegram_upgrade_star_count || 0);
  if (!Number.isSafeInteger(cost) || cost <= 0) {
    const recipe = await env.DB.prepare(
      "SELECT cost_pani_stars FROM gift_upgrade_recipes WHERE input_gift_id = ? AND is_active = 1 LIMIT 1",
    ).bind(item.gift_id).first();
    cost = Number(recipe?.cost_pani_stars || 0);
  }
  if (!Number.isSafeInteger(cost) || cost <= 0) {
    return json({ error: "upgrade_unavailable", message: "Стоимость улучшения пока не загружена." }, 409);
  }

  const op = randomId();
  const serial = "PG-" + randomId(6).toUpperCase();
  const now = Math.floor(Date.now() / 1000);
  const metadata = JSON.stringify({ baseGiftId: item.gift_id, upgradedAt: now, attributes: selected });
  try {
    const results = await env.DB.batch([
      env.DB.prepare(
        `UPDATE gift_instances SET is_collectible = 1, unique_number = ?, metadata_json = ?,
         last_operation_id = ?, updated_at = ?
         WHERE id = ? AND owner_user_id = ? AND gift_id = ? AND status = 'active' AND is_collectible = 0`,
      ).bind(serial, metadata, op, now, instanceId, user.id, item.gift_id),
      env.DB.prepare(
        `INSERT INTO wallet_transactions (user_id, amount, type, description, operation_id, created_at)
         SELECT ?, ?, 'gift_upgrade', 'Улучшение подарка', ?, ?
         WHERE EXISTS (SELECT 1 FROM gift_instances WHERE id = ? AND last_operation_id = ?)`,
      ).bind(user.id, -cost, op, now, instanceId, op),
    ]);
    if (!results[0]?.meta?.changes) return json({ error: "upgrade_unavailable" }, 409);
    return json({ ok: true, uniqueNumber: serial, attributes: selected, costPaniStars: cost,
      wallet: await getWallet(user.id, env.DB) });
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


function constantTimeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string") return false;
  const left = new TextEncoder().encode(a);
  const right = new TextEncoder().encode(b);
  let diff = left.length ^ right.length;
  const size = Math.max(left.length, right.length);
  for (let i = 0; i < size; i++) diff |= (left[i] || 0) ^ (right[i] || 0);
  return diff === 0;
}

async function giftSticker(request, env) {
  const fileId = new URL(request.url).searchParams.get("file_id") || "";
  if (!fileId || fileId.length > 512 || !/^[A-Za-z0-9_-]+$/.test(fileId)) {
    return json({ error: "invalid_file_id" }, 400);
  }
  const token = env.TELEGRAM_BOT_TOKEN;
  if (!token) return json({ error: "gift_images_not_configured" }, 503);
  const api = "https://api.telegram.org/bot" + token;
  const fileResponse = await fetch(api + "/getFile", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ file_id: fileId }),
  });
  if (!fileResponse.ok) return json({ error: "telegram_file_lookup_failed" }, 502);
  const fileData = await fileResponse.json();
  const filePath = fileData?.ok ? fileData?.result?.file_path : null;
  if (!filePath || filePath.includes("..") || filePath.startsWith("/")) {
    return json({ error: "telegram_file_unavailable" }, 404);
  }
  const imageResponse = await fetch("https://api.telegram.org/file/bot" + token + "/" + filePath);
  if (!imageResponse.ok) return json({ error: "telegram_file_download_failed" }, 502);
  const contentType = imageResponse.headers.get("content-type") || "application/octet-stream";
  if (!/^image\/(webp|jpeg|png|gif)$/.test(contentType)) {
    return json({ error: "unsupported_sticker_preview", contentType }, 415);
  }
  const headers = new Headers({
    "content-type": contentType,
    "cache-control": "public, max-age=3600",
    "x-content-type-options": "nosniff",
  });
  return new Response(imageResponse.body, { status: 200, headers });
}

async function syncCatalog(request, env) {
  const expected = env.CATALOG_SYNC_TOKEN;
  const supplied = (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, "");
  if (!expected) return json({ error: "catalog_sync_not_configured" }, 503);
  if (!constantTimeEqual(supplied, expected)) return json({ error: "unauthorized" }, 401);
  const body = await bodyJson(request);
  const items = Array.isArray(body?.items) ? body.items : null;
  if (!items || items.length < 1 || items.length > 50) {
    return json({ error: "invalid_catalog_batch" }, 400);
  }
  const now = Math.floor(Date.now() / 1000);
  const statements = [];
  for (const item of items) {
    const giftId = String(item?.telegramGiftId || "");
    const name = typeof item?.name === "string" ? item.name.trim().slice(0, 120) : "";
    const price = Number(item?.telegramStarCount);
    const paniPrice = Number(item?.pricePaniStars);
    if (!/^[A-Za-z0-9_-]{1,128}$/.test(giftId) || !name ||
        !Number.isSafeInteger(price) || price < 0 ||
        !Number.isSafeInteger(paniPrice) || paniPrice < 0) {
      return json({ error: "invalid_catalog_item" }, 400);
    }
    const attributes = JSON.stringify(item.attributes || {});
    if (attributes.length > 180000) return json({ error: "gift_metadata_too_large" }, 413);
    const optionalInt = (value) => {
      if (value === null || value === undefined) return null;
      const number = Number(value);
      return Number.isSafeInteger(number) && number >= 0 ? number : null;
    };
    statements.push(env.DB.prepare(
      `INSERT INTO gift_catalog
       (telegram_gift_id, telegram_star_count, telegram_upgrade_star_count, telegram_total_count,
        telegram_remaining_count, telegram_unique_variant_count, sticker_file_id, slug, name,
        description, image_url, price_pani_stars, is_collectible, attributes_json, source,
        is_active, created_at, updated_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, 1, ?, ?)
       ON CONFLICT(telegram_gift_id) DO UPDATE SET
        telegram_star_count = excluded.telegram_star_count,
        telegram_upgrade_star_count = excluded.telegram_upgrade_star_count,
        telegram_total_count = excluded.telegram_total_count,
        telegram_remaining_count = excluded.telegram_remaining_count,
        telegram_unique_variant_count = excluded.telegram_unique_variant_count,
        sticker_file_id = COALESCE(excluded.sticker_file_id, gift_catalog.sticker_file_id),
        name = excluded.name, description = excluded.description,
        image_url = COALESCE(excluded.image_url, gift_catalog.image_url),
        price_pani_stars = excluded.price_pani_stars,
        attributes_json = json_patch(gift_catalog.attributes_json, excluded.attributes_json),
        source = excluded.source, is_active = 1, updated_at = excluded.updated_at`,
    ).bind(
      giftId, price, optionalInt(item.telegramUpgradeStarCount), optionalInt(item.telegramTotalCount),
      optionalInt(item.telegramRemainingCount), optionalInt(item.telegramUniqueVariantCount),
      typeof item.stickerFileId === "string" ? item.stickerFileId.slice(0, 512) : null,
      "telegram-gift-" + giftId, name, String(item.description || "").slice(0, 500),
      typeof item.imageUrl === "string" ? item.imageUrl.slice(0, 1000) : null,
      paniPrice, attributes,
      item.catalogSource === "telegram_mtproto" ? "telegram_mtproto" : "telegram_bot_api",
      now, now
    ));
  }
  await env.DB.batch(statements);
  return json({ ok: true, imported: items.length, syncedAt: now });
}

export async function handleGiftRequest(request, env) {
  const url = new URL(request.url);
  const path = url.pathname;
  if (request.method === "POST" && path === "/internal/catalog/sync") return await syncCatalog(request, env);
  if (request.method === "GET" && path === "/v1/gifts/sticker") return await giftSticker(request, env);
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
