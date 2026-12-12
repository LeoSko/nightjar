package com.limelight.console;

import android.app.Activity;
import android.preference.PreferenceManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.google.android.material.button.MaterialButton;
import com.limelight.R;
import com.limelight.ui.ActionSheet;
import com.limelight.ui.GlassForm;
import com.limelight.ui.MenuRow;
import com.limelight.ui.ShellBar;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The View button and sheet on Home: grid, list or rows, grouping, sort order and card size. Changes apply once the
 * sheet closes so trying several choices costs a single rebuild.
 */
public final class HomeViewSheet {
    private static final int[] LAYOUT_ICONS = {R.drawable.ic_library, R.drawable.ic_view_list, R.drawable.ic_view_rows};
    private static final int[] LAYOUT_LABELS = {R.string.home_view_layout_grid, R.string.home_view_layout_list,
            R.string.home_view_layout_rows};
    private static final int[] SIZE_ICONS = {R.drawable.ic_view_size_small, R.drawable.ic_view_size_medium,
            R.drawable.ic_view_size_large};
    private static final int[] SIZE_LABELS = {R.string.home_view_size_small, R.string.home_view_size_medium,
            R.string.home_view_size_large};
    private final Activity activity;
    private ActionSheet viewSheet;

    HomeViewSheet(Activity activity) {
        this.activity = activity;
    }

    /** Wires the View button in the top row or phone bottom bar, including D-pad links beside it. */
    static void setUpButton(Activity activity, Runnable onOpen) {
        View button = activity.findViewById(R.id.console_view);
        button.setOnClickListener(v -> onOpen.run());
        GlassForm form = GlassForm.of(activity);
        if (form != GlassForm.PHONE) {
            // A TV's layout has one search; the other forms' top row shows its own and hides the foot's.
            View top = activity.findViewById(R.id.home_search_top);
            ShellBar.linkTopRow(activity, R.id.home_pc, R.id.console_view,
                    top != null && top.getVisibility() == View.VISIBLE ? R.id.home_search_top : R.id.home_search);
            return;
        }
        // A phone's bar is at the foot: View is past its last tab.
        ViewGroup tabs = activity.findViewById(R.id.shell_bar_items);
        if (tabs != null && tabs.getChildCount() > 0) {
            View last = tabs.getChildAt(tabs.getChildCount() - 1);
            last.setNextFocusRightId(R.id.console_view);
            button.setNextFocusLeftId(last.getId());
        }
        button.setNextFocusRightId(R.id.console_view);
    }

    /** Opens the View sheet if not already showing; saves and recreates the activity on close when changed. */
    void show(Supplier<HomeView> current, Consumer<HomeView> setView, HomeModel model, boolean television) {
        if (viewSheet != null) {
            return;
        }
        final HomeView before = current.get();
        final Consumer<HomeView> persist = updated -> {
            updated.save(PreferenceManager.getDefaultSharedPreferences(activity));
            setView.accept(updated);
        };
        // A TV's panel stands at the screen's end with nothing dimmed, so the games beside it show each change at once.
        // Off a phone View sits in the top row: its panel hangs under it, as the PC sheet hangs under the capsule.
        ActionSheet sheet = television ? new ActionSheet(activity, activity.getString(R.string.home_view), true)
                : GlassForm.of(activity) == GlassForm.PHONE
                ? new ActionSheet(activity, activity.getString(R.string.home_view))
                : ActionSheet.under(activity, activity.getString(R.string.home_view),
                        activity.findViewById(R.id.console_view));
        viewSheet = sheet;
        if (television) {
            addSettingRows(sheet, current, persist, model);
        } else {
            addToggleSections(sheet, current, persist, model);
        }
        sheet.setOnClosed(() -> {
            viewSheet = null;
            // A TV's Home took each change while the sheet was open.
            if (television) return;
            HomeView after = current.get();
            if (!after.equals(before) && !activity.isFinishing() && !activity.isDestroyed()) {
                after.save(PreferenceManager.getDefaultSharedPreferences(activity));
                activity.recreate();
            }
        });
        sheet.show();
    }

    /**
     * A TV's sheet: one row per setting, its name and then all its choices as a strip of pills, the chosen one filled.
     * Left and right on the D-pad move the choice, OK closes the sheet; up and down go to the next setting.
     * Sort by names each sort with its way ("A to Z", "Z to A", "Recent", "Oldest").
     */
    private void addSettingRows(ActionSheet sheet, Supplier<HomeView> current, Consumer<HomeView> persist,
                                HomeModel model) {
        HomeView.Layout[] layouts = HomeView.Layout.values();
        HomeView.Group[] groups = HomeView.offeredGroups(model.hasCollections(), model.hasInstallationSplit());
        int[] groupIcons = new int[groups.length];
        int[] groupLabels = new int[groups.length];
        for (int i = 0; i < groups.length; i++) {
            groupIcons[i] = groupIcon(groups[i]);
            groupLabels[i] = groupLabel(groups[i]);
        }
        // Sort by holds the way too, as a grid: a column per sort, ascending on the first line (A to Z, Oldest, Least
        // played) and descending under it, so one row names the whole order instead of a sort and a separate Order.
        // Host order stays on the phone sheet: a fourth column would push Sort by to four lines and the sheet off a 1080p TV.
        List<HomeView.Sort> sorts = offeredSorts(model.hasPlaytime());
        sorts.remove(HomeView.Sort.HOST_ORDER);
        int sortCount = sorts.size();
        HomeView.Order[] orders = {HomeView.Order.ASCENDING, HomeView.Order.DESCENDING};
        int[] sortIcons = new int[sortCount * 2];
        int[] sortLabels = new int[sortCount * 2];
        for (int i = 0; i < sortIcons.length; i++) {
            HomeView.Sort sort = sorts.get(i % sortCount);
            sortIcons[i] = sortIcon(sort);
            sortLabels[i] = orderLabel(sort, orders[i / sortCount]);
        }
        HomeView.Size[] sizes = HomeView.Size.values();
        List<ChoiceRow> rows = new ArrayList<>();
        MenuRow[] sizeRow = new MenuRow[1];
        Runnable refresh = () -> {
            // The strips start in one column, past the longest name of either group.
            // A long name ("Группировать по") wraps at 15 spacings, so the choices keep their room.
            float names = 0;
            for (ChoiceRow row : rows) names = Math.max(names, row.row.getPaint().measureText(row.row.getText().toString()));
            int nameStart = rows.get(0).row.getPaddingStart();
            int width = rows.get(0).row.getWidth();
            int column = Math.round(Math.min(names, sheet.spacing() * 15));
            int start = nameStart + column + sheet.spacing() * 2;
            int room = width - start - sheet.spacing() * 2;
            List<ChoiceStrip> strips = new ArrayList<>();
            for (ChoiceRow row : rows) strips.add(row.show(activity, start));
            // Every row's pills in the same columns, each as wide as its widest pill in any row. When the longest row
            // does not fit beside the names, each name stands over its pills, which then have the row's whole width.
            float[] grid = sharedGrid(strips, room);
            boolean stacked = grid == null || grid.length < mostChoices(strips);
            if (stacked) {
                start = nameStart;
                room = width - start - sheet.spacing() * 2;
                strips.clear();
                for (ChoiceRow row : rows) strips.add(row.show(activity, start));
                grid = sharedGrid(strips, room);
            }
            // Stacked rows keep a tighter edge, three quarters of a spacing, so the sheet still fits a 1080p TV.
            int edge = stacked ? sheet.spacing() * 3 / 4 : sheet.spacing();
            for (int i = 0; i < rows.size(); i++) {
                MenuRow row = rows.get(i).row;
                row.setGravity(Gravity.START | (stacked ? Gravity.TOP : Gravity.CENTER_VERTICAL));
                row.setPaddingRelative(nameStart, stacked ? edge : row.getPaddingTop(),
                        stacked ? nameStart : width - nameStart - column, row.getPaddingBottom());
                ChoiceStrip strip = strips.get(i);
                strip.setGrid(grid);
                strip.setAbove(stacked ? edge + row.getLineHeight() + sheet.spacing() / 2f : 0);
                // A row whose choices take more than one line grows to hold them, an edge clear above and below.
                int tall = Math.round(strip.height(room)) + (stacked ? edge : edge * 2);
                row.setMinHeight(Math.max(rows.get(i).height, tall));
                row.setMinimumHeight(Math.max(rows.get(i).height, tall));
            }
            sizeRow[0].setVisibility(current.get().layout == HomeView.Layout.LIST ? View.GONE : View.VISIBLE);
        };
        sheet.setWide();
        LinearLayout group = sheet.addGroup();
        rows.add(addChoiceRow(sheet, group, R.string.home_view_layout, LAYOUT_ICONS,
                () -> labels(LAYOUT_LABELS), () -> current.get().layout.ordinal(),
                at -> persist.accept(current.get().with(layouts[at])), refresh));
        rows.add(addChoiceRow(sheet, group, R.string.home_view_size, SIZE_ICONS, () -> labels(SIZE_LABELS),
                () -> current.get().size.ordinal(), at -> persist.accept(current.get().with(sizes[at])), refresh));
        sizeRow[0] = rows.get(1).row;
        rows.add(addChoiceRow(sheet, group, R.string.home_view_group, groupIcons, () -> labels(groupLabels),
                () -> Math.max(0, Arrays.asList(groups).indexOf(current.get().group)),
                at -> persist.accept(current.get().with(groups[at])), refresh));
        rows.add(addChoiceRow(sheet, group, R.string.home_view_sort, sortIcons, () -> labels(sortLabels),
                () -> Math.max(0, sorts.indexOf(current.get().sort))
                        + (current.get().order == HomeView.Order.ASCENDING ? 0 : sortCount),
                at -> persist.accept(current.get().with(sorts.get(at % sortCount)).with(orders[at / sortCount])), refresh));
        rows.get(rows.size() - 1).columns = sortCount;
        MenuRow first = rows.get(0).row;
        // The panel keeps less room under its content than at its sides: pad the last row up to the same gap.
        int ringWidth = activity.getResources().getDimensionPixelSize(R.dimen.dialog_button_ring);
        group.setPadding(0, 0, 0, sheet.spacing() + ringWidth);
        for (ChoiceRow row : rows) row.row.setOnFocusChangeListener((v, focused) -> refresh.run());
        group.post(refresh);
        sheet.setFirstAction(first);
        sheet.alignHeadingWith(first);
    }

    /**
     * Column widths shared by every strip, each as wide as its widest pill in any row: as many columns as the longest
     * row has, or fewer until they fit in {@code room}, the longer rows then wrapping into the same columns, and widened
     * together to fill {@code room}. A flowing row with more choices than columns spreads over them and sets no width.
     * Null when not even one column fits.
     */
    private static float[] sharedGrid(List<ChoiceStrip> strips, int room) {
        for (int columns = mostChoices(strips); columns > 0; columns--) {
            float[] grid = new float[columns];
            for (ChoiceStrip strip : strips) {
                if (strip.flows() && strip.perLine() > columns) continue;
                int line = Math.min(strip.perLine(), columns);
                float[] widths = strip.widths();
                for (int i = 0; i < widths.length; i++) grid[i % line] = Math.max(grid[i % line], widths[i]);
            }
            float total = strips.get(0).arrowsWidth() + strips.get(0).gap() * (columns - 1);
            for (float width : grid) total += width;
            if (total > room) continue;
            // The columns share the room left over, so the grid spans the panel instead of leaving its end empty.
            float extra = (room - total) / columns;
            for (int i = 0; i < columns; i++) grid[i] += extra;
            return grid;
        }
        return null;
    }

    /**
     * The columns the grid wants: the most choices a row has, except that Group by with Collection, a flowing row longer
     * than every other, spreads over the others' columns instead of pushing every name over its pills.
     */
    private static int mostChoices(List<ChoiceStrip> strips) {
        int most = 0;
        int next = 0;
        boolean flows = false;
        for (ChoiceStrip strip : strips) {
            int choices = strip.perLine();
            if (choices > most) {
                next = most;
                most = choices;
                flows = strip.flows();
            } else {
                next = Math.max(next, choices);
                if (choices == most) flows = false;
            }
        }
        return flows && next > 0 ? next : most;
    }

    private CharSequence[] labels(int[] ids) {
        CharSequence[] labels = new CharSequence[ids.length];
        for (int i = 0; i < ids.length; i++) labels[i] = activity.getString(ids[i]);
        return labels;
    }

    /**
     * One row of the TV sheet, added to {@code group}: its name and its choices; A and right move to the next choice,
     * left to the one before, both round. {@code refresh} draws every row's choices again after a move.
     */
    private static ChoiceRow addChoiceRow(ActionSheet sheet, LinearLayout group, int label, int[] icons,
                                          Supplier<CharSequence[]> labels, IntSupplier at, IntConsumer choose,
                                          Runnable refresh) {
        MenuRow row = sheet.addStatusRow(group, sheet.getContext().getString(label), "");
        // The sheet's content starts one spacing before the heading; the focus ring's stroke is centred half a ring
        // inside the row. Inset by the difference, the ring's outer edge lines up with the heading and Close.
        int ring = sheet.getContext().getResources().getDimensionPixelSize(R.dimen.dialog_button_ring);
        int side = sheet.spacing() - ring / 2;
        // Rows close together, as a TV list's: only the room for the focus ring between them.
        ((LinearLayout.LayoutParams) row.getLayoutParams()).setMargins(side, ring, side, ring);
        // Read from the sofa: Android TV's 18sp body text and a 56dp row, its focus room included.
        row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        int height = Math.round(56 * row.getResources().getDisplayMetrics().density) - 2 * ring;
        row.setMinHeight(height);
        row.setMinimumHeight(height);
        IntConsumer step = by -> {
            choose.accept(Math.floorMod(at.getAsInt() + by, icons.length));
            refresh.run();
        };
        // OK takes what the row shows and closes the sheet; left and right change it.
        row.setOnClickListener(v -> sheet.dismiss());
        row.setOnKeyListener((v, code, event) -> {
            int by = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
            if (by == 0) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) step.accept(by);
            return true;
        });
        return new ChoiceRow(row, icons, labels, at);
    }

    /** A row of the TV sheet with its setting's choices, drawn as a {@link ChoiceStrip}. */
    private static final class ChoiceRow {
        final MenuRow row;
        private final int[] icons;
        private final Supplier<CharSequence[]> labels;
        private final IntSupplier at;

        /** The row's height with its choices in one line. */
        final int height;
        /** Choices to a line, as a grid; 0 lets them flow. */
        int columns;

        ChoiceRow(MenuRow row, int[] icons, Supplier<CharSequence[]> labels, IntSupplier at) {
            this.row = row;
            height = row.getMinHeight();
            this.icons = icons;
            this.labels = labels;
            this.at = at;
        }

        /** Draws the choices from {@code start}; answers the strip, for the sheet's shared grid. */
        ChoiceStrip show(Activity activity, int start) {
            CharSequence[] words = labels.get();
            int now = at.getAsInt();
            // The choices in TV's 16sp label size, under the 18sp names.
            float size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16, activity.getResources().getDisplayMetrics());
            ChoiceStrip strip = new ChoiceStrip(activity, icons, words, now, size, row.hasFocus(), columns);
            row.setStrip(strip, start);
            row.setContentDescription(row.getText() + ", " + words[now]);
            return strip;
        }
    }

    /** The way the sort runs, in its own words: ascending is A to Z, oldest first, least played first. */
    private static int orderLabel(HomeView.Sort sort, HomeView.Order order) {
        boolean up = order == HomeView.Order.ASCENDING;
        return sort == HomeView.Sort.TITLE ? (up ? R.string.home_view_order_a_z : R.string.home_view_order_z_a)
                : sort == HomeView.Sort.LAST_PLAYED ? (up ? R.string.home_view_order_oldest : R.string.home_view_order_newest)
                : up ? R.string.home_view_order_least : R.string.home_view_order_most;
    }

    /** Title, Last played, Play time while some PC sends it, and Host order; Group by offers Collection only with collections. */
    private static List<HomeView.Sort> offeredSorts(boolean playtime) {
        List<HomeView.Sort> sorts = new ArrayList<>(Arrays.asList(HomeView.Sort.TITLE, HomeView.Sort.LAST_PLAYED));
        if (playtime) sorts.add(HomeView.Sort.PLAYTIME);
        sorts.add(HomeView.Sort.HOST_ORDER);
        return sorts;
    }

    /** Phones and tablets: a row of toggles per setting, in one column. */
    private void addToggleSections(ActionSheet sheet, Supplier<HomeView> current, Consumer<HomeView> persist,
                                   HomeModel model) {
        LinearLayout left = null;
        LinearLayout right = null;
        addSection(sheet, left, R.string.home_view_layout);
        // A list's lines have one size, so Size shows only for the covers' layouts.
        View[] sizeSection = new View[2];
        addChoices(sheet, left, LAYOUT_ICONS, LAYOUT_LABELS, current.get().layout.ordinal(), at -> {
                    HomeView next = current.get().with(HomeView.Layout.values()[at]);
                    persist.accept(next);
                    for (View part : sizeSection) {
                        part.setVisibility(next.layout == HomeView.Layout.LIST ? View.GONE : View.VISIBLE);
                    }
                });
        addSection(sheet, left, R.string.home_view_group);
        HomeView.Group[] groups = HomeView.offeredGroups(model.hasCollections(), model.hasInstallationSplit());
        int[] groupIcons = new int[groups.length];
        int[] groupLabels = new int[groups.length];
        for (int i = 0; i < groups.length; i++) {
            groupIcons[i] = groupIcon(groups[i]);
            groupLabels[i] = groupLabel(groups[i]);
        }
        // Collection chosen while no PC names any shows by store, and says so.
        addChoices(sheet, left, groupIcons, groupLabels, Math.max(0, Arrays.asList(groups).indexOf(current.get().group)),
                at -> persist.accept(current.get().with(groups[at])));
        addSection(sheet, right, R.string.home_view_sort);
        addSortChoices(activity, sheet, right, current, persist, model.hasPlaytime());
        sizeSection[0] = addSection(sheet, right, R.string.home_view_size);
        sizeSection[1] = addChoices(sheet, right, SIZE_ICONS, SIZE_LABELS, current.get().size.ordinal(), at -> persist.accept(current.get().with(HomeView.Size.values()[at])));
        for (View part : sizeSection) {
            part.setVisibility(current.get().layout == HomeView.Layout.LIST ? View.GONE : View.VISIBLE);
        }
    }

    private static int groupIcon(HomeView.Group group) {
        return byGroup(group, R.drawable.ic_view_group_store, R.drawable.ic_view_group_type, R.drawable.ic_folder,
                R.drawable.ic_download, R.drawable.ic_view_group_none);
    }

    private static int groupLabel(HomeView.Group group) {
        return byGroup(group, R.string.home_view_group_store, R.string.home_view_group_type,
                R.string.home_view_group_collection, R.string.home_view_group_installation, R.string.home_view_group_none);
    }

    /** The value for {@code group}: one per kind, in the order Store, Type, Collection, Installation, None. */
    private static int byGroup(HomeView.Group group, int store, int type, int collection, int installation, int none) {
        return group == HomeView.Group.STORE ? store
                : group == HomeView.Group.TYPE ? type
                : group == HomeView.Group.COLLECTION ? collection
                : group == HomeView.Group.INSTALLATION ? installation : none;
    }

    /** A heading in one of the sheet's columns, or in the sheet itself for null. */
    private static View addSection(ActionSheet sheet, ViewGroup column, int title) {
        return column == null ? sheet.addSection(title) : sheet.addSection(column, title);
    }

    /**
     * Sort by: Title, Last played or Play time, one row. Choosing the one already chosen turns its order around, as a
     * column header does; the chosen one's arrow shows which way. One row, not two, so the sheet still fits a TV whole.
     * A PC's own list offers the same row for the same choice ({@code column} null: in the sheet itself); {@code playtime}
     * says whether Play time is offered.
     */
    public static void addSortChoices(Activity activity, ActionSheet sheet, ViewGroup column, Supplier<HomeView> current,
                                      Consumer<HomeView> setView, boolean playtime) {
        List<HomeView.Sort> sorts = offeredSorts(playtime);
        LinearLayout row = sheet.addToggleRow(column);
        MaterialButton[] toggles = new MaterialButton[sorts.size()];
        Runnable mark = () -> {
            HomeView now = current.get();
            HomeView.Sort shown = sorts.contains(now.sort) ? now.sort : HomeView.Sort.TITLE;
            for (int i = 0; i < toggles.length; i++) {
                boolean chosen = sorts.get(i) == shown;
                toggles[i].setChecked(chosen);
                toggles[i].setIconResource(!chosen ? sortIcon(sorts.get(i))
                        : now.order == HomeView.Order.ASCENDING ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
                String label = activity.getString(sortLabel(sorts.get(i)));
                toggles[i].setContentDescription(!chosen ? label : label + ", " + activity.getString(
                        now.order == HomeView.Order.ASCENDING
                                ? R.string.home_view_order_ascending : R.string.home_view_order_descending));
            }
        };
        for (int i = 0; i < toggles.length; i++) {
            final HomeView.Sort sort = sorts.get(i);
            toggles[i] = sheet.addToggle(row, sortIcon(sort), activity.getString(sortLabel(sort)), false);
            toggles[i].setOnClickListener(v -> {
                HomeView now = current.get();
                HomeView.Sort shown = sorts.contains(now.sort) ? now.sort : HomeView.Sort.TITLE;
                HomeView next = sort == shown
                        ? now.with(sort).with(now.order == HomeView.Order.ASCENDING
                                ? HomeView.Order.DESCENDING : HomeView.Order.ASCENDING)
                        : now.with(sort);
                setView.accept(next);
                mark.run();
            });
        }
        mark.run();
    }

    private static int sortIcon(HomeView.Sort sort) {
        return sort == HomeView.Sort.TITLE ? R.drawable.ic_view_list
                : sort == HomeView.Sort.LAST_PLAYED ? R.drawable.ic_refresh
                : sort == HomeView.Sort.HOST_ORDER ? R.drawable.ic_library : R.drawable.ic_timer;
    }

    private static int sortLabel(HomeView.Sort sort) {
        return sort == HomeView.Sort.TITLE ? R.string.home_view_sort_title
                : sort == HomeView.Sort.LAST_PLAYED ? R.string.home_view_sort_last_played
                : sort == HomeView.Sort.HOST_ORDER ? R.string.home_view_sort_host_order : R.string.home_view_sort_playtime;
    }

    /** One choice of the View sheet: a row of toggles of which exactly one is on; the row is returned. */
    private static LinearLayout addChoices(ActionSheet sheet, ViewGroup column, int[] icons, int[] labels,
                                           int chosen, IntConsumer choose) {
        LinearLayout row = sheet.addToggleRow(column);
        MaterialButton[] toggles = new MaterialButton[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int at = i;
            toggles[i] = sheet.addToggle(row, icons[i], sheet.getContext().getString(labels[i]), i == chosen);
            toggles[i].setOnClickListener(v -> {
                for (int j = 0; j < toggles.length; j++) toggles[j].setChecked(j == at);
                choose.accept(at);
            });
        }
        return row;
    }
}
