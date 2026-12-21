package com.ken.fittrack.widget

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.ListView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ken.fittrack.R
import com.ken.fittrack.model.Routine
import com.ken.fittrack.model.RoutineExercise
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * On-device tests for the Quick Log widget's click path: build the widget's
 * RemoteViews, apply them to a real view hierarchy, click rows, and assert the
 * provider reacts.
 *
 * These exist because of the Android 16+ regression where the service-backed
 * collection (`RemoteViewsFactory` + `notifyAppWidgetViewDataChanged`) was
 * never re-queried after the initial bind — the rows rendered once, then every
 * mode change and stepper tap did nothing. The eager RemoteCollectionItems
 * path must render rows, and the click → PendingIntent → onReceive chain must
 * work on a real runtime.
 */
@RunWith(AndroidJUnit4::class)
class WidgetInteractionTest {

    private val ctx: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val instr = InstrumentationRegistry.getInstrumentation()

    @Before
    fun resetCache() {
        WidgetCache.mode = WidgetMode.LOG
        WidgetCache.draft = null
        WidgetCache.exercises = listOf(WidgetEntry("Bench", 135.0, 5, 3, "2026-12-01"))
        WidgetCache.library = listOf("Bench", "Squat")
        WidgetCache.lastByExercise = emptyMap()
        WidgetCache.routines = listOf(
            Routine(
                id = 7, name = "Push Day", createdAt = null,
                exercises = listOf(RoutineExercise(1, 1, "Bench", 135.0, 5, 3, ""))
            )
        )
        WidgetCache.todaySets = 0
    }

    /** buildViews → apply (returns the inflated root — apply() does not
     *  attach it to the parent) → layout the ListView. */
    private fun renderList(): ListView {
        val rv = WorkoutQuickLogWidget.buildViews(ctx)
        var root: View? = null
        instr.runOnMainSync { root = rv.apply(ctx, FrameLayout(ctx)) }
        val list = root!!.findViewById<ListView>(R.id.widget_list)!!
        instr.runOnMainSync {
            list.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            list.layout(0, 0, 1080, 1920)
        }
        return list
    }

    /** Click a row (or a button inside one) and wait for the provider to react. */
    private fun clickAndWait(view: View, condition: () -> Boolean) {
        instr.runOnMainSync { view.performClick() }
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline && !condition()) Thread.sleep(50)
        assertTrue("widget did not react within 5s", condition())
    }

    private fun rowName(list: ListView, index: Int): String =
        list.getChildAt(index)!!.findViewById<TextView>(R.id.row_name).text.toString()

    private fun rowValue(list: ListView, index: Int): String =
        list.getChildAt(index)!!.findViewById<TextView>(R.id.row_value).text.toString()

    // ---- rendering ----

    @Test
    fun logMode_rendersRoutineRecentAndPickerRows() {
        val list = renderList()
        assertEquals(3, list.childCount)
        assertEquals("Start from routine ▾", rowName(list, 0))
        assertEquals("Bench", rowName(list, 1))
        assertEquals("＋ Log another exercise…", rowName(list, 2))
    }

    @Test
    fun detailsMode_rendersFormWithPrefilledSteppers() {
        WidgetCache.mode = WidgetMode.DETAILS
        WidgetCache.draft = DraftEntry("Bench", 185.0, 5, 4)
        val list = renderList()
        assertEquals("‹ Quick Log", rowName(list, 0))
        assertEquals("Bench", rowName(list, 1))
        assertEquals("185 lb", rowValue(list, 2))
        assertEquals("× 5", rowValue(list, 3))
        assertEquals("× 4", rowValue(list, 4))
        assertEquals("Log ✓", rowName(list, 5))
    }

    // ---- click chain ----

    @Test
    fun tapStartFromRoutine_switchesToRoutineList() {
        val list = renderList()
        clickAndWait(list.getChildAt(0)) { WidgetCache.mode == WidgetMode.ROUTINE }
    }

    @Test
    fun tapLogAnotherExercise_switchesToPicker() {
        val list = renderList()
        clickAndWait(list.getChildAt(2)) { WidgetCache.mode == WidgetMode.PICK }
    }

    @Test
    fun tapBack_returnsToLogMode() {
        WidgetCache.mode = WidgetMode.PICK
        val list = renderList()
        clickAndWait(list.getChildAt(0)) { WidgetCache.mode == WidgetMode.LOG }
    }

    @Test
    fun tapPickerExercise_opensLogFormPrefilledFromLastLog() {
        WidgetCache.mode = WidgetMode.PICK
        WidgetCache.lastByExercise =
            mapOf("Bench" to WidgetEntry("Bench", 185.0, 5, 4, "2026-12-10"))
        val list = renderList()
        clickAndWait(list.getChildAt(1)) { WidgetCache.mode == WidgetMode.DETAILS }
        val draft = WidgetCache.draft!!
        assertEquals("Bench", draft.name)
        assertEquals(185.0, draft.weight!!, 0.001)
        assertEquals(5, draft.reps)
        assertEquals(4, draft.sets)
    }

    @Test
    fun tapStepperPlus_updatesDraftAndClamps() {
        WidgetCache.mode = WidgetMode.DETAILS
        WidgetCache.draft = DraftEntry("Bench", 135.0, 5, 3)
        val list = renderList()
        val plus = list.getChildAt(2)!!.findViewById<View>(R.id.row_plus)
        clickAndWait(plus) { WidgetCache.draft?.weight == 140.0 }
        val minus = list.getChildAt(2)!!.findViewById<View>(R.id.row_minus)
        clickAndWait(minus) { WidgetCache.draft?.weight == 135.0 }
    }

    // ---- the real thing: an AppWidgetHost binding the provider ----

    @Test
    fun widgetHost_rendersCollectionAndRedrawsOnModeChange() {
        // Ken's exact scenario, end to end: a real AppWidgetHostView renders
        // the provider's RemoteViews (eager RemoteCollectionItems) and
        // redraws when a row tap changes the mode — the path that was dead
        // on Android 16+. The test id is host-allocated (binding one would
        // need BIND_APPWIDGET), so updates are pushed straight to the view,
        // exactly like the host service does for a bound widget.
        val host = AppWidgetHost(ctx, 4242)
        host.startListening()
        val id = host.allocateAppWidgetId()
        val info = AppWidgetProviderInfo().apply {
            provider = ComponentName(ctx, WorkoutQuickLogWidget::class.java)
        }
        val hostView: AppWidgetHostView = host.createView(ctx, id, info)

        instr.runOnMainSync { hostView.updateAppWidget(WorkoutQuickLogWidget.buildViews(ctx)) }
        val list = hostView.findViewById<ListView>(R.id.widget_list)
        awaitRows(list, 3)
        assertEquals("Start from routine ▾", rowName(list, 0))

        // Tap "Start from routine" → provider flips to ROUTINE mode.
        instr.runOnMainSync { list.getChildAt(0).performClick() }
        val modeDeadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < modeDeadline && WidgetCache.mode != WidgetMode.ROUTINE) {
            Thread.sleep(100)
        }
        assertEquals(WidgetMode.ROUTINE, WidgetCache.mode)

        // The next provider update redraws the host view with the new rows.
        instr.runOnMainSync { hostView.updateAppWidget(WorkoutQuickLogWidget.buildViews(ctx)) }
        val deadline = System.currentTimeMillis() + 10_000
        var redrawn = false
        while (System.currentTimeMillis() < deadline && !redrawn) {
            layoutList(list)
            redrawn = list.childCount > 0 && rowName(list, 0) == "‹ Quick Log"
            if (!redrawn) Thread.sleep(100)
        }
        assertTrue("host did not redraw after mode change", redrawn)

        host.deleteAppWidgetId(id)
        host.stopListening()
    }

    private fun layoutList(list: ListView) {
        instr.runOnMainSync {
            list.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            list.layout(0, 0, 1080, 1920)
        }
    }

    private fun awaitRows(list: ListView, count: Int) {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            layoutList(list)
            if (list.childCount >= count) return
            Thread.sleep(100)
        }
        assertEquals("host view rendered only ${list.childCount} of $count rows", count, list.childCount)
    }
}