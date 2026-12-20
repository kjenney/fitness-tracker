package com.ken.fittrack.widget

import com.ken.fittrack.model.Routine
import com.ken.fittrack.model.RoutineExercise
import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for the Quick Log widget's row building and draft-form logic —
 * pure functions, no network or Android framework. These back the widget's
 * four modes: LOG (recent lifts + routine/picker triggers), PICK (exercise
 * library), ROUTINE ("Start from routine" list) and DETAILS (the log form).
 */
class WidgetRowsTest {

    private fun entry(
        name: String,
        w: Double? = 135.0,
        r: Int? = 10,
        s: Int = 3,
        date: String = "2026-12-01"
    ) = WidgetEntry(name, w, r, s, date)

    private fun routine(id: Int, name: String, nExercises: Int = 2) = Routine(
        id = id,
        name = name,
        createdAt = null,
        exercises = (1..nExercises).map {
            RoutineExercise(
                id = it, exercise = it, exerciseName = "Ex$it",
                weight = 100.0, reps = 5, sets = 3, notes = ""
            )
        }
    )

    // ---- LOG mode ----

    @Test
    fun logMode_startsFromRoutineThenRecentThenPicker() {
        val rows = WidgetRows.build(
            WidgetMode.LOG, listOf(entry("Bench"), entry("Squat")), emptyList(), emptyList(), null
        )
        assertEquals(WidgetRow.Tap.Kind.SHOW_ROUTINES, (rows[0] as WidgetRow.Tap).kind)
        assertEquals("Bench", (rows[1] as WidgetRow.Tap).exercise)
        assertEquals("Squat", (rows[2] as WidgetRow.Tap).exercise)
        assertEquals(WidgetRow.Tap.Kind.SHOW_PICKER, (rows[3] as WidgetRow.Tap).kind)
    }

    @Test
    fun logMode_recentRowsCarryLastUsedValues() {
        val rows = WidgetRows.build(
            WidgetMode.LOG, listOf(entry("Bench", 185.0, 5, 4)), emptyList(), emptyList(), null
        )
        val tap = rows[1] as WidgetRow.Tap
        assertEquals(WidgetRow.Tap.Kind.LOG_RECENT, tap.kind)
        assertEquals("Bench", tap.exercise)
        assertEquals(185.0, tap.weight!!, 0.001)
        assertEquals(5, tap.reps)
        assertEquals(4, tap.sets)
        assertTrue(tap.sub!!.startsWith("last: "))
    }

    // ---- PICK mode ----

    @Test
    fun pickMode_listsLibraryAfterBack() {
        val rows = WidgetRows.build(WidgetMode.PICK, emptyList(), listOf("Bench", "Squat"), emptyList(), null)
        assertEquals(WidgetRow.Tap.Kind.BACK, (rows[0] as WidgetRow.Tap).kind)
        assertEquals(WidgetRow.Tap.Kind.PICK_EXERCISE, (rows[1] as WidgetRow.Tap).kind)
        assertEquals("Bench", (rows[1] as WidgetRow.Tap).exercise)
        assertEquals("Squat", (rows[2] as WidgetRow.Tap).exercise)
    }

    @Test
    fun pickMode_emptyLibraryShowsHint() {
        val rows = WidgetRows.build(WidgetMode.PICK, emptyList(), emptyList(), emptyList(), null)
        assertEquals(2, rows.size)
        assertTrue(rows[1] is WidgetRow.Title)
    }

    // ---- ROUTINE mode ----

    @Test
    fun routineMode_listsRoutinesWithExerciseCounts() {
        val rows = WidgetRows.build(
            WidgetMode.ROUTINE, emptyList(), emptyList(), listOf(routine(7, "Push Day", 3)), null
        )
        assertEquals(WidgetRow.Tap.Kind.BACK, (rows[0] as WidgetRow.Tap).kind)
        val tap = rows[1] as WidgetRow.Tap
        assertEquals(WidgetRow.Tap.Kind.POPULATE_ROUTINE, tap.kind)
        assertEquals(7, tap.routineId)
        assertEquals("Push Day", tap.routineName)
        assertEquals("3 exercises", tap.sub)
    }

    @Test
    fun routineMode_singleExerciseSingularLabel() {
        val rows = WidgetRows.build(
            WidgetMode.ROUTINE, emptyList(), emptyList(), listOf(routine(1, "Quick One", 1)), null
        )
        assertEquals("1 exercise", (rows[1] as WidgetRow.Tap).sub)
    }

    @Test
    fun routineMode_emptyShowsHint() {
        val rows = WidgetRows.build(WidgetMode.ROUTINE, emptyList(), emptyList(), emptyList(), null)
        assertEquals(WidgetRow.Tap.Kind.BACK, (rows[0] as WidgetRow.Tap).kind)
        assertTrue(rows[1] is WidgetRow.Title)
    }

    // ---- DETAILS mode ----

    @Test
    fun detailsMode_rendersFormWithSteppers() {
        val rows = WidgetRows.build(
            WidgetMode.DETAILS, emptyList(), emptyList(), emptyList(), DraftEntry("Bench", 135.0, 5, 4)
        )
        assertEquals(WidgetRow.Tap.Kind.BACK, (rows[0] as WidgetRow.Tap).kind)
        assertEquals("Bench", (rows[1] as WidgetRow.Title).text)
        val weight = rows[2] as WidgetRow.Step
        assertEquals("Weight", weight.label)
        assertEquals("135 lb", weight.value)
        assertEquals(StepperField.WEIGHT, weight.field)
        val reps = rows[3] as WidgetRow.Step
        assertEquals("Reps", reps.label)
        assertEquals("× 5", reps.value)
        assertEquals(StepperField.REPS, reps.field)
        val sets = rows[4] as WidgetRow.Step
        assertEquals("Sets", sets.label)
        assertEquals("× 4", sets.value)
        assertEquals(StepperField.SETS, sets.field)
        assertEquals(WidgetRow.Tap.Kind.LOG_DRAFT, (rows[5] as WidgetRow.Tap).kind)
    }

    @Test
    fun detailsMode_bodyweightAndHalfPoundLabels() {
        val rows = WidgetRows.build(
            WidgetMode.DETAILS, emptyList(), emptyList(), emptyList(), DraftEntry("Pull-ups", null, 12, 3)
        )
        assertEquals("BW", (rows[2] as WidgetRow.Step).value)

        val rows2 = WidgetRows.build(
            WidgetMode.DETAILS, emptyList(), emptyList(), emptyList(), DraftEntry("Curl", 12.5, 12, 3)
        )
        assertEquals("12.5 lb", (rows2[2] as WidgetRow.Step).value)
    }

    // ---- DraftEntry: prefill ----

    @Test
    fun draftPrefill_usesLastLog() {
        val d = DraftEntry.prefill("Bench", entry("Bench", 185.0, 5, 4))
        assertEquals("Bench", d.name)
        assertEquals(185.0, d.weight!!, 0.001)
        assertEquals(5, d.reps)
        assertEquals(4, d.sets)
    }

    @Test
    fun draftPrefill_neverLogged_startsAtBodyweightZeroRepsOneSet() {
        val d = DraftEntry.prefill("New Exercise", null)
        assertEquals("New Exercise", d.name)
        assertNull(d.weight)
        assertEquals(0, d.reps)
        assertEquals(1, d.sets)
    }

    // ---- DraftEntry: steppers ----

    @Test
    fun weightStepper_movesInFivePoundStepsAndWrapsToBodyweight() {
        var d = DraftEntry("Bench", null, 10, 3)
        d = d.step(StepperField.WEIGHT, +1)
        assertEquals(5.0, d.weight!!, 0.001)
        d = d.step(StepperField.WEIGHT, +1)
        assertEquals(10.0, d.weight!!, 0.001)
        d = d.step(StepperField.WEIGHT, -1)
        assertEquals(5.0, d.weight!!, 0.001)
        d = d.step(StepperField.WEIGHT, -1)
        assertNull(d.weight) // below the first plate step → bodyweight
        d = d.step(StepperField.WEIGHT, -1)
        assertNull(d.weight) // stays bodyweight
    }

    @Test
    fun weightStepper_capsAtMax() {
        val d = DraftEntry("Bench", 1000.0, 5, 3).step(StepperField.WEIGHT, +1)
        assertEquals(1000.0, d.weight!!, 0.001)
    }

    @Test
    fun repsStepper_clampsAtZero() {
        var d = DraftEntry("Bench", 135.0, 0, 3)
        d = d.step(StepperField.REPS, -1)
        assertEquals(0, d.reps)
        d = d.step(StepperField.REPS, +1)
        assertEquals(1, d.reps)
    }

    @Test
    fun repsStepper_capsAt999() {
        val d = DraftEntry("Bench", 135.0, 999, 3).step(StepperField.REPS, +1)
        assertEquals(999, d.reps)
    }

    @Test
    fun setsStepper_clampsBetweenOneAnd99() {
        val low = DraftEntry("Bench", 135.0, 5, 1).step(StepperField.SETS, -1)
        assertEquals(1, low.sets)
        val high = DraftEntry("Bench", 135.0, 5, 99).step(StepperField.SETS, +1)
        assertEquals(99, high.sets)
    }

    // ---- DraftEntry: submit payload ----

    @Test
    fun toWorkoutCreate_mapsZeroRepsToNull() {
        val create = DraftEntry("Pull-ups", null, 0, 3).toWorkoutCreate("2026-12-20")
        assertEquals("2026-12-20", create.date)
        assertEquals("Pull-ups", create.exercise)
        assertNull(create.weight)
        assertNull(create.reps) // 0 reps = "no reps recorded", like the web form's empty field
        assertEquals(3, create.sets)
        assertEquals("", create.notes)
    }

    @Test
    fun toWorkoutCreate_keepsRealValues() {
        val create = DraftEntry("Bench", 135.0, 5, 3).toWorkoutCreate("2026-12-20")
        assertEquals(135.0, create.weight!!, 0.001)
        assertEquals(5, create.reps)
    }

    @Test
    fun setSummary_formatsLikeTheToastsShow() {
        assertEquals("Bench · 135 lb × 5 (x4)", setSummary("Bench", 135.0, 5, 4))
        assertEquals("Pull-ups · BW × — (x3)", setSummary("Pull-ups", null, null, 3))
        assertEquals("Curl · 12.5 lb × 12 (x3)", setSummary("Curl", 12.5, 12, 3))
    }
}