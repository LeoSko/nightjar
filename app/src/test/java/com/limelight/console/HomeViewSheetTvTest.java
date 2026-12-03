package com.limelight.console;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Build;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.limelight.PcViewLifecycleTest;
import com.limelight.R;
import com.limelight.nativeapi.NativeApiFixtures;
import com.limelight.preferences.GlPreferences;
import com.limelight.ui.ActionSheet;
import com.limelight.ui.MenuRow;
import com.limelight.ui.TvAudit;
import com.limelight.ui.TvScreensPreviewTest;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Home's View sheet on a 1080p TV, read from the sofa with a remote: one list of setting rows, each row naming
 * its setting with every choice beside it, the chosen one filled. Set NIGHTJAR_PREVIEW_OUTPUT to capture it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, shadows = PcViewLifecycleTest.NoNativeMoonBridge.class,
        instrumentedPackages = "com.limelight.nvstream.jni", qualifiers = "w960dp-h540dp-land-television-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HomeViewSheetTvTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Before
    public void setUp() {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit().clear().commit();
        GlPreferences gl = GlPreferences.readPreferences(RuntimeEnvironment.getApplication());
        gl.savedFingerprint = Build.FINGERPRINT;
        gl.glRenderer = "Test renderer";
        gl.writePreferences();
    }

    @After
    public void tearDown() {
        PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()).edit().clear().commit();
    }

    /** Opens the sheet over a 1080p Home, laid out, runs {@code check} on it and closes it, even when a check fails. */
    private static void withSheet(BiConsumer<HomeShellTest.Home, ActionSheet> check) {
        withSheet(null, check);
    }

    /** As above over {@code library}, or over no games for null. */
    private static void withSheet(HomeModel library, BiConsumer<HomeShellTest.Home, ActionSheet> check) {
        HomeShellTest.Home home = Robolectric.buildActivity(HomeShellTest.Home.class).setup().visible().get();
        layOut(home.getWindow().getDecorView());
        if (library != null) ReflectionHelpers.setField(home, "model", library);
        home.findViewById(R.id.console_view).performClick();
        ActionSheet sheet = HomeViewScreenTest.openSheet();
        assertNotNull(sheet);
        // Closed even when an assertion fails: a sheet drawn natively and left open starves the tests after it of memory.
        try {
            // A remote's press leaves the sheet's window out of touch mode, so its rows take focus.
            Object root = ReflectionHelpers.callInstanceMethod(sheet.getWindow().getDecorView(), "getViewRootImpl");
            ReflectionHelpers.callInstanceMethod(root, "ensureTouchMode", ReflectionHelpers.ClassParameter.from(boolean.class, false));
            layOut(sheet.getWindow().getDecorView());
            shadowOf(Looper.getMainLooper()).idle();
            check.accept(home, sheet);
        } finally {
            sheet.dismiss();
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    /**
     * A library as the projector's: a PC that names a collection and says how long each game was played, so Group by
     * offers Collection, four choices, and Sort by Play time, six.
     */
    private HomeModel fullLibrary() throws Exception {
        ConsoleRig rig = new ConsoleRig(temporary.newFolder());
        try {
            rig.transport.reply("tower", "capabilities", NativeApiFixtures.ok("{\"api_version\":1,\"features\":[\"library\"],"
                    + "\"permissions\":{\"list\":true,\"view\":true,\"launch\":true}}"));
            String alpha = HomeLibraryRowsTest.game(1, "Alpha", "steam", true, 1700000000L);
            String beta = HomeLibraryRowsTest.game(2, "Beta", "steam", true, null);
            rig.transport.reply("tower", "library", NativeApiFixtures.ok(NativeApiFixtures.library("t",
                    alpha.substring(0, alpha.length() - 1) + ",\"collections\":[\"Couch\"],\"playtime_minutes\":40}", beta)));
            rig.transport.reply("tower", "session", NativeApiFixtures.ok(NativeApiFixtures.IDLE));
            HomeModel model = HomeModel.of(rig.repository.refresh(Collections.singletonList(
                    NativeApiFixtures.nativeHost("tower", "Tower", true))), new HashSet<>(Collections.singletonList("tower")));
            assertTrue(model.hasCollections());
            assertTrue(model.hasPlaytime());
            return model;
        } finally {
            rig.close();
        }
    }

    private static void layOut(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1920, 1080);
    }

    private static MenuRow row(ActionSheet sheet, HomeShellTest.Home home, int name) {
        return (MenuRow) HomeViewScreenTest.button(sheet.findViewById(android.R.id.content), home.getString(name));
    }

    private static int top(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return at[1];
    }

    /** On the real 1080p TV Card size was once cut off inside the panel: the whole sheet fits with nothing to scroll. */
    @Test
    @Config(qualifiers = "+de")
    public void theWholeSheetFitsWithNothingToScroll() throws Exception {
        assertSheetFits(fullLibrary());
    }

    /** Russian names are too long to stand beside three columns: they stand over the choices, and the sheet still fits. */
    @Test
    @Config(qualifiers = "+ru")
    public void theRussianSheetFitsWithNothingToScroll() throws Exception {
        assertSheetFits(fullLibrary());
    }

    /**
     * With Collection Group by has four choices to the others' three: they spread two by two over the same columns, so
     * the English names still stand beside the choices and every row ends where the others do.
     */
    @Test
    public void groupByWithCollectionKeepsTheNamesBesideTheChoices() throws Exception {
        withSheet(fullLibrary(), (home, sheet) -> {
            for (int name : new int[] {R.string.home_view_layout, R.string.home_view_size, R.string.home_view_group,
                    R.string.home_view_sort}) {
                MenuRow row = row(sheet, home, name);
                assertEquals(home.getString(name) + " stands beside its choices",
                        android.view.Gravity.CENTER_VERTICAL, row.getGravity() & android.view.Gravity.VERTICAL_GRAVITY_MASK);
            }
        });
    }

    private static void assertSheetFits(HomeModel library) {
        withSheet(library, (home, sheet) -> {
            View size = row(sheet, home, R.string.home_view_size);
            assertEquals(View.VISIBLE, size.getVisibility());
            androidx.core.widget.NestedScrollView scroll = null;
            for (android.view.ViewParent at = size.getParent(); at != null; at = at.getParent()) {
                if (at instanceof androidx.core.widget.NestedScrollView) scroll = (androidx.core.widget.NestedScrollView) at;
            }
            assertNotNull(scroll);
            assertTrue("rows " + scroll.getChildAt(0).getHeight() + " px in a scroll of " + scroll.getHeight(),
                    scroll.getChildAt(0).getHeight() <= scroll.getHeight());
            View body = (View) scroll.getParent();
            assertTrue("the panel stays on screen: " + (top(body) + body.getHeight()), top(body) + body.getHeight() <= 1080);
        });
    }

    /**
     * One list with no headings, read and walked top to bottom: Layout, Card size, Group by, Sort by. Rows are at least
     * 56dp high and their words at least 18sp, a TV list's size read from 3 m.
     */
    @Test
    public void rowsStandInOneListAtTvSize() {
        withSheet((home, sheet) -> {
            int[] order = {top(row(sheet, home, R.string.home_view_layout)), top(row(sheet, home, R.string.home_view_size)),
                    top(row(sheet, home, R.string.home_view_group)), top(row(sheet, home, R.string.home_view_sort))};
            for (int i = 1; i < order.length; i++) assertTrue("part " + i + " stands under the one before", order[i] > order[i - 1]);
            float density = home.getResources().getDisplayMetrics().density;
            float scaled = home.getResources().getDisplayMetrics().scaledDensity;
            MenuRow layout = row(sheet, home, R.string.home_view_layout);
            int ring = home.getResources().getDimensionPixelSize(R.dimen.dialog_button_ring);
            assertTrue("a row and its focus room are 56dp", layout.getHeight() + 2 * ring >= Math.round(56 * density));
            assertTrue(layout.getTextSize() >= 18 * scaled - 0.5f);
        });
    }

    /** Russian names run long too: the projector's other language. */
    @Test
    @Config(qualifiers = "+ru")
    public void capturesRussianPreview() throws Exception {
        capture("view-sheet-ru", R.string.home_view_layout, fullLibrary());
    }

    /** Sort by holds the way, ascending line first: Right from A to Z gives Oldest, then Z to A; no Order row. */
    @Test
    public void sortByStepsThroughEachSortBothWays() {
        withSheet((home, sheet) -> {
            MenuRow sort = row(sheet, home, R.string.home_view_sort);
            assertTrue(sort.requestFocus());
            sort.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
            sort.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT));
            assertEquals(HomeView.Sort.LAST_PLAYED, home.view().sort);
            assertEquals(HomeView.Order.ASCENDING, home.view().order);
            sort.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
            assertEquals(HomeView.Sort.TITLE, home.view().sort);
            assertEquals(HomeView.Order.DESCENDING, home.view().order);
        });
    }

    /** OK takes the choice the row shows and closes the sheet, as Enter does: it neither moves the choice nor drops it. */
    @Test
    public void okKeepsTheChoiceAndClosesTheSheet() {
        withSheet((home, sheet) -> {
            MenuRow layout = row(sheet, home, R.string.home_view_layout);
            assertTrue(layout.requestFocus());
            layout.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
            layout.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT));
            HomeView.Layout chosen = home.view().layout;
            layout.performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue("OK closes the sheet", !sheet.isShowing());
            assertEquals(chosen, HomeView.read(PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()), true).layout);
        });
    }

    /** Right on a row moves its choice on and stores it at once; Down goes to the next row. */
    @Test
    public void rightMovesTheChoiceAndDownTheRow() {
        HomeView[] before = new HomeView[1];
        HomeShellTest.Home[] shown = new HomeShellTest.Home[1];
        withSheet((home, sheet) -> {
            shown[0] = home;
            before[0] = home.view();
            MenuRow layout = row(sheet, home, R.string.home_view_layout);
            assertTrue(layout.requestFocus());
            layout.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT));
            layout.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT));
            assertEquals(row(sheet, home, R.string.home_view_size), layout.focusSearch(View.FOCUS_DOWN));
        });
        HomeView after = HomeView.read(PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication()), true);
        assertNotEquals(before[0].layout, after.layout);
        assertEquals(before[0].group, after.group);
    }

    @Test
    @Config(qualifiers = "+de")
    public void passesTvAuditWithoutClippingAndCapturesPreview() throws Exception {
        capture("view-sheet-de", R.string.home_view_layout, fullLibrary());
    }

    @Test
    public void capturesEnglishPreviewWithSortByFocused() throws Exception {
        capture("view-sheet-en", R.string.home_view_sort, fullLibrary());
    }

    private static void capture(String name, int focused, HomeModel library) {
        withSheet(library, (home, sheet) -> {
            List<String> problems = TvAudit.findings(sheet);
            assertTrue("TV View sheet TvAudit findings: " + problems, problems.isEmpty());
            ArrayDeque<View> walk = new ArrayDeque<>(Collections.singletonList(sheet.findViewById(android.R.id.content)));
            while (!walk.isEmpty()) {
                View v = walk.pop();
                if (v instanceof MaterialButton && v.getVisibility() == View.VISIBLE) {
                    MaterialButton button = (MaterialButton) v;
                    assertNotNull("button laid out: " + button.getText(), button.getLayout());
                    for (int line = 0; line < button.getLayout().getLineCount(); line++) {
                        assertEquals("not ellipsized: " + button.getText(), 0, button.getLayout().getEllipsisCount(line));
                    }
                } else if (v instanceof ViewGroup) {
                    for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) walk.push(((ViewGroup) v).getChildAt(i));
                }
            }
            assertTrue(row(sheet, home, focused).requestFocus());
            shadowOf(Looper.getMainLooper()).idle();
            try {
                TvScreensPreviewTest.previewDialogIfRequested(home, sheet, name);
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
        });
    }
}
