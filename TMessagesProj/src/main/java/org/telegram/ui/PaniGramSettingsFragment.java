package org.telegram.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;

/** Independent PaniGram account and application settings. */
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
        actionBar.setBackButtonImage(org.telegram.messenger.R.drawable.ic_ab_back);
        actionBar.setTitle("Настройки PaniGram");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        status = new TextView(context);
        status.setText("Настройки независимого аккаунта PaniGram");
        status.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        status.setPadding(dp(18), dp(12), dp(18), dp(12));
        root.addView(status);

        TextCell profile = new TextCell(context);
        profile.setTextAndValue("Мой профиль", "Имя, описание и PaniGram ID", false);
        profile.setOnClickListener(v -> presentFragment(new PaniGramProfileFragment()));
        root.addView(profile, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        TextCell wallet = new TextCell(context);
        wallet.setTextAndValue("PaniStars и подарки", "Баланс, каталог и инвентарь", false);
        wallet.setOnClickListener(v -> presentFragment(new PaniGramWalletFragment()));
        root.addView(wallet, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        TextCell security = new TextCell(context);
        security.setTextAndValue("Безопасность", "Завершить сеанс на этом устройстве", false);
        security.setOnClickListener(v -> confirmLogout());
        root.addView(security, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        TextCell about = new TextCell(context);
        about.setTextAndValue("О приложении", "PaniGram · независимый мессенджер", false);
        about.setOnClickListener(v -> new AlertDialog.Builder(getParentActivity())
                .setTitle("О PaniGram")
                .setMessage("PaniGram использует собственные аккаунты и сервер. Учётная запись Telegram для входа не требуется.")
                .setPositiveButton("Понятно", null).show());
        root.addView(about, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));
        return root;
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
            }
        });
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }
    private int dp(float value) { return AndroidUtilities.dp(value); }
}
