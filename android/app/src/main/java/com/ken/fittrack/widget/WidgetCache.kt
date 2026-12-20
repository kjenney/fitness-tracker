package com.ken.fittrack.widget

import com.ken.fittrack.model.Routine

/**
 * Snapshot of workout data for widget rendering. RemoteViews adapters must be
 * synchronous (getViewAt cannot await), so data is prefetched here and the
 * adapters simply read it. The interaction mode (which list the widget shows)
 * and the in-progress log form live here too — the widget provider and the
 * adapter service share this process.
 */
object WidgetCache {
    @Volatile var exercises: List<WidgetEntry> = emptyList()
    @Volatile var lastSet: WidgetEntry? = null
    @Volatile var todaySets: Int = 0
    @Volatile var library: List<String> = emptyList()
    @Volatile var lastByExercise: Map<String, WidgetEntry> = emptyMap()
    @Volatile var routines: List<Routine> = emptyList()
    @Volatile var mode: WidgetMode = WidgetMode.LOG
    @Volatile var draft: DraftEntry? = null

    /** Rows the adapter should render for the current mode. */
    fun rows(): List<WidgetRow> = WidgetRows.build(mode, exercises, library, routines, draft)
}