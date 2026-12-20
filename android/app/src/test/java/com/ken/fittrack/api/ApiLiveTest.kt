package com.ken.fittrack.api

import com.ken.fittrack.model.Summary
import com.google.gson.GsonBuilder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Integration test: hits the live Django backend at 127.0.0.1:8000.
 * Skipped gracefully (returns) if the backend is not running, so the
 * suite still passes in CI where no backend exists.
 */
class ApiLiveTest {

    // Defaults to the live backend; override with FITTRACK_API_BASE to point
    // the suite at a local dev server (e.g. http://127.0.0.1:8000/).
    private val base = System.getenv("FITTRACK_API_BASE")
        ?: "http://diffuser.tail4f5ca.ts.net:8080/"

    private fun buildRetrofit(): Retrofit = Retrofit.Builder()
        .baseUrl(base)
        .client(OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build())
        // Mirrors Net's converter (serializeNulls) so the payloads here are
        // the ones the app actually sends.
        .addConverterFactory(GsonConverterFactory.create(GsonBuilder().serializeNulls().create()))
        .build()

    @Test
    fun getSummary_returnsValidShape() = runBlocking {
        val api = buildRetrofit().create(FitTrackApi::class.java)
        val resp = runCatching { api.getSummary() }
        if (resp.isFailure) {
            // Backend not reachable in this environment — skip.
            return@runBlocking
        }
        val body = resp.getOrNull()?.body()
        assertNotNull(body)
        val s = body!!
        assertTrue(s.today.calorieTarget > 0)
        assertTrue(s.calories7d.size == 7)
        assertNotNull(s.workouts7d)
        assertTrue(s.workouts7d.entries >= 0)
    }

    @Test
    fun getExercises_returnsList() = runBlocking {
        val api = buildRetrofit().create(FitTrackApi::class.java)
        val resp = runCatching { api.getExercises() }
        if (resp.isFailure) return@runBlocking
        val list = resp.getOrNull()?.body()
        assertNotNull(list)
        assertTrue(list!!.isNotEmpty())
        assertTrue(list.all { it.name.isNotBlank() })
    }

    @Test
    fun createAndDeleteWorkout_roundTrip() = runBlocking {
        val api = buildRetrofit().create(FitTrackApi::class.java)
        val resp = runCatching { api.getSummary() }
        if (resp.isFailure) return@runBlocking // backend down

        val body = com.ken.fittrack.model.WorkoutCreate(
            date = "2026-11-16",
            exercise = "API Test Set",
            weight = 100.0,
            reps = 5,
            sets = 1,
            notes = "created by ApiLiveTest — safe to delete"
        )
        val created = api.createWorkout(body)
        assertTrue(created.isSuccessful)
        val w = created.body()!!
        assertEquals("API Test Set", w.exercise)
        assertEquals(100.0, w.weight!!, 0.001)

        val deleted = api.deleteWorkout(w.id)
        assertTrue(deleted.isSuccessful)
    }

    @Test
    fun routines_createPopulateDelete_roundTrip() = runBlocking {
        val api = buildRetrofit().create(FitTrackApi::class.java)
        val exResp = runCatching { api.getExercises() }
        if (exResp.isFailure) return@runBlocking // backend down
        val exList = exResp.getOrNull()?.body() ?: emptyList()
        if (exList.isEmpty()) return@runBlocking // nothing to build a routine from

        val name = "Android API Test Routine ${System.currentTimeMillis()}"
        val created = api.createRoutine(
            com.ken.fittrack.model.RoutineCreate(name, listOf(
                com.ken.fittrack.model.RoutineExerciseCreate(
                    exercise = exList[0].id, weight = 135.0, reps = 10, sets = 3, notes = "test"
                )
            ))
        )
        assertTrue(created.isSuccessful)
        val routine = created.body()!!
        assertEquals(name, routine.name)
        assertEquals(1, routine.exercises?.size)
        assertEquals(exList[0].name, routine.exercises!![0].exerciseName)

        // Edit in place: sending the row id back updates the row instead of
        // delete + recreate, so ids stay stable across saves.
        val rowId = routine.exercises!![0].id
        val patched = api.updateRoutine(routine.id, com.ken.fittrack.model.RoutineCreate(name, listOf(
            com.ken.fittrack.model.RoutineExerciseCreate(
                id = rowId, exercise = exList[0].id, weight = 185.0, reps = 5, sets = 3, notes = "belt"
            )
        )))
        assertTrue(patched.isSuccessful)
        val patchedRow = patched.body()!!.exercises!![0]
        assertEquals(rowId, patchedRow.id)
        assertEquals(185.0, patchedRow.weight!!, 0.001)

        // Clearing weight/reps ships explicit nulls and clears the stored values.
        val cleared = api.updateRoutine(routine.id, com.ken.fittrack.model.RoutineCreate(name, listOf(
            com.ken.fittrack.model.RoutineExerciseCreate(
                id = rowId, exercise = exList[0].id, weight = null, reps = null, sets = 1, notes = ""
            )
        )))
        assertTrue(cleared.isSuccessful)
        assertNull(cleared.body()!!.exercises!![0].weight)
        assertNull(cleared.body()!!.exercises!![0].reps)

        // Populate a throwaway date, then clean up the created entries.
        val testDate = "2026-01-02"
        val pop = api.populateRoutine(routine.id, com.ken.fittrack.model.PopulateRequest(testDate))
        assertTrue(pop.isSuccessful)
        val popBody = pop.body()!!
        assertEquals(name, popBody.routine)
        assertEquals(testDate, popBody.date)
        assertEquals(1, popBody.created.size + popBody.skipped.size)
        for (w in popBody.created) api.deleteWorkout(w.id)

        // The routine shows up in the list.
        val list = api.getRoutines().body() ?: emptyList()
        assertTrue(list.any { it.id == routine.id })

        assertTrue(api.deleteRoutine(routine.id).isSuccessful)
    }
}
