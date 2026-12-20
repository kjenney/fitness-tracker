package com.ken.fittrack.widget

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService

/**
 * Legacy (API 24-30) collection adapter for the Quick Log widget's ListView.
 *
 * On API 31+ the widget ships its rows eagerly as
 * [RemoteViews.RemoteCollectionItems] (see [WorkoutQuickLogWidget]) instead:
 * the service-backed path — `notifyAppWidgetViewDataChanged` re-querying
 * [RemoteViewsFactory.onDataSetChanged] — stopped working on API 36+, so mode
 * changes and stepper taps would never redraw. This service remains the
 * fallback for older hosts and builds rows through the shared [WidgetRowViews].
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

        override fun getViewAt(position: Int): RemoteViews =
            WidgetRowViews.build(context, rows.getOrNull(position), position)

        override fun getLoadingView(): RemoteViews? = null
        override fun getCount() = rows.size
        override fun getViewTypeCount() = 2
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = false
    }
}