package io.github.lanthanum89.kickoff

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws the picture for every state and saves it to build/shots, so it can be looked at without a phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], manifest = Config.NONE)
class ShotsTest {
    private val dir = File("build/shots").apply { mkdirs() }

    private fun shot(name: String, w: Int, h: Int, play: Play, arrow: Arrow?, night: Boolean = false, kit: Int = 0, ball: Ball = Ball.CLASSIC): Bitmap {
        val b = bitmap(w, h) { drawScene(it, w.toFloat(), h.toFloat(), play, arrow, KITS[kit], ball, night) }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        return b
    }

    @Test fun everyTrendHasItsOwnArrow() {
        val h = 96
        val pics = Arrow.entries.map { a ->
            val w = (h * arrowWidth(a)).toInt()
            bitmap(w, h) { drawArrow(it, w.toFloat(), h.toFloat(), a, 0xFF1B1B1B.toInt()) }.also { b ->
                File(dir, "arrow_${a.name.lowercase()}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
            }
        }
        // Steady has an arrow too, and no two trends share one.
        for (i in pics.indices) for (j in i + 1 until pics.size) assertFalse("${Arrow.entries[i]} and ${Arrow.entries[j]}", pics[i].sameAs(pics[j]))
        // A very fast change has two, so it is wider.
        assertTrue(pics[0].width > pics[1].width && pics[6].width > pics[5].width)
    }

    @Test fun widgetNumberLeavesRoomForItsArrow() {
        assertEquals(38f, numberSp("5.5", 200f), 0.01f)
        assertTrue(numberSp("13.9", 56f) < 38f)
        assertTrue(numberSp("13.9", 56f) * 2.1f <= 56f + 0.01f) // four characters: three digits and a point
        assertEquals(18f, numberSp("13.9", 10f), 0.01f) // never too small to read
    }

    @Test fun everyStateHasItsOwnPicture() {
        val w = 540
        val h = 900
        val pics = listOf(
            shot("game_on", w, h, Play.GAME_ON, Arrow.FLAT),
            shot("game_on_rising", w, h, Play.GAME_ON, Arrow.UP_SLOW, kit = 1, ball = Ball.STAR),
            shot("high", w, h, Play.HIGH, Arrow.UP),
            shot("very_high", w, h, Play.VERY_HIGH, Arrow.UP_FAST),
            shot("time_out", w, h, Play.TIME_OUT, Arrow.DOWN_SLOW),
            shot("very_low", w, h, Play.VERY_LOW, Arrow.DOWN_FAST),
            shot("no_ball", w, h, Play.NO_BALL, null),
            shot("warming_up", w, h, Play.WARMING_UP, null),
            shot("night_game_on", w, h, Play.GAME_ON, Arrow.FLAT, night = true, kit = 5, ball = Ball.STRIPES),
            shot("night_time_out", w, h, Play.TIME_OUT, Arrow.DOWN, night = true),
            shot("night_no_ball", w, h, Play.NO_BALL, null, night = true),
        )
        shot("widget", 720, 330, Play.GAME_ON, Arrow.DOWN_SLOW)
        shot("widget_time_out", 720, 330, Play.TIME_OUT, Arrow.DOWN)
        // The sky is how a state shows from across a room, so the ones that ask for a grown-up must not share the calm one.
        val calm = pics[0].getPixel(5, 5)
        assertNotEquals(calm, pics[3].getPixel(5, 5))
        assertNotEquals(calm, pics[4].getPixel(5, 5))
        assertNotEquals(calm, pics[5].getPixel(5, 5))
        assertNotEquals(pics[4].getPixel(5, 5), pics[5].getPixel(5, 5))
        assertNotEquals(calm, pics[6].getPixel(5, 5))
    }
}
