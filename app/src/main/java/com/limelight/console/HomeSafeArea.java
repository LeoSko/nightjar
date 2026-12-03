package com.limelight.console;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.ui.GlassForm;

import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Home's places inside the safe area: the lists run edge to edge under the chrome, their padding and the chrome keep
 * the safe area. The top row, the hero, the banner, the set-up card, search and the hints stand where the form factor
 * puts them.
 */
final class HomeSafeArea {
    private final Activity activity;
    private final GlassForm form;
    private final RecyclerView list;
    private final View topRow;
    private final View bottomRow;
    private final View card;
    private final int listInset;
    private final Supplier<HomeSearch> search;
    /** Told the list's top under the top row once the list has its padding; -1 on a TV, whose layout sets it. */
    private final IntConsumer listPlaced;
    private boolean bannerRestsOnHints;

    HomeSafeArea(Activity activity, GlassForm form, RecyclerView list, int listInset, Supplier<HomeSearch> search,
                 IntConsumer listPlaced) {
        this.activity = activity;
        this.form = form;
        this.list = list;
        this.listInset = listInset;
        this.search = search;
        this.listPlaced = listPlaced;
        topRow = activity.findViewById(R.id.home_top_row);
        bottomRow = activity.findViewById(R.id.home_bottom_row);
        card = activity.findViewById(R.id.home_setup_card);
    }

    /** Places everything for this safe area. */
    void place(int left, int top, int right, int bottom) {
        if (form == GlassForm.TELEVISION) {
            placeTelevision(left, top, right, bottom);
        } else {
            placeTouch(left, top, right, bottom);
        }
    }

    private void placeTelevision(int left, int top, int right, int bottom) {
        android.content.res.Resources res = activity.getResources();
        float density = res.getDisplayMetrics().density;
        topRow.setPadding(left, top, right, 0);
        View hero = activity.findViewById(R.id.home_hero);
        if (hero != null && hero.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams hp = (ViewGroup.MarginLayoutParams) hero.getLayoutParams();
            hp.topMargin = Math.round(88 * density) + top;
            hero.setLayoutParams(hp);
        }
        if (list.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) list.getLayoutParams();
            lp.topMargin = Math.round(176 * density) + top;
            list.setLayoutParams(lp);
        }
        View pairing = activity.findViewById(R.id.home_pairing_banner);
        if (pairing != null && pairing.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams pp = (ViewGroup.MarginLayoutParams) pairing.getLayoutParams();
            pp.topMargin = Math.round(88 * density) + top;
            pairing.setLayoutParams(pp);
        }
        if (card.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams cp = (ViewGroup.MarginLayoutParams) card.getLayoutParams();
            cp.topMargin = Math.round(88 * density) + top;
            card.setLayoutParams(cp);
        }
        list.setPadding(left + listInset, list.getPaddingTop(), right + listInset, list.getPaddingBottom());
        ViewGroup.MarginLayoutParams row = (ViewGroup.MarginLayoutParams) topRow.getLayoutParams();
        placeSearch(left, right, top + row.topMargin, bottom + res.getDimensionPixelSize(R.dimen.space_xl), row.getMarginStart());
        listPlaced.accept(-1);
    }

    /** A phone's and a handheld's places. */
    private void placeTouch(int left, int top, int right, int bottom) {
        android.content.res.Resources res = activity.getResources();
        int edge = res.getDimensionPixelSize(R.dimen.glass_edge);
        int capsule = res.getDimensionPixelSize(R.dimen.glass_capsule);
        int gap = res.getDimensionPixelSize(R.dimen.space_s);
        boolean handheld = form == GlassForm.HANDHELD;
        int rowTop = top + res.getDimensionPixelSize(handheld ? R.dimen.space_m : R.dimen.space_s);
        topRow.setPadding(left + (handheld ? res.getDimensionPixelSize(R.dimen.space_xl) : edge), rowTop,
                right + (handheld ? res.getDimensionPixelSize(R.dimen.space_xl) : edge), 0);
        ViewGroup.MarginLayoutParams loading = (ViewGroup.MarginLayoutParams) activity.findViewById(R.id.console_loading).getLayoutParams();
        loading.topMargin = top;
        android.widget.FrameLayout.LayoutParams banner = (android.widget.FrameLayout.LayoutParams) activity.findViewById(R.id.home_pairing_banner).getLayoutParams();
        if (handheld) {
            banner.topMargin = rowTop + capsule + gap;
        } else {
            // A phone's hero fills the width under the top row: over it, the banner would cover the art. It rests on the bar.
            banner.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL;
            banner.bottomMargin = bottom + res.getDimensionPixelSize(R.dimen.nj_size_tab_bar_height) + 2 * gap;
            restBannerOnHints(gap);
        }
        // The set-up card is the page's first content: under the top row, at its edge, with the list starting beneath it.
        int listTop = rowTop + capsule + gap;
        placeSetupCard(listTop, handheld);
        bottomRow.setPadding(left + res.getDimensionPixelSize(R.dimen.space_m), 0, right + res.getDimensionPixelSize(R.dimen.space_m),
                bottom + res.getDimensionPixelSize(R.dimen.space_s));
        int foot = handheld ? bottom + res.getDimensionPixelSize(R.dimen.space_xl)
                : bottom + res.getDimensionPixelSize(R.dimen.nj_size_tab_bar_height)
                        + res.getDimensionPixelSize(R.dimen.space_s) + 2 * res.getDimensionPixelSize(R.dimen.space_xl);
        list.setPadding(left + listInset, listTop, right + listInset, foot);
        listPlaced.accept(listTop);
        // Scrolled, the list fades out under the top row: a bright button never slides whole under the PC capsule.
        if (list instanceof HomeList) {
            list.setVerticalFadingEdgeEnabled(true);
            list.setFadingEdgeLength(rowTop + capsule + gap);
        }
        View fade = activity.findViewById(R.id.home_foot_fade);
        if (fade != null) {
            // The bar floats above the safe area, and its 136 dp stand above that too.
            ViewGroup.LayoutParams params = fade.getLayoutParams();
            params.height = res.getDimensionPixelSize(R.dimen.home_foot_fade) + bottom;
            fade.setLayoutParams(params);
        }
        placeSearch(left, right, rowTop, foot, res.getDimensionPixelSize(handheld ? R.dimen.space_xl : R.dimen.glass_edge));
        placeHints(rowTop, capsule, bottom, handheld);
    }

    private void placeSetupCard(int listTop, boolean handheld) {
        android.widget.FrameLayout.LayoutParams cardParams = (android.widget.FrameLayout.LayoutParams) card.getLayoutParams();
        cardParams.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        cardParams.width = handheld ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT;
        cardParams.topMargin = listTop;
        cardParams.leftMargin = topRow.getPaddingLeft();
        cardParams.rightMargin = topRow.getPaddingRight();
        card.setLayoutParams(cardParams);
        if (!handheld) {
            View textWrap = card.findViewById(R.id.home_setup_text);
            if (textWrap != null && textWrap.getLayoutParams() instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams tp = (LinearLayout.LayoutParams) textWrap.getLayoutParams();
                tp.width = 0;
                tp.weight = 1f;
                textWrap.setLayoutParams(tp);
            }
            TextView setupTitle = card.findViewById(R.id.home_setup_title);
            TextView setupValues = card.findViewById(R.id.home_setup_values);
            if (setupTitle != null) setupTitle.setMaxWidth(Integer.MAX_VALUE);
            if (setupValues != null) setupValues.setMaxWidth(Integer.MAX_VALUE);
        }
    }

    private void placeSearch(int left, int right, int rowTop, int foot, int side) {
        android.content.res.Resources res = activity.getResources();
        int capsule = res.getDimensionPixelSize(R.dimen.glass_capsule);
        int gap = res.getDimensionPixelSize(R.dimen.space_s);
        ViewGroup.MarginLayoutParams bar = (ViewGroup.MarginLayoutParams) activity.findViewById(R.id.home_search_bar).getLayoutParams();
        bar.setMargins(left + side, rowTop, right + side, 0);
        HomeSearch search = this.search.get();
        if (search == null) return;
        // The covers line up under the field: each card stands in its slot by this much on every side.
        int inset = res.getDimensionPixelSize(R.dimen.space_s);
        search.place(left + side - inset, rowTop + capsule, gap, right + side - inset, foot);
    }

    /** A pad's hints come and go in the same place, above the bar: the banner stands on them while they show. */
    private void restBannerOnHints(int gap) {
        if (bannerRestsOnHints) return;
        bannerRestsOnHints = true;
        View hints = activity.findViewById(R.id.home_hints);
        com.limelight.ui.GlassButton banner = activity.findViewById(R.id.home_pairing_banner);
        banner.setOverArt();
        hints.getViewTreeObserver().addOnGlobalLayoutListener(() ->
                banner.setTranslationY(hints.getVisibility() == View.VISIBLE ? -(hints.getHeight() + gap) : 0));
    }

    /** On a handheld the hints sit in the top row's open middle; on a phone just above the tab bar, on a chip over the art. */
    private void placeHints(int rowTop, int capsule, int bottom, boolean handheld) {
        android.content.res.Resources res = activity.getResources();
        TextView hints = activity.findViewById(R.id.home_hints);
        android.widget.FrameLayout.LayoutParams params = (android.widget.FrameLayout.LayoutParams) hints.getLayoutParams();
        params.gravity = (handheld ? android.view.Gravity.TOP : android.view.Gravity.BOTTOM) | android.view.Gravity.CENTER_HORIZONTAL;
        if (handheld) {
            params.height = capsule;
            params.topMargin = rowTop;
        } else {
            params.bottomMargin = bottom + res.getDimensionPixelSize(R.dimen.space_s) + res.getDimensionPixelSize(R.dimen.nj_size_tab_bar_height)
                    + res.getDimensionPixelSize(R.dimen.space_s);
            hints.setBackgroundResource(R.drawable.glass_chip_over_art);
        }
        hints.setLayoutParams(params);
    }
}
