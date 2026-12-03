package com.limelight.console;

import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.computers.HostMenu;
import com.limelight.computers.PairingWatch;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.ui.GlassForm;
import com.limelight.ui.ShellFocus;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * What stands under Home's top row: "TV wants to pair" while a device waits, else the set-up card ({@link SetupCard}),
 * what the automatic settings will use after the first pairing, gone for nearly everyone. The banner asks for an
 * answer; the card only tells. Also where the card's close button stands among the keys.
 */
final class HomeNotices {
    private final LibraryActivity activity;
    private final RecyclerView list;
    private final Supplier<HomeChrome> chrome;
    final PairingWatch pairingWatch;
    final Button banner;
    private List<PairingWatch.Waiting> waitingToPair = Collections.emptyList();
    /** The set-up card. */
    final View view;
    /** Whether the card's PC was among the hosts when the card was last worked out: a poll asks again only when that changed. */
    private boolean hostThere;
    /** The game Up left for the card's close button; Down from the button returns to it. */
    private WeakReference<View> cameFrom;

    /** {@code onWaiting} hears the watch: it calls {@link #showWaiting}. */
    HomeNotices(LibraryActivity activity, RecyclerView list, Supplier<HomeChrome> chrome,
                Consumer<List<PairingWatch.Waiting>> onWaiting) {
        this.activity = activity;
        this.list = list;
        this.chrome = chrome;
        banner = activity.findViewById(R.id.home_pairing_banner);
        banner.setOnClickListener(v -> activity.hostActions.approvePairing(waitingToPair));
        view = activity.findViewById(R.id.home_setup_card);
        activity.findViewById(R.id.home_setup_dismiss).setOnClickListener(v -> {
            boolean focused = v.isFocused();
            SetupCard.dismiss(activity);
            show();
            // A pad or a remote was on the button that just went: focus goes back to the games.
            if (focused) list.requestFocus();
        });
        pairingWatch = new PairingWatch(activity.hostActions.pairingReader(), HostMenu::mayApprovePairing,
                task -> new Thread(task, "Devices waiting to pair").start(), activity.handler::post, onWaiting::accept);
    }

    /** "TV wants to pair" while something waits. */
    void showWaiting(List<PairingWatch.Waiting> waiting) {
        waitingToPair = waiting;
        show();
        banner.setVisibility(waiting.isEmpty() ? View.GONE : View.VISIBLE);
        if (waiting.size() == 1) {
            banner.setText(activity.getString(R.string.pairing_wants_to_pair, waiting.get(0).shownName()));
        } else if (!waiting.isEmpty()) {
            banner.setText(activity.getString(R.string.pairing_many_want_to_pair, waiting.size()));
        }
    }

    /** The set-up card, while there is one: its PC is paired, the settings are Recommended's Auto, and nothing waits to pair. */
    void show() {
        String uuid = SetupCard.host(activity);
        ComputerDetails host = uuid == null ? null : activity.feed.host(uuid);
        hostThere = host != null;
        SetupCard.Text text = host == null || !waitingToPair.isEmpty() ? null : SetupCard.text(activity, host);
        view.setVisibility(text == null ? View.GONE : View.VISIBLE);
        if (chrome.get() != null) chrome.get().fitSetupCard();
        if (text == null) return;
        ((TextView) view.findViewById(R.id.home_setup_title)).setText(text.title);
        ((TextView) view.findViewById(R.id.home_setup_values)).setText(text.values);
        view.findViewById(R.id.home_setup_text).setContentDescription(text.title + ". " + text.values);
    }

    /**
     * The card waits for its PC to be among the hosts and goes when that PC is unpaired or removed. A poll works it out
     * again only then: the settings it speaks for change on other screens, and a resume reads them.
     */
    void onHostsChanged() {
        String cardFor = SetupCard.host(activity);
        if (cardFor != null && (activity.feed.host(cardFor) != null) != hostThere) {
            show();
        }
        // The watch has no timer of its own: it counts on every report.
        if (activity.shown) {
            pairingWatch.poll(activity.feed.hosts());
        }
    }

    /**
     * Up from the list's first row stops on the card's close button: the card stands between that row and the top
     * row, and the button is at its far end, where a focus search from the left columns never looks. Up from the button
     * goes on to the current tab, as it does from the list without the card, and Down from it back to where Up came from.
     */
    boolean onKey(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN || !event.hasNoModifiers() || view.getVisibility() != View.VISIBLE) {
            return false;
        }
        View close = view.findViewById(R.id.home_setup_dismiss);
        if (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (!close.isFocused()) return false;
            View back = cameFrom == null ? null : cameFrom.get();
            cameFrom = null;
            // The card it left may be gone since (a reload, a scroll): then the list finds its own.
            return (back != null && back.isAttachedToWindow() && inList(back) && back.requestFocus()) || list.requestFocus();
        }
        if (event.getKeyCode() != KeyEvent.KEYCODE_DPAD_UP) return false;
        if (close.isFocused()) {
            // On a phone the tabs are at the foot: Up from the button stays where the focus search leaves it.
            return chrome.get() != null && chrome.get().form() != GlassForm.PHONE
                    && ShellFocus.upToCurrentTab(activity, event, view, activity.findViewById(R.id.home_top_row));
        }
        View focused = list.findFocus();
        if (focused == null || !close.isFocusable()) return false;
        // Still inside the list: this press moves among the rows.
        if (inList(focused.focusSearch(View.FOCUS_UP))) return false;
        if (!close.requestFocus()) return false;
        cameFrom = new WeakReference<>(focused);
        return true;
    }

    private boolean inList(View child) {
        View at = child;
        while (at != null && at != list) {
            at = at.getParent() instanceof View ? (View) at.getParent() : null;
        }
        return at != null;
    }
}
