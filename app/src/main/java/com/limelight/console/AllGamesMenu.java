package com.limelight.console;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.nativeapi.ConsoleRepository;
import com.limelight.nativeapi.ConsoleSnapshot;
import com.limelight.ui.NavigationDialogBuilder;
import com.limelight.utils.FrontendSync;
import com.limelight.utils.UiHelper;

import java.util.List;

/** The long-press menu of an All games card: star or unstar it, Open &amp; play, hide or show it. */
final class AllGamesMenu {
    private final AllGamesActivity games;

    AllGamesMenu(AllGamesActivity games) {
        this.games = games;
    }

    void ask(GameCard card) {
        if (games.repository() == null || card.notAdded()) return;
        boolean remove = card.favourite;
        List<ConsoleSnapshot.Source> copies = games.model.copiesOf(card);
        boolean hide = !card.hidden();
        CharSequence star = games.getString(remove ? R.string.console_favourite_remove : R.string.console_favourite_add);
        CharSequence hiding = games.getString(hide ? R.string.applist_menu_hide_app : R.string.applist_menu_show_app);
        CharSequence openPlay = OpenPlay.menuLabel(games, card.hostUuid, card.appId,
                card.source != null ? card.source.stableId() : "");
        UiHelper.showDialog(games, new NavigationDialogBuilder(games)
                .setTitle(card.title)
                .setItems(copies.isEmpty() ? new CharSequence[]{star, openPlay}
                        : new CharSequence[]{star, openPlay, hiding}, (dialog, which) -> {
                    if (which == 0) {
                        setFavourite(card, !remove);
                    } else if (which == 1) {
                        OpenPlay.toggle(games, card.hostUuid, card.hostName, card.appId,
                                card.source != null ? card.source.stableId() : "", card.title);
                    } else {
                        setHidden(copies, hide);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null).create());
    }

    private void setHidden(List<ConsoleSnapshot.Source> copies, boolean hide) {
        final ConsoleRepository repo = games.repository();
        if (repo == null) return;
        games.worker.execute(() -> {
            try {
                repo.setHidden(copies, hide);
            } catch (RuntimeException e) {
                LimeLog.warning("All games could not hide a game: " + e);
            }
            games.runOnUiThread(() -> {
                for (ConsoleSnapshot.Source copy : copies) {
                    FrontendSync.appListChanged(games, games.feed.host(copy.hostUuid));
                }
                games.scheduleReload();
            });
        });
    }

    void setFavourite(GameCard card, boolean starred) {
        final ConsoleRepository repo = games.repository();
        if (repo == null || card.notAdded()) return;
        final String key = card.source != null ? card.source.stableId() : "";
        games.worker.execute(() -> {
            try {
                repo.setFavourite(card.hostUuid, card.hostName, key, card.appId, card.title, starred);
            } catch (RuntimeException e) {
                LimeLog.warning("All games could not update a favourite: " + e);
            }
            games.runOnUiThread(games::scheduleReload);
        });
    }
}
