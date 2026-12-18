package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.ActionBar.Theme;

/**
 * PaniGram-owned text message row that follows the geometry of upstream
 * {@code ChatMessageCell} (Telegram Android 13.4.6) for plain text bubbles:
 * Telegram's own {@link MessageDrawable} bubbles (tails, grouping corners, theme
 * gradients), 16sp message text, 12sp time, check marks for outgoing messages,
 * sender name above grouped incoming messages and the date pill of
 * {@code ChatActionCell}. It binds plain strings from PaniGram models and never
 * touches TLRPC / MessageObject.
 */
public final class PaniGramMessageCell extends View {
    private final RectF pillRect = new RectF();

    private CharSequence text = "";
    private String timeString = "";
    private String senderName = null;
    private String dateTitle = null;
    private boolean outgoing;
    private boolean pinnedTop;
    private boolean pinnedBottom;
    private boolean highlighted;

    private StaticLayout textLayout;
    private StaticLayout timeLayout;
    private StaticLayout nameLayout;
    private StaticLayout dateLayout;
    private int builtWidth = -1;
    private boolean dirty = true;

    private int bubbleLeft, bubbleRight, bubbleTop, bubbleBottom;
    private int textX, textY, timeX, timeY, nameY, dateTop;
    private int totalHeight = dp(40);

    public PaniGramMessageCell(Context context) {
        super(context);
        Theme.createChatResources(context, false);
    }

    public void setMessage(CharSequence text, String time, boolean outgoing, String senderName,
                           String dateTitle, boolean pinnedTop, boolean pinnedBottom, boolean highlighted) {
        this.text = text == null || text.length() == 0 ? " " : text;
        this.timeString = time == null ? "" : time;
        this.outgoing = outgoing;
        this.senderName = senderName != null && !senderName.isEmpty() && !outgoing && !pinnedTop ? senderName : null;
        this.dateTitle = dateTitle;
        this.pinnedTop = pinnedTop;
        this.pinnedBottom = pinnedBottom;
        this.highlighted = highlighted;
        dirty = true;
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        build(width);
        setMeasuredDimension(width, totalHeight);
    }

    private void build(int width) {
        dirty = false;
        builtWidth = width;

        TextPaint textPaint = Theme.chat_msgTextPaint;
        textPaint.setTextSize(dp(SharedConfig.fontSize));
        textPaint.setColor(textPaint.linkColor = Theme.getColor(outgoing ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn));
        TextPaint timePaint = Theme.chat_timePaint;
        timePaint.setColor(Theme.getColor(outgoing ? Theme.key_chat_outTimeText : Theme.key_chat_inTimeText));

        // Date pill (ChatActionCell): rendered above the bubble.
        int topOffset = 0;
        if (dateTitle != null) {
            TextPaint actionPaint = Theme.chat_actionTextPaint;
            actionPaint.setTextSize(dp(Math.max(16, SharedConfig.fontSize) - 2));
            int w = (int) Math.ceil(actionPaint.measureText(dateTitle));
            dateLayout = new StaticLayout(dateTitle, actionPaint, Math.max(w, 1), Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
            dateTop = dp(4);
            topOffset = dateLayout.getHeight() + dp(4 + 4 + 12);
        } else {
            dateLayout = null;
        }

        // Max text width like ChatMessageCell: parent width - 80dp (- 48dp avatar column in groups).
        int maxWidth = Math.min(width - dp(80) - (senderName != null || false ? 0 : 0), dp(480));
        maxWidth = Math.max(maxWidth, dp(80));

        int timeWidth = (int) Math.ceil(timePaint.measureText(timeString));
        timeLayout = new StaticLayout(timeString, timePaint, timeWidth + dp(100), Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
        textLayout = new StaticLayout(text, textPaint, maxWidth, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
        int textWidth = 0;
        for (int i = 0; i < textLayout.getLineCount(); i++) {
            textWidth = Math.max(textWidth, (int) Math.ceil(textLayout.getLineWidth(i)));
        }
        int lastLineWidth = textLayout.getLineCount() > 0 ? (int) Math.ceil(textLayout.getLineWidth(textLayout.getLineCount() - 1)) : 0;
        int checksExtra = outgoing ? dp(20) : 0;
        int timeMore = timeWidth + dp(6) + checksExtra;

        int namesOffset = 0;
        int nameWidth = 0;
        if (senderName != null) {
            TextPaint namePaint = Theme.chat_namePaint;
            namePaint.setTextSize(dp(15));
            namePaint.setColor(Theme.getColor(Theme.key_chat_inReplyNameText));
            CharSequence ellipsized = android.text.TextUtils.ellipsize(senderName, namePaint, maxWidth, android.text.TextUtils.TruncateAt.END);
            nameLayout = new StaticLayout(ellipsized, namePaint, maxWidth, Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
            nameWidth = (int) Math.ceil(nameLayout.getLineWidth(0));
            namesOffset = dp(19);
        } else {
            nameLayout = null;
        }

        // backgroundWidth rules from ChatMessageCell (text messages).
        int backgroundWidth = Math.max(textWidth, nameWidth + dp(8));
        if (lastLineWidth + timeMore > backgroundWidth) {
            backgroundWidth = Math.max(backgroundWidth, lastLineWidth + timeMore);
        }
        backgroundWidth = Math.max(backgroundWidth, timeWidth + checksExtra + dp(6)) + dp(31);

        totalHeight = textLayout.getHeight() + dp(19.5f) + namesOffset;
        int bubbleHeightWithTime = totalHeight;
        // If the last line plus time does not fit, Telegram adds a time row.
        if (lastLineWidth + timeMore > maxWidth && backgroundWidth - dp(31) < lastLineWidth + timeMore) {
            totalHeight += dp(0);
        }
        totalHeight += topOffset;

        bubbleTop = topOffset;
        bubbleBottom = topOffset + bubbleHeightWithTime;
        if (outgoing) {
            bubbleLeft = width - backgroundWidth;
            bubbleRight = width - dp(3);
        } else {
            bubbleLeft = dp(3);
            bubbleRight = dp(3) + backgroundWidth - dp(3);
        }
        textX = bubbleLeft + (outgoing ? dp(11) : dp(!pinnedBottom ? 17 : 11));
        textY = topOffset + dp(10) + namesOffset;
        nameY = topOffset + dp(10);
        if (outgoing) {
            timeX = width - timeWidth - dp(38.5f);
        } else {
            timeX = bubbleLeft + backgroundWidth - dp(9) - timeWidth - (dp(3) - dp(3));
        }
        timeY = topOffset + bubbleHeightWithTime - dp(pinnedBottom || pinnedTop ? 7.5f : 6.5f) - timeLayout.getHeight();
        // Bottom spacing between bubbles (ChatListItem decoration in upstream is 0; cells self-pad).
        totalHeight += pinnedBottom ? dp(1) : dp(2);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        dirty = true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int width = getMeasuredWidth();
        if (dirty || builtWidth != width) {
            build(width);
        }

        // Date pill.
        if (dateLayout != null) {
            Paint bg = Theme.chat_actionBackgroundPaint;
            bg.setColor(Theme.getColor(Theme.key_chat_serviceBackground));
            Theme.chat_actionTextPaint.setColor(Theme.getColor(Theme.key_chat_serviceText));
            int tw = (int) Math.ceil(dateLayout.getLineWidth(0));
            float left = (width - tw) / 2f - dp(12);
            float right = left + tw + dp(24);
            pillRect.set(left, dateTop, right, dateTop + dateLayout.getHeight() + dp(8));
            canvas.drawRoundRect(pillRect, pillRect.height() / 2f, pillRect.height() / 2f, bg);
            canvas.save();
            canvas.translate(left + dp(12), dateTop + dp(4));
            dateLayout.draw(canvas);
            canvas.restore();
        }

        // Bubble (Telegram's own MessageDrawable: tail, grouped corners, gradient/theme colours).
        MessageDrawable drawable = outgoing ? Theme.chat_msgOutDrawable : Theme.chat_msgInDrawable;
        int parentHeight = getParent() instanceof View ? ((View) getParent()).getMeasuredHeight() : getMeasuredHeight();
        drawable.setTop(getTop(), width, parentHeight, pinnedTop, pinnedBottom);
        drawable.setBounds(bubbleLeft, bubbleTop, bubbleRight, bubbleBottom);
        drawable.draw(canvas);

        // Sender name.
        if (nameLayout != null) {
            canvas.save();
            canvas.translate(textX, nameY);
            nameLayout.draw(canvas);
            canvas.restore();
        }

        // Text.
        canvas.save();
        canvas.translate(textX, textY);
        textLayout.draw(canvas);
        canvas.restore();

        // Time.
        canvas.save();
        canvas.translate(timeX, timeY);
        timeLayout.draw(canvas);
        canvas.restore();

        // Delivery check (server accepted the message).
        if (outgoing) {
            Drawable check = Theme.chat_msgOutCheckDrawable;
            int cx = width - dp(8) - check.getIntrinsicWidth() - dp(4);
            int cy = timeY + (timeLayout.getHeight() - check.getIntrinsicHeight()) / 2 + dp(1);
            check.setBounds(cx, cy, cx + check.getIntrinsicWidth(), cy + check.getIntrinsicHeight());
            check.draw(canvas);
        }

        if (highlighted) {
            Paint p = Theme.chat_actionBackgroundPaint;
            int old = p.getColor();
            p.setColor(Theme.getColor(Theme.key_chat_selectedBackground));
            canvas.drawRect(0, bubbleTop - dp(2), width, bubbleBottom + dp(2), p);
            p.setColor(old);
        }
    }
}
