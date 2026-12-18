#!/usr/bin/env python3
"""Sync Telegram's regular Bot API gift catalogue to PaniGram. NFT metadata is intentionally excluded."""
from __future__ import annotations
import json
import os
import sys
import urllib.parse
import urllib.request


def telegram(method: str, token: str, payload: dict | None = None) -> dict:
    url = f"https://api.telegram.org/bot{token}/{method}"
    data = json.dumps(payload or {}).encode("utf-8")
    request = urllib.request.Request(
        url, data=data,
        headers={"Content-Type": "application/json", "User-Agent": "PaniGram-Regular-Gift-Sync/1.0"},
        method="POST",
    )
    with urllib.request.urlopen(request, timeout=45) as response:
        result = json.loads(response.read().decode("utf-8"))
    if not result.get("ok"):
        raise RuntimeError(f"Telegram {method} failed: {result.get('description', 'unknown error')}")
    return result["result"]


def make_item(gift: dict, api_url: str) -> dict:
    sticker = gift.get("sticker") or {}
    thumb = sticker.get("thumbnail") or sticker.get("thumb") or {}
    file_id = thumb.get("file_id") or sticker.get("file_id") or ""
    gift_id = str(gift.get("id") or "")
    if not gift_id:
        raise ValueError("Telegram returned a gift without an id")
    image_url = ""
    if file_id:
        image_url = api_url.rstrip("/") + "/v1/gifts/sticker?file_id=" + urllib.parse.quote(file_id, safe="")
    title = sticker.get("emoji") or ("Подарок Telegram " + gift_id[:24])
    stars = int(gift.get("star_count") or 0)
    return {
        "telegramGiftId": gift_id,
        "name": title[:120],
        "description": "Обычный подарок Telegram. Базовая цена: "
                       + str(stars) + " Telegram Stars. В PaniGram покупается за PaniStars.",
        "telegramStarCount": stars,
        "pricePaniStars": stars,
        "telegramUpgradeStarCount": gift.get("upgrade_star_count"),
        "telegramTotalCount": gift.get("total_count"),
        "telegramRemainingCount": gift.get("remaining_count"),
        "telegramUniqueVariantCount": gift.get("unique_gift_variant_count"),
        "stickerFileId": file_id or None,
        "imageUrl": image_url or None,
        "attributes": {
            "catalogType": "regular",
            "sticker": {
                "emoji": sticker.get("emoji"),
                "setName": sticker.get("set_name"),
                "isAnimated": bool(sticker.get("is_animated")),
                "isVideo": bool(sticker.get("is_video")),
            },
            "background": gift.get("background"),
            "flags": {
                "soldOut": gift.get("remaining_count") == 0,
                "auction": False,
                "requirePremium": bool(gift.get("is_premium")),
                "limited": gift.get("total_count") is not None,
                "hasColors": bool(gift.get("has_colors")),
            },
        },
    }


def sync(api_url: str, sync_token: str, items: list[dict]) -> None:
    payload = json.dumps({"items": items}, ensure_ascii=False).encode("utf-8")
    request = urllib.request.Request(
        api_url.rstrip("/") + "/internal/catalog/sync", data=payload,
        headers={"Authorization": "Bearer " + sync_token,
                 "Content-Type": "application/json; charset=utf-8"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=60) as response:
            raw = response.read().decode("utf-8")
            result = json.loads(raw)
            if response.status >= 300 or not result.get("ok"):
                raise RuntimeError(f"PaniGram sync failed: HTTP {response.status}: {raw[:500]}")
            print(f"Imported {result.get('imported', 0)} regular gifts.")
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", errors="replace")[:500]
        raise RuntimeError(f"PaniGram sync rejected request: HTTP {error.code}: {detail}") from error


def main() -> None:
    token = os.environ.get("TELEGRAM_BOT_TOKEN", "").strip()
    api_url = os.environ.get("PANIGRAM_API_URL", "https://panigram-api.verulka1997.workers.dev").strip()
    sync_token = os.environ.get("CATALOG_SYNC_TOKEN", "").strip() or token
    missing = [name for name, value in (
        ("TELEGRAM_BOT_TOKEN", token), ("PANIGRAM_API_URL", api_url),
        ("CATALOG_SYNC_TOKEN or TELEGRAM_BOT_TOKEN", sync_token),
    ) if not value]
    if missing:
        raise RuntimeError("Missing environment variables: " + ", ".join(missing))
    gifts_result = telegram("getAvailableGifts", token)
    gifts = gifts_result.get("gifts") or []
    if not gifts:
        raise RuntimeError("Telegram returned an empty regular-gift catalogue; refusing to overwrite data.")
    items = [make_item(gift, api_url) for gift in gifts]
    for start in range(0, len(items), 10):
        sync(api_url, sync_token, items[start:start + 10])
    print(f"Completed: {len(items)} regular Telegram gift types. NFT gifts were not imported.")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"ERROR: {type(error).__name__}: {error}", file=sys.stderr)
        raise
