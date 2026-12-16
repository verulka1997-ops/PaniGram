package org.telegram.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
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
    private boolean loading;
    private boolean authRequested;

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
        org.telegram.ui.ActionBar.ActionBarMenuItem menu = actionBar.createMenu().addItem(9000, "⋮");
        menu.addSubItem(1, 0, "Обновить чаты");
        menu.addSubItem(2, 0, "Мой профиль");
        menu.addSubItem(3, 0, "PaniStars и подарки");
        menu.addSubItem(4, 0, "Настройки");
        menu.addSubItem(5, 0, "Новый личный чат");
        menu.addSubItem(6, 0, "Создать группу");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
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
        root.addView(statusView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        searchView = new EditText(context);
        searchView.setSingleLine(true);
        searchView.setTextSize(15);
        searchView.setHint("Поиск");
        searchView.setPadding(dp(16), 0, dp(16), 0);
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        searchParams.setMargins(dp(12), dp(4), dp(12), dp(8));
        root.addView(searchView, searchParams);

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
        showEmpty("Загружаем чаты…");
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (PaniGramRepository.getInstance().hasSession(getParentActivity())) {
            authRequested = false;
            loadChats();
        } else if (!authRequested) {
            authRequested = true;
            Intent intent = new Intent(getParentActivity(), PaniGramAuthActivity.class);
            startActivityForResult(intent, 4101);
        }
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
        statusView.setText("Загрузка…");
        PaniGramRepository.getInstance().loadChats(getParentActivity(),
                new PaniGramRepository.Result<List<PaniGramModels.Chat>>() {
            @Override public void onSuccess(List<PaniGramModels.Chat> chats) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                statusView.setText(chatCountLabel(chats == null ? 0 : chats.size()));
                adapter.setItems(chats);
                updateEmpty();
            }
            @Override public void onError(int statusCode, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                if (statusCode == 401) {
                    authRequested = false;
                    onResume();
                } else {
                    statusView.setText("Не удалось загрузить чаты: " + message);
                    showEmpty("Не удалось загрузить чаты");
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
                            if (!isFinished && getParentActivity() != null && fragmentView != null) statusView.setText(message == null ? "Не удалось создать чат" : message);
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
                    String raw = members.getText().toString().trim(); JSONArray usernames = new JSONArray();
                    for (String item : raw.split("[,\\n;]+")) { String value = item.trim().replaceFirst("^@", ""); if (value.matches("[A-Za-z0-9_]{3,24}")) usernames.put(value); }
                    if (groupTitle.isEmpty() || groupTitle.length() > 64 || usernames.length() == 0) { statusView.setText("Укажи название и хотя бы одного участника PaniGram"); return; }
                    statusView.setText("Создаём группу…");
                    PaniGramRepository.getInstance().createGroupChat(getParentActivity(), groupTitle, usernames, new PaniGramRepository.Result<String>() {
                        @Override public void onSuccess(String id) {
                            if (isFinished || getParentActivity() == null || fragmentView == null) return;
                            loadChats(); presentFragment(new PaniGramChatFragment(id, groupTitle));
                        }
                        @Override public void onError(int code, String message) {
                            if (!isFinished && getParentActivity() != null && fragmentView != null) statusView.setText(message == null ? "Не удалось создать группу" : message);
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
            showEmpty(query.isEmpty() ? "Пока нет чатов" : "Ничего не найдено");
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
