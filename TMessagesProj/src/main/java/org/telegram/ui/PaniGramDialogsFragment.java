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
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        org.telegram.ui.ActionBar.ActionBarMenuItem menu = actionBar.createMenu().addItem(9000, "⋮");
        menu.addSubItem(1, 0, "Обновить чаты");
        menu.addSubItem(2, 0, "PaniStars и подарки");
        menu.addSubItem(3, 0, "Новый личный чат");
        menu.addSubItem(4, 0, "Создать группу");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == 1) loadChats();
                else if (id == 2) {
                    presentFragment(new PaniGramWalletFragment());
                    if (getParentActivity() instanceof PaniGramNavigationActivity) {
                        ((PaniGramNavigationActivity) getParentActivity())
                                .setBottomNavigationVisible(false);
                    }
                }
                else if (id == 3) showCreateDirectChat();
                else if (id == 4) showCreateGroupChat();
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
        statusView.setVisibility(View.GONE);

        searchView = new EditText(context);
        searchView.setSingleLine(true);
        searchView.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchView.setTextSize(15);
        searchView.setHint("Поиск");
        searchView.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
        searchView.setHintTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        searchView.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        searchView.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable searchBackground = new GradientDrawable();
        searchBackground.setColor(color(Theme.key_windowBackgroundWhite, 0xff25252d));
        searchBackground.setCornerRadius(dp(22));
        searchBackground.setStroke(dp(1), color(Theme.key_divider, 0x33222222));
        searchView.setBackground(searchBackground);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        searchParams.setMargins(dp(16), dp(6), dp(16), dp(8));
        root.addView(searchView, searchParams);

        HorizontalScrollView folderScroll = new HorizontalScrollView(context);
        folderScroll.setHorizontalScrollBarEnabled(false);
        folderScroll.setFillViewport(false);
        folderTabs = new LinearLayout(context);
        folderTabs.setOrientation(LinearLayout.HORIZONTAL);
        folderTabs.setPadding(dp(7), dp(4), dp(7), dp(4));
        GradientDrawable folderBackground = new GradientDrawable();
        folderBackground.setColor(color(Theme.key_windowBackgroundWhite, 0xff242424));
        folderBackground.setCornerRadius(dp(24));
        folderTabs.setBackground(folderBackground);
        folderScroll.addView(folderTabs, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addFolderTab(context, 0, "Все");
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

        // Telegram-style floating compose action, kept entirely within PaniGram.
        TextView compose = new TextView(context);
        compose.setText("+");
        compose.setTextSize(32);
        compose.setGravity(Gravity.CENTER);
        compose.setIncludeFontPadding(false);
        compose.setTextColor(Color.WHITE);
        compose.setTypeface(android.graphics.Typeface.create(
                "sans-serif-light", android.graphics.Typeface.NORMAL));
        GradientDrawable composeBackground = new GradientDrawable();
        composeBackground.setShape(GradientDrawable.OVAL);
        composeBackground.setColor(color(Theme.key_chats_actionBackground, 0xff3390ec));
        compose.setBackground(composeBackground);
        compose.setElevation(dp(8));
        compose.setFocusable(true);
        compose.setClickable(true);
        compose.setContentDescription("Создать личный чат");
        FrameLayout.LayoutParams composeParams = new FrameLayout.LayoutParams(
                dp(56), dp(56), Gravity.RIGHT | Gravity.BOTTOM);
        composeParams.setMargins(0, 0, dp(18), dp(18));
        screenRoot.addView(compose, composeParams);
        compose.setOnClickListener(v -> showCreateDirectChat());
        compose.setOnLongClickListener(v -> {
            showCreateGroupChat();
            return true;
        });

        showEmpty("Загружаем чаты…");
        return screenRoot;
    }

    private void addFolderTab(Context context, int folder, String title) {
        TextView tab = new TextView(context);
        folderTabLabels[folder] = tab;
        tab.setText(title);
        tab.setTextSize(14);
        tab.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        tab.setGravity(Gravity.CENTER);
        tab.setSingleLine(true);
        tab.setPadding(dp(17), 0, dp(17), 0);
        tab.setBackgroundResource(android.R.drawable.list_selector_background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        params.setMargins(dp(2), 0, dp(2), 0);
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
            background.setColor(selected ? 0xff49345f : Color.TRANSPARENT);
            background.setCornerRadius(dp(20));
            tab.setBackground(background);
            tab.setTextColor(selected ? 0xffd0a8ff
                    : color(Theme.key_windowBackgroundWhiteGrayText2, 0xffa4a4a8));
            tab.setTypeface(android.graphics.Typeface.create(
                    "sans-serif-medium", selected ? android.graphics.Typeface.BOLD
                            : android.graphics.Typeface.NORMAL));
        }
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
                statusView.setVisibility(View.GONE);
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
                    statusView.setVisibility(View.VISIBLE);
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
                    statusView.setVisibility(View.VISIBLE);
                    PaniGramRepository.getInstance().createDirectChat(getParentActivity(), value, new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            if (isFinished || getParentActivity() == null || fragmentView == null) return;
                            loadChats();
                            presentFragment(new PaniGramChatFragment(id, "@" + value));
                            if (getParentActivity() instanceof PaniGramNavigationActivity) {
                                ((PaniGramNavigationActivity) getParentActivity()).setBottomNavigationVisible(false);
                            }
                        }
                        @Override public void onError(int code, String message) {
                            if (!isFinished && getParentActivity() != null && fragmentView != null) {
                                if (code == 401) {
                                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                                    authRequested = false;
                                    onResume();
                                } else {
                                    statusView.setText(message == null ? "Не удалось создать чат" : message);
                                    statusView.setVisibility(View.VISIBLE);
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
                    statusView.setVisibility(View.VISIBLE);
                    PaniGramRepository.getInstance().createGroupChat(getParentActivity(), groupTitle, usernames, new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            if (isFinished || getParentActivity() == null || fragmentView == null) return;
                            loadChats();
                            presentFragment(new PaniGramChatFragment(id, groupTitle));
                            if (getParentActivity() instanceof PaniGramNavigationActivity) {
                                ((PaniGramNavigationActivity) getParentActivity()).setBottomNavigationVisible(false);
                            }
                        }
                        @Override public void onError(int code, String message) {
                            if (!isFinished && getParentActivity() != null && fragmentView != null) {
                                if (code == 401) {
                                    PaniGramSession.clear(getParentActivity().getApplicationContext());
                                    authRequested = false;
                                    onResume();
                                } else {
                                    statusView.setText(message == null ? "Не удалось создать группу" : message);
                                    statusView.setVisibility(View.VISIBLE);
                                }
                            }
                        }
                    });
                }).show();
    }
    private void openChat(PaniGramModels.Chat chat, String title) {
        if (chat == null || chat.publicId == null || !chat.publicId.matches("[A-Za-z0-9_-]{1,80}")) return;
        presentFragment(new PaniGramChatFragment(chat.publicId, title));
        if (getParentActivity() instanceof PaniGramNavigationActivity) {
            ((PaniGramNavigationActivity) getParentActivity()).setBottomNavigationVisible(false);
        }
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
