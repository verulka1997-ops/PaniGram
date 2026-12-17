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
    private boolean loadHadError;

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
        loadHadError = false;
        refreshButton.setEnabled(false);
        statusView.setText("Обновляем данные…");
        content.removeAllViews();
        final boolean[] done = {false, false, false};
        final JSONObject[] responses = new JSONObject[3];
        PaniGramRepository.Result<JSONObject> walletCallback = new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinishing() || isDestroyed()) return;
                responses[0] = response;
                done[0] = true;
                finishIfReady(done, responses);
            }
            @Override public void onError(int code, String message) {
                if (isFinishing() || isDestroyed()) return;
                done[0] = true;
                showLoadError(message);
                finishIfReady(done, responses);
            }
        };
        PaniGramRepository.Result<JSONObject> catalogCallback = new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinishing() || isDestroyed()) return;
                responses[1] = response;
                done[1] = true;
                finishIfReady(done, responses);
            }
            @Override public void onError(int code, String message) {
                if (isFinishing() || isDestroyed()) return;
                done[1] = true;
                showLoadError(message);
                finishIfReady(done, responses);
            }
        };
        PaniGramRepository.Result<JSONObject> inventoryCallback = new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinishing() || isDestroyed()) return;
                responses[2] = response;
                done[2] = true;
                finishIfReady(done, responses);
            }
            @Override public void onError(int code, String message) {
                if (isFinishing() || isDestroyed()) return;
                done[2] = true;
                showLoadError(message);
                finishIfReady(done, responses);
            }
        };

        PaniGramRepository.getInstance().loadWallet(getApplicationContext(), walletCallback);
        PaniGramRepository.getInstance().loadGiftCatalog(catalogCallback);
        PaniGramRepository.getInstance().loadGiftInventory(getApplicationContext(), inventoryCallback);
    }

    private void addInventoryItem(JSONObject gift) {
        String title = gift.optString("name", "Подарок");
        String serial = gift.optString("uniqueNumber", "");
        long instanceId = gift.optLong("instanceId", 0L);
        boolean collectible = gift.optBoolean("isCollectible", false);
        addSection(title + (serial.isEmpty() ? "" : " · " + serial));
        JSONObject metadata = gift.optJSONObject("metadata");
        JSONObject chosen = metadata == null ? null : metadata.optJSONObject("attributes");
        if (chosen != null) {
            appendGiftAttribute(chosen, "model", "Модель");
            appendGiftAttribute(chosen, "pattern", "Узор");
            appendGiftAttribute(chosen, "backdrop", "Фон");
        }
        if (!collectible && gift.optBoolean("canUpgrade", false)) {
            long cost = gift.optLong("upgradePricePaniStars", 0L);
            Button upgrade = new Button(this);
            upgrade.setText("Улучшить · " + cost + " PaniStars");
            upgrade.setAllCaps(false);
            upgrade.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Улучшить подарок?")
                    .setMessage("Сохранить сведения об изначальном отправителе?")
                    .setNegativeButton("Отмена", null)
                    .setNeutralButton("Без сведений", (d, w) -> upgradeGift(instanceId, false))
                    .setPositiveButton("Сохранить", (d, w) -> upgradeGift(instanceId, true))
                    .show());
            content.addView(upgrade, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        } else if (!collectible) {
            addText("У этого обычного подарка нет улучшения в Telegram.");
        }
        Button transfer = new Button(this);
        transfer.setText("Передать подарок");
        transfer.setAllCaps(false);
        transfer.setOnClickListener(v -> showTransferDialog(instanceId));
        content.addView(transfer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
    }

    private void appendGiftAttribute(JSONObject attributes, String key, String label) {
        JSONObject value = attributes.optJSONObject(key);
        if (value == null) return;
        String name = value.optString("name", value.optString("title", ""));
        if (!name.isEmpty()) addText(label + ": " + name);
    }

    private void upgradeGift(long instanceId, boolean keepOriginalDetails) {
        if (loading) return;
        loading = true;
        refreshButton.setEnabled(false);
        PaniGramRepository.getInstance().upgradeGift(getApplicationContext(), instanceId,
                keepOriginalDetails, new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(PaniGramWalletActivity.this, "Подарок стал коллекционным", Toast.LENGTH_LONG).show();
                loading = false;
                loadAll();
            }
            @Override public void onError(int code, String message) {
                if (isFinishing() || isDestroyed()) return;
                loading = false;
                refreshButton.setEnabled(true);
                Toast.makeText(PaniGramWalletActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showTransferDialog(long instanceId) {
        android.widget.EditText recipient = new android.widget.EditText(this);
        recipient.setSingleLine(true);
        recipient.setHint("PaniGram ID получателя");
        new AlertDialog.Builder(this)
                .setTitle("Передать коллекционный подарок")
                .setView(recipient)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Передать", (dialog, which) -> {
                    String publicId = recipient.getText().toString().trim();
                    new AlertDialog.Builder(this)
                            .setTitle("Подтвердить передачу?")
                            .setMessage("Подарок будет передан аккаунту " + publicId + ". Отменить передачу после выполнения нельзя.")
                            .setNegativeButton("Назад", null)
                            .setPositiveButton("Подтвердить", (d, w) -> transfer(instanceId, publicId))
                            .show();
                }).show();
    }

    private void transfer(long instanceId, String recipientPublicId) {
        if (loading) return;
        loading = true;
        refreshButton.setEnabled(false);
        PaniGramRepository.getInstance().transferGift(getApplicationContext(),
                instanceId, recipientPublicId, new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(PaniGramWalletActivity.this, "Подарок передан", Toast.LENGTH_LONG).show();
                loading = false;
                loadAll();
            }
            @Override public void onError(int code, String message) {
                if (isFinishing() || isDestroyed()) return;
                loading = false;
                refreshButton.setEnabled(true);
                Toast.makeText(PaniGramWalletActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void upgrade(long instanceId) {
        if (loading) return;
        loading = true;
        refreshButton.setEnabled(false);
        PaniGramRepository.getInstance().upgradeGift(getApplicationContext(),
                instanceId, new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(PaniGramWalletActivity.this, "Подарок улучшен", Toast.LENGTH_LONG).show();
                loading = false;
                loadAll();
            }
            @Override public void onError(int code, String message) {
                if (isFinishing() || isDestroyed()) return;
                loading = false;
                refreshButton.setEnabled(true);
                Toast.makeText(PaniGramWalletActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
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
        if (loading) return;
        loading = true;
        refreshButton.setEnabled(false);
        PaniGramRepository.getInstance().purchaseGift(getApplicationContext(), giftId,
                new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(PaniGramWalletActivity.this,
                        "Подарок добавлен в инвентарь", Toast.LENGTH_LONG).show();
                loading = false;
                loadAll();
            }
            @Override public void onError(int code, String message) {
                if (isFinishing() || isDestroyed()) return;
                loading = false;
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
        loadHadError = true;
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void finishIfReady(boolean[] done, JSONObject[] responses) {
        if (done[0] && done[1] && done[2]) {
            content.removeAllViews();
            if (responses[0] != null) renderWallet(responses[0]);
            else balanceView.setText("Баланс недоступен");
            if (responses[1] != null) renderCatalog(responses[1]);
            if (responses[2] != null) renderInventory(responses[2]);
            loading = false;
            refreshButton.setEnabled(true);
            statusView.setText(loadHadError
                    ? "Не все данные удалось загрузить"
                    : "Данные PaniGram обновлены");
        }
    }

    private void renderWallet(JSONObject response) {
        balanceView.setText(response.optLong("balance", 0L) + " PaniStars");
        addSection("История операций");
        JSONArray transactions = response.optJSONArray("transactions");
        if (transactions == null || transactions.length() == 0) {
            addText("Операций пока нет.");
            return;
        }
        for (int i = 0; i < transactions.length(); i++) {
            JSONObject tx = transactions.optJSONObject(i);
            if (tx == null) continue;
            long amount = tx.optLong("amount", 0L);
            String description = tx.optString("description", tx.optString("type", "Операция"));
            addText(description + " · " + (amount > 0 ? "+" : "") + amount);
        }
    }

    private void renderCatalog(JSONObject response) {
        addSection("Каталог подарков");
        JSONArray items = response.optJSONArray("items");
        if (items == null || items.length() == 0) {
            addText("Каталог пока пуст. Подарки появятся после загрузки проверенных карточек в каталог PaniGram.");
            return;
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null) addCatalogItem(item);
        }
    }

    private void renderInventory(JSONObject response) {
        addSection("Мои подарки");
        JSONArray gifts = response.optJSONArray("gifts");
        if (gifts == null || gifts.length() == 0) {
            addText("У тебя пока нет подарков.");
            return;
        }
        for (int i = 0; i < gifts.length(); i++) {
            JSONObject gift = gifts.optJSONObject(i);
            if (gift != null) addInventoryItem(gift);
        }
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) {
        return AndroidUtilities.dp(value);
    }
}
