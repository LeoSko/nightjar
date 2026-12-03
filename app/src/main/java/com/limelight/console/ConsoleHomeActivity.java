package com.limelight.console;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.binding.video.DecoderBenchmark;
import com.limelight.computers.PairingWatch;
import com.limelight.files.RunningTransfers;
import com.limelight.nativeapi.ConsoleSnapshot;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.wol.WakeOnLanSender;
import com.limelight.ui.GlassForm;
import com.limelight.ui.InputSource;
import com.limelight.ui.ShellBar;
import com.limelight.ui.TopAppBar;
import com.limelight.update.UpdateFlow;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.UiHelper;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Home: the games to continue, the library across the paired hosts and the hosts. It paints what is saved
 * first and refreshes from the hosts that answer; a host without the native API shows its classic app list
 * and opens the classic library when tapped. The back button leaves the app.
 */
public class ConsoleHomeActivity extends LibraryActivity {
    /** How long after coming to the front "no hosts" waits for the first host to answer. */
    private static final long SETTLE_MS = 1500;
    /** Follow-up refresh after returning from another screen so host session teardown is reflected on Home. */
    private static final long RESUME_REFRESH_MS = 1500;
    /** How long Home waits for saved PCs to answer before it shows them offline: a poll that gets no answer is done by then. */
    private static final long WAIT_LIMIT_MS = 10_000;

    /** Stars have their own thread, so a toggle does not wait behind a refresh from the hosts. */
    final ExecutorService starWorker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "console-home-star");
        thread.setDaemon(true);
        return thread;
    });
    /** "TV wants to pair" and the set-up card. */
    HomeNotices notices;
    /** The phone's Home: one grid of headers and cards. Null on TV. */
    private ConsoleHomeListAdapter adapter;
    private GridLayoutManager grid;
    /** The TV's Home: shelves under a hero. Null on a phone. */
    private ConsoleHomeAdapter shelves;
    RecyclerView list;
    HomeAmbience ambience;
    HomeChrome chrome;
    HomeHints hints;
    private HomeSearch search;
    private ShelfAdapter.Env searchEnv;
    View empty;
    private boolean settled;
    boolean focusPending = true;
    private final HomeInput input = new HomeInput(this);

    final HomeWake wake = new HomeWake(this, handler, uuid -> feed == null ? null : feed.host(uuid),
            this::sendWake, () -> {
        reloadAll();
        // A form change waited for the wake.
        followForm();
    }, this::followFormSoon);
    private HomeViewChoice viewChoice;
    /** What {@link #model} was made from: the hero's Play reads it as the game's page reads its own. */
    ConsoleSnapshot shownSnapshot = ConsoleSnapshot.empty();
    final HomeFocusManager focus = new HomeFocusManager(new HomeFocusManager.Host() {
        @Override public Activity activity() { return ConsoleHomeActivity.this; }
        @Override public RecyclerView list() { return list; }
        @Override public GridLayoutManager grid() { return grid; }
        @Override public void setGrid(GridLayoutManager g) { grid = g; }
        @Override public ConsoleHomeListAdapter adapter() { return adapter; }
        @Override public void setAdapter(ConsoleHomeListAdapter a) { adapter = a; }
        @Override public ConsoleHomeAdapter shelves() { return shelves; }
        @Override public void setShelves(ConsoleHomeAdapter s) { shelves = s; }
        @Override public HomeAmbience ambience() { return ambience; }
        @Override public void setAmbience(HomeAmbience a) { ambience = a; }
        @Override public HomeHints hints() { return hints; }
        @Override public void setHints(HomeHints h) { hints = h; }
        @Override public HomeChrome chrome() { return chrome; }
        @Override public HomeView view() { return view; }
        @Override public HostFeed feed() { return feed; }
        @Override public CoverLoaders covers() { return covers; }
        @Override public boolean isTelevision() { return ConsoleHomeActivity.this.isTelevision(); }
        @Override public boolean isFocusPending() { return focusPending; }
        @Override public void setFocusPending(boolean pending) { focusPending = pending; }
        @Override public boolean isAtStart() { return input.atStart; }
        @Override public void onInput(InputSource source, int vendor) { input.onInput(source, vendor); }
    });
    private final HomeGameActions gameActions = new HomeGameActions(this);

    // Takes the button of transfers a closed Files page left running away again (RunningTransfers.showOn).
    private Runnable transfersButton;
    private final Runnable settle = () -> {
        settled = true;
        reloadNow();
    };
    private final Runnable stopWaiting = () -> feed.stopWaiting();

    public ConsoleHomeActivity() {
        super("console-home", "Home", RESUME_REFRESH_MS);
    }

    @Override
    void onGameAdded() {
        super.onGameAdded();
        // A form change waited for the add.
        followFormSoon();
    }

    @Override
    void onPairingChanged() {
        notices.pairingWatch.refreshSoon();
        if (shown) notices.pairingWatch.poll(feed.hosts());
    }

    /** A pairing, a wake or a game being added keeps this screen until it is done; it then follows the form. */
    @Override
    protected boolean holdsForm() {
        return hostActions.isPairing() || hostActions.isWaking() || hostActions.isShowingError() || wake.isWaiting()
                || !adding.isEmpty();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null) {
            com.limelight.files.FileShareIntents.releaseStaleGrants(this, com.limelight.files.RunningTransfers.activeGrantUris());
        }
        // Once per phone and app version; a task brought back with Home in front never creates the PC list, which asks too.
        DecoderBenchmark.runIfNeeded(this);
        setContentView(R.layout.activity_console_home);
        UiHelper.notifyNewRootView(this);

        TopAppBar.configure(this, R.id.console_toolbar, getString(R.string.console_title), 0);
        ShellBar.install(this, ShellBar.Destination.HOME);
        ShellBar.installBack(this, ShellBar.Destination.HOME);
        getOnBackPressedDispatcher().addCallback(this, gameActions.unmarkBack);

        loading = findViewById(R.id.console_loading);
        empty = findViewById(R.id.console_empty);
        findViewById(R.id.console_empty_hosts).setOnClickListener(v -> gameActions.openHosts());

        list = findViewById(R.id.console_list);
        // A RecyclerView makes itself focusable in touch mode whatever its layout says. A finger that ends key navigation then
        // hands the keys' focus to the list, which gives it to the first shelf strip below Play; that shelf's snap starts a
        // scroll, and the list takes the finger's down to stop it, so the tap never reached Play. Keys still focus the list.
        list.setFocusableInTouchMode(false);
        feed = new HostFeed(this, this);
        notices = new HomeNotices(this, list, () -> chrome, this::showWaitingToPair);
        ConsoleHomeAdapter.Listener listener = gameActions.cardListener();
        view = HomeView.read(PreferenceManager.getDefaultSharedPreferences(this), isTelevision());
        if (view.layout == HomeView.Layout.ROWS) {
            focus.setUpShelves(listener);
        } else {
            focus.setUpGrid(listener);
        }
        chrome = new HomeChrome(this, list, view.layout == HomeView.Layout.ROWS);
        setUpCapsule(findViewById(R.id.glass_host), findViewById(R.id.home_pc));
        focus.setUpAmbience();
        viewChoice = new HomeViewChoice(this, state);
        setUpSearch(listener);
        feed.bind();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        viewChoice.save(out);
    }

    /** Search on the page where the layout has the field; a TV's opens All games. */
    private void setUpSearch(ConsoleHomeAdapter.Listener listener) {
        searchEnv = new ShelfAdapter.Env(this, covers, feed::host, listener);
        search = focus.setUpSearch(this, searchEnv, () -> model, () -> startActivity(new Intent(this, allGamesActivity())));
    }

    /** By the window's type; every layout has the backdrop now. */
    boolean isTelevision() {
        return GlassForm.of(this) == GlassForm.TELEVISION;
    }

    /** For tests and the demo's captures: the view Home shows. */
    HomeView view() {
        return view;
    }

    /** Headers take the whole row; wide cards take two columns, or the whole row when it has at most three; on a TV, where wide cards and PCs pair up at every width: four across left no room for a PC's name. */
    static int spanOf(int viewType, int columns, boolean television) { return HomeFocusManager.spanOf(viewType, columns, television); }

    /** Columns for a list this wide: about 130 dp each at the medium size, and an even number from four on so wide cards pair up. */
    static int columnsFor(int widthDp, HomeView.Size size) { return HomeFocusManager.columnsFor(widthDp, size); }

    /** TV posters across a grid this wide: as many as fit at the shelves' width times the size, at least two. */
    static int tvColumnsFor(int contentPx, int cardPx) { return HomeFocusManager.tvColumnsFor(contentPx, cardPx); }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        input.onTouch(event);
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        input.onGenericMotion(event);
        return super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return input.onKey(event) || super.dispatchKeyEvent(event);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Settings may have been changed since: the card speaks for Auto only.
        notices.show();
        ShellBar.refresh(this);
        resumeFeed();
        handler.removeCallbacks(settle);
        handler.postDelayed(settle, SETTLE_MS);
        handler.removeCallbacks(stopWaiting);
        if (feed.waiting()) {
            handler.postDelayed(stopWaiting, WAIT_LIMIT_MS);
        }
        scheduleReload();
        // However Home was opened: after pairing or from a task brought back, no PC list is under it to ask.
        UiHelper.showDecoderCrashDialog(this);
        checkForUpdates();
        transfersButton = RunningTransfers.showOn(this);
    }

    /** At most every 12 hours, a limit shared with the PC list; the offer shows only while Home is in front. */
    protected void checkForUpdates() {
        UpdateFlow.autoCheck(this, () -> shown);
    }

    @Override
    protected void onPause() {
        pauseFeed();
        if (transfersButton != null) { transfersButton.run(); transfersButton = null; }
        notices.pairingWatch.pause();
        wake.cancel();
        handler.removeCallbacks(settle);
        handler.removeCallbacks(stopWaiting);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        com.limelight.utils.Dialog.closeDialogs(this);
        if (notices != null) notices.pairingWatch.close();
        destroyFeed();
        starWorker.shutdownNow();
        if (chrome != null) chrome.destroy();
        if (ambience != null) ambience.destroy();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (recreatingForForm()) return;
        UiHelper.notifyNewRootView(this);
        focus.resetWidth();
    }

    @Override
    public void onHostsChanged() {
        // Every poll reports its PC, changed or not; only news is worth reading the library and binding the cards for.
        if (drawn.changed(feed.hosts(), feed.waiting())) {
            scheduleReload();
        }
        notices.onHostsChanged();
    }

    /** "TV wants to pair" while something waits. */
    protected void showWaitingToPair(List<PairingWatch.Waiting> waiting) {
        notices.showWaiting(waiting);
    }

    @Override
    void onNoDevice() {
        // No manager to read the PCs from; once Home stops waiting for it, it says there are none.
        if (!feed.waiting() && feed.binder() == null) {
            show(++generation, ConsoleSnapshot.empty(), HomeModel.empty(), true, true);
        }
    }

    @Override
    boolean waiting() {
        return feed.waiting();
    }

    @Override
    void onCovers(CoverLoaders covers) {
        if (ambience != null) covers.setArtListener(ambience::onArt);
        if (searchEnv != null) searchEnv.covers = covers;
        if (shelves != null) {
            shelves.setCovers(covers);
        } else {
            adapter.setCovers(covers);
        }
    }

    @Override
    void show(int mine, ConsoleSnapshot snapshot, HomeModel model, boolean noHosts, boolean done) {
        runOnUiThread(() -> {
            if (mine != generation || isFinishing() || isDestroyed()) {
                return;
            }
            shownSnapshot = snapshot;
            this.model = model;
            if (capsule != null) capsule.show(model);
            viewChoice.onModel(model);
            focus.submitKeepingFocus(model);
            if (search != null) search.onModel();
            // While a saved PC has yet to answer, an empty Home is still loading, not "No PCs yet".
            boolean waiting = model.isEmpty() && noHosts && feed.waiting();
            if (done && !waiting) {
                loading.setVisibility(View.GONE);
            }
            // "No hosts" waits until the hosts had time to answer, so it does not flash on every start.
            boolean showEmpty = model.isEmpty() && noHosts && settled && !waiting;
            empty.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
            if (search == null || !search.isOpen()) list.setVisibility(showEmpty ? View.INVISIBLE : View.VISIBLE);
            focusFirstCard(showEmpty);
        });
    }

    private void focusFirstCard(boolean emptyShown) {
        focus.focusFirstCard(emptyShown);
    }

    private void restoreFocus(ConsoleHomeAdapter.Cursor target, int attempt) {
        focus.restoreFocus(target, attempt);
    }

    /** Where the grid starts the list for the card at {@code position}, from what the list has laid out. */
    ConsoleHomeListAdapter.Reveal revealFor(int position) {
        return focus.revealFor(position);
    }

    /** A star or a hide painted from what is saved, before the reload that follows. */
    void applyModel(HomeModel next) {
        model = next;
        focus.submitKeepingFocus(next);
    }

    private void playHero(GameCard card) {
        gameActions.playHero(card);
    }

    /** For tests: what a long press on a game card opens. */
    void askFavourite(GameCard card) {
        gameActions.askFavourite(card);
    }

    /** Starts the stream; the debug demo overrides this so no stream is opened. */
    protected void play(NvApp app, ComputerDetails computer, String source) {
        ServerHelper.doStart(this, app, computer, feed.binder(), source);
    }

    /** Quits the game on its PC; {@code onComplete} runs after, on any thread. */
    protected void end(NvApp app, ComputerDetails computer, Runnable onComplete) {
        ServerHelper.doQuit(this, computer, app, feed.binder(), onComplete);
    }

    /** Closes the game on its PC and tells {@code onDone}, on any thread, whether it closed. */
    protected void close(NvApp app, ComputerDetails computer, Consumer<Boolean> onDone) {
        ServerHelper.doQuitReporting(this, computer, app, feed.binder(), onDone);
    }

    /** Wakes a PC that is away, off the UI thread; the debug demo and tests send nothing. */
    protected void sendWake(ComputerDetails computer) throws IOException {
        WakeOnLanSender.sendWolPacket(this, computer);
    }

    /** The screen an "All N" tile opens; the debug demo returns its own. */
    protected Class<? extends AllGamesActivity> allGamesActivity() {
        return AllGamesActivity.class;
    }
}
