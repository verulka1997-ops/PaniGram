package org.telegram.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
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

/** PaniGram profile rendered in the upstream fragment navigation stack. */
public final class PaniGramProfileFragment extends PaniGramBaseFragment {
    private LinearLayout content;
    private TextView status;
    private EditText bioInput;
    private TextCell saveButton;
    private boolean loading;

    @Override
    protected View createView(Context context) {
        int background = color(Theme.key_windowBackgroundWhite, 0xff111117);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        actionBar = new ActionBar(context);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, background));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle("Мой профиль");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        status = new TextView(context);
        status.setText("Загружаем профиль…");
        status.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        status.setPadding(dp(18), dp(12), dp(18), dp(8));
        root.addView(status);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(12), dp(18), dp(24));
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
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                status.setText("Не удалось загрузить профиль");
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
        header.setPadding(0, dp(18), 0, dp(18));

        ImageView avatar = new ImageView(getParentActivity());
        AvatarDrawable drawable = new AvatarDrawable();
        long avatarId = profile.publicId == null ? 1L : profile.publicId.hashCode();
        drawable.setInfo(avatarId == 0 ? 1 : avatarId, displayName, "");
        avatar.setImageDrawable(drawable);
        header.addView(avatar, new LinearLayout.LayoutParams(dp(96), dp(96)));

        TextView name = new TextView(getParentActivity());
        name.setText(displayName);
        name.setTextSize(22);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(12);
        header.addView(name, nameParams);

        TextView username = new TextView(getParentActivity());
        username.setText("@" + fallback(profile.username, "unknown"));
        username.setTextSize(14);
        username.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        header.addView(username);
        content.addView(header);

        TextCell idCell = new TextCell(getParentActivity());
        idCell.setTextAndValue("PaniGram ID", fallback(profile.publicId, "не указан"), false);
        idCell.setOnClickListener(v -> copy(fallback(profile.publicId, ""), "PaniGram ID"));
        content.addView(idCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        TextCell userCell = new TextCell(getParentActivity());
        userCell.setTextAndValue("Имя пользователя",
                "@" + fallback(profile.username, "unknown"), false);
        userCell.setOnClickListener(v -> copy("@" + fallback(profile.username, ""), "Имя пользователя"));
        content.addView(userCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        TextView bioLabel = new TextView(getParentActivity());
        bioLabel.setText("О себе");
        bioLabel.setTextSize(13);
        bioLabel.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        bioLabel.setPadding(dp(18), dp(16), dp(18), dp(5));
        content.addView(bioLabel);

        bioInput = new EditText(getParentActivity());
        bioInput.setText(profile.bio == null ? "" : profile.bio);
        bioInput.setHint("Расскажи немного о себе");
        bioInput.setTextSize(15);
        bioInput.setMinLines(2);
        bioInput.setMaxLines(4);
        bioInput.setGravity(Gravity.TOP | Gravity.START);
        bioInput.setFilters(new android.text.InputFilter[]{
                new android.text.InputFilter.LengthFilter(160)});
        content.addView(bioInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        saveButton = new TextCell(getParentActivity());
        saveButton.setText("Сохранить описание", true);
        saveButton.setTextColor(color(Theme.key_windowBackgroundWhiteBlueText, 0xff8a78d6));
        saveButton.setOnClickListener(v -> saveBio());
        content.addView(saveButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));

        TextCell avatarCell = new TextCell(getParentActivity());
        avatarCell.setTextAndValue("Аватар",
                profile.avatarUrl == null || profile.avatarUrl.isEmpty()
                        ? "Не установлен" : "Ссылка сохранена", false);
        content.addView(avatarCell, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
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
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                saveButton.setEnabled(true);
                status.setText(message == null ? "Не удалось сохранить профиль" : message);
                if (code == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    finishFragment();
                }
            }
        });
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
