package org.telegram.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.ScrollView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Components.AvatarDrawable;

/** PaniGram account profile with editable biography, backed by the independent profile endpoint. */
public final class PaniGramProfileActivity extends Activity {
    private LinearLayout content;
    private TextView status;
    private EditText bioInput;
    private TextCell saveButton;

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
        actionBar.setTitle("Мой профиль");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        actionBar.getBackButton().setOnClickListener(v -> finish());
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        status = new TextView(this);
        status.setText("Загружаем профиль…");
        status.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        status.setPadding(dp(18), dp(14), dp(18), dp(8));
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(12), dp(18), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        loadProfile();
    }

    private void loadProfile() {
        PaniGramRepository.getInstance().loadProfile(getApplicationContext(),
                new PaniGramRepository.Result<PaniGramModels.Profile>() {
            @Override
            public void onSuccess(PaniGramModels.Profile profile) {
                if (isFinishing() || isDestroyed()) return;
                status.setText("Аккаунт PaniGram");
                render(profile);
            }

            @Override
            public void onError(int statusCode, String message) {
                if (isFinishing() || isDestroyed()) return;
                status.setText("Не удалось загрузить профиль: " + message);
                Toast.makeText(PaniGramProfileActivity.this, message, Toast.LENGTH_LONG).show();
                if (statusCode == 401) finish();
            }
        });
    }

    private void render(PaniGramModels.Profile profile) {
        content.removeAllViews();
        String displayName = emptyFallback(profile.displayName, profile.username);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(0, dp(18), 0, dp(18));

        ImageView avatar = new ImageView(this);
        AvatarDrawable avatarDrawable = new AvatarDrawable();
        long avatarId = profile.publicId == null ? 1L : (long) profile.publicId.hashCode();
        if (avatarId == 0L) avatarId = 1L;
        avatarDrawable.setInfo(avatarId, displayName, "");
        avatar.setImageDrawable(avatarDrawable);
        LinearLayout.LayoutParams avatarParams = new LinearLayout.LayoutParams(dp(96), dp(96));
        header.addView(avatar, avatarParams);

        TextView name = new TextView(this);
        name.setText(displayName);
        name.setTextSize(22);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(12);
        header.addView(name, nameParams);

        TextView username = new TextView(this);
        username.setText("@" + emptyFallback(profile.username, "unknown"));
        username.setTextSize(14);
        username.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        LinearLayout.LayoutParams usernameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        usernameParams.topMargin = dp(3);
        header.addView(username, usernameParams);
        content.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addDivider();
        TextCell idCell = new TextCell(this);
        idCell.setTextAndValue("PaniGram ID", emptyFallback(profile.publicId, "не указан"), false);
        idCell.setOnClickListener(v -> {
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("PaniGram ID",
                        emptyFallback(profile.publicId, "")));
                Toast.makeText(this, "PaniGram ID скопирован", Toast.LENGTH_SHORT).show();
            }
        });
        content.addView(idCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        TextCell usernameCell = new TextCell(this);
        usernameCell.setTextAndValue("Имя пользователя",
                "@" + emptyFallback(profile.username, "unknown"), false);
        usernameCell.setOnClickListener(v -> {
            String value = emptyFallback(profile.username, "");
            if (!value.isEmpty()) {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("PaniGram username", "@" + value));
                    Toast.makeText(this, "Имя пользователя скопировано", Toast.LENGTH_SHORT).show();
                }
            }
        });
        content.addView(usernameCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        TextView bioLabel = new TextView(this);
        bioLabel.setText("О себе");
        bioLabel.setTextSize(13);
        bioLabel.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        bioLabel.setPadding(dp(18), dp(16), dp(18), dp(5));
        content.addView(bioLabel);

        bioInput = new EditText(this);
        bioInput.setText(profile.bio == null ? "" : profile.bio);
        bioInput.setHint("Расскажи немного о себе");
        bioInput.setTextSize(15);
        bioInput.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        bioInput.setHintTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        bioInput.setMinLines(2);
        bioInput.setMaxLines(4);
        bioInput.setGravity(Gravity.TOP | Gravity.START);
        bioInput.setPadding(dp(18), dp(8), dp(18), dp(8));
        bioInput.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(160)});
        content.addView(bioInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        saveButton = new TextCell(this);
        saveButton.setText("Сохранить описание", true);
        saveButton.setTextColor(color(Theme.key_windowBackgroundWhiteBlueText, 0xFF8A78D6));
        saveButton.setOnClickListener(v -> saveBio());
        content.addView(saveButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        TextCell avatarCell = new TextCell(this);
        avatarCell.setTextAndValue("Аватар", profile.avatarUrl == null || profile.avatarUrl.isEmpty()
                ? "Не установлен" : "Ссылка сохранена, предпросмотр пока не подключён", false);
        content.addView(avatarCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
    }

    private void saveBio() {
        if (bioInput == null || saveButton == null) return;
        String bio = bioInput.getText().toString().trim();
        saveButton.setEnabled(false);
        PaniGramRepository.getInstance().updateProfile(getApplicationContext(), bio,
                new PaniGramRepository.Result<Boolean>() {
            @Override public void onSuccess(Boolean saved) {
                if (isFinishing() || isDestroyed()) return;
                saveButton.setEnabled(true);
                if (Boolean.TRUE.equals(saved)) {
                    status.setText("Описание профиля сохранено");
                    Toast.makeText(PaniGramProfileActivity.this,
                            "Профиль обновлён", Toast.LENGTH_SHORT).show();
                } else {
                    status.setText("Сервер не подтвердил сохранение");
                }
            }
            @Override public void onError(int code, String message) {
                if (isFinishing() || isDestroyed()) return;
                saveButton.setEnabled(true);
                status.setText("Не удалось сохранить профиль");
                Toast.makeText(PaniGramProfileActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void addDivider() {
        android.view.View divider = new android.view.View(this);
        divider.setBackgroundColor(color(Theme.key_divider, 0x33222222));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        params.topMargin = dp(18);
        params.bottomMargin = dp(4);
        content.addView(divider, params);
    }

    private String emptyFallback(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) {
        return AndroidUtilities.dp(value);
    }
}
