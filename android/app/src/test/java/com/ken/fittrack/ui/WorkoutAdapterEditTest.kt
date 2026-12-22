package com.ken.fittrack.ui

import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Spinner
import androidx.recyclerview.widget.RecyclerView
import com.ken.fittrack.MainActivity
import com.ken.fittrack.R
import com.ken.fittrack.model.WorkoutSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/**
 * Tapping a logged set must open the edit flow with the whole row — not
 * delete it (the old bare-tap behavior). Also pins the edit-dialog layout's
 * field ids so a rename can't silently break the prefill.
 */
@RunWith(RobolectricTestRunner::class)
class WorkoutAdapterEditTest {

    private fun set(id: Int, exercise: String = "Bench Press") = WorkoutSet(
        id = id,
        date = "2026-12-22",
        exercise = exercise,
        weight = 135.0,
        reps = 10,
        sets = 3,
        notes = null,
        caloriesBurned = null,
        created_at = null
    )

    @Test
    fun `row click hands the whole set to the edit callback`() {
        val activity = Robolectric.setupActivity(MainActivity::class.java)
        val items = listOf(set(7), set(8, "Squat"))
        var tapped: WorkoutSet? = null
        val adapter = WorkoutAdapter(items) { tapped = it }

        val parent = FrameLayout(activity)
        val holder = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(holder, 0)
        holder.itemView.performClick()

        assertEquals(items[0], tapped)
    }

    @Test
    fun `edit dialog layout carries every field the dialog fills`() {
        val activity = Robolectric.setupActivity(MainActivity::class.java)
        val inflater = android.view.LayoutInflater.from(activity)
        val root = inflater.inflate(R.layout.dialog_workout_edit, null)

        assertNotNull(root.findViewById<Spinner>(R.id.spDialogExercise))
        assertNotNull(root.findViewById<EditText>(R.id.etDialogWeight))
        assertNotNull(root.findViewById<EditText>(R.id.etDialogReps))
        assertNotNull(root.findViewById<EditText>(R.id.etDialogSets))
        assertNotNull(root.findViewById<EditText>(R.id.etDialogNotes))
    }
}