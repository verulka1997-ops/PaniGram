package org.telegram.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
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
        actionBar.setTitle("Stars и подарки");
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
        final boolean[] done = {false, false, false, false};
        final JSONObject[] result = new JSONObject[4];
        final boolean[] errors = new boolean[4];
        PaniGramRepository.Result<JSONObject> walletCb = callback(0, done, result, errors);
        PaniGramRepository.Result<JSONObject> catalogCb = callback(1, done, result, errors);
        PaniGramRepository.Result<JSONObject> inventoryCb = callback(2, done, result, errors);
        PaniGramRepository.Result<JSONObject> collectibleCb = callback(3, done, result, errors);
        PaniGramRepository.getInstance().loadWallet(getParentActivity(), walletCb);
        PaniGramRepository.getInstance().loadGiftCatalog(catalogCb);
        PaniGramRepository.getInstance().loadGiftInventory(getParentActivity(), inventoryCb);
        PaniGramRepository.getInstance().loadCollectibleCatalog(collectibleCb);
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
        if (!done[0] || !done[1] || !done[2] || !done[3]) return;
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
                if (item != null) renderGift(item, false);
            }
        }
        if (result[3] != null) {
            section("Коллекционные подарки");
            JSONArray collectibleItems = result[3].optJSONArray("items");
            if (collectibleItems == null || collectibleItems.length() == 0) text("Коллекционный каталог пока не импортирован.");
            else for (int i = 0; i < collectibleItems.length(); i++) {
                JSONObject item = collectibleItems.optJSONObject(i);
                if (item != null) renderGift(item, true);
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
        status.setText(errors[0] || errors[1] || errors[2] || errors[3] || errors[3]
                ? "Часть данных недоступна — попробуй обновить"
                : "Данные PaniGram обновлены");
    }

    private void renderGift(JSONObject item, boolean collectible) {
        String name = item.optString("name", collectible ? "Коллекционный подарок" : "Подарок");
        long id = item.optLong("id", 0L);
        long price = item.optLong("priceStars", item.optLong("pricePaniStars", 0L));
        section(name);
        String imageUrl = giftImageUrl(item);
        if (!imageUrl.isEmpty()) {
            BackupImageView preview = new BackupImageView(getParentActivity());
            preview.setImage(imageUrl, "120_120", null);
            content.addView(preview, new LinearLayout.LayoutParams(dp(112), dp(112)));
        }
        text(collectible ? "Коллекционный подарок PaniGram" : "Обычный подарок PaniGram");
        String description = item.optString("description", "");
        if (!description.isEmpty()) text(description);
        JSONObject giftAttributes = item.optJSONObject("attributes");
        if (collectible && giftAttributes != null) {
            String baseName = giftAttributes.optString("baseName", "");
            String serial = giftAttributes.optString("uniqueNumber", "");
            if (!baseName.isEmpty()) text("Исходный подарок: " + baseName);
            if (!serial.isEmpty()) text("Оригинальный номер: " + serial);
            JSONObject details = giftAttributes.optJSONObject("attributes");
            if (details != null) {
                appendAttribute(details, "model", "Модель");
                appendAttribute(details, "pattern", "Символ");
                appendAttribute(details, "backdrop", "Фон");
            }
            if (giftAttributes.optBoolean("isFromBlockchain", false)) {
                text("Источник: TON blockchain (в PaniGram хранится как импортированная запись)");
            }
        }
        boolean available = id > 0 && price > 0 &&
                !item.optBoolean("telegramSoldOut", false) &&
                !item.optBoolean("telegramIsAuction", false);
        if (price > 0) text("Цена: " + price + " Stars");
        else if (collectible) text("Не выставлен на продажу в PaniGram");
        else text("Цена пока не загружена");
        if (item.optBoolean("telegramSoldOut", false)) text("Сейчас распродан");
        if (item.optBoolean("telegramIsAuction", false)) text("Только через аукцион PaniGram");
        if (available) {
            Button buy = new Button(getParentActivity());
            buy.setText("Купить себе");
            buy.setAllCaps(false);
            buy.setOnClickListener(v -> new AlertDialog.Builder(getParentActivity())
                    .setTitle("Купить «" + name + "» себе?")
                    .setMessage("Стоимость: " + price + " Stars.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Купить", (d, w) -> purchase(id, collectible, null, null))
                    .show());
            content.addView(buy, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
            Button gift = new Button(getParentActivity());
            gift.setText("Подарить пользователю");
            gift.setAllCaps(false);
            boolean canPrepayUpgrade = !collectible && item.optLong("telegramUpgradeStarCount", 0L) > 0L
                    && giftAttributes != null
                    && giftAttributes.optJSONArray("models") != null
                    && giftAttributes.optJSONArray("patterns") != null
                    && giftAttributes.optJSONArray("backdrops") != null
                    && giftAttributes.optJSONArray("models").length() > 0
                    && giftAttributes.optJSONArray("patterns").length() > 0
                    && giftAttributes.optJSONArray("backdrops").length() > 0;
            long upgradePrice = item.optLong("telegramUpgradeStarCount", 0L);
            gift.setOnClickListener(v -> showGiftPurchaseDialog(id, collectible, name, price,
                    canPrepayUpgrade, upgradePrice));
            content.addView(gift, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        }
    }

    private void renderInventoryGift(JSONObject gift) {
        String name = gift.optString("name", "Подарок");
        String serial = gift.optString("uniqueNumber", "");
        long instanceId = gift.optLong("instanceId", 0L);
        boolean collectible = gift.optBoolean("isCollectible", false);
        section(name + (serial.isEmpty() ? "" : " · " + serial));
        String imageUrl = giftImageUrl(gift);
        if (!imageUrl.isEmpty()) {
            BackupImageView preview = new BackupImageView(getParentActivity());
            preview.setImage(imageUrl, "120_120", null);
            content.addView(preview, new LinearLayout.LayoutParams(dp(112), dp(112)));
        }
        JSONObject metadata = gift.optJSONObject("metadata");
        boolean createdInsidePaniGram = metadata != null
                && "panigram_internal_upgrade".equals(metadata.optString("upgradeSource", ""));
        text(collectible
                ? (createdInsidePaniGram ? "Коллекционный подарок PaniGram" : "Коллекционный подарок PaniGram")
                : "Обычный подарок · куплен в PaniGram");
        if (metadata != null) {
            String sender = metadata.optString("giftedBy", "");
            String note = metadata.optString("giftMessage", "");
            if (!sender.isEmpty()) text("Отправитель: " + sender);
            if (!note.isEmpty()) text("Сообщение: " + note);
        }
        if (!collectible && gift.optBoolean("canConvert", false)) {
            long convertAmount = gift.optLong("convertStarsStars", gift.optLong("convertStarsPaniStars", 0L));
            Button convert = new Button(getParentActivity());
            convert.setText("Обменять на " + convertAmount + " Stars");
            convert.setAllCaps(false);
            convert.setOnClickListener(v -> new AlertDialog.Builder(getParentActivity())
                    .setTitle("Обменять подарок?")
                    .setMessage("Подарок будет навсегда удалён из коллекции, а на баланс поступит "
                            + convertAmount + " Stars. Отменить это действие нельзя.")
                    .setNegativeButton("Оставить подарок", null)
                    .setPositiveButton("Обменять", (dialog, which) -> convertGift(instanceId))
                    .show());
            content.addView(convert, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        }
        boolean savedOnProfile = gift.optBoolean("isSaved", false);
        boolean pinnedOnProfile = gift.optBoolean("isPinned", false);
        Button saveProfile = new Button(getParentActivity());
        saveProfile.setText(savedOnProfile ? "Убрать с профиля" : "Показать в профиле");
        saveProfile.setAllCaps(false);
        saveProfile.setOnClickListener(v -> updateGiftProfileState(instanceId,
                !savedOnProfile, false));
        content.addView(saveProfile, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        if (savedOnProfile) {
            Button pinProfile = new Button(getParentActivity());
            pinProfile.setText(pinnedOnProfile ? "Открепить от начала профиля" : "Закрепить в начале профиля");
            pinProfile.setAllCaps(false);
            pinProfile.setOnClickListener(v -> updateGiftProfileState(instanceId, true, !pinnedOnProfile));
            content.addView(pinProfile, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        }
        JSONObject chosen = metadata == null ? null : metadata.optJSONObject("attributes");
        if (chosen != null) {
            appendAttribute(chosen, "model", "Модель");
            appendAttribute(chosen, "pattern", "Узор");
            appendAttribute(chosen, "backdrop", "Фон");
        }
        text("PaniGram ID подарка: " + gift.optString("publicId", ""));
        if (!collectible && gift.optBoolean("canUpgrade", false)) {
            long upgradePrice = gift.optLong("upgradePriceStars", gift.optLong("upgradePricePaniStars", 0L));
            Button upgrade = new Button(getParentActivity());
            upgrade.setText("Улучшить · " + upgradePrice + " Stars");
            upgrade.setAllCaps(false);
            upgrade.setOnClickListener(v -> showUpgradePicker(instanceId, gift));
            content.addView(upgrade, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        } else if (!collectible) {
            text("У этого обычного подарка нет улучшения в PaniGram.");
        }
        Button action = new Button(getParentActivity());
        action.setText("Передать подарок");
        action.setAllCaps(false);
        action.setOnClickListener(v -> showTransferDialog(instanceId));
        content.addView(action, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
    }

    private void updateGiftProfileState(long instanceId, boolean saved, boolean pinned) {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText("Обновляем профиль подарков…");
        PaniGramRepository.getInstance().updateGiftProfileState(getParentActivity(),
                instanceId, saved, pinned, new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                Toast.makeText(getParentActivity(),
                        saved ? (pinned ? "Подарок закреплён в профиле" : "Подарок показан в профиле")
                                : "Подарок скрыт из профиля",
                        Toast.LENGTH_SHORT).show();
                loadAll();
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText(message == null ? "Не удалось обновить профиль подарков" : message);
                if (code == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        });
    }

    private void convertGift(long instanceId) {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText("Обмениваем подарок…");
        PaniGramRepository.getInstance().convertGift(getParentActivity(), instanceId,
                new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                long amount = response.optLong("convertedStars", 0L);
                Toast.makeText(getParentActivity(), "Начислено " + amount + " Stars",
                        Toast.LENGTH_LONG).show();
                loadAll();
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText(message == null ? "Не удалось обменять подарок" : message);
                if (code == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        });
    }

    private String giftAttributeLabel(JSONObject item) {
        if (item == null) return "Вариант";
        String name = item.optString("name", item.optString("title",
                item.optString("alt", item.optString("id", ""))));
        return name.isEmpty() ? "Вариант" : name;
    }

    private void showUpgradePicker(long instanceId, JSONObject gift) {
        JSONObject attributes = gift.optJSONObject("attributes");
        JSONArray models = attributes == null ? null : attributes.optJSONArray("models");
        JSONArray patterns = attributes == null ? null : attributes.optJSONArray("patterns");
        JSONArray backdrops = attributes == null ? null : attributes.optJSONArray("backdrops");
        if (models == null || patterns == null || backdrops == null ||
                models.length() == 0 || patterns.length() == 0 || backdrops.length() == 0) {
            Toast.makeText(getParentActivity(), "Данные улучшения ещё не загружены",
                    Toast.LENGTH_LONG).show();
            return;
        }
        showModelChoice(instanceId, gift, models, patterns, backdrops);
    }

    private void showModelChoice(long instanceId, JSONObject gift, JSONArray models,
                                 JSONArray patterns, JSONArray backdrops) {
        String[] labels = new String[models.length()];
        for (int i = 0; i < models.length(); i++) labels[i] = giftAttributeLabel(models.optJSONObject(i));
        new AlertDialog.Builder(getParentActivity()).setTitle("Выбери модель")
                .setItems(labels, (dialog, which) ->
                        showPatternChoice(instanceId, gift, models, patterns, backdrops, which))
                .setNegativeButton("Отмена", null).show();
    }

    private void showPatternChoice(long instanceId, JSONObject gift, JSONArray models,
                                   JSONArray patterns, JSONArray backdrops, int modelIndex) {
        String[] labels = new String[patterns.length()];
        for (int i = 0; i < patterns.length(); i++) labels[i] = giftAttributeLabel(patterns.optJSONObject(i));
        new AlertDialog.Builder(getParentActivity()).setTitle("Выбери узор")
                .setItems(labels, (dialog, which) ->
                        showBackdropChoice(instanceId, gift, models, patterns, backdrops, modelIndex, which))
                .setNegativeButton("Отмена", null).show();
    }

    private void showBackdropChoice(long instanceId, JSONObject gift, JSONArray models,
                                    JSONArray patterns, JSONArray backdrops,
                                    int modelIndex, int patternIndex) {
        String[] labels = new String[backdrops.length()];
        for (int i = 0; i < backdrops.length(); i++) labels[i] = giftAttributeLabel(backdrops.optJSONObject(i));
        new AlertDialog.Builder(getParentActivity()).setTitle("Выбери фон")
                .setItems(labels, (dialog, which) -> {
                    String summary = "Модель: " + giftAttributeLabel(models.optJSONObject(modelIndex))
                            + "\nУзор: " + giftAttributeLabel(patterns.optJSONObject(patternIndex))
                            + "\nФон: " + giftAttributeLabel(backdrops.optJSONObject(which))
                            + "\n\nСтоимость: " + gift.optLong("telegramUpgradeStarCount", 0L)
                            + " Stars. Характеристики будут выбраны заранее.";
                    new AlertDialog.Builder(getParentActivity()).setTitle("Подтвердить улучшение")
                            .setMessage(summary).setNegativeButton("Отмена", null)
                            .setPositiveButton("Улучшить", (d, w) ->
                                    upgradeGift(instanceId, true, modelIndex, patternIndex, which))
                            .show();
                }).setNegativeButton("Отмена", null).show();
    }

    private void upgradeGift(long instanceId, boolean keepOriginalDetails,
                             int modelIndex, int patternIndex, int backdropIndex) {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText("Улучшаем подарок…");
        PaniGramRepository.getInstance().upgradeGift(getParentActivity(), instanceId,
                keepOriginalDetails, modelIndex, patternIndex, backdropIndex,
                new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                Toast.makeText(getParentActivity(), "Подарок стал коллекционным", Toast.LENGTH_LONG).show();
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

    private void showGiftPurchaseDialog(long giftId, boolean collectible, String name, long price,
                                        boolean canPrepayUpgrade, long upgradePrice) {
        if (getParentActivity() == null) return;
        LinearLayout fields = new LinearLayout(getParentActivity());
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(8), dp(20), 0);
        EditText recipient = new EditText(getParentActivity());
        recipient.setSingleLine(true);
        recipient.setHint("PaniGram ID получателя");
        fields.addView(recipient, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        EditText message = new EditText(getParentActivity());
        message.setHint("Сообщение к подарку (необязательно)");
        message.setMaxLines(3);
        fields.addView(message, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(72)));
        CheckBox prepay = null;
        if (canPrepayUpgrade) {
            prepay = new CheckBox(getParentActivity());
            prepay.setText("Сразу оплатить улучшение получателю (+" + upgradePrice + " Stars)");
            fields.addView(prepay, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        CheckBox prepayOption = prepay;
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Подарить «" + name + "»")
                .setMessage("Базовая стоимость: " + price + " Stars. Подарок сразу появится в коллекции получателя.")
                .setView(fields)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Подарить", (dialog, which) -> {
                    String publicId = recipient.getText().toString().trim();
                    String note = message.getText().toString().trim();
                    if (!publicId.matches("[A-Za-z0-9]{8,20}")) {
                        status.setText("Проверь PaniGram ID получателя.");
                        return;
                    }
                    boolean prepaid = prepayOption != null && prepayOption.isChecked();
                    purchase(giftId, collectible, publicId, note, prepaid);
                }).show();
    }

    private void purchase(long giftId, boolean collectible) {
        purchase(giftId, collectible, null, null);
    }

    private void purchase(long giftId, boolean collectible, String recipientPublicId, String giftMessage) {
        purchase(giftId, collectible, recipientPublicId, giftMessage, false);
    }

    private void purchase(long giftId, boolean collectible, String recipientPublicId,
                          String giftMessage, boolean prepayUpgrade) {
        if (loading || getParentActivity() == null) return;
        loading = true;
        status.setText(recipientPublicId == null ? "Покупаем подарок…" : "Отправляем подарок…");
        PaniGramRepository.getInstance().purchaseGift(getParentActivity(), giftId, collectible,
                recipientPublicId, giftMessage, prepayUpgrade, new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText(response.optBoolean("gifted", false)
                        ? (response.optBoolean("prepaidUpgrade", false)
                            ? "Подарок отправлен, улучшение оплачено заранее"
                            : "Подарок отправлен пользователю")
                        : "Подарок добавлен в инвентарь");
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

    private String giftImageUrl(JSONObject gift) {
        // Gift artwork is imported into PaniGram storage during catalogue sync.
        // The Android client must never fetch sticker files from Telegram at runtime.
        String imageUrl = gift.optString("imageUrl", "");
        if (imageUrl.isEmpty()) return "";
        if (imageUrl.startsWith("/")) {
            return org.telegram.messenger.PaniGramApiClient.BASE_URL + imageUrl;
        }
        return imageUrl;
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
