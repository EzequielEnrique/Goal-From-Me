package com.goalfromme.ui.training

import com.goalfromme.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.engine.Grade
import com.goalfromme.model.Attr
import java.util.Locale

/** Dificultad 0..1 según cuánto vale la estadística que se entrena. */
fun trainingDifficulty(value: Float): Float = ((value - 35f) / 55f).coerceIn(0f, 1f)

private fun levelName(d: Float) = when {
    d < .25f -> "Principiante"
    d < .5f -> "Intermedio"
    d < .75f -> "Avanzado"
    else -> "Élite"
}

fun gradeColor(g: Grade): Color = when (g) {
    Grade.A -> C.Lime
    Grade.B -> C.Sky
    Grade.C -> C.Amber
    Grade.D -> C.Red
}

/** Minijuego → nota A–D → la sesión rinde más o menos. */
@Composable
fun TrainingScreen(vm: GameViewModel) {
    val c = vm.career ?: return
    val a = vm.trainingActivity ?: return
    val grade = vm.trainingGrade
    val main = a.main ?: return
    val d = trainingDifficulty(c.player.attr(main))
    var started by remember(a) { mutableStateOf(false) }
    val seed = c.seed xor (c.day.toLong() * 31L) xor a.ordinal.toLong()
    val variant = TrainingVariants.of(a)[TrainingVariants.pick(a, seed)]
    // Atrás en pleno minijuego no hace nada (antes cerraba la app y se perdía la sesión); en la presentación y el resultado vuelve.
    BackHandler { if (grade != null || !started) vm.closeTraining() }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        when {
            grade != null -> ResultView(vm, a.label, grade)
            !started -> IntroView(vm, a.label, main, d, variant) { started = true }
            else -> TrainingGame(a, d, seed, c.player.look, c.club.primary, c.club.secondary) { vm.finishTraining(it) }
        }
    }
}

@Composable
private fun IntroView(vm: GameViewModel, title: String, main: Attr, d: Float, variant: TrainingVariants.Variant, onStart: () -> Unit) {
    val a = vm.trainingActivity ?: return
    val c = vm.career ?: return
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SectionLabel("Entrenamiento · ${vm.trainingIntensity.label}")
            Text(up(title), style = T.Display.copy(fontSize = 53.sp, color = C.Lime))
            Vspace(4.dp)
            Text("${main.label} ${c.player.attr(main).toInt()} · Nivel del ejercicio: ${levelName(d)}", style = T.Title)
            Vspace(14.dp)
            Panel { Column { Text("Hoy: ${variant.name}", style = T.Title.copy(color = C.Amber)); Vspace(4.dp); Text(variant.howTo, style = T.Body) } }
            Vspace(14.dp)
            SectionLabel("Qué nota te llevas")
            Vspace(6.dp)
            Grade.entries.forEach { g ->
                Box(Modifier.padding(bottom = 6.dp)) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(g.letter, style = T.Display.copy(fontSize = 36.sp, color = gradeColor(g)), modifier = Modifier.padding(end = 12.dp))
                        Text("${g.label} · rinde ${(g.mult * 100).toInt()}%", style = T.Body)
                    }
                }
            }
            if (c.player.energy < 30f) {
                Vspace(8.dp)
                Text("Estás sin piernas: aun con buena nota rinde menos y hay riesgo de lesión.", style = T.Small.copy(color = C.Amber))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton("Empezar", onClick = onStart)
            SecondaryButton("Simular la sesión (nota C)", Modifier.fillMaxWidth(), onClick = { vm.finishTraining(.4f) })
            SecondaryButton("Volver", Modifier.fillMaxWidth(), onClick = vm::closeTraining)
        }
    }
}

@Composable
private fun ResultView(vm: GameViewModel, title: String, grade: Grade) {
    val day = vm.lastDay
    val accent = gradeColor(grade)
    // La nota entra con un solo asentamiento suave y suena según la letra (sin papelitos, destellos ni sacudidas).
    val fx = rememberFx(withCountdown = false, seed = grade.ordinal.toLong(), calm = true)
    val letter = remember(grade) { Animatable(1.5f) }
    val fade = remember(grade) { Animatable(0f) }
    LaunchedEffect(grade) {
        launch { fade.animateTo(1f, tween(180)) }
        delay(120)
        fx.finale(grade.letter)
        letter.animateTo(1f, spring(dampingRatio = .8f, stiffness = 300f))
    }
    FxHost(fx, Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Vspace(24.dp)
            SectionLabel("$title · resultado")
            Text(
                grade.letter,
                style = T.Display.copy(fontSize = 180.sp, lineHeight = 180.sp, color = accent),
                modifier = Modifier.graphicsLayer {
                    scaleX = letter.value
                    scaleY = letter.value
                    alpha = fade.value
                },
            )
            Text(grade.label, style = T.Headline.copy(color = accent))
            Text("Puntaje ${(vm.trainingScore * 100).toInt()}%", style = T.Small)
            Vspace(18.dp)
            SkillUnlockCard(vm.newSkills, vm::dismissSkills)
            if (vm.newSkills.isNotEmpty()) Vspace(10.dp)
            if (day != null) {
                Panel {
                    Column(Modifier.fillMaxWidth()) {
                        if (day.gains.isNotEmpty()) {
                            day.gains.entries.forEach { (at, g) ->
                                Text(
                                    "+${String.format(Locale("es"), "%.2f", g)} ${at.label}",
                                    style = T.Title.copy(color = C.Lime),
                                )
                            }
                            Vspace(4.dp)
                        }
                        Text(day.note, style = T.Body.copy(color = C.Muted))
                    }
                }
            }
            Vspace(10.dp)
            Text(
                when (grade) {
                    Grade.A -> "Todo salió. Con una nota así el entrenamiento rinde al máximo."
                    Grade.B -> "Bien hecho. Con un poco más de precisión llega la A."
                    Grade.C -> "Se puede mejorar. Una C rinde menos que lo normal."
                    Grade.D -> "Hoy no salió. Una D casi no suma: otra vez será."
                },
                style = T.Small,
                textAlign = TextAlign.Center,
            )
        }
        PrimaryButton("Seguir", onClick = vm::closeTraining)
    }
    }
}
