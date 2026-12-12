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
 * focused row an arrow at each end says so. A sheet gives all its strips one {@link #setGrid}, so the pills of every
 * row stand in the same columns; without one, choices that do not fit in one line flow on to the next. The row grows to
 * {@link #height} for its lines.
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
    private float[] grid;
    private float above;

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
        pad = 10 * density;
        outlineWidth = density;
    }

    /** Each pill's width with its word in bold, whichever is chosen, so columns do not move with the choice. */
    float[] widths() {
        float[] widths = new float[labels.length];
        text.setFakeBoldText(true);
        for (int i = 0; i < labels.length; i++) widths[i] = naturalWidth(i);
        return widths;
    }

    /**
     * Choices to a line: the grid's columns for a two-line setting, else all of them. A flowing setting with more
     * choices than the grid has columns takes as few even lines across the grid's width as hold its widest choice.
     */
    int perLine() {
        if (columns > 0) return grid == null ? columns : Math.min(columns, grid.length);
        if (grid == null || labels.length <= grid.length) return labels.length;
        for (int lines = 1; ; lines++) {
            int line = (labels.length + lines - 1) / lines;
            if (line <= grid.length || fitsSpread(line)) return line;
        }
    }

    /** Whether lines of {@code line} choices, each pill at its own width, fit across the grid's width. */
    private boolean fitsSpread(int line) {
        for (int first = 0; first < labels.length; first += line) {
            if (spare(first, Math.min(line, labels.length - first)) < 0) return false;
        }
        return true;
    }

    /** The grid's width left beside {@code count} pills from {@code first} at their own widths and the gaps between. */
    private float spare(int first, int count) {
        float[] widths = widths();
        float spare = span() - gap * (count - 1);
        for (int i = first; i < first + count; i++) spare -= widths[i];
        return spare;
    }

    /** Whether the choices flow, so a row with more of them than the others spreads over the grid. */
    boolean flows() {
        return columns == 0;
    }

    /** The column widths shared by every row of the sheet; null lets this strip's choices flow. */
    void setGrid(float[] grid) {
        this.grid = grid;
        invalidateSelf();
    }

    /** Keeps {@code above} pixels at the top free for the row's name, which then stands over the choices. */
    void setAbove(float above) {
        this.above = above;
        invalidateSelf();
    }

    /** The room the arrows take beside the choices, both ends together. */
    float arrowsWidth() {
        return 2 * arrowRoom();
    }

    float gap() {
        return gap;
    }

    /** How tall the choices stand in lines {@code width} wide, arrows' room and the name's room above included. */
    float height(float width) {
        int lines = lineStarts(width - 2 * arrowRoom()).length;
        return above + lines * pillHeight() + (lines - 1) * gap;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float iconSize = iconSize();
        boolean rtl = getLayoutDirection() == android.view.View.LAYOUT_DIRECTION_RTL;
        float pillHeight = pillHeight();
        // The arrows' room is kept on every row, so the strips stay in one column whichever row has the focus.
        float arrowRoom = arrowRoom();
        int[] starts = lineStarts(bounds.width() - 2 * arrowRoom);
        float middle = (bounds.top + above + bounds.bottom) / 2f;
        float top = middle - (starts.length * pillHeight + (starts.length - 1) * gap) / 2;
        Paint.FontMetrics metrics = text.getFontMetrics();
        float widest = 0;
        for (int line = 0; line < starts.length; line++) {
            int end = line + 1 < starts.length ? starts[line + 1] : labels.length;
            float x = arrowRoom;
            float centre = top + line * (pillHeight + gap) + pillHeight / 2;
            for (int i = starts[line]; i < end; i++) {
                float w = pillWidth(i);
                float left = rtl ? bounds.right - x - w : bounds.left + x;
                drawChip(canvas, i, left, w, centre, pillHeight, iconSize, metrics);
                x += w + gap;
            }
            widest = Math.max(widest, x - gap);
        }
        if (focused) {
            float size = arrowSize();
            float back = rtl ? bounds.right - size : bounds.left;
            float on = rtl ? bounds.right - widest - iconGap - size : bounds.left + widest + iconGap;
            drawArrow(canvas, back, middle, size, !rtl);
            drawArrow(canvas, on, middle, size, rtl);
        }
    }

    private void drawChip(Canvas canvas, int i, float left, float w, float centre, float pillHeight, float iconSize,
                          Paint.FontMetrics metrics) {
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
        text.setFakeBoldText(i == chosen);
        float word = text.measureText(labels[i], 0, labels[i].length());
        // Icon and word centred in the pill, which may be wider than they are in a shared column.
        float iconLeft = box.centerX() - (iconSize + iconGap + word) / 2;
        int iconTop = Math.round(centre - iconSize / 2);
        icons[i].setTint(color);
        icons[i].setBounds(Math.round(iconLeft), iconTop, Math.round(iconLeft + iconSize), Math.round(iconTop + iconSize));
        icons[i].draw(canvas);
        text.setColor(color);
        float wordLeft = iconLeft + iconSize + iconGap;
        canvas.drawText(labels[i], 0, labels[i].length(), wordLeft, centre - (metrics.ascent + metrics.descent) / 2, text);
    }

    /** The first choice of each line: the grid's lines, or a flow {@code room} wide where a choice too wide has its own. */
    private int[] lineStarts(float room) {
        int[] starts = new int[labels.length];
        int lines = 0;
        float x = room;
        for (int i = 0; i < labels.length; i++) {
            float w = pillWidth(i);
            if (lines == 0 || (grid != null ? i % perLine() == 0 : x + gap + w > room)) {
                starts[lines++] = i;
                x = w;
            } else {
                x += gap + w;
            }
        }
        return java.util.Arrays.copyOf(starts, lines);
    }

    private float pillWidth(int i) {
        // Not as many choices to a line as columns: they share the grid's whole width, so the row ends where the others do.
        // More than the columns keep their own widths, each with an even share of the room left.
        if (grid != null && perLine() > grid.length) {
            int first = i - i % perLine();
            int count = Math.min(perLine(), labels.length - first);
            return widths()[i] + spare(first, count) / count;
        }
        if (grid != null && perLine() < grid.length) return evenWidth(perLine());
        if (grid != null) return grid[i % perLine()];
        text.setFakeBoldText(i == chosen);
        return naturalWidth(i);
    }

    /** The width of each of {@code line} pills that share the grid's whole width. */
    private float evenWidth(int line) {
        return (span() - gap * (line - 1)) / line;
    }

    /** The grid's whole width, its columns and the gaps between them. */
    private float span() {
        float span = gap * (grid.length - 1);
        for (float width : grid) span += width;
        return span;
    }

    private float naturalWidth(int i) {
        return pad * 2 + iconSize() + iconGap + text.measureText(labels[i], 0, labels[i].length());
    }

    private float iconSize() {
        return text.getTextSize() * 1.15f;
    }

    private float pillHeight() {
        return text.getTextSize() * 2.1f;
    }

    private float arrowRoom() {
        return arrowSize() + iconGap;
    }

    private float arrowSize() {
        return iconSize() * 0.8f;
    }

    /** A chevron {@code size} wide from {@code left}, centred on {@code middle}, pointing left when {@code back}. */
    private void drawArrow(Canvas canvas, float left, float middle, float size, boolean back) {
        int top = Math.round(middle - size / 2);
        arrow.setTint(quiet);
        arrow.setBounds(Math.round(left), top, Math.round(left + size), Math.round(top + size));
        canvas.save();
        if (back) canvas.scale(-1, 1, left + size / 2, top + size / 2);
        arrow.draw(canvas);
        canvas.restore();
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
