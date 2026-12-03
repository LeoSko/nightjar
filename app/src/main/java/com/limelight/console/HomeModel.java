package com.limelight.console;

import com.limelight.nativeapi.ConsoleSnapshot;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What Home shows, as plain values: the games to continue, the library across hosts and the hosts. The
 * screen only maps these to views, so the choices (what is a title, what a host says about itself) are
 * tested here.
 */
public final class HomeModel {
    /** The starred games, newest star first: the first row of Home. */
    public final List<GameCard> favourites;
    public final List<GameCard> continuePlaying;
    /** The installed games across hosts, by name: the phone's grid. */
    public final List<GameCard> library;
    public final List<HostCard> hosts;
    /** TV Home's library rows, between Favourites and the PCs: Recently played, one per store, Other apps, not added. */
    public final List<LibraryRow> rows;
    /** Every game the All games screen can show, by name; {@link LibraryFilter#matches} picks a chip's. */
    public final List<GameCard> allGames;
    /** The chips above All games, for what the library has: All, Installed, the stores, Other apps, Not added. */
    public final List<LibraryFilter> filters;
    /** The cards of each collection's chip and of the games in none, by the chip's key. */
    private final Map<String, List<GameCard>> grouped;
    /**
     * The one PC whose games this model has, or null when it has every PC's. A PC the snapshot no longer has
     * falls back to every PC's, so a removed PC never leaves Home empty by accident.
     */
    public final String hostFilter;

    private HomeModel(List<GameCard> favourites, List<GameCard> continuePlaying, List<GameCard> library,
                      List<HostCard> hosts, List<LibraryRow> rows, List<GameCard> allGames, List<LibraryFilter> filters,
                      Map<String, List<GameCard>> grouped, String hostFilter) {
        this.grouped = grouped;
        this.favourites = Collections.unmodifiableList(favourites);
        this.continuePlaying = Collections.unmodifiableList(continuePlaying);
        this.library = Collections.unmodifiableList(library);
        this.hosts = Collections.unmodifiableList(hosts);
        this.rows = Collections.unmodifiableList(rows);
        this.allGames = Collections.unmodifiableList(allGames);
        this.filters = Collections.unmodifiableList(filters);
        this.hostFilter = hostFilter;
    }

    public static HomeModel empty() {
        return new HomeModel(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new HashMap<>(), null);
    }

    /** The UUIDs of the hosts that do not let this device start games (no Launch permission). */
    public static Set<String> launchDenied(List<ComputerDetails> hosts) {
        Set<String> denied = new HashSet<>();
        for (ComputerDetails host : hosts) {
            if (!host.hasPermission(ComputerDetails.PERMISSION_LAUNCH)) denied.add(host.uuid);
        }
        return denied;
    }

    /**
     * The library's rows under {@link HomeView.Group}: by store as {@link #rows} has them; by type, the store rows
     * merged: every store's games in one row and the apps of no store (launchers, the desktop) in their own, each with
     * the games not installed after the installed ones as in the store rows, so each row is exactly its chip; or the
     * whole library as one row, the installed games by name as the phone's grid lists them. A library with no stores
     * at all cannot tell games from apps and keeps its one plain row by type too. A title is a game when its host says
     * which store it is from: hosts send nothing else that tells games from apps. By collection, a row per collection
     * by name, a game in several in each, then the games in none; by store while no game is in one.
     */
    public List<LibraryRow> rows(HomeView.Group group) {
        if (group == HomeView.Group.STORE) return rows;
        if (group == HomeView.Group.COLLECTION) return collectionRows();
        if (group == HomeView.Group.INSTALLATION) return installationRows();
        if (group == HomeView.Group.NONE) {
            if (library.isEmpty()) return Collections.emptyList();
            return Collections.singletonList(new LibraryRow(LibraryRow.LIBRARY, LibraryRow.Kind.OTHER, null, null, library, LibraryFilter.INSTALLED, true));
        }
        List<GameCard> games = new ArrayList<>();
        List<GameCard> apps = new ArrayList<>();
        for (GameCard card : allGames) {
            if (card.notAdded() || card.hidden()) continue;
            (card.store() == null ? apps : games).add(card);
        }
        List<LibraryRow> parts = new ArrayList<>();
        if (games.isEmpty()) {
            if (!apps.isEmpty()) parts.add(new LibraryRow(LibraryRow.LIBRARY, LibraryRow.Kind.OTHER, null, null, HomeRows.installedFirst(apps), LibraryFilter.ALL, true));
            return parts;
        }
        parts.add(new LibraryRow("shelf:games", LibraryRow.Kind.GAMES, null, null, HomeRows.installedFirst(games), LibraryFilter.GAMES, true));
        if (!apps.isEmpty()) {
            parts.add(new LibraryRow("shelf:other", LibraryRow.Kind.OTHER, null, null, HomeRows.installedFirst(apps), LibraryFilter.OTHER, true));
        }
        return parts;
    }

    private List<LibraryRow> collectionRows() {
        List<GameCard> cards = shownGames(allGames);
        List<CollectionGroups.Group> groups = CollectionGroups.of(namesOf(cards));
        if (groups.isEmpty()) return rows;
        List<LibraryRow> parts = new ArrayList<>();
        for (CollectionGroups.Group group : groups) {
            boolean none = group.name == null;
            String key = none ? "shelf:no-collection" : "shelf:collection:" + group.name.toLowerCase(java.util.Locale.ROOT);
            List<GameCard> part = new ArrayList<>();
            // A game in several shows in each: every row needs a key of its own for it.
            for (int at : group.games) part.add(cards.get(at).keyed(key + ":" + cards.get(at).key));
            parts.add(new LibraryRow(key, none ? LibraryRow.Kind.NO_COLLECTION : LibraryRow.Kind.COLLECTION, null, group.name,
                    HomeRows.installedFirst(part), none ? LibraryFilter.NO_COLLECTION : LibraryFilter.COLLECTION_FILTER + group.name, true));
        }
        return parts;
    }

    /** The installed games, then the rest, each in the model's order; by store while the library is one or the other. */
    private List<LibraryRow> installationRows() {
        if (!hasInstallationSplit()) return rows;
        List<GameCard> installed = new ArrayList<>();
        List<GameCard> not = new ArrayList<>();
        for (GameCard card : shownGames(allGames)) (card.notInstalled() ? not : installed).add(card);
        List<LibraryRow> parts = new ArrayList<>();
        parts.add(new LibraryRow("shelf:installed", LibraryRow.Kind.INSTALLED, null, null, installed, LibraryFilter.INSTALLED, true));
        parts.add(new LibraryRow("shelf:not-installed", LibraryRow.Kind.NOT_INSTALLED, null, null, not, LibraryFilter.NOT_INSTALLED, true));
        return parts;
    }

    /** Whether Home can sort by play time: some PC says how long a game it shows was played. */
    public boolean hasPlaytime() {
        for (GameCard card : shownGames(allGames)) {
            if (card.playtimeMinutes() != null) return true;
        }
        return false;
    }

    /** Whether Home can group by installation: the games it shows are some installed and some not. */
    public boolean hasInstallationSplit() {
        boolean installed = false;
        boolean not = false;
        for (GameCard card : shownGames(allGames)) {
            if (card.notInstalled()) not = true;
            else installed = true;
        }
        return installed && not;
    }

    /**
     * This model with its games in {@code view}'s order, through the rule desktop Nightjar sorts with too: the phone's
     * grid, All games, each collection's chip, and each row but Recently played, whose games stay newest first. Within
     * a row the installed games still come first. By title A to Z, the order the model already has, it is this model.
     */
    public HomeModel sorted(HomeView view) {
        // Play time chosen while no PC sends any sorts by title, as Collection chosen without collections shows stores.
        if (view.sort == HomeView.Sort.PLAYTIME && !hasPlaytime()) view = view.with(HomeView.Sort.TITLE);
        if (view.byTitle()) return this;
        List<LibraryRow> sortedRows = new ArrayList<>(rows.size());
        for (LibraryRow row : rows) {
            sortedRows.add(row.kind == LibraryRow.Kind.RECENT ? row : new LibraryRow(row.key, row.kind, row.store, row.storeName,
                    HomeRows.installedFirst(order(row.all, view)), row.filter, row.capped));
        }
        Map<String, List<GameCard>> sortedGroups = new HashMap<>();
        for (Map.Entry<String, List<GameCard>> part : grouped.entrySet()) {
            sortedGroups.put(part.getKey(), order(part.getValue(), view));
        }
        return new HomeModel(favourites, continuePlaying, order(library, view), hosts, sortedRows, order(allGames, view),
                filters, sortedGroups, hostFilter);
    }

    /** {@code cards} in {@code view}'s order; as they are when the shared code cannot answer. */
    private static List<GameCard> order(List<GameCard> cards, HomeView view) {
        List<LibraryOrder.Facts> facts = new ArrayList<>(cards.size());
        for (GameCard card : cards) facts.add(new LibraryOrder.Facts(card.title, card.lastPlayed, card.playtimeMinutes()));
        int[] places = LibraryOrder.of(facts, view.sort, view.order);
        if (places == null) return cards;
        List<GameCard> sorted = new ArrayList<>(cards.size());
        for (int at : places) sorted.add(cards.get(at));
        return sorted;
    }

    /** Whether Home can group by collection: its PCs name any for the games it shows. */
    public boolean hasCollections() {
        for (GameCard card : shownGames(allGames)) {
            if (!card.collections().isEmpty()) return true;
        }
        return false;
    }

    /**
     * The copies hiding a card takes: every PC's copy of its title, from whichever row the card is in. A hidden copy's
     * are the hidden ones, to show again.
     */
    public List<ConsoleSnapshot.Source> copiesOf(GameCard card) {
        if (card.source != null) {
            for (GameCard game : allGames) {
                if (game.copies.contains(card.source)) return game.copies;
            }
        }
        return card.copies;
    }

    private static List<GameCard> shownGames(List<GameCard> allGames) {
        return gamesAdded(allGames, true);
    }

    /** The cards of {@link #allGames} not hidden: the added ones, or the ones not added. */
    private static List<GameCard> gamesAdded(List<GameCard> allGames, boolean added) {
        List<GameCard> games = new ArrayList<>();
        for (GameCard card : allGames) {
            if (card.notAdded() != added && !card.hidden()) games.add(card);
        }
        return games;
    }

    private static List<List<String>> namesOf(List<GameCard> cards) {
        List<List<String>> names = new ArrayList<>(cards.size());
        for (GameCard card : cards) names.add(card.collections());
        return names;
    }

    /** The cards of {@link #allGames} under a filter chip. A collection's are its group's, as the shared code groups them. */
    List<GameCard> cardsUnder(String filter) {
        if (filter != null && (LibraryFilter.NO_COLLECTION.equals(filter) || filter.startsWith(LibraryFilter.COLLECTION_FILTER)
                || filter.startsWith(LibraryFilter.UNADDED_COLLECTION_FILTER))) {
            List<GameCard> cards = grouped.get(filter);
            return cards == null ? Collections.emptyList() : cards;
        }
        List<GameCard> cards = new ArrayList<>();
        for (GameCard card : allGames) {
            if (LibraryFilter.matches(filter, card)) cards.add(card);
        }
        return cards;
    }

    /** Every game of a row, not only those before its "All N" tile: a grid shows each row whole. */
    public List<GameCard> whole(LibraryRow row) {
        return row.all;
    }

    /** The row with this key, or null. */
    public LibraryRow row(String key) {
        for (LibraryRow row : rows) {
            if (row.key.equals(key)) return row;
        }
        return null;
    }

    public boolean isEmpty() {
        return favourites.isEmpty() && continuePlaying.isEmpty() && library.isEmpty() && hosts.isEmpty()
                && rows.isEmpty();
    }

    /** {@code onlineHosts} are the UUIDs of the hosts that answer now. */
    public static HomeModel of(ConsoleSnapshot snapshot, Set<String> onlineHosts) {
        return of(snapshot, onlineHosts, Collections.emptySet());
    }

    /**
     * {@code onlineHosts} are the UUIDs of the hosts that answer now, {@code launchDenied} those where this device
     * may not start games ({@link #launchDenied}): a game they have not added is added on the PC, not from here.
     */
    public static HomeModel of(ConsoleSnapshot snapshot, Set<String> onlineHosts, Set<String> launchDenied) {
        return of(snapshot, onlineHosts, launchDenied, null);
    }

    /**
     * The same with {@code hostFilter}: the one PC whose games Home shows, or null for every PC's. A PC the
     * snapshot does not have shows every PC's ({@link #hostFilter} is null then).
     */
    public static HomeModel of(ConsoleSnapshot snapshot, Set<String> onlineHosts, Set<String> launchDenied,
                               String hostFilter) {
        String only = hostFilter == null || hostFilter.isEmpty() || snapshot.host(hostFilter) == null
                ? null : hostFilter;
        Set<String> starred = new HashSet<>();
        List<GameCard> favourites = new ArrayList<>();
        for (ConsoleSnapshot.Starred entry : snapshot.favourites) {
            if (only != null && !only.equals(entry.hostUuid)) {
                continue;
            }
            starred.add(entry.hostUuid + ":" + entry.appId);
            // A title the host lists as not installed cannot be started from here, as in the library.
            if (entry.source != null && (Boolean.FALSE.equals(entry.source.installed) || entry.source.hidden)) {
                continue;
            }
            String id = entry.source != null && !entry.source.stableId().isEmpty() ? entry.source.stableId()
                    : String.valueOf(entry.appId);
            favourites.add(new GameCard("favourite:" + entry.hostUuid + ":" + id, entry.title,
                    entry.hostUuid, entry.hostName, entry.appId,
                    entry.source == null ? GameCard.Badge.NONE : HomeRows.badgeOf(snapshot, entry.source), entry.source, 1, true));
        }
        List<GameCard> continuePlaying = new ArrayList<>();
        for (ConsoleSnapshot.Continue entry : snapshot.continuePlaying) {
            if (only != null && !only.equals(entry.hostUuid)) {
                continue;
            }
            // A running game stays: hiding it must not lose the way back to it.
            if (entry.kind == ConsoleSnapshot.ContinueKind.RECENT && entry.source != null && entry.source.hidden) {
                continue;
            }
            GameCard.Badge badge = entry.kind == ConsoleSnapshot.ContinueKind.RUNNING ? GameCard.Badge.RUNNING
                    : entry.kind == ConsoleSnapshot.ContinueKind.SUSPENDED ? GameCard.Badge.SUSPENDED : GameCard.Badge.NONE;
            continuePlaying.add(new GameCard("continue:" + entry.hostUuid + ":" + entry.appId, entry.title,
                    entry.hostUuid, entry.hostName, entry.appId, badge, entry.source, 1,
                    starred.contains(entry.hostUuid + ":" + entry.appId)));
        }
        List<GameCard> library = new ArrayList<>();
        for (ConsoleSnapshot.Title title : snapshot.titles) {
            ConsoleSnapshot.Source best = null;
            int hosts = 0;
            List<String> listing = new ArrayList<>();
            List<ConsoleSnapshot.Source> copies = new ArrayList<>();
            for (ConsoleSnapshot.Source source : title.sources) {
                if (only != null && !only.equals(source.hostUuid)) {
                    continue;
                }
                // A library entry that is not added cannot be started from here.
                if (!source.added || source.hidden) {
                    continue;
                }
                // The card's play time is the longest its copies report, as in All games.
                copies.add(source);
                // A copy that is not installed cannot start it: its installed copy does.
                if (Boolean.FALSE.equals(source.installed)) {
                    continue;
                }
                if (best == null) {
                    best = source;
                }
                hosts++;
                listing.add(source.hostUuid);
            }
            if (best == null) {
                continue;
            }
            boolean isStarred = false;
            for (ConsoleSnapshot.Source copy : copies) {
                if (starred.contains(copy.hostUuid + ":" + copy.appId)) {
                    isStarred = true;
                    break;
                }
            }
            library.add(new GameCard("game:" + title.key, title.title, best.hostUuid, best.hostName, best.appId,
                    HomeRows.badgeOf(snapshot, copies), best, hosts, isStarred,
                    false, listing, HomeRows.lineLastPlayed(snapshot, title, only), copies));
        }
        List<GameCard> allGames = new ArrayList<>();
        List<LibraryRow> rows = HomeRows.libraryRows(snapshot, starred, allGames, launchDenied, only);
        List<HostCard> hosts = new ArrayList<>();
        for (ConsoleSnapshot.Host host : snapshot.hosts) {
            if (only != null && !only.equals(host.uuid)) {
                continue;
            }
            hosts.add(HostCard.of(host, onlineHosts.contains(host.uuid)));
        }
        List<GameCard> shown = shownGames(allGames);
        List<CollectionGroups.Group> groups = CollectionGroups.of(namesOf(shown));
        // The games to add by kind: their collections, each a chip after Not added; Not added itself holds the rest.
        List<GameCard> toAdd = gamesAdded(allGames, false);
        List<CollectionGroups.Group> kinds = new ArrayList<>();
        for (CollectionGroups.Group group : CollectionGroups.of(namesOf(toAdd))) {
            if (group.name != null) kinds.add(group);
        }
        Map<String, List<GameCard>> grouped = new HashMap<>();
        groupCards(grouped, shown, groups, LibraryFilter.COLLECTION_FILTER);
        groupCards(grouped, toAdd, kinds, LibraryFilter.UNADDED_COLLECTION_FILTER);
        return new HomeModel(favourites, continuePlaying, library, hosts, rows, allGames,
                HomeRows.filtersOf(allGames, groups, kinds), grouped, only);
    }

    /** Puts each group's cards into {@code grouped} under its chip's key: {@code prefix} and its name. */
    private static void groupCards(Map<String, List<GameCard>> grouped, List<GameCard> games,
                                   List<CollectionGroups.Group> groups, String prefix) {
        for (CollectionGroups.Group group : groups) {
            List<GameCard> cards = new ArrayList<>(group.games.length);
            for (int at : group.games) cards.add(games.get(at));
            grouped.put(group.name == null ? LibraryFilter.NO_COLLECTION : prefix + group.name, cards);
        }
    }
}
