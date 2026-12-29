package io.github.lanthanum89.kickoff

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Copied from CGM Glance (Background.kt): the same fetch timing, with the nudges cut down to lows.

fun dayClock(t: Long): String = SimpleDateFormat("EEE HH:mm", Locale.UK).format(Date(t))

/** Keeps the phone awake just long enough to fetch. Times out on its own. */
private object Awake {
    private var lock: PowerManager.WakeLock? = null

    @Synchronized fun hold(context: Context) {
        val l = lock ?: context.applicationContext.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "kickoff:fetch").apply { setReferenceCounted(false) }.also { lock = it }
        l.acquire(2 * MIN)
    }

    @Synchronized fun release() { lock?.takeIf { it.isHeld }?.release() }
}

/** Fetches on each start, then books an alarm for the next one. The notification and widget follow the store. */
class GlucoseService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch { combine(Store.snapshot, Store.settings) { _, _ -> }.collect { paint() } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            ServiceCompat.startForeground(this, Alerts.READING_ID, Alerts.reading(this), type)
        } catch (e: IllegalStateException) {
            Log.e("Kickoff", "Not allowed to run in the background", e)
            Store.fail(BLOCKED)
            Alarms.tick(this, System.currentTimeMillis() + 5 * MIN)
            stopSelf()
            return START_NOT_STICKY
        }
        if (Store.settings.value.link == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (job?.isActive != true) {
            Awake.hold(this)
            job = scope.launch {
                try {
                    Store.refresh()
                    Alerts.nudge(this@GlucoseService)
                } finally {
                    paint() // also when nothing new came in, so an old reading turns to "can't see the ball" on time
                    Alarms.next(this@GlucoseService)
                    Awake.release()
                }
            }
        }
        return START_STICKY
    }

    private fun paint() {
        Alerts.post(this, Alerts.READING_ID, Alerts.reading(this))
        updateWidgets(this)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val BLOCKED = "Android blocked background updates. Set this app's battery use to Unrestricted."

        fun start(context: Context) {
            if (Store.settings.value.link == null) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, GlucoseService::class.java))
            } catch (e: IllegalStateException) {
                Log.e("Kickoff", "Not allowed to start in the background", e)
                Store.fail(BLOCKED)
                Alarms.tick(context, System.currentTimeMillis() + 5 * MIN)
            }
        }
    }
}

object Alarms {
    private fun intent(context: Context) =
        PendingIntent.getBroadcast(context, 0, Intent(context, TickReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun tick(context: Context, at: Long) {
        val am = context.getSystemService(AlarmManager::class.java)
        if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context))
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context))
    }

    /** The next fetch, or the moment the reading goes stale if that comes first. */
    fun next(context: Context) {
        val s = Store.snapshot.value
        val now = System.currentTimeMillis()
        val last = s.readings.lastOrNull()?.t
        val fetch = now + nextWait(last, s.fails, now)
        val stale = last?.let { it + STALE_MS + 1000 }?.takeIf { it > now }
        tick(context, if (stale != null) minOf(fetch, stale) else fetch)
    }
}

class TickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Awake.hold(context)
        GlucoseService.start(context)
    }
}

class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = GlucoseService.start(context)
}

object Alerts {
    const val READING_ID = 1
    private const val NUDGE_ID = 10

    fun channels(context: Context) {
        val m = context.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel("reading", "How the game is going", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        m.createNotificationChannel(NotificationChannel("nudge", "Time out: low and low soon", NotificationManager.IMPORTANCE_HIGH))
    }

    fun post(context: Context, id: Int, n: Notification) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return // the grown-up corner says notifications are off
        NotificationManagerCompat.from(context).notify(id, n)
    }

    /** A nudge only, and only for a low or one on its way. The CGM's own app and the phone it is paired with stay the real alarm. */
    fun nudge(context: Context) {
        val s = Store.snapshot.value
        val settings = Store.settings.value
        val now = System.currentTimeMillis()
        val c = s.current(now)
        val (fire, fired) = nudges(c, Store.fired)
        for (n in Store.fired - fired) NotificationManagerCompat.from(context).cancel(NUDGE_ID + n.ordinal)
        Store.fired = fired
        if (!settings.nudges) return
        // One at a time: a low already says it all, so "low soon" doesn't pile on at the same moment.
        val n = fire.minByOrNull { it.ordinal } ?: return
        val p = settings.play(s, now)
        post(
            context, NUDGE_ID + n.ordinal,
            NotificationCompat.Builder(context, "nudge")
                .setSmallIcon(R.drawable.ball)
                .setColor(sky(p, false).first)
                .setContentTitle(p.words)
                .setContentText(if (settings.showNumber) "${c.value}, ${c.trend.arrow?.words ?: "no trend yet"}" else null)
                .setContentIntent(open(context)).setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_REMINDER)
                .build()
        )
    }

    fun open(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** The notification Android asks for while the app fetches in the background. It says what the screen says. */
    fun reading(context: Context): Notification {
        val s = Store.snapshot.value
        val settings = Store.settings.value
        val now = System.currentTimeMillis()
        val c = s.current(now)
        val p = settings.play(s, now)
        val b = NotificationCompat.Builder(context, "reading")
            .setSmallIcon(R.drawable.ball)
            .setContentIntent(open(context))
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setColor(sky(p, false).first).setColorized(true)
            .setContentTitle(p.words)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (c.stale || c.reading == null) b.setShowWhen(false)
        else {
            if (settings.showNumber) b.setContentText("${c.value}, ${c.trend.arrow?.words ?: "no trend yet"}")
            b.setWhen(c.reading.t).setShowWhen(true).setUsesChronometer(true) // counts up, so its age is always true
        }
        return b.build()
    }
}
