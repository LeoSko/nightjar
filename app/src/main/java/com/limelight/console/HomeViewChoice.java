package com.limelight.console;

import android.os.Bundle;

/**
 * Home's View sheet on this page. A TV's shows each change at once beside it: a new order, group or size in the list
 * already built, and a move between Rows and the grid by building Home again, the sheet open again once the games are back.
 */
final class HomeViewChoice {
    private static final String OPEN = "home_view_sheet_open";
    private final ConsoleHomeActivity home;
    private final HomeViewSheet sheet;
    /** The sheet opens again once the games are back, after a change to or from Rows built Home again. */
    private boolean reopen;

    HomeViewChoice(ConsoleHomeActivity home, Bundle state) {
        this.home = home;
        sheet = new HomeViewSheet(home);
        HomeViewSheet.setUpButton(home, this::open);
        reopen = state != null && state.getBoolean(OPEN);
    }

    private void open() {
        sheet.show(() -> home.view, home.isTelevision() ? this::apply : next -> home.view = next, home.model, home.isTelevision());
    }

    private void apply(HomeView next) {
        boolean rows = home.view.layout == HomeView.Layout.ROWS;
        home.view = next;
        if (rows != (next.layout == HomeView.Layout.ROWS)) {
            reopen = true;
            home.recreate();
            return;
        }
        home.focus.applyView();
        home.scheduleReload();
    }

    void save(Bundle out) {
        out.putBoolean(OPEN, reopen);
    }

    /** The games are back: the sheet opens again if a change between Rows and the grid closed it. */
    void onModel(HomeModel model) {
        if (reopen && !model.isEmpty()) {
            reopen = false;
            open();
        }
    }
}
