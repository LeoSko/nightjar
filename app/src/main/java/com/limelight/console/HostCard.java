package com.limelight.console;

import com.limelight.nativeapi.ConsoleSnapshot;

/** A PC on Home: its name, whether it answers and what its card says about its games. */
public final class HostCard {
    /** What a host's card says on its second line. */
    public enum HostLine {
        /** "12 games": read from the host just now, or a classic list of an online host. */
        GAMES,
        /** "Offline, 12 saved games": the last library the host sent. */
        SAVED_GAMES,
        OFFLINE,
        /** Online, but this device has no list of its games yet. */
        NO_LIBRARY
    }

    public final String uuid;
    public final String name;
    public final HostLine line;
    public final int gameCount;
    /** True when the host answers now; a tap opens its library, otherwise the list of hosts. */
    public final boolean online;

    HostCard(String uuid, String name, HostLine line, int gameCount, boolean online) {
        this.uuid = uuid;
        this.name = name;
        this.line = line;
        this.gameCount = gameCount;
        this.online = online;
    }

    /** The card of {@code host}; {@code online} when it answers now. */
    static HostCard of(ConsoleSnapshot.Host host, boolean online) {
        int count = 0;
        for (ConsoleSnapshot.Source source : host.sources) {
            if (source.added) count++;
        }
        HostLine line;
        switch (host.status) {
            case LIVE:
                line = HostLine.GAMES;
                break;
            case CLASSIC:
                line = online ? HostLine.GAMES : HostLine.OFFLINE;
                break;
            case CACHED:
                line = online && host.error == null ? HostLine.GAMES : HostLine.SAVED_GAMES;
                break;
            default:
                line = online ? HostLine.NO_LIBRARY : HostLine.OFFLINE;
                break;
        }
        return new HostCard(host.uuid, host.name, line, count, online);
    }
}
