package com.limelight.console;

import android.app.Activity;
import android.content.Intent;

import androidx.activity.OnBackPressedCallback;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.nativeapi.ConsoleRepository;
import com.limelight.nativeapi.ConsoleSnapshot;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.ui.NavigationDialogBuilder;
import com.limelight.ui.ShellBar;
import com.limelight.utils.FrontendSync;
import com.limelight.utils.LaunchSource;
import com.limelight.utils.UiHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * What Home's cards do: opening a game (with multi-PC chooser), hero Play/Quit, the card menu (favourite, Open &amp;
 * play, hide/show), and a PC's card, which wakes the PC or opens its library.
 */
final class HomeGameActions {
    private final ConsoleHomeActivity home;
    /** A "which PC?" question is pending; further taps on games wait for its answer. */
    private boolean choosing;
    /** The PC card whose three dots are marked; Back clears the mark first. */
    private Object markedHostOwner;
    private Runnable clearMarkedHost;
    final OnBackPressedCallback unmarkBack = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            Runnable clear = clearMarkedHost;
            clearMarkedHost = null;
            markedHostOwner = null;
            setEnabled(false);
            if (clear != null) clear.run();
        }
    };

    HomeGameActions(ConsoleHomeActivity home) {
        this.home = home;
    }

    /** What a press on a card, the hero or a PC's three dots does. */
    ConsoleHomeAdapter.Listener cardListener() {
        return new ConsoleHomeAdapter.Listener() {
            @Override public void onGame(GameCard card) { openGame(card); }
            @Override public void onGameMenu(GameCard card) { askFavourite(card); }
            @Override public void onGameToggleFavourite(GameCard card) { setFavourite(card, !card.favourite); }
            @Override public void onHost(HostCard card) { openHost(card); }
            @Override public void onHostOptions(HostCard card) { home.capsule.showOptions(card); }
            @Override public void onAllGames(String filter) {
                home.startActivity(new Intent(home, home.allGamesActivity()).putExtra(AllGamesActivity.EXTRA_FILTER, filter));
            }
            @Override public void onHeroPlay(GameCard card) { playHero(card); }
            @Override public void onHeroQuit(GameCard card) { quitHero(card); }
            @Override public void onHeroShown(GameCard card) {
                if (home.ambience != null) home.ambience.heroShown(card);
            }
            @Override public void onHeroFocus(CharSequence go) {
                if (go != null && home.hints != null) {
                    home.hints.onFocus(go.length() == 0 ? null : go, home.getString(R.string.console_hint_options));
                }
            }
            @Override public void onHostMoreMark(Object owner, Runnable clear) { markHost(owner, clear); }
        };
    }

    private void markHost(Object owner, Runnable clear) {
        if (clear != null) {
            markedHostOwner = owner;
            clearMarkedHost = clear;
        } else if (markedHostOwner == owner) {
            markedHostOwner = null;
            clearMarkedHost = null;
        }
        unmarkBack.setEnabled(clearMarkedHost != null);
    }

    private void openHost(HostCard card) {
        if (!card.online) {
            // A PC that is away is woken from here; one that cannot be (no MAC address yet) goes to the list of PCs.
            if (!home.wake.wake(card.uuid)) {
                openHosts();
            }
            return;
        }
        HostCapsule.openLibrary(home, card.uuid, card.name);
    }

    /** The list of PCs: pairing and adding a PC. */
    void openHosts() {
        ShellBar.open(home, ShellBar.Destination.HOME, ShellBar.Destination.PCS);
    }

    private void openGameOn(String hostUuid, int appId, String title, String hostName) {
        home.startActivity(new Intent(home, home.detailActivity())
                .putExtra(GameDetailActivity.EXTRA_HOST_UUID, hostUuid)
                .putExtra(GameDetailActivity.EXTRA_APP_ID, appId)
                .putExtra(GameDetailActivity.EXTRA_TITLE, title)
                .putExtra(GameDetailActivity.EXTRA_HOST_NAME, hostName));
    }

    static Set<String> onlineOf(List<ComputerDetails> hosts) {
        Set<String> online = new HashSet<>();
        for (ComputerDetails details : hosts) {
            if (details.state == ComputerDetails.State.ONLINE) {
                online.add(details.uuid);
            }
        }
        return online;
    }

    void openGame(GameCard card) {
        // A game in several PCs' libraries asks which one first; a found game that is not added opens as before.
        if (!card.notAdded() && card.hostCount > 1 && askHost(card)) {
            return;
        }
        GameOpener.open(home.opener, home.worker, card);
    }

    /** Starts or resumes the game from the hero; a game that needs its page first opens that. */
    void playHero(GameCard card) {
        Activity activity = home;
        ComputerDetails pc = home.feed.host(card.hostUuid);
        if (HomeHero.opensPage(card, pc)) {
            openGame(card);
            return;
        }
        if (home.feed.binder() == null) {
            home.hostActions.showError(pc.displayName(), activity.getString(R.string.error_manager_not_running), null);
            return;
        }
        GameDetailModel page = HomeHero.modelOf(card, pc, home.shownSnapshot);
        if (!page.canStart()) {
            // The page says why not.
            openGame(card);
            return;
        }
        NvApp app = CoverLoaders.appOf(card.title, card.appId, card.source);
        PlayPlan plan = HomeHero.planOf(page, app, pc);
        if (plan.kind == PlayPlan.Kind.START) {
            home.play(app, pc, card.badge == GameCard.Badge.NONE ? LaunchSource.CONSOLE_PLAY : LaunchSource.CONSOLE_RESUME);
            return;
        }
        // Starting closes what runs there, so it asks as the game's page does.
        final String hostUuid = card.hostUuid;
        UiHelper.showDialog(activity, ReplaceRunningPrompt.ask(activity, plan, page.title, app, new ReplaceRunningPrompt.Screen() {
            @Override public ComputerDetails currentHost() {
                return home.feed.host(hostUuid);
            }

            @Override public void start(NvApp starting, ComputerDetails on) {
                home.play(starting, on, LaunchSource.CONSOLE_PLAY);
            }

            @Override public void resume(NvApp running, ComputerDetails on) {
                home.play(running, on, LaunchSource.CONSOLE_RESUME);
            }

            @Override public void close(NvApp running, ComputerDetails on, Consumer<Boolean> onDone) {
                home.close(running, on, onDone);
            }

            @Override public void reload() {
                home.reloadAll();
            }
        }));
    }

    /** Asks, then ends the game on its PC; Home reads the PC again once that answered. */
    void quitHero(GameCard card) {
        Activity activity = home;
        ComputerDetails pc = home.feed.host(card.hostUuid);
        if (pc == null) return;
        if (home.feed.binder() == null) {
            home.hostActions.showError(pc.displayName(), activity.getString(R.string.error_manager_not_running), null);
            return;
        }
        UiHelper.displayQuitConfirmationDialog(activity, () -> home.end(
                CoverLoaders.appOf(card.title, card.appId, card.source), pc,
                () -> home.handler.post(home::reloadAll)), null);
    }

    /**
     * A game that several PCs have asks which one to open it on, from the saved libraries.
     *
     * @return false when there is nothing to ask (no library read yet): the card's own PC opens instead
     */
    private boolean askHost(GameCard card) {
        final ConsoleRepository repo = home.repository();
        final String libraryKey = card.libraryKey;
        if (repo == null || libraryKey == null) {
            return false;
        }
        if (choosing) {
            return true;
        }
        choosing = true;
        final List<ComputerDetails> hosts = home.feed.hosts();
        final Set<String> online = onlineOf(hosts);
        Activity activity = home;
        // The saved libraries are on disk: read them on the star thread, not behind a refresh from the hosts.
        home.starWorker.execute(() -> {
            List<HostChoice> choices;
            try {
                choices = HostChoice.of(repo.cached(hosts), libraryKey, online);
            } catch (RuntimeException e) {
                LimeLog.warning("Home could not read the saved libraries: " + e);
                choices = Collections.emptyList();
            }
            final List<HostChoice> found = choices;
            activity.runOnUiThread(() -> {
                if (!home.shown || activity.isFinishing() || activity.isDestroyed()) {
                    choosing = false;
                } else if (found.size() > 1) {
                    HostChooser.show(activity, found, chosen ->
                            openGameOn(chosen.hostUuid, chosen.appId, card.title, chosen.hostName),
                            () -> choosing = false);
                } else {
                    choosing = false;
                    openGameOn(card.hostUuid, card.appId, card.title, card.hostName);
                }
            });
        });
        return true;
    }

    /** The long-press menu of a game card: star or unstar it, hide it. A game not added has no app id for either. */
    void askFavourite(GameCard card) {
        if (home.repository() == null || card.notAdded()) {
            return;
        }
        Activity activity = home;
        boolean remove = card.favourite;
        List<ConsoleSnapshot.Source> copies = home.model.copiesOf(card);
        CharSequence star = activity.getString(remove ? R.string.console_favourite_remove : R.string.console_favourite_add);
        // A running game stays under Continue playing while hidden: its menu shows it again.
        boolean hide = !card.sourceHidden();
        CharSequence hiding = activity.getString(hide ? R.string.applist_menu_hide_app : R.string.applist_menu_show_app);
        CharSequence openPlay = OpenPlay.menuLabel(activity, card.hostUuid, card.appId,
                card.source != null ? card.source.stableId() : "");
        List<CharSequence> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        // A phone's hero has room for one button, Play: Quit game is here, on Hold OK and Y too.
        if (card.badge == GameCard.Badge.RUNNING && !OfflineLook.allAway(card.hostUuids, home.feed::host)) {
            ComputerDetails pc = home.feed.host(card.hostUuid);
            if (pc != null && pc.hasPermission(ComputerDetails.PERMISSION_LAUNCH)) {
                labels.add(activity.getString(R.string.applist_menu_quit));
                actions.add(() -> quitHero(card));
            }
        }
        labels.add(star);
        actions.add(() -> setFavourite(card, !remove));
        labels.add(openPlay);
        actions.add(() -> OpenPlay.toggle(activity, card.hostUuid, card.hostName, card.appId,
                card.source != null ? card.source.stableId() : "", card.title));
        if (!copies.isEmpty()) {
            labels.add(hiding);
            actions.add(() -> setHidden(copies, hide));
        }
        UiHelper.showDialog(activity, new NavigationDialogBuilder(activity)
                .setTitle(card.title)
                .setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> actions.get(which).run())
                .setNegativeButton(android.R.string.cancel, null).create());
    }

    /** Hides or shows on the star thread and paints the saved result right away, like a star. */
    private void setHidden(List<ConsoleSnapshot.Source> copies, boolean hide) {
        saveAndPaint("hide a game", repo -> repo.setHidden(copies, hide), () -> {
            for (ConsoleSnapshot.Source copy : copies) {
                FrontendSync.appListChanged(home, home.feed.host(copy.hostUuid));
            }
        });
    }

    void setFavourite(GameCard card, boolean starred) {
        if (card.notAdded()) {
            return;
        }
        final String key = card.source != null ? card.source.stableId() : "";
        saveAndPaint("update a favourite",
                repo -> repo.setFavourite(card.hostUuid, card.hostName, key, card.appId, card.title, starred), () -> { });
    }

    /**
     * Saves on the star thread and paints the saved result right away, from the stored library; the normal reload
     * follows and takes over.
     */
    private void saveAndPaint(String what, Consumer<ConsoleRepository> save, Runnable painted) {
        final ConsoleRepository repo = home.repository();
        if (repo == null) {
            return;
        }
        final List<ComputerDetails> hosts = home.feed.hosts();
        final Set<String> online = onlineOf(hosts);
        final String hostFilter = HomeHostFilter.chosen(home);
        final HomeView view = home.view;
        home.starWorker.execute(() -> {
            try {
                save.accept(repo);
                HomeModel next = HomeModel.of(repo.cached(hosts), online, HomeModel.launchDenied(hosts), hostFilter).sorted(view);
                home.runOnUiThread(() -> {
                    if (home.isFinishing() || home.isDestroyed()) {
                        return;
                    }
                    home.applyModel(next);
                    painted.run();
                    home.reloadAll();
                });
            } catch (RuntimeException e) {
                LimeLog.warning("Home could not " + what + ": " + e);
            }
        });
    }
}
