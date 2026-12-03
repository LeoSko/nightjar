package com.limelight.console;

import android.content.Context;

import androidx.recyclerview.widget.RecyclerView;

import com.limelight.nvstream.http.ComputerDetails;

import java.util.function.Function;

/** What Home's shelves share: their cards' setup, the hero's and its panel's, one view pool and who hears the presses. */
final class ShelfKit {
    final ShelfAdapter.Env env;
    /** The hero's cards are bigger than a shelf's, and a press on them does something else. */
    final ShelfAdapter.Env heroEnv;
    final ShelfAdapter.Env panelEnv;
    final RecyclerView.RecycledViewPool pool = new RecyclerView.RecycledViewPool();
    final com.limelight.ui.GlassForm form;
    final ConsoleHomeAdapter.Listener listener;

    /** {@code onHero} hears the presses on the hero's own cards. */
    ShelfKit(Context context, CoverLoaders covers, Function<String, ComputerDetails> hosts, ConsoleHomeAdapter.Listener listener,
             ConsoleHomeAdapter.Listener onHero) {
        env = new ShelfAdapter.Env(context, covers, hosts, listener);
        this.listener = listener;
        form = com.limelight.ui.GlassForm.of(context);
        heroEnv = new ShelfAdapter.Env(context, covers, hosts, onHero);
        panelEnv = new ShelfAdapter.Env(context, covers, hosts, onHero);
        panelEnv.line = card -> HomeHeroViews.lineOf(context, card, System.currentTimeMillis());
        int cover = HomeHero.coverWidth(context);
        heroEnv.cardWidthPx = cover;
        heroEnv.coverHeightPx = cover * 3 / 2;
        pool.setMaxRecycledViews(ShelfAdapter.COVER_GAME, 24);
        pool.setMaxRecycledViews(ShelfAdapter.HOST, 8);
        pool.setMaxRecycledViews(ShelfAdapter.ALL_TILE, 4);
        pool.setMaxRecycledViews(ShelfAdapter.HERO_COVER, 6);
        pool.setMaxRecycledViews(ShelfAdapter.ROW_GAME, 6);
    }

    /** The cover loaders exist once the app's client identity is known. */
    void setCovers(CoverLoaders covers) {
        env.covers = covers;
        heroEnv.covers = covers;
        panelEnv.covers = covers;
    }
}
