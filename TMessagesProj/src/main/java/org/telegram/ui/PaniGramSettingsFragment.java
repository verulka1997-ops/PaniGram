package org.telegram.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.ImageView;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;

import java.util.ArrayList;
import java.util.Collections;

/** Independent PaniGram settings, presented as the current main Settings tab. */
public final class PaniGramSettingsFragment extends PaniGramBaseFragment {
    private TextView status;

    @Override
    protected android.view.View createView(Context context) {
        int bg = color(Theme.key_windowBackgroundWhite, 0xff111117);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        actionBar = new ActionBar(context);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, bg));
        actionBar.setTitle("Настройки");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        status = new TextView(context);
        status.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        status.setTextSize(13);
        status.setPadding(dp(18), dp(8), dp(18), dp(8));
        status.setVisibility(android.view.View.GONE);
        root.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(28));
        content.setClipToPadding(false);

        // Account entry at the top follows Telegram Android's settings hierarchy.
        LinearLayout account = new LinearLayout(context);
        account.setOrientation(LinearLayout.HORIZONTAL);
        account.setGravity(Gravity.CENTER_VERTICAL);
        account.setPadding(dp(18), dp(14), dp(18), dp(14));
        account.setBackground(makeRounded(
                color(Theme.key_windowBackgroundWhite, 0xff263442), dp(14)));
        account.setClickable(true);
        account.setFocusable(true);
        ImageView accountIcon = new ImageView(context);
        accountIcon.setImageResource(org.telegram.messenger.R.drawable.msg_openprofile);
        accountIcon.setColorFilter(color(Theme.key_chats_actionMessage, 0xff3390ec));
        accountIcon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        account.addView(accountIcon, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout accountText = new LinearLayout(context);
        accountText.setOrientation(LinearLayout.VERTICAL);
        accountText.setPadding(dp(14), 0, 0, 0);
        TextView accountTitle = new TextView(context);
        accountTitle.setText("PaniGram");
        accountTitle.setTextSize(17);
        accountTitle.setTypeface(android.graphics.Typeface.create(
                "sans-serif-medium", android.graphics.Typeface.NORMAL));
        accountTitle.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        accountText.addView(accountTitle);
        TextView accountSubtitle = new TextView(context);
        accountSubtitle.setText("Настройки аккаунта и профиля");
        accountSubtitle.setTextSize(13);
        accountSubtitle.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(3);
        accountText.addView(accountSubtitle, subtitleParams);
        account.addView(accountText, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView arrow = new TextView(context);
        arrow.setText("›");
        arrow.setTextSize(28);
        arrow.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        account.addView(arrow);
        LinearLayout.LayoutParams accountParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        accountParams.setMargins(dp(16), dp(8), dp(16), dp(12));
        content.addView(account, accountParams);
        account.setOnClickListener(v -> {
            if (getParentActivity() instanceof PaniGramNavigationActivity) {
                ((PaniGramNavigationActivity) getParentActivity()).openMainTab(3);
            }
        });
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        addSection(content, "АККАУНТ");
        TextCell profile = new TextCell(context);
        profile.setTextAndValue("Мой профиль", "Имя, описание и PaniGram ID", false);
        profile.setOnClickListener(v -> {
            if (getParentActivity() instanceof PaniGramNavigationActivity) {
                ((PaniGramNavigationActivity) getParentActivity()).openMainTab(3);
            }
        });
        content.addView(profile, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        addSection(content, "СЕРВИСЫ PANIGRAM");
        TextCell wallet = new TextCell(context);
        wallet.setTextAndValue("PaniStars и подарки", "Баланс, каталог и инвентарь", false);
        wallet.setOnClickListener(v -> {
            presentFragment(new PaniGramWalletFragment());
            if (getParentActivity() instanceof PaniGramNavigationActivity) {
                ((PaniGramNavigationActivity) getParentActivity()).setBottomNavigationVisible(false);
            }
        });
        content.addView(wallet, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        TextCell premium = new TextCell(context);
        premium.setTextAndValue("PaniGram Premium", "Активен для всех аккаунтов", false);
        content.addView(premium, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        addSection(content, "ОБЩИЕ");
        TextCell language = new TextCell(context);
        language.setTextAndValue("Язык", LocaleController.getCurrentLanguageName(), false);
        language.setOnClickListener(v -> showLanguageDialog(language));
        content.addView(language, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        addSection(content, "БЕЗОПАСНОСТЬ");
        TextCell security = new TextCell(context);
        security.setTextAndValue("Завершить сеанс", "Выйти из аккаунта на этом устройстве", false);
        security.setOnClickListener(v -> confirmLogout());
        content.addView(security, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        addSection(content, "ВНЕШНИЙ ВИД");
        TextCell messageStyle = new TextCell(context);
        messageStyle.setTextAndValue("Стиль сообщений", currentMessageStyle(context), false);
        messageStyle.setOnClickListener(v -> showMessageStyleDialog(messageStyle));
        content.addView(messageStyle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        addSection(content, "ИНФОРМАЦИЯ");
        TextCell about = new TextCell(context);
        about.setTextAndValue("О приложении", "PaniGram · независимый мессенджер", false);
        about.setOnClickListener(v -> new AlertDialog.Builder(getParentActivity())
                .setTitle("О PaniGram")
                .setMessage("PaniGram использует собственные аккаунты, сообщения и сервер. Учётная запись Telegram для входа не требуется.")
                .setPositiveButton("Понятно", null).show());
        content.addView(about, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));
        return root;
    }

    private void showLanguageDialog(TextCell cell) {
        if (getParentActivity() == null) return;
        LocaleController controller = LocaleController.getInstance();
        ArrayList<LocaleController.LocaleInfo> languages = new ArrayList<>();
        for (LocaleController.LocaleInfo info : controller.languagesDict.values()) {
            if (info != null && info.name != null && info.shortName != null
                    && !info.shortName.isEmpty()) {
                languages.add(info);
            }
        }
        Collections.sort(languages, (left, right) -> left.name.compareToIgnoreCase(right.name));
        if (languages.isEmpty()) return;

        String[] names = new String[languages.size()];
        int selected = 0;
        String currentCode = controller.getCurrentLocale() == null
                ? "" : controller.getCurrentLocale().getLanguage();
        for (int i = 0; i < languages.size(); i++) {
            LocaleController.LocaleInfo info = languages.get(i);
            names[i] = info.name;
            if (info.shortName.equalsIgnoreCase(currentCode)) selected = i;
        }

        new AlertDialog.Builder(getParentActivity())
                .setTitle("Язык")
                .setSingleChoiceItems(names, selected, (dialog, which) -> {
                    LocaleController.LocaleInfo info = languages.get(which);
                    controller.applyLanguage(info, true, false, UserConfig.selectedAccount);
                    dialog.dismiss();
                    cell.setTextAndValue("Язык", info.name, false);
                    getParentActivity().recreate();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }
    private String currentMessageStyle(Context context) {
        boolean plain = context.getSharedPreferences("panigram_ui", Context.MODE_PRIVATE)
                .getBoolean("plain_incoming_messages", false);
        return plain ? "Без облачков" : "Облачка сообщений";
    }

    private void showMessageStyleDialog(TextCell cell) {
        if (getParentActivity() == null) return;
        String[] choices = {"Облачка сообщений", "Без облачков"};
        boolean plain = getParentActivity().getSharedPreferences(
                "panigram_ui", Context.MODE_PRIVATE)
                .getBoolean("plain_incoming_messages", false);
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Стиль сообщений")
                .setSingleChoiceItems(choices, plain ? 1 : 0, (dialog, which) -> {
                    getParentActivity().getSharedPreferences(
                            "panigram_ui", Context.MODE_PRIVATE)
                            .edit().putBoolean("plain_incoming_messages", which == 1).apply();
                    cell.setTextAndValue("Стиль сообщений", choices[which], false);
                    dialog.dismiss();
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void addSection(LinearLayout parent, String title) {
        TextView label = new TextView(getParentActivity());
        label.setText(title);
        label.setTextSize(12);
        label.setTypeface(android.graphics.Typeface.create(
                "sans-serif-medium", android.graphics.Typeface.NORMAL));
        label.setLetterSpacing(0.06f);
        label.setTextColor(color(Theme.key_windowBackgroundWhiteBlueText, 0xff3390ec));
        label.setPadding(dp(18), dp(18), dp(18), dp(7));
        parent.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private GradientDrawable makeRounded(int fill, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private void confirmLogout() {
        if (getParentActivity() == null) return;
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Выйти из PaniGram?")
                .setMessage("Локальная сессия на этом устройстве будет удалена. Для следующего входа понадобится пароль.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Выйти", (dialog, which) -> logout())
                .show();
    }

    private void logout() {
        if (getParentActivity() == null) return;
        status.setText("Завершаем сеанс…");
        status.setVisibility(android.view.View.VISIBLE);
        PaniGramRepository.getInstance().logout(getParentActivity(),
                new PaniGramRepository.Result<Boolean>() {
            @Override public void onSuccess(Boolean remoteRevoked) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                Toast.makeText(getParentActivity(),
                        Boolean.TRUE.equals(remoteRevoked) ? "Сеанс завершён" :
                                "Выход выполнен на устройстве; сервер не подтвердил отзыв сессии",
                        Toast.LENGTH_LONG).show();
                if (getParentActivity() instanceof PaniGramNavigationActivity) {
                    ((PaniGramNavigationActivity) getParentActivity()).requireAuthentication();
                } else {
                    finishFragment();
                }
            }
            @Override public void onError(int code, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                status.setText(message == null ? "Не удалось завершить сеанс" : message);
                status.setVisibility(android.view.View.VISIBLE);
            }
        });
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }
    private int dp(float value) { return AndroidUtilities.dp(value); }
}