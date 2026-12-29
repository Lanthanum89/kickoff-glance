package io.github.lanthanum89.kickoff

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import kotlin.random.Random

/** The sum that stands between the child's screen and the grown-up corner. A wrong answer just closes it. */
@Composable
fun Gate(onOpen: () -> Unit, onClose: () -> Unit) {
    val sum = remember { newSum(Random.Default) }
    var typed by rememberSaveable { mutableStateOf("") }
    fun answer() = if (sum.opens(typed)) onOpen() else onClose()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Grown-ups only") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("What is ${sum.a} + ${sum.b}?")
                OutlinedTextField(
                    typed, { typed = it.filter(Char::isDigit).take(3) }, singleLine = true, label = { Text("Answer") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { answer() }),
                )
            }
        },
        confirmButton = { Button(onClick = ::answer) { Text("OK") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Back") } },
    )
}

/**
 * Everything a grown-up sets, and the plain facts the child's screen leaves out.
 * It is also the first screen, before there is a share link, and then it has no way back to the pitch.
 */
@Composable
fun GrownUps(
    settings: Settings, snapshot: Snapshot, now: Long, batteryOk: Boolean, notifyOk: Boolean,
    onBack: (() -> Unit)?, onLink: (String) -> Unit, onBattery: () -> Unit, onNotify: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Grown-up corner", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (onBack != null) Button(onClick = onBack) { Text("Back to the pitch") }
            Text(
                "This app is a display only. It is not a medical device, and never a basis for treatment decisions. " +
                    "The CGM's own app and the phone it is paired with stay the real alarm.",
            )

            if (settings.link != null) {
                HorizontalDivider()
                Text("Right now", style = MaterialTheme.typography.titleLarge)
                val c = snapshot.current(now)
                Text("The screen says: ${settings.play(snapshot, now).words}")
                Text(
                    when {
                        c.reading == null -> "No reading yet."
                        c.stale -> "Last reading ${mmol(c.reading.mgdl)} mmol/L at ${dayClock(c.reading.t)}, ${duration(now - c.reading.t)} ago."
                        else -> "${c.value} mmol/L, ${c.trend.arrow?.words ?: "no trend yet"}, ${duration(now - c.reading.t)} ago."
                    }
                )
                Text("Target range from the feed: ${mmol(snapshot.band.low)} to ${mmol(snapshot.band.high)} mmol/L.")
                val sensor = sensorLife(snapshot.sensorStart, now)
                val pod = podLife(snapshot.podStart, now)
                Text(changeDetail("sensor", sensor, dayClock((snapshot.sensorStart ?: 0) + SENSOR_MS)))
                Text(changeDetail("pod", pod, dayClock((snapshot.podStart ?: 0) + POD_MS)))
                snapshot.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (!notifyOk) {
                    Text("Notifications are off, so there will be no nudges.", color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onNotify) { Text("Notification settings") }
                }
                if (!batteryOk) {
                    Text("Android may stop the app while the phone sleeps, and the widget would go out of date.", color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onBattery) { Text("Allow updates") }
                }
            }

            HorizontalDivider()
            Text("Share link", style = MaterialTheme.typography.titleLarge)
            Text(
                if (settings.link == null) "Paste the Nocturne (Nightscout) share link. It stays on this phone, and the app only contacts the server in that link."
                else "A link is saved. Paste another to replace it.",
            )
            var text by rememberSaveable { mutableStateOf("") }
            var bad by rememberSaveable { mutableStateOf(false) }
            OutlinedTextField(
                text, { text = it; bad = false }, singleLine = true, isError = bad, modifier = Modifier.fillMaxWidth(),
                label = { Text("https://...") },
                supportingText = { if (bad) Text("That isn't an https link.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            )
            Button(onClick = {
                val link = cleanLink(text)
                if (link == null) bad = true else { text = ""; onLink(link) }
            }) { Text("Save link") }

            if (settings.link != null) {
                HorizontalDivider()
                Text("What the screen shows", style = MaterialTheme.typography.titleLarge)
                Toggle("Show the number", "Big, in mmol/L, with a line under it that shows where it sits between low and high.", settings.showNumber) { on -> Store.change { it.copy(showNumber = on) } }
                Toggle(
                    "Say when it's a bit high", "Off, and high looks the same as in range. Very high (13.9 and over) always shows.", settings.highsSpeak,
                ) { on -> Store.change { it.copy(highsSpeak = on) } }
                Toggle(
                    "Nudge for a low", "A notification that says \"${Play.TIME_OUT.words}\" for a low, or one on its way.", settings.nudges,
                ) { on -> Store.change { it.copy(nudges = on) } }
                Toggle(
                    "Show sensor and pod changes",
                    "\"${changeWords("pod", Life(Stage.SOON, 0, 0))}\" in the last 12 hours of a pod and the last day of a sensor, then " +
                        "\"${changeWords("pod", Life(Stage.DUE, 0, 0))}\" once it has run out. Read from the changes logged in the feed (Dexcom G7, Omnipod).",
                    settings.showChanges,
                ) { on -> Store.change { it.copy(showChanges = on) } }
                Text("The kit and the ball are chosen on the pitch, with the two round buttons.")
            }
        }
    }
}

@Composable
private fun Toggle(title: String, about: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, onValueChange = set).semantics(mergeDescendants = true) { role = Role.Switch },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(about, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(on, onCheckedChange = null)
    }
}
