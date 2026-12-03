package com.limelight.console;

import com.limelight.nativeapi.ConsoleSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A game on a host: a card under Continue playing or in the Library. */
public final class GameCard {
    public enum Badge { NONE, RUNNING, SUSPENDED }

    /** Stable across refreshes; the same game on the same host keeps its key in each row. */
    public final String key;
    /** The library card's key of a card that stands for a title on every PC, whichever row it is in; else null. */
    public final String libraryKey;
    public final String title;
    public final String hostUuid;
    public final String hostName;
    public final int appId;
    public final Badge badge;
    /** How the host lists the game; null for a recent game the host no longer lists or has no list for. */
    public final ConsoleSnapshot.Source source;
    /** In the library: how many hosts have the game. */
    public final int hostCount;
    /** True when the player starred this game on this host. */
    public final boolean favourite;
    /** A game not added that its host can add on request (library.add); otherwise it is added on the PC. */
    public final boolean addable;
    /** Every PC the card stands for: its own, and in the library all that list the game. */
    public final List<String> hostUuids;
    /**
     * When the game was last played (epoch seconds, 0 for never): in the library the newest any of its PCs says,
     * else its own host's; null when none says.
     */
    public final Long lastPlayed;
    /** The copies of the game the card stands for, by its {@link #hostUuids}; empty when the host lists none. */
    final List<ConsoleSnapshot.Source> copies;

    GameCard(String key, String title, String hostUuid, String hostName, int appId, Badge badge,
             ConsoleSnapshot.Source source, int hostCount, boolean favourite) {
        this(key, title, hostUuid, hostName, appId, badge, source, hostCount, favourite, false,
                Collections.singletonList(hostUuid));
    }

    GameCard(String key, String title, String hostUuid, String hostName, int appId, Badge badge,
             ConsoleSnapshot.Source source, int hostCount, boolean favourite, boolean addable) {
        this(key, title, hostUuid, hostName, appId, badge, source, hostCount, favourite, addable,
                Collections.singletonList(hostUuid));
    }

    GameCard(String key, String title, String hostUuid, String hostName, int appId, Badge badge,
             ConsoleSnapshot.Source source, int hostCount, boolean favourite, List<String> hostUuids) {
        this(key, title, hostUuid, hostName, appId, badge, source, hostCount, favourite, false, hostUuids);
    }

    GameCard(String key, String title, String hostUuid, String hostName, int appId, Badge badge,
             ConsoleSnapshot.Source source, int hostCount, boolean favourite, boolean addable,
             List<String> hostUuids) {
        this(key, title, hostUuid, hostName, appId, badge, source, hostCount, favourite, addable, hostUuids,
                source == null ? null : source.lastPlayed);
    }

    GameCard(String key, String title, String hostUuid, String hostName, int appId, Badge badge,
             ConsoleSnapshot.Source source, int hostCount, boolean favourite, boolean addable,
             List<String> hostUuids, Long lastPlayed) {
        this(key, title, hostUuid, hostName, appId, badge, source, hostCount, favourite, addable, hostUuids, lastPlayed,
                source == null ? Collections.emptyList() : Collections.singletonList(source));
    }

    GameCard(String key, String title, String hostUuid, String hostName, int appId, Badge badge,
             ConsoleSnapshot.Source source, int hostCount, boolean favourite, boolean addable,
             List<String> hostUuids, Long lastPlayed, List<ConsoleSnapshot.Source> copies) {
        this(key, HostChoice.libraryKeyOf(key), title, hostUuid, hostName, appId, badge, source, hostCount, favourite,
                addable, hostUuids, lastPlayed, copies);
    }

    private GameCard(String key, String libraryKey, String title, String hostUuid, String hostName, int appId, Badge badge,
                     ConsoleSnapshot.Source source, int hostCount, boolean favourite, boolean addable,
                     List<String> hostUuids, Long lastPlayed, List<ConsoleSnapshot.Source> copies) {
        this.key = key;
        this.libraryKey = libraryKey;
        this.title = title;
        this.hostUuid = hostUuid;
        this.hostName = hostName;
        this.appId = appId;
        this.badge = badge;
        this.source = source;
        this.hostCount = hostCount;
        this.favourite = favourite;
        this.addable = addable;
        this.hostUuids = hostUuids;
        this.lastPlayed = lastPlayed;
        this.copies = copies;
    }

    /** The same game under another key: a row of its own, for a game that shows in several. */
    GameCard keyed(String other) {
        return new GameCard(other, libraryKey, title, hostUuid, hostName, appId, badge, source, hostCount, favourite,
                addable, hostUuids, lastPlayed, copies);
    }

    /** How long its PCs say it was played, the longest (minutes, 0 for never); null when none says. */
    public Long playtimeMinutes() {
        Long longest = null;
        for (ConsoleSnapshot.Source copy : copies) {
            if (copy.playtimeMinutes != null && (longest == null || copy.playtimeMinutes > longest)) {
                longest = copy.playtimeMinutes.longValue();
            }
        }
        return longest;
    }

    /** The collections its PCs keep it in, as they name them. */
    public List<String> collections() {
        List<String> names = new ArrayList<>();
        for (ConsoleSnapshot.Source copy : copies) names.addAll(copy.collections);
        return names;
    }

    /** The copies this device hides, shown only under {@link LibraryFilter#HIDDEN}. */
    public boolean hidden() {
        return key.startsWith(LibraryFilter.HIDDEN_KEY);
    }

    /** The copy the card shows is hidden on this device, as a running game's under Continue playing can be. */
    public boolean sourceHidden() {
        return source != null && source.hidden;
    }

    /** The store's key ("steam", ...); null for an app no store owns and for a classic app. */
    public String store() {
        return source == null ? null : source.storeSource;
    }

    /** The store's name as the host writes it, else the one this app knows; null without a store. */
    public String storeName() {
        return source == null ? null : Stores.name(source.storeSource, source.storeName);
    }

    /** The host lists it as not installed: it shows, but cannot start until it is. */
    public boolean notInstalled() {
        return source != null && Boolean.FALSE.equals(source.installed);
    }

    /** The host found it in a store but has not added it; it has no app id to start. */
    public boolean notAdded() {
        return source != null && !source.added;
    }
}
