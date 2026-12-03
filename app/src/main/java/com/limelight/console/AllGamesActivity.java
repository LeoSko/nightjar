package com.limelight.console;

import android.content.res.Configuration;
import android.graphics.Rect;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.nativeapi.ConsoleSnapshot;
import com.limelight.ui.GlassForm;
import com.limelight.ui.ShellBar;
import com.limelight.ui.TopAppBar;
import com.limelight.utils.UiHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * All games: every game of the paired hosts as one poster grid, under a filter for each source the library has (All,
 * Installed, each store, Other apps, Not added). A row's "All N" tile on Home opens it under that row's filter. It
 * paints what is saved first and refreshes from the hosts once each time it comes to the front.
 */
public class AllGamesActivity extends LibraryActivity {
    /** The filter to start under: {@link LibraryFilter#ALL}, "store:steam", ... */
    public static final String EXTRA_FILTER = "filter";
    static final int MAX_COLUMNS = 6;
    /** How far a focused TV poster's glow reaches past its 24 dp bleed: the grid's frame keeps that much room. */
    static final int GLOW_ROOM_DP = 40;
    /** A TV's safe edge, the usual overscan margin: this share of the screen's height in from its bottom. */
    static final float SAFE_EDGE = 0.05f;
    /** The room a focused TV row keeps between its glow and the frame's bottom. */
    static final int FIT_ROOM_DP = 4;
    private static final String SHELF = "all-games";
    private static final String STATE_QUERY = "query";
    private static final long RESUME_REFRESH_MS = 500L;

    private ShelfAdapter.Env env;
    private ShelfAdapter adapter;
    private GridLayoutManager grid;
    private AllGamesTvFrame tvFrame;
    private AllGamesSearchBar searchBar;
    private AllGamesFactFilter factFilter;
    private RecyclerView list;
    private LinearLayout filterRow;
    private View empty;
    private TextView focusMeta;
    private TextView focusTitle;
    private String filter = LibraryFilter.ALL;
    private AllGamesChips chips;
    private final AllGamesMenu menu = new AllGamesMenu(this);
    private boolean loaded;
    private boolean focusPending = true;
    /** The card that has focus last, by key and place; a bind keeps focus on it even before the grid lays out. */
    private String focusedKey;
    private int focusedAt = -1;
    /** Each focus request outdates the ones still posted. */
    private int focusTicket;
    private View topRow;
    private View tools;

    public AllGamesActivity() {
        super("all-games", "All games", RESUME_REFRESH_MS);
        view = HomeView.defaults(false);
    }

    /** The PC capsule's pairing, wake or error dialog holds the page in its form until it closes. */
    @Override
    protected boolean holdsForm() {
        return hostActions.isPairing() || hostActions.isWaking() || hostActions.isShowingError();
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String requested = state != null ? state.getString(EXTRA_FILTER) : getIntent().getStringExtra(EXTRA_FILTER);
        if (requested != null) filter = requested;
        setContentView(R.layout.activity_all_games);
        UiHelper.notifyNewRootView(this);
        view = HomeView.read(PreferenceManager.getDefaultSharedPreferences(this), isTelevision());

        TopAppBar.configure(this, R.id.all_games_toolbar, getString(R.string.console_all_games_title), 0);
        // All games belongs to Home: Home in the bar is the page it came from, so it closes this one.
        ShellBar.install(this, ShellBar.Destination.HOME);
        findViewById(R.id.shell_home).setOnClickListener(v -> finish());
        setUpTopRow();

        loading = findViewById(R.id.all_games_loading);
        empty = findViewById(R.id.all_games_empty);
        filterRow = findViewById(R.id.all_games_filters);
        focusMeta = findViewById(R.id.all_games_focus_meta);
        focusTitle = findViewById(R.id.all_games_focus_title);
        list = findViewById(R.id.all_games_grid);

        feed = new HostFeed(this, this);
        env = new ShelfAdapter.Env(this, null, feed::host, new ConsoleHomeAdapter.Listener() {
            @Override public void onGame(GameCard card) { GameOpener.open(opener, worker, card); }
            @Override public void onGameMenu(GameCard card) { menu.ask(card); }
            @Override public void onGameToggleFavourite(GameCard card) { menu.setFavourite(card, !card.favourite); }
            @Override public void onHost(HostCard card) { }
            @Override public void onHostOptions(HostCard card) { }
        });
        env.coverHeightPx = ShelfAdapter.coverHeight(this, isTelevision());
        env.focus = (shelf, item, card) -> {
            focusedKey = item.key;
            focusedAt = adapter.positionOfKey(item.key);
            showFocused(item.game);
        };
        adapter = new ShelfAdapter(env);
        grid = new GridLayoutManager(this, MAX_COLUMNS) {
            // A focused row scrolled to the frame's very top stood in the focus line, its title over the poster and its glow
            // cut square: scrolling a card into view keeps the room the first row has above it.
            @Override
            public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                         @NonNull Rect rect, boolean immediate,
                                                         boolean focusedChildVisible) {
                Rect withRoom = new Rect(rect);
                int roomAbove = tvFrame == null ? 0 : tvFrame.roomAbove();
                if (roomAbove > 0) withRoom.top = Math.min(rect.top, 0) - roomAbove;
                return super.requestChildRectangleOnScreen(parent, child, withRoom, immediate, focusedChildVisible);
            }
        };
        list.setLayoutManager(grid);
        list.setItemAnimator(null);
        list.setAdapter(adapter);
        tvFrame = new AllGamesTvFrame(this, isTelevision(), list, grid, adapter, env);
        tvFrame.install();
        chips = new AllGamesChips(this, filterRow, this::choose);
        factFilter = new AllGamesFactFilter(this, filterRow, () -> model, () -> filter, this::bindGrid);
        setUpCapsule(findViewById(android.R.id.content), findViewById(R.id.all_games_pc));
        searchBar = new AllGamesSearchBar(this, topRow, tools, () -> focusPending = false,
                this::bindGrid, this::focusFirstMatch);
        searchBar.install(state != null ? state.getString(STATE_QUERY) : null);
        feed.bind();
    }

    /**
     * Home's top row: on a handheld and a TV the tabs in a glass capsule, then the PC capsule and Search at the row's end. A
     * phone keeps its tabs as the bar across the top, and the capsule and Search stand at the end of the title's line.
     */
    private void setUpTopRow() {
        topRow = findViewById(R.id.all_games_top_row);
        tools = findViewById(R.id.all_games_tools);
        GlassForm form = GlassForm.of(this);
        View bar = findViewById(R.id.shell_bar);
        if (form == GlassForm.PHONE) {
            ViewGroup row = (ViewGroup) topRow;
            ViewGroup glass = findViewById(R.id.all_games_tabs);
            glass.removeView(bar);
            row.removeView(glass);
            row.addView(bar, 0, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            findViewById(R.id.all_games_top_spacer).setVisibility(View.GONE);
            row.removeView(tools);
            ((ViewGroup) findViewById(R.id.all_games_title_row)).addView(tools);
            // The title's line is narrower than a TV's row: a long name leaves the title its room.
            ((TextView) tools.findViewById(R.id.home_pc_name)).setMaxWidth(
                    getResources().getDimensionPixelSize(R.dimen.glass_capsule) * 3);
            return;
        }
        HomeChrome.styleTabs(this, form);
        HomeChrome.keepRingUnclipped(bar, findViewById(R.id.shell_bar_items));
        ShellBar.linkTopRow(this, R.id.all_games_pc, R.id.all_games_search);
    }

    boolean isSearching() {
        return searchBar != null && searchBar.isSearching();
    }

    void openSearch() {
        if (searchBar != null) searchBar.open();
    }

    /** All the filter's games again, and focus back on Search. */
    void closeSearch() {
        if (searchBar != null) searchBar.close();
    }

    private boolean focusFirstMatch() {
        if (adapter.getItemCount() == 0) return false;
        focusCard(0, 0);
        return true;
    }

    private boolean isTelevision() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK)
                == Configuration.UI_MODE_TYPE_TELEVISION;
    }

    /** As many posters as fit at their narrowest, at most six: six across a TV's screen. */
    static int columnsFor(int contentWidthPx, int minCardWidthPx) {
        return Math.max(2, Math.min(MAX_COLUMNS, contentWidthPx / Math.max(1, minCardWidthPx)));
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(EXTRA_FILTER, filter);
        if (isSearching()) out.putString(STATE_QUERY, searchBar.query());
    }

    @Override
    protected void onResume() {
        super.onResume();
        ShellBar.refresh(this);
        resumeFeed();
        scheduleReload();
    }

    @Override
    protected void onPause() {
        pauseFeed();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (factFilter != null) factFilter.destroy();
        destroyFeed();
        super.onDestroy();
    }

    @Override
    public void onHostsChanged() {
        // Every poll reports its PC, changed or not; only news is worth reading the library and binding the grid for.
        if (drawn.changed(feed.hosts(), false)) scheduleReload();
    }

    @Override
    void onCovers(CoverLoaders covers) {
        env.covers = covers;
    }

    @Override
    void show(int mine, ConsoleSnapshot snapshot, HomeModel next, boolean noHosts, boolean done) {
        runOnUiThread(() -> {
            if (mine != generation || isFinishing() || isDestroyed()) return;
            model = next;
            if (done) {
                loaded = true;
                loading.setVisibility(View.INVISIBLE);
            }
            // A filter the library no longer has (the last game of a store went) falls back to All once it has loaded.
            if (loaded && !next.filters.isEmpty() && filterOf(next, filter) == null) filter = LibraryFilter.ALL;
            capsule.show(next);
            bindFilters();
            bindGrid(false);
            if (done) factFilter.loadFacts();
        });
    }

    static LibraryFilter filterOf(HomeModel model, String key) {
        for (LibraryFilter f : model.filters) {
            if (f.key.equals(key)) return f;
        }
        return null;
    }

    /** The cards a filter shows, in the order All games lists them. */
    static List<GameCard> cardsOf(HomeModel model, String filter) {
        return model.cardsUnder(filter);
    }

    /** The cards a filter shows whose titles have every word of the search, in Home's search's order; all without one. */
    static List<GameCard> cardsOf(HomeModel model, String filter, String query) {
        List<GameCard> cards = cardsOf(model, filter);
        return query.trim().isEmpty() ? cards : HomeSearch.matches(cards, query);
    }

    private void bindFilters() {
        chips.bind(model.filters, filter);
        factFilter.bindFactChips();
    }

    private void choose(String key) {
        if (key.equals(filter)) return;
        filter = key;
        bindFilters();
        bindGrid(true);
    }

    /** Shows the filter's cards; the focused card keeps focus across a refresh, a new filter starts at the top. */
    private void bindGrid(boolean newFilter) {
        // By key, not by the focused view's position: a bind that comes before the grid laid out the last one has
        // no position for it (the cached library, then a refresh that answers at once).
        String before = list.hasFocus() ? focusedKey : null;
        int at = focusedAt;
        String query = searchBar == null ? "" : searchBar.query();
        List<ShelfAdapter.Item> items = new ArrayList<>();
        for (GameCard card : factFilter.withFacts(cardsOf(model, filter, query))) {
            items.add(new ShelfAdapter.Item(card.key, card, null));
        }
        adapter.setItems(SHELF, items);
        boolean none = items.isEmpty();
        ((TextView) empty).setText(query.trim().isEmpty() ? R.string.console_all_games_empty : R.string.library_no_matches);
        empty.setVisibility(none && loaded ? View.VISIBLE : View.GONE);
        if (newFilter) {
            grid.scrollToPosition(0);
            showFocused(null);
        }
        if (before != null) {
            int target = adapter.positionOfKey(before);
            if (target < 0) target = Math.min(at, items.size() - 1);
            if (target >= 0) focusCard(target, 0);
            else focusSelectedChip();
            return;
        }
        if (focusPending && !list.isInTouchMode()) {
            if (!none) {
                focusPending = false;
                focusCard(0, 0);
            } else if (loaded) {
                focusPending = false;
                focusSelectedChip();
            }
        }
    }

    private void focusCard(int position, int attempt) {
        focusCard(position, attempt, ++focusTicket);
    }

    private void focusCard(int position, int attempt, int ticket) {
        list.post(() -> {
            if (ticket != focusTicket) return;
            RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(position);
            if (holder != null) {
                if (!holder.itemView.hasFocus()) holder.itemView.requestFocus();
                else showFocused(adapter.item(position).game);
            } else if (attempt < 3) {
                grid.scrollToPosition(position);
                focusCard(position, attempt + 1, ticket);
            }
        });
    }

    private void focusSelectedChip() {
        focusTicket++;
        chips.focusSelected();
    }

    /** The line over the grid: the focused game's store, state and host, and its title. */
    private void showFocused(GameCard card) {
        focusMeta.setText(card == null ? "" : CardText.metaOf(this, card));
        focusTitle.setText(card == null ? "" : card.title);
    }

    /** For tests: the filter shown now. */
    String filter() {
        return filter;
    }

    /** For tests and the demo's captures: the chips' row. */
    ViewGroup filterRow() {
        return filterRow;
    }
}
