package com.limelight.console;

import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;

/**
 * A card of Home's grid on a phone: a game's cover or wide card, a PC's card, or a line of the List layout (on TV
 * too, where a line is a poster in all but shape).
 */
final class HomeCardHolder extends CardHolder {
    /** On TV a line takes the shelves' held D-pad, the hero and X and Menu. */
    private final boolean television;

    HomeCardHolder(ShelfAdapter.Env env, View view, boolean cover, boolean television) {
        super(env, view, cover, cover ? R.id.console_cover_frame : R.id.console_thumb_frame);
        this.television = television;
    }

    void bindGame(GameCard card, boolean libraryCover) {
        bindGame(card, libraryCover, null);
    }

    /** {@code line} is said under the title instead of where the game is; null says where. */
    void bindGame(GameCard card, boolean libraryCover, String line) {
        Context context = env.context;
        if (libraryCover && env.coverHeightPx > 0) {
            ViewGroup.LayoutParams params = frame.getLayoutParams();
            if (params.height != env.coverHeightPx) {
                params.height = env.coverHeightPx;
                frame.setLayoutParams(params);
            }
        }
        // A store's part, shown when the library is grouped, has the games not installed too: in grey, as on TV.
        GameArt.bind(env.covers, env.hosts, card, image, imageText, (libraryCover || line != null) && card.notInstalled());
        title.setText(card.title);
        String where = line != null ? line : CardText.whereOf(context, card);
        subtitle.setText(where);
        boolean away = OfflineLook.allAway(card.hostUuids, env.hosts);
        // A PC that is away runs nothing now, whatever its last answer said.
        CharSequence state = bindState(card, away);
        String description = card.title;
        if (state != null) description += ", " + state;
        // A List line of an app no store owns, never played, has no second line.
        if (!where.isEmpty()) description += ", " + where;
        itemView.setContentDescription(card.favourite
                ? description + ", " + context.getString(R.string.console_favourite_description) : description);
        OfflineLook.bind(itemView, subtitle, badge, away);
        pressGame(card);
        if (libraryCover) {
            // A phone's grid has no hero to tell: only the fast run hears of focus.
            itemView.setOnFocusChangeListener((v, hasFocus) -> env.onCardFocus(null, null, v, false));
        }
        itemView.setOnKeyListener((v, keyCode, event) -> {
            if (libraryCover) env.onCardKey(keyCode, event);
            if (keyCode == KeyEvent.KEYCODE_BUTTON_X || com.limelight.ui.InputSource.isMoreKey(event)) {
                // Y, F and X open the game's options, like a long press and like a poster. Left alone, Android
                // turns a pad's Y into Space, which presses the card: the game would start (Nightjar #81).
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) env.listener.onGameMenu(card);
                return true;
            }
            if (keyCode != KeyEvent.KEYCODE_MENU) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                env.listener.onGameToggleFavourite(card);
            }
            return true;
        });
    }

    /**
     * A line of the List layout: the game as its card is, with its store and when it was last played under the title.
     * {@code shelf} is the one a TV line tells the hero it is on.
     */
    void bindLine(String shelf, String key, GameCard card) {
        // The newest any of the game's PCs says, as Recently played takes it.
        bindGame(card, false, CardText.listLine(env.context, card.storeName(), card.lastPlayed, System.currentTimeMillis() / 1000));
        if (!television) {
            return;
        }
        // On a TV a line is a poster in all but shape: the shelves' held D-pad, the hero, and X and Menu.
        listenAsPoster(shelf, new ShelfAdapter.Item(key, card, null));
    }

    void bindHost(HostCard card) {
        showHost(card);
        itemView.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) mark(false);
        });
        itemView.setOnKeyListener((v, keyCode, event) -> onHostKey(card, keyCode, event));
    }

    /** No card follows this one in its row of the grid. */
    @Override
    boolean atRowEnd() {
        int position = getBindingAdapterPosition();
        if (position == RecyclerView.NO_POSITION) {
            return false;
        }
        RecyclerView.Adapter<?> adapter = getBindingAdapter();
        if (adapter == null || position == adapter.getItemCount() - 1) {
            return true;
        }
        View parent = (View) itemView.getParent();
        if (parent instanceof RecyclerView
                && ((RecyclerView) parent).getLayoutManager() instanceof GridLayoutManager) {
            GridLayoutManager grid = (GridLayoutManager) ((RecyclerView) parent).getLayoutManager();
            GridLayoutManager.SpanSizeLookup spans = grid.getSpanSizeLookup();
            int count = grid.getSpanCount();
            return spans.getSpanIndex(position, count) + spans.getSpanSize(position) >= count;
        }
        return true;
    }
}
