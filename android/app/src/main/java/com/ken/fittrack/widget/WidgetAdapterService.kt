package com.ken.fittrack.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import com.ken.fittrack.R

/**
 * Backs the Quick Log widget's ListView. RemoteViewsCollection adapters run on
 * a binder thread and cannot suspend, so rows are read from the synchronous
 * [WidgetCache] that [WorkoutQuickLogWidget] keeps populated.
 */
class WidgetAdapterService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        EntryFactory(applicationContext)

    private class EntryFactory(private val context: Context) : RemoteViewsFactory {

        private var rows: List<WidgetRow> = emptyList()

        override fun onCreate() {}

        override fun onDataSetChanged() {
            rows = WidgetCache.rows()
        }

        override fun onDestroy() {}

        override fun getViewAt(position: Int): RemoteViews {
            return when (val row = rows.getOrNull(position)) {
                is WidgetRow.Step -> buildStep(row)
                else -> buildSimple(row, position)
            }
        }

        /** Tap rows and title rows share the widget_row layout. */
        private fun buildSimple(row: WidgetRow?, position: Int): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_row)
            if (row == null) return rv
            when (row) {
                is WidgetRow.Tap -> {
                    rv.setTextViewText(R.id.row_name, row.label)
                    rv.setTextViewText(R.id.row_last, row.sub ?: "")
                    rv.setViewVisibility(R.id.row_last, if (row.sub != null) View.VISIBLE else View.GONE)
                    rv.setImageViewResource(R.id.row_icon, iconFor(row.kind))
                    val isBack = row.kind == WidgetRow.Tap.Kind.BACK
                    rv.setViewVisibility(R.id.row_icon, if (isBack) View.GONE else View.VISIBLE)
                    rv.setViewVisibility(R.id.row_chevron, if (isBack) View.GONE else View.VISIBLE)
                    rv.setOnClickPendingIntent(R.id.row_root, tapIntent(row, position))
                }
                is WidgetRow.Title -> {
                    rv.setTextViewText(R.id.row_name, row.text)
                    rv.setViewVisibility(R.id.row_icon, View.GONE)
                    rv.setViewVisibility(R.id.row_last, View.GONE)
                    rv.setViewVisibility(R.id.row_chevron, View.GONE)
                }
                is WidgetRow.Step -> { /* stepper rows are built by buildStep */ }
            }
            return rv
        }

        /** Weight / reps / sets stepper rows get their own layout. */
        private fun buildStep(row: WidgetRow.Step): RemoteViews {
            val rv = RemoteViews(context.packageName, R.layout.widget_row_step)
            rv.setTextViewText(R.id.row_label, row.label)
            rv.setTextViewText(R.id.row_value, row.value)
            rv.setOnClickPendingIntent(R.id.row_minus, stepIntent(row.field, -1))
            rv.setOnClickPendingIntent(R.id.row_plus, stepIntent(row.field, +1))
            return rv
        }

        private fun iconFor(kind: WidgetRow.Tap.Kind): Int = when (kind) {
            WidgetRow.Tap.Kind.SHOW_PICKER -> R.drawable.ic_add
            WidgetRow.Tap.Kind.LOG_DRAFT -> R.drawable.ic_check
            WidgetRow.Tap.Kind.SHOW_ROUTINES, WidgetRow.Tap.Kind.POPULATE_ROUTINE -> R.drawable.ic_routine
            else -> R.drawable.ic_workout
        }

        private fun tapIntent(row: WidgetRow.Tap, position: Int): PendingIntent {
            val i = Intent(context, WorkoutQuickLogWidget::class.java)
            val code: Int
            when (row.kind) {
                WidgetRow.Tap.Kind.BACK -> {
                    i.action = WorkoutQuickLogWidget.ACTION_BACK
                    code = 2000
                }
                WidgetRow.Tap.Kind.SHOW_ROUTINES -> {
                    i.action = WorkoutQuickLogWidget.ACTION_SHOW_ROUTINES
                    code = 2001
                }
                WidgetRow.Tap.Kind.SHOW_PICKER -> {
                    i.action = WorkoutQuickLogWidget.ACTION_SHOW_PICKER
                    code = 2002
                }
                WidgetRow.Tap.Kind.LOG_RECENT -> {
                    i.action = WorkoutQuickLogWidget.ACTION_LOG_SET
                    i.putExtra(WorkoutQuickLogWidget.EXTRA_EXERCISE, row.exercise)
                    i.putExtra(WorkoutQuickLogWidget.EXTRA_WEIGHT, row.weight ?: -1.0)
                    i.putExtra(WorkoutQuickLogWidget.EXTRA_REPS, row.reps ?: -1)
                    i.putExtra(WorkoutQuickLogWidget.EXTRA_SETS, row.sets)
                    code = 2100 + position
                }
                WidgetRow.Tap.Kind.PICK_EXERCISE -> {
                    i.action = WorkoutQuickLogWidget.ACTION_PICK_EXERCISE
                    i.putExtra(WorkoutQuickLogWidget.EXTRA_EXERCISE, row.exercise)
                    code = 2200 + position
                }
                WidgetRow.Tap.Kind.POPULATE_ROUTINE -> {
                    i.action = WorkoutQuickLogWidget.ACTION_POPULATE
                    i.putExtra(WorkoutQuickLogWidget.EXTRA_ROUTINE_ID, row.routineId ?: -1)
                    code = 2300 + position
                }
                WidgetRow.Tap.Kind.LOG_DRAFT -> {
                    i.action = WorkoutQuickLogWidget.ACTION_LOG_DRAFT
                    code = 2400
                }
            }
            return PendingIntent.getBroadcast(context, code, i, flags)
        }

        private fun stepIntent(field: StepperField, delta: Int): PendingIntent {
            val i = Intent(context, WorkoutQuickLogWidget::class.java).apply {
                action = WorkoutQuickLogWidget.ACTION_STEP
                putExtra(WorkoutQuickLogWidget.EXTRA_FIELD, field.name)
                putExtra(WorkoutQuickLogWidget.EXTRA_DELTA, delta)
            }
            // Distinct request codes per field and direction: Intent.filterEquals
            // ignores extras, so − and + must not share a code.
            val code = 2500 + field.ordinal * 2 + (if (delta < 0) 0 else 1)
            return PendingIntent.getBroadcast(context, code, i, flags)
        }

        private val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        override fun getLoadingView(): RemoteViews? = null
        override fun getCount() = rows.size
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = true
    }
}