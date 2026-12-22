package com.ken.fittrack.ui

import com.ken.fittrack.model.WorkoutSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure-logic tests for the Workout tab's edit-dialog payload parsing. */
class WorkoutEditTest {

    private val current = WorkoutSet(
        id = 7,
        date = "2026-12-22",
        exercise = "Bench Press",
        weight = 135.0,
        reps = 10,
        sets = 3,
        notes = "belt",
        caloriesBurned = null,
        created_at = null
    )

    // ── formatWeight (prefill) ──────────────────────────────────────────

    @Test
    fun `formatWeight drops meaningless decimals`() {
        assertEquals("135", WorkoutEdit.formatWeight(135.0))
        assertEquals("0", WorkoutEdit.formatWeight(0.0))
    }

    @Test
    fun `formatWeight keeps fractional values`() {
        assertEquals("135.5", WorkoutEdit.formatWeight(135.5))
    }

    @Test
    fun `formatWeight null is empty`() {
        assertEquals("", WorkoutEdit.formatWeight(null))
    }

    // ── parseUpdate (save) ──────────────────────────────────────────────

    @Test
    fun `parseUpdate builds the payload from the dialog fields`() {
        val (payload, err) = WorkoutEdit.parseUpdate(
            current, "Bench Press", "185", "5", "4", "belt + belt"
        )
        assertNull(err)
        assertEquals(
            com.ken.fittrack.model.WorkoutUpdate(
                date = "2026-12-22",
                exercise = "Bench Press",
                weight = 185.0,
                reps = 5,
                sets = 4,
                notes = "belt + belt"
            ),
            payload
        )
    }

    @Test
    fun `parseUpdate keeps the entry's date`() {
        val (payload, _) = WorkoutEdit.parseUpdate(current, "Bench Press", "", "", "", "")
        assertEquals("2026-12-22", payload?.date)
    }

    @Test
    fun `parseUpdate empty weight and reps ship as null so they clear`() {
        val (payload, err) = WorkoutEdit.parseUpdate(current, "Bench Press", "", "", "3", "")
        assertNull(err)
        assertNull(payload?.weight)
        assertNull(payload?.reps)
    }

    @Test
    fun `parseUpdate accepts fractional weight`() {
        val (payload, _) = WorkoutEdit.parseUpdate(current, "Bench Press", "135.5", "10", "3", "")
        assertEquals(135.5, payload?.weight!!, 0.001)
    }

    @Test
    fun `parseUpdate rejects unparseable weight and keeps the dialog open`() {
        val (payload, err) = WorkoutEdit.parseUpdate(current, "Bench Press", "abc", "5", "3", "")
        assertNull(payload)
        assertEquals("Weight must be a number", err)
    }

    @Test
    fun `parseUpdate rejects fractional reps`() {
        val (payload, err) = WorkoutEdit.parseUpdate(current, "Bench Press", "135", "5.5", "3", "")
        assertNull(payload)
        assertEquals("Reps must be a whole number", err)
    }

    @Test
    fun `parseUpdate sets fall back to 1 when empty, zero, or junk`() {
        for (raw in listOf("", "0", "-2", "junk")) {
            val (payload, err) = WorkoutEdit.parseUpdate(current, "Bench Press", "135", "5", raw, "")
            assertNull("sets=$raw should still parse", err)
            assertEquals("sets=$raw", 1, payload?.sets)
        }
    }

    @Test
    fun `parseUpdate requires an exercise`() {
        val (payload, err) = WorkoutEdit.parseUpdate(current, "  ", "135", "5", "3", "")
        assertNull(payload)
        assertEquals("Pick an exercise", err)
    }

    @Test
    fun `parseUpdate trims the exercise name`() {
        val (payload, _) = WorkoutEdit.parseUpdate(current, "  Bench Press  ", "135", "5", "3", "")
        assertEquals("Bench Press", payload?.exercise)
    }
}