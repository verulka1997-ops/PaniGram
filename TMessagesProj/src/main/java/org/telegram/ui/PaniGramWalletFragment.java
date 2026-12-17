package org.telegram.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.EditText;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.messenger.PaniGramSession;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;

/** Wallet and gift catalog inside the native PaniGram navigation stack. */
public final class PaniGramWalletFragment extends PaniGramBaseFragment {
    private LinearLayout content;
    private TextView balance;
    private TextView status;
    private boolean loading;

    @Override
    protected android.view.View createView(android.content.Context context) {
        int bg = color(Theme.key_windowBackgroundWhite, 0xff111117);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        actionBar = new ActionBar(context);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, bg));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle("PaniStars и подарки");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                    if (getParentActivity() instanceof PaniGramNavigationActivity) {
                        ((PaniGramNavigationActivity) getParentActivity())
                                .setBottomNavigationVisible(true);
                    }
                }
            }
        });
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        status = new TextView(context);
        status.setText("Загружаем кошелёк…");
        status.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        status.setPadding(dp(18), dp(10), dp(18), dp(6));
        root.addView(status);

        balance = new TextView(context);
        balance.setText("— " + PaniGramRepository.getInstance().remoteCurrencyLabel(context));
        balance.setTextSize(25);
        balance.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        balance.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        balance.setPadding(dp(18), dp(6), dp(18), dp(12));
        root.addView(balance);

        Button refresh = new Button(context);
        refresh.setText("Обновить");
        refresh.setAllCaps(false);
        refresh.setOnClickListener(v -> loadAll());
        root.addView(refresh, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        ScrollView scroll = new ScrollView(context);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        loadAll();
        return root;
    }

    private void loadAll() {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText("Обновляем данные…");
        content.removeAllViews();
        final boolean[] done = {false, false, false};
        final JSONObject[] result = new JSONObject[3];
        final boolean[] errors = new boolean[3];
        PaniGramRepository.Result<JSONObject> walletCb = callback(0, done, result, errors);
        PaniGramRepository.Result<JSONObject> catalogCb = callback(1, done, result, errors);
        PaniGramRepository.Result<JSONObject> inventoryCb = callback(2, done, result, errors);
        PaniGramRepository.getInstance().loadWallet(getParentActivity(), walletCb);
        PaniGramRepository.getInstance().loadGiftCatalog(catalogCb);
        PaniGramRepository.getInstance().loadGiftInventory(getParentActivity(), inventoryCb);
    }

    private PaniGramRepository.Result<JSONObject> callback(int index, boolean[] done, JSONObject[] result, boolean[] errors) {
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
                status.setText("Часть данных недоступна: " + (message == null ? "ошибка сервера" : message));
                renderWhenReady(done, result, errors);
                if (code == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        };
    }

    private void renderWhenReady(boolean[] done, JSONObject[] result, boolean[] errors) {
        if (!done[0] || !done[1] || !done[2]) return;
        loading = false;
        content.removeAllViews();
        if (result[0] != null) {
            balance.setText(result[0].optLong("balance", 0L) + " " + PaniGramRepository.getInstance().remoteCurrencyLabel(getParentActivity()));
            section("История операций");
            JSONArray txs = result[0].optJSONArray("transactions");
            if (txs == null || txs.length() == 0) text("Операций пока нет.");
            else for (int i = 0; i < txs.length(); i++) {
                JSONObject tx = txs.optJSONObject(i);
                if (tx != null) text(tx.optString("description", tx.optString("type", "Операция"))
                        + " · " + tx.optLong("amount", 0L));
            }
        } else balance.setText("Баланс недоступен");
        if (result[1] != null) {
            section("Каталог подарков");
            JSONArray items = result[1].optJSONArray("items");
            if (items == null || items.length() == 0) text("Каталог пока пуст. Сервер ещё не получил список обычных подарков.");
            else for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item != null) renderGift(item);
            }
        }
        if (result[2] != null) {
            section("Мои подарки");
            JSONArray gifts = result[2].optJSONArray("gifts");
            if (gifts == null || gifts.length() == 0) text("У тебя пока нет подарков.");
            else for (int i = 0; i < gifts.length(); i++) {
                JSONObject gift = gifts.optJSONObject(i);
                if (gift != null) renderInventoryGift(gift);
            }
        }
        status.setText(errors[0] || errors[1] || errors[2]
                ? "Часть данных недоступна — попробуй обновить"
                : "Данные PaniGram обновлены");
    }

    private void renderGift(JSONObject item) {
        String name = item.optString("name", "Подарок");
        long id = item.optLong("id", 0L);
        long price = item.optLong("pricePaniStars", 0L);
        section(name);
        String imageUrl = item.optString("imageUrl", "");
        if (!imageUrl.isEmpty()) {
            BackupImageView preview = new BackupImageView(getParentActivity());
            preview.setImage(imageUrl, "120_120", null);
            content.addView(preview, new LinearLayout.LayoutParams(dp(112), dp(112)));
        }
        text("Базовый подарок · без улучшения");
        String description = item.optString("description", "");
        if (!description.isEmpty()) text(description);
        text("Цена: " + price + " PaniStars");
        long upgradePrice = item.optLong("telegramUpgradeStarCount", 0L);
        long variants = item.optLong("telegramUniqueVariantCount", 0L);
        if (variants > 0) text("Вариантов после улучшения: " + variants);
        if (upgradePrice > 0) text("Улучшение: " + upgradePrice + " PaniStars");
        if (item.optBoolean("telegramSoldOut", false)) text("Сейчас распродан");
        if (item.optBoolean("telegramIsAuction", false)) text("Только через аукцион Telegram");
        Button buy = new Button(getParentActivity());
        buy.setText("Купить себе");
        buy.setAllCaps(false);
        buy.setEnabled(id > 0 && price >= 0 &&
                !item.optBoolean("telegramSoldOut", false) &&
                !item.optBoolean("telegramIsAuction", false));
        buy.setOnClickListener(v -> new AlertDialog.Builder(getParentActivity())
                .setTitle("Купить «" + name + "»?")
                .setMessage("Стоимость: " + price + " PaniStars.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Купить", (d, w) -> purchase(id))
                .show());
        content.addView(buy, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
    }

    private void renderInventoryGift(JSONObject gift) {
        String name = gift.optString("name", "Подарок");
        String serial = gift.optString("uniqueNumber", "");
        long instanceId = gift.optLong("instanceId", 0L);
        boolean collectible = gift.optBoolean("isCollectible", false);
        section(name + (serial.isEmpty() ? "" : " · " + serial));
        String imageUrl = gift.optString("imageUrl", "");
        if (!imageUrl.isEmpty()) {
            BackupImageView preview = new BackupImageView(getParentActivity());
            preview.setImage(imageUrl, "120_120", null);
            content.addView(preview, new LinearLayout.LayoutParams(dp(112), dp(112)));
        }
        text(collectible ? "Коллекционный подарок" : "Обычный подарок · куплен в PaniGram");
        JSONObject metadata = gift.optJSONObject("metadata");
        JSONObject chosen = metadata == null ? null : metadata.optJSONObject("attributes");
        if (chosen != null) {
            appendAttribute(chosen, "model", "Модель");
            appendAttribute(chosen, "pattern", "Узор");
            appendAttribute(chosen, "backdrop", "Фон");
        }
        text("PaniGram ID подарка: " + gift.optString("publicId", ""));
        Button action = new Button(getParentActivity());
        action.setAllCaps(false);
        if (collectible) {
            action.setText("Передать");
            action.setOnClickListener(v -> showTransferDialog(instanceId));
        } else {
            JSONObject catalogAttributes = gift.optJSONObject("attributes");
            boolean hasModels = catalogAttributes != null &&
                    catalogAttributes.optJSONArray("models") != null &&
                    catalogAttributes.optJSONArray("models").length() > 0;
            boolean hasPatterns = catalogAttributes != null &&
                    catalogAttributes.optJSONArray("patterns") != null &&
                    catalogAttributes.optJSONArray("patterns").length() > 0;
            boolean hasBackdrops = catalogAttributes != null &&
                    catalogAttributes.optJSONArray("backdrops") != null &&
                    catalogAttributes.optJSONArray("backdrops").length() > 0;
            long upgradePrice = gift.optLong("telegramUpgradeStarCount", 0L);
            boolean canUpgrade = hasModels && hasPatterns && hasBackdrops &&
                    upgradePrice > 0 && instanceId > 0;
            if (catalogAttributes != null &&
                    "panigram_generated".equals(catalogAttributes.optString("templateSource"))) {
                text("Доступны фирменные варианты PaniGram: модель, узор и фон.");
            }
            action.setText(canUpgrade
                    ? "Улучшить за " + upgradePrice + " PaniStars"
                    : "Варианты улучшения ещё не загружены");
            action.setEnabled(canUpgrade);
            action.setOnClickListener(v -> new AlertDialog.Builder(getParentActivity())
                    .setTitle("Улучшить подарок?")
                    .setMessage("Будут случайно выбраны модель, узор и фон. Стоимость: " +
                            upgradePrice + " PaniStars.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Улучшить", (dialog, which) -> upgrade(instanceId))
                    .show());
        }
        content.addView(action, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        if (!collectible) {
            Button transferButton = new Button(getParentActivity());
            transferButton.setText("Передать подарок");
            transferButton.setAllCaps(false);
            transferButton.setOnClickListener(v -> showTransferDialog(instanceId));
            content.addView(transferButton, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        }
    }

    private void appendAttribute(JSONObject attributes, String key, String label) {
        JSONObject value = attributes.optJSONObject(key);
        if (value == null) return;
        String name = value.optString("name", value.optString("title", ""));
        if (!name.isEmpty()) text(label + ": " + name);
    }

    private void showTransferDialog(long instanceId) {
        if (getParentActivity() == null) return;
        EditText recipient = new EditText(getParentActivity());
        recipient.setSingleLine(true);
        recipient.setHint("PaniGram ID получателя");
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Передать подарок")
                .setView(recipient)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Передать", (dialog, which) -> {
                    String publicId = recipient.getText().toString().trim();
                    new AlertDialog.Builder(getParentActivity())
                            .setTitle("Подтвердить передачу?")
                            .setMessage("Подарок будет передан аккаунту " + publicId + ". Отменить передачу после выполнения нельзя.")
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
                if (code == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        });
    }

    private void upgrade(long instanceId) {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText("Улучшаем подарок…");
        PaniGramRepository.getInstance().upgradeGift(getParentActivity(), instanceId,
                new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                Toast.makeText(getParentActivity(), "Подарок улучшен", Toast.LENGTH_LONG).show();
                loadAll();
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText(message == null ? "Не удалось улучшить подарок" : message);
                if (code == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        });
    }

    private void purchase(long giftId) {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText("Покупаем подарок…");
        PaniGramRepository.getInstance().purchaseGift(getParentActivity(), giftId,
                new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText("Подарок добавлен в инвентарь");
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
        });
    }

    private void section(String value) {
        TextView view = new TextView(getParentActivity());
        view.setText(value);
        view.setTextSize(18);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(14);
        params.bottomMargin = dp(5);
        content.addView(view, params);
    }

    private void text(String value) {
        TextView view = new TextView(getParentActivity());
        view.setText(value);
        view.setTextSize(14);
        view.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.LTGRAY));
        view.setPadding(0, dp(4), 0, dp(4));
        content.addView(view);
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }
    private int dp(float value) { return AndroidUtilities.dp(value); }
}
