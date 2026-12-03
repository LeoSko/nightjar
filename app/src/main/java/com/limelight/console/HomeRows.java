/**
 * Package-private projection helpers for {@link HomeModel}: cross-host library shelf assembly,
 * installed-first ordering, chip filter counts, last-played timestamps, and running-session badges.
 */
package com.limelight.console;

import com.limelight.nativeapi.ConsoleSnapshot;
import com.limelight.nativeapi.NativeCapabilities;
import com.limelight.nativeapi.NativeSession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class HomeRows {
    private HomeRows() {
    }

    static List<LibraryRow> libraryRows(ConsoleSnapshot snapshot, Set<String> starred,
                                           List<GameCard> allGames, Set<String> launchDenied,
                                           String only) {
        Map<String, List<GameCard>> byStore = new LinkedHashMap<>();
        Map<String, String> storeNames = new HashMap<>();
        List<GameCard> other = new ArrayList<>();
        List<GameCard> unadded = new ArrayList<>();
        List<GameCard> played = new ArrayList<>();
        for (ConsoleSnapshot.Title title : snapshot.titles) {
            ConsoleSnapshot.Source installed = null;
            ConsoleSnapshot.Source missing = null;
            ConsoleSnapshot.Source found = null;
            boolean addable = false;
            int hosts = 0;
            List<String> listing = new ArrayList<>();
            List<ConsoleSnapshot.Source> copies = new ArrayList<>();
            List<ConsoleSnapshot.Source> away = new ArrayList<>();
            List<String> awayHosts = new ArrayList<>();
            for (ConsoleSnapshot.Source source : title.sources) {
                if (only != null && !only.equals(source.hostUuid)) continue;
                if (source.hidden) {
                    away.add(source);
                    awayHosts.add(source.hostUuid);
                    continue;
                }
                if (!source.added) {
                    ConsoleSnapshot.Host host = snapshot.host(source.hostUuid);
                    if (found == null && host != null && host.has(NativeCapabilities.LIBRARY_UNADDED)) {
                        found = source;
                        addable = host.has(NativeCapabilities.LIBRARY_ADD) && !launchDenied.contains(host.uuid);
                    }
                    continue;
                }
                hosts++;
                listing.add(source.hostUuid);
                copies.add(source);
                if (Boolean.FALSE.equals(source.installed)) {
                    if (missing == null) missing = source;
                } else if (installed == null) {
                    installed = source;
                }
            }
            if (!away.isEmpty()) {
                ConsoleSnapshot.Source first = away.get(0);
                allGames.add(new GameCard(LibraryFilter.HIDDEN_KEY + title.key, title.title, first.hostUuid,
                        first.hostName, first.appId, badgeOf(snapshot, first), first, away.size(),
                        starred.contains(first.hostUuid + ":" + first.appId), false, awayHosts,
                        lastPlayed(title, only), away));
            }
            ConsoleSnapshot.Source best = installed != null ? installed : missing;
            if (best == null) {
                if (found != null) {
                    GameCard card = new GameCard("unadded:" + title.key, title.title,
                            found.hostUuid, found.hostName, found.appId, GameCard.Badge.NONE, found, 1, false,
                            addable);
                    unadded.add(card);
                    allGames.add(card);
                }
                continue;
            }
            boolean star = starred.contains(best.hostUuid + ":" + best.appId);
            GameCard card = new GameCard("game:" + title.key, title.title, best.hostUuid,
                    best.hostName, best.appId, badgeOf(snapshot, best), best, hosts, star, false, listing,
                    lineLastPlayed(snapshot, title, only), copies);
            allGames.add(card);
            if (best.storeSource == null) {
                other.add(card);
            } else {
                byStore.computeIfAbsent(best.storeSource, k -> new ArrayList<>()).add(card);
                if (!storeNames.containsKey(best.storeSource) && best.storeName != null) {
                    storeNames.put(best.storeSource, best.storeName);
                }
            }
            Long last = lastPlayed(title, only);
            if (last != null && last > 0) {
                played.add(new GameCard("recent:" + title.key, title.title, best.hostUuid, best.hostName,
                        best.appId, card.badge, best, hosts, star, false, listing, last, copies));
            }
        }
        List<LibraryRow> rows = new ArrayList<>();
        if (!played.isEmpty()) {
            Map<String, Long> at = new HashMap<>();
            for (ConsoleSnapshot.Title title : snapshot.titles) {
                Long last = lastPlayed(title, only);
                if (last != null && last > 0) at.put("recent:" + title.key, last);
            }
            Collections.sort(played, (a, b) -> Long.compare(at.get(b.key), at.get(a.key)));
            if (played.size() > LibraryRow.CAP) played = new ArrayList<>(played.subList(0, LibraryRow.CAP));
            rows.add(new LibraryRow("shelf:recent", LibraryRow.Kind.RECENT, null, null, played,
                    LibraryFilter.ALL, false));
        }
        List<String> stores = new ArrayList<>(byStore.keySet());
        Collections.sort(stores, (a, b) -> {
            int bySize = Integer.compare(byStore.get(b).size(), byStore.get(a).size());
            return bySize != 0 ? bySize : a.compareTo(b);
        });
        for (String store : stores) {
            rows.add(new LibraryRow("shelf:store:" + store, LibraryRow.Kind.STORE, store,
                    Stores.name(store, storeNames.get(store)), installedFirst(byStore.get(store)),
                    LibraryFilter.STORE_FILTER + store, true));
        }
        if (!other.isEmpty()) {
            boolean plain = stores.isEmpty();
            rows.add(new LibraryRow(plain ? LibraryRow.LIBRARY : "shelf:other", LibraryRow.Kind.OTHER, null,
                    null, installedFirst(other), plain ? LibraryFilter.ALL : LibraryFilter.OTHER, true));
        }
        if (!unadded.isEmpty()) {
            rows.add(new LibraryRow("shelf:unadded", LibraryRow.Kind.UNADDED, null, null,
                    installedFirst(unadded), LibraryFilter.UNADDED, true));
        }
        return rows;
    }

    static Long lineLastPlayed(ConsoleSnapshot snapshot, ConsoleSnapshot.Title title, String only) {
        Long hosts = lastPlayed(title, only);
        if (hosts != null) return hosts;
        Long newest = null;
        for (ConsoleSnapshot.Continue recent : snapshot.continuePlaying) {
            if (recent.kind != ConsoleSnapshot.ContinueKind.RECENT || recent.playedAtMs <= 0) continue;
            for (ConsoleSnapshot.Source source : title.sources) {
                if (only != null && !only.equals(source.hostUuid)) continue;
                if (source.added && source.hostUuid.equals(recent.hostUuid) && source.appId == recent.appId) {
                    long at = recent.playedAtMs / 1000;
                    if (newest == null || at > newest) newest = at;
                }
            }
        }
        return newest;
    }

    static Long lastPlayed(ConsoleSnapshot.Title title, String only) {
        Long newest = null;
        for (ConsoleSnapshot.Source source : title.sources) {
            if (only != null && !only.equals(source.hostUuid)) continue;
            if (source.added && source.lastPlayed != null && (newest == null || source.lastPlayed > newest)) {
                newest = source.lastPlayed;
            }
        }
        return newest;
    }

    static List<GameCard> installedFirst(List<GameCard> cards) {
        List<GameCard> sorted = new ArrayList<>(cards);
        Collections.sort(sorted, (a, b) -> Boolean.compare(a.notInstalled(), b.notInstalled()));
        return sorted;
    }

    /** {@code kinds} are the collections of the games not added, each a chip right after Not added. */
    static List<LibraryFilter> filtersOf(List<GameCard> allGames, List<CollectionGroups.Group> groups,
                                            List<CollectionGroups.Group> kinds) {
        int added = 0, installed = 0, other = 0, unadded = 0, hidden = 0;
        Map<String, Integer> stores = new LinkedHashMap<>();
        Map<String, String> names = new HashMap<>();
        for (GameCard card : allGames) {
            if (card.hidden()) { hidden++; continue; }
            if (card.notAdded()) { unadded++; continue; }
            added++;
            if (!card.notInstalled()) installed++;
            String store = card.store();
            if (store == null) {
                other++;
            } else {
                Integer count = stores.get(store);
                stores.put(store, count == null ? 1 : count + 1);
                if (!names.containsKey(store)) names.put(store, card.storeName());
            }
        }
        List<LibraryFilter> filters = new ArrayList<>();
        if (added == 0 && unadded == 0 && hidden == 0) return filters;
        filters.add(new LibraryFilter(LibraryFilter.ALL, null, added));
        if (installed < added) filters.add(new LibraryFilter(LibraryFilter.INSTALLED, null, installed));
        if (installed < added && installed > 0) filters.add(new LibraryFilter(LibraryFilter.NOT_INSTALLED, null, added - installed));
        if (other > 0 && !stores.isEmpty()) filters.add(new LibraryFilter(LibraryFilter.GAMES, null, added - other));
        List<String> order = new ArrayList<>(stores.keySet());
        Collections.sort(order, (a, b) -> {
            int bySize = Integer.compare(stores.get(b), stores.get(a));
            return bySize != 0 ? bySize : a.compareTo(b);
        });
        for (String store : order) {
            filters.add(new LibraryFilter(LibraryFilter.STORE_FILTER + store, names.get(store), stores.get(store)));
        }
        if (other > 0 && !stores.isEmpty()) filters.add(new LibraryFilter(LibraryFilter.OTHER, null, other));
        for (CollectionGroups.Group group : groups) {
            filters.add(group.name == null
                    ? new LibraryFilter(LibraryFilter.NO_COLLECTION, null, group.games.length)
                    : new LibraryFilter(LibraryFilter.COLLECTION_FILTER + group.name, group.name, group.games.length));
        }
        if (unadded > 0) filters.add(new LibraryFilter(LibraryFilter.UNADDED, null, unadded));
        for (CollectionGroups.Group kind : kinds) {
            filters.add(new LibraryFilter(LibraryFilter.UNADDED_COLLECTION_FILTER + kind.name, kind.name, kind.games.length));
        }
        if (hidden > 0) filters.add(new LibraryFilter(LibraryFilter.HIDDEN, null, hidden));
        return filters;
    }

    static GameCard.Badge badgeOf(ConsoleSnapshot snapshot, ConsoleSnapshot.Source source) {
        ConsoleSnapshot.Host host = snapshot.host(source.hostUuid);
        NativeSession session = host == null ? null : host.session;
        if (session != null && session.isActive() && session.app.appId == source.appId) {
            return session.state == NativeSession.State.SUSPENDED ? GameCard.Badge.SUSPENDED : GameCard.Badge.RUNNING;
        }
        return source.running ? GameCard.Badge.RUNNING : GameCard.Badge.NONE;
    }

    static GameCard.Badge badgeOf(ConsoleSnapshot snapshot, List<ConsoleSnapshot.Source> copies) {
        GameCard.Badge best = GameCard.Badge.NONE;
        for (ConsoleSnapshot.Source copy : copies) {
            GameCard.Badge badge = badgeOf(snapshot, copy);
            if (badge == GameCard.Badge.RUNNING) {
                return badge;
            }
            if (badge == GameCard.Badge.SUSPENDED) {
                best = badge;
            }
        }
        return best;
    }
}
