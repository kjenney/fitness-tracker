package com.ken.fittrack.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.ken.fittrack.R

/**
 * Builds the [RemoteViews] for a single Quick Log widget row.
 *
 * Shared by both collection paths:
 *  - API 31+: [WorkoutQuickLogWidget] builds every row up front and ships the
 *    list as [RemoteViews.RemoteCollectionItems] with each update, because the
 *    legacy service-backed adapter (`RemoteViewsFactory` +
 *    `notifyAppWidgetViewDataChanged`) is no longer re-queried on API 36+.
 *  - API 24-30: [WidgetAdapterService] (a `RemoteViewsService`) builds rows on
 *    demand from the synchronous [WidgetCache].
 */
object WidgetRowViews {

    private val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    /** `row == null` (out of bounds) yields a blank row. */
    fun build(context: Context, row: WidgetRow?, position: Int): RemoteViews {
        val rv = RemoteViews(
            context.packageName,
            if (row is WidgetRow.Step) R.layout.widget_row_step else R.layout.widget_row
        )
        when (row) {
            is WidgetRow.Tap -> {
                rv.setTextViewText(R.id.row_name, row.label)
                rv.setTextViewText(R.id.row_last, row.sub ?: "")
                rv.setViewVisibility(R.id.row_last, if (row.sub != null) View.VISIBLE else View.GONE)
                rv.setImageViewResource(R.id.row_icon, iconFor(row.kind))
                val isBack = row.kind == WidgetRow.Tap.Kind.BACK
                rv.setViewVisibility(R.id.row_icon, if (isBack) View.GONE else View.VISIBLE)
                rv.setViewVisibility(R.id.row_chevron, if (isBack) View.GONE else View.VISIBLE)
                rv.setOnClickPendingIntent(R.id.row_root, tapIntent(context, row, position))
            }
            is WidgetRow.Title -> {
                rv.setTextViewText(R.id.row_name, row.text)
                rv.setViewVisibility(R.id.row_icon, View.GONE)
                rv.setViewVisibility(R.id.row_last, View.GONE)
                rv.setViewVisibility(R.id.row_chevron, View.GONE)
            }
            is WidgetRow.Step -> {
                rv.setTextViewText(R.id.row_label, row.label)
                rv.setTextViewText(R.id.row_value, row.value)
                rv.setOnClickPendingIntent(R.id.row_minus, stepIntent(context, row.field, -1))
                rv.setOnClickPendingIntent(R.id.row_plus, stepIntent(context, row.field, +1))
            }
            null -> { /* blank */ }
        }
        return rv
    }

    private fun iconFor(kind: WidgetRow.Tap.Kind): Int = when (kind) {
        WidgetRow.Tap.Kind.SHOW_PICKER -> R.drawable.ic_add
        WidgetRow.Tap.Kind.LOG_DRAFT -> R.drawable.ic_check
        WidgetRow.Tap.Kind.SHOW_ROUTINES, WidgetRow.Tap.Kind.POPULATE_ROUTINE -> R.drawable.ic_routine
        else -> R.drawable.ic_workout
    }

    fun tapIntent(context: Context, row: WidgetRow.Tap, position: Int): PendingIntent {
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

    fun stepIntent(context: Context, field: StepperField, delta: Int): PendingIntent {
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
}