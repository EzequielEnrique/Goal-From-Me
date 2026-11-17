package com.goalfromme.ui.dt

import com.goalfromme.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import com.goalfromme.engine.DtDecision
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtMatchEngine
import com.goalfromme.engine.FeedItem
import com.goalfromme.engine.FeedKind
import com.goalfromme.engine.LivePlayer
import com.goalfromme.engine.TalkKind
import com.goalfromme.model.Club
import com.goalfromme.model.DtPlayer
import com.goalfromme.model.Formation
import com.goalfromme.model.Mentality
import com.goalfromme.model.Pressing
import com.goalfromme.model.Tactics
import com.goalfromme.ui.match.BoardSim
import com.goalfromme.ui.match.LiveBoard
import kotlinx.coroutines.delay
import java.util.Locale

private val es = Locale("es")
private fun dec(v: Float, d: Int = 1) = String.format(es, "%.${d}f", v)

// ---------------------------------------------------------------- previa

@Composable
fun DtPreMatchScreen(vm: GameViewModel) {
    val e = vm.dtEngine ?: return
    val c = vm.career ?: return
    val s = e.script
    BackHandler(onBack = vm::dtBackToHub)
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp)) {
            SectionLabel("${s.competition.ifEmpty { "Fecha ${s.round}" }} · ${e.home.stadium}")
            Vspace(4.dp)
            Text(up(s.headline), style = T.Display.copy(fontSize = 46.sp, lineHeight = 48.sp, color = C.Lime))
            Vspace(6.dp)
            Text(s.subtitle, style = T.Body)
            Vspace(20.dp)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TeamBlock(e.home, Modifier.weight(1f))
                Text("VS", style = T.Display.copy(fontSize = 34.sp, color = C.Muted))
                TeamBlock(e.away, Modifier.weight(1f))
            }
            Vspace(20.dp)
            Panel {
                Column {
                    InfoLine("Clima", s.weather.label)
                    InfoLine("Horario", s.time.label)
                    InfoLine("Cancha", s.pitch.label)
                    InfoLine("Árbitro", s.referee)
                    InfoLine("Rival", e.opp.style.label)
                    if (DtEngine.hasStaff(c, "analista")) {
                        Vspace(6.dp)
                        Text("El analista: ${e.opp.name} ataca ${e.opp.attack.toInt()} y defiende ${e.opp.defense.toInt()}. " + when (e.opp.style) {
                            com.goalfromme.model.ClubStyle.PRESION -> "Presionan arriba: una presión baja y pelotazos los descolocan."
                            com.goalfromme.model.ClubStyle.CONTRA -> "Viven del contragolpe: cuidado con irse todos arriba."
                            com.goalfromme.model.ClubStyle.POSESION -> "Les gusta la pelota: presión alta para incomodarlos."
                            com.goalfromme.model.ClubStyle.FISICO -> "Juegan fuerte: con un árbitro estricto se quedan con diez."
                            com.goalfromme.model.ClubStyle.BLOQUE_BAJO -> "Se encierran: hay que mover la pelota rápido y tirar de afuera."
                        }, style = T.Small.copy(color = C.Sky))
                    }
                }
            }
            Vspace(12.dp)
            Panel {
                Column {
                    SectionLabel("Tu once")
                    Vspace(4.dp)
                    val st = e.startStrength
                    Text("${e.tactics.formation.label} · ${e.tactics.mentality.label.lowercase()} · presión ${e.tactics.pressing.label.lowercase()}", style = T.Headline.copy(color = C.Lime))
                    Text("Ataque ${st.att.toInt()} · defensa ${st.def.toInt()} · probabilidad de ganar ${(DtMatchEngine.winChance(st.quality, (e.opp.attack + e.opp.defense) / 2f, s.meIsHome) * 100).toInt()}%", style = T.Small)
                    Vspace(6.dp)
                    PlayerLegend()
                    Vspace(4.dp)
                    e.lineup.groupBy { it.line }.toSortedMap().forEach { (line, group) ->
                      LineHeader(line, first = line == e.lineup.minOf { it.line })
                      group.sortedByDescending { it.base.skill }.forEach { p ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShirtNumber(p.base.number, 22.dp)
                            Hspace(6.dp)
                            Text(p.name, style = T.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(DtPlayer.LINE_SHORT[p.line], style = T.Small, modifier = Modifier.width(40.dp))
                            Text("${p.base.skill.toInt()}", style = T.Title.copy(fontSize = 16.sp, color = C.Lime), textAlign = TextAlign.End, modifier = Modifier.width(30.dp))
                            Hspace(8.dp)
                            EnergyBar(p.energy, Modifier.width(36.dp))
                        }
                      }
                    }
                    Vspace(6.dp)
                    Text("Puntos esperados: ${dec(e.expectedPoints)}", style = T.Small)
                    c.dt?.let { dt ->
                        Vspace(8.dp)
                        TeamMoraleMeter(dt, Modifier.fillMaxWidth())
                    }
                }
            }
            Vspace(10.dp)
            SecondaryButton("Retocar el once", Modifier.fillMaxWidth(), onClick = vm::dtBackToHub)
        }
        Box(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            PrimaryButton("Empezar el partido", onClick = vm::kickOff)
        }
    }
}

@Composable
private fun TeamBlock(club: Club, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ClubBadge(club, 72.dp)
        Vspace(6.dp)
        Text(club.name, style = T.Body, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
private fun InfoLine(a: String, b: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(a, style = T.Body.copy(color = C.Muted))
        Text(b, style = T.Body)
    }
}

// ---------------------------------------------------------------- partido en vivo

private enum class Sheet { TACTICS, SUBS }

private data class DtLive(val clock: String, val home: Int, val away: Int, val momentum: Float, val subsLeft: Int, val tactics: Tactics)

@Composable
fun DtMatchScreen(vm: GameViewModel) {
    val e = vm.dtEngine ?: return
    BackHandler { /* En pleno partido no se abandona. */ }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    var version by remember { mutableIntStateOf(0) }
    var speed by remember { mutableIntStateOf(1) }
    // Al retomar un partido guardado se vuelve a lo que estaba en pantalla: la charla del entretiempo o una decisión.
    var halftime by remember { mutableStateOf(e.awaitingTalk) }
    var talkResult by remember { mutableStateOf<String?>(null) }
    var decision by remember { mutableStateOf(e.decision) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var ended by remember { mutableStateOf(e.ended) }
    val board = remember(e) { BoardSim(e) }
    // Cada gol de tu equipo puede dejar un premio sorpresa: aparece cuando la pelota entra en el tablero.
    var goalsPaid by remember(e) { mutableIntStateOf(e.myGoals) }
    var liveDrop by remember { mutableStateOf<com.goalfromme.engine.BonusDrop?>(null) }

    SideEffect {
        board.onSound = { s ->
            if (s != Sfx.PASS) GameAudio.play(s) else if (speed == 1) GameAudio.play(Sfx.PASS, .6f)
            if (s == Sfx.GOAL && e.myGoals > goalsPaid) {
                val k = goalsPaid
                goalsPaid = e.myGoals
                com.goalfromme.engine.Bonus.dtGoal(e.career, k)?.let { liveDrop = it }
            }
        }
    }
    LaunchedEffect(e) { GameAudio.play(Sfx.WHISTLE_SHORT) }
    LaunchedEffect(ended) { if (ended) board.fullTime() }

    // El partido se detiene mientras decides algo (táctica, cambios, charla, un momento clave).
    // Y también con el juego en segundo plano (o la pantalla apagada).
    val paused = halftime || decision != null || sheet != null || ended || !com.goalfromme.ui.match.isOnScreen()
    LaunchedEffect(e, paused, speed) {
        if (paused) return@LaunchedEffect
        while (true) {
            delay((1050L / speed).coerceAtLeast(120L))
            val t = e.tick()
            version++
            if (t.halftime) {
                GameAudio.play(Sfx.WHISTLE_SHORT)
                halftime = true
                return@LaunchedEffect
            }
            if (t.ended) {
                ended = true
                return@LaunchedEffect
            }
            if (t.decision != null) {
                GameAudio.play(Sfx.CHANCE)
                decision = t.decision
                return@LaunchedEffect
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            val live = remember(version) { DtLive(e.clock, e.homeGoals, e.awayGoals, e.momentum, e.subsLeft, e.tactics) }
            ScoreBar(e.home, e.away, live)
            Box {
                LiveBoard(board, speed, Modifier.fillMaxWidth().height(210.dp).padding(horizontal = 12.dp))
                // El chip aparece después del grito de gol (que ya sonó): no lo tapa.
                liveDrop?.let { d ->
                    Box(Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) {
                        LaunchedEffect(d) { delay(2800); liveDrop = null }
                        com.goalfromme.ui.BonusChip(d, delayMs = 700L)
                    }
                }
            }
            BenchStrip(live, speed, onSpeed = { speed = it }, onTactics = { sheet = Sheet.TACTICS }, onSubs = { sheet = Sheet.SUBS })
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))
            val feed = remember(version) { e.feed.toList() }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp)) {
                items(feed) { item -> FeedRow(item) }
            }
            if (ended) {
                Box(Modifier.padding(14.dp)) {
                    PrimaryButton("Ver el resumen", onClick = vm::endMatch)
                }
            }
        }

        decision?.let { d ->
            Overlay {
                SectionLabel("Decisión del banco · ${e.clock}")
                Text(up(d.title), style = T.Display.copy(fontSize = 40.sp, lineHeight = 42.sp, color = C.Lime))
                Vspace(6.dp)
                Text(d.text, style = T.Body)
                Vspace(16.dp)
                d.options.forEachIndexed { i, o ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .clip(PxShape)
                            .background(C.Surface)
                            .border(2.dp, if (i == 0) C.Lime else C.Line, PxShape)
                            .tapClickable { e.decide(i); decision = null; version++ }
                            .padding(12.dp),
                    ) {
                        Text(o.label, style = T.Title.copy(color = C.Text))
                        Text(o.blurb, style = T.Small)
                    }
                }
            }
        }

        if (halftime) {
            Overlay {
                SectionLabel("Vestuario")
                Text("ENTRETIEMPO", style = T.Display.copy(fontSize = 53.sp, color = C.Lime))
                Vspace(4.dp)
                Text("${e.home.short} ${e.homeGoals} - ${e.awayGoals} ${e.away.short}", style = T.Headline)
                Vspace(12.dp)
                val r = talkResult
                if (r == null) {
                    Text("¿Qué les dices?", style = T.Body)
                    Vspace(10.dp)
                    TalkKind.entries.forEach { k ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clip(PxShape)
                                .background(C.Surface)
                                .border(2.dp, C.Line, PxShape)
                                .tapClickable { talkResult = e.halftimeTalk(k); version++ }
                                .padding(12.dp),
                        ) {
                            Text(k.label, style = T.Title)
                            Text(k.blurb, style = T.Small)
                        }
                    }
                } else {
                    Text(r, style = T.Body)
                    Vspace(20.dp)
                    PrimaryButton("Segundo tiempo") { halftime = false; talkResult = null }
                }
            }
        }

        when (sheet) {
            Sheet.TACTICS -> TacticsSheet(e, onApply = { t, order -> e.setTactics(t, order); sheet = null; version++ }, onClose = { sheet = null })
            Sheet.SUBS -> SubsSheet(e, onDone = { sheet = null; version++ }, onClose = { sheet = null })
            null -> {}
        }
    }
}

@Composable
private fun Overlay(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xF007130E))
            .safeDrawingPadding()
            .padding(24.dp),
    ) {
        Column(Modifier.align(Alignment.Center).verticalScroll(rememberScrollState())) { content() }
    }
}

@Composable
private fun ScoreBar(home: Club, away: Club, live: DtLive) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ClubBadge(home, 38.dp)
        Hspace(8.dp)
        Text(home.short, style = T.Title, modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${live.home} - ${live.away}", style = T.Display.copy(fontSize = 46.sp, lineHeight = 48.sp))
            Text(live.clock, style = T.Title.copy(color = C.Lime))
        }
        Text(away.short, style = T.Title, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Hspace(8.dp)
        ClubBadge(away, 38.dp)
    }
}

/** La franja del banco: quién domina, la táctica de hoy, y los botones para tocarla. */
@Composable
private fun BenchStrip(live: DtLive, speed: Int, onSpeed: (Int) -> Unit, onTactics: () -> Unit, onSubs: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Dominio", style = T.Label, modifier = Modifier.width(64.dp))
            Canvas(Modifier.weight(1f).height(10.dp)) {
                drawRect(C.Surface2, Offset.Zero, size)
                val mid = size.width / 2f
                val w = size.width / 2f * live.momentum
                if (w >= 0f) drawRect(C.Lime, Offset(mid, 0f), Size(w, size.height)) else drawRect(C.Red, Offset(mid + w, 0f), Size(-w, size.height))
                drawRect(C.Text, Offset(mid - 1f, 0f), Size(2f, size.height))
            }
            Hspace(10.dp)
            listOf(1, 2, 4).forEach { s ->
                Box(
                    Modifier
                        .padding(start = 4.dp)
                        .clip(PxShape)
                        .background(if (speed == s) C.Lime else C.Surface2)
                        .tapClickable { onSpeed(s) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("x$s", style = T.Small.copy(color = if (speed == s) C.Bg else C.Text))
                }
            }
        }
        Vspace(6.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${live.tactics.label} · ${live.tactics.mentality.label} · ${live.tactics.pressing.label}",
                style = T.Small, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
            )
            SecondaryButton("Táctica y once", onClick = onTactics)
            Hspace(6.dp)
            SecondaryButton("Cambios (${live.subsLeft})", enabled = live.subsLeft > 0, onClick = onSubs)
        }
    }
}

@Composable
private fun FeedRow(item: FeedItem) {
    val hi = item.highlight
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .then(if (hi) Modifier.clip(PxShape).background(C.Surface2) else Modifier)
            .padding(horizontal = if (hi) 8.dp else 0.dp, vertical = if (hi) 6.dp else 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (hi) {
            Box(Modifier.width(4.dp).height(24.dp).background(if (item.kind == FeedKind.GOAL_MINE) C.Lime else C.Amber))
            Hspace(8.dp)
        }
        Text(item.label, style = T.Body.copy(color = C.Faint), modifier = Modifier.width(52.dp))
        Text(item.text, style = (if (hi) T.Title else T.Body).copy(color = C.Text), modifier = Modifier.weight(1f))
    }
}

/**
 * Cambiar la táctica en pleno partido: el mismo editor que en EQUIPO, con la pizarra de los que están en cancha (se
 * pueden mover uno por uno o armar el dibujo desde cero). Nada cambia hasta confirmar.
 */
@Composable
private fun TacticsSheet(e: DtMatchEngine, onApply: (Tactics, List<String>) -> Unit, onClose: () -> Unit) {
    val current = e.tactics
    val currentOrder = remember { e.outfield.map { it.name } }
    var draft by remember { mutableStateOf(current) }
    var order by remember { mutableStateOf(currentOrder) }
    val byName = remember { e.outfield.associateBy { it.name } }
    fun byLine(names: List<String>) = names.sortedBy { byName[it]?.line ?: 2 }
    val changed = draft != current || order != currentOrder
    BottomSheet(onClose) {
        Text("TÁCTICA", style = T.Display.copy(fontSize = 34.sp, color = C.Lime))
        Vspace(10.dp)
        TacticsEditor(
            draft, e::previewStrength,
            board = {
                TacticsBoard(
                    draft, e.keeper?.base, order.mapNotNull { byName[it]?.base },
                    onLayout = { layout ->
                        val sorted = com.goalfromme.engine.DtEngine.sortLayout(layout)
                        draft = draft.copy(spots = sorted.map { it.second })
                        order = sorted.map { it.first }
                    },
                    onReset = { draft = draft.copy(spots = emptyList()); order = byLine(order) },
                )
            },
        ) { t ->
            // Otra formación de las de siempre: cada uno vuelve a su puesto natural.
            if (!t.custom && (t.formation != draft.formation || draft.custom)) order = byLine(order)
            draft = t
        }
        Vspace(14.dp)
        if (changed) {
            val a = e.previewStrength(current)
            val b = e.previewStrength(draft)
            Text("Ahora: ataque ${a.att.toInt()} · defensa ${a.def.toInt()}  →  con el cambio: ataque ${b.att.toInt()} · defensa ${b.def.toInt()}", style = T.Small.copy(color = C.Amber))
            Vspace(8.dp)
        }
        PrimaryButton(if (!changed) "Sin cambios" else "Aplicar", enabled = changed) { onApply(draft, order) }
        Vspace(8.dp)
        SecondaryButton("Cerrar", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

/** La hoja que sube desde abajo (táctica y cambios). Tocar afuera la cierra. */
@Composable
private fun BottomSheet(onClose: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xB007130E)).tapClickable(onClick = onClose)) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(PxShape)
                .background(C.Surface)
                .border(3.dp, C.Line, PxShape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .safeDrawingPadding()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
        ) { content() }
    }
}

/**
 * Los cambios: se pueden armar varios a la vez (toca quién sale y después quién entra, las veces que quieras) y se
 * hacen todos juntos al confirmar, en la misma parada.
 */
@Composable
private fun SubsSheet(e: DtMatchEngine, onDone: () -> Unit, onClose: () -> Unit) {
    var out by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    val leaving = pending.map { it.first }.toSet()
    val entering = pending.map { it.second }.toSet()
    val canAdd = pending.size < e.subsLeft
    val byName = e.all.associateBy { it.name }
    BottomSheet(onClose) {
        Text("CAMBIOS", style = T.Display.copy(fontSize = 34.sp, color = C.Lime))
        Text(
            "Quedan ${e.subsLeft - pending.size} de ${e.subsLeft}" + if (canAdd || out != null) "" else " · sin más cambios",
            style = T.Small.copy(color = C.Muted),
        )
        if (pending.isNotEmpty()) {
            Vspace(10.dp)
            SectionLabel("Cambios armados (${pending.size})")
            Vspace(6.dp)
            pending.forEach { (o, i) ->
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(PxShape).background(C.Bg).border(1.dp, C.Lime, PxShape).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("▲ ${byName[i]?.short ?: i}", style = T.Body.copy(color = C.Lime), maxLines = 1, modifier = Modifier.weight(1f))
                    Text("▼ ${byName[o]?.short ?: o}", style = T.Body.copy(color = C.Red), maxLines = 1, modifier = Modifier.weight(1f))
                    Text("Quitar", style = T.Small.copy(color = C.Muted), modifier = Modifier.tapClickable { pending = pending - (o to i) })
                }
            }
            Vspace(4.dp)
            PrimaryButton(if (pending.size == 1) "Hacer el cambio" else "Hacer los ${pending.size} cambios") {
                e.substituteAll(pending)
                onDone()
            }
        }
        Vspace(12.dp)
        // Cada paso tiene su color: rojo para elegir quién sale, verde para quién entra.
        val leavingNow = out?.let { byName[it] }
        val stepColor = if (leavingNow == null) C.Red else C.Lime
        Column(
            Modifier.fillMaxWidth().clip(PxShape).background(C.Bg).border(2.dp, stepColor, PxShape).padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(if (leavingNow == null) "PASO 1 DE 2" else "PASO 2 DE 2", style = T.Label.copy(color = stepColor))
            Vspace(4.dp)
            Text(
                if (leavingNow == null) "▼ ¿Quién sale?" else "▲ ¿Quién entra?",
                style = T.Display.copy(fontSize = 28.sp, lineHeight = 30.sp, color = stepColor),
            )
            Vspace(2.dp)
            Text(
                if (leavingNow == null) "Toca al jugador en cancha que quieres sacar." else "Toca al suplente que reemplaza a ${leavingNow.short}.",
                style = T.Small,
            )
            if (leavingNow != null) {
                Vspace(8.dp)
                Row(
                    Modifier.fillMaxWidth().clip(PxShape).background(C.Surface2).padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("▼ SALE", style = T.Label.copy(color = C.Red))
                    Hspace(8.dp)
                    ShirtNumber(leavingNow.base.number, 22.dp)
                    Hspace(6.dp)
                    Text(leavingNow.name, style = T.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(DtPlayer.LINE_SHORT[leavingNow.line], style = T.Small.copy(color = C.Muted))
                }
            }
        }
        Vspace(10.dp)
        PlayerLegend()
        Vspace(10.dp)
        SectionLabel(if (leavingNow == null) "En cancha" else "Banco")
        Vspace(6.dp)
        val list = if (leavingNow == null) e.lineup.filter { it.name !in leaving }
        else e.bench.filter { it.name !in entering }
        val enabled = leavingNow != null || canAdd
        // Agrupados por puesto, con aire entre grupo y grupo; al elegir quién entra, primero los de su mismo puesto.
        val lines = (0..3).sortedBy { if (leavingNow != null && it == leavingNow.line) -1 else it }
        var firstGroup = true
        lines.forEach { line ->
            val group = list.filter { it.line == line }.sortedByDescending { it.effective() }
            if (group.isEmpty()) return@forEach
            LineHeader(line, note = if (leavingNow != null && line == leavingNow.line) "misma posición" else null, first = firstGroup)
            firstGroup = false
            group.forEach { p ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(PxShape)
                        .background(C.Surface2)
                        .border(1.dp, if (enabled) stepColor.copy(alpha = .55f) else C.Line, PxShape)
                        .tapClickable(enabled = enabled) {
                            val o = out
                            if (o == null) out = p.name
                            else { pending = pending + (o to p.name); out = null }
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShirtNumber(p.base.number, 28.dp, color = if (enabled) C.Text else C.Faint)
                    Hspace(8.dp)
                    MediaBox(p.base.skill, 36.dp, dim = !enabled)
                    Hspace(10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = T.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(DtPlayer.LINE_LABELS[p.line] + (if (p.yellow) " · amarilla" else "") + (if (p.goals > 0) " · ${p.goals} gol" else ""), style = T.Small.copy(fontSize = 15.sp))
                    }
                    EnergyBlock(p.energy)
                }
            }
            Vspace(6.dp)
        }
        Vspace(8.dp)
        if (out != null) { SecondaryButton("Volver: elegir otro que salga", Modifier.fillMaxWidth()) { out = null }; Vspace(8.dp) }
        SecondaryButton("Cerrar sin cambios", Modifier.fillMaxWidth(), onClick = onClose)
    }
}

// ---------------------------------------------------------------- después del partido

@Composable
fun DtPostMatchScreen(vm: GameViewModel) {
    // El partido ya está anotado: "Atrás" es lo mismo que "Seguir con mi historia".
    BackHandler(onBack = vm::leavePostMatch)
    val r = vm.dtReport ?: return
    val c = vm.career ?: return
    val e = vm.dtEngine ?: return
    val scoreHome = if (r.script.meIsHome) r.myGoals else r.oppGoals
    val scoreAway = if (r.script.meIsHome) r.oppGoals else r.myGoals
    val won = r.myGoals > r.oppGoals
    val lost = r.myGoals < r.oppGoals
    val points = if (won) 3f else if (lost) 0f else 1f
    val drops = remember(r) { com.goalfromme.engine.Bonus.dtMatch(e.career, r.myGoals, r.oppGoals, r.forfeited) }
    LaunchedEffect(r) { if (won) GameAudio.play(Sfx.CHEER) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            SectionLabel(if (won) "Victoria" else if (lost) "Derrota" else "Empate")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                ClubBadge(e.home, 46.dp)
                Text("$scoreHome - $scoreAway", style = T.Display.copy(fontSize = 60.sp, lineHeight = 62.sp), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                ClubBadge(e.away, 46.dp)
            }
            Vspace(10.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(82.dp)
                        .clip(PxShape)
                        .background(when { r.rating >= 7.5f -> C.Lime; r.rating >= 6f -> C.Surface2; else -> C.Amber }),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(dec(r.rating), style = T.Display.copy(fontSize = 41.sp, color = if (r.rating >= 7.5f || r.rating < 6f) C.Bg else C.Text))
                }
                Hspace(14.dp)
                Column(Modifier.weight(1f)) {
                    Text("Tu nota como DT", style = T.Title)
                    Text(r.verdict, style = T.Body.copy(color = C.Muted))
                    Text(
                        "Se esperaban ${dec(r.expectedPoints)} puntos; sacaste ${points.toInt()}. " + when {
                            points - r.expectedPoints >= .8f -> "La dirigencia aplaude."
                            points - r.expectedPoints <= -.8f -> "La dirigencia frunce el ceño."
                            else -> "Dentro de lo previsto."
                        },
                        style = T.Small.copy(color = if (points >= r.expectedPoints) C.Lime else C.Amber),
                    )
                }
            }
            if (drops.isNotEmpty()) {
                Vspace(14.dp)
                com.goalfromme.ui.BonusList(drops)
            }
            Vspace(14.dp)
            c.dt?.let { dt ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Meter("Confianza", dt.boardTrust, if (dt.boardTrust < 25f) C.Red else C.Lime, Modifier.weight(1f))
                    Meter("Hinchada", dt.fans, C.Sky, Modifier.weight(1f))
                }
                Vspace(8.dp)
                TeamMoraleMeter(dt, Modifier.fillMaxWidth())
            }
            r.motm?.let {
                Vspace(10.dp)
                Text("Figura: $it", style = T.Title.copy(color = C.Lime))
            }
            if (r.decisions.isNotEmpty()) {
                Vspace(14.dp)
                SectionLabel("Tus decisiones")
                Vspace(6.dp)
                r.decisions.forEach { (t, o) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(t, style = T.Body.copy(color = C.Muted), modifier = Modifier.weight(1f))
                        Text(o, style = T.Body.copy(color = C.Lime))
                    }
                }
            }
            if (r.events.isNotEmpty()) {
                Vspace(14.dp)
                SectionLabel("Lo que pasó")
                Vspace(6.dp)
                r.events.forEach { ev ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(ev.label, style = T.Body.copy(color = C.Faint), modifier = Modifier.width(52.dp))
                        Text(ev.text, style = T.Body.copy(color = if (ev.kind == FeedKind.GOAL_MINE) C.Lime else if (ev.kind == FeedKind.GOAL_OPP) C.Red else C.Text), modifier = Modifier.weight(1f))
                    }
                }
            }
            Vspace(14.dp)
            SectionLabel("Tus jugadores")
            Vspace(6.dp)
            val byLine = r.lineup.groupBy { it.line }.toSortedMap()
            byLine.forEach { (line, group) ->
              LineHeader(line, first = line == byLine.firstKey())
              group.sortedWith(compareByDescending<com.goalfromme.engine.LineupLine> { it.started }.thenByDescending { it.minutes }).forEach { l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name, style = T.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildString {
                                append("${DtPlayer.LINE_SHORT[l.line]} · ${l.minutes}'")
                                if (!l.started) append(" · entró")
                                if (l.goals > 0) append(" · ${l.goals} gol${if (l.goals > 1) "es" else ""}")
                                if (l.red) append(" · roja") else if (l.yellow) append(" · amarilla")
                                if (l.injuryDays > 0) append(" · lesionado ${l.injuryDays} d")
                            },
                            style = T.Small.copy(fontSize = 15.sp),
                        )
                    }
                    Text("${l.energy.toInt()}", style = T.Small.copy(color = energyColor(l.energy)), modifier = Modifier.width(36.dp))
                    Text(dec(l.rating), style = T.Title.copy(fontSize = 20.sp, color = if (l.rating >= 7.5f) C.Lime else C.Text), modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
                }
              }
            }
            if (r.script.cup != null && c.cupNote != null) {
                Vspace(10.dp)
                Panel { Text(c.cupNote.orEmpty(), style = T.Title.copy(color = C.Amber)) }
            }
        }
        Column(Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
            if (!vm.pressDone) {
                SecondaryButton("Rueda de prensa (opcional)", Modifier.fillMaxWidth(), onClick = vm::startPress)
                Vspace(8.dp)
            }
            PrimaryButton("Seguir con mi historia", onClick = vm::leavePostMatch)
        }
    }
}
