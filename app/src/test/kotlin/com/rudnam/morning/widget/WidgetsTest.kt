package com.rudnam.morning.widget

import android.app.Application
import android.graphics.drawable.Animatable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.rudnam.morning.R
import com.rudnam.morning.model.Morning
import com.rudnam.morning.model.RoutineItem
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.os.Looper
import java.time.LocalDate
import java.time.Duration

/** The widgets drawn as the launcher would: build/outputs/roborazzi/widget-*.png. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class, qualifiers = "w400dp-h860dp-xxhdpi")
class WidgetsTest {
    private val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
    private val context: android.content.Context = activity

    /** Puts [host] on screen, [w]×[h] dp, so it can be captured. */
    private fun attach(host: FrameLayout, w: Int, h: Int) {
        val d = context.resources.displayMetrics.density
        val root = FrameLayout(context).apply { setBackgroundColor(0xFF0B1013.toInt()) }
        root.addView(host, FrameLayout.LayoutParams((w * d).toInt(), (h * d).toInt()))
        activity.setContentView(root)
        shadowOf(Looper.getMainLooper()).idle()
    }
    private val items = listOf(
        RoutineItem("toilet", "Toilet"), RoutineItem("weigh", "Weigh in"), RoutineItem("stretch", "Stretch"),
        RoutineItem("tidy", "Tidy up a bit"), RoutineItem("shower", "Shower"),
    )
    private val day = LocalDate.of(2026, 12, 17)
    private fun ticked(n: Int) = items.take(n).fold(Morning(day.toString())) { m, it -> m.tick(it.id, true, 1) }

    private fun show(name: String, v: android.widget.RemoteViews, w: Int, h: Int): View {
        val host = FrameLayout(context)
        val view = v.apply(context, host)
        host.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        attach(host, w, h)
        host.captureRoboImage("build/outputs/roborazzi/widget-$name.png")
        return host
    }

    @Test fun next() {
        show("next", Widgets.nextViews(context, items, ticked(2), folded = false, ticking = false, drawn = Drawn(context, 1)), 320, 64)
    }

    @Test fun nextDone() {
        show("next-done", Widgets.nextViews(context, items, ticked(5), folded = true, ticking = false, drawn = Drawn(context, 2)), 320, 64)
    }

    @Test fun listFolded() {
        show("list-folded", Widgets.listViews(context, 3, day, items, ticked(5), folded = true, drawn = Drawn(context, 3)), 320, 240)
    }

    @Test fun list() {
        show("list", Widgets.listViews(context, 4, day, items, ticked(2), folded = false, drawn = Drawn(context, 4)), 320, 240)
    }

    /** The list's rows (Robolectric doesn't fill a widget's list, so they're drawn on their own). */
    @Test fun rows() {
        val host = FrameLayout(context).apply { setBackgroundResource(R.drawable.widget_card); setPadding(48, 24, 48, 24) }
        val column = android.widget.LinearLayout(context).apply { orientation = android.widget.LinearLayout.VERTICAL }
        val m = ticked(2)
        for (item in items) column.addView(Widgets.row(context, item, m.done(item)).apply(context, column))
        host.addView(column)
        attach(host, 320, 260)
        host.captureRoboImage("build/outputs/roborazzi/widget-rows.png")
    }

    /** The list's tick landing, frame by frame (the launcher plays it on touch). */
    @Test fun tickFrames() {
        val d = ContextCompat.getDrawable(context, R.drawable.widget_tick_draw)!!
        val host = FrameLayout(context).apply { setBackgroundColor(0xFF1A2429.toInt()) }
        val image = ImageView(context).apply { setImageDrawable(d) }
        host.addView(image, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        attach(host, 66, 66)
        (d as Animatable).start()
        for ((i, ms) in listOf(0L, 80L, 160L, 240L, 400L).withIndex()) {
            if (i > 0) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms - listOf(0L, 80L, 160L, 240L, 400L)[i - 1]))
            host.captureRoboImage("build/outputs/roborazzi/widget-tick/%02d.png".format(i))
        }
    }
}
