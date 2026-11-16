package com.goalfromme.ui.hub

import com.goalfromme.ui.*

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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.geometry.Offset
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
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Philosophy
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
import com.goalfromme.world.RealWorld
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
    // Ranura sobre la que se pide confirmación: para borrar o para pisar con una historia nueva.
    var confirm by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    var langOpen by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        TitleBackdrop()
        // Un resplandor lima arriba y un velo más suave abajo: la cancha se ve, pero los textos siguen leyéndose.
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(Color(0x40D9F24A), Color(0x00D9F24A)), center = Offset(540f, 380f), radius = 900f)),
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0x00000000), Color(0x00000000), Color(0x9907130E), Color(0xE607130E)))),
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
                "Dos historias posibles. Del fondo del banco hasta donde te den las piernas.",
                style = T.Body.copy(color = C.Text),
            )
            Vspace(20.dp)
            vm.slots.forEachIndexed { i, career ->
                SlotCard(i, career, onContinue = { vm.continueSlot(i) },
                    onNew = { if (career == null) vm.goCreate(i) else confirm = i to false },
                    onDelete = { confirm = i to true })
                Vspace(10.dp)
            }
        }
        GearButton(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(16.dp)) { langOpen = true }
    }
    if (langOpen) SettingsDialog(vm) { langOpen = false }
    confirm?.let { (slot, delete) ->
        val name = vm.slots.getOrNull(slot)?.player?.fullName.orEmpty()
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = C.Surface,
            shape = PxShape,
            title = { Text(if (delete) "¿Borrar la partida?" else "¿Empezar de cero?", style = T.Headline) },
            text = {
                Text(
                    if (delete) "Se borra la carrera de $name de la ranura ${slot + 1}. No se puede deshacer."
                    else "La ranura ${slot + 1} ya tiene a $name. Si empiezas otra historia ahí, se borra.",
                    style = T.Body,
                )
            },
            confirmButton = {
                TextButton(onClick = { confirm = null; if (delete) vm.deleteSlot(slot) else vm.goCreate(slot) }) {
                    Text(if (delete) "Sí, borrar" else "Sí, empezar otra", style = T.Title.copy(color = C.Red))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("No", style = T.Title.copy(color = C.Text)) }
            },
        )
    }
}

@Composable
private fun SlotCard(index: Int, career: com.goalfromme.model.Career?, onContinue: () -> Unit, onNew: () -> Unit, onDelete: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(Color(0xCC0B1F16))
            .border(2.dp, if (career != null) C.Lime else C.Line, PxShape)
            .padding(12.dp),
    ) {
        SectionLabel("Partida ${index + 1}")
        Vspace(4.dp)
        if (career == null) {
            Text("Vacía", style = T.Body.copy(color = C.Muted))
            Vspace(8.dp)
            PrimaryButton("Empezar mi historia", onClick = onNew)
        } else {
            Text(career.player.fullName, style = T.Title)
            Text(
                if (career.isManager) "DT · ${career.club.name} · temporada ${career.season} · confianza ${career.dt?.boardTrust?.toInt() ?: 0}"
                else "${career.player.age} años · media ${career.player.overall} · ${career.club.name} · temporada ${career.season}",
                style = T.Small,
            )
            Vspace(8.dp)
            PrimaryButton("Continuar", onClick = onContinue)
            Vspace(6.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Otra historia aquí", Modifier.weight(1f), onClick = onNew)
                SecondaryButton("Borrar", onClick = onDelete)
            }
        }
    }
}

@Composable
private fun TitleBackdrop() {
    val env = remember {
        SceneEnv(
            weather = Weather.SOL,
            time = TimeOfDay.TARDE,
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
    var mode by remember { mutableStateOf(CareerMode.JUGADOR) }
    var philosophy by remember { mutableStateOf(Philosophy.EQUILIBRADA) }
    val manager = mode == CareerMode.DT
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    var nick by remember { mutableStateOf("") }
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
    // División del club: 3 es la primera; Argentina también deja elegir las de abajo.
    var division by remember { mutableStateOf(3) }
    val pickedReal = leagueKey?.let { k -> RealWorld.league(k).division(division)?.clubs?.firstOrNull { it.name == pickedClub } }

    val kitA = pickedReal?.let { Color(it.primary) } ?: C.Lime
    val kitB = pickedReal?.let { Color(it.secondary) } ?: C.Bg
    val nameOk = first.isNotBlank() && last.isNotBlank()

    // Al elegir una liga (o una división) la lista de clubes aparece abajo de todo: la pantalla baja sola hasta ella.
    val scroll = rememberScrollState()
    var scrollTop by remember { mutableFloatStateOf(0f) }
    var clubsTop by remember { mutableIntStateOf(-1) }
    var scrollRequest by remember { mutableIntStateOf(0) }
    LaunchedEffect(scrollRequest) {
        if (scrollRequest == 0) return@LaunchedEffect
        // Dos cuadros de espera: la lista nueva tiene que estar medida para saber dónde queda.
        withFrameNanos { }
        withFrameNanos { }
        if (clubsTop >= 0) scroll.animateScrollTo(clubsTop.coerceIn(0, scroll.maxValue))
    }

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
                        1 -> if (manager) "Tu idea de juego" else "¿Cómo juegas?"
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
                outfit = if (manager) look.outfit else -1,
            )
        }
        Vspace(16.dp)
        Column(
            Modifier
                .weight(1f)
                .onGloballyPositioned { scrollTop = it.positionInRoot().y }
                .verticalScroll(scroll),
        ) {
            when (step) {
                0 -> {
                    // Antes que nada: qué historia se juega.
                    SectionLabel("Tu historia")
                    Vspace(8.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RoleCard("Jugador", "Entrenas, juegas tus jugadas con los dedos y te ganas el puesto.", mode == CareerMode.JUGADOR, Modifier.weight(1f)) { mode = CareerMode.JUGADOR }
                        RoleCard("Director técnico", "Armas el once, eliges la táctica, fichas y decides desde el banco.", mode == CareerMode.DT, Modifier.weight(1f)) { mode = CareerMode.DT }
                    }
                    Vspace(14.dp)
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
                        label = { Text("Apellido") }, singleLine = true, colors = inputColors, shape = PxShape,
                        textStyle = T.Body,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!manager) {
                        Vspace(10.dp)
                        OutlinedTextField(
                            value = nick, onValueChange = { nick = it.take(16) },
                            label = { Text("Cómo te dice el relator (opcional)") }, singleLine = true, colors = inputColors, shape = PxShape,
                            textStyle = T.Body,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Si lo dejas vacío dirá tu apellido, y con el tiempo el público te pone un apodo según cómo juegues.",
                            style = T.Small,
                        )
                        Vspace(10.dp)
                        OutlinedTextField(
                            value = number, onValueChange = { v -> number = v.filter { it.isDigit() }.take(2) },
                            label = { Text("Número de camiseta") }, singleLine = true, colors = inputColors, shape = PxShape,
                            textStyle = T.Body,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Vspace(16.dp)
                    SectionLabel("País")
                    Vspace(8.dp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Names.COUNTRIES.forEach { c ->
                            SelectChip(c, c == country) { country = c }
                        }
                    }
                }
                1 -> if (manager) {
                    SectionLabel("Filosofía")
                    Vspace(8.dp)
                    Philosophy.entries.forEach { ph ->
                        val sel = ph == philosophy
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(PxShape)
                                .background(if (sel) C.Surface2 else C.Surface)
                                .border(1.5.dp, if (sel) C.Lime else C.Line, PxShape)
                                .tapClickable { philosophy = ph }
                                .padding(14.dp),
                        ) {
                            Text(ph.label, style = T.Title.copy(color = if (sel) C.Lime else C.Text))
                            Text(ph.blurb, style = T.Small)
                        }
                    }
                    Vspace(6.dp)
                    Text("Empiezas a los 35 años. No hay estadísticas tuyas: lo que cuenta es el plantel, la táctica y lo que decides.", style = T.Small)
                } else {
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
                                .tapClickable { position = p }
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
                    LookEditor(look, manager = manager) { look = it }
                }
                else -> ClubPicker(
                    realMode, continent, leagueKey, pickedClub, division,
                    manager = manager,
                    onMode = { realMode = it; if (!it) { leagueKey = null; pickedClub = null; division = 3 } },
                    onContinent = { continent = it; leagueKey = null; pickedClub = null; division = 3 },
                    onLeague = { leagueKey = it; pickedClub = null; division = 3; scrollRequest++ },
                    onDivision = { division = it; pickedClub = null; scrollRequest++ },
                    onClub = { pickedClub = it },
                    // Dónde empieza la lista de clubes, medido dentro del contenido que se desplaza.
                    onClubsTop = { rootY -> clubsTop = (rootY - scrollTop + scroll.value).toInt() },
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
                            realTier = division,
                            nickname = if (manager) "" else nick.trim(),
                            mode = mode,
                            philosophy = philosophy,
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
    division: Int,
    onMode: (Boolean) -> Unit,
    onContinent: (String) -> Unit,
    onLeague: (String) -> Unit,
    onDivision: (Int) -> Unit,
    onClub: (String) -> Unit,
    /** Avisa (en coordenadas de pantalla) dónde quedó el título de la lista de clubes, para poder desplazarse hasta él. */
    onClubsTop: ((Float) -> Unit)? = null,
    /** La historia del DT: los textos cambian, la elección es la misma. */
    manager: Boolean = false,
) {
    Column {
        ModeCard(
            "Empezar de abajo",
            if (manager) "Un club chico de una liga amateur inventada. Hay que subirlo categoría por categoría."
            else "Un club chico de una liga amateur inventada. Hay que ganarse todo, categoría por categoría.",
            !realMode,
        ) { onMode(false) }
        Vspace(8.dp)
        ModeCard(
            if (manager) "Dirigir un club real" else "Fichar por un club real",
            if (manager) "Elige un continente, una liga y un club real. En Argentina también puedes dirigir en el ascenso. Recibes su plantel real, un presupuesto para fichar y un objetivo."
            else "Elige un continente, una liga y un club real con su camiseta. En Argentina también puedes empezar en el ascenso. Empiezas entre los suplentes.",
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
        if (league.lower.isNotEmpty()) {
            Vspace(14.dp)
            SectionLabel("División")
            Vspace(8.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                league.divisions.forEachIndexed { i, d -> SelectChip(d.name, division == 3 - i) { onDivision(3 - i) } }
            }
        }
        val shown = league.division(division) ?: league
        Vspace(8.dp)
        if (division == 3) {
            Text("Copas: " + com.goalfromme.engine.Competitions.namesFor(league.key).joinToString(", ") + ".", style = T.Small)
        } else {
            Text("Jugando abajo no hay copas, pero se sube y se baja: la pirámide es real.", style = T.Small)
        }
        Vspace(14.dp)
        SectionLabel(
            "Club (${shown.clubs.size})",
            Modifier.onGloballyPositioned { onClubsTop?.invoke(it.positionInRoot().y) },
        )
        Vspace(8.dp)
        shown.clubs.sortedBy { it.name }.forEach { rc ->
            val sel = rc.name == pickedClub
            val badge = Club(0, rc.name, rc.short, rc.city, rc.stadium, division, 0f, 0f, ClubStyle.POSESION, rc.primary, rc.secondary, 0L)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(PxShape)
                    .background(if (sel) C.Surface2 else C.Surface)
                    .border(2.dp, if (sel) C.Lime else C.Line, PxShape)
                    .tapClickable { onClub(rc.name) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClubBadge(badge, 38.dp)
                Hspace(10.dp)
                Column(Modifier.weight(1f)) {
                    Text(rc.name, style = T.Title.copy(color = if (sel) C.Lime else C.Text), maxLines = 1)
                    Text("${rc.city} · ${rc.stadium}", style = T.Small, maxLines = 1)
                }
            }
        }
        Vspace(4.dp)
        Text(
            if (manager) "La dirigencia te pone un objetivo según el tamaño del club y un presupuesto para fichar. Si lo cumples, sigues; si no, pierde la confianza en ti y te puede echar."
            else "Tus estadísticas iniciales se sortean: todas bajas; con suerte alguna destaca, y si no, arrancas parejo.",
            style = T.Small,
        )
    }
}

/** Jugador o DT: dos tarjetas lado a lado. */
@Composable
private fun RoleCard(title: String, blurb: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(PxShape)
            .background(if (selected) C.Surface2 else C.Surface)
            .border(2.dp, if (selected) C.Lime else C.Line, PxShape)
            .tapClickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Text(title, style = T.Title.copy(color = if (selected) C.Lime else C.Text), maxLines = 2)
        Text(blurb, style = T.Small)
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
            .tapClickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Text(title, style = T.Title.copy(color = if (selected) C.Lime else C.Text))
        Text(blurb, style = T.Small)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LookEditor(look: Appearance, primary: Long = 0xFFD9F24A, secondary: Long = 0xFF07130E, manager: Boolean = false, onChange: (Appearance) -> Unit) {
    Column {
        if (manager) {
            SectionLabel("Ropa")
            Vspace(8.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Traje", "Buzo del club", "Campera").forEachIndexed { i, s ->
                    SelectChip(s, look.outfit == i) { onChange(look.copy(outfit = i)) }
                }
            }
            Vspace(16.dp)
        }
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
        SectionLabel("Barba")
        Vspace(8.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Palette.facials.forEachIndexed { i, s -> SelectChip(s, look.facial == i) { onChange(look.copy(facial = i)) } }
        }
        if (manager) return@Column
        Vspace(16.dp)
        SectionLabel("Accesorios")
        Vspace(8.dp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectChip("Vincha", look.headband) { onChange(look.copy(headband = !look.headband)) }
            SelectChip("Muñequera izq.", look.wrist and 1 != 0) { onChange(look.copy(wrist = look.wrist xor 1)) }
            SelectChip("Muñequera der.", look.wrist and 2 != 0) { onChange(look.copy(wrist = look.wrist xor 2)) }
            SelectChip("Mangas largas", look.sleeves) { onChange(look.copy(sleeves = !look.sleeves)) }
            SelectChip("Medias bajas", look.lowSocks) { onChange(look.copy(lowSocks = !look.lowSocks)) }
        }
        Vspace(10.dp)
        Text("Color de vincha y muñequeras", style = T.Small)
        Vspace(6.dp)
        SwatchRow(Palette.accColors, look.accColor) { onChange(look.copy(accColor = it)) }
        Vspace(16.dp)
        SectionLabel("Festejo de gol")
        Vspace(4.dp)
        Text("Es el que verás cuando anotes tú. Toca uno para probarlo.", style = T.Small)
        Vspace(8.dp)
        CelebrationPreview(look, primary, secondary)
        Vspace(10.dp)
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
                    .tapClickable { onPick(i) },
            )
        }
    }
}
