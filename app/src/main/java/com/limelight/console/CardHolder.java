package com.limelight.console;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;
import com.limelight.R;

/**
 * A card of Home, in a shelf or in the grid: the views every card has, and a PC's card with its three dots, which the
 * D-pad marks while the card keeps focus (as in the list of PCs).
 */
abstract class CardHolder extends RecyclerView.ViewHolder {
    final ShelfAdapter.Env env;
    final ImageView image;
    final TextView imageText;
    /** A TV poster has neither: the hero names the focused game. */
    final TextView title;
    final TextView subtitle;
    final TextView badge;
    final View frame;
    final View more;
    final boolean cover;
    /** The three dots while the D-pad has marked them; the card keeps focus. */
    private boolean marked;

    CardHolder(ShelfAdapter.Env env, View view, boolean cover, int frameId) {
        super(view);
        this.env = env;
        this.cover = cover;
        image = view.findViewById(cover ? R.id.console_cover : R.id.console_thumb);
        imageText = view.findViewById(cover ? R.id.console_cover_text : R.id.console_thumb_text);
        frame = view.findViewById(frameId);
        title = view.findViewById(R.id.console_title);
        subtitle = view.findViewById(R.id.console_subtitle);
        badge = view.findViewById(R.id.console_badge);
        more = view.findViewById(R.id.console_more);
        view.setOnHoverListener((card, event) -> {
            card.setHovered(event.getActionMasked() != android.view.MotionEvent.ACTION_HOVER_EXIT);
            return false;
        });
    }

    /** True when no card follows this one in its row, so the end direction has nowhere else to go. */
    abstract boolean atRowEnd();

    /** Running or Suspended on the badge, nothing while the game's PCs are away; what the badge says. */
    CharSequence bindState(GameCard card, boolean away) {
        CharSequence state = away ? null : CardText.stateOf(env.context, card);
        badge.setText(state);
        badge.setVisibility(state == null ? View.GONE : View.VISIBLE);
        return state;
    }

    /** A press on a game opens it, a long press (or the D-pad centre held) its options. */
    void pressGame(GameCard card) {
        itemView.setOnClickListener(v -> env.listener.onGame(card));
        itemView.setOnLongClickListener(v -> {
            env.listener.onGameMenu(card);
            return true;
        });
    }

    /**
     * A game card as a TV poster: focus tells the hero which card on {@code shelf} has it, a D-pad press is a move of
     * the fast run, and Y, F, X and Menu open the game's options (where it is starred), like a long press.
     */
    void listenAsPoster(String shelf, ShelfAdapter.Item item) {
        itemView.setOnFocusChangeListener((v, hasFocus) -> env.onCardFocus(shelf, item, v, hasFocus));
        itemView.setOnKeyListener((v, keyCode, event) -> {
            env.onCardKey(keyCode, event);
            if (keyCode != KeyEvent.KEYCODE_BUTTON_X && keyCode != KeyEvent.KEYCODE_MENU
                    && !com.limelight.ui.InputSource.isMoreKey(event)) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) env.listener.onGameMenu(item.game);
            return true;
        });
    }

    /** Shows a PC and wires its presses; the card adds its own focus and key listeners. */
    void showHost(HostCard card) {
        ConsoleHomeAdapter.Listener listener = env.listener;
        Context context = itemView.getContext();
        imageText.setVisibility(View.GONE);
        image.setImageResource(R.drawable.ic_computer);
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setImageTintList(ColorStateList.valueOf(
                MaterialColors.getColor(image, com.google.android.material.R.attr.colorOnSurfaceVariant)));
        image.setVisibility(View.VISIBLE);
        title.setText(card.name);
        String line = CardText.hostLine(context, card);
        subtitle.setText(line);
        badge.setVisibility(View.GONE);
        itemView.setContentDescription(card.name + ", " + line);
        itemView.setAlpha(card.online ? 1f : OfflineLook.DIMMED);
        itemView.setOnClickListener(v -> listener.onHost(card));
        itemView.setOnLongClickListener(v -> {
            listener.onHostOptions(card);
            return true;
        });
        // A mouse's right button.
        itemView.setOnContextClickListener(v -> {
            listener.onHostOptions(card);
            return true;
        });
        // The dots are marked by the D-pad, never a focus stop of their own (a style can make buttons focusable).
        more.setFocusable(false);
        more.setContentDescription(context.getString(R.string.library_more_for, card.name));
        more.setOnClickListener(v -> listener.onHostOptions(card));
        mark(false);
    }

    void mark(boolean next) {
        if (marked == next) {
            if (more != null) more.setHovered(next);
            return;
        }
        marked = next;
        if (more != null) more.setHovered(next);
        if (env.listener != null) env.listener.onHostMoreMark(this, next ? () -> mark(false) : null);
    }

    /**
     * Menu, X and Shift+F10 open the options at once. Toward the end of the row with nothing further
     * that way, the D-pad marks the three dots; Center opens them, the way back unmarks.
     */
    boolean onHostKey(HostCard card, int keyCode, KeyEvent event) {
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_BUTTON_X || com.limelight.ui.InputSource.isMoreKey(event)
                || (keyCode == KeyEvent.KEYCODE_F10 && event.isShiftPressed())) {
            mark(false);
            if (!down && !event.isCanceled()) {
                env.listener.onHostOptions(card);
            }
            return true;
        }
        if (!event.hasNoModifiers()) {
            return false;
        }
        boolean rtl = itemView.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int towardMore = rtl ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        int towardCard = rtl ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
        if (!marked) {
            if (keyCode == towardMore && atRowEnd()) {
                if (down) mark(true);
                return true;
            }
            return false;
        }
        if (keyCode == towardMore) {
            // The press that marked the dots, and the ones after it, stay on them.
            return true;
        }
        if (keyCode == towardCard) {
            if (down) mark(false);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || keyCode == KeyEvent.KEYCODE_SPACE
                || keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            if (!down && !event.isCanceled()) {
                mark(false);
                more.performClick();
            }
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_BUTTON_B
                || keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (!down && !event.isCanceled()) mark(false);
            return true;
        }
        mark(false);
        return false;
    }

    void clearMark() {
        mark(false);
    }
}
