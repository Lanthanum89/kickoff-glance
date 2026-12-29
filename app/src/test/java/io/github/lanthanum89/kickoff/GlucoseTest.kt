package io.github.lanthanum89.kickoff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GlucoseTest {
    private val now = 1_800_000_000_000L
    private val band = Band(80.0, 180.0)

    /** Readings every 5 minutes ending at now, oldest first. */
    private fun run(vararg mgdl: Double) = mgdl.mapIndexed { i, g -> Reading(now - (mgdl.size - 1 - i) * 5 * MIN, g) }
    private fun steady(g: Double) = run(g, g, g, g, g)
    private fun playAt(g: Double, highsSpeak: Boolean = true) = play(current(steady(g), now), band, highsSpeak)

    /** These are CGM Glance's limits. If one changes there, it changes here, and nowhere else. */
    @Test fun limitsAreTheSameAsCgmGlance() {
        assertEquals("3.0", mmol(VERY_LOW_MGDL))
        assertEquals("3.9", mmol(HYPO_MGDL))
        assertEquals("13.9", mmol(VERY_HIGH_MGDL))
        assertEquals(15 * MIN, STALE_MS)
        assertEquals(20, PREDICT_MIN)
        assertEquals(-0.5, LOW_SOON_SLOPE, 0.0)
        assertEquals(39.0, MIN_SGV_MGDL, 0.0)
        assertEquals(Band(70.0, 180.0), FALLBACK_BAND)
    }

    @Test fun arrowFollowsDexcomBands() {
        fun arrow(perMin: Double) = trend(run(*DoubleArray(5) { 150 + it * 5 * perMin })).arrow
        assertEquals(Arrow.FLAT, arrow(0.9))
        assertEquals(Arrow.UP_SLOW, arrow(1.5))
        assertEquals(Arrow.UP, arrow(2.5))
        assertEquals(Arrow.UP_FAST, arrow(3.5))
        assertEquals(Arrow.FLAT, arrow(-1.0))
        assertEquals(Arrow.DOWN_SLOW, arrow(-1.5))
        assertEquals(Arrow.DOWN, arrow(-2.5))
        assertEquals(Arrow.DOWN_FAST, arrow(-3.5))
        assertNull(trend(run(100.0)).arrow)
    }

    @Test fun projectsLow() {
        val falling = run(120.0, 112.0, 104.0, 96.0, 88.0) // 1.6 a minute, 18 above the line
        assertEquals(11, lowSoon(falling, now))
        assertEquals(6, lowSoon(falling, now + 5 * MIN)) // time since the reading counts
        assertNull(lowSoon(run(200.0, 192.0, 184.0, 176.0, 168.0), now)) // too far off
        assertNull(lowSoon(run(80.0, 82.0, 84.0), now))
        assertNull(lowSoon(run(76.0, 75.0, 74.0), now)) // 0.2 a minute just above the line is noise, not a fall
        assertEquals(7, lowSoon(run(80.0, 77.0, 74.0), now)) // 0.6 a minute still counts
    }

    @Test fun eachLevelHasItsPicture() {
        assertEquals(Play.VERY_LOW, playAt(53.0))
        assertEquals(Play.TIME_OUT, playAt(54.0))
        assertEquals(Play.TIME_OUT, playAt(69.0))
        assertEquals(Play.GAME_ON, playAt(70.0)) // under the site's 80, but not a low: nothing for the child to do
        assertEquals(Play.GAME_ON, playAt(80.0))
        assertEquals(Play.GAME_ON, playAt(180.0))
        assertEquals(Play.HIGH, playAt(181.0))
        assertEquals(Play.HIGH, playAt(249.0))
        assertEquals(Play.VERY_HIGH, playAt(250.0))
    }

    @Test fun aLowOnItsWayStopsPlayToo() {
        val falling = run(120.0, 112.0, 104.0, 96.0, 88.0)
        assertEquals(Play.TIME_OUT, play(current(falling, now), band))
    }

    @Test fun highsCanBeQuietButVeryHighNeverIs() {
        assertEquals(Play.GAME_ON, playAt(200.0, highsSpeak = false))
        assertEquals(Play.VERY_HIGH, playAt(250.0, highsSpeak = false))
        assertEquals(Play.TIME_OUT, playAt(60.0, highsSpeak = false))
    }

    @Test fun anOldReadingIsNeverShownAsCurrent() {
        val low = steady(60.0)
        assertEquals(Play.TIME_OUT, play(current(low, now + 15 * MIN), band))
        val c = current(low, now + 16 * MIN)
        assertTrue(c.stale)
        assertEquals("--", c.value)
        assertEquals(Play.NO_BALL, play(c, band))
        assertEquals(Play.NO_BALL, play(current(emptyList(), now), band))
        assertEquals(Play.WARMING_UP, play(current(emptyList(), now), band, loading = true))
        assertEquals(Play.NO_BALL, play(c, band, loading = true)) // loading is only for before the first reading
    }

    /** The only thing the app ever asks the child to do is find a grown-up. */
    @Test fun sentencesOnlyEverAskForAGrownUp() {
        val never = listOf("eat", "drink", "juice", "sweet", "snack", "sugar", "insulin", "inject", "run", "rest", "bad", "good", "well done", "naughty")
        val changes = listOf("sensor", "pod").flatMap { w -> Stage.entries.mapNotNull { changeWords(w, Life(it, 0, 0)) } }
        for (line in changes) {
            for (n in never + listOf("late", "forgot", "should", "must", "failed", "expired")) assertFalse("\"$line\" says \"$n\"", Regex("\\b$n\\b").containsMatchIn(line.lowercase()))
            assertTrue(line, line.length <= 40)
        }
        for (p in Play.entries) {
            val words = p.words.lowercase()
            for (n in never) assertFalse("$p says \"$n\"", Regex("\\b$n\\b").containsMatchIn(words))
            if (p.asks) assertTrue("$p", "grown-up" in words)
            assertTrue("$p is too long to read", p.words.length <= 40)
        }
    }

    @Test fun whatIsSaidAloud() {
        val c = current(steady(100.0), now)
        assertEquals("5.5, steady. Game on!", spoken(Play.GAME_ON, c, true))
        assertEquals("Game on!", spoken(Play.GAME_ON, c, false))
        assertEquals(Play.NO_BALL.words, spoken(Play.NO_BALL, current(steady(100.0), now + HOUR), true)) // never an old number
    }

    /** The line only says where the number sits: low on the left, in range in the wide middle, high on the right. */
    @Test fun theLevelsLinePutsEachReadingInItsPart() {
        assertEquals(0f, levelAt(20.0, band), 0f)
        assertEquals(LINE_LOW_END, levelAt(HYPO_MGDL, band), 0.001f)
        assertEquals(LINE_HIGH_START, levelAt(180.0, band), 0.001f)
        assertEquals(LINE_VERY_HIGH_START, levelAt(VERY_HIGH_MGDL, band), 0.001f)
        assertEquals(1f, levelAt(600.0, band), 0f)
        assertTrue(levelAt(VERY_LOW_MGDL, band) in 0.05f..LINE_LOW_END)
        assertEquals((LINE_LOW_END + LINE_HIGH_START) / 2, levelAt(125.0, band), 0.001f) // halfway through the range is halfway along it
        val all = (20..600 step 5).map { levelAt(it.toDouble(), band) }
        assertEquals(all.sorted(), all) // a higher reading is never further left
        // Whatever the feed's target is, "in range" keeps the same share of the line.
        assertEquals(LINE_HIGH_START, levelAt(160.0, Band(70.0, 160.0)), 0.001f)
        assertEquals(LINE_HIGH_START, levelAt(249.0, Band(70.0, 400.0)), 0.001f)
    }

    @Test fun sensorAndPodChanges() {
        fun pod(hoursOn: Int) = podLife(now - hoursOn * HOUR, now)
        fun sensor(hoursOn: Int) = sensorLife(now - hoursOn * HOUR, now)
        // CGM Glance's figures: a pod lasts 72 hours with 8 of grace, a sensor 10 days with 12 hours of grace.
        assertEquals(listOf(Stage.FINE, Stage.SOON, Stage.DUE, Stage.DUE, Stage.LOST), listOf(59, 61, 73, 81, 105).map { pod(it)!!.stage })
        assertEquals(listOf(Stage.FINE, Stage.SOON, Stage.DUE, Stage.LOST), listOf(215, 217, 241, 277).map { sensor(it)!!.stage })
        assertNull(podLife(null, now))
        assertNull(podLife(now + HOUR, now)) // a change dated in the future is not believed
        // The child hears nothing until a change is coming, and nothing from a record the feed has plainly left behind.
        assertNull(changeWords("pod", pod(10)))
        assertEquals("New pod soon.", changeWords("pod", pod(61)))
        assertEquals("Time for a new pod. Tell a grown-up.", changeWords("pod", pod(73)))
        assertNull(changeWords("pod", pod(105)))
        assertNull(changeWords("sensor", null))
        assertEquals("New sensor soon.", changeWords("sensor", sensor(217)))
        // The grown-ups get the figures.
        assertEquals("Pod: 11h 0m left, until Tue 14:05.", changeDetail("pod", pod(61), "Tue 14:05"))
        assertEquals("Pod: ran out at Tue 14:05. 7h 0m of grace left.", changeDetail("pod", pod(73), "Tue 14:05"))
        assertEquals("Pod: ran out at Tue 14:05, and its grace has ended.", changeDetail("pod", pod(81), "Tue 14:05"))
        assertEquals("Sensor: no change found in the feed.", changeDetail("sensor", null, ""))
        assertTrue(changeDetail("pod", pod(105), "").contains("missing from the feed"))
    }

    @Test fun parsesSensorAndPodChanges() {
        val sage = """{"sage":{"Sensor Start":{"found":true,"treatmentDate":1000},"Sensor Change":{"found":true,"treatmentDate":3000,"notes":"<b>x</b>"}}}"""
        assertEquals(3000L, parseSensorStart(sage))
        assertNull(parseSensorStart("""{"sage":{"Sensor Start":{"found":false,"treatmentDate":1000}}}"""))
        assertNull(parseSensorStart("{}"))
        assertEquals(5000L, parsePodStart("""{"cage":{"found":true,"treatmentDate":5000}}""", "cage"))
        assertNull(parsePodStart("""{"cage":{"found":false}}""", "cage"))
        assertNull(parsePodStart("{}", "iage"))
    }

    @Test fun nudgesAreForLowsOnlyAndFireOnce() {
        fun at(g: Double, fired: Set<Nudge>) = nudges(current(steady(g), now), fired)
        assertEquals(setOf(Nudge.LOW), at(65.0, emptySet()).first)
        assertEquals(emptySet<Nudge>(), at(65.0, setOf(Nudge.LOW)).first)
        assertEquals(setOf(Nudge.LOW), at(72.0, setOf(Nudge.LOW)).second) // hovering on the line
        assertEquals(emptySet<Nudge>(), at(75.0, setOf(Nudge.LOW)).second)
        assertEquals(emptySet<Nudge>(), at(250.0, emptySet()).first)
        val drop = nudges(current(run(200.0, 180.0, 160.0, 140.0, 120.0), now), emptySet())
        assertEquals(setOf(Nudge.LOW_SOON), drop.first)
        assertEquals(setOf(Nudge.LOW_SOON), at(75.0, setOf(Nudge.LOW_SOON)).second) // levelled off just above the line
        assertEquals(emptySet<Nudge>(), at(85.0, setOf(Nudge.LOW_SOON)).second)
        // An old low is not reported as a low, and what had fired stays fired until readings are back.
        val old = nudges(current(steady(60.0), now + HOUR), setOf(Nudge.LOW))
        assertEquals(emptySet<Nudge>() to setOf(Nudge.LOW), old)
        assertEquals(emptySet<Nudge>(), nudges(current(steady(60.0), now + HOUR), emptySet()).first)
    }

    @Test fun mergeDropsDuplicatesAndOld() {
        val m = merge(listOf(Reading(1, 5.0), Reading(10, 6.0)), listOf(Reading(10, 7.0), Reading(20, 8.0)), 5)
        assertEquals(listOf(Reading(10, 7.0), Reading(20, 8.0)), m)
    }

    @Test fun waits() {
        assertEquals(5 * MIN, nextWait(now, 0, now))
        assertEquals(90_000L, nextWait(now - 4 * MIN, 0, now))
        assertEquals(MIN, nextWait(now - 6 * MIN, 0, now))
        assertEquals(5 * MIN, nextWait(now - 20 * MIN, 0, now))
        assertEquals(listOf(30_000L, 60_000L, 120_000L, 240_000L, 300_000L, 300_000L), (1..6).map { nextWait(now, it, now) })
    }

    @Test fun parsesFeedNumbersOnly() {
        val body = """[{"type":"sgv","sgv":120,"date":2000,"direction":"<b>Flat</b>"},{"type":"sgv","sgv":110,"date":1000},
            {"type":"mbg","sgv":90,"date":3000},{"type":"sgv","sgv":12,"date":4000},{"type":"sgv","sgv":"x","date":5000},"junk"]"""
        assertEquals(listOf(Reading(1000, 110.0), Reading(2000, 120.0)), parseEntries(body))
        assertEquals(Band(72.0, 171.0), parseBand("""{"settings":{"thresholds":{"bgTargetBottom":72,"bgTargetTop":171}}}"""))
        assertNull(parseBand("""{"settings":{"thresholds":{"bgTargetBottom":200,"bgTargetTop":100}}}"""))
        assertNull(parseBand("{}"))
    }

    @Test fun cleansLinks() {
        assertEquals("https://example.test", cleanLink(" https://example.test/ "))
        assertEquals("https://example.test/a", cleanLink("https://example.test/a/?x=1"))
        assertNull(cleanLink("http://example.test"))
        assertNull(cleanLink("not a link"))
        assertNull(cleanLink(""))
    }

    @Test fun theGateAsksASumAYoungChildCannotDoYet() {
        val r = Random(1)
        repeat(50) {
            val s = newSum(r)
            assertTrue(s.answer in 12..18) // past ten, so it can't be counted on fingers
            assertTrue(s.opens(" ${s.answer} "))
            assertFalse(s.opens("${s.answer + 1}"))
            assertFalse(s.opens(""))
        }
    }

    @Test fun nightRunsFromSunsetToSunrise() {
        fun check(day: String, sunrise: String, sunset: String) {
            fun at(time: String) = java.time.Instant.parse("${day}T$time:00Z").toEpochMilli()
            assertTrue(sunIsDown(at(sunrise) - 15 * MIN))
            assertFalse(sunIsDown(at(sunrise) + 15 * MIN))
            assertFalse(sunIsDown(at(sunset) - 15 * MIN))
            assertTrue(sunIsDown(at(sunset) + 15 * MIN))
        }
        check("2026-06-21", "03:44", "20:34")
        check("2026-12-21", "08:15", "15:55")
    }
}
