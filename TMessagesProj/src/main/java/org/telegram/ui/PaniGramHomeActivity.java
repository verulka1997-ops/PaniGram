package org.telegram.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import org.telegram.ui.Components.RecyclerListView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.messenger.PaniGramSession;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.Theme;

import java.util.List;

/**
 * PaniGram-native chat list host. It uses upstream Telegram ActionBar/theme
 * primitives, but all account/chat data comes from PaniGramRepository.
 */
public final class PaniGramHomeActivity extends Activity {
    private static final int REQUEST_AUTH = 4101;

    private RecyclerListView chatRecycler;
    private PaniGramDialogAdapter chatAdapter;
    private TextView emptyView;
    private TextView statusView;
    private EditText searchInput;
    private FrameLayout screenRoot;
    private View drawerScrim;
    private LinearLayout drawerPanel;
    private float drawerTouchDownX;
    private float drawerTouchDownY;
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

        screenRoot = new FrameLayout(this);
        screenRoot.setBackgroundColor(background);
        screenRoot.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ActionBar actionBar = new ActionBar(this);
        actionBar.setAddToContainer(false);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, background));
        actionBar.setTitle("PaniGram");
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        actionBar.setSubtitle("Независимый мессенджер");
        actionBar.setSubtitleColor(color(Theme.key_actionBarDefaultSubtitle, Color.LTGRAY));
        ActionBarMenuItem menu = actionBar.createMenu().addItem(9002, "☰");
        ActionBarMenuItem overflow = actionBar.createMenu().addItem(9001, "⋮");
        overflow.addSubItem(1, 0, "Новый чат");
        overflow.addSubItem(2, 0, "Новая группа");
        overflow.addSubItem(3, 0, "Мой профиль");
        overflow.addSubItem(4, 0, "PaniStars и подарки");
        overflow.addSubItem(5, 0, "Обновить список");
        overflow.addSubItem(6, 0, "Выйти");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == 9002) { toggleDrawer(true); return; }
                if (id == 1) showDirectChatDialog();
                else if (id == 2) showGroupDialog();
                else if (id == 3) startActivity(new Intent(PaniGramHomeActivity.this,
                        PaniGramProfileActivity.class));
                else if (id == 4) openPaniGramWallet();
                else if (id == 5) loadChats();
                else if (id == 6) logout();
            }
        });
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        statusView = new TextView(this);
        statusView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        statusView.setTextSize(13);
        statusView.setPadding(dp(18), dp(8), dp(18), dp(8));
        root.addView(statusView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        searchInput = new EditText(this);
        searchInput.setSingleLine(true);
        searchInput.setTextSize(15);
        searchInput.setHint("Поиск");
        searchInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        searchInput.setPadding(dp(16), 0, dp(16), 0);
        searchInput.setBackground(new GradientDrawable() {{
            setColor(color(Theme.key_windowBackgroundWhite, 0xFF25252D));
            setCornerRadius(dp(12));
            setStroke(dp(1), color(Theme.key_divider, 0x33222222));
        }});
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        searchParams.setMargins(dp(12), dp(4), dp(12), dp(8));
        root.addView(searchInput, searchParams);
        searchInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (chatAdapter != null) {
                    chatAdapter.filter(s == null ? "" : s.toString());
                    updateEmptyForSearch();
                }
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });

        FrameLayout listContainer = new FrameLayout(this);
        chatRecycler = new RecyclerListView(this);
        chatRecycler.setLayoutManager(new LinearLayoutManager(this));
        chatRecycler.setVerticalScrollBarEnabled(false);
        chatAdapter = new PaniGramDialogAdapter(this, (chat, title) ->
                openConversation(chat.publicId, title));
        chatRecycler.setAdapter(chatAdapter);
        listContainer.addView(chatRecycler, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = new TextView(this);
        emptyView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        emptyView.setTextSize(15);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(28), dp(44), dp(28), dp(44));
        listContainer.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(listContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        buildDrawer();
        setContentView(screenRoot);
        showEmpty("Загружаем чаты…");
    }


    private void buildDrawer() {
        drawerScrim = new View(this);
        drawerScrim.setBackgroundColor(0x99000000);
        drawerScrim.setVisibility(View.GONE);
        screenRoot.addView(drawerScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        drawerScrim.setOnClickListener(v -> toggleDrawer(false));

        drawerPanel = new LinearLayout(this);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setPadding(0, dp(28), 0, dp(16));
        drawerPanel.setBackgroundColor(color(Theme.key_actionBarDefault, 0xff191923));
        drawerPanel.setVisibility(View.GONE);
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                dp(304), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.LEFT | Gravity.TOP);
        screenRoot.addView(drawerPanel, panelParams);

        TextView header = new TextView(this);
        String username = PaniGramSession.username(this);
        String publicId = PaniGramSession.publicId(this);
        header.setText("PaniGram\n" + (username == null ? "" : "@" + username)
                + (publicId == null ? "" : "\nID: " + publicId));
        header.setTextColor(Color.WHITE);
        header.setTextSize(20);
        header.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        header.setGravity(Gravity.BOTTOM | Gravity.LEFT);
        header.setPadding(dp(22), dp(12), dp(16), dp(22));
        header.setBackgroundColor(0xff292538);
        header.setOnClickListener(v -> {
            toggleDrawer(false);
            startActivity(new Intent(this, PaniGramProfileActivity.class));
        });
        drawerPanel.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(132)));

        addDrawerRow("Мои чаты", () -> toggleDrawer(false));
        addDrawerRow("Новый чат", () -> { toggleDrawer(false); showDirectChatDialog(); });
        addDrawerRow("Новая группа", () -> { toggleDrawer(false); showGroupDialog(); });
        addDrawerRow("Мой профиль", () -> {
            toggleDrawer(false);
            startActivity(new Intent(this, PaniGramProfileActivity.class));
        });
        addDrawerRow("PaniStars и подарки", () -> {
            toggleDrawer(false);
            openPaniGramWallet();
        });
        addDrawerRow("Обновить список", () -> { toggleDrawer(false); loadChats(); });
        View spacer = new View(this);
        drawerPanel.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));
        addDrawerRow("Выйти из аккаунта", () -> { toggleDrawer(false); logout(); });
    }

    private void addDrawerRow(String title, Runnable action) {
        TextView row = new TextView(this);
        row.setText(title);
        row.setTextSize(16);
        row.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(22), 0, dp(16), 0);
        row.setBackgroundResource(android.R.drawable.list_selector_background);
        drawerPanel.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(52)));
        row.setOnClickListener(v -> action.run());
    }

    private void toggleDrawer(boolean open) {
        if (drawerPanel == null || drawerScrim == null) return;
        drawerPanel.animate().cancel();
        drawerScrim.animate().cancel();
        if (open) {
            drawerPanel.setVisibility(View.VISIBLE);
            drawerScrim.setVisibility(View.VISIBLE);
            drawerPanel.setTranslationX(-dp(304));
            drawerPanel.animate().translationX(0).setDuration(190).start();
            drawerScrim.setAlpha(0f);
            drawerScrim.animate().alpha(1f).setDuration(190).start();
        } else if (drawerPanel.getVisibility() == View.VISIBLE) {
            drawerPanel.animate().translationX(-dp(304)).setDuration(160)
                    .withEndAction(() -> {
                        drawerPanel.setVisibility(View.GONE);
                        drawerPanel.setTranslationX(0);
                    }).start();
            drawerScrim.animate().alpha(0f).setDuration(160)
                    .withEndAction(() -> {
                        drawerScrim.setVisibility(View.GONE);
                        drawerScrim.setAlpha(1f);
                    }).start();
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            drawerTouchDownX = event.getX();
            drawerTouchDownY = event.getY();
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            float deltaX = event.getX() - drawerTouchDownX;
            float deltaY = event.getY() - drawerTouchDownY;
            boolean horizontalSwipe = Math.abs(deltaX) > dp(64)
                    && Math.abs(deltaX) > Math.abs(deltaY) * 1.35f;
            boolean drawerOpen = drawerPanel != null
                    && drawerPanel.getVisibility() == View.VISIBLE;
            if (horizontalSwipe && drawerOpen && deltaX < 0) {
                toggleDrawer(false);
            } else if (horizontalSwipe && !drawerOpen
                    && drawerTouchDownX <= dp(24) && deltaX > 0) {
                toggleDrawer(true);
            }
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (drawerPanel != null && drawerPanel.getVisibility() == View.VISIBLE) {
            toggleDrawer(false);
        } else {
            super.onBackPressed();
        }
    }

    private void openPaniGramWallet() {
        Intent intent = new Intent(this, PaniGramNavigationActivity.class);
        intent.putExtra("panigram_open_wallet", true);
        startActivity(intent);
    }

    private void loadChats() {
        if (loading) return;
        loading = true;
        setBusy(true);
        PaniGramRepository.getInstance().loadChats(getApplicationContext(),
                new PaniGramRepository.Result<List<PaniGramModels.Chat>>() {
            @Override
            public void onSuccess(List<PaniGramModels.Chat> chats) {
                if (isFinishing() || isDestroyed()) return;
                loading = false;
                setBusy(false);
                renderChats(chats);
            }

            @Override
            public void onError(int statusCode, String message) {

                if (isFinishing() || isDestroyed()) return;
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
        statusView.setText(chatCountLabel(chats.size()));
        chatAdapter.setItems(chats);
        if (searchInput != null) chatAdapter.filter(searchInput.getText().toString());
        updateEmptyForSearch();
    }

    private void updateEmptyForSearch() {
        if (chatAdapter == null || emptyView == null || chatRecycler == null) return;
        if (chatAdapter.getItemCount() == 0) {
            String query = searchInput == null ? "" : searchInput.getText().toString().trim();
            showEmpty(query.isEmpty()
                    ? "Пока нет чатов. Нажми «Новый чат», чтобы начать общение."
                    : "Ничего не найдено");
        } else {
            emptyView.setVisibility(View.GONE);
            chatRecycler.setVisibility(View.VISIBLE);
        }
    }

    private void showDirectChatDialog() {
        EditText input = dialogInput("Логин пользователя PaniGram");
        new AlertDialog.Builder(this)
                .setTitle("Новый чат")
                .setView(input)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Создать", (dialog, which) -> {
                    String username = input.getText().toString().trim().replaceFirst("^@", "");
                    if (!username.matches("[A-Za-z0-9_]{3,24}")) {
                        Toast.makeText(this, "Логин должен содержать 3–24 латинских символа, цифры или _",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    setBusy(true);
                    PaniGramRepository.getInstance().createDirectChat(
                            getApplicationContext(), username,
                            new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            if (isFinishing() || isDestroyed()) return;
                            setBusy(false);
                            openConversation(id, username);
                            loadChats();
                        }
                        @Override public void onError(int code, String message) {
                            if (isFinishing() || isDestroyed()) return;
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
                    if (groupTitle.isEmpty()) {
                        Toast.makeText(this, "Укажи название группы", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String[] names = usernames.getText().toString().split(",");
                    JSONArray members = new JSONArray();
                    java.util.HashSet<String> uniqueNames = new java.util.HashSet<>();
                    for (String name : names) {
                        String normalized = name.trim().replaceFirst("^@", "");
                        if (!normalized.isEmpty()
                                && normalized.matches("[A-Za-z0-9_]{3,24}")
                                && uniqueNames.add(normalized.toLowerCase(java.util.Locale.US))) {
                            members.put(normalized);
                        } else if (!normalized.isEmpty()) {
                            Toast.makeText(this, "Проверь логин: " + name.trim(),
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    if (members.length() == 0) {
                        Toast.makeText(this, "Добавь хотя бы одного участника",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    setBusy(true);
                    PaniGramRepository.getInstance().createGroupChat(
                            getApplicationContext(), groupTitle, members,
                            new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            if (isFinishing() || isDestroyed()) return;
                            setBusy(false);
                            openConversation(id, groupTitle);
                            loadChats();
                        }
                        @Override public void onError(int code, String message) {
                            if (isFinishing() || isDestroyed()) return;
                            setBusy(false);
                            Toast.makeText(PaniGramHomeActivity.this, message, Toast.LENGTH_LONG).show();
                        }
                    });
                }).show();
    }

    private void openConversation(String id, String title) {
        // Never launch a conversation with an empty or malformed server ID.
        // The chat screen validates this too, but catching it here gives the
        // user a useful message instead of opening a broken screen.
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,80}")) {
            Toast.makeText(this, "Сервер вернул некорректный ID чата",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(this, PaniGramChatActivity.class);
        intent.putExtra(PaniGramChatActivity.EXTRA_CHAT_ID, id);
        intent.putExtra(PaniGramChatActivity.EXTRA_CHAT_TITLE,
                title == null || title.trim().isEmpty() ? "Чат PaniGram" : title.trim());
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
                            if (isFinishing() || isDestroyed()) return;
                            setBusy(false);
                            if (Boolean.FALSE.equals(serverRevoked)) {
                                Toast.makeText(PaniGramHomeActivity.this,
                                        "Вы вышли на этом устройстве. Сервер не подтвердил отзыв сеанса; он завершится по сроку действия.",
                                        Toast.LENGTH_LONG).show();
                            }
                            openAuth();
                        }
                        @Override public void onError(int code, String message) {
                            if (isFinishing() || isDestroyed()) return;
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
        if (statusView == null) return;
        if (busy) {
            statusView.setText("Загрузка…");
        } else {
            statusView.setText(chatCountLabel(chatAdapter == null ? 0 : chatAdapter.getTotalCount()));
        }
    }

    private String chatCountLabel(int count) {
        if (count == 1) return "1 чат";
        if (count >= 2 && count <= 4) return count + " чата";
        return count + " чатов";
    }

    private void showEmpty(String message) {
        if (emptyView != null) {
            emptyView.setText(message);
            emptyView.setVisibility(View.VISIBLE);
        }
        if (chatRecycler != null) chatRecycler.setVisibility(View.GONE);
    }

    private EditText dialogInput(String hint) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(dp(12), 0, dp(12), 0);
        return input;
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) {
        return AndroidUtilities.dp(value);
    }
}
