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
import com.goalfromme.scene.Actor
import com.goalfromme.scene.ActorSpec
import com.goalfromme.scene.Ball
import com.goalfromme.scene.Pose
import com.goalfromme.scene.Side
import com.goalfromme.engine.RealWorld
import com.goalfromme.model.Club
import com.goalfromme.model.ClubStyle
import com.goalfromme.ui.pixel.PixelCam
import com.goalfromme.ui.pixel.PixelCanvas
import com.goalfromme.ui.pixel.PixelScene
import kotlin.math.atan2
import kotlin.math.hypot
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
            Text("GOAL", style = T.Display.copy(fontSize = 101.sp, lineHeight = 94.sp, color = C.Text))
            Text("FROM ME", style = T.Display.copy(fontSize = 65.sp, lineHeight = 65.sp, color = C.Lime))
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
            shape = PxShape,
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
            myPrimary = 0xFFD9F24A,
            mySecondary = 0xFF07130E,
            rivalPrimary = 0xFFFFFFFF,
            rivalSecondary = 0xFF111111,
            homePrimary = 0xFFD9F24A,
            awayPrimary = 0xFFFFFFFF,
            stadium = "",
        )
    }
    val scene = remember { PixelScene(env, Appearance(), 7L) }
    val frame = remember { mutableIntStateOf(0) }
    val cam = remember { PixelCam().also { it.ppm = 12f; it.y = 52f } }
    val ball = remember { Ball() }
    val actors = remember {
        List(7) { i ->
            val side = when (i) { 0 -> Side.ME; in 1..3 -> Side.RIVAL; else -> Side.MATE }
            Actor(ActorSpec(side, "Jugador", "J$i", 10 + i, 60f, 0f, 52f, looks = i * 11 + 3))
        }
    }
    val clock = remember { floatArrayOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceAtMost(.05f)
                last = now
                clock[0] += dt
                val t = clock[0]
                for ((i, a) in actors.withIndex()) {
                    // Cada uno trota en su propia órbita alrededor del medio campo.
                    val w = .45f + i * .07f
                    val th = t * w + i * 1.1f
                    val rx = 6f + i * 1.6f
                    val ry = 8f + (i % 3) * 3f
                    val nx = cos(th) * rx
                    val ny = 52f + sin(th) * ry
                    a.vx = (nx - a.x) / dt.coerceAtLeast(.001f)
                    a.vy = (ny - a.y) / dt.coerceAtLeast(.001f)
                    a.x = nx
                    a.y = ny
                    val sp = hypot(a.vx, a.vy)
                    if (sp > .5f) a.heading = atan2(a.vy, a.vx)
                    a.stride += sp * dt / (1.1f + .36f * sp)
                    a.pose = Pose.RUN
                }
                val me = actors[0]
                ball.x = me.x + cos(me.heading) * .6f
                ball.y = me.y + sin(me.heading) * .6f
                ball.z = .11f
                ball.spin += dt * 9f
                cam.x = sin(t * .13f) * 4f
                cam.y = 52f + cos(t * .1f) * 5f
                frame.intValue++
            }
        }
    }
    PixelCanvas(Modifier.fillMaxSize(), frame) { c, w, h -> scene.renderRaw(c, w, h, cam, actors, ball, clock[0]) }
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
    // Paso 4: club real (o empezar de abajo con clubes ficticios).
    var realMode by remember { mutableStateOf(false) }
    var continent by remember { mutableStateOf(RealWorld.CONTINENTS.first()) }
    var leagueKey by remember { mutableStateOf<String?>(null) }
    var pickedClub by remember { mutableStateOf<String?>(null) }
    val pickedReal = leagueKey?.let { k -> RealWorld.league(k).clubs.firstOrNull { it.name == pickedClub } }

    val kitA = pickedReal?.let { Color(it.primary) } ?: C.Lime
    val kitB = pickedReal?.let { Color(it.secondary) } ?: C.Bg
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
                SectionLabel("Paso ${step + 1} de 4")
                Text(
                    when (step) {
                        0 -> "¿Quién eres?"
                        1 -> "¿Cómo juegas?"
                        2 -> "Tu pinta"
                        else -> "Tu club"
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
                    .clip(PxShape)
                    .background(C.Surface2),
            )
        }
        Vspace(16.dp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when (step) {
                0 -> {
                    OutlinedTextField(
                        value = first, onValueChange = { first = it.take(14) },
                        label = { Text("Nombre") }, singleLine = true, colors = inputColors, shape = PxShape,
                        textStyle = T.Body,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Vspace(10.dp)
                    OutlinedTextField(
                        value = last, onValueChange = { last = it.take(16) },
                        label = { Text("Apellido (el que dirá el relator)") }, singleLine = true, colors = inputColors, shape = PxShape,
                        textStyle = T.Body,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Vspace(10.dp)
                    OutlinedTextField(
                        value = number, onValueChange = { v -> number = v.filter { it.isDigit() }.take(2) },
                        label = { Text("Número de camiseta") }, singleLine = true, colors = inputColors, shape = PxShape,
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
                                .clip(PxShape)
                                .background(if (sel) C.Surface2 else C.Surface)
                                .border(1.5.dp, if (sel) C.Lime else C.Line, PxShape)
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
                2 -> {
                    LookEditor(look) { look = it }
                }
                else -> ClubPicker(
                    realMode, continent, leagueKey, pickedClub,
                    onMode = { realMode = it; if (!it) { leagueKey = null; pickedClub = null } },
                    onContinent = { continent = it; leagueKey = null; pickedClub = null },
                    onLeague = { leagueKey = it; pickedClub = null },
                    onClub = { pickedClub = it },
                )
            }
        }
        Vspace(10.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) SecondaryButton("Atrás") { step-- }
            PrimaryButton(
                if (step < 3) "Siguiente" else "Empezar la historia",
                Modifier.weight(1f),
                enabled = (step != 0 || nameOk) && (step != 3 || !realMode || pickedReal != null),
            ) {
                if (step < 3) {
                    step++
                } else {
                    vm.startCareer(
                        NewPlayerInput(
                            first.trim(), last.trim(), country, position, foot,
                            (number.toIntOrNull() ?: 9).coerceIn(1, 99), look,
                            realLeague = if (realMode) leagueKey else null,
                            realClub = if (realMode) pickedClub else null,
                        ),
                    )
                }
            }
        }
    }
}

/** Elegir el club: del mundo ficticio (arrancas de abajo) o uno real de su liga. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClubPicker(
    realMode: Boolean,
    continent: String,
    leagueKey: String?,
    pickedClub: String?,
    onMode: (Boolean) -> Unit,
    onContinent: (String) -> Unit,
    onLeague: (String) -> Unit,
    onClub: (String) -> Unit,
) {
    Column {
        ModeCard(
            "Empezar de abajo", "Un club chico de una liga amateur inventada. Hay que ganarse todo, categoría por categoría.",
            !realMode,
        ) { onMode(false) }
        Vspace(8.dp)
        ModeCard(
            "Fichar por un club real", "Elige un continente, una liga y el club de primera división con su camiseta. Empiezas entre los suplentes.",
            realMode,
        ) { onMode(true) }
        if (!realMode) return@Column
        Vspace(16.dp)
        SectionLabel("Continente")
        Vspace(8.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RealWorld.CONTINENTS.forEach { c -> SelectChip(c, c == continent) { onContinent(c) } }
        }
        Vspace(14.dp)
        SectionLabel("Liga")
        Vspace(8.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RealWorld.leaguesIn(continent).forEach { l ->
                SelectChip("${l.country} · ${l.name}", l.key == leagueKey) { onLeague(l.key) }
            }
        }
        val league = leagueKey?.let { RealWorld.league(it) } ?: return@Column
        Vspace(14.dp)
        SectionLabel("Club (${league.clubs.size})")
        Vspace(8.dp)
        league.clubs.sortedByDescending { it.quality }.forEach { rc ->
            val sel = rc.name == pickedClub
            val badge = Club(0, rc.name, rc.short, rc.city, rc.stadium, 3, 0f, 0f, ClubStyle.POSESION, rc.primary, rc.secondary, 0L)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(PxShape)
                    .background(if (sel) C.Surface2 else C.Surface)
                    .border(2.dp, if (sel) C.Lime else C.Line, PxShape)
                    .clickable { onClub(rc.name) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClubBadge(badge, 38.dp)
                Hspace(10.dp)
                Column(Modifier.weight(1f)) {
                    Text(rc.name, style = T.Title.copy(color = if (sel) C.Lime else C.Text), maxLines = 1)
                    Text("${rc.city} · ${rc.stadium}", style = T.Small, maxLines = 1)
                }
                Hspace(8.dp)
                Text("${rc.quality.toInt()}", style = T.Title.copy(color = C.Muted))
            }
        }
        Vspace(4.dp)
        Text("El número es el nivel del club. En los de arriba vas a jugar poco al principio, pero compites con los mejores.", style = T.Small)
    }
}

@Composable
private fun ModeCard(title: String, blurb: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(if (selected) C.Surface2 else C.Surface)
            .border(2.dp, if (selected) C.Lime else C.Line, PxShape)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Text(title, style = T.Title.copy(color = if (selected) C.Lime else C.Text))
        Text(blurb, style = T.Small)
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
                    .clip(PxShape)
                    .background(Color(c))
                    .border(if (i == selected) 3.dp else 1.dp, if (i == selected) C.Lime else C.Line, PxShape)
                    .clickable { onPick(i) },
            )
        }
    }
}
