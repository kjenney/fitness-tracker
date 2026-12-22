package com.ken.fittrack.ui

import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.recyclerview.widget.RecyclerView
import com.ken.fittrack.MainActivity
import com.ken.fittrack.R
import com.ken.fittrack.model.WorkoutSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/**
 * Regression test for the workout log being unscrollable on the Workout tab.
 *
 * The log list lives inside the tab's ScrollView. A plain wrap_content
 * RecyclerView gets measured with only the viewport space left over after the
 * log-a-set form, so long logs were clipped and unreachable (the ScrollView's
 * scroll range collapsed to a few pixels and the RecyclerView, with
 * nestedScrollingEnabled=false, could not scroll itself). FullMeasureRecyclerView
 * measures at full content height so the whole log is laid out and the tab
 * scrolls through all of it.
 */
@RunWith(RobolectricTestRunner::class)
class WorkoutLogScrollTest {

    private val viewportW = 1080
    private val viewportH = 1920

    private fun inflateWithLongLog(): Pair<ScrollView, RecyclerView> {
        val activity = Robolectric.setupActivity(MainActivity::class.java)
        val inflater = LayoutInflater.from(activity)
        val root = inflater.inflate(R.layout.fragment_workout, null)
        val frame = activity.findViewById<FrameLayout>(R.id.fragmentContainer)
        frame.addView(
            root,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val rv = root.findViewById<RecyclerView>(R.id.recyclerWorkouts)
        val items = (1..40).map { i ->
            WorkoutSet(i, "2026-12-22", "Bench Press $i", 135.0, 10, 3, null, null, null)
        }
        rv.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(activity)
        rv.adapter = WorkoutAdapter(items) {}

        val wSpec = View.MeasureSpec.makeMeasureSpec(viewportW, View.MeasureSpec.EXACTLY)
        val hSpec = View.MeasureSpec.makeMeasureSpec(viewportH, View.MeasureSpec.EXACTLY)
        root.measure(wSpec, hSpec)
        root.layout(0, 0, viewportW, viewportH)
        return root as ScrollView to rv
    }

    @Test
    fun `log list lays out every row and the tab scrolls through all of it`() {
        val (scrollView, rv) = inflateWithLongLog()
        val contentHeight = scrollView.getChildAt(0).measuredHeight

        // Every row must be laid out, not just the ones that fit the viewport.
        assertEquals(40, rv.childCount)

        // Scrolling to the bottom must actually reveal the end of the log:
        // the last row's bottom (in content coordinates) has to land inside
        // the viewport at maximum scroll.
        val scrollRange = contentHeight - scrollView.height
        assertTrue("expected a real scroll range, got $scrollRange", scrollRange > 0)
        scrollView.scrollTo(0, scrollRange + 1000)
        assertEquals(scrollRange, scrollView.scrollY)
        val lastRow = rv.getChildAt(rv.childCount - 1)
        val lastRowBottomInContent = rv.top + lastRow.bottom
        assertTrue(
            "last row bottom $lastRowBottomInContent should be visible at scrollY=${scrollView.scrollY}",
            lastRowBottomInContent <= scrollView.scrollY + scrollView.height
        )
    }
}