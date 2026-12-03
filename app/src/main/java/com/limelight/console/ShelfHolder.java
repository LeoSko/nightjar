package com.limelight.console;

import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.ui.Motion;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One of Home's shelves on screen: its heading and its strip of cards, or a hero. */
final class ShelfHolder extends RecyclerView.ViewHolder {
    private final ShelfKit kit;
    final TextView title;
    final RecyclerView cards;
    final ShelfAdapter adapter;
    final ShelfLayoutManager layout;
    /** A hero's own views; null on a row. */
    final HomeHeroViews hero;
    final TextView count;
    final View more;
    final View head;
    String key;

    /** {@code fastTravel}: a key is held along the cards; {@code onMiddle}: the phone's carousel has a new middle. */
    ShelfHolder(View view, int type, ShelfKit kit, BooleanSupplier fastTravel, Consumer<GameCard> onMiddle) {
        super(view);
        this.kit = kit;
        title = view.findViewById(R.id.shelf_title);
        cards = view.findViewById(R.id.shelf_cards);
        count = view.findViewById(R.id.shelf_count);
        more = view.findViewById(R.id.shelf_more);
        head = view.findViewById(R.id.shelf_head);
        // Moving down into a shelf announces it by its name.
        title.setLabelFor(R.id.shelf_cards);
        adapter = type == ShelfCursors.HERO_PHONE ? new ShelfAdapter(kit.heroEnv, ShelfAdapter.HERO_COVER)
                : type == ShelfCursors.HERO_WIDE ? new ShelfAdapter(kit.panelEnv, ShelfAdapter.ROW_GAME) : new ShelfAdapter(kit.env);
        layout = new ShelfLayoutManager(view.getContext(), type == ShelfCursors.HERO_WIDE ? LinearLayoutManager.VERTICAL : LinearLayoutManager.HORIZONTAL,
                () -> fastTravel.getAsBoolean() || Motion.reduced(view.getContext()));
        layout.setRecycleChildrenOnDetach(true);
        layout.setItemPrefetchEnabled(true);
        cards.setLayoutManager(layout);
        // As Home's list: a finger leaves the keys' focus nowhere, never on a strip whose shelf would scroll under the tap.
        cards.setFocusableInTouchMode(false);
        if (type == ShelfCursors.HERO_WIDE) cards.addItemDecoration(new HomeHeroViews.PanelLines(view.getContext()));
        hero = type == ShelfCursors.HERO_PHONE ? HomeHeroViews.phone(view, cards, layout, adapter, kit.listener, onMiddle)
                : type == ShelfCursors.HERO_WIDE ? HomeHeroViews.wide(view, kit.env.context, kit.listener, () -> kit.heroEnv.covers, kit.env.hosts) : null;
        if (type == ShelfCursors.ROW && kit.form == com.limelight.ui.GlassForm.HANDHELD) {
            android.content.res.Resources res = view.getResources();
            head.setPaddingRelative(res.getDimensionPixelSize(R.dimen.space_xl), 0, head.getPaddingEnd(), 0);
            head.setMinimumHeight(res.getDimensionPixelSize(R.dimen.home_head_handheld));
            cards.setPaddingRelative(res.getDimensionPixelSize(R.dimen.glass_edge), 0, cards.getPaddingEnd(), 0);
        }
        if (type == ShelfCursors.ROW && kit.form == com.limelight.ui.GlassForm.TELEVISION) {
            // The focused cover grows by a tenth of its height and wears a ring: its heading must stay clear of that.
            android.content.res.Resources res = view.getResources();
            head.setMinimumHeight(res.getDimensionPixelSize(R.dimen.home_head_tv));
            head.setPaddingRelative(head.getPaddingStart(), res.getDimensionPixelSize(R.dimen.home_head_tv_drop), head.getPaddingEnd(), 0);
        }
        cards.setAdapter(adapter);
        cards.setRecycledViewPool(kit.pool);
        cards.setItemAnimator(null);
        cards.setItemViewCacheSize(4);
    }

    /** The heading's count and chevron. */
    void bindHead(ShelfCursors.Shelf shelf) {
        if (count == null) return;
        count.setText(shelf.count > 0 ? String.format(java.util.Locale.getDefault(), "%d", shelf.count) : null);
        more.setVisibility(shelf.filter != null ? View.VISIBLE : View.GONE);
        if (shelf.filter != null) {
            head.setOnClickListener(v -> kit.listener.onAllGames(shelf.filter));
            head.setContentDescription(kit.env.context.getResources().getQuantityString(R.plurals.console_all_tile_description,
                    shelf.count, shelf.title, shelf.count));
        } else {
            head.setOnClickListener(null);
            head.setClickable(false);
            head.setContentDescription(null);
        }
    }
}
