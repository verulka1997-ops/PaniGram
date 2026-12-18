package org.telegram.ui;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramRepository;
import org.telegram.messenger.PaniGramSession;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;

import java.util.List;

/**
 * Conversation screen hosted by Telegram's native ActionBarLayout stack.
 * It uses PaniGram models and APIs only; no Telegram account or MTProto state.
 */
public final class PaniGramChatFragment extends PaniGramBaseFragment {
    private static final String ARG_CHAT_ID = "panigram_chat_id";
    private static final String ARG_CHAT_TITLE = "panigram_chat_title";
    private static final long REFRESH_INTERVAL_MS = 5000L;

    private final Handler refreshHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshRunnable = new Runnable() {
        @Override public void run() {
            if (!isFinished && screenResumed && getParentActivity() != null
                    && !loading && !sending) {
                loadMessages(true);
            }
            if (!isFinished && screenResumed) {
                refreshHandler.postDelayed(this, REFRESH_INTERVAL_MS);
            }
        }
    };

    private String chatId;
    private String chatTitle;
    private RecyclerListView messagesList;
    private PaniGramMessageAdapter messagesAdapter;
    private TextView emptyView;
    private TextView statusView;
    private TextView downButton;
    private EditText composer;
    private ImageView sendButton;
    private ImageView attachButton;
    private static final int REQUEST_ATTACHMENT = 7412;
    private long lastServerId;
    private boolean loading;
    private boolean sending;
    private boolean screenResumed;

    public PaniGramChatFragment(String chatId, String chatTitle) {
        super(arguments(chatId, chatTitle));
    }

    private static Bundle arguments(String chatId, String chatTitle) {
        Bundle args = new Bundle();
        args.putString(ARG_CHAT_ID, chatId);
        args.putString(ARG_CHAT_TITLE, chatTitle);
        return args;
    }

    @Override
    protected View createView(android.content.Context context) {
        Bundle args = getArguments();
        chatId = args == null ? null : args.getString(ARG_CHAT_ID);
        chatTitle = args == null ? null : args.getString(ARG_CHAT_TITLE);
        if (chatId == null || !chatId.matches("[A-Za-z0-9_-]{1,80}")) {
            chatId = null;
        }
        if (chatTitle == null || chatTitle.trim().isEmpty()) chatTitle = "Чат PaniGram";

        int background = color(Theme.key_windowBackgroundWhite, 0xff111117);
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(background);

        actionBar = new ActionBar(context);
        actionBar.setBackgroundColor(color(Theme.key_actionBarDefault, background));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(chatTitle);
        actionBar.setTitleColor(color(Theme.key_actionBarDefaultTitle, Color.WHITE));
        org.telegram.ui.ActionBar.ActionBarMenuItem chatMenu =
                actionBar.createMenu().addItem(9000, "⋮");
        chatMenu.addSubItem(1, 0, "Поиск в чате");
        chatMenu.addSubItem(2, 0, "Обновить сообщения");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == 1) {
                    searchMessages();
                } else if (id == 2) {
                    loadMessages(false);
                } else if (id == -1) {
                    finishFragment();
                    if (getParentActivity() instanceof PaniGramNavigationActivity) {
                        ((PaniGramNavigationActivity) getParentActivity())
                                .setBottomNavigationVisible(true);
                    }
                }
            }
        });
        root.addView(actionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        statusView = new TextView(context);
        statusView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        statusView.setTextSize(11);
        statusView.setPadding(dp(16), dp(4), dp(16), dp(4));
        root.addView(statusView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // A failed refresh must remain recoverable without leaving the conversation.
        statusView.setOnClickListener(v -> {
            if (!loading && !sending && chatId != null) loadMessages(false);
        });

        FrameLayout messagesContainer = new FrameLayout(context);
        messagesList = new RecyclerListView(context);
        LinearLayoutManager messageLayout = new LinearLayoutManager(context);
        messageLayout.setStackFromEnd(true);
        messagesList.setLayoutManager(messageLayout);
        messagesList.setClipToPadding(false);
        messagesList.setPadding(0, dp(4), 0, dp(8));
        messagesList.setVerticalScrollBarEnabled(false);
        messagesList.setOverScrollMode(View.OVER_SCROLL_NEVER);
        messagesAdapter = new PaniGramMessageAdapter(context);
        messagesList.setAdapter(messagesAdapter);
        messagesContainer.addView(messagesList, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        emptyView = new TextView(context);
        emptyView.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.GRAY));
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(20), dp(30), dp(20), dp(30));
        emptyView.setText("Загружаем сообщения…");
        messagesContainer.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        downButton = new TextView(context);
        downButton.setText("↓");
        downButton.setTextSize(25);
        downButton.setTextColor(Color.WHITE);
        downButton.setGravity(Gravity.CENTER);
        downButton.setContentDescription("Перейти к последнему сообщению");
        downButton.setBackground(roundBackground(0,
                color(Theme.key_chat_outBubble, 0xff7655c8), dp(28)));
        downButton.setElevation(dp(5));
        downButton.setVisibility(View.GONE);
        FrameLayout.LayoutParams downParams = new FrameLayout.LayoutParams(
                dp(48), dp(48), Gravity.RIGHT | Gravity.BOTTOM);
        downParams.rightMargin = dp(16);
        downParams.bottomMargin = dp(16);
        messagesContainer.addView(downButton, downParams);
        downButton.setOnClickListener(v -> scrollToBottom());
        messagesList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                if (downButton != null) {
                    downButton.setVisibility(messagesList.canScrollVertically(1)
                            ? View.VISIBLE : View.GONE);
                }
            }
        });

        root.addView(messagesContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout composerRow = new LinearLayout(context);
        composerRow.setGravity(Gravity.CENTER_VERTICAL);
        composerRow.setPadding(dp(7), dp(5), dp(7), dp(5));
        composerRow.setClipToPadding(false);
        composerRow.setBackground(roundBackground(color(Theme.key_divider, 0x33222222),
                0xff242424, dp(30)));
        LinearLayout.LayoutParams composerRowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        composerRowParams.setMargins(dp(10), dp(4), dp(10), dp(6));

        composer = new EditText(context);
        composer.setSingleLine(false);
        composer.setMinLines(1);
        composer.setMaxLines(4);
        composer.setTextSize(16);
        composer.setTextColor(color(Theme.key_chat_messagePanelText, Color.WHITE));
        composer.setHintTextColor(color(Theme.key_chat_messagePanelHint, 0xff8e969f));
        composer.setIncludeFontPadding(false);
        composer.setHint("Сообщение");
        composer.setSelectAllOnFocus(false);
        composer.setBackgroundTintList(null);
        composer.setImeOptions(EditorInfo.IME_ACTION_SEND);
        composer.setPadding(dp(13), dp(11), dp(10), dp(11));
        // Keep an independent local draft per PaniGram chat.
        final android.content.SharedPreferences drafts = context.getSharedPreferences(
                "panigram_chat_drafts", android.content.Context.MODE_PRIVATE);
        final String draftKey = "draft_" + chatId;
        String savedDraft = drafts.getString(draftKey, "");
        if (savedDraft != null && !savedDraft.isEmpty()) composer.setText(savedDraft);
        composer.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                drafts.edit().putString(draftKey, s == null ? "" : s.toString()).apply();
                updateSendButtonState(s != null && s.toString().trim().length() > 0);
            }
            @Override public void afterTextChanged(android.text.Editable s) {}
        });
        composer.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams composerParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        composerParams.leftMargin = dp(2);

        attachButton = new ImageView(context);
        attachButton.setImageResource(R.drawable.msg_input_attach2);
        attachButton.setScaleType(ImageView.ScaleType.CENTER);
        attachButton.setColorFilter(color(Theme.key_chat_messagePanelIcons, 0xff8e8e93));
        attachButton.setContentDescription("Прикрепить файл");
        attachButton.setClickable(true);
        attachButton.setFocusable(true);
        attachButton.setOnClickListener(v -> chooseAttachment());
        LinearLayout.LayoutParams attachParams = new LinearLayout.LayoutParams(dp(42), dp(48));
        attachParams.leftMargin = dp(2);
        composerRow.addView(attachButton, attachParams);
        composerRow.addView(composer, composerParams);

        sendButton = new ImageView(context);
        sendButton.setImageResource(R.drawable.msg_send);
        sendButton.setScaleType(ImageView.ScaleType.CENTER);
        sendButton.setColorFilter(Color.WHITE);
        sendButton.setContentDescription("Отправить сообщение");
        sendButton.setBackground(roundBackground(0,
                color(Theme.key_chat_messagePanelSend, 0xff3390ec), dp(24)));
        sendButton.setClickable(true);
        sendButton.setFocusable(true);
        sendButton.setOnClickListener(v -> sendMessage());
        updateSendButtonState(composer.getText() != null
                && composer.getText().toString().trim().length() > 0);
        LinearLayout.LayoutParams sendParams = new LinearLayout.LayoutParams(dp(46), dp(46));
        sendParams.leftMargin = dp(6);
        composerRow.addView(sendButton, sendParams);
        root.addView(composerRow, composerRowParams);

        composer.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage();
                return true;
            }
            return false;
        });

        if (chatId == null) {
            statusView.setText("Некорректный идентификатор чата");
            sendButton.setEnabled(false);
            composer.setEnabled(false);
        } else {
            loadMessages(false);
        }
        return root;
    }

    @Override
    public void onResume() {
        screenResumed = true;
        super.onResume();
        refreshHandler.removeCallbacks(refreshRunnable);
        if (chatId != null) refreshHandler.postDelayed(refreshRunnable, REFRESH_INTERVAL_MS);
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

    private void loadMessages(boolean incremental) {
        if (loading || sending || chatId == null || getParentActivity() == null) return;
        loading = true;
        if (!incremental) statusView.setText("Загружаем сообщения…");
        long cursor = incremental ? lastServerId : 0L;
        PaniGramRepository.getInstance().loadMessages(getParentActivity(), chatId, cursor,
                new PaniGramRepository.Result<List<PaniGramModels.Message>>() {
            @Override public void onSuccess(List<PaniGramModels.Message> messages) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                boolean keepAtBottom = !incremental || !messagesList.canScrollVertically(1);
                int anchorPosition = -1;
                int anchorTop = 0;
                if (!keepAtBottom && messagesList.getLayoutManager() instanceof LinearLayoutManager) {
                    LinearLayoutManager layout = (LinearLayoutManager) messagesList.getLayoutManager();
                    anchorPosition = layout.findFirstVisibleItemPosition();
                    View anchor = anchorPosition == RecyclerView.NO_POSITION
                            ? null : layout.findViewByPosition(anchorPosition);
                    if (anchor != null) anchorTop = anchor.getTop();
                }
                loading = false;
                if (!incremental) {
                    messagesAdapter.replace(messages);
                    lastServerId = 0L;
                } else {
                    messagesAdapter.append(messages);
                }
                if (messages != null) {
                    for (PaniGramModels.Message message : messages) {
                        if (message.serverId > lastServerId) lastServerId = message.serverId;
                    }
                }
                int count = messagesAdapter.getItemCount();
                emptyView.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
                emptyView.setText("Пока нет сообщений. Напиши первым.");
                statusView.setText(count == 0 ? "Пока нет сообщений" : " ");
                if (keepAtBottom) {
                    scrollToBottom();
                } else if (anchorPosition >= 0) {
                    final int restorePosition = Math.min(anchorPosition, count - 1);
                    final int restoreTop = anchorTop;
                    messagesList.post(() -> {
                        if (messagesList != null
                                && messagesList.getLayoutManager() instanceof LinearLayoutManager) {
                            ((LinearLayoutManager) messagesList.getLayoutManager())
                                    .scrollToPositionWithOffset(restorePosition, restoreTop);
                        }
                    });
                }
            }

            @Override public void onError(int statusCode, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                loading = false;
                statusView.setText(statusCode == 401
                        ? "Сессия PaniGram завершилась"
                        : "Не удалось загрузить сообщения · нажми, чтобы повторить");
                if (statusCode != 401 && messagesAdapter.getItemCount() == 0) {
                    emptyView.setText("Не удалось загрузить сообщения. Нажми на строку статуса выше, чтобы повторить.");
                    emptyView.setVisibility(View.VISIBLE);
                }
                if (statusCode == 401) {
                    clearExpiredSession();
                    finishFragment();
                }
            }
        });
    }

    private void searchMessages() {
        if (getParentActivity() == null || messagesAdapter == null) return;
        EditText query = new EditText(getParentActivity());
        query.setSingleLine(true);
        query.setTextSize(16);
        query.setHint("Текст сообщения");
        query.setPadding(dp(18), dp(10), dp(18), dp(10));
        new AlertDialog.Builder(getParentActivity())
                .setTitle("Поиск в чате")
                .setView(query)
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Найти", (dialog, which) -> {
                    String value = query.getText() == null ? "" : query.getText().toString().trim();
                    if (value.isEmpty()) return;
                    int position = messagesAdapter.findFirstContaining(value);
                    if (position == RecyclerView.NO_POSITION) {
                        Toast.makeText(getParentActivity(), "Сообщение не найдено", Toast.LENGTH_SHORT).show();
                    } else {
                        messagesAdapter.highlightPosition(position);
                        messagesList.smoothScrollToPosition(position);
                        messagesList.postDelayed(() -> {
                            if (messagesAdapter != null) {
                                messagesAdapter.highlightPosition(RecyclerView.NO_POSITION);
                            }
                        }, 1800L);
                    }
                }).show();
    }

    private void chooseAttachment() {
        if (sending || loading || chatId == null || getParentActivity() == null) return;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_ATTACHMENT);
        } catch (Exception e) {
            Toast.makeText(getParentActivity(), "Не удалось открыть выбор файлов", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_ATTACHMENT || resultCode != android.app.Activity.RESULT_OK
                || data == null || data.getData() == null || getParentActivity() == null) return;
        Uri uri = data.getData();
        try {
            getParentActivity().getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
            // The picker may provide temporary read access only.
        }
        sending = true;
        if (sendButton != null) {
            sendButton.setEnabled(false);
            sendButton.setAlpha(0.55f);
        }
        if (attachButton != null) attachButton.setEnabled(false);
        statusView.setText("Загружаем вложение…");
        PaniGramRepository.getInstance().uploadAttachment(getParentActivity(), chatId, uri,
                new PaniGramRepository.Result<org.json.JSONObject>() {
            @Override public void onSuccess(org.json.JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                sending = false;
                updateSendButtonState(composer != null && composer.getText() != null
                        && composer.getText().toString().trim().length() > 0);
                if (attachButton != null) attachButton.setEnabled(true);
                statusView.setText("Файл отправлен");
                loadMessages(false);
            }
            @Override public void onError(int statusCode, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                sending = false;
                updateSendButtonState(composer != null && composer.getText() != null
                        && composer.getText().toString().trim().length() > 0);
                if (attachButton != null) attachButton.setEnabled(true);
                String detail = statusCode == 404
                        ? "Сервер PaniGram пока не поддерживает отправку файлов"
                        : (message == null ? "Не удалось загрузить файл" : message);
                statusView.setText(detail);
                Toast.makeText(getParentActivity(), detail, Toast.LENGTH_LONG).show();
                if (statusCode == 401) {
                    clearExpiredSession();
                    finishFragment();
                }
            }
        });
    }

    private void sendMessage() {
        if (sending || chatId == null || composer == null || getParentActivity() == null) return;
        String body = composer.getText().toString().trim();
        if (body.isEmpty()) return;
        sending = true;
        sendButton.setEnabled(false);
        if (attachButton != null) attachButton.setEnabled(false);
        sendButton.setAlpha(0.55f);
        PaniGramRepository.getInstance().sendMessage(getParentActivity(), chatId, body,
                new PaniGramRepository.Result<org.json.JSONObject>() {
            @Override public void onSuccess(org.json.JSONObject response) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                sending = false;
                composer.setText("");
                updateSendButtonState(false);
                if (attachButton != null) attachButton.setEnabled(true);
                loadMessages(true);
            }

            @Override public void onError(int statusCode, String message) {
                if (isFinished || getParentActivity() == null || fragmentView == null) return;
                sending = false;
                updateSendButtonState(composer != null && composer.getText() != null
                        && composer.getText().toString().trim().length() > 0);
                if (attachButton != null) attachButton.setEnabled(true);
                String detail = message == null ? "Не удалось отправить сообщение" : message;
                statusView.setText(detail);
                if (statusCode == 401) {
                    Toast.makeText(getParentActivity(), "Сессия PaniGram завершилась", Toast.LENGTH_LONG).show();
                    clearExpiredSession();
                    finishFragment();
                }
            }
        });
    }

    private void updateSendButtonState(boolean hasText) {
        if (sendButton == null || sending) return;
        sendButton.setEnabled(hasText);
        sendButton.setAlpha(hasText ? 1.0f : 0.48f);
    }

    private void clearExpiredSession() {
        if (getParentActivity() != null) {
            PaniGramSession.clear(getParentActivity().getApplicationContext());
        }
    }

    private void scrollToBottom() {
        messagesList.post(() -> {
            int count = messagesAdapter.getItemCount();
            if (count > 0) messagesList.scrollToPosition(count - 1);
        });
    }

    private GradientDrawable roundBackground(int stroke, int fill, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private int dp(float value) { return AndroidUtilities.dp(value); }
}
