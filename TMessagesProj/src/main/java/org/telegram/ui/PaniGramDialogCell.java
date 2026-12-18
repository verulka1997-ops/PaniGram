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
import android.text.TextUtils;
import android.view.View;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.PaniGramModels;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;

/**
 * PaniGram-owned dialog row that reproduces the geometry and drawing of the
 * upstream Telegram Android 13.4.6 {@code org.telegram.ui.Cells.DialogCell}
 * (default two-line layout, no forum/folder/story states): 70dp row, 52dp avatar at 11dp,
 * 17sp name at y=14dp, 16sp preview at y=39dp, date at y=16dp, 20.666dp unread badge at
 * y=38dp, divider starting at 72dp. It uses the same shared {@link Theme} paints, so
 * light/dark themes behave exactly like upstream. It binds {@link PaniGramModels.Chat}
 * directly and never creates TLRPC objects.
 */
public final class PaniGramDialogCell extends View {
    // Constants copied from DialogCell.
    private static final int HEIGHT = 70;
    private static final int AVATAR_START = 11;
    private static final int MESSAGE_PADDING_START = 72;
    private static final float BADGE_SIZE = 20.666f;
    private static final float BADGE_TEXT_PADDING = 6.333f;
    private static final float BADGE_TEXT_MIN_WIDTH = 8f;
    private static final float BADGE_GAP = 25 - BADGE_TEXT_MIN_WIDTH;
    private static final float BADGE_MARGIN = 15.666f;

    private final AvatarDrawable avatarDrawable = new AvatarDrawable();
    private final RectF rect = new RectF();

    private String titleText = "";
    private String previewText = "";
    private String timeText = "";
    private String countText = null;
    private boolean pinned;
    private boolean muted;
    private boolean useSeparator = true;
    private boolean layoutDirty = true;

    private StaticLayout nameLayout;
    private StaticLayout messageLayout;
    private StaticLayout timeLayout;
    private StaticLayout countLayout;

    private int nameLeft, nameTop, messageLeft, messageTop, timeLeft, timeTop;
    private int countLeft, countTop, countWidth, timeWidth;
    private int muteLeft;
    private int avatarLeft, avatarTop;
    private int builtWidth = -1;

    public PaniGramDialogCell(Context context) {
        super(context);
        Theme.createDialogsResources(context);
        setBackgroundDrawable(Theme.getSelectorDrawable(false));
    }

    public void setDialog(PaniGramModels.Chat chat, String title, String preview, String time,
                          int unreadCount, boolean pinned, boolean muted, boolean useSeparator) {
        this.titleText = title == null ? "" : title;
        this.previewText = preview == null ? "" : preview;
        this.timeText = time == null ? "" : time;
        this.countText = unreadCount > 0 ? LocaleController.formatShortNumber(unreadCount, null) : null;
        this.pinned = pinned;
        this.muted = muted;
        this.useSeparator = useSeparator;
        long colorId = chat == null || chat.publicId == null ? titleText.hashCode() : chat.publicId.hashCode();
        avatarDrawable.setInfo(colorId, titleText, "");
        layoutDirty = true;
        requestLayout();
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(HEIGHT) + (useSeparator ? 1 : 0));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutDirty = true;
    }

    private void buildLayout() {
        int width = getMeasuredWidth();
        if (width <= 0) return;
        layoutDirty = false;
        builtWidth = width;

        // Same paint sizes DialogCell.buildLayout() applies in the default layout.
        TextPaint namePaint = Theme.dialogs_namePaint[0];
        TextPaint messagePaint = Theme.dialogs_messagePaint[0];
        namePaint.setTextSize(dp(17));
        messagePaint.setTextSize(dp(16));
        namePaint.setColor(namePaint.linkColor = Theme.getColor(Theme.key_chats_name));
        messagePaint.setColor(messagePaint.linkColor = Theme.getColor(Theme.key_chats_message));

        final boolean rtl = LocaleController.isRTL;

        // Date.
        TextPaint timePaint = Theme.dialogs_timePaint;
        if (!timeText.isEmpty()) {
            timeWidth = (int) Math.ceil(timePaint.measureText(timeText));
            timeLayout = new StaticLayout(timeText, timePaint, timeWidth, Layout.Alignment.ALIGN_NORMAL, 1.0f, 0.0f, false);
            timeWidth += dp(pinned ? 24 : 0);
            timeLeft = rtl ? dp(15) : width - dp(15) - timeWidth;
        } else {
            timeWidth = 0;
            timeLayout = null;
            timeLeft = 0;
        }
        timeTop = dp(16);

        // Name.
        nameLeft = rtl ? dp(22) : dp(MESSAGE_PADDING_START + 4);
        int nameWidth;
        if (!rtl) {
            nameWidth = width - nameLeft - dp(14 + 8) - timeWidth;
        } else {
            nameWidth = width - nameLeft - dp(MESSAGE_PADDING_START + 5 + 8) - timeWidth;
            nameLeft += timeWidth;
        }
        int muteReserve = muted ? dp(6) + Theme.dialogs_muteDrawable.getIntrinsicWidth() : 0;
        nameWidth -= muteReserve;
        nameWidth = Math.max(dp(12), nameWidth);
        CharSequence nameFinal = TextUtils.ellipsize(titleText.replace('\n', ' '), namePaint, nameWidth - dp(12), TextUtils.TruncateAt.END);
        nameLayout = new StaticLayout(nameFinal, namePaint, Math.max(nameWidth, 1), Layout.Alignment.ALIGN_NORMAL, 1.0f, 0.0f, false);
        nameTop = dp(14);
        if (muted) {
            double lineWidth = nameLayout.getLineCount() > 0 ? Math.ceil(nameLayout.getLineWidth(0)) : 0;
            muteLeft = rtl ? nameLeft + nameWidth - (int) lineWidth - dp(6) - Theme.dialogs_muteDrawable.getIntrinsicWidth()
                    : (int) (nameLeft + lineWidth + dp(6));
        }

        // Avatar and message block.
        avatarTop = dp(9);
        avatarLeft = rtl ? width - dp(52 + AVATAR_START) : dp(AVATAR_START);
        messageTop = dp(39);
        countTop = dp(38);
        int messageWidth = width - dp(MESSAGE_PADDING_START + 20 - (rtl ? 0 : 12));
        messageLeft = rtl ? dp(22) : dp(MESSAGE_PADDING_START + 4);

        // Unread badge.
        if (countText != null) {
            TextPaint countTextPaint = Theme.dialogs_countTextPaint2;
            countWidth = Math.max(dp(BADGE_TEXT_MIN_WIDTH), (int) Math.ceil(countTextPaint.measureText(countText)));
            countLayout = new StaticLayout(countText, countTextPaint, countWidth, Layout.Alignment.ALIGN_CENTER, 1.0f, 0.0f, false);
            int w = countWidth + dp(BADGE_GAP);
            messageWidth -= w;
            if (!rtl) {
                countLeft = width - dp(BADGE_MARGIN) - (countWidth + dp(BADGE_TEXT_PADDING * 2));
            } else {
                countLeft = dp(BADGE_MARGIN);
                messageLeft += w;
            }
        } else {
            countLayout = null;
        }
        messageWidth = Math.max(dp(12), messageWidth);
        CharSequence messageFinal = TextUtils.ellipsize(previewText.replace('\n', ' '), messagePaint, messageWidth - dp(12), TextUtils.TruncateAt.END);
        messageLayout = new StaticLayout(messageFinal, messagePaint, messageWidth, Layout.Alignment.ALIGN_NORMAL, 1.0f, 0.0f, false);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (layoutDirty || builtWidth != getMeasuredWidth()) {
            buildLayout();
        }
        if (nameLayout == null) return;

        // Avatar: 52dp circle.
        avatarDrawable.setBounds(avatarLeft, avatarTop, avatarLeft + dp(52), avatarTop + dp(52));
        avatarDrawable.draw(canvas);

        // Name.
        canvas.save();
        canvas.translate(nameLeft, nameTop);
        nameLayout.draw(canvas);
        canvas.restore();

        // Mute icon.
        if (muted) {
            Drawable mute = Theme.dialogs_muteDrawable;
            int x = muteLeft - dp(1);
            int y = dp(17.5f);
            mute.setBounds(x, y, x + mute.getIntrinsicWidth(), y + mute.getIntrinsicHeight());
            mute.draw(canvas);
        }

        // Date (+ pin icon next to it, like 13.x).
        if (timeLayout != null) {
            canvas.save();
            canvas.translate(timeLeft, timeTop);
            if (pinned) {
                canvas.translate(dp(20), 0);
                final float y = timeLayout.getHeight() / 2f - dp(17 / 2f);
                final float l = -dp(20);
                final Drawable pd = countText != null && !muted
                        ? Theme.dialogs_pinnedDrawable2Accent : Theme.dialogs_pinnedDrawable2;
                final int dy = (int) (y + (dp(17) - pd.getIntrinsicHeight()) / 2f);
                final int dx = (int) l + dp(4);
                pd.setBounds(dx, dy, dx + pd.getIntrinsicWidth(), dy + pd.getIntrinsicHeight());
                pd.draw(canvas);
            }
            timeLayout.getPaint().setColor(Theme.getColor(Theme.key_chats_date));
            timeLayout.draw(canvas);
            canvas.restore();
        }

        // Message preview.
        canvas.save();
        canvas.translate(messageLeft, messageTop);
        messageLayout.draw(canvas);
        canvas.restore();

        // Unread badge.
        if (countLayout != null) {
            Paint paint = muted ? Theme.dialogs_countGrayPaint : Theme.dialogs_countPaint;
            rect.set(countLeft, countTop, countLeft + countWidth + dp(BADGE_TEXT_PADDING * 2), countTop + dp(BADGE_SIZE));
            canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, paint);
            canvas.save();
            canvas.translate(countLeft + dp(BADGE_TEXT_PADDING), countTop + dp(4));
            countLayout.draw(canvas);
            canvas.restore();
        }

        // Divider (starts under the text column, like upstream).
        if (useSeparator) {
            int left = dp(MESSAGE_PADDING_START);
            float y = getMeasuredHeight() - 1;
            if (LocaleController.isRTL) {
                canvas.drawLine(0, y, getMeasuredWidth() - left, y, Theme.dividerPaint);
            } else {
                canvas.drawLine(left, y, getMeasuredWidth(), y, Theme.dividerPaint);
            }
        }
    }
}
