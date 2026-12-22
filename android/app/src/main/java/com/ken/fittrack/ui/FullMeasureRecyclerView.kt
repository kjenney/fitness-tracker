package com.ken.fittrack.ui

import android.content.Context
import android.util.AttributeSet
import androidx.recyclerview.widget.RecyclerView

/**
 * RecyclerView that measures at its full content height so it works inside a
 * ScrollView: a plain wrap_content RecyclerView gets measured with the space
 * left over in the viewport, gets clipped, and (with
 * nestedScrollingEnabled=false) can never scroll to the rest of its rows.
 */
class FullMeasureRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : RecyclerView(context, attrs, defStyle) {

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val expanded = MeasureSpec.makeMeasureSpec(Integer.MAX_VALUE shr 2, MeasureSpec.AT_MOST)
        super.onMeasure(widthSpec, expanded)
    }
}