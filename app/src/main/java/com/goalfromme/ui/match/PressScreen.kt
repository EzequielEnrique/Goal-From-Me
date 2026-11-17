package com.goalfromme.ui.match

import androidx.activity.compose.BackHandler
import com.goalfromme.ui.*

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import com.goalfromme.audio.AvSync
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.engine.Fame
import com.goalfromme.engine.Tone
import java.util.Locale

private fun toneColor(t: Tone): Color = when (t) {
    Tone.HUMILDE, Tone.SINCERO -> C.Sky
    Tone.DIPLOMATICO, Tone.EVASIVO -> C.Muted
    Tone.GRACIOSO -> C.Lime
    Tone.POLEMICO, Tone.ARROGANTE -> C.Amber
}

private fun fx(v: Float): String = (if (v >= 0f) "+" else "") + String.format(Locale("es"), "%.1f", v)

/** Rueda de prensa: cada respuesta mueve la fama, el ánimo y la confianza del DT. */
@Composable
fun PressScreen(vm: GameViewModel) {
    // "Atrás" termina la conferencia, como "Terminar sin responder más".
    BackHandler(onBack = vm::skipPress)
    val c = vm.career ?: return
    val q = vm.pressQuestions.getOrNull(vm.pressIndex) ?: return
    val answer = vm.pressAnswer
    val last = vm.pressIndex + 1 >= vm.pressQuestions.size
    // El flash de las cámaras: suena el obturador y, apenas después, la pantalla destella un poco.
    val flash = remember { Animatable(0f) }
    suspend fun shoot(gain: Float = 1f, rate: Float = 1f) {
        GameAudio.play(Sfx.CAMERA, gain, rate)
        delay(AvSync.LEAD_MS)
        flash.snapTo(.22f * gain)
        flash.animateTo(0f, tween(260))
    }
    // Cada pregunta nueva: dos o tres fotógrafos disparan.
    LaunchedEffect(vm.pressIndex) {
        delay(250)
        repeat(2 + vm.pressIndex % 2) { i ->
            shoot(if (i == 0) 1f else .7f, .9f + i * .12f)
            delay(220L + i * 90L)
        }
    }
    // Cómo reacciona la sala a tu respuesta (sin voces: murmullo, cámaras, algún aplauso).
    LaunchedEffect(answer) {
        val (opt, res) = answer ?: return@LaunchedEffect
        when {
            res.backfired -> GameAudio.play(Sfx.CHANCE, .45f, .9f)
            opt.tone == Tone.POLEMICO || opt.tone == Tone.ARROGANTE -> repeat(4) { shoot(.8f, 1f + it * .08f); delay(110) }
            opt.tone == Tone.GRACIOSO -> GameAudio.play(Sfx.CHEER, .35f, 1.15f)
            else -> shoot(.7f)
        }
        if (last) {
            delay(700)
            GameAudio.play(Sfx.APPLAUSE, .45f)
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            SectionLabel("Rueda de prensa · pregunta ${vm.pressIndex + 1} de ${vm.pressQuestions.size}")
            Text("MICRÓFONOS", style = T.Display.copy(fontSize = 46.sp, color = C.Lime))
            Vspace(4.dp)
            Meter("Fama · ${Fame.title(c.reputation)}", c.reputation, C.Amber)
            Vspace(16.dp)
            Panel {
                Column {
                    Text("${q.journalist} · ${q.outlet}", style = T.Small)
                    Vspace(6.dp)
                    Text("“${q.text}”", style = T.Headline)
                }
            }
            Vspace(14.dp)
            if (answer == null) {
                q.options.forEach { o ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(PxShape)
                            .background(C.Surface)
                            .border(1.dp, C.Line, PxShape)
                            .tapClickable { vm.answerPress(o) }
                            .padding(14.dp),
                    ) {
                        Text(up(o.tone.label), style = T.Label.copy(color = toneColor(o.tone)))
                        Vspace(2.dp)
                        Text("“${o.text}”", style = T.Body)
                    }
                }
            } else {
                val (opt, res) = answer
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(PxShape)
                        .background(C.Surface2)
                        .padding(14.dp),
                ) {
                    Text("Tú: “${opt.text}”", style = T.Body.copy(color = C.Muted))
                    Vspace(8.dp)
                    Text(res.reply, style = T.Title.copy(color = if (res.backfired) C.Red else C.Text))
                    Vspace(10.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Eff("Fama", res.fame)
                        Eff(if (c.isManager) "Vestuario" else "Ánimo", res.morale)
                        Eff(if (c.isManager) "Dirigencia" else "Confianza DT", res.trust)
                    }
                }
                if (last) {
                    Vspace(14.dp)
                    val (f, m, t) = vm.pressTotals
                    Panel {
                        Column {
                            SectionLabel("Balance de la rueda de prensa")
                            Vspace(4.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Eff("Fama", f)
                                Eff(if (c.isManager) "Vestuario" else "Ánimo", m)
                                Eff(if (c.isManager) "Dirigencia" else "Confianza DT", t)
                            }
                            Vspace(4.dp)
                            Text("Ahora eres: ${Fame.title(c.reputation)}", style = T.Body.copy(color = C.Amber))
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
            if (answer == null) {
                SecondaryButton("Terminar sin responder más", Modifier.fillMaxWidth(), onClick = vm::skipPress)
            } else {
                PrimaryButton(if (last) "Salir de la sala" else "Siguiente pregunta", onClick = vm::nextPress)
            }
        }
    }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = flash.value }.background(Color.White))
    }
}

@Composable
private fun Eff(label: String, v: Float) {
    val color = when {
        v > 0.05f -> C.Lime
        v < -0.05f -> C.Red
        else -> C.Muted
    }
    Column {
        Text(fx(v), style = T.Title.copy(color = color))
        Text(label, style = T.Small.copy(fontSize = 16.sp))
    }
}
