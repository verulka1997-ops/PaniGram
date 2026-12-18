package org.telegram.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.messenger.PaniGramSession;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.json.JSONArray;
import org.json.JSONObject;

/** PaniGram profile rendered in the upstream fragment navigation stack. */
public final class PaniGramProfileFragment extends PaniGramBaseFragment {
    private LinearLayout content;
    private TextView status;
    private EditText bioInput;
    private TextCell saveButton;
    private boolean loading;
    private LinearLayout giftsContainer;

    @Override
    protected View createView(Context context) {
        int background = color(Theme.key_windowBackgroundWhite, Color.WHITE);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        actionBar = new ActionBar(context);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, background));
        actionBar.setTitle("Профиль");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        status = new TextView(context);
        status.setText("Загружаем профиль…");
        status.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        status.setPadding(dp(18), dp(12), dp(18), dp(8));
        status.setVisibility(View.GONE);
        root.addView(status);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(28));
        content.setBackgroundColor(background);
        content.setClipToPadding(false);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        loadProfile();
        return root;
    }

    private void loadProfile() {
        if (loading || getParentActivity() == null) return;
        loading = true;
        PaniGramRepository.getInstance().loadProfile(getParentActivity(),
                new PaniGramRepository.Result<PaniGramModels.Profile>() {
            @Override public void onSuccess(PaniGramModels.Profile profile) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText("Аккаунт PaniGram");
                render(profile);
                loadGiftProfile(profile.publicId);
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText("Не удалось загрузить профиль");
                status.setVisibility(View.VISIBLE);
                if (code == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        });
    }

    private void render(PaniGramModels.Profile profile) {
        content.removeAllViews();
        String displayName = fallback(profile.displayName, profile.username);
        LinearLayout header = new LinearLayout(getParentActivity());
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(dp(20), dp(34), dp(20), dp(18));

        ImageView avatar = new ImageView(getParentActivity());
        AvatarDrawable drawable = new AvatarDrawable();
        long avatarId = profile.publicId == null ? 1L : profile.publicId.hashCode();
        drawable.setInfo(avatarId == 0 ? 1 : avatarId, displayName, "");
        avatar.setImageDrawable(drawable);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setContentDescription("Аватар профиля");
        header.addView(avatar, new LinearLayout.LayoutParams(dp(128), dp(128)));

        TextView name = new TextView(getParentActivity());
        name.setText(displayName);
        name.setTextSize(22);
        name.setIncludeFontPadding(false);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(12);
        header.addView(name, nameParams);

        TextView username = new TextView(getParentActivity());
        username.setText("@" + fallback(profile.username, "unknown"));
        username.setTextSize(14);
        username.setIncludeFontPadding(false);
        username.setTextColor(0xff929292);
        header.addView(username);

        TextView premiumBadge = new TextView(getParentActivity());
        premiumBadge.setText(profile.premium ? "✦ PaniGram Premium · Активен" : "PaniGram Premium");
        premiumBadge.setTextSize(13);
        premiumBadge.setIncludeFontPadding(false);
        premiumBadge.setTextColor(profile.premium
                ? Theme.getColor(Theme.key_windowBackgroundWhiteBlueText)
                : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        LinearLayout.LayoutParams premiumParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        premiumParams.topMargin = dp(8);
        header.addView(premiumBadge, premiumParams);
        content.addView(header);

        LinearLayout actions = new LinearLayout(getParentActivity());
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(dp(14), dp(4), dp(14), dp(18));
        TextView editAction = profileAction("✎", "Изменить");
        TextView settingsAction = profileAction("⚙", "Настройки");
        TextView shareAction = profileAction("↗", "Поделиться");
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(0, dp(78), 1f);
        actionParams.setMargins(dp(4), 0, dp(4), 0);
        actions.addView(editAction, actionParams);
        actions.addView(settingsAction, actionParams);
        actions.addView(shareAction, actionParams);
        content.addView(actions);

        editAction.setOnClickListener(v -> {
            if (bioInput != null) {
                bioInput.requestFocus();
                bioInput.setSelection(bioInput.length());
                android.view.inputmethod.InputMethodManager keyboard =
                        (android.view.inputmethod.InputMethodManager) getParentActivity()
                                .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.showSoftInput(bioInput,
                        android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            }
        });
        settingsAction.setOnClickListener(v -> {
            if (getParentActivity() instanceof PaniGramNavigationActivity) {
                ((PaniGramNavigationActivity) getParentActivity()).openMainTab(2);
            }
        });
        shareAction.setOnClickListener(v -> {
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("text/plain");
            share.putExtra(Intent.EXTRA_TEXT, displayName + " · @" +
                    fallback(profile.username, "unknown") + " · PaniGram ID: " +
                    fallback(profile.publicId, "не указан"));
            try {
                getParentActivity().startActivity(Intent.createChooser(share, "Поделиться профилем"));
            } catch (Exception ignored) { }
        });

        addSectionLabel("ИНФОРМАЦИЯ");

        LinearLayout infoCard = new LinearLayout(getParentActivity());
        infoCard.setOrientation(LinearLayout.VERTICAL);
        infoCard.setPadding(dp(8), dp(4), dp(8), dp(4));
        infoCard.setBackground(roundBackground(0, color(Theme.key_windowBackgroundWhite, Color.WHITE), dp(12)));
        LinearLayout.LayoutParams infoCardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoCardParams.setMargins(dp(16), 0, dp(16), dp(12));
        content.addView(infoCard, infoCardParams);

        TextCell idCell = new TextCell(getParentActivity());
        idCell.setTextAndValue("PaniGram ID", fallback(profile.publicId, "не указан"), false);
        idCell.setOnClickListener(v -> copy(fallback(profile.publicId, ""), "PaniGram ID"));
        infoCard.addView(idCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));

        TextCell userCell = new TextCell(getParentActivity());
        userCell.setTextAndValue("Имя пользователя",
                "@" + fallback(profile.username, "unknown"), false);
        userCell.setOnClickListener(v -> copy("@" + fallback(profile.username, ""), "Имя пользователя"));
        infoCard.addView(userCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));
        addSectionLabel("О СЕБЕ");

        TextView bioLabel = new TextView(getParentActivity());
        bioLabel.setText("О себе");
        bioLabel.setTextSize(13);
        bioLabel.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        bioLabel.setPadding(dp(18), dp(12), dp(18), dp(7));
        content.addView(bioLabel);

        bioInput = new EditText(getParentActivity());
        bioInput.setText(profile.bio == null ? "" : profile.bio);
        bioInput.setHint("Расскажи немного о себе");
        bioInput.setTextSize(16);
        bioInput.setPadding(dp(16), dp(12), dp(16), dp(12));
        bioInput.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.BLACK));
        bioInput.setHintTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        bioInput.setBackground(roundBackground(color(Theme.key_divider, 0x22000000),
                color(Theme.key_windowBackgroundWhiteInputField, 0xfff0f0f0), dp(10)));
        bioInput.setMinLines(2);
        bioInput.setMaxLines(4);
        bioInput.setGravity(Gravity.TOP | Gravity.START);
        bioInput.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(160)});
        LinearLayout.LayoutParams bioParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bioParams.setMargins(dp(16), 0, dp(16), dp(4));
        content.addView(bioInput, bioParams);

        saveButton = new TextCell(getParentActivity());
        saveButton.setText("Сохранить описание", true);
        saveButton.setTextColor(color(Theme.key_windowBackgroundWhiteBlueText, 0xff3390ec));
        saveButton.setOnClickListener(v -> saveBio());
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52));
        saveParams.setMargins(dp(4), dp(4), dp(4), dp(8));
        content.addView(saveButton, saveParams);
        addSectionLabel("ПРОФИЛЬ");

        TextCell avatarCell = new TextCell(getParentActivity());
        avatarCell.setTextAndValue("Аватар",
                profile.avatarUrl == null || profile.avatarUrl.isEmpty()
                        ? "Не установлен" : "Ссылка сохранена", false);
        content.addView(avatarCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));

        addSectionLabel("ПОДАРКИ В ПРОФИЛЕ");
        giftsContainer = new LinearLayout(getParentActivity());
        giftsContainer.setOrientation(LinearLayout.VERTICAL);
        giftsContainer.setPadding(dp(16), dp(4), dp(16), dp(16));
        content.addView(giftsContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addGiftText("Загружаем подарки…");
    }

    private void loadGiftProfile(String publicId) {
        if (getParentActivity() == null || giftsContainer == null) return;
        PaniGramRepository.getInstance().loadGiftProfile(publicId,
                new PaniGramRepository.Result<JSONObject>() {
            @Override public void onSuccess(JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null || giftsContainer == null) return;
                giftsContainer.removeAllViews();
                JSONArray gifts = response.optJSONArray("gifts");
                if (gifts == null || gifts.length() == 0) {
                    addGiftText("Подарки, которые пользователь показывает в профиле, появятся здесь.");
                    return;
                }
                for (int i = 0; i < gifts.length(); i++) {
                    JSONObject gift = gifts.optJSONObject(i);
                    if (gift == null) continue;
                    String name = gift.optString("name", "Подарок");
                    String serial = gift.optString("uniqueNumber", "");
                    LinearLayout card = new LinearLayout(getParentActivity());
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setPadding(dp(12), dp(10), dp(12), dp(10));
                    card.setBackground(roundBackground(color(Theme.key_divider, 0x22000000),
                            color(Theme.key_windowBackgroundWhite, Color.WHITE), dp(10)));
                    LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    cardParams.bottomMargin = dp(8);
                    giftsContainer.addView(card, cardParams);
                    String imageUrl = gift.optString("imageUrl", "");
                    if (imageUrl.isEmpty()) {
                        String stickerFileId = gift.optString("stickerFileId", "");
                        if (!stickerFileId.isEmpty()) {
                            imageUrl = org.telegram.messenger.PaniGramApiClient.BASE_URL
                                    + "/v1/gifts/sticker?file_id=" + android.net.Uri.encode(stickerFileId);
                        }
                    }
                    if (!imageUrl.isEmpty()) {
                        BackupImageView preview = new BackupImageView(getParentActivity());
                        preview.setImage(imageUrl, "120_120", null);
                        card.addView(preview, new LinearLayout.LayoutParams(dp(96), dp(96)));
                    }
                    TextView title = new TextView(getParentActivity());
                    title.setText(name + (serial.isEmpty() ? "" : " · " + serial));
                    title.setTextSize(15);
                    title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                    title.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.BLACK));
                    card.addView(title);
                    TextView kind = new TextView(getParentActivity());
                    kind.setText(gift.optBoolean("isCollectible", false)
                            ? "Коллекционный подарок" : "Обычный подарок");
                    kind.setTextSize(12);
                    kind.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
                    card.addView(kind);
                }
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                if (giftsContainer != null) {
                    giftsContainer.removeAllViews();
                    addGiftText("Не удалось загрузить подарки профиля.");
                }
            }
        });
    }

    private void addGiftText(String value) {
        if (giftsContainer == null || getParentActivity() == null) return;
        TextView text = new TextView(getParentActivity());
        text.setText(value);
        text.setTextSize(13);
        text.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        text.setPadding(dp(4), dp(8), dp(4), dp(8));
        giftsContainer.addView(text);
    }

    private TextView profileAction(String symbol, String label) {
        TextView action = new TextView(getParentActivity());
        action.setText(symbol + "\n" + label);
        action.setTextSize(15);
        action.setGravity(Gravity.CENTER);
        action.setIncludeFontPadding(false);
        action.setLineSpacing(dp(5), 1f);
        action.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        action.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.BLACK));
        action.setBackground(roundBackground(color(Theme.key_divider, 0x22000000),
                color(Theme.key_windowBackgroundWhite, Color.WHITE), dp(12)));
        action.setFocusable(true);
        action.setClickable(true);
        return action;
    }

    private void saveBio() {
        if (bioInput == null || saveButton == null || getParentActivity() == null) return;
        saveButton.setEnabled(false);
        PaniGramRepository.getInstance().updateProfile(getParentActivity(),
                bioInput.getText().toString().trim(),
                new PaniGramRepository.Result<Boolean>() {
            @Override public void onSuccess(Boolean saved) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                saveButton.setEnabled(true);
                status.setText(Boolean.TRUE.equals(saved)
                        ? "Описание профиля сохранено" : "Сервер не подтвердил сохранение");
                status.setVisibility(View.VISIBLE);
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                saveButton.setEnabled(true);
                status.setText(message == null ? "Не удалось сохранить профиль" : message);
                status.setVisibility(View.VISIBLE);
                if (code == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        });
    }

    private void addSectionLabel(String title) {
        TextView label = new TextView(getParentActivity());
        label.setText(title);
        label.setTextSize(12);
        label.setLetterSpacing(0.05f);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setTextColor(color(Theme.key_windowBackgroundWhiteBlueText, 0xff3390ec));
        label.setPadding(dp(18), dp(14), dp(18), dp(8));
        content.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addDivider() {
        View divider = new View(getParentActivity());
        divider.setBackgroundColor(color(Theme.key_divider, 0x332f3b48));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(0.5f));
        params.setMargins(dp(72), 0, 0, 0);
        content.addView(divider, params);
    }

    private android.graphics.drawable.GradientDrawable roundBackground(
            int strokeColor, int fillColor, int radius) {
        android.graphics.drawable.GradientDrawable drawable =
                new android.graphics.drawable.GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(radius);
        if (strokeColor != fillColor) drawable.setStroke(dp(1), strokeColor);
        return drawable;
    }

    private void copy(String value, String label) {
        if (getParentActivity() == null || value.isEmpty()) return;
        ClipboardManager clipboard = (ClipboardManager) getParentActivity()
                .getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value));
            Toast.makeText(getParentActivity(), label + " скопирован", Toast.LENGTH_SHORT).show();
        }
    }

    private String fallback(String value, String other) {
        return value == null || value.trim().isEmpty() ? other : value;
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) { return AndroidUtilities.dp(value); }
}
