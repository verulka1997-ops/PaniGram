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
import org.telegram.messenger.LocaleController;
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
        PaniGramMessageCell cell = new PaniGramMessageCell(context);
        cell.setLayoutParams(new RecyclerListView.LayoutParams(
                RecyclerListView.LayoutParams.MATCH_PARENT, RecyclerListView.LayoutParams.WRAP_CONTENT));
        return new RecyclerListView.Holder(cell);
    }

    @Override
    public void onBindViewHolder(RecyclerListView.ViewHolder holder, int position) {
        PaniGramModels.Message previous = position > 0 ? items.get(position - 1) : null;
        PaniGramModels.Message next = position + 1 < items.size() ? items.get(position + 1) : null;
        bindCell((PaniGramMessageCell) holder.itemView, items.get(position), previous, next,
                position == highlightedPosition);
    }

    private boolean sameSender(PaniGramModels.Message current, PaniGramModels.Message other) {
        if (current == null || other == null || current.senderUsername == null
                || other.senderUsername == null) return false;
        return current.senderUsername.equalsIgnoreCase(other.senderUsername)
                && Math.abs(current.createdAt - other.createdAt) <= 300L
                && sameCalendarDay(current.createdAt, other.createdAt);
    }

    private static boolean sameCalendarDay(long firstSeconds, long secondSeconds) {
        if (firstSeconds <= 0L || secondSeconds <= 0L) return false;
        Calendar first = Calendar.getInstance();
        Calendar second = Calendar.getInstance();
        first.setTimeInMillis(firstSeconds * 1000L);
        second.setTimeInMillis(secondSeconds * 1000L);
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR)
                && first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR);
    }

    private void bindCell(PaniGramMessageCell cell, PaniGramModels.Message message,
                          PaniGramModels.Message previous, PaniGramModels.Message next,
                          boolean highlighted) {
        String ownUsername = PaniGramSession.username(context);
        boolean outgoing = ownUsername != null && ownUsername.equalsIgnoreCase(message.senderUsername);
        boolean pinnedTop = sameSender(message, previous);
        boolean pinnedBottom = sameSender(message, next);
        boolean firstOfDay = previous == null || !sameCalendarDay(message.createdAt, previous.createdAt);
        String dateTitle = firstOfDay && message.createdAt > 0L
                ? LocaleController.formatDateChat(message.createdAt) : null;
        String text = message.body == null ? "" : message.body;
        if (message.attachmentName != null && !message.attachmentName.isEmpty()) {
            text = text.isEmpty() ? "Файл: " + message.attachmentName
                    : text + "\nФайл: " + message.attachmentName;
        }
        if (text.isEmpty()) text = "Вложение";
        String time = message.createdAt > 0
                ? LocaleController.getInstance().getFormatterDay().format(new Date(message.createdAt * 1000L))
                : "";
        String sender = message.senderName == null || message.senderName.isEmpty()
                ? message.senderUsername : message.senderName;
        cell.setMessage(text, time, outgoing, sender, dateTitle, pinnedTop, pinnedBottom, highlighted);

        final String finalText = text;
        boolean hasDownloadLink = message.attachmentUrl != null && message.attachmentUrl.startsWith("https://");
        cell.setOnClickListener(hasDownloadLink ? v -> {
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(message.attachmentUrl)));
            } catch (Exception e) {
                Toast.makeText(context, "Не удалось открыть вложение", Toast.LENGTH_LONG).show();
            }
        } : null);
        cell.setContentDescription((outgoing ? "Вы" : sender) + ", " + text + (time.isEmpty() ? "" : ", " + time));
        cell.setOnLongClickListener(v -> {
            new AlertDialog.Builder(context)
                    .setItems(new CharSequence[]{"Копировать", "Поделиться"}, (dialog, which) -> {
                        if (which == 0) {
                            ClipboardManager clipboard = (ClipboardManager)
                                    context.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (clipboard != null) {
                                clipboard.setPrimaryClip(ClipData.newPlainText("PaniGram message", finalText));
                                Toast.makeText(context, "Сообщение скопировано", Toast.LENGTH_SHORT).show();
                            }
                        } else {
                            Intent share = new Intent(Intent.ACTION_SEND);
                            share.setType("text/plain");
                            share.putExtra(Intent.EXTRA_TEXT, finalText);
                            try {
                                context.startActivity(Intent.createChooser(share, "Поделиться сообщением"));
                            } catch (Exception ignored) {
                                Toast.makeText(context, "Не удалось открыть меню отправки", Toast.LENGTH_SHORT).show();
                            }
                        }
                    }).show();
            return true;
        });
    }
}
