package org.telegram.ui;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;

import java.util.List;

/** PaniGram conversation backed by its own API and Telegram RecyclerListView primitives. */
public final class PaniGramChatActivity extends Activity {
    public static final String EXTRA_CHAT_ID = "panigram_chat_id";
    public static final String EXTRA_CHAT_TITLE = "panigram_chat_title";

    private String chatId;
    private String chatTitle;
    private RecyclerListView messagesList;
    private PaniGramMessageAdapter messagesAdapter;
    private TextView emptyView;
    private EditText composer;
    private Button sendButton;
    private Button refreshButton;
    private TextView statusView;
    private long lastServerId;
    private boolean loading;
    private boolean sending;
    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            if (isFinishing() || isDestroyed()) return;
            if (!loading && !sending) loadMessages(true);
            refreshHandler.postDelayed(this, 5000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        chatId = getIntent().getStringExtra(EXTRA_CHAT_ID);
        chatTitle = getIntent().getStringExtra(EXTRA_CHAT_TITLE);
        if (chatId == null || !chatId.matches("[A-Za-z0-9_-]{1,80}")) {
            Toast.makeText(this, "Некорректный идентификатор чата", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        if (chatTitle == null || chatTitle.trim().isEmpty()) chatTitle = "Чат PaniGram";
        buildScreen();
        loadMessages(false);
    }

    @Override protected void onResume() {
        super.onResume();
        refreshHandler.removeCallbacks(refreshRunnable);
        refreshHandler.postDelayed(refreshRunnable, 5000L);
    }

    @Override protected void onPause() {
        refreshHandler.removeCallbacks(refreshRunnable);
        super.onPause();
    }

    private void buildScreen() {
        int background = color(Theme.key_windowBackgroundWhite, Color.rgb(17, 17, 23));
        getWindow().setStatusBarColor(color(Theme.key_actionBarDefault, background));
        getWindow().setNavigationBarColor(background);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        ActionBar actionBar = new ActionBar(this);
        actionBar.setAddToContainer(false);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, background));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(chatTitle);
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        actionBar.getBackButton().setOnClickListener(v -> finish());
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        LinearLayout refreshRow = new LinearLayout(this);
        refreshRow.setGravity(Gravity.CENTER_VERTICAL);
        refreshRow.setPadding(dp(12), dp(4), dp(12), dp(4));
        statusView = new TextView(this);
        statusView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        statusView.setTextSize(12);
        refreshRow.addView(statusView, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        refreshButton = new Button(this);
        refreshButton.setText("Обновить");
        refreshButton.setAllCaps(false);
        refreshButton.setOnClickListener(v -> loadMessages(true));
        refreshRow.addView(refreshButton);
        root.addView(refreshRow);

        FrameLayout messagesContainer = new FrameLayout(this);
        messagesList = new RecyclerListView(this);
        messagesList.setLayoutManager(new LinearLayoutManager(this));
        messagesList.setVerticalScrollBarEnabled(false);
        messagesAdapter = new PaniGramMessageAdapter(this);
        messagesList.setAdapter(messagesAdapter);
        messagesContainer.addView(messagesList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        emptyView = new TextView(this);
        emptyView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(20), dp(30), dp(20), dp(30));
        messagesContainer.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(messagesContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout composerRow = new LinearLayout(this);
        composerRow.setGravity(Gravity.CENTER_VERTICAL);
        composerRow.setPadding(dp(10), dp(8), dp(10), dp(8));
        composer = new EditText(this);
        composer.setSingleLine(false);
        composer.setMinLines(1);
        composer.setMaxLines(4);
        composer.setTextSize(15);
        composer.setHint("Сообщение");
        composer.setImeOptions(EditorInfo.IME_ACTION_SEND);
        composerRow.addView(composer, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sendButton = new Button(this);
        sendButton.setText("Отправить");
        sendButton.setAllCaps(false);
        sendButton.setOnClickListener(v -> sendMessage());
        composerRow.addView(sendButton);
        root.addView(composerRow);
        composer.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage();
                return true;
            }
            return false;
        });
        setContentView(root);
        showMessage("Загружаем сообщения…");
    }

    private void loadMessages(boolean incremental) {
        if (loading || sending) return;
        loading = true;
        setLoadingBusy(true);
        long cursor = incremental ? lastServerId : 0L;
        PaniGramRepository.getInstance().loadMessages(getApplicationContext(), chatId, cursor,
                new PaniGramRepository.Result<List<PaniGramModels.Message>>() {
            @Override public void onSuccess(List<PaniGramModels.Message> messages) {
                boolean keepAtBottom = !incremental || !messagesList.canScrollVertically(1);
                loading = false;
                setLoadingBusy(false);
                if (!incremental) {
                    messagesAdapter.replace(messages);
                    lastServerId = 0L;
                } else {
                    messagesAdapter.append(messages);
                }
                for (PaniGramModels.Message message : messages) {
                    if (message.serverId > lastServerId) lastServerId = message.serverId;
                }
                boolean isEmpty = messagesAdapter.getItemCount() == 0;
                emptyView.setText("Пока нет сообщений. Напиши первым.");
                emptyView.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
                if (!incremental || !messages.isEmpty()) {
                    statusView.setText(isEmpty ? "Пока нет сообщений"
                            : "Сообщений загружено: " + messagesAdapter.getItemCount());
                }
                if (keepAtBottom) scrollToBottom();
            }

            @Override public void onError(int statusCode, String message) {
                loading = false;
                setLoadingBusy(false);
                if (statusCode == 401) {
                    Toast.makeText(PaniGramChatActivity.this,
                            "Сессия PaniGram завершилась. Войдите снова.", Toast.LENGTH_LONG).show();
                    finish();
                } else {
                    statusView.setText("Ошибка загрузки");
                    Toast.makeText(PaniGramChatActivity.this, message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void sendMessage() {
        if (sending) return;
        String body = composer.getText().toString().trim();
        if (body.isEmpty()) return;
        sending = true;
        setSendingBusy(true);
        sendButton.setText("…");
        PaniGramRepository.getInstance().sendMessage(getApplicationContext(), chatId, body,
                new PaniGramRepository.Result<org.json.JSONObject>() {
            @Override public void onSuccess(org.json.JSONObject response) {
                sending = false;
                setSendingBusy(false);
                composer.setText("");
                sendButton.setText("Отправить");
                loadMessages(true);
            }
            @Override public void onError(int statusCode, String message) {
                sending = false;
                setSendingBusy(false);
                sendButton.setText("Отправить");
                Toast.makeText(PaniGramChatActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showMessage(String message) {
        emptyView.setText(message);
        emptyView.setVisibility(View.VISIBLE);
    }

    private void scrollToBottom() {
        messagesList.post(() -> {
            int count = messagesAdapter.getItemCount();
            if (count > 0) messagesList.scrollToPosition(count - 1);
        });
    }

    private void setLoadingBusy(boolean busy) {
        refreshButton.setEnabled(!busy);
        refreshButton.setAlpha(busy ? 0.6f : 1f);
    }

    private void setSendingBusy(boolean busy) {
        sendButton.setEnabled(!busy);
        composer.setEnabled(!busy);
        sendButton.setAlpha(busy ? 0.6f : 1f);
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) { return AndroidUtilities.dp(value); }
}
