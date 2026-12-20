package com.ken.fittrack.widget

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.ken.fittrack.Net
import com.ken.fittrack.R
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * JVM-level tests for the Quick Log widget's click chain: build a row's
 * RemoteViews, apply it (RemoteViews.apply returns the inflated root — the
 * androidx pattern), click it, and assert the provider's
 * [WorkoutQuickLogWidget.onReceive] reacts (mode/draft change).
 *
 * Runs on SDK 35 — the same eager-RemoteCollectionItems branch Android 16+
 * (API 36, Ken's Pixel 10 on Android 17) takes, where the legacy
 * service-backed adapter stopped being re-queried after the initial bind.
 *
 * The instrumented twin ([WidgetInteractionTest], androidTest) runs the same
 * scenarios on a real runtime; this one keeps the click chain covered in CI
 * without a device.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WidgetInteractionRobolectricTest {

    private val ctx: Context
        get() = RuntimeEnvironment.getApplication()

    @Before
    fun resetCache() {
        // Submit/populate hit the network off-thread; point it at a dead port
        // so requests fail fast instead of hanging on the real backend.
        Net.setBaseUrl("http://127.0.0.1:9/")
        WidgetCache.mode = WidgetMode.LOG
        WidgetCache.draft = null
        WidgetCache.exercises = listOf(WidgetEntry("Bench", 135.0, 5, 3, "2026-12-01"))
        WidgetCache.library = listOf("Bench", "Squat")
        WidgetCache.lastByExercise = emptyMap()
        WidgetCache.routines = emptyList()
        WidgetCache.todaySets = 0
    }

    /** Build one row's RemoteViews and apply it; returns the inflated root view. */
    private fun applyRow(row: WidgetRow?, position: Int): View =
        WidgetRowViews.build(ctx, row, position).apply(ctx, FrameLayout(ctx))

    /** Click and wait for the provider to react. Robolectric dispatches
     *  broadcast receivers on the (paused) main looper, so idle it each poll. */
    private fun clickAndWait(view: View, condition: () -> Boolean) {
        view.performClick()
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(25)
        }
        fail("widget did not react within 5s")
    }

    private fun rowName(view: View): String =
        view.findViewById<TextView>(R.id.row_name).text.toString()

    // ---- rendering (per-row RemoteViews) ----

    @Test
    fun logMode_rowsRenderLabels() {
        val rows = WidgetCache.rows()
        assertEquals(3, rows.size)
        assertEquals("Start from routine ▾", rowName(applyRow(rows[0], 0)))
        assertEquals("Bench", rowName(applyRow(rows[1], 1)))
        assertEquals("＋ Log another exercise…", rowName(applyRow(rows[2], 2)))
    }

    @Test
    fun detailsMode_rendersFormWithPrefilledSteppers() {
        WidgetCache.mode = WidgetMode.DETAILS
        WidgetCache.draft = DraftEntry("Bench", 185.0, 5, 4)
        val rows = WidgetCache.rows()
        assertEquals("‹ Quick Log", rowName(applyRow(rows[0], 0)))
        assertEquals("Bench", rowName(applyRow(rows[1], 1)))
        assertEquals("185 lb", applyRow(rows[2], 2).findViewById<TextView>(R.id.row_value).text.toString())
        assertEquals("× 5", applyRow(rows[3], 3).findViewById<TextView>(R.id.row_value).text.toString())
        assertEquals("× 4", applyRow(rows[4], 4).findViewById<TextView>(R.id.row_value).text.toString())
        assertEquals("Log ✓", rowName(applyRow(rows[5], 5)))
    }

    // ---- click chain: row PendingIntent → onReceive → state ----

    @Test
    fun tapStartFromRoutine_switchesMode() {
        clickAndWait(applyRow(WidgetCache.rows()[0], 0)) { WidgetCache.mode == WidgetMode.ROUTINE }
    }

    @Test
    fun tapLogAnotherExercise_switchesMode() {
        val rows = WidgetCache.rows()
        clickAndWait(applyRow(rows[2], 2)) { WidgetCache.mode == WidgetMode.PICK }
    }

    @Test
    fun tapBack_returnsToLogMode() {
        WidgetCache.mode = WidgetMode.PICK
        val rows = WidgetCache.rows()
        clickAndWait(applyRow(rows[0], 0)) { WidgetCache.mode == WidgetMode.LOG }
    }

    @Test
    fun tapPickerExercise_opensLogFormPrefilledFromLastLog() {
        WidgetCache.mode = WidgetMode.PICK
        WidgetCache.lastByExercise =
            mapOf("Bench" to WidgetEntry("Bench", 185.0, 5, 4, "2026-12-10"))
        val rows = WidgetCache.rows()
        clickAndWait(applyRow(rows[1], 1)) { WidgetCache.mode == WidgetMode.DETAILS }
        val draft = WidgetCache.draft!!
        assertEquals("Bench", draft.name)
        assertEquals(185.0, draft.weight!!, 0.001)
        assertEquals(5, draft.reps)
        assertEquals(4, draft.sets)
    }

    @Test
    fun tapStepper_updatesDraftBothDirections() {
        WidgetCache.mode = WidgetMode.DETAILS
        WidgetCache.draft = DraftEntry("Bench", 135.0, 5, 3)
        val weightRow = applyRow(WidgetCache.rows()[2], 2)
        clickAndWait(weightRow.findViewById(R.id.row_plus)) { WidgetCache.draft?.weight == 140.0 }
        clickAndWait(weightRow.findViewById(R.id.row_minus)) { WidgetCache.draft?.weight == 135.0 }
    }

    @Test
    fun tapLogDraft_submitsAndResetsToLogMode() {
        // The submit handler posts off-thread; the dead-port base URL fails
        // fast, then the mode resets to LOG and the draft clears.
        WidgetCache.mode = WidgetMode.DETAILS
        WidgetCache.draft = DraftEntry("Bench", 135.0, 5, 3)
        val rows = WidgetCache.rows()
        clickAndWait(applyRow(rows[5], 5)) { WidgetCache.mode == WidgetMode.LOG && WidgetCache.draft == null }
    }
}