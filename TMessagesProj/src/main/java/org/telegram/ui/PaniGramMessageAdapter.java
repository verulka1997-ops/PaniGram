package org.telegram.ui;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.text.format.DateFormat;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramSession;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Date;
import java.util.Calendar;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.List;
import java.util.HashSet;
import java.util.Comparator;
import java.util.Collections;

/** PaniGram message rows backed only by independent PaniGram message models. */
final class PaniGramMessageAdapter extends RecyclerListView.SelectionAdapter {
    private final Context context;
    private final ArrayList<PaniGramModels.Message> items = new ArrayList<>();
    private int highlightedPosition = RecyclerListView.NO_POSITION;

    PaniGramMessageAdapter(Context context) {
        this.context = context;
        setHasStableIds(true);
    }

    private final Comparator<PaniGramModels.Message> chronologicalOrder =
            (left, right) -> {
                int byTime = Long.compare(left.createdAt, right.createdAt);
                if (byTime != 0) return byTime;
                int byServerId = Long.compare(left.serverId, right.serverId);
                if (byServerId != 0) return byServerId;
                return messageKey(left).compareTo(messageKey(right));
            };

    void replace(List<PaniGramModels.Message> messages) {
        items.clear();
        if (messages != null) {
            HashSet<String> seen = new HashSet<>();
            for (PaniGramModels.Message message : messages) {
                if (message != null && seen.add(messageKey(message))) items.add(message);
            }
        }
        Collections.sort(items, chronologicalOrder);
        notifyDataSetChanged();
    }

    /**
     * Merge newly polled messages without duplicating records or trusting the
     * server's response order. The common case (new messages are newer) uses
     * an insertion notification so the visible scroll position is preserved.
     */
    void append(List<PaniGramModels.Message> messages) {
        if (messages == null || messages.isEmpty()) return;
        HashSet<String> seen = new HashSet<>();
        for (PaniGramModels.Message item : items) seen.add(messageKey(item));

        int oldSize = items.size();
        boolean appendAtEnd = true;
        ArrayList<PaniGramModels.Message> added = new ArrayList<>();
        for (PaniGramModels.Message message : messages) {
            if (message == null || !seen.add(messageKey(message))) continue;
            added.add(message);
            if (oldSize > 0
                    && chronologicalOrder.compare(message, items.get(oldSize - 1)) < 0) {
                appendAtEnd = false;
            }
        }
        if (added.isEmpty()) return;

        if (appendAtEnd) {
            Collections.sort(added, chronologicalOrder);
            items.addAll(added);
            notifyItemRangeInserted(oldSize, added.size());
        } else {
            items.addAll(added);
            Collections.sort(items, chronologicalOrder);
            notifyDataSetChanged();
        }
    }

    private String messageKey(PaniGramModels.Message message) {
        if (message.serverId > 0L) return "server:" + message.serverId;
        if (message.publicId != null && !message.publicId.isEmpty()) return "public:" + message.publicId;
        return "fallback:" + message.createdAt + ":" + message.senderId + ":" + message.body;
    }

    void highlightPosition(int position) {
        int previous = highlightedPosition;
        highlightedPosition = position >= 0 && position < items.size() ? position : RecyclerListView.NO_POSITION;
        if (previous != RecyclerListView.NO_POSITION) notifyItemChanged(previous);
        if (highlightedPosition != RecyclerListView.NO_POSITION) notifyItemChanged(highlightedPosition);
    }

    int findFirstContaining(String query) {
        if (query == null || query.trim().isEmpty()) return RecyclerListView.NO_POSITION;
        String needle = query.trim().toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < items.size(); i++) {
            PaniGramModels.Message message = items.get(i);
            String body = message == null || message.body == null ? "" : message.body;
            String attachment = message == null || message.attachmentName == null
                    ? "" : message.attachmentName;
            String sender = message == null || message.senderUsername == null
                    ? "" : message.senderUsername;
            if (body.toLowerCase(java.util.Locale.ROOT).contains(needle)
                    || attachment.toLowerCase(java.util.Locale.ROOT).contains(needle)
                    || sender.toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                return i;
            }
        }
        return RecyclerListView.NO_POSITION;
    }

    @Override public int getItemCount() { return items.size(); }

    @Override public long getItemId(int position) {
        PaniGramModels.Message item = items.get(position);
        if (item.serverId > 0L) return item.serverId;
        // Some older/offline records have no server ID. Use a 64-bit stable
        // hash so RecyclerView is less likely to see colliding fallback IDs.
        String key = messageKey(item);
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < key.length(); i++) {
            hash ^= key.charAt(i);
            hash *= 0x100000001b3L;
        }
        return hash == -1L ? Long.MIN_VALUE : hash;
    }

    @Override public boolean isEnabled(RecyclerListView.ViewHolder holder) { return false; }

    @Override
    public RecyclerListView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        return new RecyclerListView.Holder(new MessageRow(context));
    }

    @Override
    public void onBindViewHolder(RecyclerListView.ViewHolder holder, int position) {
        PaniGramModels.Message previous = position > 0 ? items.get(position - 1) : null;
        PaniGramModels.Message next = position + 1 < items.size() ? items.get(position + 1) : null;
        ((MessageRow) holder.itemView).bind(items.get(position), previous, next, position == highlightedPosition);
    }

    private static int dp(float value) { return AndroidUtilities.dp(value); }

    private static int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private final class MessageRow extends FrameLayout {
        private final TextView dayLabel;
        private final LinearLayout bubble;
        private final TextView sender;
        private final TextView body;
        private final TextView meta;

        MessageRow(Context context) {
            super(context);
            setClipChildren(false);
            dayLabel = new TextView(context);
            dayLabel.setTextSize(12);
            dayLabel.setIncludeFontPadding(false);
            dayLabel.setGravity(Gravity.CENTER);
            dayLabel.setTextColor(Color.WHITE);
            dayLabel.setPadding(dp(10), dp(5), dp(10), dp(5));
            dayLabel.setBackground(new GradientDrawable() {{
                setColor(0x66000000);
                setCornerRadius(dp(14));
            }});
            dayLabel.setElevation(dp(1));
            FrameLayout.LayoutParams dayParams = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            dayParams.topMargin = dp(7);
            addView(dayLabel, dayParams);

            bubble = new LinearLayout(context);
            bubble.setOrientation(LinearLayout.VERTICAL);
            bubble.setPadding(dp(12), dp(8), dp(12), dp(7));
            sender = new TextView(context);
            sender.setTextSize(12);
            sender.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            sender.setTextColor(color(Theme.key_chat_inReplyNameText, 0xFFB79BFF));
            body = new TextView(context);
            body.setTextSize(16);
            body.setIncludeFontPadding(false);
            body.setLineSpacing(dp(1), 1.0f);
            int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
            body.setMaxWidth(Math.min(dp(360), (screenWidth * 78) / 100));
            body.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
            meta = new TextView(context);
            meta.setTextSize(11);
            meta.setIncludeFontPadding(false);
            meta.setGravity(Gravity.RIGHT);
            meta.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.LTGRAY));
            bubble.addView(sender, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            bubble.addView(body, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            bubble.addView(meta, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            addView(bubble);
        }

        private boolean sameSender(PaniGramModels.Message current,
                                   PaniGramModels.Message other) {
            if (current == null || other == null || current.senderUsername == null
                    || other.senderUsername == null) return false;
            return current.senderUsername.equalsIgnoreCase(other.senderUsername)
                    && Math.abs(current.createdAt - other.createdAt) <= 300L;
        }

        private boolean sameCalendarDay(long firstSeconds, long secondSeconds) {
            if (firstSeconds <= 0L || secondSeconds <= 0L) return false;
            Calendar first = Calendar.getInstance();
            Calendar second = Calendar.getInstance();
            first.setTimeInMillis(firstSeconds * 1000L);
            second.setTimeInMillis(secondSeconds * 1000L);
            return first.get(Calendar.ERA) == second.get(Calendar.ERA)
                    && first.get(Calendar.YEAR) == second.get(Calendar.YEAR)
                    && first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR);
        }

        private String dayTitle(long timestampSeconds) {
            Calendar messageDay = Calendar.getInstance();
            messageDay.setTimeInMillis(timestampSeconds * 1000L);
            Calendar today = Calendar.getInstance();
            if (sameCalendarDay(timestampSeconds, today.getTimeInMillis() / 1000L)) {
                return "Сегодня";
            }
            Calendar yesterday = (Calendar) today.clone();
            yesterday.add(Calendar.DAY_OF_YEAR, -1);
            if (sameCalendarDay(timestampSeconds, yesterday.getTimeInMillis() / 1000L)) {
                return "Вчера";
            }
            return new SimpleDateFormat("d MMMM yyyy", Locale.getDefault())
                    .format(new Date(timestampSeconds * 1000L));
        }

        void bind(PaniGramModels.Message message, PaniGramModels.Message previous,
                  PaniGramModels.Message next, boolean highlighted) {
            String ownUsername = PaniGramSession.username(context);
            boolean outgoing = ownUsername != null
                    && ownUsername.equalsIgnoreCase(message.senderUsername);
            boolean sameAsPrevious = sameSender(message, previous);
            boolean sameAsNext = sameSender(message, next);
            boolean firstOfDay = previous == null
                    || !sameCalendarDay(message.createdAt, previous.createdAt);
            dayLabel.setVisibility(firstOfDay && message.createdAt > 0L ? VISIBLE : GONE);
            if (firstOfDay && message.createdAt > 0L) {
                dayLabel.setText(dayTitle(message.createdAt));
                dayLabel.setContentDescription("Дата: " + dayLabel.getText());
            }
            sender.setVisibility(outgoing || sameAsPrevious ? GONE : VISIBLE);
            sender.setText(message.senderName == null || message.senderName.isEmpty()
                    ? message.senderUsername : message.senderName);
            String text = message.body == null ? "" : message.body;
            if (message.attachmentName != null && !message.attachmentName.isEmpty()) {
                text = text.isEmpty() ? "Файл: " + message.attachmentName
                        : text + "\nФайл: " + message.attachmentName;
            }
            body.setText(text.isEmpty() ? "Вложение" : text);
            boolean hasDownloadLink = message.attachmentUrl != null
                    && message.attachmentUrl.startsWith("https://");
            body.setOnClickListener(hasDownloadLink ? v -> {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(message.attachmentUrl));
                    context.startActivity(intent);
                } catch (Exception e) {
                    Toast.makeText(context, "Не удалось открыть вложение", Toast.LENGTH_LONG).show();
                }
            } : null);
            body.setClickable(hasDownloadLink);
            body.setContentDescription(hasDownloadLink
                    ? "Открыть вложение " + message.attachmentName : text);
            String time = message.createdAt > 0
                    ? DateFormat.getTimeFormat(context).format(new Date(message.createdAt * 1000L))
                    : "";
            meta.setText(outgoing ? time + "  ✓" : time);
            GradientDrawable background = new GradientDrawable();
            background.setColor(color(outgoing ? Theme.key_chat_outBubble : Theme.key_chat_inBubble,
                    outgoing ? 0xFF40315B : 0xFF292833));
            float radius = dp(16);
            float smallRadius = dp(5);
            if (outgoing) {
                float topLeft = sameAsPrevious ? smallRadius : radius;
                float bottomLeft = sameAsNext ? smallRadius : radius;
                background.setCornerRadii(new float[]{topLeft, topLeft, radius, radius,
                        radius, radius, bottomLeft, bottomLeft});
            } else {
                float topRight = sameAsPrevious ? smallRadius : radius;
                float bottomRight = sameAsNext ? smallRadius : radius;
                background.setCornerRadii(new float[]{radius, radius, topRight, topRight,
                        bottomRight, bottomRight, radius, radius});
            }
            boolean plainIncoming = !outgoing && context.getSharedPreferences(
                    "panigram_ui", Context.MODE_PRIVATE)
                    .getBoolean("plain_incoming_messages", false);
            if (plainIncoming) {
                bubble.setBackgroundColor(Color.TRANSPARENT);
                bubble.setPadding(dp(4), dp(2), dp(4), dp(2));
            } else {
                bubble.setBackground(background);
                bubble.setPadding(dp(12), dp(8), dp(12), dp(7));
            }
            bubble.setElevation(highlighted ? dp(4) : 0);
            bubble.setAlpha(highlighted ? 0.78f : 1.0f);
            String accessibleSender = outgoing ? "Вы" :
                    (message.senderName == null || message.senderName.isEmpty()
                            ? message.senderUsername : message.senderName);
            bubble.setContentDescription(accessibleSender + ", " + text
                    + (time.isEmpty() ? "" : ", " + time));
            bubble.setFocusable(true);
            bubble.setOnLongClickListener(v -> {
                String selectedText = body.getText().toString();
                if (selectedText.isEmpty()) return true;
                new AlertDialog.Builder(context)
                        .setItems(new CharSequence[]{"Копировать", "Поделиться"}, (dialog, which) -> {
                            if (which == 0) {
                                ClipboardManager clipboard = (ClipboardManager)
                                        context.getSystemService(Context.CLIPBOARD_SERVICE);
                                if (clipboard != null) {
                                    clipboard.setPrimaryClip(ClipData.newPlainText(
                                            "PaniGram message", selectedText));
                                    Toast.makeText(context, "Сообщение скопировано",
                                            Toast.LENGTH_SHORT).show();
                                }
                            } else if (which == 1) {
                                Intent share = new Intent(Intent.ACTION_SEND);
                                share.setType("text/plain");
                                share.putExtra(Intent.EXTRA_TEXT, selectedText);
                                try {
                                    context.startActivity(Intent.createChooser(share,
                                            "Поделиться сообщением"));
                                } catch (Exception ignored) {
                                    Toast.makeText(context, "Не удалось открыть меню отправки",
                                            Toast.LENGTH_SHORT).show();
                                }
                            }
                        }).show();
                return true;
            });
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    outgoing ? Gravity.RIGHT : Gravity.LEFT);
            params.leftMargin = dp(outgoing ? 48 : (plainIncoming ? 8 : 6));
            params.rightMargin = dp(outgoing ? 6 : 48);
            params.topMargin = dp((firstOfDay ? 36 : 0) + (sameAsPrevious ? 1 : 4));
            params.bottomMargin = dp(sameAsNext ? 1 : 4);
            bubble.setLayoutParams(params);
        }
    }
}
