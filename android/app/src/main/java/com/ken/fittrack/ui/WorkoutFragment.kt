package com.ken.fittrack.ui

import android.app.AlertDialog
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ken.fittrack.MainActivity
import com.ken.fittrack.Net
import com.ken.fittrack.R
import com.ken.fittrack.api.ApiError
import com.ken.fittrack.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

class WorkoutFragment : Fragment() {

    private var exercises: List<Exercise> = emptyList()
    private var routines: List<Routine> = emptyList()
    private var entries: List<WorkoutSet> = emptyList()
    private var date: LocalDate = LocalDate.now()

    override fun onCreateView(inflater: LayoutInflater, container: android.view.ViewGroup?, savedInstanceState: Bundle?): View {
        return inflater.inflate(R.layout.fragment_workout, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val dp = view.findViewById<DatePicker>(R.id.datePicker)
        dp.init(date.year, date.monthValue - 1, date.dayOfMonth) { _, y, m, d ->
            date = LocalDate.of(y, m + 1, d)
            loadEntries()
        }
        view.findViewById<Button>(R.id.btnAdd).setOnClickListener { submit(view) }
        view.findViewById<Spinner>(R.id.spinnerRoutine).onItemSelectedListener =
            object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) {
                    // Position 0 is the "Start from routine…" placeholder.
                    if (position > 0 && position <= routines.size) {
                        populateFromRoutine(routines[position - 1].id)
                    }
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        view.findViewById<Button>(R.id.btnCreateRoutine).setOnClickListener { createRoutineDialog() }
        view.findViewById<TextView>(R.id.txtListTitle).text = "Logs for ${date.toString()}"
        loadExercises()
        loadRoutines()
        loadEntries()
    }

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
                val spinner = view?.findViewById<Spinner>(R.id.spinnerExercise) ?: return@post
                val names = mutableListOf("Select exercise…")
                names.addAll(list.map { it.name })
                spinner.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, names)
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
            view?.post {
                val spinner = view?.findViewById<Spinner>(R.id.spinnerRoutine) ?: return@post
                val names = mutableListOf(
                    if (list.isEmpty()) "Start from routine… (none yet)" else "Start from routine…"
                )
                names.addAll(list.map { it.name })
                spinner.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, names)
                spinner.isEnabled = list.isNotEmpty()
            }
        }
    }

    /** Seed the selected day's log from a routine (web: "Start from routine…"). */
    private fun populateFromRoutine(routineId: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                try {
                    val resp = Net.api.populateRoutine(routineId, PopulateRequest(date.toString()))
                    if (resp.isSuccessful) Pair(resp.body(), null as String?) else Pair(null, ApiError.message(resp))
                } catch (e: Exception) {
                    Pair(null, e.message)
                }
            }
            val res = outcome.first
            val err = outcome.second
            if (err != null) {
                showRoutineMsg("Failed to populate: $err")
            } else if (res != null) {
                val n = res.created.size
                val s = res.skipped.size
                val plural = if (n == 1) "" else "s"
                val msg = when {
                    n == 0 && s == 0 -> "\"${res.routine}\" has no exercises yet — add some on the Routines tab."
                    n == 0 -> "Everything in \"${res.routine}\" is already logged for ${res.date}."
                    s > 0 -> "Added $n exercise$plural from \"${res.routine}\" · skipped $s already logged."
                    else -> "Added $n exercise$plural from \"${res.routine}\"."
                }
                showRoutineMsg(msg)
                loadEntries()
            }
            // Reset to the placeholder so the same routine can be picked again.
            view?.findViewById<Spinner>(R.id.spinnerRoutine)?.setSelection(0)
        }
    }

    private fun showRoutineMsg(msg: String) {
        view?.post {
            val tv = view?.findViewById<TextView>(R.id.txtRoutineMsg) ?: return@post
            tv.text = msg
            tv.visibility = View.VISIBLE
        }
    }

    /** Turn the selected day's log into a reusable routine (web: "Create Routine" modal). */
    private fun createRoutineDialog() {
        val input = EditText(requireContext())
        input.setText("$date Workout")
        AlertDialog.Builder(requireContext())
            .setTitle("Create Routine")
            .setMessage("Turn this day's workout log into a reusable routine.")
            .setView(input)
            .setPositiveButton("Create") { _, _ -> createRoutineFromWorkouts(input.text.toString().trim()) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun createRoutineFromWorkouts(name: String) {
        if (name.isEmpty()) {
            Toast.makeText(requireContext(), "Enter a routine name", Toast.LENGTH_SHORT).show()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val err = withContext(Dispatchers.IO) {
                try {
                    val resp = Net.api.workoutsToRoutine(RoutineFromWorkouts(name, date.toString()))
                    if (resp.isSuccessful) null else ApiError.message(resp)
                } catch (e: Exception) { e.message }
            }
            if (err != null) {
                Toast.makeText(requireContext(), "Failed to create routine: $err", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(requireContext(), "Routine \"$name\" created", Toast.LENGTH_SHORT).show()
                (activity as? MainActivity)?.showRoutinesTab()
            }
        }
    }

    private fun loadEntries() {
        viewLifecycleOwner.lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                try {
                    val resp = Net.api.getWorkouts(date.toString())
                    if (resp.isSuccessful) resp.body() ?: emptyList() else emptyList()
                } catch (e: Exception) { emptyList() }
            }
            entries = list
            view?.post { renderList() }
        }
    }

    private fun renderList() {
        val rv = view?.findViewById<RecyclerView>(R.id.recyclerWorkouts) ?: return
        rv.layoutManager = LinearLayoutManager(requireContext())
        rv.adapter = WorkoutAdapter(entries) { w -> editSetDialog(w) }
        view?.findViewById<TextView>(R.id.txtEmpty)?.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        rv.visibility = if (entries.isEmpty()) View.GONE else View.VISIBLE
    }

    /**
     * Tap a logged set -> edit dialog (web: the inline row-edit form).
     * Delete used to be the bare row tap; it now lives behind the dialog's
     * Delete button. Validation errors keep the dialog open.
     */
    private fun editSetDialog(w: WorkoutSet) {
        val dialogView = LayoutInflater.from(requireContext())
            .inflate(R.layout.dialog_workout_edit, null)
        val spinner = dialogView.findViewById<Spinner>(R.id.spDialogExercise)
        val names = exercises.map { it.name }.toMutableList()
        // The log's exercise is free text and may not be in the library
        // (imports, older rows) — keep it selectable instead of silently
        // renaming the row on save.
        if (w.exercise !in names) names.add(0, w.exercise)
        spinner.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, names)
        spinner.setSelection(names.indexOf(w.exercise))
        val editWeight = dialogView.findViewById<EditText>(R.id.etDialogWeight)
        editWeight.setText(WorkoutEdit.formatWeight(w.weight))
        dialogView.findViewById<EditText>(R.id.etDialogReps).setText(w.reps?.toString() ?: "")
        dialogView.findViewById<EditText>(R.id.etDialogSets).setText(w.sets.toString())
        dialogView.findViewById<EditText>(R.id.etDialogNotes).setText(w.notes ?: "")

        val dialog = AlertDialog.Builder(requireContext())
            .setTitle("Edit Set")
            .setView(dialogView)
            .setPositiveButton("Save", null) // listener wired below so bad input keeps it open
            .setNeutralButton("Delete") { _, _ -> deleteSet(w.id) }
            .setNegativeButton("Cancel", null)
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val (payload, err) = WorkoutEdit.parseUpdate(
                w,
                spinner.selectedItem?.toString() ?: "",
                editWeight.text.toString(),
                dialogView.findViewById<EditText>(R.id.etDialogReps).text.toString(),
                dialogView.findViewById<EditText>(R.id.etDialogSets).text.toString(),
                dialogView.findViewById<EditText>(R.id.etDialogNotes).text.toString()
            )
            if (payload == null) {
                Toast.makeText(requireContext(), err, Toast.LENGTH_SHORT).show()
            } else {
                dialog.dismiss()
                saveSetEdit(w.id, payload)
            }
        }
    }

    private fun saveSetEdit(id: Int, body: WorkoutUpdate) {
        viewLifecycleOwner.lifecycleScope.launch {
            val err = withContext(Dispatchers.IO) {
                try {
                    val resp = Net.api.updateWorkout(id, body)
                    if (resp.isSuccessful) null else ApiError.message(resp)
                } catch (e: Exception) { e.message }
            }
            if (err != null) {
                Toast.makeText(requireContext(), "Failed to save: $err", Toast.LENGTH_LONG).show()
            } else {
                loadEntries()
            }
        }
    }

    private fun deleteSet(id: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                try { Net.api.deleteWorkout(id) } catch (e: Exception) {}
            }
            loadEntries()
        }
    }

    private fun submit(root: View) {
        val spinner = root.findViewById<Spinner>(R.id.spinnerExercise)
        val name = spinner.selectedItem?.toString() ?: ""
        if (name == "Select exercise…" || name.isEmpty()) {
            Toast.makeText(requireContext(), "Pick an exercise", Toast.LENGTH_SHORT).show()
            return
        }
        val weight = root.findViewById<EditText>(R.id.editWeight).text.toString().toDoubleOrNull()
        val reps = root.findViewById<EditText>(R.id.editReps).text.toString().toIntOrNull()
        val sets = root.findViewById<EditText>(R.id.editSets).text.toString().toIntOrNull() ?: 1
        val notes = root.findViewById<EditText>(R.id.editNotes).text.toString()
        val body = WorkoutCreate(date.toString(), name, weight, reps, sets, notes)
        viewLifecycleOwner.lifecycleScope.launch {
            val err = withContext(Dispatchers.IO) {
                try {
                    val resp = Net.api.createWorkout(body)
                    if (resp.isSuccessful) null else "HTTP ${resp.code()}"
                } catch (e: Exception) { e.message }
            }
            if (err != null) {
                Toast.makeText(requireContext(), "Error: $err", Toast.LENGTH_LONG).show()
            } else {
                root.findViewById<EditText>(R.id.editWeight).text = null
                root.findViewById<EditText>(R.id.editReps).text = null
                loadEntries()
            }
        }
    }
}

class WorkoutAdapter(
    private val items: List<WorkoutSet>,
    private val onEdit: (WorkoutSet) -> Unit
) : RecyclerView.Adapter<WorkoutAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val txt: TextView = view.findViewById(R.id.txtRow)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.row_entry, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val w = items[position]
        holder.txt.text = buildString {
            append(w.exercise)
            if (w.weight != null) append(" · ${w.weight} lb")
            if (w.reps != null) append(" x ${w.reps}")
            append(" (x${w.sets} sets)")
            if (!w.notes.isNullOrEmpty()) append(" — ${w.notes}")
        }
        holder.itemView.setOnClickListener { onEdit(w) }
    }

    override fun getItemCount() = items.size
}
