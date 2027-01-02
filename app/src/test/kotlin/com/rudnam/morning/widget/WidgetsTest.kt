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
import com.rudnam.morning.model.Habit
import com.rudnam.morning.model.HabitDays
import com.rudnam.morning.focus.FocusState
import com.rudnam.morning.focus.Phase
import org.junit.Assert.assertEquals
import android.widget.Chronometer
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.TextView
import android.widget.ViewFlipper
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
    private val day = LocalDate.of(2026, 12, 17) // a Thursday
    private val habits = listOf(
        Habit("anki", "Anki"), Habit("fe", "FE exam", pomodoro = true), Habit("gym", "Gym", times = 3),
        Habit("read", "Read before bed"), Habit("run", "Strength", days = listOf(2, 4)),
    )

    /** A week with the first [n] habits done today. */
    private fun look(n: Int, focus: FocusState = FocusState(), habits: List<Habit> = this.habits): Widgets.Look {
        val past = (1L..4L).map { Morning(day.minusDays(it).toString()).tick("anki", true, 1).tick(if (it % 2 == 0L) "gym" else "fe", true, 1) }
        return Widgets.Look(HabitDays(day, past + habits.take(n).fold(Morning(day.toString())) { m, h -> m.tick(h.id, true, 1) }), habits, focus, habits.isEmpty())
    }

    private val running = System.currentTimeMillis().let { FocusState(Phase.Focus, it, it + 25 * 60_000, number = 1, length = 25 * 60_000, label = "FE exam") }

    private fun show(name: String, v: android.widget.RemoteViews, w: Int, h: Int): View {
        val host = FrameLayout(context)
        val view = v.apply(context, host)
        host.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        attach(host, w, h)
        host.captureRoboImage("build/outputs/roborazzi/widget-$name.png")
        return host
    }

    private fun next(name: String, look: Widgets.Look, id: Int, w: Int = 320) =
        show(name, Widgets.nextViews(context, look, ticking = false, drawn = Drawn(context, id)), w, 72)

    @Test fun nextToTick() { next("next", look(0), 1) }

    @Test fun nextToStart() { next("next-start", look(1), 2) }

    @Test fun nextNarrow() { next("next-narrow", look(1), 3, w = 150) }

    @Test fun nextDone() {
        val v = next("next-done", look(5), 4)
        assertEquals(1, v.findViewById<ViewFlipper>(R.id.fold).displayedChild)
    }

    @Test fun nextOnASkippedDay() {
        val look = look(0)
        val v = next("next-skipped", look.copy(days = HabitDays(day, listOf(Morning(day.toString(), skip = com.rudnam.morning.model.Tick(true, 1))))), 11)
        assertEquals(1, v.findViewById<ViewFlipper>(R.id.fold).displayedChild)
        assertEquals("Skipped", v.findViewById<TextView>(R.id.next_done_tag).text.toString())
    }

    /** One that is a number of times a week is no longer next once it has had them. */
    @Test fun nextSkipsAHabitDoneOftenEnough() {
        val twice = listOf(Habit("gym", "Gym", times = 2), Habit("read", "Read"))
        val v = next("next-skips", look(0, habits = twice), 5)
        assertEquals("Read", v.findViewById<TextView>(R.id.next_name).text.toString())
        assertEquals("Habits · 1/2", v.findViewById<TextView>(R.id.next_meta).text.toString())
    }

    @Test fun nextWhileRunning() {
        val v = next("next-running", look(1, running), 6)
        assertEquals("FE exam", v.findViewById<TextView>(R.id.next_name).text.toString())
        assertEquals(View.VISIBLE, v.findViewById<Chronometer>(R.id.next_time).visibility)
        assertEquals(View.GONE, v.findViewById<View>(R.id.tick_flip).visibility)
    }

    @Test fun nextWithoutHabits() { next("next-empty", look(0, habits = emptyList()), 7) }

    @Test fun list() { show("list-header", Widgets.listViews(context, 8, look(2), wide = true), 320, 240) }

    @Test fun listWithoutHabits() { show("list-empty", Widgets.listViews(context, 9, look(0, habits = emptyList()), wide = true), 320, 160) }

    @Test fun previews() {
        for ((name, layout, h) in listOf(Triple("preview-list", R.layout.widget_routine_preview, 200), Triple("preview-next", R.layout.widget_next_preview, 72))) {
            show(name, RemoteViews(context.packageName, layout), 320, h)
        }
    }

    @Test fun rows() {
        val v = rows("rows", look(1), 320, wide = true)
        assertEquals(true, v.getChildAt(0).findViewById<CompoundButton>(R.id.item).isChecked)
        assertEquals(false, v.getChildAt(2).findViewById<CompoundButton>(R.id.item).isChecked)
        for (i in habits.indices) assertEquals(48, (v.getChildAt(i).height / context.resources.displayMetrics.density).toInt())
    }

    @Test fun rowsWhileRunning() { rows("rows-running", look(1, running), 320, wide = true) }

    @Test fun rowsNarrow() {
        val v = rows("rows-narrow", look(1), 180, wide = false)
        assertEquals(View.GONE, v.getChildAt(0).findViewById<View>(R.id.week).visibility)
    }

    /** The list's rows under its header (Robolectric doesn't fill a widget's list, so they're drawn on their own). */
    private fun rows(name: String, look: Widgets.Look, w: Int, wide: Boolean): LinearLayout {
        val host = FrameLayout(context)
        host.addView(Widgets.listViews(context, 10, look, wide).apply(context, host))
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for (h in habits) column.addView(Widgets.row(context, look, h, wide).apply(context, column))
        host.addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = (48 * context.resources.displayMetrics.density).toInt() })
        attach(host, w, 48 * habits.size + 54)
        host.captureRoboImage("build/outputs/roborazzi/widget-$name.png")
        return column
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
