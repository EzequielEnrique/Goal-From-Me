package com.goalfromme.ui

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
    val c = vm.career ?: return
    val q = vm.pressQuestions.getOrNull(vm.pressIndex) ?: return
    val answer = vm.pressAnswer
    val last = vm.pressIndex + 1 >= vm.pressQuestions.size

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            SectionLabel("Rueda de prensa · pregunta ${vm.pressIndex + 1} de ${vm.pressQuestions.size}")
            Text("MICRÓFONOS", style = T.Display.copy(fontSize = 38.sp, color = C.Lime))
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
                            .clip(RoundedCornerShape(12.dp))
                            .background(C.Surface)
                            .border(1.dp, C.Line, RoundedCornerShape(12.dp))
                            .clickable { vm.answerPress(o) }
                            .padding(14.dp),
                    ) {
                        Text(o.tone.label.uppercase(), style = T.Label.copy(color = toneColor(o.tone)))
                        Vspace(2.dp)
                        Text("“${o.text}”", style = T.Body)
                    }
                }
                Text("Tu temple (${c.player.attr(com.goalfromme.model.Attr.COMPOSURE).toInt()}) ayuda a no meter la pata con las respuestas picantes.", style = T.Small)
            } else {
                val (opt, res) = answer
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(C.Surface2)
                        .padding(14.dp),
                ) {
                    Text("Tú: “${opt.text}”", style = T.Body.copy(color = C.Muted))
                    Vspace(8.dp)
                    Text(res.reply, style = T.Title.copy(color = if (res.backfired) C.Red else C.Text))
                    Vspace(10.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Eff("Fama", res.fame)
                        Eff("Ánimo", res.morale)
                        Eff("Confianza DT", res.trust)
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
                                Eff("Ánimo", m)
                                Eff("Confianza DT", t)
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
        Text(label, style = T.Small.copy(fontSize = 13.sp))
    }
}
