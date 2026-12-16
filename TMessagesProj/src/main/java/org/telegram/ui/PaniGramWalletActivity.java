package org.telegram.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;

/** PaniStars balance, deterministic gift catalog and owned inventory. */
public final class PaniGramWalletActivity extends Activity {
    private LinearLayout content;
    private TextView balanceView;
    private TextView statusView;
    private Button refreshButton;
    private boolean loading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int background = color(Theme.key_windowBackgroundWhite, Color.rgb(17, 17, 23));
        getWindow().setStatusBarColor(color(Theme.key_actionBarDefault, background));
        getWindow().setNavigationBarColor(background);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        ActionBar actionBar = new ActionBar(this);
        actionBar.setAddToContainer(false);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, background));
        actionBar.setBackButtonImage(org.telegram.messenger.R.drawable.ic_ab_back);
        actionBar.setTitle("PaniStars и подарки");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        actionBar.getBackButton().setOnClickListener(v -> finish());
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        statusView = new TextView(this);
        statusView.setText("Загружаем кошелёк…");
        statusView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        statusView.setPadding(dp(18), dp(10), dp(18), dp(4));
        root.addView(statusView);

        balanceView = new TextView(this);
        balanceView.setText("— PaniStars");
        balanceView.setTextSize(25);
        balanceView.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        balanceView.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        balanceView.setPadding(dp(18), dp(4), dp(18), dp(10));
        root.addView(balanceView);

        TextView currencyNote = new TextView(this);
        currencyNote.setText("PaniStars — внутренняя виртуальная валюта PaniGram, не деньги и не средство вывода средств.");
        currencyNote.setTextSize(12);
        currencyNote.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        currencyNote.setPadding(dp(18), 0, dp(18), dp(8));
        root.addView(currencyNote);

        refreshButton = new Button(this);
        refreshButton.setText("Обновить");
        refreshButton.setAllCaps(false);
        refreshButton.setOnClickListener(v -> loadAll());
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        refreshParams.setMargins(dp(14), dp(2), dp(14), dp(8));
        root.addView(refreshButton, refreshParams);

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        loadAll();
    }

    private void loadAll() {
        if (loading) return;
        loading = true;
        refreshButton.setEnabled(false);
        statusView.setText("Обновляем данные…");
        content.removeAllViews();
        final boolean[] done = {false, false, false};
        PaniGramRepository.Result<JSONObject> walletCallback = new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                balanceView.setText(response.optLong("balance", 0L) + " PaniStars");
                addSection("История операций");
                JSONArray transactions = response.optJSONArray("transactions");
                if (transactions == null || transactions.length() == 0) {
                    addText("Операций пока нет.");
                } else {
                    for (int i = 0; i < transactions.length(); i++) {
                        JSONObject tx = transactions.optJSONObject(i);
                        if (tx == null) continue;
                        long amount = tx.optLong("amount", 0L);
                        String description = tx.optString("description", tx.optString("type", "Операция"));
                        addText(description + " · " + (amount > 0 ? "+" : "") + amount);
                    }
                }
                done[0] = true;
                finishIfReady(done);
            }
            @Override public void onError(int code, String message) {
                done[0] = true;
                showLoadError(message);
                finishIfReady(done);
            }
        };
        PaniGramRepository.Result<JSONObject> catalogCallback = new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                addSection("Каталог подарков");
                JSONArray items = response.optJSONArray("items");
                if (items == null || items.length() == 0) {
                    addText("Каталог пока пуст. Подарки появятся после загрузки проверенных карточек в каталог PaniGram.");
                } else {
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject item = items.optJSONObject(i);
                        if (item != null) addCatalogItem(item);
                    }
                }
                done[1] = true;
                finishIfReady(done);
            }
            @Override public void onError(int code, String message) {
                done[1] = true;
                showLoadError(message);
                finishIfReady(done);
            }
        };
        PaniGramRepository.Result<JSONObject> inventoryCallback = new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                addSection("Мои подарки");
                JSONArray gifts = response.optJSONArray("gifts");
                if (gifts == null || gifts.length() == 0) {
                    addText("У тебя пока нет подарков.");
                } else {
                    for (int i = 0; i < gifts.length(); i++) {
                        JSONObject gift = gifts.optJSONObject(i);
                        if (gift == null) continue;
                        String title = gift.optString("name", "Подарок");
                        String serial = gift.optString("uniqueNumber", "");
                        addText(title + (serial.isEmpty() ? "" : " · " + serial)
                                + "\nID: " + gift.optString("publicId", ""));
                    }
                }
                done[2] = true;
                finishIfReady(done);
            }
            @Override public void onError(int code, String message) {
                done[2] = true;
                showLoadError(message);
                finishIfReady(done);
            }
        };

        PaniGramRepository.getInstance().loadWallet(getApplicationContext(), walletCallback);
        PaniGramRepository.getInstance().loadGiftCatalog(catalogCallback);
        PaniGramRepository.getInstance().loadGiftInventory(getApplicationContext(), inventoryCallback);
    }

    private void addCatalogItem(JSONObject item) {
        String name = item.optString("name", "Подарок");
        String description = item.optString("description", "");
        long id = item.optLong("id", 0L);
        long price = item.optLong("pricePaniStars", 0L);
        String rarity = item.optString("rarity", "");
        addSection(name);
        if (!rarity.isEmpty()) addText("Редкость: " + rarity);
        if (!description.isEmpty()) addText(description);
        addText("Цена: " + price + " PaniStars");
        Button buy = new Button(this);
        buy.setText("Купить");
        buy.setAllCaps(false);
        buy.setEnabled(id > 0 && price >= 0);
        buy.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Купить «" + name + "»?")
                .setMessage("Стоимость: " + price + " PaniStars. Покупка создаёт подарок в твоём инвентаре.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Купить", (dialog, which) -> purchase(id))
                .show());
        content.addView(buy, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
    }

    private void purchase(long giftId) {
        refreshButton.setEnabled(false);
        PaniGramRepository.getInstance().purchaseGift(getApplicationContext(), giftId,
                new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                Toast.makeText(PaniGramWalletActivity.this,
                        "Подарок добавлен в инвентарь", Toast.LENGTH_LONG).show();
                loading = false;
                loadAll();
            }
            @Override public void onError(int code, String message) {
                refreshButton.setEnabled(true);
                Toast.makeText(PaniGramWalletActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void addSection(String title) {
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(18);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(14);
        params.bottomMargin = dp(5);
        content.addView(heading, params);
    }

    private void addText(String value) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(14);
        text.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.LTGRAY));
        text.setPadding(0, dp(4), 0, dp(4));
        content.addView(text);
    }

    private void showLoadError(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void finishIfReady(boolean[] done) {
        if (done[0] && done[1] && done[2]) {
            loading = false;
            refreshButton.setEnabled(true);
            statusView.setText("Данные PaniGram обновлены");
        }
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) {
        return AndroidUtilities.dp(value);
    }
}
