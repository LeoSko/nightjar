package com.limelight.console;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;

import com.google.android.material.button.MaterialButton;
import com.limelight.R;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** All games' filter chips, one for each source the library has, each with its count; the chosen one is selected. */
final class AllGamesChips {
    private final Context context;
    private final LinearLayout filterRow;
    private final Consumer<String> onChoose;
    private String filterSignature;

    AllGamesChips(Context context, LinearLayout filterRow, Consumer<String> onChoose) {
        this.context = context;
        this.filterRow = filterRow;
        this.onChoose = onChoose;
    }

    /** A chip's name: All, Installed, Games, the store's or collection's, Other apps, Not added or Hidden. */
    static CharSequence labelOf(Context context, LibraryFilter f) {
        if (f.storeName != null) return f.storeName;
        switch (f.key) {
            case LibraryFilter.INSTALLED:
                return context.getString(R.string.console_filter_installed);
            case LibraryFilter.NOT_INSTALLED:
                return context.getString(R.string.console_chip_not_installed);
            case LibraryFilter.GAMES:
                return context.getString(R.string.console_row_games);
            case LibraryFilter.OTHER:
                return context.getString(R.string.console_row_other);
            case LibraryFilter.UNADDED:
                return context.getString(R.string.console_chip_not_added);
            case LibraryFilter.NO_COLLECTION:
                return context.getString(R.string.console_row_no_collection);
            case LibraryFilter.HIDDEN:
                return context.getString(R.string.console_filter_hidden);
            default:
                return context.getString(R.string.console_filter_all);
        }
    }

    /**
     * The chips, made again only when the library's sources change; when only a count changes the chips keep their
     * views, and focus, and just say the new count. The chosen one is selected.
     */
    void bind(List<LibraryFilter> filters, String filter) {
        StringBuilder signature = new StringBuilder();
        for (LibraryFilter f : filters) signature.append(f.key).append(';');
        if (!signature.toString().equals(filterSignature)) {
            filterSignature = signature.toString();
            View focused = filterRow.findFocus();
            String focusedKey = focused == null ? null : (String) focused.getTag();
            filterRow.removeAllViews();
            LayoutInflater inflater = LayoutInflater.from(context);
            for (LibraryFilter f : filters) {
                MaterialButton chip = (MaterialButton) inflater.inflate(R.layout.view_filter_chip, filterRow, false);
                chip.setTag(f.key);
                String store = f.key.startsWith(LibraryFilter.STORE_FILTER)
                        ? f.key.substring(LibraryFilter.STORE_FILTER.length()) : null;
                int glyph = Stores.glyph(store);
                if (glyph != 0) chip.setIconResource(glyph);
                chip.setOnClickListener(v -> onChoose.accept(f.key));
                filterRow.addView(chip);
                if (f.key.equals(focusedKey)) chip.requestFocus();
            }
        }
        for (int i = 0; i < filterRow.getChildCount() && i < filters.size(); i++) {
            LibraryFilter f = filters.get(i);
            MaterialButton chip = (MaterialButton) filterRow.getChildAt(i);
            CharSequence label = labelOf(context, f);
            chip.setText(chipText(label, f.count));
            chip.setContentDescription(context.getResources().getQuantityString(R.plurals.console_filter_description,
                    f.count, label, f.count));
        }
        for (int i = 0; i < filterRow.getChildCount(); i++) {
            View chip = filterRow.getChildAt(i);
            chip.setSelected(filter.equals(chip.getTag()));
        }
    }

    /** The name, then the count a shade lighter. */
    private static CharSequence chipText(CharSequence label, int count) {
        SpannableStringBuilder text = new SpannableStringBuilder(label).append("  ");
        int start = text.length();
        text.append(String.format(Locale.getDefault(), "%d", count));
        text.setSpan(new CharacterStyle() {
            @Override
            public void updateDrawState(TextPaint paint) {
                paint.setAlpha(paint.getAlpha() * 7 / 10);
            }
        }, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    /** Focus on the chosen chip. */
    void focusSelected() {
        for (int i = 0; i < filterRow.getChildCount(); i++) {
            View chip = filterRow.getChildAt(i);
            if (chip.isSelected()) {
                chip.requestFocus();
                return;
            }
        }
    }
}
