package org.telegram.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.messenger.PaniGramSession;
import org.json.JSONArray;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;

import java.util.List;

/**
 * Native fragment-backed PaniGram dialogs screen.
 * All dialog data is loaded through PaniGramRepository; no Telegram TLRPC models.
 */
public final class PaniGramDialogsFragment extends PaniGramBaseFragment {
    private RecyclerListView listView;
    private PaniGramDialogAdapter adapter;
    private TextView emptyView;
    private TextView statusView;
    private EditText searchView;
    private LinearLayout folderTabs;
    private final TextView[] folderTabLabels = new TextView[3];
    private int selectedFolder;
    private boolean loading;
    private boolean authRequested;
    private boolean screenResumed;
    private FrameLayout screenRoot;
    private View drawerScrim;
    private LinearLayout drawerPanel;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private static final long REFRESH_INTERVAL_MS = 15000L;
    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            if (!isFinished && screenResumed && getParentActivity() != null && !loading
                    && PaniGramRepository.getInstance().hasSession(getParentActivity())) {
                loadChats();
            }
            if (!isFinished && screenResumed) {
                refreshHandler.postDelayed(this, REFRESH_INTERVAL_MS);
            }
        }
    };

    @Override
    protected View createView(android.content.Context context) {
        int background = color(Theme.key_windowBackgroundWhite, 0xff111117);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        actionBar = new ActionBar(context);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, background));
        actionBar.setTitle("PaniGram");
        actionBar.setSubtitle("Независимый мессенджер");
        actionBar.createMenu().addItem(9001, "☰");
        org.telegram.ui.ActionBar.ActionBarMenuItem menu = actionBar.createMenu().addItem(9000, "⋮");
        menu.addSubItem(1, 0, "Обновить чаты");
        menu.addSubItem(2, 0, "Мой профиль");
        menu.addSubItem(3, 0, "PaniStars и подарки");
        menu.addSubItem(4, 0, "Настройки");
        menu.addSubItem(5, 0, "Новый личный чат");
        menu.addSubItem(6, 0, "Создать группу");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == 9001) { toggleDrawer(true); return; }
                if (id == 1) loadChats();
                else if (id == 2) presentFragment(new PaniGramProfileFragment());
                else if (id == 3) presentFragment(new PaniGramWalletFragment());
                else if (id == 4) presentFragment(new PaniGramSettingsFragment());
                else if (id == 5) showCreateDirectChat();
                else if (id == 6) showCreateGroupChat();
            }
        });
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(56)));

        statusView = new TextView(context);
        statusView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        statusView.setTextSize(13);
        statusView.setPadding(dp(18), dp(8), dp(18), dp(8));
        statusView.setOnClickListener(v -> {
            if (!loading) loadChats();
        });
        root.addView(statusView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        searchView = new EditText(context);
        searchView.setSingleLine(true);
        searchView.setTextSize(15);
        searchView.setHint("Поиск");
        searchView.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        searchView.setHintTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        searchView.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        searchView.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable searchBackground = new GradientDrawable();
        searchBackground.setColor(color(Theme.key_windowBackgroundWhite, 0xff25252d));
        searchBackground.setCornerRadius(dp(12));
        searchBackground.setStroke(dp(1), color(Theme.key_divider, 0x33222222));
        searchView.setBackground(searchBackground);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        searchParams.setMargins(dp(12), dp(4), dp(12), dp(8));
        root.addView(searchView, searchParams);

        HorizontalScrollView folderScroll = new HorizontalScrollView(context);
        folderScroll.setHorizontalScrollBarEnabled(false);
        folderScroll.setFillViewport(false);
        folderTabs = new LinearLayout(context);
        folderTabs.setOrientation(LinearLayout.HORIZONTAL);
        folderTabs.setPadding(dp(8), 0, dp(8), dp(6));
        folderScroll.addView(folderTabs, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addFolderTab(context, 0, "Все чаты");
        addFolderTab(context, 1, "Личные");
        addFolderTab(context, 2, "Группы");
        root.addView(folderScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        FrameLayout listContainer = new FrameLayout(context);
        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context));
        listView.setVerticalScrollBarEnabled(false);
        adapter = new PaniGramDialogAdapter(context, (chat, title) -> openChat(chat, title));
        listView.setAdapter(adapter);
        listContainer.addView(listView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        emptyView = new TextView(context);
        emptyView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        emptyView.setTextSize(15);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(28), dp(44), dp(28), dp(44));
        listContainer.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(listContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        searchView.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (adapter != null) {
                    adapter.filter(s == null ? "" : s.toString());
                    updateEmpty();
                }
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        screenRoot = new FrameLayout(context);
        screenRoot.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        buildDrawer(context);
        showEmpty("Загружаем чаты…");
        return screenRoot;
    }

    private void addFolderTab(Context context, int folder, String title) {
        TextView tab = new TextView(context);
        folderTabLabels[folder] = tab;
        tab.setText(title);
        tab.setTextSize(14);
        tab.setGravity(Gravity.CENTER);
        tab.setSingleLine(true);
        tab.setPadding(dp(16), 0, dp(16), 0);
        tab.setBackgroundResource(android.R.drawable.list_selector_background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        params.setMargins(dp(4), 0, dp(4), 0);
        folderTabs.addView(tab, params);
        tab.setOnClickListener(v -> {
            selectedFolder = folder;
            if (adapter != null) adapter.setFolder(folder);
            updateFolderTabStyles();
            updateEmpty();
        });
        updateFolderTabStyles();
    }

    private void updateFolderTabStyles() {
        for (int i = 0; i < folderTabLabels.length; i++) {
            TextView tab = folderTabLabels[i];
            if (tab == null) continue;
            boolean selected = i == selectedFolder;
            GradientDrawable background = new GradientDrawable();
            background.setColor(selected
                    ? color(Theme.key_chats_actionBackground, 0xff3f8fe8)
                    : color(Theme.key_windowBackgroundWhite, 0xff25252d));
            background.setCornerRadius(dp(18));
            tab.setBackground(background);
            tab.setTextColor(selected ? Color.WHITE
                    : color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
            tab.setTypeface(android.graphics.Typeface.create(
                    "sans-serif-medium", selected ? android.graphics.Typeface.BOLD
                            : android.graphics.Typeface.NORMAL));
        }
    }

    private void buildDrawer(Context context) {
        drawerScrim = new View(context);
        drawerScrim.setBackgroundColor(0x99000000);
        drawerScrim.setVisibility(View.GONE);
        screenRoot.addView(drawerScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        drawerScrim.setOnClickListener(v -> toggleDrawer(false));

        drawerPanel = new LinearLayout(context);
        drawerPanel.setOrientation(LinearLayout.VERTICAL);
        drawerPanel.setPadding(0, dp(28), 0, dp(16));
        drawerPanel.setBackgroundColor(color(Theme.key_actionBarDefault, 0xff191923));
        drawerPanel.setVisibility(View.GONE);
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
                dp(304), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.LEFT | Gravity.TOP);
        screenRoot.addView(drawerPanel, panelParams);

        String username = PaniGramSession.username(context);
        String publicId = PaniGramSession.publicId(context);
        TextView header = new TextView(context);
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
            presentFragment(new PaniGramProfileFragment());
        });
        drawerPanel.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(132)));

        addDrawerRow("Мои чаты", () -> toggleDrawer(false));
        addDrawerRow("Новый чат", () -> { toggleDrawer(false); showCreateDirectChat(); });
        addDrawerRow("Новая группа", () -> { toggleDrawer(false); showCreateGroupChat(); });
        addDrawerRow("Мой профиль", () -> {
            toggleDrawer(false);
            presentFragment(new PaniGramProfileFragment());
        });
        addDrawerRow("PaniStars и подарки", () -> {
            toggleDrawer(false);
            presentFragment(new PaniGramWalletFragment());
        });
        addDrawerRow("Настройки", () -> {
            toggleDrawer(false);
            presentFragment(new PaniGramSettingsFragment());
        });
        View spacer = new View(context);
        drawerPanel.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));
    }

    private void addDrawerRow(String title, Runnable action) {
        TextView row = new TextView(getParentActivity());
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

    public boolean closeDrawerIfOpen() {
        if (drawerPanel != null && drawerPanel.getVisibility() == View.VISIBLE) {
            toggleDrawer(false);
            return true;
        }
        return false;
    }

    @Override
    public void onResume() {
        screenResumed = true;
        super.onResume();
        if (PaniGramRepository.getInstance().hasSession(getParentActivity())) {
            authRequested = false;
            loadChats();
            refreshHandler.removeCallbacks(refreshRunnable);
            refreshHandler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS);
        } else if (!authRequested) {
            authRequested = true;
            Intent intent = new Intent(getParentActivity(), PaniGramAuthActivity.class);
            startActivityForResult(intent, 4101);
        }
    }

    @Override
    public void onPause() {
        screenResumed = false;
        refreshHandler.removeCallbacks(refreshRunnable);
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        screenResumed = false;
        refreshHandler.removeCallbacks(refreshRunnable);
        super.onFragmentDestroy();
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode == 4101) {
            authRequested = false;
            if (resultCode == Activity.RESULT_OK) {
                loadChats();
            } else if (getParentActivity() != null) {
                getParentActivity().finish();
            }
        }
    }

    private void loadChats() {
        if (loading || getParentActivity() == null) return;
        loading = true;
        // Don't flash a loading banner over an already populated list during
        // periodic background refreshes.
        if (adapter == null || adapter.getTotalCount() == 0) {
            statusView.setText("Загрузка…");
        }
        PaniGramRepository.getInstance().loadChats(getParentActivity(),
                new PaniGramRepository.Result<List<PaniGramModels.Chat>>() {
            @Override public void onSuccess(List<PaniGramModels.Chat> chats) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                String anchorPublicId = null;
                int anchorTop = 0;
                if (listView != null && listView.getVisibility() == View.VISIBLE
                        && listView.getLayoutManager() instanceof LinearLayoutManager) {
                    LinearLayoutManager layout = (LinearLayoutManager) listView.getLayoutManager();
                    int anchorPosition = layout.findFirstVisibleItemPosition();
                    PaniGramModels.Chat anchorChat = adapter == null
                            ? null : adapter.getItem(anchorPosition);
                    View anchor = anchorPosition == RecyclerView.NO_POSITION
                            ? null : layout.findViewByPosition(anchorPosition);
                    if (anchorChat != null) anchorPublicId = anchorChat.publicId;
                    if (anchor != null) anchorTop = anchor.getTop();
                }
                loading = false;
                statusView.setText(chatCountLabel(chats == null ? 0 : chats.size()));
                adapter.setItems(chats);
                updateEmpty();
                int restoredAnchor = adapter.findPositionByPublicId(anchorPublicId);
                if (restoredAnchor != RecyclerView.NO_POSITION) {
                    final int restorePosition = restoredAnchor;
                    final int restoreTop = anchorTop;
                    listView.post(() -> {
                        if (listView != null
                                && listView.getLayoutManager() instanceof LinearLayoutManager) {
                            ((LinearLayoutManager) listView.getLayoutManager())
                                    .scrollToPositionWithOffset(restorePosition, restoreTop);
                        }
                    });
                }
            }
            @Override public void onError(int statusCode, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                if (statusCode == 401) {
                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                    authRequested = false;
                    onResume();
                } else {
                    statusView.setText("Не удалось обновить чаты · нажми здесь, чтобы повторить");
                    if (adapter == null || adapter.getTotalCount() == 0) {
                        showEmpty("Не удалось загрузить чаты");
                    }
                }
            }
        });
    }

    private void showCreateDirectChat() {
        if (getParentActivity() == null) return;
        EditText username = new EditText(getParentActivity());
        username.setSingleLine(true);
        username.setHint("Имя пользователя без @");
        new AlertDialog.Builder(getParentActivity()).setTitle("Новый личный чат").setView(username)
                .setNegativeButton("Отмена", null).setPositiveButton("Создать", (dialog, which) -> {
                    String value = username.getText().toString().trim().replaceFirst("^@", "");
                    if (!value.matches("[A-Za-z0-9_]{3,24}")) { statusView.setText("Некорректное имя пользователя"); return; }
                    statusView.setText("Создаём личный чат…");
                    PaniGramRepository.getInstance().createDirectChat(getParentActivity(), value, new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            if (isFinished || getParentActivity() == null || fragmentView == null) return;
                            loadChats(); presentFragment(new PaniGramChatFragment(id, "@" + value));
                        }
                        @Override public void onError(int code, String message) {
                            if (!isFinished && getParentActivity() != null && fragmentView != null) {
                                if (code == 401) {
                                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                                    authRequested = false;
                                    onResume();
                                } else {
                                    statusView.setText(message == null ? "Не удалось создать чат" : message);
                                }
                            }
                        }
                    });
                }).show();
    }

    private void showCreateGroupChat() {
        if (getParentActivity() == null) return;
        LinearLayout form = new LinearLayout(getParentActivity());
        form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(20), dp(4), dp(20), 0);
        EditText title = new EditText(getParentActivity()); title.setSingleLine(true); title.setHint("Название группы"); form.addView(title);
        EditText members = new EditText(getParentActivity()); members.setHint("Имена участников через запятую"); members.setMinLines(2); members.setMaxLines(4); form.addView(members);
        new AlertDialog.Builder(getParentActivity()).setTitle("Новая группа").setView(form)
                .setNegativeButton("Отмена", null).setPositiveButton("Создать", (dialog, which) -> {
                    String groupTitle = title.getText().toString().trim();
                    String raw = members.getText().toString().trim();
                    JSONArray usernames = new JSONArray();
                    java.util.LinkedHashMap<String, String> unique = new java.util.LinkedHashMap<>();
                    boolean invalidUsername = false;
                    for (String item : raw.split("[,\\n;]+")) {
                        String value = item.trim().replaceFirst("^@", "");
                        if (value.isEmpty()) continue;
                        if (!value.matches("[A-Za-z0-9_]{3,24}")) {
                            invalidUsername = true;
                            break;
                        }
                        unique.put(value.toLowerCase(java.util.Locale.ROOT), value);
                    }
                    if (groupTitle.isEmpty() || groupTitle.length() > 64) {
                        statusView.setText("Название группы должно содержать от 1 до 64 символов");
                        return;
                    }
                    if (invalidUsername) {
                        statusView.setText("Проверь имена участников: допустимы 3–24 латинских символа, цифры и _");
                        return;
                    }
                    for (String value : unique.values()) usernames.put(value);
                    if (usernames.length() == 0) {
                        statusView.setText("Добавь хотя бы одного участника PaniGram");
                        return;
                    }
                    statusView.setText("Создаём группу…");
                    PaniGramRepository.getInstance().createGroupChat(getParentActivity(), groupTitle, usernames, new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            if (isFinished || getParentActivity() == null || fragmentView == null) return;
                            loadChats(); presentFragment(new PaniGramChatFragment(id, groupTitle));
                        }
                        @Override public void onError(int code, String message) {
                            if (!isFinished && getParentActivity() != null && fragmentView != null) {
                                if (code == 401) {
                                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                                    authRequested = false;
                                    onResume();
                                } else {
                                    statusView.setText(message == null ? "Не удалось создать группу" : message);
                                }
                            }
                        }
                    });
                }).show();
    }
    private void openChat(PaniGramModels.Chat chat, String title) {
        if (chat == null || chat.publicId == null || !chat.publicId.matches("[A-Za-z0-9_-]{1,80}")) return;
        presentFragment(new PaniGramChatFragment(chat.publicId, title));
    }

    private void updateEmpty() {
        if (adapter == null || emptyView == null || listView == null) return;
        if (adapter.getItemCount() == 0) {
            String query = searchView == null ? "" : searchView.getText().toString().trim();
            if (!query.isEmpty()) {
                showEmpty("Ничего не найдено");
            } else if (adapter.getTotalCount() > 0) {
                showEmpty(selectedFolder == 2
                        ? "В этой папке пока нет групп"
                        : "В этой папке пока нет личных чатов");
            } else {
                showEmpty("Пока нет чатов");
            }
        } else {
            emptyView.setVisibility(View.GONE);
            listView.setVisibility(View.VISIBLE);
        }
    }

    private void showEmpty(String message) {
        if (emptyView != null) {
            emptyView.setText(message);
            emptyView.setVisibility(View.VISIBLE);
        }
        if (listView != null) listView.setVisibility(View.GONE);
    }

    private String chatCountLabel(int count) {
        if (count == 1) return "1 чат";
        if (count >= 2 && count <= 4) return count + " чата";
        return count + " чатов";
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) { return AndroidUtilities.dp(value); }
}
