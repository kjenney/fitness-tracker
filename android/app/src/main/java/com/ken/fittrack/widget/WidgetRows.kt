package com.ken.fittrack.widget

import com.ken.fittrack.model.Routine
import com.ken.fittrack.widget.WidgetRow.Step
import com.ken.fittrack.widget.WidgetRow.Tap
import com.ken.fittrack.widget.WidgetRow.Title

/** What the widget's ListView is showing; lives in [WidgetCache] for the life of the process. */
enum class WidgetMode { LOG, PICK, ROUTINE, DETAILS }

/**
 * One row of the widget list, as plain data so [WidgetRows.build] is a pure
 * function the unit tests can exercise. [WidgetAdapterService] maps each row
 * to RemoteViews.
 */
sealed class WidgetRow {

    /** A tappable row. [kind] says what the tap does; the other fields carry its payload. */
    data class Tap(
        val label: String,
        val sub: String?,
        val kind: Kind,
        val exercise: String? = null,
        val weight: Double? = null,
        val reps: Int? = null,
        val sets: Int = 1,
        val routineId: Int? = null,
        val routineName: String? = null
    ) : WidgetRow() {
        enum class Kind {
            BACK,             // "‹ Quick Log"
            SHOW_ROUTINES,    // "Start from routine ▾"
            SHOW_PICKER,      // "＋ Log another exercise…"
            LOG_RECENT,       // recent exercise row → log with last-used values
            PICK_EXERCISE,    // library row → open the log form
            POPULATE_ROUTINE, // routine row → seed today's log from it
            LOG_DRAFT         // "Log ✓" in the form
        }
    }

    /** Weight / reps / sets stepper row (DETAILS mode). */
    data class Step(val label: String, val value: String, val field: StepperField) : WidgetRow()

    /** Non-interactive row: the selected exercise name, or an empty-state hint. */
    data class Title(val text: String) : WidgetRow()
}

/** Pure builder: the rows for a given mode + cached data. */
object WidgetRows {

    fun build(
        mode: WidgetMode,
        recent: List<WidgetEntry>,
        library: List<String>,
        routines: List<Routine>,
        draft: DraftEntry?
    ): List<WidgetRow> {
        val rows = mutableListOf<WidgetRow>()
        when (mode) {
            WidgetMode.LOG -> {
                rows += Tap("Start from routine ▾", null, Tap.Kind.SHOW_ROUTINES)
                for (e in recent) {
                    rows += Tap(
                        label = e.name,
                        sub = "last: ${e.lastLabel()}",
                        kind = Tap.Kind.LOG_RECENT,
                        exercise = e.name,
                        weight = e.lastWeight,
                        reps = e.lastReps,
                        sets = e.lastSets
                    )
                }
                rows += Tap("＋ Log another exercise…", null, Tap.Kind.SHOW_PICKER)
            }
            WidgetMode.PICK -> {
                rows += back()
                if (library.isEmpty()) rows += Title("No exercises yet — add them in the app")
                for (n in library) rows += Tap(n, null, Tap.Kind.PICK_EXERCISE, exercise = n)
            }
            WidgetMode.ROUTINE -> {
                rows += back()
                if (routines.isEmpty()) rows += Title("No routines yet — create one in the app")
                for (r in routines) {
                    val n = r.exercises?.size ?: 0
                    rows += Tap(
                        label = r.name,
                        sub = "$n exercise${if (n == 1) "" else "s"}",
                        kind = Tap.Kind.POPULATE_ROUTINE,
                        routineId = r.id,
                        routineName = r.name
                    )
                }
            }
            WidgetMode.DETAILS -> {
                rows += back()
                val d = draft ?: return rows
                rows += Title(d.name)
                rows += Step("Weight", d.weightLabel(), StepperField.WEIGHT)
                rows += Step("Reps", d.repsLabel(), StepperField.REPS)
                rows += Step("Sets", d.setsLabel(), StepperField.SETS)
                rows += Tap("Log ✓", null, Tap.Kind.LOG_DRAFT)
            }
        }
        return rows
    }

    private fun back() = Tap("‹ Quick Log", null, Tap.Kind.BACK)
}