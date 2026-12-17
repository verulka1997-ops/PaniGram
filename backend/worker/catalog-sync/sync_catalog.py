#!/usr/bin/env python3
"""Import Telegram gift types and, when available, collectible upgrade templates.

A bot MTProto authorization can read the base gift catalogue. Telegram currently
restricts getStarGiftUpgradeAttributes to user authorizations, so full model /
pattern / backdrop templates require an optional dedicated reader session.
"""
from __future__ import annotations

import asyncio
import json
import os
import sys
import urllib.request
from typing import Any

from pyrogram import Client, raw


def serialize(value: Any) -> Any:
    if value is None or isinstance(value, (str, int, float, bool)):
        return value
    if isinstance(value, (list, tuple, set)):
        return [serialize(x) for x in value]
    if isinstance(value, dict):
        return {str(k): serialize(v) for k, v in value.items()}
    method = getattr(value, "to_dict", None)
    if callable(method):
        try:
            return serialize(method())
        except Exception:
            pass
    fields: dict[str, Any] = {}
    source = getattr(value, "__dict__", None)
    if isinstance(source, dict):
        fields.update(source)
    for cls in type(value).__mro__:
        slots = getattr(cls, "__slots__", ())
        if isinstance(slots, str):
            slots = (slots,)
        for key in slots:
            if isinstance(key, str) and not key.startswith("_") and hasattr(value, key):
                try:
                    fields.setdefault(key, getattr(value, key))
                except Exception:
                    pass
    return {k: serialize(v) for k, v in fields.items()
            if not k.startswith("_") and not callable(v)} or {"type": type(value).__name__}


def kind_of(attribute: Any) -> str | None:
    name = type(attribute).__name__.lower()
    if "model" in name:
        return "models"
    if "pattern" in name:
        return "patterns"
    if "backdrop" in name:
        return "backdrops"
    return None


def value(obj: Any, key: str, default: Any = None) -> Any:
    return obj.get(key, default) if isinstance(obj, dict) else getattr(obj, key, default)


def sticker_alt(sticker: Any) -> str:
    for attr in value(sticker, "attributes", []) or []:
        alt = value(attr, "alt")
        if alt:
            return str(alt)
    return ""


def make_item(gift: Any, upgrade_attributes: list[Any], convert_period_max: int = 0) -> dict[str, Any]:
    gift_id = str(value(gift, "id", ""))
    stars = int(value(gift, "stars", value(gift, "star_count", 0)) or 0)
    sticker = value(gift, "sticker")
    title = value(gift, "title")
    name = str(title or sticker_alt(sticker) or f"Подарок Telegram #{gift_id}")[:120]
    groups: dict[str, list[Any]] = {}
    for attr in upgrade_attributes:
        kind = kind_of(attr)
        if kind:
            groups.setdefault(kind, []).append(serialize(attr))
    flags = {
        "soldOut": bool(value(gift, "sold_out", False)),
        "auction": bool(value(gift, "auction", False)),
        "limited": bool(value(gift, "limited", value(gift, "total_count") is not None)),
        "birthday": bool(value(gift, "birthday", False)),
        "requirePremium": bool(value(gift, "require_premium", value(gift, "is_premium", False))),
        "peerColorAvailable": bool(value(gift, "peer_color_available", value(gift, "has_colors", False))),
        "convertStars": int(getattr(gift, "convert_stars", 0) or 0),
        "convertPeriodMaxSeconds": max(0, int(convert_period_max or 0)),
    }
    return {
        "telegramGiftId": gift_id,
        "name": name,
        "description": f"Оригинальный подарок Telegram. Базовая цена: {stars} Telegram Stars.",
        "telegramStarCount": stars,
        "pricePaniStars": stars,
        "telegramUpgradeStarCount": value(gift, "upgrade_stars", value(gift, "upgrade_star_count")),
        "telegramTotalCount": value(gift, "availability_total", value(gift, "total_count")),
        "telegramRemainingCount": value(gift, "availability_remains", value(gift, "remaining_count")),
        "telegramUniqueVariantCount": value(gift, "upgrade_variants", value(gift, "unique_gift_variant_count")),
        "telegramSoldOut": flags["soldOut"] or value(gift, "remaining_count") == 0,
        "telegramIsAuction": flags["auction"],
        "telegramRequirePremium": flags["requirePremium"] or bool(value(gift, "is_premium", False)),
        # Do not erase a preview imported earlier through the Bot API.
        "imageUrl": None,
        "stickerFileId": value(sticker, "file_id"),
        "catalogSource": "telegram_mtproto" if not isinstance(gift, dict) else "telegram_bot_api",
        "attributes": {**groups, "sticker": serialize(sticker),
                       "background": serialize(getattr(gift, "background", None)),
                       "flags": flags},
    }


def post_batch(api_url: str, token: str, items: list[dict[str, Any]]) -> None:
    payload = json.dumps({"items": items}, ensure_ascii=False).encode("utf-8")
    req = urllib.request.Request(
        api_url.rstrip("/") + "/internal/catalog/sync", data=payload,
        headers={"Authorization": "Bearer " + token,
                 "Content-Type": "application/json; charset=utf-8",
                 "User-Agent": "PaniGram-Gift-Catalog-Sync/2.0"},
        method="POST")
    with urllib.request.urlopen(req, timeout=60) as response:
        result = json.loads(response.read().decode("utf-8"))
        if response.status >= 300 or not result.get("ok"):
            raise RuntimeError(f"Catalog sync failed: HTTP {response.status}: {result}")
        print(f"Imported {result.get('imported', 0)} gifts.")


async def read_attributes(client: Client, gift_id: int) -> list[Any]:
    try:
        result = await client.invoke(
            raw.functions.payments.GetStarGiftUpgradeAttributes(gift_id=gift_id))
        return list(getattr(result, "attributes", []) or [])
    except Exception as error:
        print(f"Upgrade templates unavailable for {gift_id}: {type(error).__name__}")
        return []


def get_available_gifts(token: str) -> list[dict[str, Any]]:
    request = urllib.request.Request(
        "https://api.telegram.org/bot" + token + "/getAvailableGifts",
        headers={"User-Agent": "PaniGram-Gift-Catalog-Sync/2.1"},
        method="GET")
    with urllib.request.urlopen(request, timeout=60) as response:
        payload = json.loads(response.read().decode("utf-8"))
    if not payload.get("ok"):
        raise RuntimeError("Telegram Bot API getAvailableGifts failed: " +
                           str(payload.get("description", "unknown error")))
    return list((payload.get("result") or {}).get("gifts") or [])


async def main() -> None:
    required = ("TELEGRAM_BOT_TOKEN", "PANIGRAM_API_URL", "CATALOG_SYNC_TOKEN")
    missing = [key for key in required if not os.environ.get(key)]
    if missing:
        raise RuntimeError("Missing environment variables: " + ", ".join(missing))

    token = os.environ["TELEGRAM_BOT_TOKEN"]
    api_id_raw = os.environ.get("TG_API_ID", "").strip()
    api_hash = os.environ.get("TG_API_HASH", "").strip()
    gifts: list[Any] = []
    convert_period_max = 0
    bot_context = None
    bot_client = None

    # MTProto returns the broad user gift catalogue. It is preferred when the
    # optional API ID/hash are configured; Bot API is the no-extra-credentials fallback.
    if api_id_raw and api_hash:
        try:
            bot_context = Client(
                "panigram-gift-bot-reader", api_id=int(api_id_raw),
                api_hash=api_hash, bot_token=token, in_memory=True)
            bot_client = await bot_context.__aenter__()
            response = await bot_client.invoke(raw.functions.payments.GetStarGifts(hash=0))
            gifts = list(getattr(response, "gifts", []) or [])
            try:
                config = await bot_client.invoke(raw.functions.help.GetConfig())
                convert_period_max = int(getattr(config, "stargifts_convert_period_max", 0) or 0)
            except Exception as error:
                print(f"Gift conversion period unavailable: {type(error).__name__}")
        except Exception as error:
            print(f"MTProto bot catalogue unavailable; falling back to Bot API: {type(error).__name__}")
            if bot_context:
                try:
                    await bot_context.__aexit__(None, None, None)
                except Exception:
                    pass
                bot_context = None
                bot_client = None

    if not gifts:
        gifts = get_available_gifts(token)
        print("Using Telegram Bot API getAvailableGifts (bot-sendable catalogue).")

    if not gifts:
        raise RuntimeError("Telegram returned an empty catalogue; refusing to sync.")

    api_id = int(api_id_raw) if api_id_raw else None
    reader_session = os.environ.get("TG_SESSION_STRING", "").strip()
    reader_context = None
    reader_client = None
    if reader_session and api_id and api_hash:
        reader_context = Client(
            "panigram-gift-template-reader", api_id=api_id, api_hash=api_hash,
            session_string=reader_session, in_memory=True)
        reader_client = await reader_context.__aenter__()
    elif reader_session:
        print("TG_SESSION_STRING is set but TG_API_ID/TG_API_HASH are missing; user-only templates skipped.")

    try:
        batch: list[dict[str, Any]] = []
        for index, gift in enumerate(gifts, 1):
            attributes: list[Any] = []
            if reader_client:
                attributes = await read_attributes(reader_client, int(value(gift, "id")))
            batch.append(make_item(gift, attributes, convert_period_max))
            if len(batch) == 10:
                post_batch(os.environ["PANIGRAM_API_URL"],
                           os.environ["CATALOG_SYNC_TOKEN"], batch)
                batch = []
            print(f"Read {index}/{len(gifts)}: {value(gift, 'title', '') or value(gift, 'id')}")
            await asyncio.sleep(0.15)
        if batch:
            post_batch(os.environ["PANIGRAM_API_URL"],
                       os.environ["CATALOG_SYNC_TOKEN"], batch)
        print(f"Completed: {len(gifts)} Telegram gift types. "
              f"Upgrade templates: {'reader session' if reader_client else 'pending user-only access'}.")
    finally:
        if reader_context:
            await reader_context.__aexit__(None, None, None)
        if bot_context:
            await bot_context.__aexit__(None, None, None)


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except Exception as exc:
        print(f"ERROR: {type(exc).__name__}: {exc}", file=sys.stderr)
        raise
