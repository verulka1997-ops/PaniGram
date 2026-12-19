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
    attributes: safeJson(item.attributesJson),
    attributesJson: undefined,
  })) });
}

async function collectibleCatalog(db) {
  const rows = await db.prepare(
    `SELECT id, telegram_gift_id AS telegramGiftId, telegram_star_count AS telegramStarCount,
            telegram_total_count AS telegramTotalCount, telegram_remaining_count AS telegramRemainingCount,
            sticker_file_id AS stickerFileId, slug, name, description,
            image_url AS imageUrl, animation_url AS animationUrl,
            price_pani_stars AS pricePaniStars, rarity,
            attributes_json AS attributesJson, source
     FROM gift_catalog WHERE is_active = 1 AND is_collectible = 1
     ORDER BY price_pani_stars, id`,
  ).all();
  return json({ items: (rows.results || []).map((item) => {
    const attributes = safeJson(item.attributesJson);
    return {
      ...item, isCollectible: true,
      uniqueNumber: attributes.uniqueNumber || attributes.serialNumber || null,
      uniqueSlug: attributes.uniqueSlug || item.slug,
      attributes, attributesJson: undefined,
    };
  }) });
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

async function inventory(user, db) {
  const userId = user.id;
  const rows = await db.prepare(
    `SELECT gi.id AS instanceId, gi.public_id AS publicId, gi.gift_id AS giftId,
            gi.unique_number AS uniqueNumber, gi.is_collectible AS isCollectible,
            gi.metadata_json AS metadataJson,
            gi.created_at AS createdAt, gc.telegram_gift_id AS telegramGiftId,
            gc.slug, gc.name, gc.description, gc.image_url AS imageUrl,
            gc.sticker_file_id AS stickerFileId, gc.animation_url AS animationUrl, gc.rarity,
            gc.telegram_upgrade_star_count AS telegramUpgradeStarCount,
            gc.attributes_json AS catalogAttributesJson
     FROM gift_instances gi JOIN gift_catalog gc ON gc.id = gi.gift_id
     WHERE gi.owner_user_id = ? AND gi.status = 'active'
     ORDER BY gi.created_at DESC`,
  ).bind(userId).all();
  return json({ gifts: (rows.results || []).map((item) => {
    const metadata = safeJson(item.metadataJson);
    const attributes = safeJson(item.catalogAttributesJson);
    const upgradePrice = Number(item.telegramUpgradeStarCount || 0);
    const models = Array.isArray(attributes.models) ? attributes.models.filter((x) => !x?.crafted) : [];
    const patterns = Array.isArray(attributes.patterns) ? attributes.patterns : [];
    const backdrops = Array.isArray(attributes.backdrops) ? attributes.backdrops : [];
    const isCollectible = Boolean(item.isCollectible);
    const convertStars = Number(metadata.convertStars || attributes.flags?.convertStars || 0);
    const convertibleUntil = Number(metadata.convertibleUntil || 0);
    return {
      ...item,
      isCollectible,
      canUpgrade: !isCollectible && !isNonUpgradeableBaseGift(item.name, item.slug) &&
        upgradePrice > 0 && models.length > 0 && patterns.length > 0 && backdrops.length > 0,
      upgradePricePaniStars: upgradePrice,
      canConvert: !isCollectible && convertStars > 0 && convertibleUntil > Math.floor(Date.now() / 1000),
      convertStarsPaniStars: convertStars,
      convertibleUntil,
      isSaved: metadata.isSaved === true,
      isPinned: metadata.isPinned === true,
      metadata,
      attributes: isCollectible && metadata.attributes ? metadata.attributes : attributes,
      metadataJson: undefined,
      catalogAttributesJson: undefined,
    };
  }) });
}

async function purchase(request, env, user, collectible = false) {
  const body = await bodyJson(request);
  const giftId = parseId(body?.giftId);
  if (!giftId) return json({ error: "invalid_gift_id" }, 400);
  const recipientPublicId = typeof body?.recipientPublicId === "string"
    ? body.recipientPublicId.trim().toUpperCase() : "";
  const giftMessage = typeof body?.giftMessage === "string" ? body.giftMessage.trim().slice(0, 256) : "";
  let ownerId = user.id;
  let recipient = null;
  if (recipientPublicId) {
    if (!/^[A-Z0-9]{8,20}$/.test(recipientPublicId)) return json({ error: "invalid_recipient_id" }, 400);
    recipient = await env.DB.prepare("SELECT id, public_id FROM users WHERE public_id = ?")
      .bind(recipientPublicId).first();
    if (!recipient) return json({ error: "recipient_not_found" }, 404);
    if (recipient.id === user.id) return json({ error: "cannot_gift_to_self", message: "Чтобы купить подарок себе, выбери «Купить себе»." }, 400);
    ownerId = recipient.id;
  }
  const gift = await env.DB.prepare(
    `SELECT id, slug, attributes_json, price_pani_stars, is_collectible,
            telegram_upgrade_star_count,
            json_extract(attributes_json, '$.flags.soldOut') AS telegram_sold_out,
            json_extract(attributes_json, '$.flags.auction') AS telegram_is_auction,
            telegram_remaining_count
     FROM gift_catalog WHERE id = ? AND is_active = 1 AND is_collectible = ?`,
  ).bind(giftId, collectible ? 1 : 0).first();
  if (!gift) return json({ error: "gift_not_found" }, 404);
  if (gift.telegram_sold_out || gift.telegram_is_auction || gift.telegram_remaining_count === 0) {
    return json({ error: "gift_unavailable", message: "Этот подарок сейчас недоступен для покупки." }, 409);
  }
  if (!Number.isSafeInteger(gift.price_pani_stars) || gift.price_pani_stars <= 0) {
    return json({ error: "gift_price_unavailable", message: "Покупка пока недоступна: цена не импортирована." }, 409);
  }
  const catalogMetadata = safeJson(gift.attributes_json);
  const requestedPrepay = body?.prepayUpgrade === true;
  if (requestedPrepay && (!recipient || collectible)) {
    return json({ error: "prepaid_upgrade_requires_regular_gift_recipient" }, 400);
  }
  const upgradePrice = Number(gift.telegram_upgrade_star_count || 0);
  const upgradeTemplatesReady =
    Array.isArray(catalogMetadata.models) && catalogMetadata.models.some((item) => item && !item.crafted) &&
    Array.isArray(catalogMetadata.patterns) && catalogMetadata.patterns.length > 0 &&
    Array.isArray(catalogMetadata.backdrops) && catalogMetadata.backdrops.length > 0;
  if (requestedPrepay && (!Number.isSafeInteger(upgradePrice) || upgradePrice <= 0 || !upgradeTemplatesReady)) {
    return json({ error: "prepaid_upgrade_unavailable", message: "Для этого подарка пока не загружены все данные улучшения." }, 409);
  }
  const prepayUpgrade = requestedPrepay;
  const totalCost = gift.price_pani_stars + (prepayUpgrade ? upgradePrice : 0);
  if (!Number.isSafeInteger(totalCost) || totalCost <= 0) {
    return json({ error: "gift_price_unavailable" }, 409);
  }
  const now = Math.floor(Date.now() / 1000);
  const op = randomId();
  const instance = randomId();
  const serial = collectible
    ? String(catalogMetadata.uniqueNumber || catalogMetadata.serialNumber || gift.slug || "")
    : null;
  if (collectible && !serial) return json({ error: "collectible_serial_missing" }, 409);
  try {
    const statements = [
      env.DB.prepare(
        `INSERT INTO gift_instances
         (public_id, gift_id, owner_user_id, unique_number, is_collectible, metadata_json,
          creation_operation_id, created_at, updated_at)
         SELECT ?, id, ?, ?, is_collectible, ?,
           ?, ?, ?
         FROM gift_catalog WHERE id = ? AND is_active = 1 AND is_collectible = ?
           AND (? = 0 OR NOT EXISTS (
             SELECT 1 FROM gift_instances WHERE gift_id = gift_catalog.id
               AND status = 'active' AND is_collectible = 1
           ))`,
      ).bind(instance, ownerId, serial, JSON.stringify({
        ...safeJson(gift.attributes_json),
        ...(Number(safeJson(gift.attributes_json).flags?.convertStars || 0) > 0 &&
            Number(safeJson(gift.attributes_json).flags?.convertPeriodMaxSeconds || 0) > 0
          ? { convertStars: Number(safeJson(gift.attributes_json).flags.convertStars),
              convertibleUntil: now + Number(safeJson(gift.attributes_json).flags.convertPeriodMaxSeconds) }
          : {}),
        ...(recipient ? { giftedBy: user.public_id, giftMessage } : {}),
        ...(prepayUpgrade ? {
          prepaidUpgrade: true,
          prepaidUpgradeAmount: upgradePrice,
          prepaidUpgradeBy: user.public_id,
        } : {}),
      }), op, now, now, giftId, collectible ? 1 : 0, collectible ? 1 : 0),
      env.DB.prepare(
        `INSERT INTO wallet_transactions (user_id, amount, type, description, operation_id, created_at)
         SELECT ?, ?, ?, ?, ?, ?
         WHERE EXISTS (SELECT 1 FROM gift_instances WHERE creation_operation_id = ? AND owner_user_id = ?)`,
      ).bind(user.id, -totalCost,
        collectible ? "collectible_purchase" : (prepayUpgrade ? "gift_purchase_prepaid_upgrade" : "gift_purchase"),
        recipient ? ("Покупка подарка для " + recipient.public_id + (prepayUpgrade ? " с предоплаченным улучшением" : "")) : (collectible ? "Покупка коллекционного подарка" : "Покупка обычного подарка"),
        op, now, op, ownerId),
    ];
    if (recipient) {
      statements.push(env.DB.prepare(
        `INSERT INTO gift_transfers (instance_id, from_user_id, to_user_id, operation_id, created_at)
         SELECT id, ?, ?, ?, ? FROM gift_instances
         WHERE public_id = ? AND owner_user_id = ? AND creation_operation_id = ?`,
      ).bind(user.id, ownerId, op, now, instance, ownerId, op));
    }
    const results = await env.DB.batch(statements);
    if (!results[0]?.meta?.changes) {
      return json({ error: collectible ? "collectible_already_owned" : "gift_unavailable" }, 409);
    }
    const created = await env.DB.prepare(
      "SELECT id, public_id, unique_number FROM gift_instances WHERE public_id = ? AND owner_user_id = ?",
    ).bind(instance, ownerId).first();
    if (!created) return json({ error: "gift_creation_failed" }, 500);
    return json({ ok: true, instanceId: created.id, publicId: created.public_id,
      uniqueNumber: created.unique_number, gifted: Boolean(recipient),
      recipientPublicId: recipient?.public_id || null, prepaidUpgrade: prepayUpgrade,
      totalCostPaniStars: totalCost, wallet: await getWallet(user.id, env.DB) });
  } catch (error) {
    if (String(error?.message || error).includes("insufficient_pani_stars")) {
      return json({ error: "insufficient_pani_stars", message: "Недостаточно PaniStars." }, 409);
    }
    throw error;
  }
}

function randomIndex(max) {
  if (!Number.isSafeInteger(max) || max <= 0) throw new Error("invalid_random_range");
  const range = 0x100000000;
  const limit = Math.floor(range / max) * max;
  const value = new Uint32Array(1);
  do { crypto.getRandomValues(value); } while (value[0] >= limit);
  return value[0] % max;
}

function randomAttribute(items) {
  const rawWeights = items.map((item) =>
    item?.rarity_permille ?? item?.rarityPermille
  );
  const weights = rawWeights.map(Number);
  const hasRarityWeights = rawWeights.every((weight) => weight !== undefined &&
    weight !== null && Number.isSafeInteger(Number(weight)) && Number(weight) >= 0
  ) && weights.some((weight) => weight > 0);
  if (!hasRarityWeights) return items[randomIndex(items.length)];

  const total = weights.reduce((sum, weight) => sum + weight, 0);
  if (!Number.isSafeInteger(total) || total <= 0) {
    return items[randomIndex(items.length)];
  }
  let roll = randomIndex(total);
  for (let index = 0; index < items.length; index++) {
    roll -= weights[index];
    if (roll < 0) return items[index];
  }
  return items[items.length - 1];
}

function isNonUpgradeableBaseGift(name, slug) {
  const value = (String(name || "") + " " + String(slug || ""))
    .toLowerCase().replace(/[._-]+/g, " ").replace(/\\s+/g, " ").trim();
  const blocked = [
    "rose", "heart", "teddy bear", "diamond", "ring",
    "роза", "сердце", "плюшевый мишка", "бриллиант", "кольцо",
  ];
  return blocked.some((term) => value === term || value.includes(" " + term) ||
    value.startsWith(term + " ") || value.endsWith(" " + term));
}

async function upgradeGift(request, env, user) {
  const body = await bodyJson(request);
  const instanceId = parseId(body?.instanceId);
  if (!instanceId) return json({ error: "invalid_instance_id" }, 400);
  const gift = await env.DB.prepare(
    `SELECT gi.id, gi.gift_id, gi.metadata_json, gi.is_collectible,
            gc.name, gc.slug, gc.telegram_upgrade_star_count, gc.attributes_json
     FROM gift_instances gi JOIN gift_catalog gc ON gc.id = gi.gift_id
     WHERE gi.id = ? AND gi.owner_user_id = ? AND gi.status = 'active'`,
  ).bind(instanceId, user.id).first();
  if (!gift) return json({ error: "gift_not_found_or_not_owned" }, 404);
  if (gift.is_collectible) return json({ error: "already_collectible" }, 409);
  if (isNonUpgradeableBaseGift(gift.name, gift.slug)) {
    return json({ error: "gift_not_upgradeable", message: "Этот обычный подарок нельзя улучшить." }, 409);
  }
  const originalMetadata = safeJson(gift.metadata_json);
  const upgradePrepaid = originalMetadata.prepaidUpgrade === true;
  const catalogUpgradeCost = Number(gift.telegram_upgrade_star_count || 0);
  if (!Number.isSafeInteger(catalogUpgradeCost) || catalogUpgradeCost <= 0) {
    return json({ error: "gift_not_upgradeable", message: "Для этого подарка Telegram не предусмотрено улучшение." }, 409);
  }
  const cost = upgradePrepaid ? 0 : catalogUpgradeCost;
  const catalogAttributes = safeJson(gift.attributes_json);
  const models = (Array.isArray(catalogAttributes.models) ? catalogAttributes.models : [])
    .filter((item) => item && !item.crafted);
  const patterns = Array.isArray(catalogAttributes.patterns) ? catalogAttributes.patterns : [];
  const backdrops = Array.isArray(catalogAttributes.backdrops) ? catalogAttributes.backdrops : [];
  if (!models.length || !patterns.length || !backdrops.length) {
    return json({ error: "upgrade_templates_unavailable", message: "Шаблоны улучшения ещё не загружены. Подарок не изменён." }, 409);
  }
  // The server, not the client, determines collectible attributes. Telegram's
  // rarity_permille values are preserved by the catalogue importer and used as
  // weights. Older catalogue rows without rarity data use a uniform fallback.
  const chosen = {
    model: randomAttribute(models),
    pattern: randomAttribute(patterns),
    backdrop: randomAttribute(backdrops),
  };
  const keepOriginalDetails = body?.keepOriginalDetails === true;
  const uniqueNumber = "PG-" + randomId(7).toUpperCase();
  const operation = randomId();
  const now = Math.floor(Date.now() / 1000);
  const metadata = {
    ...originalMetadata,
    isCollectible: true,
    upgradeSource: "panigram_internal_upgrade",
    upgradedAt: now,
    attributes: chosen,
    serialNumber: uniqueNumber,
    originalDetails: keepOriginalDetails
      ? (originalMetadata.originalDetails || { giftName: gift.name, kept: true })
      : null,
    prepaidUpgrade: false,
    ...(upgradePrepaid ? { prepaidUpgradeConsumedAt: now } : {}),
  };
  const results = await env.DB.batch([
    env.DB.prepare(
      "UPDATE gift_instances SET is_collectible = 1, unique_number = ?, metadata_json = ?, " +
      "last_operation_id = ?, updated_at = ? WHERE id = ? AND owner_user_id = ? " +
      "AND status = 'active' AND is_collectible = 0 AND EXISTS (" +
      "SELECT 1 FROM gift_catalog gc WHERE gc.id = gift_instances.gift_id " +
      "AND COALESCE(gc.telegram_upgrade_star_count, 0) = ? " +
      "AND COALESCE(json_extract(gift_instances.metadata_json, '$.prepaidUpgrade'), 0) = ?)",
    ).bind(uniqueNumber, JSON.stringify(metadata), operation, now, instanceId, user.id,
      catalogUpgradeCost, upgradePrepaid ? 1 : 0),
    env.DB.prepare(
      `INSERT INTO wallet_transactions (user_id, amount, type, description, operation_id, created_at)
       SELECT ?, ?, 'gift_upgrade', 'Улучшение подарка до коллекционного', ?, ?
       WHERE ? > 0 AND EXISTS (
         SELECT 1 FROM gift_instances
         WHERE id = ? AND owner_user_id = ? AND last_operation_id = ? AND is_collectible = 1
       )`,
    ).bind(user.id, -cost, operation, now, cost, instanceId, user.id, operation),
  ]);
  if (!results[0]?.meta?.changes) return json({ error: "gift_not_upgradeable_or_already_changed" }, 409);
  return json({
    ok: true,
    gift: { instanceId, isCollectible: true, uniqueNumber, attributes: chosen, originalDetailsKept: keepOriginalDetails },
    upgradeCostPaniStars: cost,
    upgradePrepaid,
    wallet: await getWallet(user.id, env.DB),
  });
}

async function profileGifts(db, publicId) {
  const id = typeof publicId === "string" ? publicId.trim().toUpperCase() : "";
  if (!/^[A-Z0-9]{8,20}$/.test(id)) return json({ error: "invalid_public_id" }, 400);
  const rows = await db.prepare(
    `SELECT gi.public_id AS publicId, gi.unique_number AS uniqueNumber,
            gi.is_collectible AS isCollectible, gi.metadata_json AS metadataJson,
            gi.created_at AS createdAt, gc.name, gc.slug, gc.description,
            gc.image_url AS imageUrl, gc.sticker_file_id AS stickerFileId,
            gc.animation_url AS animationUrl
     FROM gift_instances gi JOIN gift_catalog gc ON gc.id = gi.gift_id
     JOIN users u ON u.id = gi.owner_user_id
     WHERE u.public_id = ? AND gi.status = 'active'
       AND json_extract(gi.metadata_json, '$.isSaved') = 1
     ORDER BY json_extract(gi.metadata_json, '$.isPinned') DESC, gi.created_at DESC`,
  ).bind(id).all();
  return json({ publicId: id, gifts: (rows.results || []).map((item) => ({
    ...item, isCollectible: Boolean(item.isCollectible), metadata: safeJson(item.metadataJson),
    metadataJson: undefined,
  })) });
}

async function updateGiftProfileState(request, env, user) {
  const body = await bodyJson(request);
  const instanceId = parseId(body?.instanceId);
  if (!instanceId) return json({ error: "invalid_instance_id" }, 400);
  const saved = body?.saved === true;
  const pinned = saved && body?.pinned === true;
  const now = Math.floor(Date.now() / 1000);
  const result = await env.DB.prepare(
    `UPDATE gift_instances SET metadata_json = json_set(
       metadata_json, '$.isSaved', json(?), '$.isPinned', json(?)
     ), updated_at = ?
     WHERE id = ? AND owner_user_id = ? AND status = 'active'`,
  ).bind(saved ? "true" : "false", pinned ? "true" : "false", now, instanceId, user.id).run();
  if (!result?.meta?.changes) return json({ error: "gift_not_found_or_not_owned" }, 404);
  return json({ ok: true, isSaved: saved, isPinned: pinned });
}

async function convertGift(request, env, user) {
  const body = await bodyJson(request);
  const instanceId = parseId(body?.instanceId);
  if (!instanceId) return json({ error: "invalid_instance_id" }, 400);
  const gift = await env.DB.prepare(
    `SELECT id, metadata_json, is_collectible FROM gift_instances
     WHERE id = ? AND owner_user_id = ? AND status = 'active'`,
  ).bind(instanceId, user.id).first();
  if (!gift) return json({ error: "gift_not_found_or_not_owned" }, 404);
  if (gift.is_collectible) return json({ error: "collectible_cannot_convert" }, 409);
  const metadata = safeJson(gift.metadata_json);
  const amount = Number(metadata.convertStars || 0);
  const until = Number(metadata.convertibleUntil || 0);
  const now = Math.floor(Date.now() / 1000);
  if (!Number.isSafeInteger(amount) || amount <= 0 || until <= now) {
    return json({ error: "gift_conversion_unavailable", message: "Срок конвертации истёк или Telegram не разрешает обмен этого подарка." }, 409);
  }
  const operation = randomId();
  const results = await env.DB.batch([
    env.DB.prepare(
      `UPDATE gift_instances SET status = 'consumed', consumed_by_operation = ?,
         last_operation_id = ?, updated_at = ?
       WHERE id = ? AND owner_user_id = ? AND status = 'active' AND is_collectible = 0
         AND CAST(json_extract(metadata_json, '$.convertStars') AS INTEGER) = ?
         AND CAST(json_extract(metadata_json, '$.convertibleUntil') AS INTEGER) > ?`,
    ).bind(operation, operation, now, instanceId, user.id, amount, now),
    env.DB.prepare(
      `INSERT INTO wallet_transactions (user_id, amount, type, description, operation_id, created_at)
       SELECT ?, ?, 'gift_conversion', 'Обмен подарка на PaniStars', ?, ?
       WHERE EXISTS (
         SELECT 1 FROM gift_instances WHERE id = ? AND owner_user_id = ?
           AND status = 'consumed' AND consumed_by_operation = ?
       )`,
    ).bind(user.id, amount, operation, now, instanceId, user.id, operation),
  ]);
  if (!results[0]?.meta?.changes) return json({ error: "gift_conversion_unavailable" }, 409);
  return json({ ok: true, convertedPaniStars: amount, wallet: await getWallet(user.id, env.DB) });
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

async function importGiftAsset(fileId, slug, env) {
  if (!fileId) return null;
  const token = env.TELEGRAM_BOT_TOKEN;
  if (!token) throw new Error("gift_asset_import_not_configured");
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(String(fileId)));
  const key = Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
  const existing = await env.DB.prepare("SELECT asset_key FROM gift_assets WHERE asset_key = ?").bind(key).first();
  if (existing) return { url: "/v1/gifts/assets/" + key };
  const api = "https://api.telegram.org/bot" + token;
  const fileResponse = await fetch(api + "/getFile", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ file_id: fileId }),
  });
  if (!fileResponse.ok) throw new Error("gift_asset_file_lookup_failed");
  const fileData = await fileResponse.json();
  const filePath = fileData?.ok ? fileData?.result?.file_path : null;
  if (!filePath || filePath.includes("..") || filePath.startsWith("/")) throw new Error("gift_asset_file_unavailable");
  const imageResponse = await fetch("https://api.telegram.org/file/bot" + token + "/" + filePath);
  if (!imageResponse.ok) throw new Error("gift_asset_download_failed");
  const contentType = (imageResponse.headers.get("content-type") || "").split(";")[0].trim().toLowerCase();
  if (!/^image\/(webp|jpeg|png|gif)$/.test(contentType)) throw new Error("unsupported_gift_asset_type");
  const bytes = new Uint8Array(await imageResponse.arrayBuffer());
  // D1 is the no-card storage fallback. Keep each image comfortably below SQLite's row limit.
  if (!bytes.byteLength || bytes.byteLength > 900 * 1024) throw new Error("gift_asset_size_out_of_range");
  await env.DB.prepare(
    "INSERT OR IGNORE INTO gift_assets (asset_key, content_type, data, source_slug, created_at) VALUES (?, ?, ?, ?, ?)"
  ).bind(key, contentType, bytes, String(slug || "").slice(0, 128), Math.floor(Date.now() / 1000)).run();
  return { url: "/v1/gifts/assets/" + key };
}

async function serveGiftAsset(request, env) {
  const key = new URL(request.url).pathname.split("/").pop() || "";
  if (!/^[a-f0-9]{64}$/.test(key)) return json({ error: "invalid_asset_key" }, 400);
  const asset = await env.DB.prepare(
    "SELECT content_type, data FROM gift_assets WHERE asset_key = ?"
  ).bind(key).first();
  if (!asset?.data) return json({ error: "gift_asset_not_found" }, 404);
  return new Response(asset.data, {
    status: 200,
    headers: {
      "content-type": asset.content_type,
      "cache-control": "public, max-age=31536000, immutable",
      "x-content-type-options": "nosniff",
    },
  });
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
    let importedAsset = null;
    try {
      importedAsset = await importGiftAsset(
        typeof item.stickerFileId === "string" ? item.stickerFileId.slice(0, 512) : "",
        item.slug || giftId,
        env
      );
    } catch (error) {
      // A single unsupported/oversized sticker must not block importing the whole gift catalogue.
      console.warn("Gift preview import skipped:", String(item.slug || giftId), String(error?.message || error));
    }
    const storedImageUrl = importedAsset?.url ||
      (typeof item.imageUrl === "string" ? item.imageUrl.slice(0, 1000) : null);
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
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?)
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
        is_collectible = excluded.is_collectible,
        attributes_json = json_patch(gift_catalog.attributes_json, excluded.attributes_json),
        source = excluded.source, is_active = 1, updated_at = excluded.updated_at`,
    ).bind(
      giftId, price, optionalInt(item.telegramUpgradeStarCount), optionalInt(item.telegramTotalCount),
      optionalInt(item.telegramRemainingCount), optionalInt(item.telegramUniqueVariantCount),
      typeof item.stickerFileId === "string" ? item.stickerFileId.slice(0, 512) : null,
      String(item.slug || ("telegram-gift-" + giftId)).slice(0, 128), name, String(item.description || "").slice(0, 500),
      storedImageUrl,
      paniPrice, item.isCollectible === true ? 1 : 0, attributes,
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
  if (request.method === "GET" && path.startsWith("/v1/gifts/assets/")) return await serveGiftAsset(request, env);
  if (request.method === "GET" && path === "/v1/gifts/catalog") return await catalog(env.DB);
  if (request.method === "GET" && path === "/v1/gifts/collectibles") return await collectibleCatalog(env.DB);
  if (request.method === "GET" && path === "/v1/gifts/recipes") return await recipes(env.DB);
  if (request.method === "GET" && path === "/v1/gifts/profile") {
    return await profileGifts(env.DB, url.searchParams.get("publicId"));
  }
  if (!path.startsWith("/v1/wallet") && !path.startsWith("/v1/gifts/")) return null;

  const auth = await requireUser(request, env);
  if (auth.response) return auth.response;
  const user = auth.user;

  if (request.method === "GET" && path === "/v1/wallet") return await walletResponse(user.id, env.DB);
  if (request.method === "GET" && path === "/v1/gifts/inventory") return await inventory(user, env.DB);
  if (request.method === "POST" && path === "/v1/gifts/purchase") return await purchase(request, env, user, false);
  if (request.method === "POST" && path === "/v1/gifts/collectibles/purchase") return await purchase(request, env, user, true);
  if (request.method === "POST" && path === "/v1/gifts/transfer") return await transfer(request, env, user);
  if (request.method === "POST" && path === "/v1/gifts/upgrade") return await upgradeGift(request, env, user);
  if (request.method === "POST" && path === "/v1/gifts/convert") return await convertGift(request, env, user);
  if (request.method === "POST" && path === "/v1/gifts/profile-state") return await updateGiftProfileState(request, env, user);
  if (request.method === "POST" && path === "/v1/gifts/craft") return await craft(request, env, user);
  return json({ error: "not_found" }, 404);
}
