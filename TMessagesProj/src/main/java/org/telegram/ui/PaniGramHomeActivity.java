package org.telegram.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;

import java.util.List;

/**
 * PaniGram-native chat list host. It uses upstream Telegram ActionBar/theme
 * primitives, but all account/chat data comes from PaniGramRepository.
 */
public final class PaniGramHomeActivity extends Activity {
    private static final int REQUEST_AUTH = 4101;

    private LinearLayout chatList;
    private ScrollView chatScroll;
    private TextView statusView;
    private Button refreshButton;
    private boolean loading;
    private boolean firstResume = true;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            if (isFinishing() || isDestroyed()) return;
            if (PaniGramRepository.getInstance().hasSession(getApplicationContext()) && !loading) {
                loadChats();
            }
            refreshHandler.postDelayed(this, 15000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int background = color(Theme.key_windowBackgroundWhite, Color.rgb(17, 17, 23));
        getWindow().setStatusBarColor(color(Theme.key_actionBarDefault, background));
        getWindow().setNavigationBarColor(background);
        buildScreen();
        if (PaniGramRepository.getInstance().hasSession(getApplicationContext())) {
            loadChats();
        } else {
            openAuth();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (firstResume) {
            firstResume = false;
        } else if (PaniGramRepository.getInstance().hasSession(getApplicationContext())) {
            loadChats();
        }
        refreshHandler.removeCallbacks(refreshRunnable);
        refreshHandler.postDelayed(refreshRunnable, 15000L);
    }

    @Override
    protected void onPause() {
        refreshHandler.removeCallbacks(refreshRunnable);
        super.onPause();
    }

    private void buildScreen() {
        int background = color(Theme.key_windowBackgroundWhite, Color.rgb(17, 17, 23));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        ActionBar actionBar = new ActionBar(this);
        actionBar.setAddToContainer(false);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, background));
        actionBar.setTitle("PaniGram");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        actionBar.setSubtitle("Независимый мессенджер");
        actionBar.setSubtitleColor(color(Theme.key_actionBarDefaultSubtitle, Color.LTGRAY));
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(dp(12), dp(10), dp(12), dp(8));
        actions.setGravity(Gravity.CENTER_VERTICAL);

        Button newChat = actionButton("Новый чат");
        newChat.setOnClickListener(v -> showDirectChatDialog());
        actions.addView(newChat, weightedButtonParams());

        Button newGroup = actionButton("Группа");
        newGroup.setOnClickListener(v -> showGroupDialog());
        LinearLayout.LayoutParams groupParams = weightedButtonParams();
        groupParams.leftMargin = dp(8);
        actions.addView(newGroup, groupParams);

        Button profile = actionButton("Профиль");
        profile.setOnClickListener(v -> startActivity(
                new Intent(this, PaniGramProfileActivity.class)));
        LinearLayout.LayoutParams profileParams = weightedButtonParams();
        profileParams.leftMargin = dp(8);
        actions.addView(profile, profileParams);

        Button logout = actionButton("Выйти");
        logout.setOnClickListener(v -> logout());
        LinearLayout.LayoutParams logoutParams = weightedButtonParams();
        logoutParams.leftMargin = dp(8);
        actions.addView(logout, logoutParams);
        root.addView(actions);

        Button wallet = actionButton("PaniStars и подарки");
        wallet.setOnClickListener(v -> startActivity(
                new Intent(this, PaniGramWalletActivity.class)));
        LinearLayout.LayoutParams walletParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        walletParams.setMargins(dp(12), dp(0), dp(12), dp(8));
        root.addView(wallet, walletParams);

        statusView = new TextView(this);
        statusView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        statusView.setTextSize(13);
        statusView.setPadding(dp(18), dp(8), dp(18), dp(8));
        root.addView(statusView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        refreshButton = actionButton("Обновить список");
        refreshButton.setOnClickListener(v -> loadChats());
        LinearLayout.LayoutParams refreshParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42));
        refreshParams.setMargins(dp(14), dp(2), dp(14), dp(8));
        root.addView(refreshButton, refreshParams);

        chatScroll = new ScrollView(this);
        chatScroll.setFillViewport(true);
        chatList = new LinearLayout(this);
        chatList.setOrientation(LinearLayout.VERTICAL);
        chatList.setPadding(dp(8), dp(4), dp(8), dp(16));
        chatScroll.addView(chatList, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(chatScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        showEmpty("Загружаем чаты…");
    }

    private void loadChats() {
        if (loading) return;
        loading = true;
        setBusy(true);
        PaniGramRepository.getInstance().loadChats(getApplicationContext(),
                new PaniGramRepository.Result<List<PaniGramModels.Chat>>() {
            @Override
            public void onSuccess(List<PaniGramModels.Chat> chats) {
                loading = false;
                setBusy(false);
                renderChats(chats);
            }

            @Override
            public void onError(int statusCode, String message) {
                loading = false;
                setBusy(false);
                if (statusCode == 401) {
                    openAuth();
                } else {
                    statusView.setText("Не удалось загрузить чаты: " + message);
                    Toast.makeText(PaniGramHomeActivity.this, message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void renderChats(List<PaniGramModels.Chat> chats) {
        final int previousScrollY = chatScroll == null ? 0 : chatScroll.getScrollY();
        chatList.removeAllViews();
        statusView.setText(chats.size() + (chats.size() == 1 ? " чат" : " чатов"));
        if (chats.isEmpty()) {
            showEmpty("Пока нет чатов. Нажми «Новый чат», чтобы начать общение.");
            return;
        }
        for (PaniGramModels.Chat chat : chats) {
            chatList.addView(createChatRow(chat));
        }
        // Periodic refresh rebuilds rows from the server. Keep the user's
        // current reading position instead of jumping to the top every 15s.
        chatScroll.post(() -> chatScroll.scrollTo(0, previousScrollY));
    }

    private View createChatRow(PaniGramModels.Chat chat) {
        int primary = color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE);
        int secondary = color(Theme.key_windowBackgroundWhiteGrayText2, Color.LTGRAY);
        int divider = color(Theme.key_divider, 0x33222222);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(13), dp(14), dp(12));
        row.setBackground(selectableBackground());
        String title = chat.title;
        if (title == null || title.isEmpty()) {
            if (!chat.members.isEmpty()) {
                for (PaniGramModels.Member member : chat.members) {
                    String ownUsername = org.telegram.messenger.PaniGramSession.username(this);
                    if (ownUsername == null || !member.username.equalsIgnoreCase(ownUsername)) {
                        title = member.displayName == null ? member.username : member.displayName;
                        break;
                    }
                }
            }
        }
        if (title == null || title.isEmpty()) title = "Чат PaniGram";
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(primary);
        name.setTextSize(16);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        row.addView(name);

        TextView preview = new TextView(this);
        String last = chat.lastMessage == null || chat.lastMessage.isEmpty()
                ? (chat.type.equals("group") ? "Группа" : "Начните переписку") : chat.lastMessage;
        preview.setText(last);
        preview.setTextColor(secondary);
        preview.setTextSize(14);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        previewParams.topMargin = dp(5);
        row.addView(preview, previewParams);

        View line = new View(this);
        line.setBackgroundColor(divider);
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lineParams.topMargin = dp(10);
        row.addView(line, lineParams);
        final String chatTitle = title;
        row.setOnClickListener(v -> {
            Intent intent = new Intent(this, PaniGramChatActivity.class);
            intent.putExtra(PaniGramChatActivity.EXTRA_CHAT_ID, chat.publicId);
            intent.putExtra(PaniGramChatActivity.EXTRA_CHAT_TITLE, chatTitle);
            startActivity(intent);
        });
        return row;
    }

    private void showDirectChatDialog() {
        EditText input = dialogInput("Логин пользователя PaniGram");
        new AlertDialog.Builder(this)
                .setTitle("Новый чат")
                .setView(input)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Создать", (dialog, which) -> {
                    String username = input.getText().toString().trim();
                    if (username.isEmpty()) {
                        Toast.makeText(this, "Укажи логин пользователя", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    setBusy(true);
                    PaniGramRepository.getInstance().createDirectChat(
                            getApplicationContext(), username,
                            new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            setBusy(false);
                            openConversation(id, username);
                            loadChats();
                        }
                        @Override public void onError(int code, String message) {
                            setBusy(false);
                            Toast.makeText(PaniGramHomeActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    });
                }).show();
    }

    private void showGroupDialog() {
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setPadding(dp(20), dp(8), dp(20), 0);
        EditText title = dialogInput("Название группы");
        EditText usernames = dialogInput("Логины участников через запятую");
        fields.addView(title);
        fields.addView(usernames, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        new AlertDialog.Builder(this)
                .setTitle("Новая группа")
                .setView(fields)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Создать", (dialog, which) -> {
                    String groupTitle = title.getText().toString().trim();
                    String[] names = usernames.getText().toString().split(",");
                    JSONArray members = new JSONArray();
                    for (String name : names) {
                        if (!name.trim().isEmpty()) members.put(name.trim());
                    }
                    setBusy(true);
                    PaniGramRepository.getInstance().createGroupChat(
                            getApplicationContext(), groupTitle, members,
                            new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            setBusy(false);
                            openConversation(id, groupTitle);
                            loadChats();
                        }
                        @Override public void onError(int code, String message) {
                            setBusy(false);
                            Toast.makeText(PaniGramHomeActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    });
                }).show();
    }

    private void openConversation(String id, String title) {
        Intent intent = new Intent(this, PaniGramChatActivity.class);
        intent.putExtra(PaniGramChatActivity.EXTRA_CHAT_ID, id);
        intent.putExtra(PaniGramChatActivity.EXTRA_CHAT_TITLE, title);
        startActivity(intent);
    }

    private void logout() {
        new AlertDialog.Builder(this)
                .setTitle("Выйти из PaniGram?")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Выйти", (dialog, which) -> {
                    setBusy(true);
                    PaniGramRepository.getInstance().logout(getApplicationContext(),
                            new PaniGramRepository.Result<Boolean>() {
                        @Override public void onSuccess(Boolean serverRevoked) {
                            setBusy(false);
                            if (Boolean.FALSE.equals(serverRevoked)) {
                                Toast.makeText(PaniGramHomeActivity.this,
                                        "Вы вышли на этом устройстве. Сервер не подтвердил отзыв сеанса; он завершится по сроку действия.",
                                        Toast.LENGTH_LONG).show();
                            }
                            openAuth();
                        }
                        @Override public void onError(int code, String message) {
                            setBusy(false);
                            Toast.makeText(PaniGramHomeActivity.this,
                                    "Не удалось завершить сеанс на сервере: " + message,
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }).show();
    }

    private void openAuth() {
        Intent intent = new Intent(this, PaniGramAuthActivity.class);
        startActivityForResult(intent, REQUEST_AUTH);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_AUTH) {
            if (resultCode == RESULT_OK) {
                // Authentication completes in a separate Activity. Resume the
                // PaniGram data flow here; never fall through into Telegram login.
                loadChats();
            } else {
                finish();
            }
        }
    }

    private void setBusy(boolean busy) {
        refreshButton.setEnabled(!busy);
        refreshButton.setText(busy ? "Загрузка…" : "Обновить список");
    }

    private void showEmpty(String message) {
        chatList.removeAllViews();
        TextView empty = new TextView(this);
        empty.setText(message);
        empty.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        empty.setTextSize(15);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(28), dp(44), dp(28), dp(44));
        chatList.addView(empty, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private EditText dialogInput(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(dp(12), 0, dp(12), 0);
        return input;
    }

    private Button actionButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(12);
        button.setAllCaps(false);
        return button;
    }

    private LinearLayout.LayoutParams weightedButtonParams() {
        return new LinearLayout.LayoutParams(0, dp(42), 1f);
    }

    private GradientDrawable selectableBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color(Theme.key_windowBackgroundWhite, Color.DKGRAY));
        drawable.setCornerRadius(dp(12));
        return drawable;
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) {
        return AndroidUtilities.dp(value);
    }
}
