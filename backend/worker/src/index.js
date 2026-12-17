import { handleGiftRequest } from "./gifts.js";
import { handleMessaging } from "./messaging.js";

const SESSION_TTL_SECONDS = 60 * 60 * 24 * 30;
const PBKDF2_ITERATIONS = 100000;
const encoder = new TextEncoder();

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
    },
  });
}

function base64url(bytes) {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function randomToken(size = 32) {
  const bytes = crypto.getRandomValues(new Uint8Array(size));
  return base64url(bytes);
}

async function sha256(value) {
  const digest = await crypto.subtle.digest("SHA-256", encoder.encode(value));
  return base64url(new Uint8Array(digest));
}

async function derivePassword(password, salt) {
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(password),
    "PBKDF2",
    false,
    ["deriveBits"],
  );
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", hash: "SHA-256", salt, iterations: PBKDF2_ITERATIONS },
    key,
    256,
  );
  return base64url(new Uint8Array(bits));
}

function decodeBase64url(value) {
  const normalized = value.replace(/-/g, "+").replace(/_/g, "/");
  const binary = atob(normalized);
  return Uint8Array.from(binary, (char) => char.charCodeAt(0));
}

function validUsername(value) {
  return typeof value === "string" &&
    /^[a-zA-Z0-9_]{3,24}$/.test(value);
}

function validPassword(value) {
  return typeof value === "string" && value.length >= 10 && value.length <= 128;
}

async function readJson(request) {
  try {
    return await request.json();
  } catch {
    return null;
  }
}

async function createSession(db, userId) {
  const token = randomToken();
  const tokenHash = await sha256(token);
  const now = Math.floor(Date.now() / 1000);
  await db.prepare(
    "INSERT INTO sessions (token_hash, user_id, expires_at, created_at) VALUES (?, ?, ?, ?)",
  ).bind(tokenHash, userId, now + SESSION_TTL_SECONDS, now).run();
  return token;
}

async function currentUser(request, db) {
  const header = request.headers.get("authorization") || "";
  const match = header.match(/^Bearer\s+([A-Za-z0-9_-]{30,})$/);
  if (!match) return null;

  const tokenHash = await sha256(match[1]);
  const now = Math.floor(Date.now() / 1000);
  const row = await db.prepare(
    `SELECT u.id, u.public_id, u.username, u.display_name, u.avatar_url,
            COALESCE(ue.premium_enabled, 1) AS premium_enabled
     FROM sessions s JOIN users u ON u.id = s.user_id
     LEFT JOIN user_entitlements ue ON ue.user_id = u.id
     WHERE s.token_hash = ? AND s.expires_at > ?`,
  ).bind(tokenHash, now).first();

  return row || null;
}

async function ensureAccountFeatures(db, userId, username) {
  const now = Math.floor(Date.now() / 1000);
  const normalized = String(username || "").toLowerCase();
  await db.batch([
    db.prepare(
      "INSERT OR IGNORE INTO wallets (user_id, balance, created_at, updated_at) VALUES (?, 0, ?, ?)",
    ).bind(userId, now, now),
    db.prepare(
      "INSERT OR IGNORE INTO user_entitlements (user_id, premium_enabled, created_at, updated_at) VALUES (?, 1, ?, ?)",
    ).bind(userId, now, now),
    db.prepare(
      `INSERT OR IGNORE INTO wallet_transactions
       (user_id, amount, type, description, operation_id, created_at)
       SELECT ?, 1000, 'test_grant', 'Стартовый тестовый баланс PaniStars', ?, ?
       WHERE NOT EXISTS (
         SELECT 1 FROM wallet_transactions WHERE user_id = ? AND type = 'test_grant'
       )`,
    ).bind(userId, `welcome:${userId}`, now, userId),
    db.prepare(
      `INSERT OR IGNORE INTO wallet_transactions
       (user_id, amount, type, description, operation_id, created_at)
       SELECT ?, 1000000 - balance, 'owner_test_grant',
              'Тестовый баланс владельца: 1 000 000 PaniStars', ?, ?
       FROM wallets
       WHERE user_id = ? AND ? = 'sexxy' AND balance < 1000000
         AND NOT EXISTS (
           SELECT 1 FROM wallet_transactions WHERE operation_id = ?
         )`,
    ).bind(userId, `sexxy-million:${userId}`, now, userId, normalized, `sexxy-million:${userId}`),
  ]);
}

async function handleDatabaseHealth(env) {
  try {
    if (!env.DB) return json({ ok: false, database: false, reason: "binding_missing" }, 503);
    const required = {
      users: ["id", "public_id", "username", "password_hash", "password_salt", "display_name", "avatar_url", "created_at"],
      sessions: ["token_hash", "user_id", "expires_at", "created_at"],
      wallets: ["user_id", "balance", "created_at", "updated_at"],
      wallet_transactions: ["id", "user_id", "amount", "type", "description", "operation_id", "created_at"],
      user_entitlements: ["user_id", "premium_enabled", "created_at", "updated_at"],
    };
    const tables = {};
    for (const [table, columns] of Object.entries(required)) {
      const result = await env.DB.prepare(`PRAGMA table_info(${table})`).all();
      const found = new Set((result.results || []).map((row) => row.name));
      tables[table] = Object.fromEntries(columns.map((column) => [column, found.has(column)]));
    }
    const ok = Object.values(tables).every((columns) => Object.values(columns).every(Boolean));
    return json({ ok, database: true, tables }, ok ? 200 : 503);
  } catch {
    return json({ ok: false, database: false, reason: "query_failed" }, 503);
  }
}

async function handleRegister(request, env) {
  let stage = "register_parse";
  try {
  const body = await readJson(request);
  if (!body || !validUsername(body.username) || !validPassword(body.password)) {
    return json({
      error: "invalid_input",
      message: "Логин: 3–24 символа (латиница, цифры, _). Пароль: 10–128 символов.",
    }, 400);
  }

  const username = body.username.toLowerCase();
  const displayName = typeof body.displayName === "string" && body.displayName.trim()
    ? body.displayName.trim().slice(0, 40)
    : username;

  stage = "register_password_hash";
  const salt = crypto.getRandomValues(new Uint8Array(16));
  const passwordHash = await derivePassword(body.password, salt);
  const saltText = base64url(salt);
  const now = Math.floor(Date.now() / 1000);

  // Generate a public identifier independently from the internal database key.
  let publicId;
  let inserted;
  for (let attempt = 0; attempt < 5; attempt++) {
    publicId = randomToken(9).replace(/[-_]/g, "").slice(0, 12).toUpperCase();
    try {
      stage = "register_insert_user";
      inserted = await env.DB.prepare(
        `INSERT INTO users (public_id, username, password_hash, password_salt, display_name, created_at)
         VALUES (?, ?, ?, ?, ?, ?)`,
      ).bind(publicId, username, passwordHash, saltText, displayName, now).run();
      break;
    } catch (error) {
      const existing = await env.DB.prepare(
        "SELECT id FROM users WHERE username = ?",
      ).bind(username).first();
      if (existing) {
        return json({ error: "username_taken", message: "Это имя пользователя уже занято." }, 409);
      }
      if (attempt === 4) throw error;
    }
  }

  if (!inserted?.meta?.last_row_id) {
    return json({ error: "registration_failed", message: "Не удалось создать аккаунт." }, 500);
  }

  stage = "register_account_features";
  await ensureAccountFeatures(env.DB, inserted.meta.last_row_id, username);

  stage = "register_create_session";
  const token = await createSession(env.DB, inserted.meta.last_row_id);
  return json({
    token,
    user: {
      id: publicId,
      username,
      displayName,
      avatarUrl: null,
      premium: true,
    },
  }, 201);
  } catch (error) {
    error.panigramStage = stage;
    throw error;
  }
}

async function handleLogin(request, env) {
  let stage = "login_parse";
  try {
  const body = await readJson(request);
  if (!body || typeof body.username !== "string" ||
      typeof body.password !== "string" || body.password.length > 128) {
    return json({ error: "invalid_input", message: "Проверь логин и пароль." }, 400);
  }

  const username = body.username.toLowerCase();
  stage = "login_select_user";
  const user = await env.DB.prepare(
    "SELECT id, public_id, username, password_hash, password_salt, display_name, avatar_url FROM users WHERE username = ?",
  ).bind(username).first();

  if (!user) {
    // Perform a comparable password derivation for unknown usernames.
    await derivePassword(body.password, crypto.getRandomValues(new Uint8Array(16)));
    return json({ error: "invalid_credentials", message: "Неверный логин или пароль." }, 401);
  }

  stage = "login_verify_password";
  const candidate = await derivePassword(body.password, decodeBase64url(user.password_salt));
  if (candidate !== user.password_hash) {
    return json({ error: "invalid_credentials", message: "Неверный логин или пароль." }, 401);
  }

  stage = "login_account_features";
  await ensureAccountFeatures(env.DB, user.id, user.username);

  stage = "login_create_session";
  const token = await createSession(env.DB, user.id);
  return json({
    token,
    user: {
      id: user.public_id,
      username: user.username,
      displayName: user.display_name,
      avatarUrl: user.avatar_url,
      premium: true,
    },
  });
  } catch (error) {
    error.panigramStage = stage;
    throw error;
  }
}

async function handleMe(request, env) {
  const user = await currentUser(request, env.DB);
  if (!user) return json({ error: "unauthorized", message: "Нужно войти в аккаунт." }, 401);
  return json({
    user: {
      id: user.public_id,
      username: user.username,
      displayName: user.display_name,
      avatarUrl: user.avatar_url,
      premium: Boolean(user.premium_enabled),
    },
  });
}

async function handleAppConfig(request, env) {
  const user = await currentUser(request, env.DB);
  if (!user) return json({ error: "unauthorized", message: "Нужно войти в PaniGram." }, 401);
  return json({
    configVersion: 1,
    minClientVersion: 1,
    locale: "ru",
    currency: { code: "PaniStars", displayName: "PaniStars", symbol: "★", minorUnits: 0 },
    homeDestination: "chats",
    features: {
      wallet: true, giftCatalog: true, giftUpgrades: true,
      messaging: true, directChats: true, groupChats: true,
      channels: false, globalChat: false
    },
    labels: {
      appName: "PaniGram", chats: "Чаты", contacts: "Контакты",
      settings: "Настройки", profile: "Профиль", wallet: "Кошелёк",
      gifts: "Подарки", currency: "PaniStars"
    }
  });
}

async function handleLogout(request, env) {
  const header = request.headers.get("authorization") || "";
  const match = header.match(/^Bearer\s+([A-Za-z0-9_-]{30,})$/);
  if (match) {
    const tokenHash = await sha256(match[1]);
    await env.DB.prepare("DELETE FROM sessions WHERE token_hash = ?").bind(tokenHash).run();
  }
  return json({ ok: true });
}



async function syncRegularGiftCatalog(env) {
  const token = env.TELEGRAM_BOT_TOKEN;
  if (!token) throw new Error("TELEGRAM_BOT_TOKEN is not configured");
  if (!env.CATALOG_SYNC_TOKEN) throw new Error("CATALOG_SYNC_TOKEN is not configured");

  const response = await fetch("https://api.telegram.org/bot" + token + "/getAvailableGifts", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: "{}",
  });
  if (!response.ok) throw new Error("Telegram getAvailableGifts HTTP " + response.status);
  const payload = await response.json();
  if (!payload?.ok || !Array.isArray(payload?.result?.gifts) || payload.result.gifts.length === 0) {
    throw new Error("Telegram returned an empty or invalid regular gift catalogue");
  }

  const apiUrl = "https://panigram-api.verulka1997.workers.dev";
  const items = payload.result.gifts.map((gift) => {
    const sticker = gift.sticker || {};
    const thumb = sticker.thumbnail || sticker.thumb || {};
    const fileId = thumb.file_id || sticker.file_id || "";
    const giftId = String(gift.id || "");
    const stars = Number(gift.star_count || 0);
    if (!giftId || !Number.isSafeInteger(stars) || stars < 0) {
      throw new Error("Telegram returned an invalid gift record");
    }
    const imageUrl = fileId
      ? apiUrl + "/v1/gifts/sticker?file_id=" + encodeURIComponent(fileId)
      : null;
    return {
      telegramGiftId: giftId,
      name: String(sticker.emoji || ("Подарок Telegram " + giftId.slice(0, 24))).slice(0, 120),
      description: "Обычный подарок Telegram. Базовая цена: " + stars + " Telegram Stars. В PaniGram покупается за PaniStars.",
      telegramStarCount: stars,
      pricePaniStars: stars,
      telegramUpgradeStarCount: gift.upgrade_star_count ?? null,
      telegramTotalCount: gift.total_count ?? null,
      telegramRemainingCount: gift.remaining_count ?? null,
      telegramUniqueVariantCount: gift.unique_gift_variant_count ?? null,
      stickerFileId: fileId || null,
      imageUrl,
      attributes: {
        catalogType: "regular",
        sticker: {
          emoji: sticker.emoji || null,
          setName: sticker.set_name || null,
          isAnimated: Boolean(sticker.is_animated),
          isVideo: Boolean(sticker.is_video),
        },
        background: gift.background || null,
        flags: {
          soldOut: gift.remaining_count === 0,
          auction: false,
          requirePremium: Boolean(gift.is_premium),
          limited: gift.total_count != null,
          hasColors: Boolean(gift.has_colors),
        },
      },
    };
  });

  for (let start = 0; start < items.length; start += 50) {
    const batch = items.slice(start, start + 50);
    const request = new Request("https://panigram-internal/internal/catalog/sync", {
      method: "POST",
      headers: {
        authorization: "Bearer " + env.CATALOG_SYNC_TOKEN,
        "content-type": "application/json",
      },
      body: JSON.stringify({ items: batch }),
    });
    const result = await handleGiftRequest(request, env);
    if (!result || !result.ok) {
      const detail = result ? await result.text() : "gift sync route unavailable";
      throw new Error("PaniGram gift catalogue sync failed: " + detail.slice(0, 300));
    }
  }
  console.log("Synced " + items.length + " regular Telegram gifts.");
}

export default {
  async scheduled(_controller, env, ctx) {
    ctx.waitUntil(syncRegularGiftCatalog(env));
  },
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204 });
    }

    const url = new URL(request.url);
    try {
      if (request.method === "GET" && url.pathname === "/health") {
        return json({ ok: true, service: "PaniGram API" });
      }
      if (request.method === "GET" && url.pathname === "/health/db") {
        return await handleDatabaseHealth(env);
      }
      if (request.method === "POST" && url.pathname === "/v1/auth/register") {
        return await handleRegister(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/auth/login") {
        return await handleLogin(request, env);
      }
      if (request.method === "GET" && url.pathname === "/v1/me") {
        return await handleMe(request, env);
      }
      if (request.method === "GET" && url.pathname === "/v1/app/config") {
        return await handleAppConfig(request, env);
      }
      if (request.method === "POST" && url.pathname === "/v1/auth/logout") {
        return await handleLogout(request, env);
      }
      const messagingResponse = await handleMessaging(request, env);
      if (messagingResponse) return messagingResponse;
      const giftResponse = await handleGiftRequest(request, env);
      if (giftResponse) return giftResponse;
      return json({ error: "not_found" }, 404);
    } catch (error) {
      console.error("PaniGram API error:", error);
      return json({
        error: "internal_error",
        message: `Внутренняя ошибка сервера. Этап: ${error?.panigramStage || "request_handler"}. Причина: ${error?.name || "Error"}: ${String(error?.message || "unknown").slice(0, 180)}`,
        stage: error?.panigramStage || "request_handler",
        diagnostic: `${error?.name || "Error"}: ${String(error?.message || "unknown").slice(0, 180)}`,
      }, 500);
    }
  },
};
