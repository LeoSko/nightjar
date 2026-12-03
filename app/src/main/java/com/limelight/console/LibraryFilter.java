package com.limelight.console;

/** One chip above the All games grid. */
public final class LibraryFilter {
    public static final String ALL = "all";
    public static final String INSTALLED = "installed";
    /** The games no PC has installed, offered beside {@link #INSTALLED}. */
    public static final String NOT_INSTALLED = "not-installed";
    public static final String OTHER = "other";
    /** Every store's games, without the apps of no store: the Games row's chip. */
    public static final String GAMES = "games";
    public static final String UNADDED = "unadded";
    static final String STORE_FILTER = "store:";
    /** One collection's games, by the name after this. */
    static final String COLLECTION_FILTER = "collection:";
    /** The games in no collection, offered beside collections. */
    public static final String NO_COLLECTION = "no-collection";
    /** The games not added of one collection, by the name after this: a kind of game to add. */
    static final String UNADDED_COLLECTION_FILTER = "unadded-collection:";
    /** The games hidden on this device, offered when there are any. */
    public static final String HIDDEN = "hidden";
    static final String HIDDEN_KEY = "hidden:";

    /** {@link #ALL}, {@link #INSTALLED}, "store:steam", "collection:VR", {@link #OTHER}, ... */
    public final String key;
    /** The store's or collection's name of such a chip, else null. */
    public final String storeName;
    public final int count;

    LibraryFilter(String key, String storeName, int count) {
        this.key = key;
        this.storeName = storeName;
        this.count = count;
    }

    /** Whether a card of {@link HomeModel#allGames} shows under a filter chip. An unknown filter shows everything added. */
    public static boolean matches(String filter, GameCard card) {
        if (HIDDEN.equals(filter)) return card.hidden();
        if (card.hidden()) return false;
        if (UNADDED.equals(filter)) return card.notAdded();
        if (card.notAdded()) return false;
        if (filter == null || ALL.equals(filter)) return true;
        if (INSTALLED.equals(filter)) return !card.notInstalled();
        if (NOT_INSTALLED.equals(filter)) return card.notInstalled();
        if (GAMES.equals(filter)) return card.store() != null;
        if (OTHER.equals(filter)) return card.store() == null;
        if (filter.startsWith(STORE_FILTER)) return filter.substring(STORE_FILTER.length()).equals(card.store());
        return true;
    }
}
