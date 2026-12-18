package org.telegram.tgnet;

import android.content.Context;
import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.tgnet.tl.TL_update;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gifts of the private PaniGram server, presented to the original Telegram gift screens.
 * The server (catalog / inventory / purchase / transfer / upgrade) stays the single source of truth;
 * this class only translates its JSON into the TL objects the Telegram UI understands.
 */
final class PaniGramGifts {

    private static final long DOC_ID_BASE = 7_100_000_000_000L;
    private static final String[][] ART = {
        {"heart", "сердц", "love", "2764"},
        {"bear", "мишк", "медвед", "1f9f8"},
        {"rose", "роз", "1f339"},
        {"cake", "торт", "1f382"},
        {"bouquet", "букет", "flower", "цвет", "1f490"},
        {"rocket", "ракет", "1f680"},
        {"champagne", "шампан", "1f37e"},
        {"trophy", "кубок", "1f3c6"},
        {"ring", "кольц", "1f48d"},
        {"diamond", "алмаз", "бриллиант", "gem", "1f48e"},
        {"calendar", "календар", "1f4c5"},
        {"santa", "санта", "1f385"},
        {"tree", "ёлк", "елк", "christmas", "1f384"},
        {"snake", "змея", "змей", "1f40d"},
        {"jack", "clown", "1f921"},
        {"lollipop", "леден", "candy", "1f36d"},
        {"firecracker", "петард", "1f9e8"},
        {"snow", "снег", "26c4"},
        {"egg", "яйц", "1f95a"},
        {"agaric", "mushroom", "гриб", "1f344"},
        {"notepad", "notebook", "блокнот", "1f4d3"},
        {"cookie", "печень", "1f36a"},
        {"crown", "корон", "1f451"},
        {"star", "звезд", "звёзд", "1f31f"},
        {"fire", "огон", "огн", "1f525"},
        {"clover", "клевер", "1f340"},
        {"fox", "лис", "1f98a"},
        {"cat", "кот", "1f431"},
        {"dog", "соба", "1f436"},
        {"unicorn", "единорог", "1f984"},
        {"moon", "лун", "1f319"},
        {"sun", "солнц", "2600"},
        {"rainbow", "радуг", "1f308"},
        {"balloon", "шар", "1f388"},
        {"party", "хлопуш", "1f389"},
        {"hat", "шляп", "1f3a9"},
        {"cool", "очки", "1f576"},
        {"evil eye", "амулет", "1f9ff"},
        {"lock", "замок", "1f512"},
        {"bomb", "бомб", "1f4a3"},
        {"cupcake", "кекс", "1f9c1"},
        {"strawberry", "клубник", "1f353"},
        {"cherry", "вишн", "1f352"},
        {"watermelon", "арбуз", "1f349"},
        {"guitar", "гитар", "1f3b8"},
        {"game", "игр", "1f3ae"},
        {"headphone", "наушник", "1f3a7"},
        {"phone", "телефон", "1f4f1"},
        {"letter", "письм", "1f48c"},
        {"potion", "зель", "1f9ea"},
        {"ice", "лёд", "лед", "1f9ca"},
        {"croc", "крокодил", "1f40a"},
        {"butterfly", "бабоч", "1f98b"},
        {"lion", "лев", "1f981"},
        {"chick", "цыпл", "1f423"},
        {"pumpkin", "тыкв", "1f383"},
        {"candle", "свеч", "1f56f"},
        {"shield", "щит", "1f6e1"},
        {"anchor", "якор", "2693"},
        {"castle", "замок", "1f3f0"},
    };

    private final PaniGramEmulator em;
    private final ConcurrentHashMap<Long, String> docAssets = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Integer> assetSizes = new ConcurrentHashMap<>();
    private volatile JSONArray catalog = new JSONArray();
    private volatile JSONArray inventory = new JSONArray();

    PaniGramGifts(PaniGramEmulator emulator) {
        this.em = emulator;
    }

    private Context ctx() {
        return ApplicationLoader.applicationContext;
    }

    // ---- art --------------------------------------------------------------------------------

    private static String artKeyFor(String name, long id) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        for (String[] row : ART) {
            for (int i = 0; i < row.length - 1; i++) {
                if (n.contains(row[i])) return row[row.length - 1];
            }
        }
        // stable fallback so different unknown gifts still look different
        String[] fallback = {"1f381", "1f31f", "1f48e", "1f340", "1f984", "1f3c6", "1f525", "1f319"};
        return fallback[(int) (Math.abs(id) % fallback.length)];
    }

    TLRPC.Document stickerFor(String name, long id) {
        String key = artKeyFor(name, id);
        long docId = DOC_ID_BASE + Long.parseLong(key, 16);
        docAssets.put(docId, key);
        TLRPC.TL_document doc = new TLRPC.TL_document();
        doc.id = docId;
        doc.access_hash = 1;
        doc.file_reference = new byte[0];
        doc.date = (int) (System.currentTimeMillis() / 1000);
        doc.mime_type = "image/webp";
        doc.dc_id = 2;
        doc.size = assetSize(key);
        TLRPC.TL_documentAttributeImageSize size = new TLRPC.TL_documentAttributeImageSize();
        size.w = 512;
        size.h = 512;
        doc.attributes.add(size);
        TLRPC.TL_documentAttributeSticker sticker = new TLRPC.TL_documentAttributeSticker();
        sticker.alt = new String(Character.toChars(Integer.parseInt(key, 16)));
        sticker.stickerset = new TLRPC.TL_inputStickerSetEmpty();
        doc.attributes.add(sticker);
        return doc;
    }

    private byte[] readAsset(String key) {
        try {
            AssetManager am = ctx().getAssets();
            try (InputStream in = am.open("panigram_gifts/" + key + ".webp")) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return out.toByteArray();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    private int assetSize(String key) {
        Integer cached = assetSizes.get(key);
        if (cached != null) return cached;
        byte[] data = readAsset(key);
        int size = data == null ? 0 : data.length;
        assetSizes.put(key, size);
        return size;
    }

    /** Serves sticker bytes for upload.getFile of a gift document. */
    boolean handleGetFile(TLRPC.TL_upload_getFile req, RequestDelegate d, RequestDelegateTimestamp dt) {
        if (!(req.location instanceof TLRPC.TL_inputDocumentFileLocation)) return false;
        String key = docAssets.get(req.location.id);
        if (key == null) return false;
        byte[] data = readAsset(key);
        if (data == null) {
            em.failPublic(d, dt, 400, "FILE_ID_INVALID");
            return true;
        }
        int from = (int) Math.min(req.offset, data.length);
        int to = Math.min(data.length, from + Math.max(req.limit, 0));
        int len = to - from;
        NativeByteBuffer buffer;
        try {
            buffer = new NativeByteBuffer(len);
        } catch (Exception e) {
            em.failPublic(d, dt, 500, "FILE_BUFFER_FAILED");
            return true;
        }
        if (len > 0) buffer.writeBytes(data, from, len);
        buffer.position(0);
        TLRPC.TL_upload_file file = new TLRPC.TL_upload_file();
        file.type = new TLRPC.TL_storage_fileWebp();
        file.mtime = (int) (System.currentTimeMillis() / 1000);
        file.bytes = buffer;
        em.replyPublic(d, dt, file);
        return true;
    }

    // ---- model builders ---------------------------------------------------------------------

    private static long upgradeCostOf(JSONObject item) {
        long v = item.optLong("upgradePricePaniStars", -1);
        if (v < 0) v = item.optLong("upgradeCostPaniStars", -1);
        if (v < 0) v = item.optLong("upgradeCost", -1);
        if (v < 0) v = item.optLong("upgradePrice", 0);
        return Math.max(v, 0);
    }

    private TL_stars.TL_starGift buildCatalogGift(JSONObject item) {
        long id = item.optLong("id", 0);
        String name = item.optString("name", "Gift");
        TL_stars.TL_starGift gift = new TL_stars.TL_starGift();
        gift.id = id;
        gift.title = name;
        gift.flags |= 32; // FLAG_5: title
        gift.sticker = stickerFor(name, id);
        gift.stars = item.optLong("pricePaniStars", 0);
        gift.convert_stars = Math.max(1, gift.stars * 80 / 100);
        // Upgrade is enabled only when the PaniGram server explicitly marks
        // this exact gift as eligible. No blanket upgrade flag for every gift.
        gift.can_upgrade = item.optBoolean("canUpgrade", false)
                || item.optBoolean("upgradeEligible", false);
        if (gift.can_upgrade) {
            gift.flags |= 8;
            gift.upgrade_stars = upgradeCostOf(item);
        }
        return gift;
    }

    private JSONObject catalogItemById(long id) {
        JSONArray arr = catalog;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("id", -1) == id) return o;
        }
        return null;
    }

    private JSONObject catalogItemByName(String name) {
        JSONArray arr = catalog;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && name != null && name.equalsIgnoreCase(o.optString("name", ""))) return o;
        }
        return null;
    }

    private static TL_stars.StarGiftAttributeRarity rarityOf(String rarity) {
        String r = rarity == null ? "" : rarity.toLowerCase(Locale.ROOT);
        if (r.contains("legend")) return new TL_stars.TL_starGiftAttributeRarityLegendary();
        if (r.contains("epic")) return new TL_stars.TL_starGiftAttributeRarityEpic();
        if (r.contains("uncommon")) return new TL_stars.TL_starGiftAttributeRarityUncommon();
        if (r.contains("rare")) return new TL_stars.TL_starGiftAttributeRarityRare();
        TL_stars.TL_starGiftAttributeRarity common = new TL_stars.TL_starGiftAttributeRarity();
        common.permille = 500;
        return common;
    }

    private static int[] backdropFor(String seed) {
        int h = seed == null ? 0 : seed.hashCode();
        float hue = Math.abs(h % 360);
        int center = android.graphics.Color.HSVToColor(new float[]{hue, 0.45f, 0.95f}) & 0xFFFFFF;
        int edge = android.graphics.Color.HSVToColor(new float[]{hue, 0.75f, 0.65f}) & 0xFFFFFF;
        int pattern = android.graphics.Color.HSVToColor(new float[]{hue, 0.6f, 0.35f}) & 0xFFFFFF;
        return new int[]{center, edge, pattern, 0xFFFFFF};
    }

    private TL_stars.TL_starGiftUnique buildUnique(JSONObject inv) {
        String name = inv.optString("name", "Gift");
        String serial = inv.optString("uniqueNumber", "");
        long instanceId = inv.optLong("instanceId", 0);
        JSONObject item = catalogItemByName(name);
        String rarity = item == null ? "" : item.optString("rarity", "");
        long baseId = item == null ? instanceId : item.optLong("id", instanceId);
        TLRPC.Document sticker = stickerFor(name, baseId);

        TL_stars.TL_starGiftUnique unique = new TL_stars.TL_starGiftUnique();
        unique.id = instanceId;
        unique.gift_id = baseId;
        unique.title = name;
        String digits = serial.replaceAll("[^0-9]", "");
        int num = 1;
        try {
            if (!digits.isEmpty()) num = Integer.parseInt(digits);
        } catch (NumberFormatException ignore) {
        }
        unique.num = num;
        unique.slug = name.replaceAll("[^A-Za-z0-9]", "") + "-" + num;
        unique.owner_id = selfPeer();
        unique.flags |= 1;
        unique.availability_issued = num;
        unique.availability_total = Math.max(num, 10000);

        TL_stars.starGiftAttributeModel model = new TL_stars.starGiftAttributeModel();
        model.name = name;
        model.document = sticker;
        model.rarity = rarityOf(rarity);
        unique.attributes.add(model);

        TL_stars.starGiftAttributePattern pattern = new TL_stars.starGiftAttributePattern();
        pattern.name = name;
        pattern.document = sticker;
        pattern.rarity = rarityOf("");
        unique.attributes.add(pattern);

        int[] c = backdropFor(name + serial);
        TL_stars.starGiftAttributeBackdrop backdrop = new TL_stars.starGiftAttributeBackdrop();
        backdrop.name = name;
        backdrop.backdrop_id = Math.abs((name + serial).hashCode() % 1000);
        backdrop.center_color = c[0];
        backdrop.edge_color = c[1];
        backdrop.pattern_color = c[2];
        backdrop.text_color = c[3];
        backdrop.rarity = rarityOf("");
        unique.attributes.add(backdrop);
        return unique;
    }

    private TLRPC.Peer selfPeer() {
        TLRPC.TL_peerUser peer = new TLRPC.TL_peerUser();
        peer.user_id = em.getSelfId();
        return peer;
    }

    private TL_stars.TL_savedStarGift buildSaved(JSONObject inv) {
        TL_stars.TL_savedStarGift saved = new TL_stars.TL_savedStarGift();
        long instanceId = inv.optLong("instanceId", 0);
        boolean collectible = inv.optBoolean("isCollectible", false);
        saved.date = (int) (System.currentTimeMillis() / 1000);
        saved.from_id = selfPeer();
        saved.flags |= 2;
        saved.msg_id = (int) instanceId;
        saved.flags |= 8;
        saved.can_upgrade = !collectible;
        if (collectible) {
            saved.gift = buildUnique(inv);
        } else {
            JSONObject item = catalogItemByName(inv.optString("name", ""));
            if (item != null) {
                saved.gift = buildCatalogGift(item);
            } else {
                TL_stars.TL_starGift g = new TL_stars.TL_starGift();
                g.id = instanceId;
                g.title = inv.optString("name", "Gift");
                g.flags |= 32;
                g.sticker = stickerFor(g.title, instanceId);
                saved.gift = g;
            }
            if (saved.gift instanceof TL_stars.TL_starGift) {
                saved.can_upgrade = ((TL_stars.TL_starGift) saved.gift).can_upgrade;
            }
        }
        return saved;
    }

    // ---- request handlers -------------------------------------------------------------------

    void handleGetStarGifts(RequestDelegate d, RequestDelegateTimestamp dt) {
        PaniGramRepository.getInstance().loadGiftCatalog(new PaniGramRepository.Result<JSONObject>() {
            @Override
            public void onSuccess(JSONObject response) {
                JSONArray items = response.optJSONArray("items");
                catalog = items == null ? new JSONArray() : items;
                TL_stars.TL_starGifts out = new TL_stars.TL_starGifts();
                out.hash = (int) (System.currentTimeMillis() / 1000);
                for (int i = 0; i < catalog.length(); i++) {
                    JSONObject item = catalog.optJSONObject(i);
                    if (item != null && item.optLong("id", 0) > 0) out.gifts.add(buildCatalogGift(item));
                }
                em.replyPublic(d, dt, out);
            }

            @Override
            public void onError(int statusCode, String message) {
                em.failPublic(d, dt, 400, "PANIGRAM_GIFTS_UNAVAILABLE");
            }
        });
    }

    void handleGetSavedStarGifts(TL_stars.getSavedStarGifts req, RequestDelegate d, RequestDelegateTimestamp dt) {
        final boolean mine = req.peer == null || req.peer instanceof TLRPC.TL_inputPeerSelf
            || (req.peer instanceof TLRPC.TL_inputPeerUser && req.peer.user_id == em.getSelfId());
        if (!mine) {
            TL_stars.TL_payments_savedStarGifts empty = new TL_stars.TL_payments_savedStarGifts();
            em.replyPublic(d, dt, empty);
            return;
        }
        loadCatalogThenInventory(() -> {
            TL_stars.TL_payments_savedStarGifts out = new TL_stars.TL_payments_savedStarGifts();
            ArrayList<TL_stars.SavedStarGift> list = new ArrayList<>();
            for (int i = 0; i < inventory.length(); i++) {
                JSONObject inv = inventory.optJSONObject(i);
                if (inv == null) continue;
                boolean collectible = inv.optBoolean("isCollectible", false);
                if (req.exclude_unique && collectible) continue;
                if (req.exclude_upgradable && !collectible) continue;
                if (req.exclude_unupgradable && collectible) continue;
                list.add(buildSaved(inv));
            }
            out.gifts = list;
            out.count = list.size();
            out.users.add(em.buildSelfUserPublic());
            em.replyPublic(d, dt, out);
        }, d, dt);
    }

    private void loadCatalogThenInventory(Runnable done, RequestDelegate d, RequestDelegateTimestamp dt) {
        PaniGramRepository.getInstance().loadGiftCatalog(new PaniGramRepository.Result<JSONObject>() {
            @Override
            public void onSuccess(JSONObject response) {
                JSONArray items = response.optJSONArray("items");
                if (items != null) catalog = items;
                loadInventory(done, d, dt);
            }

            @Override
            public void onError(int statusCode, String message) {
                loadInventory(done, d, dt);
            }
        });
    }

    private void loadInventory(Runnable done, RequestDelegate d, RequestDelegateTimestamp dt) {
        PaniGramRepository.getInstance().loadGiftInventory(ctx(), new PaniGramRepository.Result<JSONObject>() {
            @Override
            public void onSuccess(JSONObject response) {
                JSONArray gifts = response.optJSONArray("gifts");
                inventory = gifts == null ? new JSONArray() : gifts;
                done.run();
            }

            @Override
            public void onError(int statusCode, String message) {
                em.failPublic(d, dt, 400, "PANIGRAM_GIFTS_UNAVAILABLE");
            }
        });
    }

    void handleUpgradePreview(TL_stars.getStarGiftUpgradePreview req, RequestDelegate d, RequestDelegateTimestamp dt) {
        JSONObject item = catalogItemById(req.gift_id);
        String name = item == null ? "Gift" : item.optString("name", "Gift");
        TL_stars.starGiftUpgradePreview preview = new TL_stars.starGiftUpgradePreview();
        TL_stars.starGiftAttributeModel model = new TL_stars.starGiftAttributeModel();
        model.name = name;
        model.document = stickerFor(name, req.gift_id);
        model.rarity = rarityOf(item == null ? "" : item.optString("rarity", ""));
        preview.sample_attributes.add(model);
        TL_stars.starGiftAttributePattern pattern = new TL_stars.starGiftAttributePattern();
        pattern.name = name;
        pattern.document = model.document;
        pattern.rarity = rarityOf("");
        preview.sample_attributes.add(pattern);
        int[] c = backdropFor(name);
        TL_stars.starGiftAttributeBackdrop backdrop = new TL_stars.starGiftAttributeBackdrop();
        backdrop.name = name;
        backdrop.backdrop_id = 1;
        backdrop.center_color = c[0];
        backdrop.edge_color = c[1];
        backdrop.pattern_color = c[2];
        backdrop.text_color = c[3];
        backdrop.rarity = rarityOf("");
        preview.sample_attributes.add(backdrop);
        TL_stars.StarGiftUpgradePrice price = new TL_stars.StarGiftUpgradePrice();
        price.date = (int) (System.currentTimeMillis() / 1000) + 365 * 24 * 3600;
        price.upgrade_stars = item == null ? 0 : upgradeCostOf(item);
        preview.prices.add(price);
        em.replyPublic(d, dt, preview);
    }

    /** payments.getPaymentForm for gift invoices; returns false if the invoice is not a gift one. */
    boolean handleGetPaymentForm(TLRPC.TL_payments_getPaymentForm req, RequestDelegate d, RequestDelegateTimestamp dt) {
        long amount;
        String label;
        if (req.invoice instanceof TLRPC.TL_inputInvoiceStarGift) {
            JSONObject item = catalogItemById(((TLRPC.TL_inputInvoiceStarGift) req.invoice).gift_id);
            if (item == null) {
                em.failPublic(d, dt, 400, "STARGIFT_INVALID");
                return true;
            }
            amount = item.optLong("pricePaniStars", 0);
            label = item.optString("name", "Gift");
        } else if (req.invoice instanceof TLRPC.TL_inputInvoiceStarGiftUpgrade) {
            JSONObject inv = inventoryByInstance(instanceOf(((TLRPC.TL_inputInvoiceStarGiftUpgrade) req.invoice).stargift));
            JSONObject item = inv == null ? null : catalogItemByName(inv.optString("name", ""));
            amount = item == null ? 0 : upgradeCostOf(item);
            label = inv == null ? "Upgrade" : inv.optString("name", "Upgrade");
        } else {
            return false;
        }
        TLRPC.TL_payments_paymentFormStarGift form = new TLRPC.TL_payments_paymentFormStarGift();
        form.form_id = System.currentTimeMillis();
        TLRPC.TL_invoice invoice = new TLRPC.TL_invoice();
        invoice.currency = "XTR";
        TLRPC.TL_labeledPrice price = new TLRPC.TL_labeledPrice();
        price.label = label;
        price.amount = amount;
        invoice.prices.add(price);
        form.invoice = invoice;
        em.replyPublic(d, dt, form);
        return true;
    }

    private static long instanceOf(TL_stars.InputSavedStarGift in) {
        if (in instanceof TL_stars.TL_inputSavedStarGiftUser) return ((TL_stars.TL_inputSavedStarGiftUser) in).msg_id;
        return 0;
    }

    private JSONObject inventoryByInstance(long instanceId) {
        JSONArray arr = inventory;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("instanceId", -1) == instanceId) return o;
        }
        return null;
    }

    /** payments.sendStarsForm for gift invoices; returns false if the invoice is not a gift one. */
    boolean handleSendStarsForm(TL_stars.TL_payments_sendStarsForm req, RequestDelegate d, RequestDelegateTimestamp dt) {
        if (req.invoice instanceof TLRPC.TL_inputInvoiceStarGift) {
            sendGift((TLRPC.TL_inputInvoiceStarGift) req.invoice, d, dt);
            return true;
        }
        if (req.invoice instanceof TLRPC.TL_inputInvoiceStarGiftUpgrade) {
            upgrade((TLRPC.TL_inputInvoiceStarGiftUpgrade) req.invoice, d, dt);
            return true;
        }
        return false;
    }

    private void sendGift(TLRPC.TL_inputInvoiceStarGift invoice, RequestDelegate d, RequestDelegateTimestamp dt) {
        final long giftId = invoice.gift_id;
        final boolean toSelf = invoice.peer == null || invoice.peer instanceof TLRPC.TL_inputPeerSelf
            || (invoice.peer instanceof TLRPC.TL_inputPeerUser && invoice.peer.user_id == em.getSelfId());
        final String recipient;
        if (toSelf) {
            recipient = null;
        } else {
            PaniGramModels.Member member = em.memberForUserId(invoice.peer.user_id);
            if (member == null) {
                em.failPublic(d, dt, 400, "USER_ID_INVALID");
                return;
            }
            recipient = member.publicId;
        }
        PaniGramRepository.getInstance().purchaseGift(ctx(), giftId, new PaniGramRepository.Result<JSONObject>() {
            @Override
            public void onSuccess(JSONObject purchased) {
                if (recipient == null) {
                    finishPayment(d, dt);
                    return;
                }
                long instanceId = instanceIdFromPurchase(purchased);
                if (instanceId > 0) {
                    transfer(instanceId, recipient, d, dt);
                    return;
                }
                // purchase response without an instance id: take the newest instance of that gift from the inventory
                PaniGramRepository.getInstance().loadGiftInventory(ctx(), new PaniGramRepository.Result<JSONObject>() {
                    @Override
                    public void onSuccess(JSONObject response) {
                        JSONArray gifts = response.optJSONArray("gifts");
                        long best = 0;
                        JSONObject item = catalogItemById(giftId);
                        String name = item == null ? "" : item.optString("name", "");
                        if (gifts != null) {
                            for (int i = 0; i < gifts.length(); i++) {
                                JSONObject g = gifts.optJSONObject(i);
                                if (g == null || g.optBoolean("isCollectible", false)) continue;
                                if (!name.isEmpty() && !name.equalsIgnoreCase(g.optString("name", ""))) continue;
                                best = Math.max(best, g.optLong("instanceId", 0));
                            }
                        }
                        if (best > 0) transfer(best, recipient, d, dt);
                        else em.failPublic(d, dt, 400, "STARGIFT_TRANSFER_FAILED");
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        em.failPublic(d, dt, 400, "STARGIFT_TRANSFER_FAILED");
                    }
                });
            }

            @Override
            public void onError(int statusCode, String message) {
                em.failPublic(d, dt, 400, errorFor(message));
            }
        });
    }

    private static long instanceIdFromPurchase(JSONObject purchased) {
        if (purchased == null) return 0;
        long v = purchased.optLong("instanceId", 0);
        if (v > 0) return v;
        JSONObject gift = purchased.optJSONObject("gift");
        if (gift != null) {
            v = gift.optLong("instanceId", 0);
            if (v > 0) return v;
        }
        JSONObject inst = purchased.optJSONObject("instance");
        if (inst != null) {
            v = inst.optLong("instanceId", inst.optLong("id", 0));
            if (v > 0) return v;
        }
        return 0;
    }

    private void transfer(long instanceId, String recipientPublicId, RequestDelegate d, RequestDelegateTimestamp dt) {
        PaniGramRepository.getInstance().transferGift(ctx(), instanceId, recipientPublicId, new PaniGramRepository.Result<JSONObject>() {
            @Override
            public void onSuccess(JSONObject value) {
                finishPayment(d, dt);
            }

            @Override
            public void onError(int statusCode, String message) {
                em.failPublic(d, dt, 400, "STARGIFT_TRANSFER_FAILED");
            }
        });
    }

    private void upgrade(TLRPC.TL_inputInvoiceStarGiftUpgrade invoice, RequestDelegate d, RequestDelegateTimestamp dt) {
        final long instanceId = instanceOf(invoice.stargift);
        PaniGramRepository.getInstance().upgradeGift(ctx(), instanceId, new PaniGramRepository.Result<JSONObject>() {
            @Override
            public void onSuccess(JSONObject response) {
                PaniGramRepository.getInstance().loadGiftInventory(ctx(), new PaniGramRepository.Result<JSONObject>() {
                    @Override
                    public void onSuccess(JSONObject inv) {
                        JSONArray gifts = inv.optJSONArray("gifts");
                        if (gifts != null) inventory = gifts;
                        JSONObject upgraded = inventoryByInstance(instanceId);
                        if (upgraded == null) {
                            finishPayment(d, dt);
                            return;
                        }
                        try {
                            upgraded.put("isCollectible", true);
                        } catch (Throwable ignore) {
                        }
                        TLRPC.TL_messageService message = new TLRPC.TL_messageService();
                        message.id = (int) instanceId;
                        message.date = (int) (System.currentTimeMillis() / 1000);
                        message.from_id = selfPeer();
                        message.peer_id = selfPeer();
                        message.out = true;
                        TLRPC.TL_messageActionStarGiftUnique action = new TLRPC.TL_messageActionStarGiftUnique();
                        action.upgrade = true;
                        action.saved = true;
                        action.gift = buildUnique(upgraded);
                        message.action = action;
                        TL_update.TL_updateNewMessage update = new TL_update.TL_updateNewMessage();
                        update.message = message;
                        update.pts = 0;
                        update.pts_count = 0;
                        TLRPC.TL_updates updates = new TLRPC.TL_updates();
                        updates.updates.add(update);
                        updates.users.add(em.buildSelfUserPublic());
                        updates.date = message.date;
                        TLRPC.TL_payments_paymentResult result = new TLRPC.TL_payments_paymentResult();
                        result.updates = updates;
                        em.replyPublic(d, dt, result);
                    }

                    @Override
                    public void onError(int statusCode, String message) {
                        finishPayment(d, dt);
                    }
                });
            }

            @Override
            public void onError(int statusCode, String message) {
                em.failPublic(d, dt, 400, errorFor(message));
            }
        });
    }

    private void finishPayment(RequestDelegate d, RequestDelegateTimestamp dt) {
        TLRPC.TL_updates updates = new TLRPC.TL_updates();
        updates.date = (int) (System.currentTimeMillis() / 1000);
        TLRPC.TL_payments_paymentResult result = new TLRPC.TL_payments_paymentResult();
        result.updates = updates;
        em.replyPublic(d, dt, result);
    }

    private static String errorFor(String message) {
        String m = message == null ? "" : message.toLowerCase(Locale.ROOT);
        if (m.contains("balance") || m.contains("insufficient") || m.contains("funds") || m.contains("баланс")) {
            return "BALANCE_TOO_LOW";
        }
        return "STARGIFT_FAILED";
    }
}
