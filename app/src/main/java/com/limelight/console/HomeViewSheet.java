package com.limelight.console;

import android.app.Activity;
import android.preference.PreferenceManager;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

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
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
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
            setView.accept(updated);
            updated.save(PreferenceManager.getDefaultSharedPreferences(activity));
        };
        // Off a phone View sits in the top row: its panel hangs under it, as the PC sheet hangs under the capsule.
        ActionSheet sheet = GlassForm.of(activity) == GlassForm.PHONE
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
            HomeView after = current.get();
            if (!after.equals(before) && !activity.isFinishing() && !activity.isDestroyed()) {
                after.save(PreferenceManager.getDefaultSharedPreferences(activity));
                activity.recreate();
            }
        });
        sheet.show();
    }

    /**
     * A TV's sheet: one column of rows, each a setting's name and its value, as a TV's own settings show them. Left and
     * right on the D-pad step the value, A steps it on. Order is a row of its own and names the way for the sort
     * chosen ("A to Z", "Newest first").
     */
    private void addSettingRows(ActionSheet sheet, Supplier<HomeView> current, Consumer<HomeView> persist,
                                HomeModel model) {
        // TV lists have no container: each row is its own surface, so its focus ring keeps the row's own corners.
        LinearLayout group = sheet.addGroup();
        // The panel keeps less room under its content than at its sides: pad the last row up to the same gap.
        int ringWidth = activity.getResources().getDimensionPixelSize(R.dimen.dialog_button_ring);
        group.setPadding(0, 0, 0, sheet.spacing() + ringWidth);
        HomeView.Layout[] layouts = HomeView.Layout.values();
        HomeView.Group[] groups = HomeView.offeredGroups(model.hasCollections(), model.hasInstallationSplit());
        List<HomeView.Sort> sorts = offeredSorts(model.hasPlaytime());
        HomeView.Order[] orders = HomeView.Order.values();
        HomeView.Size[] sizes = HomeView.Size.values();
        List<CycleRow> rows = new ArrayList<>();
        View[] sizeRow = new View[1];
        Runnable refresh = () -> {
            float column = 0;
            for (CycleRow row : rows) {
                row.show();
                column = Math.max(column, row.widest());
            }
            for (CycleRow row : rows) row.row.setValueColumn(column);
            sizeRow[0].setVisibility(current.get().layout == HomeView.Layout.LIST ? View.GONE : View.VISIBLE);
        };
        rows.add(addCycleRow(sheet, group, R.string.home_view_layout, layouts.length,
                () -> current.get().layout.ordinal(), at -> LAYOUT_ICONS[at], at -> activity.getString(LAYOUT_LABELS[at]),
                at -> persist.accept(current.get().with(layouts[at])), refresh));
        rows.add(addCycleRow(sheet, group, R.string.home_view_group, groups.length,
                () -> Math.max(0, Arrays.asList(groups).indexOf(current.get().group)),
                at -> groupIcon(groups[at]), at -> activity.getString(groupLabel(groups[at])),
                at -> persist.accept(current.get().with(groups[at])), refresh));
        rows.add(addCycleRow(sheet, group, R.string.home_view_sort, sorts.size(),
                () -> Math.max(0, sorts.indexOf(current.get().sort)),
                at -> sortIcon(sorts.get(at)), at -> activity.getString(sortLabel(sorts.get(at))),
                at -> persist.accept(current.get().with(sorts.get(at))), refresh));
        rows.add(addCycleRow(sheet, group, R.string.home_view_order, orders.length,
                () -> current.get().order.ordinal(),
                at -> orders[at] == HomeView.Order.ASCENDING ? R.drawable.ic_expand_less : R.drawable.ic_expand_more,
                at -> activity.getString(orderLabel(current.get().sort, orders[at])),
                at -> persist.accept(current.get().with(orders[at])), refresh));
        rows.add(addCycleRow(sheet, group, R.string.home_view_size, sizes.length,
                () -> current.get().size.ordinal(), at -> SIZE_ICONS[at], at -> activity.getString(SIZE_LABELS[at]),
                at -> persist.accept(current.get().with(sizes[at])), refresh));
        sizeRow[0] = group.getChildAt(group.getChildCount() - 1);
        refresh.run();
        sheet.setFirstAction(group.getChildAt(0));
        alignTitleWith(sheet, (MenuRow) group.getChildAt(0));
    }

    /**
     * One row of the TV sheet, added to {@code group}: its name and value; A and right step to the next value, left to
     * the one before, both round. {@code refresh} shows every row's value again after a step.
     */
    private static CycleRow addCycleRow(ActionSheet sheet, LinearLayout group, int label, int count, IntSupplier at,
                                        IntUnaryOperator icon, IntFunction<CharSequence> name, IntConsumer choose,
                                        Runnable refresh) {
        MenuRow row = sheet.addStatusRow(group, sheet.getContext().getString(label), "");
        row.showAsSpinner();
        // The sheet's content starts one spacing before the heading; the focus ring's stroke is centred half a ring
        // inside the row. Inset by the difference, the ring's outer edge lines up with the heading and Close.
        int ring = sheet.getContext().getResources().getDimensionPixelSize(R.dimen.dialog_button_ring);
        int side = sheet.spacing() - ring / 2;
        // Rows close together, as a TV list's: only the room for the focus ring between them.
        ((LinearLayout.LayoutParams) row.getLayoutParams()).setMargins(side, ring, side, ring);
        // A one-line TV list item is 48dp high, its focus room included.
        int height = Math.round(48 * row.getResources().getDisplayMetrics().density) - 2 * ring;
        row.setMinHeight(height);
        row.setMinimumHeight(height);
        IntConsumer step = by -> {
            choose.accept(Math.floorMod(at.getAsInt() + by, count));
            refresh.run();
        };
        row.setOnClickListener(v -> step.accept(1));
        row.setOnKeyListener((v, code, event) -> {
            int by = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
            if (by == 0) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) step.accept(by);
            return true;
        });
        return new CycleRow(row, count, at, icon, name);
    }

    /** A row of the TV sheet with its setting's values: it shows the chosen one and knows its widest. */
    private static final class CycleRow {
        final MenuRow row;
        private final int count;
        private final IntSupplier at;
        private final IntUnaryOperator icon;
        private final IntFunction<CharSequence> name;

        CycleRow(MenuRow row, int count, IntSupplier at, IntUnaryOperator icon, IntFunction<CharSequence> name) {
            this.row = row;
            this.count = count;
            this.at = at;
            this.icon = icon;
            this.name = name;
        }

        void show() {
            int now = at.getAsInt();
            row.setValue(name.apply(now));
            row.setValueIcon(icon.applyAsInt(now));
        }

        /** The widest of its values as shown now, so all rows' values can start in one column. */
        float widest() {
            float widest = 0;
            for (int i = 0; i < count; i++) widest = Math.max(widest, row.measureValue(name.apply(i)));
            return widest;
        }
    }

    /**
     * Once laid out, moves the sheet's title to start where {@code row}'s name starts, so the names line up under it as
     * a TV list's do. The title is the sheet's text that reads "View".
     */
    private void alignTitleWith(ActionSheet sheet, MenuRow row) {
        row.post(() -> {
            TextView title = findText(sheet.getWindow().getDecorView(), activity.getString(R.string.home_view));
            if (title == null) return;
            int[] name = new int[2];
            int[] at = new int[2];
            row.getLocationInWindow(name);
            title.getLocationInWindow(at);
            float start = at[0] - title.getTranslationX() + title.getTotalPaddingLeft();
            title.setTranslationX(name[0] + row.getTotalPaddingLeft() - start);
        });
    }

    private static TextView findText(View view, String text) {
        if (view instanceof TextView && !(view instanceof MenuRow) && text.contentEquals(((TextView) view).getText())) {
            return (TextView) view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup parent = (ViewGroup) view;
        for (int i = 0; i < parent.getChildCount(); i++) {
            TextView found = findText(parent.getChildAt(i), text);
            if (found != null) return found;
        }
        return null;
    }

    /** The way the sort runs, in its own words: ascending is A to Z, oldest first, least played first. */
    private static int orderLabel(HomeView.Sort sort, HomeView.Order order) {
        boolean up = order == HomeView.Order.ASCENDING;
        return sort == HomeView.Sort.TITLE ? (up ? R.string.home_view_order_a_z : R.string.home_view_order_z_a)
                : sort == HomeView.Sort.LAST_PLAYED ? (up ? R.string.home_view_order_oldest : R.string.home_view_order_newest)
                : up ? R.string.home_view_order_least : R.string.home_view_order_most;
    }

    /** Title and Last played, and Play time while some PC sends it, as Group by offers Collection only with collections. */
    private static List<HomeView.Sort> offeredSorts(boolean playtime) {
        List<HomeView.Sort> sorts = new ArrayList<>(Arrays.asList(HomeView.Sort.TITLE, HomeView.Sort.LAST_PLAYED));
        if (playtime) sorts.add(HomeView.Sort.PLAYTIME);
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
                : sort == HomeView.Sort.LAST_PLAYED ? R.drawable.ic_refresh : R.drawable.ic_timer;
    }

    private static int sortLabel(HomeView.Sort sort) {
        return sort == HomeView.Sort.TITLE ? R.string.home_view_sort_title
                : sort == HomeView.Sort.LAST_PLAYED ? R.string.home_view_sort_last_played : R.string.home_view_sort_playtime;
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
