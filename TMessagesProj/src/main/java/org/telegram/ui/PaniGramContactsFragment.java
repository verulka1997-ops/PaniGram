package org.telegram.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;

/** Contacts entry point for the independent PaniGram account directory. */
public final class PaniGramContactsFragment extends PaniGramBaseFragment {
    private TextView status;

    @Override
    protected android.view.View createView(Context context) {
        int bg = color(Theme.key_windowBackgroundWhite, 0xff101014);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);

        actionBar = new ActionBar(context);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, bg));
        actionBar.setTitle("Контакты");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        status = new TextView(context);
        status.setText("Пользователи PaniGram");
        status.setTextSize(14);
        status.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, 0xff8e8e93));
        status.setPadding(dp(18), dp(18), dp(18), dp(12));
        root.addView(status);

        TextCell addContact = new TextCell(context);
        addContact.setTextAndValue("Найти пользователя", "По имени пользователя PaniGram", false);
        addContact.setOnClickListener(v -> showFindUserDialog());
        root.addView(addContact, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        TextView hint = new TextView(context);
        hint.setText("Найди человека по его имени пользователя и начни личный чат. Контакты и переписки PaniGram не используют аккаунт Telegram.");
        hint.setTextSize(14);
        hint.setLineSpacing(dp(3), 1f);
        hint.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, 0xff8e8e93));
        hint.setGravity(Gravity.TOP | Gravity.LEFT);
        hint.setPadding(dp(18), dp(20), dp(18), dp(18));
        root.addView(hint, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return root;
    }

    private void showFindUserDialog() {
        if (getParentActivity() == null) return;
        EditText username = new EditText(getParentActivity());
        username.setSingleLine(true);
        username.setHint("Имя пользователя без @");
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Найти пользователя")
                .setView(username)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Открыть чат", (dialog, which) -> {
                    String value = username.getText().toString().trim().replaceFirst("^@", "");
                    if (!value.matches("[A-Za-z0-9_]{3,24}")) {
                        status.setText("Проверь имя пользователя: от 3 до 24 символов, латиница, цифры и _");
                        return;
                    }
                    status.setText("Создаём личный чат…");
                    PaniGramRepository.getInstance().createDirectChat(getParentActivity(), value,
                            new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            if (isFinished || getParentActivity() == null || fragmentView == null) return;
                            PaniGramChatFragment chat = new PaniGramChatFragment(id, "@" + value);
                            presentFragment(chat);
                            if (getParentActivity() instanceof PaniGramNavigationActivity) {
                                ((PaniGramNavigationActivity) getParentActivity())
                                        .setBottomNavigationVisible(false);
                            }
                        }
                        @Override public void onError(int code, String message) {
                            if (isFinished || getParentActivity() == null || fragmentView == null) return;
                            status.setText(message == null ? "Не удалось создать чат" : message);
                        }
                    });
                }).show();
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) {
        return AndroidUtilities.dp(value);
    }
}