package io.github.lanthanum89.kickoff

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val resumes = mutableIntStateOf(0)
    private var voice: TextToSpeech? = null
    private var voiceReady = false

    // Never saved: the corner shuts itself whenever the app leaves the screen, so the child can't find it left open.
    private var inCorner by mutableStateOf(false)
    private var atGate by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The phone's own voice. If it has none, a tap is simply silent.
        voice = TextToSpeech(this) { status ->
            voiceReady = status == TextToSpeech.SUCCESS
            if (voiceReady) voice?.language = Locale.UK
        }
        setContent { Root(resumes.intValue) }
    }

    override fun onResume() {
        super.onResume()
        resumes.intValue++
        GlucoseService.start(this) // refetch whenever the app is opened
    }

    override fun onPause() {
        voice?.stop()
        super.onPause()
    }

    override fun onStop() {
        inCorner = false
        atGate = false
        super.onStop()
    }

    override fun onDestroy() {
        voice?.shutdown()
        super.onDestroy()
    }

    private fun say(words: String) {
        if (voiceReady) voice?.speak(words, TextToSpeech.QUEUE_FLUSH, null, "sentence")
    }

    @SuppressLint("BatteryLife") // sideloaded, and it only works if the phone lets it wake
    private fun askForBattery() =
        startActivity(Intent(ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))

    @Composable
    private fun Root(resumed: Int) {
        val settings by Store.settings.collectAsState()
        val snapshot by Store.snapshot.collectAsState()
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        // Only while the screen is showing. The service keeps the app alive for good, so a plain loop would tick all day unseen.
        LaunchedEffect(Unit) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    now = System.currentTimeMillis()
                    delay(5_000)
                }
            }
        }
        val batteryOk = remember(resumed) { getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName) }
        var notifyOk by remember(resumed) { mutableStateOf(NotificationManagerCompat.from(this).areNotificationsEnabled()) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            notifyOk = ok
            GlucoseService.start(this)
        }

        val night = sunIsDown(now)
        val play = settings.play(snapshot, now)
        val onPitch = settings.link != null && !inCorner
        LaunchedEffect(onPitch, play, night) {
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
                !onPitch || inkOn(sky(play, night).first) != -1
        }

        val t = Typography()
        MaterialTheme(
            lightColorScheme(primary = Color(0xFF1F6B34), secondary = Color(0xFF1F6B34), surface = Color(0xFFFAFDF8), background = Color(0xFFFAFDF8)),
            typography = t.copy(
                headlineSmall = t.headlineSmall.copy(fontFamily = Rounded), titleLarge = t.titleLarge.copy(fontFamily = Rounded),
                bodyLarge = t.bodyLarge.copy(fontFamily = Rounded), bodyMedium = t.bodyMedium.copy(fontFamily = Rounded),
                bodySmall = t.bodySmall.copy(fontFamily = Rounded), labelLarge = t.labelLarge.copy(fontFamily = Rounded),
            ),
        ) {
            if (!onPitch) {
                if (settings.link != null) BackHandler { inCorner = false }
                GrownUps(
                    settings, snapshot, now, batteryOk = batteryOk, notifyOk = notifyOk,
                    onBack = if (settings.link != null) ({ inCorner = false }) else null,
                    onLink = { link ->
                        Store.change { it.copy(link = link) }
                        inCorner = true // stay, so the grown-up sees the first reading arrive
                        if (Build.VERSION.SDK_INT >= 33 && !notifyOk) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else GlucoseService.start(this)
                    },
                    onBattery = ::askForBattery,
                    onNotify = {
                        startActivity(
                            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                        )
                    },
                )
            } else {
                KidScreen(
                    play, snapshot.current(now), snapshot.band, settings.changes(snapshot, now), settings, night,
                    onSpeak = { say((listOf(spoken(play, snapshot.current(now), settings.showNumber)) + settings.changes(snapshot, now)).joinToString(" ")) },
                    onKit = { Store.change { it.copy(kit = (it.kit + 1) % KITS.size) } },
                    onBall = { Store.change { it.copy(ball = (it.ball + 1) % Ball.entries.size) } },
                    onGrownUps = { atGate = true },
                )
                if (atGate) Gate(onOpen = { atGate = false; inCorner = true }, onClose = { atGate = false })
            }
        }
    }
}
