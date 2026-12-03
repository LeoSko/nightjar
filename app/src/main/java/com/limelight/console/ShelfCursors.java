package com.limelight.console;

import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Where Home's cards are: the shelves and their cards as positions (cursors), found again by stable key, and the card
 * a key up or down lands on. {@link ConsoleHomeAdapter} fills the shelves and shows them.
 */
abstract class ShelfCursors extends RecyclerView.Adapter<ShelfHolder> implements ShelfLayoutManager.RowFocus {
    /** The shelf's view: a row of cards, the phone's carousel or the handheld's hero. */
    static final int ROW = 0;
    static final int HERO_PHONE = 1;
    static final int HERO_WIDE = 2;

    /** One shelf: a heading and its cards. */
    static final class Shelf {
        final String key;
        final CharSequence title;
        List<ShelfAdapter.Item> items;
        /** How many games the row has, also past those it shows; 0 says no count. */
        int count;
        /** What the heading's chevron opens in All games; null without one. */
        String filter;
        int type = ROW;
        /** The game a hero shows large; null on a row. */
        GameCard hero;

        Shelf(String key, CharSequence title, List<ShelfAdapter.Item> items) {
            this.key = key;
            this.title = title;
            this.items = items;
        }
    }

    /** A position on Home: the shelf and the card on it. */
    static final class Cursor {
        final int row;
        final int card;

        Cursor(int row, int card) {
            this.row = row;
            this.card = card;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Cursor && ((Cursor) other).row == row && ((Cursor) other).card == card;
        }

        @Override public int hashCode() {
            return row * 31 + card;
        }

        @Override public String toString() {
            return "row " + row + " card " + card;
        }
    }

    final List<Shelf> shelves = new ArrayList<>();
    private final StableIds ids = new StableIds();
    /** The card that last had focus on each shelf. */
    final Map<String, String> remembered = new HashMap<>();
    private Function<View, View> aboveHero;

    int rowCount() {
        return shelves.size();
    }

    String rowKey(int row) {
        return shelves.get(row).key;
    }

    int cardCount(int row) {
        return shelves.get(row).items.size();
    }

    /** The item at the cursor, or null when there is none. */
    ShelfAdapter.Item itemAt(Cursor at) {
        if (at == null || at.row < 0 || at.row >= shelves.size()) return null;
        List<ShelfAdapter.Item> items = shelves.get(at.row).items;
        return at.card >= 0 && at.card < items.size() ? items.get(at.card) : null;
    }

    /** The stable id of the card at the cursor, or null. */
    String keyAt(Cursor at) {
        ShelfAdapter.Item item = itemAt(at);
        return item == null ? null : item.key;
    }

    /** The first card of the first shelf, or null when there is none. */
    Cursor firstCard() {
        return shelves.isEmpty() ? null : new Cursor(0, 0);
    }

    /**
     * Where focus starts: the game that runs now (in Continue playing, else anywhere), otherwise the first card of the
     * first shelf.
     */
    Cursor initialFocus() {
        Cursor anywhere = null;
        for (int row = 0; row < shelves.size(); row++) {
            List<ShelfAdapter.Item> items = shelves.get(row).items;
            if (shelves.get(row).type != ROW) continue;
            for (int card = 0; card < items.size(); card++) {
                GameCard game = items.get(card).game;
                if (game != null && game.badge == GameCard.Badge.RUNNING) {
                    if (shelves.get(row).key.equals("shelf:continue")) return new Cursor(row, card);
                    if (anywhere == null) anywhere = new Cursor(row, card);
                }
            }
        }
        return anywhere != null ? anywhere : firstCard();
    }

    /** A game is on several shelves: this card on this shelf, else the first place it is, or null. */
    Cursor positionOfKey(String shelf, String key) {
        for (int row = 0; row < shelves.size(); row++) {
            int card = shelves.get(row).key.equals(shelf) ? indexOf(shelves.get(row).items, key) : -1;
            if (card >= 0) return new Cursor(row, card);
        }
        return positionOfKey(key);
    }

    /** Where the card with this stable id is, or null. */
    Cursor positionOfKey(String key) {
        for (int row = 0; row < shelves.size(); row++) {
            int card = indexOf(shelves.get(row).items, key);
            if (card >= 0) return new Cursor(row, card);
        }
        return null;
    }

    private static int indexOf(List<ShelfAdapter.Item> items, String key) {
        for (int card = 0; card < items.size(); card++) {
            if (items.get(card).key.equals(key)) return card;
        }
        return -1;
    }

    /** The card at or before the cursor on its shelf, else the shelf's first, else the nearest shelf's; null with no cards. */
    Cursor nearestCard(Cursor at) {
        if (shelves.isEmpty() || at == null) return firstCard();
        int row = Math.max(0, Math.min(at.row, shelves.size() - 1));
        int count = shelves.get(row).items.size();
        return new Cursor(row, Math.max(0, Math.min(at.card, count - 1)));
    }

    /** The shelf and card that hold focus now, or null. */
    Cursor focusedCard(RecyclerView list) {
        View focused = list.getFocusedChild();
        if (focused == null) return null;
        RecyclerView.ViewHolder holder = list.getChildViewHolder(focused);
        if (!(holder instanceof ShelfHolder)) return null;
        ShelfHolder shelf = (ShelfHolder) holder;
        View card = shelf.cards.getFocusedChild();
        if (card == null) return null;
        int row = shelf.getBindingAdapterPosition();
        int at = shelf.cards.getChildAdapterPosition(card);
        return row < 0 || at < 0 ? null : new Cursor(row, at);
    }

    /** The card's view when its shelf and the card are laid out, else null. */
    View cardView(RecyclerView list, Cursor at) {
        if (at == null) return null;
        RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(at.row);
        if (!(holder instanceof ShelfHolder)) return null;
        RecyclerView.ViewHolder card = ((ShelfHolder) holder).cards.findViewHolderForAdapterPosition(at.card);
        return card == null ? null : card.itemView;
    }

    /** Brings the card in range of the layout when it is not laid out; ask again after the next layout. */
    void reveal(RecyclerView list, Cursor at) {
        if (at == null) return;
        RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(at.row);
        if (!(holder instanceof ShelfHolder)) {
            list.scrollToPosition(at.row);
            return;
        }
        ((ShelfHolder) holder).cards.scrollToPosition(at.card);
    }

    @Override
    public View cardIn(RecyclerView rows, View row, View from) {
        RecyclerView.ViewHolder holder = rows.getChildViewHolder(row);
        if (!(holder instanceof ShelfHolder)) return null;
        ShelfHolder shelf = (ShelfHolder) holder;
        // Into the hero, focus lands on its Play.
        if (shelf.hero != null) return shelf.hero.play;
        String key = remembered.get(shelf.key);
        if (key != null) {
            int at = shelf.adapter.positionOfKey(key);
            RecyclerView.ViewHolder card = at < 0 ? null : shelf.cards.findViewHolderForAdapterPosition(at);
            if (card != null) return card.itemView;
        }
        return nearestTo(shelf.cards, from);
    }

    /**
     * The handheld's hero has its controls and its panel side by side: a free search from Play finds the panel's last line
     * and never the top row, and from there Play again. Up leaves the hero for what lies above it.
     */
    @Override
    public View aboveFirst(RecyclerView rows, View row, View from) {
        if (aboveHero == null || rows.getChildAdapterPosition(row) != 0 || getItemViewType(0) != HERO_WIDE) return null;
        return aboveHero.apply(from);
    }

    void setAboveHero(Function<View, View> aboveHero) {
        this.aboveHero = aboveHero;
    }

    /** The laid-out card whose centre is the closest across to {@code from}'s. */
    static View nearestTo(RecyclerView cards, View from) {
        int[] where = new int[2];
        from.getLocationInWindow(where);
        int centre = where[0] + from.getWidth() / 2;
        View best = null;
        int distance = Integer.MAX_VALUE;
        for (int i = 0; i < cards.getChildCount(); i++) {
            View card = cards.getChildAt(i);
            if (!card.isFocusable()) continue;
            card.getLocationInWindow(where);
            int d = Math.abs(where[0] + card.getWidth() / 2 - centre);
            if (d < distance) {
                distance = d;
                best = card;
            }
        }
        return best;
    }

    @Override
    public int getItemCount() {
        return shelves.size();
    }

    @Override
    public int getItemViewType(int position) {
        return shelves.get(position).type;
    }

    @Override
    public long getItemId(int position) {
        return ids.of(shelves.get(position).key);
    }
}
