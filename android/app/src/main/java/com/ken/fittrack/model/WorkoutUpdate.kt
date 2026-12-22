package com.ken.fittrack.model

/**
 * Payload for PATCH api/workouts/{id}/ — mirrors the web client's row-edit
 * form. weight/reps are nullable so clearing them ships explicit nulls
 * (Net's Gson converter is serializeNulls) and the stored values clear,
 * exactly like the routines edit path.
 */
data class WorkoutUpdate(
    val date: String,
    val exercise: String,
    val weight: Double?,
    val reps: Int?,
    val sets: Int,
    val notes: String
)