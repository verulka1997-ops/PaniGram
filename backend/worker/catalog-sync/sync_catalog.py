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


def sticker_alt(sticker: Any) -> str:
    for attr in getattr(sticker, "attributes", []) or []:
        if getattr(attr, "alt", None):
            return str(attr.alt)
    return ""


def make_item(gift: Any, upgrade_attributes: list[Any], convert_period_max: int = 0) -> dict[str, Any]:
    gift_id = str(gift.id)
    stars = int(getattr(gift, "stars", 0) or 0)
    sticker = getattr(gift, "sticker", None)
    title = getattr(gift, "title", None)
    name = str(title or sticker_alt(sticker) or f"Подарок Telegram #{gift_id}")[:120]
    groups: dict[str, list[Any]] = {}
    for attr in upgrade_attributes:
        kind = kind_of(attr)
        if kind:
            groups.setdefault(kind, []).append(serialize(attr))
    flags = {
        "soldOut": bool(getattr(gift, "sold_out", False)),
        "auction": bool(getattr(gift, "auction", False)),
        "limited": bool(getattr(gift, "limited", False)),
        "birthday": bool(getattr(gift, "birthday", False)),
        "requirePremium": bool(getattr(gift, "require_premium", False)),
        "peerColorAvailable": bool(getattr(gift, "peer_color_available", False)),
        "convertStars": int(getattr(gift, "convert_stars", 0) or 0),
        "convertPeriodMaxSeconds": max(0, int(convert_period_max or 0)),
    }
    return {
        "telegramGiftId": gift_id,
        "name": name,
        "description": f"Оригинальный подарок Telegram. Базовая цена: {stars} Telegram Stars.",
        "telegramStarCount": stars,
        "pricePaniStars": stars,
        "telegramUpgradeStarCount": getattr(gift, "upgrade_stars", None),
        "telegramTotalCount": getattr(gift, "availability_total", None),
        "telegramRemainingCount": getattr(gift, "availability_remains", None),
        "telegramUniqueVariantCount": getattr(gift, "upgrade_variants", None),
        "telegramSoldOut": flags["soldOut"],
        "telegramIsAuction": flags["auction"],
        "telegramRequirePremium": flags["requirePremium"],
        # Do not erase a preview imported earlier through the Bot API.
        "imageUrl": None,
        "catalogSource": "telegram_mtproto",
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


async def main() -> None:
    required = ("TG_API_ID", "TG_API_HASH", "TELEGRAM_BOT_TOKEN",
                "PANIGRAM_API_URL", "CATALOG_SYNC_TOKEN")
    missing = [key for key in required if not os.environ.get(key)]
    if missing:
        raise RuntimeError("Missing environment variables: " + ", ".join(missing))

    api_id = int(os.environ["TG_API_ID"])
    api_hash = os.environ["TG_API_HASH"]
    async with Client(
        "panigram-gift-bot-reader", api_id=api_id, api_hash=api_hash,
        bot_token=os.environ["TELEGRAM_BOT_TOKEN"], in_memory=True
    ) as bot_client:
        response = await bot_client.invoke(raw.functions.payments.GetStarGifts(hash=0))
        gifts = list(getattr(response, "gifts", []) or [])
        try:
            config = await bot_client.invoke(raw.functions.help.GetConfig())
            convert_period_max = int(getattr(config, "stargifts_convert_period_max", 0) or 0)
        except Exception as error:
            print(f"Gift conversion period unavailable: {type(error).__name__}")
            convert_period_max = 0
        if not gifts:
            raise RuntimeError("Telegram returned an empty catalogue; refusing to sync.")

        # This endpoint is user-only. Use a separate, optional dedicated reader
        # account session; never reuse PaniGram users' credentials.
        reader_session = os.environ.get("TG_SESSION_STRING", "").strip()
        reader_context = None
        reader_client = None
        if reader_session:
            reader_context = Client(
                "panigram-gift-template-reader", api_id=api_id, api_hash=api_hash,
                session_string=reader_session, in_memory=True
            )
            reader_client = await reader_context.__aenter__()

        try:
            batch: list[dict[str, Any]] = []
            for index, gift in enumerate(gifts, 1):
                attributes: list[Any] = []
                if reader_client:
                    attributes = await read_attributes(reader_client, int(gift.id))
                batch.append(make_item(gift, attributes, convert_period_max))
                if len(batch) == 10:
                    post_batch(os.environ["PANIGRAM_API_URL"],
                               os.environ["CATALOG_SYNC_TOKEN"], batch)
                    batch = []
                print(f"Read {index}/{len(gifts)}: {getattr(gift, 'title', '') or gift.id}")
                await asyncio.sleep(0.15)
            if batch:
                post_batch(os.environ["PANIGRAM_API_URL"],
                           os.environ["CATALOG_SYNC_TOKEN"], batch)
            print(f"Completed: {len(gifts)} Telegram gift types. "
                  f"Collectible templates: {'reader session' if reader_client else 'pending user-only access'}.")
        finally:
            if reader_context:
                await reader_context.__aexit__(None, None, None)


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except Exception as exc:
        print(f"ERROR: {type(exc).__name__}: {exc}", file=sys.stderr)
        raise
