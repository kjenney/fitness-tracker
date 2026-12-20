package com.ken.fittrack.ui

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ken.fittrack.Net
import com.ken.fittrack.R
import com.ken.fittrack.api.ApiError
import com.ken.fittrack.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Native port of the web app's Routines tab: create/edit/delete routines
 * (each routine = a name plus exercises with default weight/reps/sets/notes),
 * with the saved-routines list underneath.
 */
class RoutinesFragment : Fragment() {

    private var exercises: List<Exercise> = emptyList()
    private var routines: List<Routine> = emptyList()

    /** One form row per exercise: the saved RoutineExercise id (null = new
     *  row) plus its inflated views — live values live in the views. The id
     *  rides back on save so edits update rows in place instead of delete +
     *  recreate (mirrors the web client's payload). */
    private class FormRow(val id: Int?, val view: View)
    private val formRows = mutableListOf<FormRow>()
    private var editingId: Int? = null

    /** Edit tapped before the exercise library finished loading — apply once it arrives. */
    private var pendingEdit: Routine? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_routines, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<Button>(R.id.btnAddExercise).setOnClickListener { addExerciseDialog() }
        view.findViewById<Button>(R.id.btnSaveRoutine).setOnClickListener { saveRoutine() }
        view.findViewById<Button>(R.id.btnCancel).setOnClickListener { resetForm() }
        loadExercises()
        loadRoutines()
    }

    // ── data loading ──

    private fun loadExercises() {
        viewLifecycleOwner.lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                try {
                    val resp = Net.api.getExercises()
                    if (resp.isSuccessful) resp.body() ?: emptyList() else emptyList()
                } catch (e: Exception) { emptyList() }
            }
            exercises = list
            view?.post {
                pendingEdit?.let { p ->
                    pendingEdit = null
                    editRoutine(p)
                }
            }
        }
    }

    private fun loadRoutines() {
        viewLifecycleOwner.lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                try {
                    val resp = Net.api.getRoutines()
                    if (resp.isSuccessful) resp.body() ?: emptyList() else emptyList()
                } catch (e: Exception) { emptyList() }
            }
            routines = list
            view?.post { renderSaved() }
        }
    }

    // ── form rows ──

    private fun container(): LinearLayout =
        requireView().findViewById(R.id.containerExercises)

    private fun exerciseIdOf(row: View): Int? {
        val pos = row.findViewById<Spinner>(R.id.spinnerRowExercise).selectedItemPosition
        return exercises.getOrNull(pos)?.id
    }

    private fun addRow(id: Int?, exerciseId: Int?, weight: String, reps: String, sets: String, notes: String) {
        val row = LayoutInflater.from(requireContext())
            .inflate(R.layout.row_routine_exercise, container(), false)
        val spinner = row.findViewById<Spinner>(R.id.spinnerRowExercise)
        val names = exercises.map { it.name }
        spinner.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, names)
        val pos = exercises.indexOfFirst { it.id == exerciseId }
        if (pos >= 0) spinner.setSelection(pos)
        if (weight.isNotEmpty()) row.findViewById<EditText>(R.id.editRowWeight).setText(weight)
        if (reps.isNotEmpty()) row.findViewById<EditText>(R.id.editRowReps).setText(reps)
        row.findViewById<EditText>(R.id.editRowSets).setText(sets)
        if (notes.isNotEmpty()) row.findViewById<EditText>(R.id.editRowNotes).setText(notes)
        row.findViewById<Button>(R.id.btnRemoveRow).setOnClickListener {
            formRows.removeAll { it.view == row }
            container().removeView(row)
        }
        formRows.add(FormRow(id, row))
        container().addView(row)
    }

    private fun addExerciseDialog() {
        if (exercises.isEmpty()) {
            Toast.makeText(requireContext(), "No exercises in the library yet", Toast.LENGTH_SHORT).show()
            return
        }
        val names = exercises.map { it.name }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle("Add Exercise")
            .setItems(names) { _, which ->
                // The same exercise may sit in two rows (e.g. band work at
                // two different default weights), so always add it.
                val ex = exercises[which]
                addRow(null, ex.id, "", "", "1", "")
            }
            .show()
    }

    private fun collectRows(): List<RoutineExerciseCreate> {
        val out = mutableListOf<RoutineExerciseCreate>()
        for (formRow in formRows) {
            val row = formRow.view
            val exId = exerciseIdOf(row) ?: continue
            val weight = row.findViewById<EditText>(R.id.editRowWeight).text.toString().toDoubleOrNull()
            val reps = row.findViewById<EditText>(R.id.editRowReps).text.toString().toIntOrNull()
            val sets = row.findViewById<EditText>(R.id.editRowSets).text.toString().toIntOrNull() ?: 1
            val notes = row.findViewById<EditText>(R.id.editRowNotes).text.toString()
            out.add(RoutineExerciseCreate(formRow.id, exId, weight, reps, sets, notes))
        }
        return out
    }

    // ── create / edit / delete ──

    private fun saveRoutine() {
        val name = requireView().findViewById<EditText>(R.id.editRoutineName).text.toString().trim()
        if (name.isEmpty()) {
            Toast.makeText(requireContext(), "Enter a routine name", Toast.LENGTH_SHORT).show()
            return
        }
        val body = RoutineCreate(name, collectRows())
        val id = editingId
        viewLifecycleOwner.lifecycleScope.launch {
            val err = withContext(Dispatchers.IO) {
                try {
                    val resp = if (id != null) Net.api.updateRoutine(id, body) else Net.api.createRoutine(body)
                    if (resp.isSuccessful) null else ApiError.message(resp)
                } catch (e: Exception) { e.message }
            }
            if (err != null) {
                Toast.makeText(requireContext(), "Error: $err", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(requireContext(), if (id != null) "Routine updated" else "Routine created", Toast.LENGTH_SHORT).show()
                resetForm()
                loadRoutines()
            }
        }
    }

    private fun resetForm() {
        editingId = null
        requireView().findViewById<EditText>(R.id.editRoutineName).text = null
        formRows.clear()
        container().removeAllViews()
        requireView().findViewById<Button>(R.id.btnSaveRoutine).text = "Create Routine"
        requireView().findViewById<Button>(R.id.btnCancel).visibility = View.GONE
    }

    private fun editRoutine(r: Routine) {
        if (exercises.isEmpty()) {
            pendingEdit = r
            return
        }
        resetForm()
        editingId = r.id
        requireView().findViewById<EditText>(R.id.editRoutineName).setText(r.name)
        for (ex in r.exercises ?: emptyList()) {
            addRow(
                ex.id,
                ex.exercise,
                ex.weight?.toString() ?: "",
                ex.reps?.toString() ?: "",
                ex.sets.toString(),
                ex.notes ?: ""
            )
        }
        requireView().findViewById<Button>(R.id.btnSaveRoutine).text = "Save Routine"
        requireView().findViewById<Button>(R.id.btnCancel).visibility = View.VISIBLE
        requireView().findViewById<ScrollView>(R.id.scrollRoot).smoothScrollTo(0, 0)
    }

    private fun confirmDelete(r: Routine) {
        AlertDialog.Builder(requireContext())
            .setTitle("Delete routine?")
            .setMessage("\"${r.name}\" and its exercise defaults will be deleted. Logged workouts are not affected.")
            .setPositiveButton("Delete") { _, _ -> deleteRoutine(r) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteRoutine(r: Routine) {
        viewLifecycleOwner.lifecycleScope.launch {
            val err = withContext(Dispatchers.IO) {
                try {
                    val resp = Net.api.deleteRoutine(r.id)
                    if (resp.isSuccessful) null else ApiError.message(resp)
                } catch (e: Exception) { e.message }
            }
            if (err != null) {
                Toast.makeText(requireContext(), "Error: $err", Toast.LENGTH_LONG).show()
            }
            if (editingId == r.id) resetForm()
            loadRoutines()
        }
    }

    // ── saved list ──

    private fun renderSaved() {
        val rv = view?.findViewById<RecyclerView>(R.id.recyclerRoutines) ?: return
        rv.layoutManager = LinearLayoutManager(requireContext())
        rv.adapter = RoutineAdapter(
            routines,
            onEdit = { r -> editRoutine(r) },
            onDelete = { r -> confirmDelete(r) }
        )
        view?.findViewById<TextView>(R.id.txtEmptyRoutines)?.visibility =
            if (routines.isEmpty()) View.VISIBLE else View.GONE
        rv.visibility = if (routines.isEmpty()) View.GONE else View.VISIBLE
    }
}

class RoutineAdapter(
    private val items: List<Routine>,
    private val onEdit: (Routine) -> Unit,
    private val onDelete: (Routine) -> Unit
) : RecyclerView.Adapter<RoutineAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val txtName: TextView = view.findViewById(R.id.txtRoutineName)
        val txtExercises: TextView = view.findViewById(R.id.txtRoutineExercises)
        val btnEdit: Button = view.findViewById(R.id.btnEditRoutine)
        val btnDelete: Button = view.findViewById(R.id.btnDeleteRoutine)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.row_routine, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val r = items[position]
        holder.txtName.text = r.name
        val names = r.exercises?.map { it.exerciseName } ?: emptyList()
        holder.txtExercises.text = if (names.isEmpty()) "No exercises" else names.joinToString(", ")
        holder.btnEdit.setOnClickListener { onEdit(r) }
        holder.btnDelete.setOnClickListener { onDelete(r) }
    }

    override fun getItemCount() = items.size
}