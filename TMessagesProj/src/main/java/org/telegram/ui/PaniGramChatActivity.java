package org.telegram.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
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

import java.util.List;

/**
 * PaniGram-native conversation screen using the upstream ActionBar/theme.
 * Message identity and persistence remain entirely on the PaniGram backend.
 */
public final class PaniGramChatActivity extends Activity {
    public static final String EXTRA_CHAT_ID = "panigram_chat_id";
    public static final String EXTRA_CHAT_TITLE = "panigram_chat_title";

    private String chatId;
    private String chatTitle;
    private LinearLayout messagesColumn;
    private ScrollView messagesScroll;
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
            if (!loading && !sending) {
                loadMessages(true);
            }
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

    @Override
    protected void onResume() {
        super.onResume();
        refreshHandler.removeCallbacks(refreshRunnable);
        refreshHandler.postDelayed(refreshRunnable, 5000L);
    }

    @Override
    protected void onPause() {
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

        messagesScroll = new ScrollView(this);
        messagesScroll.setFillViewport(true);
        messagesColumn = new LinearLayout(this);
        messagesColumn.setOrientation(LinearLayout.VERTICAL);
        messagesColumn.setPadding(dp(12), dp(10), dp(12), dp(14));
        messagesScroll.addView(messagesColumn, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(messagesScroll, new LinearLayout.LayoutParams(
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
            @Override
            public void onSuccess(List<PaniGramModels.Message> messages) {
                boolean shouldKeepAtBottom = !incremental
                        || messagesScroll.getScrollY() + messagesScroll.getHeight()
                        >= messagesColumn.getHeight() - dp(48);
                loading = false;
                setLoadingBusy(false);
                if (!incremental) {
                    messagesColumn.removeAllViews();
                    lastServerId = 0L;
                }
                if (incremental && !messages.isEmpty()) {
                    // A chat that was initially empty may still contain its
                    // placeholder view. Remove it before appending the first
                    // message received by the background poller.
                    for (int i = messagesColumn.getChildCount() - 1; i >= 0; i--) {
                        View child = messagesColumn.getChildAt(i);
                        if ("panigram_empty_placeholder".equals(child.getTag())) {
                            messagesColumn.removeViewAt(i);
                        }
                    }
                }
                for (PaniGramModels.Message message : messages) {
                    addMessage(message);
                    if (message.serverId > lastServerId) lastServerId = message.serverId;
                }
                if (!incremental && messages.isEmpty()) {
                    showMessage("Пока нет сообщений. Напиши первым.");
                }
                if (!incremental || !messages.isEmpty()) {
                    statusView.setText(messages.isEmpty()
                            ? "Пока нет сообщений"
                            : "Сообщений загружено: " + messages.size());
                }
                if (shouldKeepAtBottom) {
                    scrollToBottom();
                }
            }

            @Override
            public void onError(int statusCode, String message) {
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

    private void addMessage(PaniGramModels.Message message) {
        int primary = color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE);
        int secondary = color(Theme.key_windowBackgroundWhiteGrayText2, Color.LTGRAY);
        String ownUsername = PaniGramSession.username(this);
        boolean outgoing = ownUsername != null
                && ownUsername.equalsIgnoreCase(message.senderUsername);

        LinearLayout bubble = new LinearLayout(this);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setPadding(dp(12), dp(8), dp(12), dp(8));
        bubble.setBackgroundColor(color(outgoing
                ? Theme.key_chat_outBubble : Theme.key_chat_inBubble,
                outgoing ? 0xFF40315B : 0xFF292833));
        LinearLayout.LayoutParams bubbleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bubbleParams.gravity = outgoing ? Gravity.END : Gravity.START;
        bubbleParams.leftMargin = dp(outgoing ? 42 : 4);
        bubbleParams.rightMargin = dp(outgoing ? 4 : 42);
        bubbleParams.bottomMargin = dp(7);

        if (!outgoing) {
            TextView sender = new TextView(this);
            sender.setText(message.senderName == null || message.senderName.isEmpty()
                    ? message.senderUsername : message.senderName);
            sender.setTextColor(color(Theme.key_chat_inReplyNameText, 0xFFB79BFF));
            sender.setTextSize(12);
            sender.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            bubble.addView(sender);
        }

        TextView body = new TextView(this);
        String text = message.body == null ? "" : message.body;
        if (message.attachmentName != null && !message.attachmentName.isEmpty()) {
            text = text.isEmpty() ? "Файл: " + message.attachmentName
                    : text + "\nФайл: " + message.attachmentName;
        }
        body.setText(text.isEmpty() ? "Вложение" : text);
        body.setTextColor(primary);
        body.setTextSize(15);
        bubble.addView(body);

        TextView meta = new TextView(this);
        meta.setTextColor(secondary);
        meta.setTextSize(10);
        meta.setGravity(Gravity.END);
        meta.setText(outgoing ? "Вы" : "");
        bubble.addView(meta);
        messagesColumn.addView(bubble, bubbleParams);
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
            @Override
            public void onSuccess(org.json.JSONObject response) {
                sending = false;
                setSendingBusy(false);
                composer.setText("");
                sendButton.setText("Отправить");
                loadMessages(true);
            }

            @Override
            public void onError(int statusCode, String message) {
                sending = false;
                setSendingBusy(false);
                sendButton.setText("Отправить");
                Toast.makeText(PaniGramChatActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showMessage(String message) {
        TextView empty = new TextView(this);
        empty.setText(message);
        empty.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(20), dp(30), dp(20), dp(30));
        empty.setTag("panigram_empty_placeholder");
        messagesColumn.addView(empty);
    }

    private void scrollToBottom() {
        messagesScroll.post(() -> messagesScroll.fullScroll(View.FOCUS_DOWN));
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

    private int dp(float value) {
        return AndroidUtilities.dp(value);
    }
}
