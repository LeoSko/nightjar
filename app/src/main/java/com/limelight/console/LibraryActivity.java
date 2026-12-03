package com.limelight.console;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import com.limelight.LimeLog;
import com.limelight.computers.ComputerManagerService;
import com.limelight.computers.HostActions;
import com.limelight.nativeapi.ConsoleRepository;
import com.limelight.nativeapi.ConsoleSnapshot;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.ui.NightjarActivity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A page of the library across the paired hosts, Home or All games. It reads the PCs from the feed, paints what is saved
 * first and refreshes from the hosts that answer, opens and adds games, and acts on a PC through the PC capsule.
 */
public abstract class LibraryActivity extends NightjarActivity implements HostFeed.Listener {
    static final long DEBOUNCE_MS = 250;
    static final int COVER_WIDTH_DP = 140;

    final Handler handler = new Handler(Looper.getMainLooper());
    final ExecutorService worker;
    /** What the log calls this page. */
    private final String name;
    /** Follow-up refresh after returning from another screen so host session teardown is reflected. */
    private final long resumeRefreshMs;
    HostFeed feed;
    private volatile ConsoleRepository repository;
    CoverLoaders covers;
    HostCapsule capsule;
    HomeModel model = HomeModel.empty();
    /** Grid or rows, by store or not, the card size, the order: Home's View. */
    HomeView view;
    View loading;
    int generation;
    String refreshedSignature;
    /** What the last reload drew the PCs from; a poll that brings nothing else does not reload. */
    final HostsDrawn drawn = new HostsDrawn();
    boolean shown;
    private boolean pausedOnce;
    final Runnable reload = this::reloadNow;
    private final Runnable followUpRefresh = () -> {
        if (gone()) return;
        if (feed != null) HostFeed.invalidateRecentStreams(feed.binder());
        refreshedSignature = null;
        reloadNow();
    };

    /** The games this page is adding on a host now; see {@link GameOpener.Screen#adding}. */
    final Set<String> adding = new HashSet<>();
    final GameOpener.Screen opener = new GameOpener.Screen() {
        @Override public Activity activity() { return LibraryActivity.this; }
        @Override public ConsoleRepository repository() { return repository; }
        @Override public ComputerDetails host(String uuid) { return feed.host(uuid); }
        @Override public Class<? extends GameDetailActivity> detailActivity() { return LibraryActivity.this.detailActivity(); }
        @Override public Set<String> adding() { return adding; }
        @Override public void onAdded() { onGameAdded(); }
    };

    /** The PC capsule's options act through these. */
    final HostActions hostActions = new HostActions(this, new HostActions.Callbacks() {
        @Override public ComputerManagerService.ComputerManagerBinder binder() { return feed == null ? null : feed.binder(); }
        @Override public boolean isForeground() { return shown; }
        @Override public void onPaired(ComputerDetails computer) { }
        @Override public void onRemoved(ComputerDetails computer) {
            feed.forget(computer.uuid);
            reloadAll();
        }
        @Override public void onRenamed(ComputerDetails computer) { reloadAll(); }
        @Override public void onWakeSent(ComputerDetails computer) { }
        // A form change waited for the wake.
        @Override public void onWakeEnded(ComputerDetails computer) { followFormSoon(); }
        @Override public void pausePolling() { feed.pause(); }
        @Override public void resumePolling() { if (shown) feed.resume(); }
        @Override public void pairingChanged() { onPairingChanged(); }
    });

    LibraryActivity(String thread, String name, long resumeRefreshMs) {
        this.name = name;
        this.resumeRefreshMs = resumeRefreshMs;
        worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, thread);
            t.setDaemon(true);
            return t;
        });
    }

    ConsoleRepository repository() {
        return repository;
    }

    /** Where this device reads and saves the library; the debug demo gives canned hosts instead. */
    protected ConsoleRepository createRepository(String uniqueId) {
        return ConsoleRepository.create(this, uniqueId);
    }

    /** The screen a game opens; the debug demo returns its own. */
    protected Class<? extends GameDetailActivity> detailActivity() {
        return GameDetailActivity.class;
    }

    /** A turn into another form lays the page out again for that form. */
    @Override
    protected boolean followsForm() {
        return true;
    }

    /** Shows the library read for reload {@code mine}; {@code done} once nothing newer is coming for it. */
    abstract void show(int mine, ConsoleSnapshot snapshot, HomeModel next, boolean noHosts, boolean done);

    /** The covers are there, once the PCs' manager has given this device's id. */
    abstract void onCovers(CoverLoaders covers);

    /** No manager gave this device's id yet. */
    void onNoDevice() {
    }

    /** Whether saved PCs are still waiting for a first answer, which the drawn PCs remember. */
    boolean waiting() {
        return false;
    }

    /** A game was added on its host. */
    void onGameAdded() {
        reloadAll();
    }

    /** What waits to pair may have changed. */
    void onPairingChanged() {
    }

    /** The PC capsule in {@code root}: its PC's options, and a choice of PC that filters the library. */
    void setUpCapsule(ViewGroup root, View pc) {
        capsule = new HostCapsule(this, root, pc, new HostCapsule.Screen() {
            @Override public HomeModel model() { return model; }
            @Override public ComputerDetails host(String uuid) { return feed.host(uuid); }
            @Override public ComputerManagerService.ComputerManagerBinder binder() { return feed.binder(); }
            @Override public HostActions actions() { return hostActions; }
            @Override public void setHostFilter(String uuid) {
                HomeHostFilter.set(LibraryActivity.this, uuid);
                scheduleReload();
            }
        });
    }

    boolean gone() {
        return !shown || isFinishing() || isDestroyed();
    }

    void scheduleReload() {
        handler.removeCallbacks(reload);
        handler.postDelayed(reload, DEBOUNCE_MS);
    }

    /** Asks the hosts again, not only what is saved. */
    void reloadAll() {
        refreshedSignature = null;
        scheduleReload();
    }

    /** In front: the feed polls, and a page shown again asks the hosts once more a little later. */
    void resumeFeed() {
        shown = true;
        feed.prune();
        feed.resume();
        refreshedSignature = null;
        handler.removeCallbacks(followUpRefresh);
        if (pausedOnce) {
            handler.postDelayed(followUpRefresh, resumeRefreshMs);
        }
    }

    void pauseFeed() {
        shown = false;
        pausedOnce = true;
        feed.pause();
        handler.removeCallbacks(reload);
        handler.removeCallbacks(followUpRefresh);
    }

    void destroyFeed() {
        handler.removeCallbacksAndMessages(null);
        hostActions.destroy();
        feed.unbind();
        worker.shutdownNow();
        if (covers != null) covers.release();
    }

    /** Paints what is saved, then, when the PCs changed since, what the hosts answer. */
    void reloadNow() {
        if (gone()) return;
        String uniqueId = feed.uniqueId();
        if (uniqueId == null) {
            onNoDevice();
            return;
        }
        if (repository == null) {
            repository = createRepository(uniqueId);
            covers = new CoverLoaders(this, uniqueId, COVER_WIDTH_DP);
            onCovers(covers);
        }
        final ConsoleRepository repo = repository;
        final List<ComputerDetails> hosts = feed.hosts();
        drawn.set(hosts, waiting());
        final String signature = signature(hosts);
        final boolean refresh = !signature.equals(refreshedSignature);
        refreshedSignature = signature;
        final int mine = ++generation;
        final Set<String> online = HomeGameActions.onlineOf(hosts);
        final String hostFilter = HomeHostFilter.chosen(this);
        if (refresh) loading.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            try {
                Set<String> denied = HomeModel.launchDenied(hosts);
                ConsoleSnapshot saved = repo.cached(hosts);
                show(mine, saved, HomeModel.of(saved, online, denied, hostFilter).sorted(view), hosts.isEmpty(), !refresh);
                if (refresh) {
                    ConsoleSnapshot fresh = repo.refresh(hosts);
                    show(mine, fresh, HomeModel.of(fresh, online, denied, hostFilter).sorted(view), hosts.isEmpty(), true);
                    redrawAtNextPoll(mine);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                clearRefreshedSignature(mine);
                redrawAtNextPoll(mine);
            } catch (RuntimeException e) {
                LimeLog.warning(name + " could not load: " + e);
                clearRefreshedSignature(mine);
                show(mine, ConsoleSnapshot.empty(), HomeModel.empty(), hosts.isEmpty(), true);
                redrawAtNextPoll(mine);
            }
        });
    }

    /** What changes how the library looks or what it asks the hosts: a host's identity, state, address and game. */
    static String signature(List<ComputerDetails> hosts) {
        StringBuilder sb = new StringBuilder();
        for (ComputerDetails host : hosts) {
            sb.append(host.uuid).append('|').append(host.displayName()).append('|').append(host.state).append('|')
                    .append(host.activeAddress == null ? "" : host.activeAddress.address + ":" + host.activeAddress.port)
                    .append('|').append(host.runningGameId).append('|').append(host.runningGameUuid)
                    .append('|').append(host.sessionIdle).append(';');
        }
        return sb.toString();
    }

    /** Clears the refreshed signature if no newer reload took over, so the next poll retries the refresh. */
    void clearRefreshedSignature(int mine) {
        runOnUiThread(() -> {
            if (mine == generation) refreshedSignature = null;
        });
    }

    /** A read of the PCs changed what is saved, and a failed load drew nothing: the next poll draws again, once. */
    void redrawAtNextPoll(int mine) {
        runOnUiThread(() -> {
            if (mine == generation) drawn.forget();
        });
    }
}
