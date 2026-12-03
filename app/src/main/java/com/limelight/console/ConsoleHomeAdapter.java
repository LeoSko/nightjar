package com.limelight.console;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Home's shelves, one row each: games to continue, favourites, the library's rows (see {@link HomeModel#rows}) and the PCs. A shelf scrolls sideways on its own
 * (see {@link ShelfAdapter}); the list of shelves scrolls up and down and snaps the focused shelf to its top. Each shelf
 * remembers the card that had focus last, so a key up or down returns to it; a shelf not seen before takes the card nearest
 * the one focus came from. Cards are found again across a refresh by their stable keys.
 */
final class ConsoleHomeAdapter extends ShelfCursors {
    interface Listener {
        void onGame(GameCard card);

        /** A long press (or the D-pad centre held), X or Menu on a game card (on a phone's Home, Menu stars it instead). */
        void onGameMenu(GameCard card);

        /** The Menu key on a game card of a phone's Home: star or unstar it at once. */
        void onGameToggleFavourite(GameCard card);

        void onHost(HostCard card);

        /** The three dots, a long press, Menu, X or a right-click on a host card: that PC's options. */
        void onHostOptions(HostCard card);

        /** A row's "All N" tile: All games under that row's filter. */
        default void onAllGames(String filter) {
        }

        /** The hero's Play: starts or resumes the game, or opens its page where that has to happen first. */
        default void onHeroPlay(GameCard card) {
        }

        /** The hero's Quit game. */
        default void onHeroQuit(GameCard card) {
        }

        /** The hero shows this game now: the ambient follows it. */
        default void onHeroShown(GameCard card) {
        }

        /** What Go on the hero's Play or Favourite says while it has focus; null when neither has it any more. */
        default void onHeroFocus(CharSequence go) {
        }

        /** Called when a card's three-dots action becomes marked or unmarked; {@code clear} unmarks it. */
        default void onHostMoreMark(Object owner, Runnable clear) {
        }
    }

    private final ShelfKit kit;
    private final ShelfAdapter.Env env;
    /** Where each shelf is scrolled to. */
    private final Map<String, int[]> scrolled = new HashMap<>();
    /** The shelves on screen now: their places are written down before a new list of shelves takes them over. */
    private final java.util.Set<ShelfHolder> attached = new java.util.HashSet<>();
    private ShelfAdapter.FocusListener focusListener;
    private boolean television;
    private HomeView.Group group = HomeView.Group.STORE;
    private float cardScale = 1f;
    /** A phone's and a handheld's Home open on a hero; a TV's hero is the focused card's. */
    private boolean heroes;
    private final Listener listener;
    private HomeHero hero;
    /** The game the hero shows, kept across a refresh. */
    private String heroKey;
    /** The game that led the hero's list at the last refresh. */
    private String heroLead;

    ConsoleHomeAdapter(Context context, CoverLoaders covers, Function<String, ComputerDetails> hosts, Listener listener) {
        this.listener = listener;
        kit = new ShelfKit(context, covers, hosts, listener, new HeroCards());
        env = kit.env;
        env.focus = (shelf, item, card) -> {
            remembered.put(shelf, item.key);
            if (focusListener != null) focusListener.onCardFocus(shelf, item, card);
        };
        setHasStableIds(true);
    }

    /** Who hears of every card that takes focus (Home's hero and backdrop). */
    void setFocusListener(ShelfAdapter.FocusListener listener) {
        this.focusListener = listener;
        // The hero's own cards tell the hints, not the ambient: the hero's game keeps it.
        ShelfAdapter.FocusListener hero = (shelf, item, card) -> {
            remembered.put(shelf, item.key);
            if (focusListener != null) focusListener.onCardFocus(HomeHero.SHELF, item, card);
        };
        kit.heroEnv.focus = hero;
        kit.panelEnv.focus = hero;
    }

    /** Whether Home opens on a hero. */
    void setHeroes(boolean heroes) {
        this.heroes = heroes;
    }

    /** The game the hero shows, or null with no hero. */
    ShelfAdapter.Item heroItem() {
        if (hero == null) return null;
        GameCard card = hero.games.get(hero.indexOf(heroKey));
        return new ShelfAdapter.Item(card.key, card, null);
    }

    /** The hero's Play, when the hero is laid out. */
    View heroPlay(RecyclerView list) {
        if (hero == null) return null;
        RecyclerView.ViewHolder holder = list.findViewHolderForAdapterPosition(0);
        return holder == null ? null : holder.itemView.findViewById(R.id.hero_play);
    }

    /** A press on a card of the hero: a neighbour comes to the middle, a line of the panel comes to the hero. */
    private final class HeroCards implements Listener {
        @Override public void onGame(GameCard card) {
            if (hero == null) return;
            if (card.key.equals(heroItem().key)) {
                listener.onGame(card);
                return;
            }
            showHero(card);
        }

        @Override public void onGameMenu(GameCard card) {
            listener.onGameMenu(card);
        }

        @Override public void onGameToggleFavourite(GameCard card) {
            listener.onGameToggleFavourite(card);
        }

        @Override public void onHost(HostCard card) {
            listener.onHost(card);
        }

        @Override public void onHostOptions(HostCard card) {
            listener.onHostOptions(card);
        }
    }

    /** The holder of the hero, told by the phone's carousel or the panel's press. */
    private ShelfHolder heroHolder;

    private void showHero(GameCard card) {
        heroKey = card.key;
        listener.onHeroShown(card);
        if (kit.form != com.limelight.ui.GlassForm.PHONE) {
            // The game that came to the hero leaves the panel, the one it replaces takes its place.
            for (Shelf shelf : shelves) {
                if (!HomeHero.SHELF.equals(shelf.key)) continue;
                shelf.items = items(panelCards(hero, card));
                shelf.hero = card;
                if (heroHolder != null) heroHolder.adapter.setItems(shelf.key, shelf.items);
            }
        }
        if (heroHolder == null || heroHolder.hero == null) return;
        heroHolder.hero.show(hero, heroKey, true);
    }

    /** The panel beside a wide hero: the others of its games. The library lends a hero no panel. */
    static List<GameCard> panelCards(HomeHero hero, GameCard shown) {
        if (hero.source == HomeHero.Source.LIBRARY) return new ArrayList<>();
        List<GameCard> cards = new ArrayList<>(hero.games);
        cards.remove(shown);
        return cards;
    }

    /** True on TV: posters are 2:3, on a phone covers are 4/3. */
    void setTelevision(boolean television) {
        this.television = television;
        setCardScale(cardScale);
    }

    /** A game card's width against the usual one ({@link HomeView.Size}); the cover's height follows. */
    void setCardScale(float scale) {
        cardScale = scale;
        boolean handheld = com.limelight.ui.GlassForm.of(env.context) == com.limelight.ui.GlassForm.HANDHELD;
        int usual = env.context.getResources().getDimensionPixelSize(handheld ? R.dimen.shelf_card_width_handheld : R.dimen.shelf_card_width);
        // The usual size keeps the shelves' own width, as before the size could be chosen.
        env.cardWidthPx = scale == 1f && !handheld ? 0 : Math.round(usual * scale);
        setCoverHeight(ShelfAdapter.coverHeight(env.context, television, env.cardWidthPx > 0 ? env.cardWidthPx : usual));
    }

    /** A row per store, the games apart from the apps, or the library as one row ({@link HomeModel#rows(HomeView.Group)}). */
    void setGroup(HomeView.Group group) {
        this.group = group;
    }

    /** The cover loaders exist once the app's client identity is known. */
    void setCovers(CoverLoaders covers) {
        kit.setCovers(covers);
        notifyDataSetChanged();
    }

    /** True while a key is held down along the cards, or the next one is a moment away from the last. */
    boolean isFastTravel() {
        return env.fastTravel();
    }

    /** Library covers are this tall (a phone's cover 4/3, a TV poster 3/2). */
    void setCoverHeight(int px) {
        if (env.setCoverHeight(px)) notifyDataSetChanged();
    }

    void submit(HomeModel model) {
        for (ShelfHolder holder : attached) saveScroll(holder);
        shelves.clear();
        hero = heroes ? HomeHero.pick(model, group) : null;
        if (hero != null) addHero();
        if (hero == null) addGames("continue", R.string.console_section_continue, model.continuePlaying);
        // The hero holds the favourites when nothing is to continue: not twice on one screen.
        if (hero == null || hero.source != HomeHero.Source.FAVOURITES) addGames("favourites", R.string.console_section_favourites, model.favourites);
        // The library's rows: Recently played, one per store (largest first), Other apps, the games not added; by
        // type, Games and Other apps; or, ungrouped, the library in one row.
        for (LibraryRow row : model.rows(group)) {
            List<ShelfAdapter.Item> items = items(row.cards);
            if (row.hasMore()) items.add(ShelfAdapter.Item.allOf(row));
            Shelf shelf = new Shelf(row.key, CardText.rowTitle(env.context, row), items);
            shelf.count = row.total;
            if (kit.form == com.limelight.ui.GlassForm.PHONE) shelf.filter = row.filter;
            shelves.add(shelf);
        }
        if (!model.hosts.isEmpty()) {
            List<ShelfAdapter.Item> items = new ArrayList<>();
            for (HostCard card : model.hosts) {
                items.add(new ShelfAdapter.Item("host:" + card.uuid, null, card));
            }
            shelves.add(new Shelf("shelf:hosts", env.context.getString(R.string.console_section_hosts), items));
        }
        notifyDataSetChanged();
    }

    private void addGames(String name, @StringRes int title, List<GameCard> cards) {
        if (cards.isEmpty()) return;
        Shelf shelf = new Shelf("shelf:" + name, env.context.getString(title), items(cards));
        shelf.count = cards.size();
        shelves.add(shelf);
    }

    private void addHero() {
        GameCard shown = hero.games.get(hero.indexOf(hero.shownAfterRefresh(heroKey, heroLead)));
        heroKey = shown.key;
        heroLead = hero.games.get(0).key;
        boolean phone = kit.form == com.limelight.ui.GlassForm.PHONE;
        // The handheld shows its game large and the others beside it.
        List<GameCard> cards = phone ? new ArrayList<>(hero.games) : panelCards(hero, shown);
        Shelf shelf = new Shelf(HomeHero.SHELF, env.context.getString(hero.source == HomeHero.Source.FAVOURITES
                ? R.string.console_section_favourites : R.string.console_section_continue), items(cards));
        shelf.type = phone ? HERO_PHONE : HERO_WIDE;
        shelf.hero = shown;
        shelves.add(shelf);
    }

    private static List<ShelfAdapter.Item> items(List<GameCard> cards) {
        List<ShelfAdapter.Item> items = new ArrayList<>(cards.size() + 1);
        for (GameCard card : cards) {
            items.add(new ShelfAdapter.Item(card.key, card, null));
        }
        return items;
    }

    /** Every shelf starts at its first card again. */
    void forgetScroll() {
        scrolled.clear();
        for (ShelfHolder holder : attached) {
            if (holder.hero == null) holder.layout.scrollToPosition(0);
        }
    }

    @NonNull
    @Override
    public ShelfHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        int layout = type == HERO_PHONE ? R.layout.console_hero_phone : type == HERO_WIDE ? R.layout.console_hero_wide : R.layout.console_shelf;
        View view = LayoutInflater.from(parent.getContext()).inflate(layout, parent, false);
        return new ShelfHolder(view, type, kit, this::isFastTravel, this::onCarouselMiddle);
    }

    @Override
    public void onBindViewHolder(@NonNull ShelfHolder holder, int position) {
        Shelf shelf = shelves.get(position);
        // A holder that still shows this shelf (a refresh, a poll, a return from the game page) is where its user left it.
        // Only a holder that takes up a different shelf is put where that shelf was left.
        boolean moved = !shelf.key.equals(holder.key);
        if (moved) saveScroll(holder);
        holder.key = shelf.key;
        holder.title.setText(shelf.title);
        holder.cards.setContentDescription(shelf.title);
        holder.adapter.setItems(shelf.key, shelf.items);
        if (holder.hero != null) {
            heroHolder = holder;
            holder.hero.show(hero, heroKey, false);
            return;
        }
        holder.bindHead(shelf);
        if (!moved) return;
        int[] at = scrolled.get(shelf.key);
        if (at != null && at[0] < shelf.items.size()) holder.layout.scrollToPositionWithOffset(at[0], at[1]);
        else holder.layout.scrollToPositionWithOffset(0, 0);
    }

    @Override
    public void onViewRecycled(@NonNull ShelfHolder holder) {
        saveScroll(holder);
        holder.key = null;
    }

    @Override
    public void onViewAttachedToWindow(@NonNull ShelfHolder holder) {
        attached.add(holder);
    }

    @Override
    public void onViewDetachedFromWindow(@NonNull ShelfHolder holder) {
        saveScroll(holder);
        attached.remove(holder);
    }

    private void saveScroll(ShelfHolder holder) {
        // The hero stands by its game, not by a scroll offset.
        if (holder.key == null || holder.hero != null) return;
        int first = holder.layout.findFirstVisibleItemPosition();
        View view = first < 0 ? null : holder.layout.findViewByPosition(first);
        if (view != null) scrolled.put(holder.key, new int[]{first, view.getLeft() - holder.cards.getPaddingLeft()});
    }

    /** The middle of the carousel changed under a finger or a key. */
    private void onCarouselMiddle(GameCard card) {
        heroKey = card.key;
    }
}
