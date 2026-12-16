package org.telegram.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.PaniGramModels;
import org.telegram.messenger.PaniGramSession;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.List;

/** PaniGram message rows backed only by independent PaniGram message models. */
final class PaniGramMessageAdapter extends RecyclerListView.SelectionAdapter {
    private final Context context;
    private final ArrayList<PaniGramModels.Message> items = new ArrayList<>();

    PaniGramMessageAdapter(Context context) {
        this.context = context;
        setHasStableIds(true);
    }

    void replace(List<PaniGramModels.Message> messages) {
        items.clear();
        if (messages != null) items.addAll(messages);
        notifyDataSetChanged();
    }

    void append(List<PaniGramModels.Message> messages) {
        if (messages == null || messages.isEmpty()) return;
        int start = items.size();
        items.addAll(messages);
        notifyItemRangeInserted(start, messages.size());
    }

    @Override public int getItemCount() { return items.size(); }

    @Override public long getItemId(int position) {
        PaniGramModels.Message item = items.get(position);
        return item.serverId > 0 ? item.serverId : item.publicId.hashCode();
    }

    @Override public boolean isEnabled(RecyclerListView.ViewHolder holder) { return false; }

    @Override
    public RecyclerListView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        return new RecyclerListView.Holder(new MessageRow(context));
    }

    @Override
    public void onBindViewHolder(RecyclerListView.ViewHolder holder, int position) {
        ((MessageRow) holder.itemView).bind(items.get(position));
    }

    private static int dp(float value) { return AndroidUtilities.dp(value); }

    private static int color(int key, int fallback) {
        try { return Theme.getColor(key); } catch (Throwable ignored) { return fallback; }
    }

    private final class MessageRow extends LinearLayout {
        private final TextView sender;
        private final TextView body;
        private final TextView meta;

        MessageRow(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(dp(2), dp(3), dp(2), dp(3));
            sender = new TextView(context);
            sender.setTextSize(12);
            sender.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            sender.setTextColor(color(Theme.key_chat_inReplyNameText, 0xFFB79BFF));
            body = new TextView(context);
            body.setTextSize(15);
            body.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText, Color.WHITE));
            meta = new TextView(context);
            meta.setTextSize(10);
            meta.setGravity(Gravity.RIGHT);
            meta.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2, Color.LTGRAY));
            addView(sender, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            addView(body, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            addView(meta, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        void bind(PaniGramModels.Message message) {
            String ownUsername = PaniGramSession.username(context);
            boolean outgoing = ownUsername != null
                    && ownUsername.equalsIgnoreCase(message.senderUsername);
            sender.setVisibility(outgoing ? GONE : VISIBLE);
            sender.setText(message.senderName == null || message.senderName.isEmpty()
                    ? message.senderUsername : message.senderName);
            String text = message.body == null ? "" : message.body;
            if (message.attachmentName != null && !message.attachmentName.isEmpty()) {
                text = text.isEmpty() ? "Файл: " + message.attachmentName
                        : text + "\\nФайл: " + message.attachmentName;
            }
            body.setText(text.isEmpty() ? "Вложение" : text);
            meta.setText(outgoing ? "Вы" : "");
            GradientDrawable bubble = new GradientDrawable();
            bubble.setColor(color(outgoing ? Theme.key_chat_outBubble : Theme.key_chat_inBubble,
                    outgoing ? 0xFF40315B : 0xFF292833));
            bubble.setCornerRadius(dp(16));
            setBackground(bubble);
            LayoutParams params = (LayoutParams) getLayoutParams();
            if (params == null) params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            params.gravity = outgoing ? Gravity.RIGHT : Gravity.LEFT;
            params.leftMargin = dp(outgoing ? 48 : 4);
            params.rightMargin = dp(outgoing ? 4 : 48);
            params.bottomMargin = dp(5);
            setLayoutParams(params);
        }
    }
}
