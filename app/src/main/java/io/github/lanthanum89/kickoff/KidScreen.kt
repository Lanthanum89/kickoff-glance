package io.github.lanthanum89.kickoff

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.withTimeoutOrNull

val Rounded = FontFamily(Font(R.font.rounded), Font(R.font.rounded_bold, FontWeight.Bold))

/** How long the Grown-ups button has to be held before it asks its sum. */
const val HOLD_MS = 2000L

/**
 * All the child sees: the number, big, with the line that shows where it sits, then one sentence and the picture.
 * With the number turned off by the grown-ups, the sentence takes its place.
 * A tap anywhere on the sentence or the picture reads the sentence aloud.
 * The shirt and the ball are the only things to change, and neither has anything to do with the reading.
 */
@Composable
fun KidScreen(
    play: Play, c: Current, band: Band, changes: List<String>, settings: Settings, night: Boolean,
    onSpeak: () -> Unit, onKit: () -> Unit, onBall: () -> Unit, onGrownUps: () -> Unit,
) {
    val arrow = c.trend.arrow.takeIf { !c.stale }
    val kit = KITS[settings.kit]
    val ball = Ball.entries[settings.ball]
    val top = Color(sky(play, night).first)
    val plate = if (night) Color(0xFF16202E) else Color(0xF7FFFFFF)
    val ink = if (night) Color(0xFFF1F4F8) else Color(0xFF1B1B1B)
    val context = LocalContext.current
    val number = settings.showNumber && !c.stale && c.reading != null

    // The ball only turns while it is rolling along the ground.
    val rolling = arrow == Arrow.FLAT && (play == Play.GAME_ON || play == Play.HIGH || play == Play.VERY_HIGH)
    val spin = if (rolling) {
        val turn by rememberInfiniteTransition(label = "roll").animateFloat(
            0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing), RepeatMode.Restart), label = "spin",
        )
        turn
    } else 0f

    Box(Modifier.fillMaxSize().background(top)) {
        Column(
            Modifier.fillMaxSize()
                .clickable(onClickLabel = "Hear it", onClick = onSpeak)
                .clearAndSetSemantics { contentDescription = (listOf(spoken(play, c, settings.showNumber)) + changes).joinToString(" "); onClick("Hear it") { onSpeak(); true } }
        ) {
            Column(
                Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 8.dp)
                    .fillMaxWidth().shadow(4.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp)).background(plate)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (number) {
                    // The number comes first and biggest, with a line under it that shows where it sits. That is all the
                    // line does: there is no score, and no part of it is called good or bad.
                    Text(c.value, color = ink, fontFamily = Rounded, fontWeight = FontWeight.Bold, fontSize = 76.sp, lineHeight = 80.sp)
                    val face = remember { ResourcesCompat.getFont(context, R.font.rounded_bold) }
                    Canvas(Modifier.fillMaxWidth().height(72.dp)) {
                        drawIntoCanvas {
                            drawLevels(it.nativeCanvas, size.width, size.height, levelAt(c.reading!!.mgdl, band), band, ink.toArgb(), 1.sp.toPx(), face)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                val long = play.words.length > 20
                Text(
                    play.words, color = ink, fontFamily = Rounded, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    fontSize = if (number) 26.sp else if (long) 30.sp else 40.sp, lineHeight = if (number) 32.sp else if (long) 36.sp else 46.sp,
                )
            }
            // A sensor or pod change that is coming up: a job on the list, in the same calm plate as everything else.
            for (line in changes) {
                Text(
                    line, color = ink, fontFamily = Rounded, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp)).background(plate).padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            Canvas(Modifier.fillMaxWidth().weight(1f)) {
                drawIntoCanvas { drawScene(it.nativeCanvas, size.width, size.height, play, arrow, kit, ball, night, spin) }
            }
        }
        Row(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            RoundButton("Change kit. Now ${kit.name}", plate, onKit) { s -> drawShirt(this, s / 2, s / 2, s * 0.62f, kit) }
            Spacer(Modifier.width(12.dp))
            RoundButton("Change ball. Now ${ball.title}", plate, onBall) { s -> drawBall(this, s / 2, s / 2, s * 0.3f, ball) }
            Spacer(Modifier.weight(1f))
            // Small and quiet, and a tap does nothing: it has to be held, and then it asks a sum.
            Text(
                "Grown-ups", color = ink.copy(alpha = 0.8f), fontFamily = Rounded, fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(plate.copy(alpha = 0.6f))
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = { if (withTimeoutOrNull(HOLD_MS) { tryAwaitRelease() } == null) onGrownUps() })
                    }
                    .semantics { role = Role.Button; contentDescription = "Grown-ups. Press and hold."; onClick { onGrownUps(); true } }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
private fun RoundButton(says: String, plate: Color, onClick: () -> Unit, draw: android.graphics.Canvas.(Float) -> Unit) {
    Canvas(
        Modifier.size(68.dp).shadow(4.dp, CircleShape).clip(CircleShape).background(plate)
            .clickable(onClickLabel = says, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = says }
    ) {
        drawIntoCanvas { it.nativeCanvas.draw(size.width) }
    }
}

