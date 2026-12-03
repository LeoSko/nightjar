package com.limelight.console;

import android.content.Context;

import com.limelight.R;

/** What Home's cards say, to the eye and to a screen reader: a game's where and state, a row's name, a PC's line. */
final class CardText {
    private CardText() {
    }

    /**
     * What a screen reader says for a game card, whether or not the card shows it: the title, the store, Running
     * or Suspended, Not installed or Not added, where it is and the star.
     */
    static String describe(Context context, GameCard card, String where, CharSequence state) {
        StringBuilder description = new StringBuilder(card.title);
        String storeName = card.storeName();
        if (storeName != null) description.append(", ").append(storeName);
        if (state != null) description.append(", ").append(state);
        CharSequence availability = availabilityOf(context, card);
        if (availability != null) description.append(", ").append(availability);
        description.append(", ").append(where);
        if (card.favourite) description.append(", ").append(context.getString(R.string.console_favourite_description));
        return description.toString();
    }

    /** The hero's line over the focused game's title: store · state · not installed · where. */
    static String metaOf(Context context, GameCard card) {
        StringBuilder meta = new StringBuilder();
        String storeName = card.storeName();
        if (storeName != null) meta.append(storeName).append(" · ");
        CharSequence state = stateOf(context, card);
        if (state != null) meta.append(state).append(" · ");
        CharSequence availability = availabilityOf(context, card);
        if (availability != null) meta.append(availability).append(" · ");
        return meta.append(whereOf(context, card)).toString();
    }

    /** Not installed, Not added (the host adds it on request) or Add it on the PC; null for a game that can start. */
    static CharSequence availabilityOf(Context context, GameCard card) {
        if (card.notAdded()) {
            return context.getString(card.addable ? R.string.console_chip_not_added : R.string.console_add_on_pc);
        }
        return card.notInstalled() ? context.getString(R.string.console_chip_not_installed) : null;
    }

    /** A row's name, as its heading and its "All N" tile say it. */
    static CharSequence rowTitle(Context context, LibraryRow row) {
        switch (row.kind) {
            case STORE:
            case COLLECTION:
                return row.storeName;
            case NO_COLLECTION:
                return context.getString(R.string.console_row_no_collection);
            case RECENT:
                return context.getString(R.string.console_row_recent);
            case UNADDED:
                return context.getString(R.string.console_row_unadded);
            case GAMES:
                return context.getString(R.string.console_row_games);
            case INSTALLED:
                return context.getString(R.string.console_filter_installed);
            case NOT_INSTALLED:
                return context.getString(R.string.console_chip_not_installed);
            default:
                return context.getString(LibraryFilter.ALL.equals(row.filter) || LibraryRow.LIBRARY.equals(row.key)
                        ? R.string.console_section_library : R.string.console_row_other);
        }
    }

    /** What a screen reader says for a row's "All N" tile. */
    static String describeAll(Context context, LibraryRow row) {
        return context.getResources().getQuantityString(R.plurals.console_all_tile_description, row.total,
                rowTitle(context, row), row.total);
    }

    static String whereOf(Context context, GameCard card) {
        return card.hostCount > 1 ? context.getString(R.string.console_card_on_hosts, card.hostCount)
                : context.getString(R.string.console_card_on_host, card.hostName);
    }

    static CharSequence stateOf(Context context, GameCard card) {
        if (card.badge == GameCard.Badge.RUNNING) return context.getString(R.string.console_badge_running);
        if (card.badge == GameCard.Badge.SUSPENDED) return context.getString(R.string.console_badge_suspended);
        return null;
    }

    static String hostLine(Context context, HostCard card) {
        switch (card.line) {
            case GAMES:
                return context.getString(R.string.console_host_games, card.gameCount);
            case SAVED_GAMES:
                return context.getString(R.string.console_host_saved_games, card.gameCount);
            case NO_LIBRARY:
                return context.getString(R.string.console_host_no_library);
            default:
                return context.getString(R.string.console_host_offline);
        }
    }

    /**
     * A List line under the title: the store, then when the game was last played ({@code lastPlayed} and {@code now}
     * in epoch seconds; 0 is the host's never played). Nothing about playing when no host says (null).
     */
    static String listLine(Context context, String store, Long lastPlayed, long now) {
        String played;
        if (lastPlayed == null || lastPlayed < 0) {
            played = null;
        } else if (lastPlayed == 0) {
            played = context.getString(R.string.console_list_not_played);
        } else {
            // Whole days since, as on the desktop.
            long days = Math.max(0, now - lastPlayed) / 86_400;
            played = days == 0 ? context.getString(R.string.console_list_played_today)
                    : days == 1 ? context.getString(R.string.console_list_played_yesterday)
                    : context.getResources().getQuantityString(R.plurals.console_list_played_days, (int) Math.min(days, Integer.MAX_VALUE), (int) Math.min(days, Integer.MAX_VALUE));
        }
        if (store == null || store.isEmpty()) return played == null ? "" : played;
        return played == null ? store : store + " · " + played;
    }
}
