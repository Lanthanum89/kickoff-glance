package io.github.lanthanum89.kickoff

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.util.AtomicFile
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.math.min

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.load(this)
        Alerts.channels(this)
    }
}

data class Snapshot(
    val readings: List<Reading> = emptyList(),
    val band: Band = FALLBACK_BAND,
    val bandAt: Long = 0,
    val sensorStart: Long? = null,
    val podStart: Long? = null,
    val fetchedAt: Long = 0,
    val fails: Int = 0,
    val error: String? = null,
) {
    fun current(now: Long): Current = current(readings, now)

    /** True until the first fetch has come back, one way or the other. */
    val loading: Boolean get() = readings.isEmpty() && fetchedAt == 0L && error == null
}

data class Settings(
    val link: String? = null,
    val showNumber: Boolean = true,
    val highsSpeak: Boolean = true,
    val nudges: Boolean = true,
    val showChanges: Boolean = true,
    val kit: Int = 0,
    val ball: Int = 0,
) {
    fun play(s: Snapshot, now: Long): Play = play(s.current(now), s.band, highsSpeak, s.loading)

    /** The lines about a sensor or pod change that go on the child's screen. Empty most of the time. */
    fun changes(s: Snapshot, now: Long): List<String> =
        if (!showChanges) emptyList()
        else listOfNotNull(changeWords("sensor", sensorLife(s.sensorStart, now)), changeWords("pod", podLife(s.podStart, now)))
}

/** Everything the app remembers, held on this phone only. There is no name in it, and nowhere to type one. */
object Store {
    private const val TAG = "Kickoff"
    private const val KEEP = 3 * HOUR // enough for the trend, and nothing here draws a graph
    private lateinit var prefs: SharedPreferences
    private lateinit var file: AtomicFile
    private val fetching = Mutex()

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot
    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings

    fun load(context: Context) {
        prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        file = AtomicFile(File(context.filesDir, "snapshot.json"))
        _settings.value = Settings(
            link = prefs.getString("link", null),
            showNumber = prefs.getBoolean("showNumber", true),
            highsSpeak = prefs.getBoolean("highsSpeak", true),
            nudges = prefs.getBoolean("nudges", true),
            showChanges = prefs.getBoolean("showChanges", true),
            kit = prefs.getInt("kit", 0).mod(KITS.size),
            ball = prefs.getInt("ball", 0).mod(Ball.entries.size),
        )
        _snapshot.value = read()
    }

    fun change(f: (Settings) -> Settings) {
        val before = _settings.value
        _settings.update(f)
        val s = _settings.value
        prefs.edit {
            putString("link", s.link)
            putBoolean("showNumber", s.showNumber)
            putBoolean("highsSpeak", s.highsSpeak)
            putBoolean("nudges", s.nudges)
            putBoolean("showChanges", s.showChanges)
            putInt("kit", s.kit)
            putInt("ball", s.ball)
        }
        if (s.link != before.link) show(Snapshot()) // never show one feed's readings under another
    }

    /** Which nudges have fired and not cleared. Kept on disk so a restart doesn't repeat them. */
    var fired: Set<Nudge>
        get() = prefs.getStringSet("fired", null).orEmpty().mapNotNull { n -> Nudge.entries.find { it.name == n } }.toSet()
        set(v) = prefs.edit { putStringSet("fired", v.map { it.name }.toSet()) }

    fun show(s: Snapshot) {
        _snapshot.value = s
        write(s)
    }

    fun fail(message: String) = _snapshot.update { it.copy(error = message) }

    /** Fetches what is new. Problems end up in the snapshot, where the grown-up corner shows them. */
    suspend fun refresh() = fetching.withLock {
        withContext(Dispatchers.IO) {
            val link = _settings.value.link ?: return@withContext
            val feed = Feed(link)
            val now = System.currentTimeMillis()
            val old = _snapshot.value
            val since = min(now - HOUR, (old.readings.lastOrNull()?.t ?: now) - 30 * MIN).coerceAtLeast(now - KEEP)
            var next = try {
                // A reading dated in the future would never go stale, so it is dropped.
                val fresh = feed.readings(since, now).filter { it.t <= now + 2 * MIN }
                old.copy(readings = merge(old.readings, fresh, now - KEEP), fetchedAt = now, fails = 0, error = null)
            } catch (e: FeedException) {
                old.copy(fails = old.fails + 1, error = e.message)
            }
            // The site's target range and the sensor and pod changes, every 15 minutes. Each on its own, so one the
            // link doesn't share can't hold up the others. What can't be read keeps its last known value.
            if (next.error == null && now - next.bandAt > 15 * MIN) {
                fun <T> part(old: T, f: () -> T): T = try { f() } catch (_: FeedException) { old }
                next = next.copy(
                    band = part(next.band) { feed.band() ?: next.band },
                    sensorStart = part(next.sensorStart, feed::sensorStart),
                    podStart = part(next.podStart, feed::podStart),
                    bandAt = now,
                )
            }
            if (_settings.value.link == link) show(next)
        }
    }

    private fun write(s: Snapshot) {
        val o = JSONObject()
            .put("t", JSONArray(s.readings.map { it.t })).put("g", JSONArray(s.readings.map { it.mgdl }))
            .put("low", s.band.low).put("high", s.band.high).put("band", s.bandAt).put("fetched", s.fetchedAt)
            .put("sensor", s.sensorStart ?: 0).put("pod", s.podStart ?: 0)
        synchronized(file) {
            try {
                val out = file.startWrite()
                try {
                    out.write(o.toString().toByteArray())
                    file.finishWrite(out)
                } catch (e: IOException) {
                    file.failWrite(out)
                    throw e
                }
            } catch (e: IOException) {
                Log.e(TAG, "Could not save readings", e)
                _snapshot.update { it.copy(error = "Could not save readings on this phone. Is storage full?") }
            }
        }
    }

    private fun read(): Snapshot = try {
        val o = JSONObject(String(file.readFully()))
        val t = o.getJSONArray("t")
        val g = o.getJSONArray("g")
        Snapshot(
            readings = List(t.length()) { Reading(t.getLong(it), g.getDouble(it)) },
            band = Band(o.getDouble("low"), o.getDouble("high")),
            bandAt = o.getLong("band"), fetchedAt = o.getLong("fetched"),
            sensorStart = o.optLong("sensor").takeIf { it > 0 }, podStart = o.optLong("pod").takeIf { it > 0 },
        )
    } catch (_: IOException) {
        Snapshot() // first run
    } catch (e: JSONException) {
        Log.e(TAG, "Saved readings were unreadable, fetching them again", e)
        Snapshot()
    }
}
