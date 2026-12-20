package com.ken.fittrack.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import android.widget.Toast
import com.ken.fittrack.MainActivity
import com.ken.fittrack.R
import com.ken.fittrack.model.PopulateResult

/**
 * Home-screen "Quick Log" widget. The list has four modes ([WidgetMode]):
 *
 *  - LOG (default): "Start from routine ▾", the most recently used exercises
 *    (tap = log one set with the last-used weight/reps/sets), and
 *    "＋ Log another exercise…".
 *  - PICK: the full exercise library; tapping one opens the log form.
 *  - ROUTINE: the user's routines; tapping one seeds today's log from it.
 *  - DETAILS: the log form — weight/reps/sets steppers and "Log ✓".
 *
 * The header opens the full app. The mode is per-process (shared by all
 * widget instances), reset to LOG after every log/populate.
 */
class WorkoutQuickLogWidget : AppWidgetProvider() {

    companion object {
        const val ACTION_LOG_SET = "com.ken.fittrack.widget.ACTION_LOG_SET"
        const val ACTION_SHOW_ROUTINES = "com.ken.fittrack.widget.ACTION_SHOW_ROUTINES"
        const val ACTION_SHOW_PICKER = "com.ken.fittrack.widget.ACTION_SHOW_PICKER"
        const val ACTION_BACK = "com.ken.fittrack.widget.ACTION_BACK"
        const val ACTION_PICK_EXERCISE = "com.ken.fittrack.widget.ACTION_PICK_EXERCISE"
        const val ACTION_STEP = "com.ken.fittrack.widget.ACTION_STEP"
        const val ACTION_LOG_DRAFT = "com.ken.fittrack.widget.ACTION_LOG_DRAFT"
        const val ACTION_POPULATE = "com.ken.fittrack.widget.ACTION_POPULATE"

        const val EXTRA_EXERCISE = "extra_exercise"
        const val EXTRA_WEIGHT = "extra_weight"
        const val EXTRA_REPS = "extra_reps"
        const val EXTRA_SETS = "extra_sets"
        const val EXTRA_FIELD = "extra_field"
        const val EXTRA_DELTA = "extra_delta"
        const val EXTRA_ROUTINE_ID = "extra_routine_id"

        private const val WEIGHT_NONE = -1.0
        private const val REPS_NONE = -1

        fun refreshAndRender(context: Context) {
            WidgetData.refresh()
            render(context)
        }

        fun render(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(
                ComponentName(context, WorkoutQuickLogWidget::class.java)
            )
            mgr.updateAppWidget(ids, buildViews(context))
            // Legacy collection path only: re-query the service adapter so mode
            // changes / steppers redraw rows. On API 31+ the rows ship eagerly
            // with the RemoteViews (and notifyAppWidgetViewDataChanged is a
            // no-op on API 36+, which is exactly why the eager path exists).
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && ids.isNotEmpty()) {
                mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
            }
        }

        fun buildViews(context: Context): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_quick_log)

            val appIntent = Intent(context, MainActivity::class.java)
            val appPi = PendingIntent.getActivity(
                context, 0, appIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            rv.setOnClickPendingIntent(R.id.widget_header, appPi)

            val today = WidgetCache.todaySets
            rv.setTextViewText(R.id.widget_today, if (today > 0) "$today today" else "")

            val rows = WidgetCache.rows()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                rv.setRemoteAdapter(R.id.widget_list, collectionItems(context, rows))
            } else {
                rv.setRemoteAdapter(
                    R.id.widget_list, Intent(context, WidgetAdapterService::class.java)
                )
            }
            rv.setEmptyView(R.id.widget_list, R.id.widget_empty)
            return rv
        }

        /**
         * API 31+: every row's RemoteViews built up front and shipped with each
         * update, so the host never needs to re-query an adapter (which broke
         * on API 36+). Item ids are positions with unstable semantics — a mode
         * change rebinds every row.
         */
        fun collectionItems(
            context: Context,
            rows: List<WidgetRow>
        ): RemoteViews.RemoteCollectionItems {
            val builder = RemoteViews.RemoteCollectionItems.Builder()
            rows.forEachIndexed { position, row ->
                builder.addItem(position.toLong(), WidgetRowViews.build(context, row, position))
            }
            return builder.setHasStableIds(false).setViewTypeCount(2).build()
        }

        /** Toast from any thread — network results arrive off the main thread. */
        fun toast(context: Context, msg: String) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }

        /** Result line for "Start from routine", mirroring the app's Workout tab. */
        fun populateMessage(res: PopulateResult): String {
            val n = res.created.size
            val s = res.skipped.size
            val plural = if (n == 1) "" else "s"
            return when {
                n == 0 && s == 0 -> "\"${res.routine}\" has no exercises yet — add some in the app."
                n == 0 -> "Everything in \"${res.routine}\" is already logged for today."
                s > 0 -> "Added $n exercise$plural from \"${res.routine}\" · skipped $s already logged."
                else -> "Added $n exercise$plural from \"${res.routine}\"."
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        // First install (empty cache): load data off the main thread so the
        // widget is useful right after being added.
        if (WidgetCache.library.isEmpty() && WidgetCache.exercises.isEmpty()) {
            val app = context.applicationContext
            Thread {
                WidgetData.refresh()
                render(app)
            }.start()
        }
        appWidgetManager.updateAppWidget(appWidgetIds, buildViews(context))
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val app = context.applicationContext
        when (intent.action) {
            ACTION_LOG_SET -> {
                val exercise = intent.getStringExtra(EXTRA_EXERCISE) ?: return
                val weight = intent.getDoubleExtra(EXTRA_WEIGHT, WEIGHT_NONE)
                val reps = intent.getIntExtra(EXTRA_REPS, REPS_NONE)
                val sets = intent.getIntExtra(EXTRA_SETS, 1)
                val w = if (weight == WEIGHT_NONE) null else weight
                val r = if (reps == REPS_NONE) null else reps

                // Do the network log off the main thread, then refresh + re-render.
                Thread {
                    val err = WidgetData.logSet(exercise, w, r, sets)
                    toast(app, if (err == null) "Logged ${setSummary(exercise, w, r, sets)}" else "Log failed: $err")
                    refreshAndRender(app)
                }.start()
            }

            ACTION_SHOW_ROUTINES -> { WidgetCache.mode = WidgetMode.ROUTINE; render(app) }
            ACTION_SHOW_PICKER -> { WidgetCache.mode = WidgetMode.PICK; render(app) }
            ACTION_BACK -> { WidgetCache.draft = null; WidgetCache.mode = WidgetMode.LOG; render(app) }

            ACTION_PICK_EXERCISE -> {
                val name = intent.getStringExtra(EXTRA_EXERCISE) ?: return
                WidgetCache.draft = DraftEntry.prefill(name, WidgetCache.lastByExercise[name])
                WidgetCache.mode = WidgetMode.DETAILS
                render(app)
            }

            ACTION_STEP -> {
                val draft = WidgetCache.draft ?: return
                val field = StepperField.values().firstOrNull { it.name == intent.getStringExtra(EXTRA_FIELD) }
                    ?: return
                WidgetCache.draft = draft.step(field, intent.getIntExtra(EXTRA_DELTA, 0))
                render(app)
            }

            ACTION_LOG_DRAFT -> {
                val draft = WidgetCache.draft ?: return
                val summary = setSummary(
                    draft.name, draft.weight,
                    if (draft.reps == 0) null else draft.reps, draft.sets
                )
                Thread {
                    val err = WidgetData.logDraft(draft)
                    WidgetCache.draft = null
                    WidgetCache.mode = WidgetMode.LOG
                    toast(app, if (err == null) "Logged $summary" else "Log failed: $err")
                    refreshAndRender(app)
                }.start()
            }

            ACTION_POPULATE -> {
                val id = intent.getIntExtra(EXTRA_ROUTINE_ID, -1)
                if (id < 0) return
                Thread {
                    val (err, res) = WidgetData.populateRoutine(id)
                    WidgetCache.mode = WidgetMode.LOG
                    val msg = when {
                        err != null -> "Populate failed: $err"
                        res != null -> populateMessage(res)
                        else -> "Populate failed"
                    }
                    toast(app, msg)
                    refreshAndRender(app)
                }.start()
            }
        }
    }
}