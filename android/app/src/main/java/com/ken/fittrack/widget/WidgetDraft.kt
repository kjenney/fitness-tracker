package com.ken.fittrack.widget

import com.ken.fittrack.model.WorkoutCreate

/** Which number a [WidgetRow.Step] adjusts in the widget's log form. */
enum class StepperField { WEIGHT, REPS, SETS }

/** "135 lb" / "132.5 lb" / "BW" — shared by the form and the toasts. */
fun formatWeight(w: Double?): String = when {
    w == null -> "BW"
    w % 1.0 == 0.0 -> "${w.toLong()} lb"
    else -> "$w lb"
}

/** One-line summary of a set, e.g. "Bench · 135 lb × 5 (x4)". */
fun setSummary(exercise: String, weight: Double?, reps: Int?, sets: Int): String =
    "$exercise · ${formatWeight(weight)} × ${if (reps == null) "—" else reps} (x$sets)"

/**
 * Editable draft of a set for the widget's log form (DETAILS mode). Pure data
 * with clamped steppers, so the whole form is unit-testable without Android.
 *
 * Weight semantics: null means bodyweight; the stepper moves in 5 lb steps
 * (matching the web form) and dropping below the first step returns to
 * bodyweight. Reps 0 means "no reps recorded" and ships as null, like the
 * web form's empty reps field.
 */
data class DraftEntry(
    val name: String,
    val weight: Double?,
    val reps: Int,
    val sets: Int
) {
    companion object {
        const val WEIGHT_STEP = 5.0
        const val WEIGHT_MAX = 1000.0
        const val REPS_MAX = 999
        const val SETS_MIN = 1
        const val SETS_MAX = 99

        /** Seed the form from an exercise's most recent log (null = never logged). */
        fun prefill(name: String, last: WidgetEntry?): DraftEntry = DraftEntry(
            name = name,
            weight = last?.lastWeight,
            reps = last?.lastReps ?: 0,
            sets = last?.lastSets ?: 1
        )
    }

    fun weightLabel(): String = formatWeight(weight)

    fun repsLabel(): String = "× $reps"

    fun setsLabel(): String = "× $sets"

    /** The set this draft would log today; reps 0 ships as null (web parity). */
    fun toWorkoutCreate(date: String): WorkoutCreate = WorkoutCreate(
        date = date,
        exercise = name,
        weight = weight,
        reps = if (reps == 0) null else reps,
        sets = sets,
        notes = ""
    )

    /** Copy with one stepper delta applied, clamped at both ends. */
    fun step(field: StepperField, delta: Int): DraftEntry = when (field) {
        StepperField.WEIGHT -> copy(weight = stepWeight(delta))
        StepperField.REPS -> copy(reps = (reps + delta).coerceIn(0, REPS_MAX))
        StepperField.SETS -> copy(sets = (sets + delta).coerceIn(SETS_MIN, SETS_MAX))
    }

    private fun stepWeight(delta: Int): Double? {
        val next = (weight ?: 0.0) + delta * WEIGHT_STEP
        return when {
            next <= 0.0 -> null    // below the first plate step → bodyweight
            next > WEIGHT_MAX -> WEIGHT_MAX
            else -> next
        }
    }
}