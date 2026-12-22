package com.ken.fittrack.ui

import com.ken.fittrack.model.WorkoutSet
import com.ken.fittrack.model.WorkoutUpdate

/**
 * Pure logic behind the Workout tab's edit dialog, kept out of the fragment
 * so it is unit-testable without Robolectric. Mirrors the web client's
 * WorkoutTab edit form (App.jsx saveEdit).
 */
object WorkoutEdit {

    /**
     * Weight field prefill: 135.0 -> "135" (drop the meaningless decimal),
     * 135.5 -> "135.5", null -> "".
     */
    fun formatWeight(weight: Double?): String {
        if (weight == null) return ""
        return if (weight % 1.0 == 0.0) weight.toLong().toString() else weight.toString()
    }

    /**
     * Build the PATCH payload from the dialog's fields.
     *
     * Empty weight/reps become null (explicit nulls clear the stored values —
     * see WorkoutUpdate). Sets fall back to 1 when empty/invalid/below 1,
     * like the web form's `d.sets ? +d.sets : 1`.
     *
     * @return (payload, null) on success, or (null, errorMessage) when a
     *         field can't be parsed — the dialog stays open on that path.
     */
    fun parseUpdate(
        current: WorkoutSet,
        exercise: String,
        weight: String,
        reps: String,
        sets: String,
        notes: String
    ): Pair<WorkoutUpdate?, String?> {
        val name = exercise.trim()
        if (name.isEmpty()) return Pair(null, "Pick an exercise")

        val w = weight.trim()
        val weightVal: Double? = if (w.isEmpty()) null else w.toDoubleOrNull()
        if (w.isNotEmpty() && weightVal == null) return Pair(null, "Weight must be a number")

        val r = reps.trim()
        val repsVal: Int? = if (r.isEmpty()) null else r.toIntOrNull()
        if (r.isNotEmpty() && repsVal == null) return Pair(null, "Reps must be a whole number")

        val setsVal = (sets.trim().toIntOrNull() ?: 1).coerceAtLeast(1)

        return Pair(
            WorkoutUpdate(
                date = current.date,
                exercise = name,
                weight = weightVal,
                reps = repsVal,
                sets = setsVal,
                notes = notes
            ),
            null
        )
    }
}