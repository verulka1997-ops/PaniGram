#!/usr/bin/env python3
"""Import Telegram collectible gifts by known official unique-gift slugs.

Telegram exposes lookup by slug/name, not a global enumeration of every unique
collectible ever minted. This importer never invents serials, attributes, or prices.
"""
from __future__ import annotations

import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request


def telegram(method: str, token: str, payload: dict) -> dict:
    url = f"https://api.telegram.org/bot{token}/{method}"
    data = json.dumps(payload).encode("utf-8")
    request = urllib.request.Request(
        url, data=data,
        headers={"Content-Type": "application/json",
                 "User-Agent": "PaniGram-Collectible-Gift-Sync/1.0"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=45) as response:
            result = json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")[:500]
        raise RuntimeError(f"Telegram {method} failed: HTTP {error.code}: {detail}") from error
    if not result.get("ok"):
        raise RuntimeError(f"Telegram {method} failed: {result.get('description', 'unknown error')}")
    return result["result"]


def sync(api_url: str, token: str, items: list[dict]) -> None:
    payload = json.dumps({"items": items}, ensure_ascii=False).encode("utf-8")
    request = urllib.request.Request(
        api_url.rstrip("/") + "/internal/catalog/sync", data=payload,
        headers={"Authorization": "Bearer " + token,
                 "Content-Type": "application/json; charset=utf-8"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            result = json.loads(response.read().decode("utf-8"))
            if response.status >= 300 or not result.get("ok"):
                raise RuntimeError(f"PaniGram sync failed: HTTP {response.status}: {result}")
            print(f"Imported {result.get('imported', 0)} collectible gifts.")
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")[:500]
        raise RuntimeError(f"PaniGram sync rejected request: HTTP {error.code}: {detail}") from error


def make_item(gift: dict, requested_slug: str) -> dict:
    slug = str(gift.get("name") or requested_slug).strip()
    if not slug or len(slug) > 128:
        raise ValueError(f"Invalid collectible slug: {requested_slug!r}")
    number = gift.get("number")
    base_name = str(gift.get("base_name") or "Telegram collectible")[:120]
    unique_title = str(gift.get("name") or slug)[:120]
    model = gift.get("model")
    symbol = gift.get("symbol")
    backdrop = gift.get("backdrop")
    model_sticker = model.get("sticker") if isinstance(model, dict) else None
    model_sticker = model_sticker if isinstance(model_sticker, dict) else {}
    sticker_file_id = model_sticker.get("file_id")
    unique_id = "unique-" + re.sub(r"[^A-Za-z0-9_-]", "-", slug)[:118]
    serial = str(number) if number is not None else ""
    return {
        "telegramGiftId": unique_id,
        "slug": slug,
        "name": unique_title,
        "description": "Коллекционный подарок Telegram: " + base_name + ". Уникальные данные импортированы по официальному slug.",
        "telegramStarCount": 0,
        "pricePaniStars": 0,
        "stickerFileId": str(sticker_file_id)[:512] if sticker_file_id else None,
        "isCollectible": True,
        "catalogSource": "telegram_bot_api",
        "attributes": {
            "catalogType": "collectible",
            "uniqueSlug": slug,
            "uniqueNumber": serial,
            "isFromBlockchain": bool(gift.get("is_from_blockchain", False)),
            "baseName": base_name,
            "uniqueTitle": unique_title,
            "attributes": {
                "model": model,
                "pattern": symbol,
                "backdrop": backdrop,
            },
            "publisherChat": gift.get("publisher_chat"),
        },
    }


def main() -> None:
    token = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
    api_url = os.environ.get("PANIGRAM_API_URL", "https://panigram-api.verulka1997.workers.dev").strip()
    sync_token = os.environ.get("CATALOG_SYNC_TOKEN", "").strip()
    raw_slugs = os.environ.get("TG_COLLECTIBLE_SLUGS", "")
    slugs = list(dict.fromkeys(
        value.strip() for value in raw_slugs.replace("\r", "\n").replace("\n", ",").split(",") if value.strip()
    ))
    if not slugs:
        print("No TG_COLLECTIBLE_SLUGS configured; skipping unique collectible import.")
        return
    if not token or not api_url or not sync_token:
        raise RuntimeError("TELEGRAM_BOT_TOKEN, PANIGRAM_API_URL and CATALOG_SYNC_TOKEN are required.")
    items = []
    for index, slug in enumerate(slugs, 1):
        gift = telegram("getUniqueGift", token, {"name": slug})
        items.append(make_item(gift, slug))
        print(f"Resolved collectible {index}/{len(slugs)}: {slug}")
        if len(items) == 10:
            sync(api_url, sync_token, items)
            items = []
    if items:
        sync(api_url, sync_token, items)
    print(f"Completed: {len(slugs)} known collectible slugs. No unknown/global NFTs were fabricated.")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"ERROR: {type(error).__name__}: {error}", file=sys.stderr)
        raise
