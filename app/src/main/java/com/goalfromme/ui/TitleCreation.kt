package com.goalfromme.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Names
import com.goalfromme.model.Appearance
import com.goalfromme.model.Celebration
import com.goalfromme.model.Foot
import com.goalfromme.model.Palette
import com.goalfromme.model.Position
import com.goalfromme.model.overall
import com.goalfromme.scene.PitchState
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.TimeOfDay
import com.goalfromme.scene.Weather
import com.goalfromme.ui.scene.Camera3D
import com.goalfromme.ui.scene.StadiumPainter
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun TitleScreen(vm: GameViewModel) {
    var confirmNew by remember { mutableStateOf(false) }
    val career = vm.career
    Box(Modifier.fillMaxSize()) {
        TitleBackdrop()
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0x33000000), Color(0x00000000), Color(0xE607130E), C.Bg))),
        )
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
        ) {
            Box(Modifier.weight(1f))
            Text("GOAL", style = T.Display.copy(fontSize = 84.sp, lineHeight = 78.sp, color = C.Text))
            Text("FROM ME", style = T.Display.copy(fontSize = 54.sp, lineHeight = 54.sp, color = C.Lime))
            Vspace(8.dp)
            Text(
                "Una sola historia. La tuya. Del fondo del banco hasta donde te den las piernas.",
                style = T.Body.copy(color = C.Text),
            )
            Vspace(26.dp)
            if (career != null) {
                PrimaryButton("Continuar", onClick = vm::continueStory)
                Vspace(8.dp)
                Text(
                    "${career.player.fullName} · ${career.player.age} años · media ${career.player.overall} · ${career.club.name}",
                    style = T.Small,
                )
                Vspace(14.dp)
                SecondaryButton("Empezar otra historia", Modifier.fillMaxWidth()) { confirmNew = true }
            } else {
                PrimaryButton("Empezar mi historia", onClick = vm::goCreate)
            }
        }
    }
    if (confirmNew) {
        AlertDialog(
            onDismissRequest = { confirmNew = false },
            containerColor = C.Surface,
            title = { Text("¿Empezar de cero?", style = T.Headline) },
            text = { Text("Sólo hay una historia a la vez. Si empiezas otra, se borra la carrera de ${career?.player?.fullName}.", style = T.Body) },
            confirmButton = {
                TextButton(onClick = { confirmNew = false; vm.goCreate() }) { Text("Sí, empezar otra", style = T.Title.copy(color = C.Red)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmNew = false }) { Text("No", style = T.Title.copy(color = C.Text)) }
            },
        )
    }
}

@Composable
private fun TitleBackdrop() {
    val env = remember {
        SceneEnv(
            weather = Weather.SOL,
            time = TimeOfDay.NOCHE,
            pitch = PitchState.IMPECABLE,
            tier = 3,
            crowd = 1f,
            windX = 0f,
            myPrimary = 0xFFC6FF3D,
            mySecondary = 0xFF07130E,
            rivalPrimary = 0xFFFFFFFF,
            rivalSecondary = 0xFF111111,
            homePrimary = 0xFFC6FF3D,
            awayPrimary = 0xFFFFFFFF,
            stadium = "",
        )
    }
    val painter = remember { StadiumPainter(env, 7L) }
    val cam = remember { Camera3D() }
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                t += (now - last) / 1_000_000_000f
                last = now
            }
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val a = t * .05f
        cam.ex = sin(a) * 12f
        cam.ey = 19f + cos(a) * 3f
        cam.ez = 3.2f
        cam.tx = sin(a) * 2f
        cam.ty = -2f
        cam.tz = 7.5f
        cam.fov = 66f
        cam.prepare(size.width, size.height)
        painter.drawBackdrop(this, cam)
        painter.drawGround(this, cam, 0f, null)
        painter.drawWeather(this, cam, t)
    }
}

private val inputColors
    @Composable get() = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = C.Lime,
        unfocusedBorderColor = C.Line,
        focusedLabelColor = C.Lime,
        unfocusedLabelColor = C.Muted,
        cursorColor = C.Lime,
        focusedTextColor = C.Text,
        unfocusedTextColor = C.Text,
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreationScreen(vm: GameViewModel) {
    BackHandler(onBack = vm::goBackToTitle)
    var step by remember { mutableIntStateOf(0) }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("Argentina") }
    var number by remember { mutableStateOf("9") }
    var position by remember { mutableStateOf(Position.DELANTERO) }
    var foot by remember { mutableStateOf(Foot.DERECHO) }
    var look by remember { mutableStateOf(Appearance()) }

    val kitA = C.Lime
    val kitB = C.Bg
    val nameOk = first.isNotBlank() && last.isNotBlank()

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel("Paso ${step + 1} de 3")
                Text(
                    when (step) {
                        0 -> "¿Quién eres?"
                        1 -> "¿Cómo juegas?"
                        else -> "Tu pinta"
                    },
                    style = T.Display,
                )
                Text(
                    listOf(first, last).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Sin nombre todavía" },
                    style = T.Body.copy(color = C.Muted),
                )
            }
            PlayerPortrait(
                look, kitA, kitB, number.toIntOrNull() ?: 9,
                Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(C.Surface2),
            )
        }
        Vspace(16.dp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (step) {
                0 -> {
                    OutlinedTextField(
                        value = first, onValueChange = { first = it.take(14) },
                        label = { Text("Nombre") }, singleLine = true, colors = inputColors,
                        textStyle = T.Body,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Vspace(10.dp)
                    OutlinedTextField(
                        value = last, onValueChange = { last = it.take(16) },
                        label = { Text("Apellido (el que dirá el relator)") }, singleLine = true, colors = inputColors,
                        textStyle = T.Body,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Vspace(10.dp)
                    OutlinedTextField(
                        value = number, onValueChange = { v -> number = v.filter { it.isDigit() }.take(2) },
                        label = { Text("Número de camiseta") }, singleLine = true, colors = inputColors,
                        textStyle = T.Body,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Vspace(16.dp)
                    SectionLabel("País")
                    Vspace(8.dp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Names.COUNTRIES.forEach { c ->
                            SelectChip(c, c == country) { country = c }
                        }
                    }
                }
                1 -> {
                    SectionLabel("Posición")
                    Vspace(8.dp)
                    Position.entries.forEach { p ->
                        val sel = p == position
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) C.Surface2 else C.Surface)
                                .border(1.5.dp, if (sel) C.Lime else C.Line, RoundedCornerShape(12.dp))
                                .clickable { position = p }
                                .padding(14.dp),
                        ) {
                            Text(p.label, style = T.Title.copy(color = if (sel) C.Lime else C.Text))
                            Text(p.blurb, style = T.Small)
                        }
                    }
                    Vspace(10.dp)
                    SectionLabel("Pie hábil")
                    Vspace(8.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Foot.entries.forEach { f -> SelectChip(f.label, f == foot) { foot = f } }
                    }
                }
                else -> {
                    LookEditor(look) { look = it }
                }
            }
        }
        Vspace(10.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) SecondaryButton("Atrás") { step-- }
            PrimaryButton(
                if (step < 2) "Siguiente" else "Empezar la historia",
                Modifier.weight(1f),
                enabled = step != 0 || nameOk,
            ) {
                if (step < 2) {
                    step++
                } else {
                    vm.startCareer(
                        NewPlayerInput(
                            first.trim(), last.trim(), country, position, foot,
                            (number.toIntOrNull() ?: 9).coerceIn(1, 99), look,
                        ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LookEditor(look: Appearance, onChange: (Appearance) -> Unit) {
    Column {
        SectionLabel("Piel")
        Vspace(8.dp)
        SwatchRow(Palette.skins, look.skin) { onChange(look.copy(skin = it)) }
        Vspace(16.dp)
        SectionLabel("Peinado")
        Vspace(8.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Palette.hairStyles.forEachIndexed { i, s ->
                SelectChip(s, look.hairStyle == i) { onChange(look.copy(hairStyle = i)) }
            }
        }
        Vspace(16.dp)
        SectionLabel("Color de pelo")
        Vspace(8.dp)
        SwatchRow(Palette.hairColors, look.hairColor) { onChange(look.copy(hairColor = it)) }
        Vspace(16.dp)
        SectionLabel("Festejo de gol")
        Vspace(8.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Celebration.entries.forEach { c ->
                SelectChip(c.label, look.celebration == c) { onChange(look.copy(celebration = c)) }
            }
        }
    }
}

@Composable
private fun SwatchRow(colors: List<Long>, selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        colors.forEachIndexed { i, c ->
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(c))
                    .border(if (i == selected) 3.dp else 1.dp, if (i == selected) C.Lime else C.Line, CircleShape)
                    .clickable { onPick(i) },
            )
        }
    }
}
