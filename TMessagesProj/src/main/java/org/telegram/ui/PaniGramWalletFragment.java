package org.telegram.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.messenger.PaniGramApiClient;
import org.telegram.messenger.PaniGramSession;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;

import java.net.HttpURLConnection;
import java.net.URL;

/**
 * PaniGram-owned Stars wallet and gifts UI.
 * All balances, catalog entries, purchases and ownership are loaded from PaniGram API.
 */
public final class PaniGramWalletFragment extends PaniGramBaseFragment {
    private static final int TAB_ALL = 0;
    private static final int TAB_COLLECTIBLES = 1;
    private static final int TAB_INVENTORY = 2;
    private static final int TAB_HISTORY = 3;

    private LinearLayout content;
    private LinearLayout tabStrip;
    private TextView balance;
    private TextView status;
    private JSONObject walletData;
    private JSONArray regularGifts = new JSONArray();
    private JSONArray collectibleGifts = new JSONArray();
    private JSONArray inventoryGifts = new JSONArray();
    private int selectedTab = TAB_ALL;
    private int historyFilter = 0;
    private boolean loading;

    @Override
    protected View createView(android.content.Context context) {
        int bg = Color.rgb(10, 10, 12);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        actionBar = new ActionBar(context);
        actionBar.setBackgroundColor(bg);
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle("PaniStars и подарки");
        actionBar.setTitleColor(Color.WHITE);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                    if (getParentActivity() instanceof PaniGramNavigationActivity) {
                        ((PaniGramNavigationActivity) getParentActivity()).setBottomNavigationVisible(true);
                    }
                }
            }
        });
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(28));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        status = new TextView(context);
        status.setTextColor(0xff9a9aa0);
        status.setTextSize(12);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(7), dp(8), dp(7));
        root.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        renderHeader();
        loadAll();
        return root;
    }

    private void renderHeader() {
        LinearLayout hero = new LinearLayout(getParentActivity());
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER);
        hero.setPadding(dp(18), dp(22), dp(18), dp(18));
        hero.setBackground(round(0xff19191c, 24));
        TextView title = new TextView(getParentActivity());
        title.setText("⭐");
        title.setTextSize(34);
        hero.addView(title);
        balance = new TextView(getParentActivity());
        balance.setText("— PaniStars");
        balance.setTextSize(30);
        balance.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        balance.setTextColor(Color.WHITE);
        balance.setGravity(Gravity.CENTER);
        balance.setCompoundDrawablesWithIntrinsicBounds(R.drawable.wallet_gram_large, 0, 0, 0);
        balance.setCompoundDrawablePadding(dp(8));
        hero.addView(balance);
        TextView caption = new TextView(getParentActivity());
        caption.setText("Ваш баланс");
        caption.setTextColor(0xff929298);
        caption.setTextSize(13);
        hero.addView(caption);

        Button refresh = new Button(getParentActivity());
        refresh.setText("Обновить баланс");
        refresh.setAllCaps(false);
        refresh.setOnClickListener(v -> loadAll());
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        refreshLp.topMargin = dp(14);
        hero.addView(refresh, refreshLp);
        content.addView(hero, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView heading = new TextView(getParentActivity());
        heading.setText("Подарки");
        heading.setTextSize(22);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = dp(22);
        hp.bottomMargin = dp(10);
        content.addView(heading, hp);

        HorizontalScrollView horizontal = new HorizontalScrollView(getParentActivity());
        horizontal.setHorizontalScrollBarEnabled(false);
        tabStrip = new LinearLayout(getParentActivity());
        tabStrip.setOrientation(LinearLayout.HORIZONTAL);
        horizontal.addView(tabStrip);
        content.addView(horizontal, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        renderTabs();
    }

    private void renderTabs() {
        if (tabStrip == null || getParentActivity() == null) return;
        tabStrip.removeAllViews();
        String[] labels = {"Все", "Коллекционные", "Мои подарки", "История"};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            TextView chip = new TextView(getParentActivity());
            chip.setText(labels[i]);
            chip.setTextSize(14);
            chip.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            chip.setTextColor(selectedTab == i ? Color.WHITE : 0xff99999f);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(17), 0, dp(17), 0);
            chip.setBackground(round(selectedTab == i ? 0xff34343a : 0xff1c1c20, 24));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            lp.rightMargin = dp(7);
            tabStrip.addView(chip, lp);
            chip.setOnClickListener(v -> {
                selectedTab = tab;
                renderTabs();
                renderSelectedTab();
            });
        }
    }

    private void loadAll() {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText("Обновляем данные…");
        final boolean[] done = {false, false, false, false};
        final JSONObject[] result = new JSONObject[4];
        final boolean[] errors = new boolean[4];
        PaniGramRepository.Result<JSONObject> walletCb = callback(0, done, result, errors);
        PaniGramRepository.Result<JSONObject> catalogCb = callback(1, done, result, errors);
        PaniGramRepository.Result<JSONObject> collectiblesCb = callback(2, done, result, errors);
        PaniGramRepository.Result<JSONObject> inventoryCb = callback(3, done, result, errors);
        PaniGramRepository.getInstance().loadWallet(getParentActivity(), walletCb);
        PaniGramRepository.getInstance().loadGiftCatalog(catalogCb);
        PaniGramRepository.getInstance().loadCollectibleGiftCatalog(collectiblesCb);
        PaniGramRepository.getInstance().loadGiftInventory(getParentActivity(), inventoryCb);
    }

    private PaniGramRepository.Result<JSONObject> callback(int index, boolean[] done,
            JSONObject[] result, boolean[] errors) {
        return new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject value) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                result[index] = value;
                done[index] = true;
                renderWhenReady(done, result, errors);
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                done[index] = true;
                errors[index] = true;
                renderWhenReady(done, result, errors);
                if (code == 401) {
                    status.setText("Сессия PaniGram завершена. Войди снова.");
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        };
    }

    private void renderWhenReady(boolean[] done, JSONObject[] result, boolean[] errors) {
        for (boolean value : done) if (!value) return;
        loading = false;
        walletData = result[0];
        regularGifts = result[1] == null ? new JSONArray() : result[1].optJSONArray("items");
        collectibleGifts = result[2] == null ? new JSONArray() : result[2].optJSONArray("items");
        inventoryGifts = result[3] == null ? new JSONArray() : result[3].optJSONArray("gifts");
        if (regularGifts == null) regularGifts = new JSONArray();
        if (collectibleGifts == null) collectibleGifts = new JSONArray();
        if (inventoryGifts == null) inventoryGifts = new JSONArray();
        if (walletData != null) {
            long amount = walletData.optLong("balance", 0L);
            balance.setText(String.format(java.util.Locale.US, "%,d PaniStars", amount).replace(',', ' '));
        } else {
            balance.setText("Баланс недоступен");
        }
        status.setText(errors[0] || errors[1] || errors[2] || errors[3]
                ? "Некоторые данные пока недоступны" : "Данные PaniGram обновлены");
        renderSelectedTab();
    }

    private void renderSelectedTab() {
        if (content == null || getParentActivity() == null) return;
        while (content.getChildCount() > 3) content.removeViewAt(3);
        if (selectedTab == TAB_ALL) {
            addSubheading("Все подарки");
            if (regularGifts.length() == 0) addEmpty("Каталог обычных подарков пока пуст.");
            addGiftGrid(regularGifts, false);
        } else if (selectedTab == TAB_COLLECTIBLES) {
            addSubheading("Коллекционные подарки");
            if (collectibleGifts.length() == 0) addEmpty("Коллекционные экземпляры появятся после импорта проверенных уникальных подарков.");
            addGiftGrid(collectibleGifts, true);
        } else if (selectedTab == TAB_INVENTORY) {
            addSubheading("Мои подарки");
            if (inventoryGifts.length() == 0) addEmpty("У тебя пока нет подарков.");
            for (int i = 0; i < inventoryGifts.length(); i++) {
                JSONObject gift = inventoryGifts.optJSONObject(i);
                if (gift != null) addInventoryCard(gift);
            }
        } else {
            renderHistory();
        }
    }

    private void addGiftGrid(JSONArray items, boolean collectible) {
        for (int i = 0; i < items.length(); i += 2) {
            LinearLayout row = new LinearLayout(getParentActivity());
            row.setOrientation(LinearLayout.HORIZONTAL);
            JSONObject left = items.optJSONObject(i);
            JSONObject right = i + 1 < items.length() ? items.optJSONObject(i + 1) : null;
            if (left != null) row.addView(giftCard(left, collectible), weightedCardParams());
            if (right != null) row.addView(giftCard(right, collectible), weightedCardParams());
            else row.addView(new View(getParentActivity()), weightedCardParams());
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.bottomMargin = dp(9);
            content.addView(row, rp);
        }
    }

    private LinearLayout giftCard(JSONObject item, boolean collectible) {
        long id = item.optLong("id", 0L);
        String name = item.optString("name", "Подарок");
        long price = item.optLong("pricePaniStars", 0L);
        LinearLayout card = new LinearLayout(getParentActivity());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(9), dp(12), dp(9), dp(12));
        card.setBackground(round(0xff19191d, 18));
        FrameLayout artFrame = new FrameLayout(getParentActivity());
        TextView artFallback = new TextView(getParentActivity());
        artFallback.setText(giftEmoji(name));
        artFallback.setTextSize(43);
        artFallback.setGravity(Gravity.CENTER);
        artFrame.addView(artFallback, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageView artImage = new ImageView(getParentActivity());
        artImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        artFrame.addView(artImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        card.addView(artFrame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(92)));
        loadGiftImage(item.optString("imageUrl", ""), artImage, artFallback);
        TextView title = new TextView(getParentActivity());
        title.setText(name);
        title.setTextSize(14);
        title.setMaxLines(2);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(Color.WHITE);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        card.addView(title);
        TextView priceView = new TextView(getParentActivity());
        priceView.setText("⭐ " + price + (collectible ? "+" : ""));
        priceView.setTextSize(14);
        priceView.setTextColor(0xffffd36a);
        priceView.setGravity(Gravity.CENTER);
        priceView.setPadding(dp(8), dp(6), dp(8), dp(6));
        priceView.setBackground(round(0xff30271b, 20));
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.topMargin = dp(8);
        card.addView(priceView, pp);
        Button buy = new Button(getParentActivity());
        boolean collectibleListedForSale = !collectible || price > 0;
        buy.setText(collectible ? (collectibleListedForSale ? "Подробнее" : "Нет в продаже") : "Купить");
        buy.setAllCaps(false);
        buy.setTextSize(12);
        buy.setEnabled(id > 0 && collectibleListedForSale);
        buy.setOnClickListener(v -> {
            if (collectible) {
                new AlertDialog.Builder(getParentActivity())
                        .setTitle(name)
                        .setMessage("Коллекционный подарок PaniGram. Цена: " + price + " PaniStars.")
                        .setNegativeButton("Закрыть", null)
                        .setPositiveButton("Купить", (d, w) -> purchase(id, true))
                        .show();
            } else {
                new AlertDialog.Builder(getParentActivity())
                        .setTitle("Купить «" + name + "»?")
                        .setMessage("Стоимость: " + price + " PaniStars.")
                        .setNegativeButton("Отмена", null)
                        .setPositiveButton("Купить", (d, w) -> purchase(id, false))
                        .show();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        bp.topMargin = dp(6);
        card.addView(buy, bp);
        return card;
    }

    private void addInventoryCard(JSONObject gift) {
        String name = gift.optString("name", "Подарок");
        String serial = gift.optString("uniqueNumber", "");
        long instanceId = gift.optLong("instanceId", 0L);
        boolean collectible = gift.optBoolean("isCollectible", false);
        LinearLayout card = new LinearLayout(getParentActivity());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(round(0xff19191d, 16));
        TextView title = new TextView(getParentActivity());
        title.setText(giftEmoji(name) + "   " + name + (serial.isEmpty() ? "" : " · #" + serial));
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        card.addView(title);
        TextView details = new TextView(getParentActivity());
        details.setText(collectible ? "Коллекционный подарок · PaniGram" : "Обычный подарок · PaniGram");
        details.setTextColor(0xff9a9aa0);
        details.setTextSize(13);
        card.addView(details);
        if (collectible && instanceId > 0) {
            Button transfer = new Button(getParentActivity());
            transfer.setText("Передать");
            transfer.setAllCaps(false);
            transfer.setOnClickListener(v -> showTransferDialog(instanceId));
            card.addView(transfer);
        } else if (!collectible) {
            TextView note = new TextView(getParentActivity());
            note.setText("Улучшение появится после выбора конкретных атрибутов и фиксированной стоимости.");
            note.setTextColor(0xffa5a5aa);
            note.setTextSize(12);
            card.addView(note);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(9);
        content.addView(card, lp);
    }

    private void renderHistory() {
        addSubheading("История операций");
        LinearLayout filters = new LinearLayout(getParentActivity());
        filters.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {"Все", "Начисления", "Списания"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView filter = new TextView(getParentActivity());
            filter.setText(names[i]);
            filter.setTextColor(historyFilter == i ? Color.WHITE : 0xff99999f);
            filter.setGravity(Gravity.CENTER);
            filter.setPadding(dp(12), dp(9), dp(12), dp(9));
            filter.setBackground(round(historyFilter == i ? 0xff34343a : 0xff1d1d21, 18));
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, dp(38), 1f);
            fp.rightMargin = dp(4);
            filters.addView(filter, fp);
            filter.setOnClickListener(v -> {
                historyFilter = index;
                renderSelectedTab();
            });
        }
        content.addView(filters);
        JSONArray txs = walletData == null ? null : walletData.optJSONArray("transactions");
        int shown = 0;
        if (txs != null) {
            for (int i = 0; i < txs.length(); i++) {
                JSONObject tx = txs.optJSONObject(i);
                if (tx == null) continue;
                long amount = tx.optLong("amount", 0L);
                if (historyFilter == 1 && amount < 0 || historyFilter == 2 && amount >= 0) continue;
                LinearLayout row = new LinearLayout(getParentActivity());
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(12), dp(11), dp(12), dp(11));
                row.setBackground(round(0xff19191d, 14));
                TextView desc = new TextView(getParentActivity());
                desc.setText(tx.optString("description", tx.optString("type", "Операция")));
                desc.setTextColor(Color.WHITE);
                desc.setTextSize(14);
                row.addView(desc);
                TextView amountView = new TextView(getParentActivity());
                amountView.setText((amount > 0 ? "+" : "") + amount + " ⭐");
                amountView.setTextColor(amount >= 0 ? 0xff62cf91 : 0xffe76c75);
                amountView.setTextSize(15);
                row.addView(amountView);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rp.topMargin = dp(7);
                content.addView(row, rp);
                shown++;
            }
        }
        if (shown == 0) addEmpty("Операций в этой категории пока нет.");
    }

    private void purchase(long giftId, boolean collectible) {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText("Покупаем подарок…");
        PaniGramRepository.Result<JSONObject> cb = new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                Toast.makeText(getParentActivity(), "Подарок добавлен в инвентарь", Toast.LENGTH_LONG).show();
                loadAll();
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText(message == null ? "Не удалось купить подарок" : message);
                if (code == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        };
        if (collectible) {
            PaniGramRepository.getInstance().purchaseCollectibleGift(getParentActivity(), giftId, cb);
        } else {
            PaniGramRepository.getInstance().purchaseGift(getParentActivity(), giftId, cb);
        }
    }

    private void showTransferDialog(long instanceId) {
        EditText recipient = new EditText(getParentActivity());
        recipient.setSingleLine(true);
        recipient.setHint("PaniGram ID получателя");
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Передать коллекционный подарок")
                .setView(recipient)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Передать", (dialog, which) -> {
                    String publicId = recipient.getText().toString().trim();
                    new AlertDialog.Builder(getParentActivity())
                            .setTitle("Подтвердить передачу?")
                            .setMessage("Подарок будет передан аккаунту " + publicId + ". Отменить передачу нельзя.")
                            .setNegativeButton("Назад", null)
                            .setPositiveButton("Подтвердить", (d, w) -> transfer(instanceId, publicId))
                            .show();
                }).show();
    }

    private void transfer(long instanceId, String recipientPublicId) {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText("Передаём подарок…");
        PaniGramRepository.getInstance().transferGift(getParentActivity(), instanceId,
                recipientPublicId, new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                Toast.makeText(getParentActivity(), "Подарок передан", Toast.LENGTH_LONG).show();
                loadAll();
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText(message == null ? "Не удалось передать подарок" : message);
            }
        });
    }

    private LinearLayout.LayoutParams weightedCardParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        return lp;
    }

    private void addSubheading(String value) {
        TextView view = new TextView(getParentActivity());
        view.setText(value);
        view.setTextSize(17);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(16);
        lp.bottomMargin = dp(9);
        content.addView(view, lp);
    }

    private void addEmpty(String value) {
        TextView view = new TextView(getParentActivity());
        view.setText(value);
        view.setTextSize(14);
        view.setTextColor(0xff99999f);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(18), dp(26), dp(18), dp(26));
        view.setBackground(round(0xff19191d, 16));
        content.addView(view, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void loadGiftImage(String imageUrl, ImageView image, TextView fallback) {
        if (imageUrl == null || imageUrl.isEmpty()) return;
        final String resolvedImageUrl = imageUrl.startsWith("/")
                ? PaniGramApiClient.BASE_URL + imageUrl : imageUrl;
        try {
            android.net.Uri uri = android.net.Uri.parse(resolvedImageUrl);
            if (!"https".equals(uri.getScheme())
                    || !"panigram-api.verulka1997.workers.dev".equals(uri.getHost())
                    || uri.getPath() == null || !uri.getPath().startsWith("/v1/gifts/assets/")) {
                return;
            }
        } catch (Throwable ignored) {
            return;
        }
        new Thread(() -> {
            HttpURLConnection connection = null;
            Bitmap bitmap = null;
            try {
                connection = (HttpURLConnection) new URL(resolvedImageUrl).openConnection();
                connection.setConnectTimeout(7000);
                connection.setReadTimeout(7000);
                connection.setRequestMethod("GET");
                connection.setInstanceFollowRedirects(false);
                connection.connect();
                if (connection.getResponseCode() == 200) {
                    try (java.io.InputStream input = connection.getInputStream()) {
                        bitmap = BitmapFactory.decodeStream(input);
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (connection != null) connection.disconnect();
            }
            final Bitmap loaded = bitmap;
            if (loaded != null && getParentActivity() != null) {
                getParentActivity().runOnUiThread(() -> {
                    if (isFinished || image.getParent() == null) return;
                    image.setImageBitmap(loaded);
                    fallback.setVisibility(View.GONE);
                });
            }
        }, "PaniGramGiftImage").start();
    }

    private String giftEmoji(String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        if (n.contains("heart") || n.contains("серд")) return "💝";
        if (n.contains("bear") || n.contains("мишка") || n.contains("медвед")) return "🧸";
        if (n.contains("rose") || n.contains("роз")) return "🌹";
        if (n.contains("cake") || n.contains("торт")) return "🎂";
        if (n.contains("rocket") || n.contains("ракет")) return "🚀";
        if (n.contains("ring") || n.contains("кольц")) return "💍";
        if (n.contains("trophy") || n.contains("кубок")) return "🏆";
        if (n.contains("star") || n.contains("звезд")) return "⭐";
        if (n.contains("gift") || n.contains("подар")) return "🎁";
        return "🎁";
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private int dp(float value) { return AndroidUtilities.dp(value); }
}
