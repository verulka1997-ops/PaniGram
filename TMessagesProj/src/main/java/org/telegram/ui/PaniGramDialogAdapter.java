package org.telegram.ui;

import android.content.Context;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.text.format.DateFormat;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramSession;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Calendar;
import java.util.Locale;
import java.text.SimpleDateFormat;
import java.util.List;

/**
 * PaniGram-native dialog adapter. It deliberately binds PaniGram models
 * directly and does not construct Telegram TLRPC users or dialogs.
 */
final class PaniGramDialogAdapter extends RecyclerListView.SelectionAdapter {
    interface OnDialogClickListener {
        void onClick(PaniGramModels.Chat chat, String title);
    }

    private final Context context;
    private final ArrayList<PaniGramModels.Chat> items = new ArrayList<>();
    private final ArrayList<PaniGramModels.Chat> allItems = new ArrayList<>();
    private final OnDialogClickListener clickListener;
    private String currentQuery = "";
    // 0 = all chats, 1 = private chats, 2 = groups.
    private int selectedFolder = 0;

    PaniGramDialogAdapter(Context context, OnDialogClickListener listener) {
        this.context = context;
        this.clickListener = listener;
        setHasStableIds(true);
    }

    private static long activityTime(PaniGramModels.Chat chat) {
        if (chat == null) return Long.MIN_VALUE;
        return chat.lastMessageAt > 0L ? chat.lastMessageAt : chat.updatedAt;
    }

    void setItems(List<PaniGramModels.Chat> chats) {
        allItems.clear();
        if (chats != null) {
            for (PaniGramModels.Chat chat : chats) {
                if (chat != null) allItems.add(chat);
            }
        }
        // Keep the most recently active conversations first, regardless of
        // the order returned by the API. Public ID breaks ties deterministically.
        Collections.sort(allItems, (left, right) -> {
            int byActivity = Long.compare(activityTime(right), activityTime(left));
            if (byActivity != 0) return byActivity;
            String leftId = left.publicId == null ? "" : left.publicId;
            String rightId = right.publicId == null ? "" : right.publicId;
            return leftId.compareTo(rightId);
        });
        filter(currentQuery);
    }

    void filter(String query) {
        currentQuery = query == null ? "" : query;
        items.clear();
        String needle = currentQuery.trim().toLowerCase(java.util.Locale.ROOT);
        for (PaniGramModels.Chat chat : allItems) {
            if (chat == null) continue;
            boolean isGroup = "group".equalsIgnoreCase(chat.type);
            if (selectedFolder == 1 && isGroup) continue;
            if (selectedFolder == 2 && !isGroup) continue;
            String title = getTitle(chat);
            String preview = chat.lastMessage == null ? "" : chat.lastMessage;
            boolean matchesMember = false;
            if (chat.members != null) {
                for (PaniGramModels.Member member : chat.members) {
                    if (member == null) continue;
                    String username = member.username == null ? "" : member.username;
                    String displayName = member.displayName == null ? "" : member.displayName;
                    if (username.toLowerCase(java.util.Locale.ROOT).contains(needle)
                            || displayName.toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                        matchesMember = true;
                        break;
                    }
                }
            }
            if (needle.isEmpty() || title.toLowerCase(java.util.Locale.ROOT).contains(needle)
                    || preview.toLowerCase(java.util.Locale.ROOT).contains(needle)
                    || matchesMember) {
                items.add(chat);
            }
        }
        notifyDataSetChanged();
    }

    void setFolder(int folder) {
        if (folder < 0 || folder > 2 || selectedFolder == folder) return;
        selectedFolder = folder;
        filter(currentQuery);
    }

    PaniGramModels.Chat getItem(int position) {
        return position >= 0 && position < items.size() ? items.get(position) : null;
    }

    int findPositionByPublicId(String publicId) {
        if (publicId == null || publicId.isEmpty()) return RecyclerListView.NO_POSITION;
        for (int i = 0; i < items.size(); i++) {
            PaniGramModels.Chat chat = items.get(i);
            if (chat != null && publicId.equals(chat.publicId)) return i;
        }
        return RecyclerListView.NO_POSITION;
    }

    String getTitle(PaniGramModels.Chat chat) {
        if (chat == null) return "Чат PaniGram";
        if (chat.title != null && !chat.title.trim().isEmpty()) return chat.title;
        String ownUsername = PaniGramSession.username(context);
        if (chat.members != null) {
            for (PaniGramModels.Member member : chat.members) {
                if (member == null) continue;
                if (ownUsername == null || member.username == null
                        || !member.username.equalsIgnoreCase(ownUsername)) {
                    if (member.displayName != null && !member.displayName.trim().isEmpty()) {
                        return member.displayName;
                    }
                    if (member.username != null && !member.username.isEmpty()) {
                        return member.username;
                    }
                }
            }
        }
        return "Чат PaniGram";
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    int getTotalCount() {
        return allItems.size();
    }

    @Override
    public long getItemId(int position) {
        PaniGramModels.Chat chat = getItem(position);
        if (chat == null || chat.publicId == null || chat.publicId.isEmpty()) return position;
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < chat.publicId.length(); i++) {
            hash ^= chat.publicId.charAt(i);
            hash *= 0x100000001b3L;
        }
        return hash == -1L ? hash + 1L : hash;
    }

    @Override
    public boolean isEnabled(RecyclerListView.ViewHolder holder) {
        return holder.getAdapterPosition() != RecyclerListView.NO_POSITION;
    }

    @Override
    public RecyclerListView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        PaniGramDialogCell cell = new PaniGramDialogCell(context);
        cell.setLayoutParams(new RecyclerListView.LayoutParams(
                RecyclerListView.LayoutParams.MATCH_PARENT, RecyclerListView.LayoutParams.WRAP_CONTENT));
        return new RecyclerListView.Holder(cell);
    }

    @Override
    public void onBindViewHolder(RecyclerListView.ViewHolder holder, int position) {
        PaniGramModels.Chat chat = getItem(position);
        if (chat == null) return;
        PaniGramDialogCell row = (PaniGramDialogCell) holder.itemView;
        String title = getTitle(chat);
        String last = chat.lastMessage == null || chat.lastMessage.isEmpty()
                ? ("group".equals(chat.type) ? "Группа" : "Начните переписку")
                : chat.lastMessage;
        long timestamp = chat.lastMessageAt > 0 ? chat.lastMessageAt : chat.updatedAt;
        String time = timestamp > 0 ? LocaleController.stringForMessageListDate(timestamp) : "";
        row.setDialog(chat, title, last, time, chat.unreadCount, chat.pinned, chat.muted,
                position != getItemCount() - 1);
        row.setOnClickListener(v -> {
            if (clickListener != null) clickListener.onClick(chat, title);
        });
        row.setOnLongClickListener(v -> {
            showDialogContextMenu(chat, title);
            return true;
        });
    }

    private void showDialogContextMenu(PaniGramModels.Chat chat, String title) {
        String[] actions = {"Открыть чат", "Копировать название", "Копировать PaniGram ID"};
        new AlertDialog.Builder(context)
                .setTitle(title)
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        if (clickListener != null) clickListener.onClick(chat, title);
                        return;
                    }
                    String value = which == 1 ? title : chat.publicId;
                    if (value == null || value.isEmpty()) return;
                    ClipboardManager clipboard = (ClipboardManager)
                            context.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText(
                                which == 1 ? "Название чата" : "PaniGram ID", value));
                        Toast.makeText(context,
                                which == 1 ? "Название скопировано" : "PaniGram ID скопирован",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }
}
