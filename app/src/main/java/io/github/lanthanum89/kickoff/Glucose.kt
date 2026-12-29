package io.github.lanthanum89.kickoff

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// Pure logic, copied from CGM Glance (Glucose.kt) and cut down to what a child's screen needs.
// The limits and the rules that use them must stay the same as there, so the two screens never disagree.
// No Android imports, so it is unit tested.

const val MIN = 60_000L
const val HOUR = 60 * MIN
const val DAY = 24 * HOUR

const val MGDL_PER_MMOL = 18.0182
const val HYPO_MGDL = 70.0 // 3.9 mmol/L, fixed, separate from the site's own target band
const val VERY_LOW_MGDL = 54.0 // 3.0 mmol/L
const val VERY_HIGH_MGDL = 250.0 // 13.9 mmol/L
const val STALE_MS = 15 * MIN
const val PREDICT_MIN = 20
const val FIT_MS = 20 * MIN
const val LOW_SOON_SLOPE = -0.5 // mg/dL a minute. A gentler drift just above 3.9 is sensor noise, not a fall
const val LOW_SOON_REARM_MGDL = HYPO_MGDL + 10 // 4.4 mmol/L, so hovering above the line doesn't nudge again and again
const val MIN_SGV_MGDL = 39.0 // Dexcom's "LOW". Anything under it in a Nightscout feed is a sensor error code, not a reading

data class Reading(val t: Long, val mgdl: Double)
data class Band(val low: Double, val high: Double)

val FALLBACK_BAND = Band(70.0, 180.0)

enum class Arrow(val words: String) {
    UP_FAST("going up very fast"),
    UP("going up fast"),
    UP_SLOW("going up"),
    FLAT("steady"),
    DOWN_SLOW("going down"),
    DOWN("going down fast"),
    DOWN_FAST("going down very fast"),
}

/** The arrow, and the change in mg/dL a minute it was worked out from. */
data class Trend(val arrow: Arrow?, val rate: Double? = null)

data class Current(val reading: Reading?, val trend: Trend, val stale: Boolean, val soon: Int? = null) {
    /** What to show as the number. An old reading is never shown as if it were current. */
    val value: String get() = if (stale || reading == null) "--" else mmol(reading.mgdl)
}

fun mmol(mgdl: Double): String = String.format(Locale.UK, "%.1f", mgdl / MGDL_PER_MMOL)

fun duration(ms: Long): String {
    val m = abs(ms) / MIN
    return when {
        m >= 24 * 60 -> "${m / (24 * 60)}d ${m / 60 % 24}h"
        m >= 60 -> "${m / 60}h ${m % 60}m"
        else -> "$m min"
    }
}

/** Dexcom's arrow bands (1, 2 and 3 mg/dL a minute), from the change over 10 to 20 minutes. */
fun trend(list: List<Reading>): Trend {
    val last = list.lastOrNull() ?: return Trend(null)
    val prior = list.lastOrNull { last.t - it.t in 10 * MIN..20 * MIN }
    val rate = prior?.let { (last.mgdl - it.mgdl) / ((last.t - it.t).toDouble() / MIN) }
    val arrow = rate?.let {
        when {
            it > 3 -> Arrow.UP_FAST
            it > 2 -> Arrow.UP
            it > 1 -> Arrow.UP_SLOW
            it >= -1 -> Arrow.FLAT
            it >= -2 -> Arrow.DOWN_SLOW
            it >= -3 -> Arrow.DOWN
            else -> Arrow.DOWN_FAST
        }
    }
    return Trend(arrow, rate)
}

/** Least-squares slope over the last 20 minutes, mg/dL a minute. */
fun slope(list: List<Reading>): Double? {
    val last = list.lastOrNull() ?: return null
    val xs = list.filter { last.t - it.t <= FIT_MS }
    if (xs.size < 3) return null
    val mx = xs.map { (it.t - last.t).toDouble() }.average()
    val my = xs.map { it.mgdl }.average()
    var num = 0.0
    var den = 0.0
    for (x in xs) {
        val dx = x.t - last.t - mx
        num += dx * (x.mgdl - my)
        den += dx * dx
    }
    return if (den > 0) num / den * MIN else null
}

/** Minutes until a straight line crosses 3.9, if that is within 20 minutes. Null otherwise. */
fun lowSoon(list: List<Reading>, now: Long): Int? {
    val last = list.lastOrNull() ?: return null
    if (last.mgdl < HYPO_MGDL) return null
    val s = slope(list) ?: return null
    if (s > LOW_SOON_SLOPE) return null
    val mins = (last.mgdl - HYPO_MGDL) / -s - (now - last.t).toDouble() / MIN
    return if (mins <= PREDICT_MIN) max(1, mins.roundToInt()) else null
}

fun current(list: List<Reading>, now: Long): Current {
    val last = list.lastOrNull() ?: return Current(null, Trend(null), true)
    val tr = trend(list)
    if (now - last.t > STALE_MS) return Current(last, tr, true)
    return Current(last, tr, false, lowSoon(list, now))
}

/**
 * What the child is shown. There are only these, each with one picture and one sentence, and the only thing
 * a sentence ever asks for is a grown-up: never food, drink or insulin.
 */
enum class Play(val words: String) {
    WARMING_UP("Warming up."),
    GAME_ON("Game on!"),
    HIGH("A bit high. A grown-up will sort it."),
    VERY_HIGH("Tell a grown-up."),
    TIME_OUT("Time out. Tell a grown-up."),
    VERY_LOW("Get a grown-up now."),
    NO_BALL("Can't see the ball. Ask a grown-up.");

    /** True when the sentence asks the child to do something. */
    val asks: Boolean get() = this == VERY_HIGH || this == TIME_OUT || this == VERY_LOW || this == NO_BALL
}

/**
 * The same order as CGM Glance's levels: very low, low, low soon, very high, high, in range.
 * A reading under the site's own target but not under 3.9 is "below range" there. Here it is still game on,
 * because there is nothing for the child to do about it.
 * With highsSpeak off, high looks the same as in range. Very high always shows.
 */
fun play(c: Current, band: Band, highsSpeak: Boolean = true, loading: Boolean = false): Play {
    val g = c.reading?.mgdl
    return when {
        g == null -> if (loading) Play.WARMING_UP else Play.NO_BALL
        c.stale -> Play.NO_BALL
        g < VERY_LOW_MGDL -> Play.VERY_LOW
        g < HYPO_MGDL || c.soon != null -> Play.TIME_OUT
        g >= VERY_HIGH_MGDL -> Play.VERY_HIGH
        g > band.high -> if (highsSpeak) Play.HIGH else Play.GAME_ON
        else -> Play.GAME_ON
    }
}

/**
 * Where a reading sits on the levels line, from 0 at the left to 1 at the right. The line is there to teach what the
 * number means, so its three parts are named as the grown-ups name them: low, in range, high. Each part has a fixed
 * share of the line, so "in range" is always the wide middle whatever the feed's target is.
 */
const val LINE_FROM_MGDL = 36.0 // 2.0 mmol/L
const val LINE_TO_MGDL = 400.0 // 22.2 mmol/L
const val LINE_LOW_END = 0.22f // 3.9
const val LINE_HIGH_START = 0.66f // the top of the target range
const val LINE_VERY_HIGH_START = 0.86f // 13.9

fun levelAt(mgdl: Double, band: Band): Float {
    val top = band.high.coerceIn(HYPO_MGDL + 1, VERY_HIGH_MGDL - 1)
    val stops = listOf(LINE_FROM_MGDL to 0f, HYPO_MGDL to LINE_LOW_END, top to LINE_HIGH_START, VERY_HIGH_MGDL to LINE_VERY_HIGH_START, LINE_TO_MGDL to 1f)
    val g = mgdl.coerceIn(LINE_FROM_MGDL, LINE_TO_MGDL)
    val i = (stops.indexOfLast { it.first <= g }).coerceIn(0, stops.size - 2)
    val (g0, x0) = stops[i]
    val (g1, x1) = stops[i + 1]
    return x0 + (x1 - x0) * ((g - g0) / (g1 - g0)).toFloat()
}

/** What a screen reader, the widget and the notification say: the number first if it is on show, then the sentence. */
fun spoken(p: Play, c: Current, showNumber: Boolean): String =
    if (showNumber && !c.stale && c.reading != null) "${c.value}, ${c.trend.arrow?.words ?: "no trend yet"}. ${p.words}" else p.words

// Sensor and pod life, with CGM Glance's figures: a Dexcom G7 and an Omnipod. Fixed in the code, as they are there.
const val SENSOR_MS = 10 * DAY
const val SENSOR_GRACE_MS = 12 * HOUR
const val SENSOR_WARN_MS = 24 * HOUR
const val POD_MS = 72 * HOUR
const val POD_GRACE_MS = 8 * HOUR
const val POD_WARN_MS = 12 * HOUR
const val CHANGE_FORGOTTEN_MS = DAY // this long past its grace, the feed has simply not been told about the new one

/** FINE: plenty of time. SOON: a change is coming. DUE: it has run out. LOST: so long ago that the feed must have missed the change. */
enum class Stage { FINE, SOON, DUE, LOST }

/** left is until it runs out, graceLeft until it stops working altogether. Either can be negative. */
data class Life(val stage: Stage, val left: Long, val graceLeft: Long)

fun sensorLife(start: Long?, now: Long): Life? = life(start, now, SENSOR_MS, SENSOR_GRACE_MS, SENSOR_WARN_MS)
fun podLife(start: Long?, now: Long): Life? = life(start, now, POD_MS, POD_GRACE_MS, POD_WARN_MS)

/** Null when the feed has no change logged. A change dated in the future is not believed either. */
private fun life(start: Long?, now: Long, session: Long, grace: Long, warn: Long): Life? {
    if (start == null || start > now + 2 * MIN) return null
    val left = start + session - now
    val graceLeft = left + grace
    val stage = when {
        graceLeft <= -CHANGE_FORGOTTEN_MS -> Stage.LOST
        left <= 0 -> Stage.DUE
        left <= warn -> Stage.SOON
        else -> Stage.FINE
    }
    return Life(stage, left, graceLeft)
}

/**
 * What the child is told about a sensor or pod: nothing while there is plenty of time, a plain heads-up when a change is
 * coming, and "tell a grown-up" once it has run out. A change is a job to be done, never something that went wrong.
 * Nothing is said when the feed has no change logged or has plainly missed one, so an old record can't nag for ever.
 */
fun changeWords(what: String, life: Life?): String? = when (life?.stage) {
    Stage.SOON -> "New $what soon."
    Stage.DUE -> "Time for a new $what. Tell a grown-up."
    else -> null
}

/** The same for the grown-up corner, in figures. by is the time it runs out, already written out. */
fun changeDetail(what: String, life: Life?, by: String): String {
    val name = what.replaceFirstChar { it.uppercase() }
    return when {
        life == null -> "$name: no change found in the feed."
        life.stage == Stage.LOST -> "$name: the last change in the feed ran out ${duration(life.left)} ago, so a newer one is missing from the feed."
        life.stage == Stage.DUE && life.graceLeft > 0 -> "$name: ran out at $by. ${duration(life.graceLeft)} of grace left."
        life.stage == Stage.DUE -> "$name: ran out at $by, and its grace has ended."
        else -> "$name: ${duration(life.left)} left, until $by."
    }
}

/** Gentle notifications for lows only. Each fires once when its condition starts, and is ready again only once that has clearly ended. */
enum class Nudge { LOW, LOW_SOON }

/** Returns what to say now, and which have fired and not yet cleared. An old reading never nudges. */
fun nudges(c: Current, fired: Set<Nudge>): Pair<Set<Nudge>, Set<Nudge>> {
    val last = c.reading ?: return emptySet<Nudge>() to fired
    if (c.stale) return emptySet<Nudge>() to fired
    val g = last.mgdl
    val on = mapOf(Nudge.LOW to (g < HYPO_MGDL), Nudge.LOW_SOON to (c.soon != null)).filterValues { it }.keys
    val clear = mapOf(
        Nudge.LOW to (g >= HYPO_MGDL + 5), Nudge.LOW_SOON to (c.soon == null && g >= LOW_SOON_REARM_MGDL),
    ).filterValues { it }.keys
    return (on - fired) to ((fired - clear) + on)
}

/** Adds new readings to what we hold, one per timestamp, oldest first, dropping any older than keepFrom. */
fun merge(old: List<Reading>, new: List<Reading>, keepFrom: Long): List<Reading> =
    (old + new).associateBy { it.t }.values.filter { it.t >= keepFrom }.sortedBy { it.t }

/**
 * Fetch 30 seconds after the next reading is due, so a new one shows quickly. A failed fetch retries
 * after 30s, 60s, 2m, 4m, then every 5m. A late reading is checked each minute until it is stale.
 */
fun nextWait(lastReading: Long?, fails: Int, now: Long): Long {
    if (fails > 0) return min(5 * MIN, 30_000L shl min(fails - 1, 4))
    val last = lastReading ?: return 5 * MIN
    val due = last + 5 * MIN + 30_000 - now
    return when {
        due >= 30_000 -> min(due, 5 * MIN)
        now - last < STALE_MS -> MIN
        else -> 5 * MIN
    }
}

/** The sum that opens the grown-up corner: two numbers that a young child can't yet add in their head. */
data class Sum(val a: Int, val b: Int) {
    val answer: Int get() = a + b
    fun opens(typed: String): Boolean = typed.trim().toIntOrNull() == answer
}

fun newSum(random: kotlin.random.Random): Sum = Sum(random.nextInt(6, 10), random.nextInt(6, 10))

/**
 * True between sunset and sunrise. Worked out for the middle of England, so the app needs no location permission.
 * Elsewhere in the UK it is up to about half an hour out. Standard low precision sun position formula.
 */
fun sunIsDown(now: Long, lat: Double = 52.5, lon: Double = -1.5): Boolean {
    fun rad(deg: Double) = deg * PI / 180
    val d = now / DAY.toDouble() - 10957.5 // days since noon on 1 January 2000
    val g = rad(357.529 + 0.98560028 * d)
    val l = rad(280.459 + 0.98564736 * d + 1.915 * sin(g) + 0.020 * sin(2 * g))
    val tilt = rad(23.439)
    val declination = asin(sin(tilt) * sin(l))
    val hourAngle = rad(280.46062 + 360.98564737 * d + lon) - atan2(cos(tilt) * sin(l), cos(l))
    val height = asin(sin(rad(lat)) * sin(declination) + cos(rad(lat)) * cos(declination) * cos(hourAngle))
    return height < rad(-0.833) // the sun's top edge touching the horizon
}
