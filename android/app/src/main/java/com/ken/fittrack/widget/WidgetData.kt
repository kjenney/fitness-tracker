package com.ken.fittrack.widget

import com.ken.fittrack.Net
import com.ken.fittrack.api.ApiError
import com.ken.fittrack.model.PopulateRequest
import com.ken.fittrack.model.PopulateResult
import kotlinx.coroutines.runBlocking
import java.time.LocalDate

/**
 * Blocking data access for widgets. RemoteViews collections and widget
 * broadcasts run on the main thread and cannot suspend, so every entry point
 * here is a synchronous call (coroutine run on a worker thread internally).
 */
object WidgetData {

    /** Refresh the shared cache from the backend. Returns true on success. */
    fun refresh(): Boolean {
        return runBlocking {
            val today = LocalDate.now().toString()
            val workouts = try {
                val r = Net.api.getWorkouts(null)
                if (r.isSuccessful) r.body() ?: emptyList() else emptyList()
            } catch (e: Exception) { emptyList() }

            WidgetCache.exercises = WidgetModels.build(workouts)
            WidgetCache.lastSet = WidgetCache.exercises.firstOrNull()
            WidgetCache.lastByExercise = WidgetModels.latestByExercise(workouts)

            WidgetCache.library = try {
                val r = Net.api.getExercises()
                if (r.isSuccessful) {
                    (r.body() ?: emptyList()).map { it.name }.sortedBy { it.lowercase() }
                } else emptyList()
            } catch (e: Exception) { emptyList() }

            WidgetCache.routines = try {
                val r = Net.api.getRoutines()
                if (r.isSuccessful) r.body() ?: emptyList() else emptyList()
            } catch (e: Exception) { emptyList() }

            WidgetCache.todaySets = try {
                val r = Net.api.getWorkouts(today)
                if (r.isSuccessful) r.body()?.size ?: 0 else 0
            } catch (e: Exception) { 0 }
            true
        }
    }

    /** Log one set (recent-row tap). Returns null on success, an error message on failure. */
    fun logSet(exercise: String, weight: Double?, reps: Int?, sets: Int): String? {
        return runBlocking {
            try {
                val r = Net.api.createWorkout(
                    com.ken.fittrack.model.WorkoutCreate(
                        date = LocalDate.now().toString(),
                        exercise = exercise,
                        weight = weight,
                        reps = reps,
                        sets = sets,
                        notes = ""
                    )
                )
                if (r.isSuccessful) null else ApiError.message(r)
            } catch (e: Exception) { e.message }
        }
    }

    /** Log the widget form's draft set for today. */
    fun logDraft(draft: DraftEntry): String? {
        return runBlocking {
            try {
                val r = Net.api.createWorkout(draft.toWorkoutCreate(LocalDate.now().toString()))
                if (r.isSuccessful) null else ApiError.message(r)
            } catch (e: Exception) { e.message }
        }
    }

    /** Seed today's log from a routine ("Start from routine"). Pair(err, result) — err null = success. */
    fun populateRoutine(routineId: Int): Pair<String?, PopulateResult?> {
        return runBlocking {
            try {
                val r = Net.api.populateRoutine(routineId, PopulateRequest(LocalDate.now().toString()))
                if (r.isSuccessful) Pair(null, r.body()) else Pair(ApiError.message(r), null)
            } catch (e: Exception) { Pair(e.message, null) }
        }
    }
}