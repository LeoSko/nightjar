package com.limelight.console;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Home's rows as one grid: section headers, wide cards (games to continue, hosts) and library covers.
 * Cards are focusable, so the D-pad and a controller move over them like over the library grid; ids are
 * stable, so a refresh keeps the focused card focused.
 */
final class ConsoleHomeListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    static final int HEADER = 0;
    static final int WIDE_GAME = 1;
    static final int COVER_GAME = 2;
    static final int HOST = 3;
    /** A library game as a line of the List layout: a small cover, the title, its store and when it was last played. */
    static final int LIST_GAME = 4;
    /** The shelf a TV card tells the focus listener it is on: the grid is one. */
    private static final String TV_SHELF = "home-grid";

    /**
     * How visible a section header is as it scrolls under the top of the list: opaque while most of it is in view,
     * gone once less than half is, so the foot of its letters never peeks out under the tab bar.
     */
    static float headerAlpha(int top, int bottom) {
        int height = bottom - top;
        if (height <= 0) return 1f;
        float shown = Math.max(0, Math.min(height, bottom)) / (float) height;
        return Math.max(0f, Math.min(1f, (shown - 0.5f) * 2f));
    }

    /** Fades the headers that are partly above the list's top edge; the others are left as they are. */
    static void fadeHeaders(RecyclerView list) {
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            RecyclerView.ViewHolder holder = list.getChildViewHolder(child);
            if (holder.getItemViewType() != HEADER) continue;
            float alpha = child.getTop() >= 0 ? 1f : headerAlpha(child.getTop(), child.getBottom());
            if (child.getAlpha() != alpha) child.setAlpha(alpha);
        }
    }

    private static final class Row {
        final int type;
        final String key;
        final CharSequence title;
        final GameCard game;
        final HostCard host;

        Row(int type, String key, CharSequence title, GameCard game, HostCard host) {
            this.type = type;
            this.key = key;
            this.title = title;
            this.game = game;
            this.host = host;
        }
    }

    private final Context context;
    private final List<Row> rows = new ArrayList<>();
    private final StableIds ids = new StableIds();
    /** What the cards share: on TV they are the shelves' posters and PC cards. */
    private final ShelfAdapter.Env env;
    private final boolean television;
    /** The List layout: library games are lines instead of covers. */
    private boolean listLayout;

    ConsoleHomeListAdapter(Context context, CoverLoaders covers, Function<String, ComputerDetails> hosts, ConsoleHomeAdapter.Listener listener) {
        this(context, covers, hosts, listener, false);
    }

    /** {@code television}: the cards are TV posters, which the hero names, instead of the phone's captioned covers. */
    ConsoleHomeListAdapter(Context context, CoverLoaders covers, Function<String, ComputerDetails> hosts, ConsoleHomeAdapter.Listener listener,
                           boolean television) {
        this.context = context;
        this.env = new ShelfAdapter.Env(context, covers, hosts, listener);
        this.television = television;
        setHasStableIds(true);
    }

    /** Library games as lines (the List layout) or as covers. */
    void setListLayout(boolean lines) {
        if (lines != listLayout) {
            listLayout = lines;
            notifyDataSetChanged();
        }
    }

    /** The cover loaders exist once the app's client identity is known. */
    void setCovers(CoverLoaders covers) {
        env.covers = covers;
        notifyDataSetChanged();
    }

    /** Library covers are this tall (the grid's column width times 4/3, or 3/2 for a TV poster). */
    void setCoverHeight(int px) {
        if (env.setCoverHeight(px)) notifyDataSetChanged();
    }

    /** A TV poster's width: its column's. */
    void setCardWidth(int px) {
        if (television && px != env.cardWidthPx) {
            env.cardWidthPx = px;
            notifyDataSetChanged();
        }
    }

    /** Who hears of every card that takes focus (TV Home's hero and backdrop). */
    void setFocusListener(ShelfAdapter.FocusListener listener) {
        if (television) env.focus = listener;
    }

    /** True while a key is held down along the cards, or the next one is a moment away from the last. */
    boolean isFastTravel() {
        return env.fastTravel();
    }

    /** The item a TV card binds, or null for a header or out of range. */
    ShelfAdapter.Item itemAt(int position) {
        if (position < 0 || position >= rows.size() || rows.get(position).type == HEADER) return null;
        Row row = rows.get(position);
        return new ShelfAdapter.Item(row.key, row.game, row.host);
    }

    void submit(HomeModel model) {
        submit(model, HomeView.Group.NONE);
    }

    /**
     * By store or type: the library under a heading per part, each part whole (a grid has no "All N" tile), as the
     * shelves have it; otherwise one Library part.
     */
    void submit(HomeModel model, HomeView.Group group) {
        rows.clear();
        if (!model.favourites.isEmpty()) {
            rows.add(new Row(HEADER, "header:favourites", context.getString(R.string.console_section_favourites), null, null));
            for (GameCard card : model.favourites) {
                rows.add(new Row(COVER_GAME, card.key, null, card, null));
            }
        }
        if (!model.continuePlaying.isEmpty()) {
            rows.add(new Row(HEADER, "header:continue", context.getString(R.string.console_section_continue), null, null));
            for (GameCard card : model.continuePlaying) {
                // A TV has no wide card: the hero says where the game runs.
                rows.add(new Row(television ? COVER_GAME : WIDE_GAME, card.key, null, card, null));
            }
        }
        if (group != HomeView.Group.NONE) {
            for (LibraryRow part : model.rows(group)) {
                List<GameCard> cards = model.whole(part);
                if (cards.isEmpty()) continue;
                rows.add(new Row(HEADER, "header:" + part.key, CardText.rowTitle(context, part), null, null));
                for (GameCard card : cards) {
                    rows.add(new Row(libraryType(), card.key, null, card, null));
                }
            }
        } else if (!model.library.isEmpty()) {
            rows.add(new Row(HEADER, "header:library", context.getString(R.string.console_section_library), null, null));
            for (GameCard card : model.library) {
                rows.add(new Row(libraryType(), card.key, null, card, null));
            }
        }
        if (!model.hosts.isEmpty()) {
            rows.add(new Row(HEADER, "header:hosts", context.getString(R.string.console_section_hosts), null, null));
            for (HostCard card : model.hosts) {
                rows.add(new Row(HOST, "host:" + card.uuid, null, null, card));
            }
        }
        notifyDataSetChanged();
    }

    private int libraryType() {
        return listLayout ? LIST_GAME : COVER_GAME;
    }

    int viewTypeAt(int position) {
        return rows.get(position).type;
    }

    /** Position of the first card, or -1 when there is none. */
    int firstCard() {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).type != HEADER) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The heading of the section {@code position} belongs to, or {@code position} itself for a heading. A TV brings a
     * card in from its section's start, so the title above it stays on screen (nightjar#7).
     */
    int sectionStart(int position) {
        if (rows.isEmpty()) return position;
        int at = Math.max(0, Math.min(position, rows.size() - 1));
        for (int i = at; i >= 0; i--) {
            if (rows.get(i).type == HEADER) {
                return i;
            }
        }
        return at;
    }

    /** A place to bring a card in: the position the list starts at, and its top offset in pixels. */
    static final class Reveal {
        final int position;
        final int offset;

        Reveal(int position, int offset) {
            this.position = position;
            this.offset = offset;
        }
    }

    /**
     * Whether a card {@code rowsBelowHeading} rows under its section's heading stays on screen when the list starts at
     * the heading, in a viewport this tall: the heading takes its own height and every row above the card one card
     * row's. A height or viewport that is not measured yet answers no, so the card is brought in itself rather than
     * left past the screen where it cannot take focus.
     */
    static boolean titleKeepsCardOnScreen(int rowsBelowHeading, int headingHeight, int rowHeight, int viewport) {
        if (headingHeight <= 0 || rowHeight <= 0 || viewport <= 0) return false;
        return headingHeight + (long) rowsBelowHeading * rowHeight <= viewport;
    }

    /**
     * Where bringing {@code position} in starts the list: a phone goes to the card itself; a TV to its section's
     * heading while the card stays on screen under it (nightjar#7), else to the card under an empty heading's height,
     * where it can take focus. {@code rowsBelowHeading} is the card's row distance from the heading's row.
     */
    Reveal reveal(int position, int rowsBelowHeading, int headingHeight, int rowHeight, int viewport,
            boolean television) {
        if (!television) return new Reveal(position, 0);
        if (titleKeepsCardOnScreen(rowsBelowHeading, headingHeight, rowHeight, viewport)) {
            return new Reveal(sectionStart(position), 0);
        }
        return new Reveal(position, headingHeight);
    }

    /**
     * Where focus starts: the game that runs now (in Continue playing, else anywhere), otherwise the first card.
     * The Favourites row stays first on screen either way.
     */
    int initialFocus() {
        int anywhere = -1;
        for (int i = 0; i < rows.size(); i++) {
            GameCard game = rows.get(i).game;
            if (game != null && game.badge == GameCard.Badge.RUNNING) {
                if (rows.get(i).type == WIDE_GAME) {
                    return i;
                }
                if (anywhere < 0) {
                    anywhere = i;
                }
            }
        }
        return anywhere >= 0 ? anywhere : firstCard();
    }

    /** The stable id of the card at the position, or null for a header or out of range. */
    String keyAt(int position) {
        if (position < 0 || position >= rows.size() || rows.get(position).type == HEADER) {
            return null;
        }
        return rows.get(position).key;
    }

    /** Position of the card with this stable id, or -1. */
    int positionOfKey(String key) {
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).type != HEADER && rows.get(i).key.equals(key)) {
                return i;
            }
        }
        return -1;
    }

    /** The nearest card at or before the position, else after it; -1 when there is none. */
    int nearestCard(int position) {
        for (int i = Math.min(position, rows.size() - 1); i >= 0; i--) {
            if (rows.get(i).type != HEADER) {
                return i;
            }
        }
        for (int i = Math.max(position, 0); i < rows.size(); i++) {
            if (rows.get(i).type != HEADER) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).type;
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        if (holder instanceof HomeCardHolder) {
            ((HomeCardHolder) holder).clearMark();
        } else if (holder instanceof ShelfCardHolder) {
            ((ShelfCardHolder) holder).clearMark();
        }
        super.onViewRecycled(holder);
    }

    @Override
    public long getItemId(int position) {
        return ids.of(rows.get(position).key);
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (type == LIST_GAME) {
            // The continue card's shape on a phone and a TV alike: a small cover beside two lines.
            return holder(inflater.inflate(R.layout.console_card_wide, parent, false), false);
        }
        if (television && type != HEADER) {
            boolean cover = type != HOST;
            View view = inflater.inflate(cover ? R.layout.console_card_cover : R.layout.console_card_host, parent, false);
            // A card fills its cell: one column for a poster, the span of a PC's card.
            ViewGroup.LayoutParams params = view.getLayoutParams();
            params.width = ViewGroup.LayoutParams.MATCH_PARENT;
            view.setLayoutParams(params);
            return new ShelfCardHolder(env, view, cover);
        }
        switch (type) {
            case HEADER:
                return new RecyclerView.ViewHolder(inflater.inflate(R.layout.console_section_header, parent, false)) { };
            case COVER_GAME:
                return holder(inflater.inflate(R.layout.console_card_cover, parent, false), true);
            case HOST:
                return holder(inflater.inflate(R.layout.console_card_host, parent, false), false);
            default:
                return holder(inflater.inflate(R.layout.console_card_wide, parent, false), false);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = rows.get(position);
        if (row.type == HEADER) {
            ((TextView) holder.itemView).setText(row.title);
        } else if (row.type == LIST_GAME) {
            ((HomeCardHolder) holder).bindLine(TV_SHELF, row.key, row.game);
        } else if (holder instanceof ShelfCardHolder) {
            ShelfAdapter.Item item = new ShelfAdapter.Item(row.key, row.game, row.host);
            if (row.game != null) ((ShelfCardHolder) holder).bindGame(TV_SHELF, item);
            else ((ShelfCardHolder) holder).bindHost(TV_SHELF, item);
        } else if (row.game != null) {
            ((HomeCardHolder) holder).bindGame(row.game, row.type == COVER_GAME);
        } else {
            ((HomeCardHolder) holder).bindHost(row.host);
        }
    }

    private HomeCardHolder holder(View view, boolean cover) {
        return new HomeCardHolder(env, view, cover, television);
    }
}
