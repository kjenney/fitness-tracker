package com.ken.fittrack.api

import com.ken.fittrack.model.BodyComp
import com.ken.fittrack.model.BodyCompCreate
import com.ken.fittrack.model.Exercise
import com.ken.fittrack.model.FoodCreate
import com.ken.fittrack.model.FoodEntry
import com.ken.fittrack.model.PopulateRequest
import com.ken.fittrack.model.PopulateResult
import com.ken.fittrack.model.Routine
import com.ken.fittrack.model.RoutineCreate
import com.ken.fittrack.model.RoutineFromWorkouts
import com.ken.fittrack.model.Summary
import com.ken.fittrack.model.WorkoutCreate
import com.ken.fittrack.model.WorkoutSet
import com.ken.fittrack.model.WorkoutUpdate
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface FitTrackApi {

    @GET("api/summary/")
    suspend fun getSummary(): Response<Summary>

    @GET("api/exercises/")
    suspend fun getExercises(): Response<List<Exercise>>

    @GET("api/workouts/")
    suspend fun getWorkouts(@Query("date") date: String?): Response<List<WorkoutSet>>

    @POST("api/workouts/")
    suspend fun createWorkout(@Body body: WorkoutCreate): Response<WorkoutSet>

    /** Edit a logged set (the Workout tab's tap-a-row dialog). Mirrors the
     *  web client's `workouts.update` — same PATCH endpoint, same payload. */
    @PATCH("api/workouts/{id}/")
    suspend fun updateWorkout(@Path("id") id: Int, @Body body: WorkoutUpdate): Response<WorkoutSet>

    @DELETE("api/workouts/{id}/")
    suspend fun deleteWorkout(@Path("id") id: Int): Response<Unit>

    @GET("api/food/")
    suspend fun getFood(@Query("date") date: String?): Response<List<FoodEntry>>

    @POST("api/food/")
    suspend fun createFood(@Body body: FoodCreate): Response<FoodEntry>

    @DELETE("api/food/{id}/")
    suspend fun deleteFood(@Path("id") id: Int): Response<Unit>

    @GET("api/bodycomp/")
    suspend fun getBodyComp(): Response<List<BodyComp>>

    @POST("api/bodycomp/")
    suspend fun createBodyComp(@Body body: BodyCompCreate): Response<BodyComp>

    @DELETE("api/bodycomp/{id}/")
    suspend fun deleteBodyComp(@Path("id") id: Int): Response<Unit>

    @GET("api/routines/")
    suspend fun getRoutines(): Response<List<Routine>>

    @POST("api/routines/")
    suspend fun createRoutine(@Body body: RoutineCreate): Response<Routine>

    @PATCH("api/routines/{id}/")
    suspend fun updateRoutine(@Path("id") id: Int, @Body body: RoutineCreate): Response<Routine>

    @DELETE("api/routines/{id}/")
    suspend fun deleteRoutine(@Path("id") id: Int): Response<Unit>

    /** Seed a day's workout log with the routine's exercises. */
    @POST("api/routines/{id}/populate/")
    suspend fun populateRoutine(@Path("id") id: Int, @Body body: PopulateRequest): Response<PopulateResult>

    /** Turn a day's workout log into a reusable routine. */
    @POST("api/workouts/to-routine/")
    suspend fun workoutsToRoutine(@Body body: RoutineFromWorkouts): Response<Routine>
}
