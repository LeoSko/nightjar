package com.limelight.console;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;

/**
 * A card of a Home shelf, or of TV Home's grid: a game's cover (a poster on TV), a PC's card or a row's "All N" tile.
 */
final class ShelfCardHolder extends CardHolder {
    final boolean tile;
    /**
     * A TV poster's chips, all at its foot, clear of the title art at its top: the star of a favourite at the end, Not
     * installed or what adding takes at the start. The phone's cover has none of them.
     */
    final ImageView star;
    final TextView store;
    /** An "All N" tile's count, the row's name and the store's glyph. */
    final TextView allCount;
    final TextView allName;
    final ImageView allGlyph;

    ShelfCardHolder(ShelfAdapter.Env env, View view, boolean cover) {
        this(env, view, cover, false);
    }

    ShelfCardHolder(ShelfAdapter.Env env, View view, boolean cover, boolean tile) {
        super(env, view, cover, cover ? R.id.console_cover_frame : tile ? R.id.console_all_frame : R.id.console_thumb_frame);
        this.tile = tile;
        star = view.findViewById(R.id.console_star);
        store = view.findViewById(R.id.console_store);
        allCount = view.findViewById(R.id.console_all_count);
        allName = view.findViewById(R.id.console_all_name);
        allGlyph = view.findViewById(R.id.console_all_glyph);
    }

    private void setFrameHeight() {
        ViewGroup.LayoutParams card = itemView.getLayoutParams();
        if (env.cardWidthPx > 0 && card != null && card.width != ShelfAdapter.innerWidth(env.cardWidthPx, card)) {
            card.width = ShelfAdapter.innerWidth(env.cardWidthPx, card);
            itemView.setLayoutParams(card);
        }
        if (env.coverHeightPx > 0 && frame != null) {
            ViewGroup.LayoutParams params = frame.getLayoutParams();
            if (params.height != env.coverHeightPx) {
                params.height = env.coverHeightPx;
                frame.setLayoutParams(params);
            }
        }
    }

    void bindGame(String shelf, ShelfAdapter.Item item) {
        GameCard card = item.game;
        Context context = env.context;
        if (itemView instanceof com.limelight.ui.CoverCard) {
            com.limelight.ui.CoverCard cover = (com.limelight.ui.CoverCard) itemView;
            cover.setGroup(env.coverGroup);
            cover.setInstant(env::fastTravel);
            cover.reset();
        }
        setFrameHeight();
        // A grey poster: a game the host lists but has not installed.
        GameArt.bind(env.covers, env.hosts, card, image, imageText, cover && card.notInstalled());
        String where = CardText.whereOf(context, card);
        if (title != null) {
            title.setText(card.title);
            if (itemView instanceof com.limelight.ui.CoverCard) title.setVisibility(env.captions ? View.VISIBLE : View.GONE);
        }
        if (subtitle != null) subtitle.setText(env.line != null ? env.line.apply(card) : where);
        boolean away = OfflineLook.allAway(card.hostUuids, env.hosts);
        // A PC that is away runs nothing now, whatever its last answer said.
        CharSequence state = bindState(card, away);
        badge.setActivated(state != null && card.badge == GameCard.Badge.RUNNING);
        if (star != null) {
            badge.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    state != null && card.badge == GameCard.Badge.RUNNING ? R.drawable.ic_live_dot : 0, 0, 0, 0);
            star.setVisibility(card.favourite ? View.VISIBLE : View.GONE);
        }
        if (store != null) bindStore(context, card);
        itemView.setContentDescription(CardText.describe(context, card, where, state));
        OfflineLook.bind(itemView, subtitle, badge, away);
        pressGame(card);
        listenAsPoster(shelf, item);
    }

    /** The poster's foot says Not installed or what adding takes; the hero's line names the store. */
    private void bindStore(Context context, GameCard card) {
        CharSequence label = CardText.availabilityOf(context, card);
        store.setText(label);
        store.setVisibility(label == null ? View.GONE : View.VISIBLE);
    }

    void bindAll(String shelf, ShelfAdapter.Item item) {
        LibraryRow row = item.all;
        Context context = env.context;
        setFrameHeight();
        allCount.setText(String.format(java.util.Locale.getDefault(), "%d", row.total));
        allName.setText(CardText.rowTitle(context, row));
        int glyph = Stores.glyph(row.store);
        if (glyph != 0) allGlyph.setImageResource(glyph);
        allGlyph.setVisibility(glyph != 0 ? View.VISIBLE : View.GONE);
        itemView.setContentDescription(CardText.describeAll(context, row));
        itemView.setOnClickListener(v -> env.listener.onAllGames(row.filter));
        itemView.setOnLongClickListener(null);
        itemView.setLongClickable(false);
        itemView.setOnFocusChangeListener((v, hasFocus) -> env.onCardFocus(shelf, item, v, hasFocus));
        itemView.setOnKeyListener((v, keyCode, event) -> {
            env.onCardKey(keyCode, event);
            return false;
        });
    }

    void bindHost(String shelf, ShelfAdapter.Item item) {
        HostCard card = item.host;
        showHost(card);
        itemView.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) mark(false);
            else if (env.focus != null) env.focus.onCardFocus(shelf, item, v);
        });
        itemView.setOnKeyListener((v, keyCode, event) -> {
            env.onCardKey(keyCode, event);
            return onHostKey(card, keyCode, event);
        });
    }

    /** No card follows this one on its shelf. */
    @Override
    boolean atRowEnd() {
        int position = getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) {
            return false;
        }
        RecyclerView.Adapter<?> adapter = getBindingAdapter();
        return adapter == null || position >= adapter.getItemCount() - 1;
    }
}
