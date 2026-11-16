package com.goalfromme.ui.hub

import com.goalfromme.ui.*
import com.goalfromme.audio.AvSync
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import kotlinx.coroutines.launch

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.goalfromme.model.Club
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private val Paper = Color(0xFFF4EBD2)
private val Ink = Color(0xFF1B2A6B)
private val PaperLine = Color(0xFFC9BFA0)

/** Un trazo de firma único por jugador: garabato fluido con un "bucle" inicial y un subrayado. */
private fun signaturePoints(name: String): List<Offset> {
    val r = Random(name.hashCode().toLong())
    val pts = ArrayList<Offset>()
    // Inicial grande: sube, baja y vuelve (un bucle).
    pts += Offset(.04f, .75f)
    pts += Offset(.10f, .15f + r.nextFloat() * .1f)
    pts += Offset(.17f, .85f)
    pts += Offset(.12f, .55f)
    pts += Offset(.22f, .35f)
    var x = .22f
    while (x < .94f) {
        x += .06f + r.nextFloat() * .05f
        val up = pts.size % 2 == 0
        pts += Offset(x.coerceAtMost(.96f), if (up) .25f + r.nextFloat() * .2f else .62f + r.nextFloat() * .2f)
    }
    return pts
}

private fun buildPath(pts: List<Offset>, w: Float, h: Float): Path = Path().apply {
    fun p(o: Offset) = Offset(o.x * w, o.y * h)
    moveTo(p(pts[0]).x, p(pts[0]).y)
    for (i in 1 until pts.size - 1) {
        val a = p(pts[i]); val b = p(pts[i + 1])
        quadraticTo(a.x, a.y, (a.x + b.x) / 2f, (a.y + b.y) / 2f)
    }
    lineTo(p(pts.last()).x, p(pts.last()).y)
}

/**
 * Escena de firma: un contrato sobre la mesa, una lapicera que traza la firma del jugador y un sello "FIRMADO".
 * Al terminar llama a [onDone] (ahí se aplica el contrato de verdad).
 */
@Composable
fun SigningOverlay(player: String, club: Club, kind: String, onDone: () -> Unit) {
    val pen = remember { Animatable(0f) }
    val under = remember { Animatable(0f) }
    val stamp = remember { Animatable(0f) }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(Unit) {
        delay(450 - AvSync.LEAD_MS)
        // La birome raspa mientras se dibuja la firma (el sonido arranca apenas antes que el trazo).
        launch {
            for (i in 0 until 3) {
                GameAudio.play(Sfx.PEN, rate = .95f + i * .06f)
                delay(800)
            }
        }
        delay(AvSync.LEAD_MS)
        pen.animateTo(1f, tween(2300, easing = LinearEasing))
        under.animateTo(1f, tween(380, easing = LinearEasing))
        delay(120)
        // El sello: el golpe suena y vibra un instante antes de que se vea caer.
        GameAudio.play(Sfx.SAVE, .8f, .8f)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        delay(AvSync.LEAD_MS)
        stamp.animateTo(1f, spring(dampingRatio = .4f, stiffness = Spring.StiffnessMedium))
        GameAudio.play(Sfx.APPLAUSE, .5f)
        delay(1000)
        onDone()
    }
    val pts = remember(player) { signaturePoints(player) }
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color(0xE6030A06)), contentAlignment = Alignment.Center) {
            Box(Modifier.padding(22.dp)) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(PxShape)
                        .background(Paper)
                        .border(3.dp, Color(0xFF8C7B52), PxShape)
                        .padding(18.dp),
                ) {
                    Text("CONTRATO", style = T.Display.copy(fontSize = 34.sp, color = Ink))
                    Text(up(kind), style = T.Label.copy(color = Color(0xFF6A5C3A)))
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ClubBadge(club, 40.dp)
                        Text(club.name, style = T.Title.copy(color = Ink), modifier = Modifier.padding(start = 10.dp))
                    }
                    Column(Modifier.padding(top = 14.dp)) {
                        listOf(1f, .92f, .97f, .6f).forEach { f ->
                            Box(Modifier.padding(vertical = 4.dp).fillMaxWidth(f).height(5.dp).background(PaperLine))
                        }
                    }
                    Text("Firma del jugador", style = T.Label.copy(color = Color(0xFF6A5C3A)), modifier = Modifier.padding(top = 22.dp))
                    Box(Modifier.fillMaxWidth().height(120.dp)) {
                        Canvas(Modifier.fillMaxSize()) {
                            // Línea donde se firma.
                            drawLine(Color(0xFF8C7B52), Offset(0f, size.height * .92f), Offset(size.width, size.height * .92f), 2.dp.toPx())
                            val path = buildPath(pts, size.width, size.height * .85f)
                            val pm = PathMeasure().also { it.setPath(path, false) }
                            val len = pm.length
                            val dst = Path()
                            pm.getSegment(0f, len * pen.value, dst, true)
                            drawPath(dst, Ink, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                            if (pen.value < 1f && pen.value > 0f) {
                                val tip = pm.getPosition(len * pen.value)
                                drawLine(Color(0xFF222222), tip, Offset(tip.x + 26.dp.toPx(), tip.y - 44.dp.toPx()), 6.dp.toPx(), StrokeCap.Round)
                                drawCircle(Ink, 3.dp.toPx(), tip)
                            }
                            if (under.value > 0f) {
                                val y = size.height * .88f
                                val x0 = size.width * .12f
                                val x1 = x0 + (size.width * .78f) * under.value
                                val ux = Path().apply {
                                    moveTo(x0, y)
                                    var x = x0
                                    while (x < x1) { lineTo(x, y + sin((x - x0) / 40f).toFloat() * 3.dp.toPx() - (x - x0) / size.width * 8.dp.toPx()); x += 6f }
                                }
                                drawPath(ux, Ink, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                            }
                        }
                    }
                    Text(player, style = T.Small.copy(color = Ink))
                }
                // Sello.
                val s = stamp.value
                if (s > 0f) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 6.dp, bottom = 52.dp)
                            .graphicsLayer {
                                rotationZ = -14f
                                scaleX = 0.4f + 0.6f * s
                                scaleY = 0.4f + 0.6f * s
                                alpha = s.coerceIn(0f, 1f)
                            }
                            .border(4.dp, Color(0xFFC8261C), PxShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) { Text("FIRMADO", style = T.Display.copy(fontSize = 34.sp, color = Color(0xFFC8261C))) }
                }
            }
        }
    }
}
