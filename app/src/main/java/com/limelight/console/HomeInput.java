package com.limelight.console;

import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import com.limelight.R;
import com.limelight.ui.GlassForm;
import com.limelight.ui.InputSource;
import com.limelight.ui.ShellFocus;

/**
 * Home's input: the last input names the keys in the hints, and the keys that leave the list for the top row, the set-up
 * card's close button or the banner.
 */
final class HomeInput {
    private final ConsoleHomeActivity home;
    /**
     * Until the first key or touch Home is at its start, whatever arrives. The hosts' answer comes right after what was saved and
     * can change the shelves: the start follows it, from the top of the list.
     */
    boolean atStart = true;

    HomeInput(ConsoleHomeActivity home) {
        this.home = home;
    }

    /** The last input names the keys in the hints: on the next input, with no animation. */
    void onInput(InputSource source, int vendor) {
        if (source == null) return;
        InputSource.remember(source);
        if (home.ambience != null) home.ambience.setInput(source, vendor);
        if (home.hints != null) home.hints.onInput(source, vendor);
    }

    void onTouch(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            atStart = false;
            onInput(InputSource.of(event), 0);
        }
    }

    void onGenericMotion(MotionEvent event) {
        if (InputSource.of(event) != null) atStart = false;
        onInput(InputSource.of(event), event.getDevice() == null ? 0 : event.getDevice().getVendorId());
    }

    /** Whether Home used the key; the window gets the rest. */
    boolean onKey(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            atStart = false;
            // The key that ends touch mode never gets here: focus stands, and this one moves it. A refresh must not take it back.
            if (InputSource.isDpad(event.getKeyCode())) home.focusPending = false;
            onInput(InputSource.of(event), InputSource.vendorOf(event));
        }
        if (home.notices != null && home.notices.onKey(event)) return true;
        HomeChrome chrome = home.chrome;
        // Up from the top of the list goes to the current tab of the shell bar, whatever the focus search would pick
        // (View, at the bar's end, included).
        // On a phone the tabs are at the foot: Up from the top card stays in the top row.
        if (chrome != null && chrome.form() != GlassForm.PHONE
                && ShellFocus.upToCurrentTab(home, event, home.list,
                        home.findViewById(R.id.home_top_row), home.findViewById(R.id.console_view))) {
            return true;
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.hasNoModifiers()
                && event.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN
                && chrome != null && chrome.form() != GlassForm.PHONE) {
            View topRow = home.findViewById(R.id.home_top_row);
            return topRow != null && topRow.hasFocus()
                    && home.focus.focusDownFromTopRow(home.notices.banner, home.notices.view, home.empty);
        }
        return false;
    }
}
