package com.limelight.console;

import android.content.Context;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.ui.FastTravel;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The cards of one Home shelf: games as covers (posters on TV), hosts as wide cards. Every shelf has its own adapter and
 * they all share one {@link Env} and one view pool, so a card scrolled off one shelf serves the next.
 */
final class ShelfAdapter extends RecyclerView.Adapter<ShelfCardHolder> {
    static final int COVER_GAME = 0;
    static final int HOST = 1;
    static final int ALL_TILE = 2;
    /** The carousel's large cover, no caption. */
    static final int HERO_COVER = 3;
    /** A line of the hero's Continue panel. */
    static final int ROW_GAME = 4;

    /** One card of a shelf: a game, a host or a row's "All N" tile, found again across a refresh by its stable key. */
    static final class Item {
        final String key;
        final GameCard game;
        final HostCard host;
        /** The row an "All N" tile opens in All games; null on other cards. */
        final LibraryRow all;

        Item(String key, GameCard game, HostCard host) {
            this(key, game, host, null);
        }

        private Item(String key, GameCard game, HostCard host, LibraryRow all) {
            this.key = key;
            this.game = game;
            this.host = host;
            this.all = all;
        }

        /** The tile that ends a row with more games than it shows. */
        static Item allOf(LibraryRow row) {
            return new Item("all:" + row.key, null, null, row);
        }

        int type() {
            return game != null ? COVER_GAME : host != null ? HOST : ALL_TILE;
        }
    }

    /** What a shelf tells Home when one of its cards takes focus. */
    interface FocusListener {
        void onCardFocus(String shelf, Item item, View card);
    }

    /** What every shelf shares. */
    static final class Env {
        final Context context;
        final Function<String, ComputerDetails> hosts;
        final ConsoleHomeAdapter.Listener listener;
        /** Tells a held D-pad key from a press, so a run across the covers does not queue a focus tween per card. */
        final FastTravel travel = new FastTravel();
        CoverLoaders covers;
        int coverHeightPx;
        /** A game card's width where a grid sets it (All games); 0 keeps a shelf's width. */
        int cardWidthPx;
        FocusListener focus;
        /** The covers that step back while one has focus. */
        final com.limelight.ui.CoverCard.Group coverGroup = new com.limelight.ui.CoverCard.Group();
        /** A game's second line where a shelf says something else than where it is; null keeps that. */
        Function<GameCard, CharSequence> line;
        /** On a handheld covers go without a caption: their art carries the title, as in the app grid. */
        final boolean captions;

        Env(Context context, CoverLoaders covers, Function<String, ComputerDetails> hosts, ConsoleHomeAdapter.Listener listener) {
            this.context = context;
            captions = com.limelight.ui.GlassForm.of(context) != com.limelight.ui.GlassForm.HANDHELD;
            this.covers = covers;
            this.hosts = hosts;
            this.listener = listener;
        }

        /** Sets the covers' height; true when it changed. */
        boolean setCoverHeight(int px) {
            if (px == coverHeightPx) return false;
            coverHeightPx = px;
            return true;
        }

        /** True while a key is held down along the cards, or the next one is a moment away from the last. */
        boolean fastTravel() {
            return travel.isActive(SystemClock.uptimeMillis());
        }

        /**
         * A card took or lost focus. Its own focus tween is skipped while a key is held: the new card is focused at once,
         * the old at rest. {@link #focus} hears of a card that took focus.
         */
        void onCardFocus(String shelf, Item item, View card, boolean hasFocus) {
            if (fastTravel()) {
                // Focus changes before the card's drawable state does; settle the state it is moving to.
                card.refreshDrawableState();
                FastTravel.settle(card);
            }
            if (hasFocus && focus != null) focus.onCardFocus(shelf, item, card);
        }

        /** A key on a card: a D-pad press is a move of the fast run. */
        void onCardKey(int keyCode, KeyEvent event) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && (keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_UP
                    || keyCode == KeyEvent.KEYCODE_DPAD_DOWN)) {
                travel.onMove(event.getRepeatCount(), SystemClock.uptimeMillis());
            }
        }

    }

    private final Env env;
    private String shelf = "";
    private List<Item> items = new ArrayList<>();
    private final StableIds ids = new StableIds();
    /** The view type of this shelf's games. */
    private final int gameType;

    ShelfAdapter(Env env) {
        this(env, COVER_GAME);
    }

    ShelfAdapter(Env env, int gameType) {
        this.env = env;
        this.gameType = gameType;
        setHasStableIds(true);
    }

    void setItems(String shelf, List<Item> next) {
        this.shelf = shelf;
        items = next;
        notifyDataSetChanged();
    }

    Item item(int position) {
        return position >= 0 && position < items.size() ? items.get(position) : null;
    }

    int positionOfKey(String key) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).key.equals(key)) return i;
        }
        return -1;
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    @Override
    public int getItemViewType(int position) {
        Item item = items.get(position);
        return item.game != null ? gameType : item.type();
    }

    @Override
    public long getItemId(int position) {
        return ids.of(items.get(position).key);
    }

    @NonNull
    @Override
    public ShelfCardHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        boolean cover = type == COVER_GAME || type == HERO_COVER || type == ROW_GAME;
        int layout = type == COVER_GAME ? R.layout.console_card_cover : type == HERO_COVER ? R.layout.console_card_hero
                : type == ROW_GAME ? R.layout.console_card_row : type == ALL_TILE ? R.layout.console_card_all : R.layout.console_card_host;
        View view = inflater.inflate(layout, parent, false);
        if (type == ROW_GAME) return new ShelfCardHolder(env, view, true, false);
        if (type == HERO_COVER) {
            float density = view.getResources().getDisplayMetrics().density;
            ((com.limelight.ui.CoverCard) view).setShadow(60 * density, 26 * density);
        }
        int width = type != HOST && env.cardWidthPx > 0 ? env.cardWidthPx
                : view.getResources().getDimensionPixelSize(type == HOST ? R.dimen.shelf_host_width : R.dimen.shelf_card_width);
        // A card's width includes its inset: a phone card's margin (the TV poster draws its inset as padding) stays
        // inside the width, so cards keep their gap instead of touching (All games on a phone had none).
        RecyclerView.LayoutParams params = view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                ? new RecyclerView.LayoutParams((ViewGroup.MarginLayoutParams) view.getLayoutParams())
                : new RecyclerView.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.width = innerWidth(width, params);
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        view.setLayoutParams(params);
        ShelfCardHolder holder = new ShelfCardHolder(env, view, cover, type == ALL_TILE);
        if (type == COVER_GAME && view instanceof com.limelight.ui.CoverCard) {
            ((com.limelight.ui.CoverCard) view).setLift(() -> liftAt(view, holder.getBindingAdapterPosition()));
        }
        return holder;
    }

    /**
     * Which side a shelf's card keeps still when focus lifts it. The first card rests on the row's start margin and the last,
     * in a row longer than the screen, on its end margin: each lifts away from its margin, so the focus ring stays on the
     * margin instead of reaching toward the screen's edge. The cards between them lift about their middle.
     */
    int liftAt(View card, int position) {
        if (position == 0) return com.limelight.ui.CoverCard.LIFT_FROM_START;
        if (position < 0 || position != items.size() - 1 || !(card.getParent() instanceof RecyclerView)) {
            return com.limelight.ui.CoverCard.LIFT_MIDDLE;
        }
        RecyclerView row = (RecyclerView) card.getParent();
        return row.computeHorizontalScrollRange() > row.computeHorizontalScrollExtent()
                ? com.limelight.ui.CoverCard.LIFT_FROM_END : com.limelight.ui.CoverCard.LIFT_MIDDLE;
    }

    @Override
    public void onBindViewHolder(@NonNull ShelfCardHolder holder, int position) {
        Item item = items.get(position);
        if (item.game != null) holder.bindGame(shelf, item);
        else if (item.all != null) holder.bindAll(shelf, item);
        else holder.bindHost(shelf, item);
    }

    @Override
    public void onViewRecycled(@NonNull ShelfCardHolder holder) {
        holder.clearMark();
        super.onViewRecycled(holder);
    }

    /** The height of a cover: its card's width less the inset on both sides, times 3/2 for a TV poster, 4/3 on a phone. */
    static int coverHeight(Context context, boolean television) {
        return coverHeight(context, television, context.getResources().getDimensionPixelSize(R.dimen.shelf_card_width));
    }

    /** The same for a card of the given width. */
    static int coverHeight(Context context, boolean television, int cardWidthPx) {
        int inset = context.getResources().getDimensionPixelSize(R.dimen.cover_inset);
        int width = cardWidthPx - 2 * inset;
        return Math.max(1, width * 3 / 2);
    }

    /** A card's width without its side margins, so the margins stay inside the slot it was given. */
    static int innerWidth(int slotPx, ViewGroup.LayoutParams params) {
        if (!(params instanceof ViewGroup.MarginLayoutParams)) return slotPx;
        ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) params;
        return Math.max(0, slotPx - margins.leftMargin - margins.rightMargin);
    }
}
