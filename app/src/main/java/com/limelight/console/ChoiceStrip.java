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

import androidx.appcompat.content.res.AppCompatResources;

import com.google.android.material.color.MaterialColors;
import com.limelight.R;

/**
 * All the choices of one View setting as a strip of pills, each an icon and its word, the chosen one filled in the
 * accent colour. Drawn in a TV row so every option shows at a glance while D-pad left and right move the choice; on the
 * focused row an arrow at each end says so. Choices that do not fit in one line go on to the next, every word shown,
 * and the row grows to {@link #height} for them.
 */
final class ChoiceStrip extends Drawable {
    private final Drawable[] icons;
    private final Drawable arrow;
    private final boolean focused;
    private final CharSequence[] labels;
    private final int chosen;
    private final int columns;
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final int accent;
    private final int onAccent;
    private final int quiet;
    private final int outline;
    private final float gap;
    private final float iconGap;
    private final float pad;
    private final float outlineWidth;

    /**
     * {@code textSize} in pixels; {@code focused} draws the arrows; {@code columns} above 0 starts a new line after that
     * many choices, as a grid, while 0 lets them flow.
     */
    ChoiceStrip(Context context, int[] icons, CharSequence[] labels, int chosen, float textSize, boolean focused,
                int columns) {
        this.columns = columns;
        this.icons = new Drawable[icons.length];
        for (int i = 0; i < icons.length; i++) {
            this.icons[i] = AppCompatResources.getDrawable(context, icons[i]).mutate();
        }
        this.labels = labels;
        this.chosen = chosen;
        this.focused = focused;
        arrow = AppCompatResources.getDrawable(context, R.drawable.settings_chevron).mutate();
        float density = context.getResources().getDisplayMetrics().density;
        text.setTextSize(textSize);
        accent = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0);
        onAccent = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnPrimary, 0);
        quiet = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0);
        outline = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOutlineVariant, 0);
        gap = 8 * density;
        iconGap = 6 * density;
        pad = 12 * density;
        outlineWidth = density;
    }

    /** How tall the choices stand when they flow in lines {@code width} wide, arrows' room included. */
    float height(float width) {
        int lines = lineStarts(width - 2 * arrowRoom()).length;
        return lines * pillHeight() + (lines - 1) * gap;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float iconSize = iconSize();
        boolean rtl = getLayoutDirection() == android.view.View.LAYOUT_DIRECTION_RTL;
        float pillHeight = pillHeight();
        // The arrows' room is kept on every row, so the strips stay in one column whichever row has the focus.
        float arrowRoom = arrowRoom();
        float room = bounds.width() - 2 * arrowRoom;
        int grid = gridColumns(room);
        int[] starts = lineStarts(room);
        float top = bounds.exactCenterY() - (starts.length * pillHeight + (starts.length - 1) * gap) / 2;
        if (focused) {
            drawArrow(canvas, bounds.left, iconSize, true);
            drawArrow(canvas, bounds.right - iconSize, iconSize, false);
        }
        Paint.FontMetrics metrics = text.getFontMetrics();
        for (int line = 0; line < starts.length; line++) {
            int end = line + 1 < starts.length ? starts[line + 1] : labels.length;
            float x = rtl ? bounds.right - arrowRoom : bounds.left + arrowRoom;
            float centre = top + line * (pillHeight + gap) + pillHeight / 2;
            for (int i = starts[line]; i < end; i++) {
                // A grid's pills take their column's width, so the columns line up.
                float w = grid > 0 ? columnWidth(i % grid) : chipWidth(i);
                float left = rtl ? x - w : x;
                drawChip(canvas, i, left, w, centre, pillHeight, iconSize, rtl, metrics);
                x = rtl ? left - gap : left + w + gap;
            }
        }
    }

    private void drawChip(Canvas canvas, int i, float left, float w, float centre, float pillHeight, float iconSize,
                          boolean rtl, Paint.FontMetrics metrics) {
        box.set(left, centre - pillHeight / 2, left + w, centre + pillHeight / 2);
        if (i == chosen) {
            pill.setStyle(Paint.Style.FILL);
            pill.setColor(accent);
        } else {
            pill.setStyle(Paint.Style.STROKE);
            pill.setStrokeWidth(outlineWidth);
            pill.setColor(outline);
        }
        canvas.drawRoundRect(box, pillHeight / 2, pillHeight / 2, pill);
        int color = i == chosen ? onAccent : quiet;
        float iconLeft = rtl ? box.right - pad - iconSize : box.left + pad;
        int iconTop = Math.round(centre - iconSize / 2);
        icons[i].setTint(color);
        icons[i].setBounds(Math.round(iconLeft), iconTop, Math.round(iconLeft + iconSize), Math.round(iconTop + iconSize));
        icons[i].draw(canvas);
        text.setColor(color);
        text.setFakeBoldText(i == chosen);
        float word = text.measureText(labels[i], 0, labels[i].length());
        float wordLeft = rtl ? iconLeft - iconGap - word : iconLeft + iconSize + iconGap;
        canvas.drawText(labels[i], 0, labels[i].length(), wordLeft, centre - (metrics.ascent + metrics.descent) / 2, text);
    }

    /** The first choice of each line when the choices flow in lines {@code room} wide; a choice wider than that has its own. */
    private int[] lineStarts(float room) {
        int grid = gridColumns(room);
        int[] starts = new int[labels.length];
        int lines = 0;
        float x = room;
        for (int i = 0; i < labels.length; i++) {
            float w = grid > 0 ? columnWidth(i % grid) : chipWidth(i);
            if (lines == 0 || (grid > 0 ? i % grid == 0 : x + gap + w > room)) {
                starts[lines++] = i;
                x = w;
            } else {
                x += gap + w;
            }
        }
        return java.util.Arrays.copyOf(starts, lines);
    }

    /** The grid's columns when they fit in {@code room}, else 0: the choices flow instead. */
    private int gridColumns(float room) {
        if (columns <= 0) return 0;
        float total = gap * (columns - 1);
        for (int column = 0; column < columns; column++) total += columnWidth(column);
        return total <= room ? columns : 0;
    }

    private float columnWidth(int column) {
        float widest = 0;
        for (int i = column; i < labels.length; i += columns) widest = Math.max(widest, chipWidth(i));
        return widest;
    }

    private float iconSize() {
        return text.getTextSize() * 1.15f;
    }

    private float pillHeight() {
        return text.getTextSize() * 2.1f;
    }

    private float arrowRoom() {
        return iconSize() + iconGap;
    }

    /** A chevron {@code size} wide from {@code left}, pointing left when {@code back}, else right. */
    private void drawArrow(Canvas canvas, float left, float size, boolean back) {
        int top = Math.round(getBounds().exactCenterY() - size / 2);
        arrow.setTint(quiet);
        arrow.setBounds(Math.round(left), top, Math.round(left + size), Math.round(top + size));
        canvas.save();
        if (back) canvas.scale(-1, 1, left + size / 2, top + size / 2);
        arrow.draw(canvas);
        canvas.restore();
    }

    private float chipWidth(int i) {
        text.setFakeBoldText(i == chosen);
        return pad * 2 + iconSize() + iconGap + text.measureText(labels[i], 0, labels[i].length());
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
