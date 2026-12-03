package com.limelight.console;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A library row on TV Home: at most {@link #CAP} cards, then an "All N" tile when there are more. */
public final class LibraryRow {
    /**
     * Which of the library's rows: one per store, the apps of no store, the host's last played, the games not added,
     * every store's games in one (grouped by type), a collection's games or the games in none (grouped by collection),
     * the installed games or the rest (grouped by installation).
     */
    public enum Kind { RECENT, STORE, OTHER, UNADDED, GAMES, COLLECTION, NO_COLLECTION, INSTALLED, NOT_INSTALLED }

    public static final int CAP = 20;
    /** The key of the one row a library of no stores has, and of the library shown ungrouped. */
    public static final String LIBRARY = "shelf:library";

    /** "shelf:recent", "shelf:store:steam", "shelf:other" ("shelf:library" when no game has a store), "shelf:unadded". */
    public final String key;
    public final Kind kind;
    /** The store's key of a STORE row, else null. */
    public final String store;
    /** The store's or collection's name of such a row, else null; the other rows' titles are strings of this app. */
    public final String storeName;
    public final List<GameCard> cards;
    /** Every card the row has before the cap; above the cap the row ends in an "All N" tile. */
    public final int total;
    /** The All games filter the "All N" tile opens. */
    public final String filter;
    /** The row's cards before the cap: a grid shows them all. */
    final List<GameCard> all;
    /** The row stops at {@link #CAP} and ends in an "All N" tile; a row shown whole does not. */
    final boolean capped;

    LibraryRow(String key, Kind kind, String store, String storeName, List<GameCard> all, String filter, boolean capped) {
        this.key = key;
        this.kind = kind;
        this.store = store;
        this.storeName = storeName;
        this.all = Collections.unmodifiableList(all);
        this.total = all.size();
        this.cards = Collections.unmodifiableList(capped && all.size() > CAP
                ? new ArrayList<>(all.subList(0, CAP)) : all);
        this.filter = filter;
        this.capped = capped;
    }

    /** True when the row ends in an "All N" tile. */
    public boolean hasMore() {
        return total > cards.size();
    }
}
