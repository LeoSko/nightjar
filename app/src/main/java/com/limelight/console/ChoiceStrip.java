package com.limelight.console;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.util.LayoutDirection;

import androidx.appcompat.content.res.AppCompatResources;

import com.google.android.material.color.MaterialColors;
import com.limelight.R;

/**
 * All the choices of one View setting as a strip of pills, each an icon and its word, the chosen one filled in the
 * accent colour. Drawn in a TV row so every option shows at a glance while D-pad left and right move the choice. A
 * sheet shrinks all its strips by one {@link #setScale} until the widest fits; past that, the choices not chosen show
 * their icon only.
 */
final class ChoiceStrip extends Drawable {
    private final Drawable[] icons;
    private final CharSequence[] labels;
    private final int chosen;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final int accent;
    private final int onAccent;
    private final int quiet;
    private final int outline;
    private final float baseText;
    private final float gap;
    private final float iconGap;
    private final float pad;
    private final float outlineWidth;
    private float scale = 1f;

    ChoiceStrip(Context context, int[] icons, CharSequence[] labels, int chosen) {
        this.icons = new Drawable[icons.length];
        for (int i = 0; i < icons.length; i++) {
            this.icons[i] = AppCompatResources.getDrawable(context, icons[i]).mutate();
        }
        this.labels = labels;
        this.chosen = chosen;
        float density = context.getResources().getDisplayMetrics().density;
        baseText = context.getResources().getDimension(R.dimen.stream_menu_row_value);
        text.setTextSize(baseText);
        accent = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0);
        onAccent = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimary, 0);
        quiet = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
        outline = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0);
        gap = 8 * density;
        iconGap = 6 * density;
        pad = 12 * density;
        outlineWidth = density;
    }

    /** How wide the strip is with every word at full size, so all rows can shrink by one scale until each fits. */
    float fullWidth() {
        text.setTextSize(baseText);
        return width(baseText * 1.15f, true);
    }

    /** Draws text, icons and pills this much smaller, the same for every row of a sheet. */
    void setScale(float scale) {
        this.scale = scale;
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        text.setTextSize(baseText * scale);
        float iconSize = text.getTextSize() * 1.15f;
        boolean words = width(iconSize, true) <= bounds.width();
        boolean rtl = getLayoutDirection() == LayoutDirection.RTL;
        float height = text.getTextSize() * 2.1f;
        float top = bounds.exactCenterY() - height / 2;
        Paint.FontMetrics metrics = text.getFontMetrics();
        float baseline = bounds.exactCenterY() - (metrics.ascent + metrics.descent) / 2;
        float x = rtl ? bounds.right : bounds.left;
        for (int i = 0; i < labels.length; i++) {
            float w = chipWidth(i, iconSize, words || i == chosen);
            float left = rtl ? x - w : x;
            box.set(left, top, left + w, top + height);
            if (i == chosen) {
                pill.setStyle(Paint.Style.FILL);
                pill.setColor(accent);
            } else {
                pill.setStyle(Paint.Style.STROKE);
                pill.setStrokeWidth(outlineWidth);
                pill.setColor(outline);
            }
            canvas.drawRoundRect(box, height / 2, height / 2, pill);
            int color = i == chosen ? onAccent : quiet;
            float iconLeft = rtl ? box.right - pad * scale - iconSize : box.left + pad * scale;
            int iconTop = Math.round(bounds.exactCenterY() - iconSize / 2);
            icons[i].setTint(color);
            icons[i].setBounds(Math.round(iconLeft), iconTop, Math.round(iconLeft + iconSize), Math.round(iconTop + iconSize));
            icons[i].draw(canvas);
            if (words || i == chosen) {
                text.setColor(color);
                text.setFakeBoldText(i == chosen);
                float word = text.measureText(labels[i], 0, labels[i].length());
                float wordLeft = rtl ? iconLeft - iconGap * scale - word : iconLeft + iconSize + iconGap * scale;
                canvas.drawText(labels[i], 0, labels[i].length(), wordLeft, baseline, text);
            }
            x = rtl ? left - gap * scale : left + w + gap * scale;
        }
    }

    /** The strip's width, with every choice's word or only the chosen one's. */
    private float width(float iconSize, boolean words) {
        float total = gap * scale * (labels.length - 1);
        for (int i = 0; i < labels.length; i++) total += chipWidth(i, iconSize, words || i == chosen);
        return total;
    }

    private float chipWidth(int i, float iconSize, boolean word) {
        if (!word) return pad * scale * 2 + iconSize;
        text.setFakeBoldText(i == chosen);
        return pad * scale * 2 + iconSize + iconGap * scale + text.measureText(labels[i], 0, labels[i].length());
    }

    @Override
    public void setAlpha(int alpha) {
        text.setAlpha(alpha);
        pill.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
        text.setColorFilter(filter);
        pill.setColorFilter(filter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
