package com.goalfromme.ui.match

import com.goalfromme.ui.*

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.audio.AvSync
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import com.goalfromme.scene.Grade
import com.goalfromme.scene.Interaction
import com.goalfromme.scene.MashInteraction
import com.goalfromme.scene.SceneOutcome
import com.goalfromme.scene.SceneResult
import com.goalfromme.scene.SceneSim
import com.goalfromme.scene.SceneSound
import com.goalfromme.scene.SceneSpec
import com.goalfromme.ui.pixel.PixelCanvas
import com.goalfromme.ui.pixel.PixelScene
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * La cinemática de una jugada. El jugador actúa según sus estadísticas, y en los momentos clave la jugada se detiene y
 * pide un gesto a la persona (pegarle a tiempo, la fuerza del pase, la gambeta, correr): ver `TouchLayer` y `scene/Interaction.kt`.
 */
@Composable
fun SceneScreen(
    spec: SceneSpec,
    /** Solo para la pantalla de depuración: avanza la jugada estos segundos antes de mostrarla. */
    debugAdvance: Float = 0f,
    /** Solo depuración: deja la jugada quieta en ese instante, para sacar capturas comparables. */
    debugFreeze: Boolean = false,
    /** Los gestos son la esencia del juego y siempre se piden. Solo la depuración con avance (para capturas) los apaga. */
    interactive: Boolean = true,
    /** Lo que suma un gol (true) o una asistencia (false) tuya: el premio y la cuenta de la temporada. */
    extraFor: ((Boolean) -> GoalExtra)? = null,
    onFinished: (SceneResult) -> Unit,
) {
    val sim = remember(spec) { SceneSim(spec).also { it.interactive = interactive && debugAdvance <= 0f } }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scene = remember(spec) {
        PixelScene(spec.env, spec.stats.look, spec.seed xor 0x57AD1L).also {
            it.sprites.typeface = runCatching { ctx.resources.getFont(com.goalfromme.R.font.jersey10) }.getOrNull()
            // La cámara arranca sobre la pelota, sin barrido desde cualquier lado.
            it.rig.update(sim, 1f)
        }
    }
    val rig = scene.rig
    val frameState = remember { mutableIntStateOf(0) }
    var frame by frameState
    var phase by remember { mutableStateOf(sim.phase) }
    var caption by remember { mutableStateOf("") }
    var showResult by remember { mutableStateOf(false) }
    var goalHit by remember { mutableStateOf(false) }
    var outcomeHeard by remember { mutableStateOf(false) }
    // El grito en pantalla aparece apenas después de que suena (ver AvSync).
    var shoutOn by remember { mutableStateOf(false) }
    // El resultado entra al partido una sola vez, aunque se toque dos veces o el temporizador coincida con el toque.
    var finished by remember(spec) { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    // Los gestos que pide la jugada: el que la congela, el de la carrera y el último resuelto (para mostrar cómo salió).
    var askNow by remember { mutableStateOf<Interaction?>(null) }
    var runNow by remember { mutableStateOf<MashInteraction?>(null) }
    var flashNow by remember { mutableStateOf<Interaction?>(null) }

    LaunchedEffect(sim) {
        if (debugAdvance > 0f) {
            var t = 0f
            while (t < debugAdvance && sim.phase != SceneSim.Phase.DONE) {
                sim.update(1f / 60f)
                rig.update(sim, 1f / 60f)
                t += 1f / 60f
            }
            frame++
            phase = sim.phase
            caption = sim.caption
            if (debugFreeze) return@LaunchedEffect
        }
        var last = withFrameNanos { it }
        while (sim.phase != SceneSim.Phase.DONE) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceAtMost(.05f)
                last = now
                sim.update(dt)
                rig.update(sim, dt)
                frame++
                if (sim.phase != phase) phase = sim.phase
                if (sim.ask !== askNow) askNow = sim.ask
                if (sim.runAsk !== runNow) runNow = sim.runAsk
                // Cómo salió el gesto que acaba de resolverse: la capa de gestos lo muestra, lo suena y lo hace vibrar.
                sim.lastTouch?.let { t -> if (t !== flashNow && sim.lastTouchAge < .5f) flashNow = t }
                // Sonido de cada golpe a la pelota.
                while (sim.sounds.isNotEmpty()) {
                    GameAudio.play(if (sim.sounds.removeFirst() == SceneSound.SHOT) Sfx.SHOT else Sfx.PASS)
                }
                val o = sim.result?.outcome
                if (!goalHit && (o == SceneOutcome.GOAL || o == SceneOutcome.ASSIST)) {
                    goalHit = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                // Cómo termina la jugada: hinchada, palo, atajada...
                if (!outcomeHeard && o != null) {
                    outcomeHeard = true
                    playOutcome(o)
                }
                if (!shoutOn && outcomeHeard && sim.outcomeAge >= AvSync.LEAD_S) shoutOn = true
                if (sim.caption != caption) caption = sim.caption
            }
        }
        if (!outcomeHeard) {
            outcomeHeard = true
            sim.result?.outcome?.let { playOutcome(it) }
        }
        // Se terminó (o se saltó): no queda ningún gesto en pantalla.
        askNow = null
        runNow = null
        showResult = true
    }

    val letterbox by animateFloatAsState(
        targetValue = if (phase == SceneSim.Phase.INTRO || phase == SceneSim.Phase.REPLAY) 1f else .35f,
        animationSpec = tween(500),
        label = "letterbox",
    )

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PixelCanvas(Modifier.fillMaxSize(), frameState) { canvas, w, h -> scene.render(canvas, w, h, sim) }
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") frame
            if (sim.isReplay) drawRect(Color(0x26000000))
            if (sim.flash > 0f) drawRect(Color.White.copy(alpha = (sim.flash * .75f).coerceIn(0f, 1f)))

            // Bandas de cine.
            val bar = size.height * .085f * letterbox
            drawRect(Color.Black, Offset.Zero, androidx.compose.ui.geometry.Size(size.width, bar))
            drawRect(Color.Black, Offset(0f, size.height - bar), androidx.compose.ui.geometry.Size(size.width, bar))
        }

        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .pxShadow()
                        .clip(PxShape)
                        .background(Color(0xFFC83A3A))
                        .border(3.dp, C.Ink, PxShape)
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                ) {
                    Text("${spec.minute}'  ${spec.score}", style = T.Title.copy(color = Color.White))
                }
                Box(Modifier.weight(1f))
                // Se salta la presentación y el festejo, pero nunca la jugada: ahí se juega siempre.
                if (!showResult && (phase == SceneSim.Phase.INTRO || phase == SceneSim.Phase.OUTCOME || phase == SceneSim.Phase.REPLAY)) {
                    Box(
                        Modifier
                            .clip(PxShape)
                            .background(Color(0xCC05100E))
                            .border(2.dp, C.Line, PxShape)
                            .tapClickable {
                                when (sim.phase) {
                                    SceneSim.Phase.INTRO -> sim.skipIntro()
                                    SceneSim.Phase.OUTCOME, SceneSim.Phase.REPLAY -> sim.skipCinematicEnding()
                                    else -> Unit
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text("Saltar  ››", style = T.Body.copy(color = Color.White))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // Presentación del escenario.
                val introAlpha by animateFloatAsState(if (phase == SceneSim.Phase.INTRO) 1f else 0f, tween(350), label = "intro")
                if (introAlpha > 0f) {
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = 56.dp)
                            .graphicsLayer { alpha = introAlpha },
                    ) {
                        Text(up(spec.introTitle), style = T.Display.copy(color = C.Lime, fontSize = 41.sp))
                        Vspace(6.dp)
                        Text(spec.introLine, style = T.Headline.copy(fontSize = 26.sp, color = Color.White))
                    }
                }
                // Grito de gol.
                val o = sim.result?.outcome
                val shout = phase == SceneSim.Phase.OUTCOME && o != null && !showResult && shoutOn
                if (shout && o != null) {
                    val age by animateFloatAsState(1f, tween(280), label = "shoutIn")
                    Text(
                        o.headline,
                        style = T.Display.copy(
                            fontSize = if (o == SceneOutcome.GOAL) 60.sp else 40.sp,
                            lineHeight = 62.sp,
                            color = when {
                                o == SceneOutcome.GOAL || o == SceneOutcome.ASSIST -> C.Lime
                                o.good -> Color.White
                                else -> C.Amber
                            },
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = .75f + age * .25f
                                scaleY = .75f + age * .25f
                            },
                    )
                }
                if (phase == SceneSim.Phase.REPLAY) {
                    Text(
                        "REPETICIÓN",
                        style = T.Display.copy(fontSize = 26.sp, color = Color.White),
                        modifier = Modifier.align(Alignment.TopStart).padding(top = 8.dp),
                    )
                }
                // Relato (mientras se pide un gesto manda el gesto).
                if ((phase == SceneSim.Phase.PLAY || phase == SceneSim.Phase.OUTCOME) && askNow == null && runNow == null) {
                    Text(
                        caption,
                        style = T.Headline.copy(fontSize = 28.sp, color = Color.White),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(bottom = 26.dp)
                            .clip(PxShape)
                            .background(Color(0xE605100E))
                            .border(3.dp, C.Line, PxShape)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
                // Los gestos que pide la jugada (y cómo salió el último). Va encima de todo lo demás del área de juego.
                if (!showResult && phase != SceneSim.Phase.REPLAY) {
                    TouchLayer(frameState, askNow, runNow, flashNow, Modifier.fillMaxSize())
                }
            }
        }

        if (showResult) {
            sim.result?.let { r ->
                ResultCard(spec, r, extraFor) {
                    if (!finished) {
                        finished = true
                        onFinished(r)
                    }
                }
            }
        }
    }
}

/** Lo que suma un gol o una asistencia: el premio sorpresa y cuántos llevabas en la temporada antes de este. */
class GoalExtra(val drop: com.goalfromme.engine.BonusDrop, val label: String, val before: Int)

/** "8 goles": el número viejo se va para arriba y entra el nuevo, con un rebote. */
@Composable
private fun TallyFlip(label: String, before: Int) {
    val flip = remember(label, before) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(label, before) {
        delay(260)
        GameAudio.play(Sfx.TAP, .8f, 1.25f)
        delay(AvSync.LEAD_MS)
        flip.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = .45f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow))
    }
    Row(
        Modifier.clip(PxShape).background(C.Surface2).border(2.dp, C.Lime, PxShape).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(width = 34.dp, height = 30.dp).clip(PxShape), contentAlignment = Alignment.Center) {
            val v = flip.value
            Text("$before", style = T.Display.copy(fontSize = 28.sp, color = C.Muted), modifier = Modifier.graphicsLayer { translationY = -v * 40f; alpha = (1f - v).coerceIn(0f, 1f) })
            Text("${before + 1}", style = T.Display.copy(fontSize = 28.sp, color = C.Lime), modifier = Modifier.graphicsLayer { translationY = (1f - v) * 40f; alpha = v.coerceIn(0f, 1f) })
        }
        Hspace(6.dp)
        Text(label, style = T.Small)
    }
}

/** El sonido con que termina una jugada. */
private fun playOutcome(o: SceneOutcome) {
    when (o) {
        SceneOutcome.GOAL, SceneOutcome.ASSIST -> GameAudio.play(Sfx.GOAL)
        SceneOutcome.CONCEDED -> GameAudio.play(Sfx.GROAN)
        SceneOutcome.POST -> GameAudio.play(Sfx.POST)
        SceneOutcome.SAVED, SceneOutcome.BLOCKED, SceneOutcome.KEEPER_RESCUE -> GameAudio.play(Sfx.SAVE)
        SceneOutcome.MISSED, SceneOutcome.RIVAL_MISSED -> GameAudio.play(Sfx.GROAN, .6f)
        SceneOutcome.FOUL_WON, SceneOutcome.FOUL_COMMITTED -> GameAudio.play(Sfx.WHISTLE_SHORT)
        else -> Unit
    }
}

@Composable
private fun ResultCard(spec: SceneSpec, r: SceneResult, extraFor: ((Boolean) -> GoalExtra)?, onContinue: () -> Unit) {
    val mine = r.outcome == SceneOutcome.GOAL || r.outcome == SceneOutcome.ASSIST
    val extra = remember(r) { if (mine) extraFor?.invoke(r.outcome == SceneOutcome.GOAL) else null }
    // Sigue solo a los pocos segundos: el partido no se detiene por mucho rato.
    LaunchedEffect(r) {
        delay(7000)
        onContinue()
    }
    val accent = when {
        r.outcome == SceneOutcome.GOAL || r.outcome == SceneOutcome.ASSIST -> C.Lime
        r.outcome.good -> C.Sky
        else -> C.Amber
    }
    // Todos los gestos clavados: jugada perfecta.
    val perfectPlay = r.touches.isNotEmpty() && r.touches.all { it.grade == Grade.PERFECT }
    val fx = rememberFx(withCountdown = false, seed = r.minute.toLong())
    LaunchedEffect(r) {
        // Un gol se festeja con papelitos; una jugada perfecta, con premio aparte.
        if (r.outcome == SceneOutcome.GOAL || r.outcome == SceneOutcome.ASSIST) {
            fx.confetti(110)
            fx.burst(.5f, .6f, Gold, 40, 1f, .016f)
        }
        if (perfectPlay) {
            delay(250)
            fx.pop("¡JUGADA PERFECTA!", Gold, .5f, .3f, big = true, life = 1.4f)
            fx.flash(Gold, .3f)
            GameAudio.play(Sfx.COMBO)
        }
    }
    FxHost(fx, Modifier.fillMaxSize()) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xA6000000))
            .tapClickable(onClick = onContinue)
            .safeDrawingPadding()
            .padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(PxShape)
                .background(C.Surface)
                .padding(18.dp),
        ) {
            Text(r.outcome.headline, style = T.Display.copy(color = accent, fontSize = 36.sp))
            if (perfectPlay) Text("¡JUGADA PERFECTA!", style = T.Title.copy(color = Gold))
            // Lo que suma: la cuenta de la temporada que sube y el premio que cae.
            extra?.let { x ->
                Vspace(8.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TallyFlip(x.label, x.before)
                    Hspace(10.dp)
                    BonusChip(x.drop, delayMs = 420L, fx = fx, showWhy = false)
                }
            }
            Vspace(4.dp)
            Text(r.line, style = T.Title.copy(color = C.Text))
            Vspace(14.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                r.keyAttr?.let {
                    Box(
                        Modifier
                            .size(58.dp)
                            .clip(PxShape)
                            .background(C.Surface2),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("${r.keyValue}", style = T.Display.copy(color = accent, fontSize = 36.sp))
                    }
                    Hspace(12.dp)
                }
                Column(Modifier.weight(1f)) {
                    SectionLabel(r.keyAttr?.let { "Lo decidió tu ${it.label.lowercase()}" } ?: "Así fue")
                    Vspace(2.dp)
                    Text(r.explanation, style = T.Body)
                }
            }
            if (r.touches.isNotEmpty()) {
                Vspace(10.dp)
                SectionLabel("Tus toques")
                Vspace(2.dp)
                r.touches.forEach { t ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(t.what, style = T.Body)
                        Text(t.verdict, style = T.Body.copy(color = gradeColor(t.grade)))
                    }
                }
            }
            Vspace(12.dp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                val sign = if (r.ratingDelta >= 0f) "+" else ""
                Text(
                    "Nota $sign${String.format(Locale("es"), "%.2f", r.ratingDelta)}",
                    style = T.Title.copy(color = if (r.ratingDelta >= 0f) C.Lime else C.Red),
                )
                Text("Toca para seguir", style = T.Small)
            }
        }
    }
    }
}
