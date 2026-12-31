package io.github.lanthanum89.kickoff

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Opens the child's screen and the grown-up corner on made-up readings, and saves pictures of them to build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir = File("build/shots").apply { mkdirs() }
    private val now = 1_800_000_000_000L

    private fun run(vararg mgdl: Double) = mgdl.mapIndexed { i, g -> Reading(now - (mgdl.size - 1 - i) * 5 * MIN, g) }

    private fun save(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(b)) }
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun childsScreen() {
        var readings = run(100.0, 100.0, 100.0, 100.0, 100.0)
        var settings = Settings(link = "https://example.test")
        var night = false
        var said = 0
        var asked = 0
        var kit = 0
        val changes = emptyList<String>()
        fun show() = rule.setContent {
            val c = current(readings, now)
            KidScreen(play(c, FALLBACK_BAND, settings.highsSpeak), c, FALLBACK_BAND, changes, settings, night, onSpeak = { said++ }, onKit = { kit++ }, onBall = {}, onGrownUps = { asked++ })
        }
        show()
        rule.mainClock.autoAdvance = false // the ball rolls for ever, so the clock is stepped by hand
        rule.onNodeWithContentDescription("5.5, steady. Game on!").assertIsDisplayed().performClick()
        assertEquals(1, said)
        rule.onNodeWithContentDescription("Change kit. Now Red").performClick()
        assertEquals(1, kit)
        rule.onNodeWithContentDescription("Grown-ups. Press and hold.").assertIsDisplayed()
        assertEquals(0, asked)
        save("screen_game_on")
    }

    @Test fun grownUpsHasToBeHeld() {
        var asked = 0
        val readings = run(100.0, 100.0, 100.0, 100.0, 100.0)
        val settings = Settings(link = "https://example.test")
        rule.setContent {
            val c = current(readings, now)
            KidScreen(play(c, FALLBACK_BAND, settings.highsSpeak), c, FALLBACK_BAND, emptyList(), settings, false, {}, {}, {}, onGrownUps = { asked++ })
        }
        rule.mainClock.autoAdvance = false
        val button = rule.onNodeWithContentDescription("Grown-ups. Press and hold.")
        rule.onNodeWithText("Grown-ups", useUnmergedTree = true).assertIsDisplayed()

        // A quick tap opens nothing, and says what the button wants.
        button.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(100)
        button.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(300)
        assertEquals(0, asked)
        rule.onNodeWithText("Hold for 2 seconds", useUnmergedTree = true).assertIsDisplayed()
        rule.mainClock.advanceTimeBy(HINT_MS)
        rule.onNodeWithText("Grown-ups", useUnmergedTree = true).assertIsDisplayed()

        // Letting go early opens nothing either. It fills while it is held, and the picture shows it part way.
        button.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(HOLD_MS / 2)
        rule.onNodeWithText("Keep holding", useUnmergedTree = true).assertIsDisplayed()
        save("screen_holding")
        button.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(300)
        assertEquals(0, asked)
        rule.onNodeWithText("Hold for 2 seconds", useUnmergedTree = true).assertIsDisplayed()

        // Sliding off cancels it the same way.
        button.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(500)
        button.performTouchInput { moveBy(Offset(0f, -600f)) }
        rule.mainClock.advanceTimeBy(HOLD_MS)
        button.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(300)
        assertEquals(0, asked)

        // The full two seconds opens it, once.
        button.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(HOLD_MS + 100)
        assertEquals(1, asked)
        button.performTouchInput { up() }
        rule.mainClock.advanceTimeBy(300)
        assertEquals(1, asked)
        rule.onNodeWithText("Grown-ups", useUnmergedTree = true).assertIsDisplayed()
    }

    /** The smallest phone the app allows for, with the widest thing the top plate can hold: a reading over 10 and a double arrow. */
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    @Test fun smallPhone() = picture("screen_small_phone", run(200.0, 216.0, 232.0, 248.0, 264.0))

    private fun picture(name: String, readings: List<Reading>, settings: Settings = Settings(link = "https://example.test"), night: Boolean = false, late: Long = 0, changes: List<String> = emptyList()) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val c = current(readings, now + late)
            KidScreen(play(c, FALLBACK_BAND, settings.highsSpeak), c, FALLBACK_BAND, changes, settings, night, {}, {}, {}, {})
        }
        rule.mainClock.advanceTimeBy(500)
        save(name)
    }

    @Test fun high() = picture("screen_high", run(190.0, 200.0, 212.0, 224.0, 236.0))
    @Test fun veryHigh() = picture("screen_very_high", run(250.0, 262.0, 276.0, 290.0, 300.0))
    @Test fun timeOut() = picture("screen_time_out", run(90.0, 82.0, 75.0, 70.0, 66.0), Settings(link = "x", kit = 1, ball = 1))
    @Test fun veryLow() = picture("screen_very_low", run(70.0, 64.0, 58.0, 54.0, 50.0))
    @Test fun noBall() = picture("screen_no_ball", run(100.0, 100.0, 100.0), late = HOUR)
    @Test fun night() = picture("screen_night", run(120.0, 120.0, 120.0, 120.0, 120.0), Settings(link = "x", kit = 5), night = true)
    @Test fun numberOff() = picture("screen_number_off", run(120.0, 120.0, 120.0, 120.0, 120.0), Settings(link = "x", showNumber = false))

    @Test fun podSoon() = picture("screen_pod_soon", run(120.0, 120.0, 120.0, 120.0, 120.0), changes = listOf(changeWords("pod", podLife(now - 61 * HOUR, now))!!))
    @Test fun bothDue() = picture(
        "screen_both_due", run(190.0, 200.0, 212.0, 224.0, 236.0),
        changes = listOf(changeWords("sensor", sensorLife(now - 241 * HOUR, now))!!, changeWords("pod", podLife(now - 73 * HOUR, now))!!),
    )

    @Test fun grownUpCorner() {
        rule.setContent {
            MaterialTheme {
                GrownUps(Settings(link = "https://example.test"), Snapshot(readings = run(100.0, 100.0, 100.0, 100.0, 104.0), fetchedAt = now, sensorStart = now - 4 * DAY, podStart = now - 61 * HOUR), now, batteryOk = false, notifyOk = true, onBack = {}, onLink = {}, onBattery = {}, onNotify = {})
            }
        }
        save("corner")
    }
}
