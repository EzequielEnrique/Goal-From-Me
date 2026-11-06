package com.goalfromme.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Relator
import com.goalfromme.audio.Sfx
import com.goalfromme.i18n.I18n
import com.goalfromme.i18n.Lang
import com.goalfromme.engine.FeedItem
import com.goalfromme.engine.FeedKind
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.MyPlay
import com.goalfromme.model.Club
import com.goalfromme.model.Position
import com.goalfromme.model.overall
import com.goalfromme.scene.SceneSpec
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.sin

private val es = Locale("es")
private fun dec(v: Float, d: Int = 1) = String.format(es, "%.${d}f", v)
private fun signed(v: Float) = (if (v >= 0f) "+" else "") + dec(v, 2)

@Composable
fun PreMatchScreen(vm: GameViewModel) {
    val e = vm.engine ?: return
    val s = e.script
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(20.dp),
    ) {
        SectionLabel("${s.competition.ifEmpty { "Fecha ${s.round}" }} · ${e.home.stadium}")
        Vspace(4.dp)
        Text(up(s.headline), style = T.Display.copy(fontSize = 46.sp, lineHeight = 48.sp, color = C.Lime))
        Vspace(6.dp)
        Text(s.subtitle, style = T.Body)
        Vspace(24.dp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TeamBlock(e.home, Modifier.weight(1f))
            Text("VS", style = T.Display.copy(fontSize = 34.sp, color = C.Muted))
            TeamBlock(e.away, Modifier.weight(1f))
        }
        Vspace(24.dp)
        Panel {
            Column {
                InfoLine("Clima", s.weather.label)
                InfoLine("Horario", s.time.label)
                InfoLine("Cancha", s.pitch.label)
                InfoLine("Árbitro", s.referee)
                InfoLine("Rival", e.opp.style.label)
            }
        }
        Vspace(12.dp)
        Panel {
            Column {
                SectionLabel("Tu situación")
                Vspace(4.dp)
                Text(
                    if (s.starts) "¡Sales de titular!" else "Arrancas en el banco.",
                    style = T.Headline.copy(color = if (s.starts) C.Lime else C.Amber),
                )
                Text(
                    when {
                        s.starts -> "El DT te puso en el once. Ahora mira cómo juega tu ${e.career.player.position.label.lowercase()}."
                        s.enterMinute != null -> "Tal vez te toquen minutos en el segundo tiempo."
                        else -> "Hoy lo ves desde afuera, salvo que algo cambie."
                    },
                    style = T.Small,
                )
                s.objectiveRating?.let {
                    Vspace(6.dp)
                    Text("Objetivo de hoy: nota ${dec(it)} o más.", style = T.Body.copy(color = C.Sky))
                }
            }
        }
        Box(Modifier.weight(1f))
        PrimaryButton("Empezar el partido", onClick = vm::kickOff)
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

/** Lo último del relato que el relator ya leyó. */
private class FeedNarration {
    var last: FeedItem? = null
}

private data class LiveState(val clock: String, val home: Int, val away: Int, val onPitch: Boolean, val rating: Float)

@Composable
fun MatchScreen(vm: GameViewModel) {
    val e = vm.engine ?: return
    BackHandler { /* En pleno partido no se abandona. */ }
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    var version by remember { mutableIntStateOf(0) }
    var speed by remember { mutableIntStateOf(1) }
    var occasion by remember { mutableStateOf<SceneSpec?>(null) }
    var flashing by remember { mutableStateOf<SceneSpec?>(null) }
    var halftime by remember { mutableStateOf<String?>(null) }
    var ended by remember { mutableStateOf(e.ended) }
    val board = remember(e) { BoardSim(e) }
    // Relato: lo último que ya se dijo, y un gol del motor que espera a verse en el tablero para gritarse.
    val narr = remember(e) { FeedNarration() }
    var pendingGoal by remember(e) { mutableStateOf<FeedItem?>(null) }

    // Los sonidos del tablero: el pase suena bajito (y solo a velocidad normal); el resto, siempre.
    SideEffect {
        board.onSound = { s ->
            if (s != Sfx.PASS) GameAudio.play(s) else if (speed == 1) GameAudio.play(Sfx.PASS, .6f)
        }
        board.onGoalCelebration = { team ->
            Relator.goal(mine = team == 0)
            pendingGoal?.let { Relator.say(it.text, flush = false) }
            pendingGoal = null
        }
    }

    // Pitazo inicial.
    LaunchedEffect(e) { GameAudio.play(Sfx.WHISTLE_SHORT) }

    // El relator cuenta lo que va apareciendo en el relato (de más viejo a más nuevo).
    LaunchedEffect(version) {
        val fresh = ArrayList<FeedItem>()
        for (item in e.feed) {
            if (item === narr.last || fresh.size >= 6) break
            fresh += item
        }
        if (fresh.isEmpty()) return@LaunchedEffect
        narr.last = e.feed.first()
        for (item in fresh.asReversed()) {
            when (item.kind) {
                FeedKind.INFO -> Unit
                // Los goles del partido se gritan cuando la pelota entra en el tablero.
                FeedKind.GOAL_MINE, FeedKind.GOAL_OPP -> pendingGoal = item
                FeedKind.WHISTLE, FeedKind.CARD -> Relator.say(item.text, flush = true)
                FeedKind.MY_BIG -> Relator.say(item.text, flush = false, excited = true)
                else -> if (speed == 1) Relator.say(item.text, flush = false)
            }
        }
    }
    // Si el tablero no llegó a festejar ese gol, se dice igual.
    LaunchedEffect(pendingGoal) {
        val g = pendingGoal ?: return@LaunchedEffect
        delay(9000)
        if (pendingGoal === g) {
            Relator.say(g.text, flush = false, excited = true)
            pendingGoal = null
        }
    }

    // Final del partido: el tablero frena, el árbitro pita y se pausa.
    LaunchedEffect(ended) {
        if (!ended) return@LaunchedEffect
        board.fullTime()
        delay(3600)
        val es = I18n.lang == Lang.ES
        Relator.say(
            (if (es) "Final del partido. " else "Full time. ") + "${e.home.name} ${e.homeGoals}, ${e.away.name} ${e.awayGoals}.",
            flush = false,
        )
    }

    LaunchedEffect(e, occasion, flashing, halftime, ended, speed) {
        if (occasion != null || flashing != null || halftime != null || ended) return@LaunchedEffect
        while (true) {
            delay((1050L / speed).coerceAtLeast(120L))
            val t = e.tick()
            version++
            if (t.halftime) {
                GameAudio.play(Sfx.WHISTLE_SHORT)
                halftime = e.halftimeTalk()
                return@LaunchedEffect
            }
            if (t.ended) {
                ended = true
                return@LaunchedEffect
            }
            if (t.occasion != null) {
                flashing = t.occasion
                board.stage(t.occasion)
                return@LaunchedEffect
            }
        }
    }

    LaunchedEffect(flashing) {
        val pending = flashing ?: return@LaunchedEffect
        GameAudio.play(Sfx.CHANCE)
        Relator.chance()
        // El tablero pone a todos donde la jugada empieza; recién ahí se corta a la cinemática.
        var waited = 0
        while (!board.ready && waited < 7000) {
            delay(100)
            waited += 100
        }
        delay(450)
        occasion = pending
        flashing = null
    }

    val spec = occasion
    if (spec != null) {
        SceneScreen(spec) { result ->
            e.applyScene(result)
            // Lo que esa jugada dejó en el relato ya lo contó la cinemática.
            narr.last = e.feed.firstOrNull()
            board.afterScene(result.outcome, spec.type.defensive)
            version++
            occasion = null
        }
        return
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // MatchEngine no es observable: cada minuto se toma una foto de lo que muestra la pantalla.
            val live = remember(version) { LiveState(e.clock, e.homeGoals, e.awayGoals, e.onPitch, e.rating) }
            ScoreBar(e, live)
            LiveBoard(board, speed, Modifier.fillMaxWidth().height(230.dp).padding(horizontal = 12.dp))
            RatingStrip(e.career.player.callName, live, speed) { speed = it }
            HorizontalLine()
            val feed = remember(version) { e.feed.toList() }
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp)) {
                items(feed) { item -> FeedRow(item) }
            }
            if (ended) {
                Box(Modifier.padding(14.dp)) {
                    PrimaryButton("Ver cómo jugaste", onClick = vm::endMatch)
                }
            }
        }

        halftime?.let { talk ->
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xF007130E))
                    .safeDrawingPadding()
                    .padding(24.dp),
            ) {
                Column(Modifier.align(Alignment.Center)) {
                    SectionLabel("Vestuario")
                    Text("ENTRETIEMPO", style = T.Display.copy(fontSize = 53.sp, color = C.Lime))
                    Vspace(4.dp)
                    Text("${e.home.short} ${e.homeGoals} - ${e.awayGoals} ${e.away.short}", style = T.Headline)
                    Vspace(16.dp)
                    Text(talk, style = T.Body)
                    Vspace(24.dp)
                    PrimaryButton("Segundo tiempo") { halftime = null }
                }
            }
        }
    }
}

@Composable
private fun HorizontalLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))
}

@Composable
private fun ScoreBar(e: MatchEngine, live: LiveState) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ClubBadge(e.home, 38.dp)
        Hspace(8.dp)
        Text(e.home.short, style = T.Title, modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${live.home} - ${live.away}", style = T.Display.copy(fontSize = 46.sp, lineHeight = 48.sp))
            Text(live.clock, style = T.Title.copy(color = C.Lime))
        }
        Text(e.away.short, style = T.Title, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Hspace(8.dp)
        ClubBadge(e.away, 38.dp)
    }
}

@Composable
private fun RatingStrip(name: String, live: LiveState, speed: Int, onSpeed: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                if (live.onPitch) "$name en cancha" else "$name afuera",
                style = T.Body.copy(color = if (live.onPitch) C.Lime else C.Muted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text("Nota ${dec(live.rating.coerceIn(3f, 10f))}", style = T.Small)
        }
        Box(
            Modifier
                .padding(start = 6.dp)
                .clip(PxShape)
                .background(if (GameAudio.narratorOn) C.Lime else C.Surface2)
                .tapClickable { GameAudio.changeNarrator(!GameAudio.narratorOn) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text("VOZ", style = T.Body.copy(color = if (GameAudio.narratorOn) C.Bg else C.Muted))
        }
        listOf(1, 2, 4).forEach { s ->
            Box(
                Modifier
                    .padding(start = 6.dp)
                    .clip(PxShape)
                    .background(if (speed == s) C.Lime else C.Surface2)
                    .tapClickable { onSpeed(s) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("x$s", style = T.Body.copy(color = if (speed == s) C.Bg else C.Text))
            }
        }
    }
}

/** El relato va todo en el mismo color: sólo lo que hace tu personaje se resalta (fondo y barra lateral). */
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
            Box(Modifier.width(4.dp).height(24.dp).background(C.Lime))
            Hspace(8.dp)
        }
        Text(item.label, style = T.Body.copy(color = C.Faint), modifier = Modifier.width(52.dp))
        Text(
            item.text,
            style = (if (hi) T.Title else T.Body).copy(color = C.Text),
            modifier = Modifier.weight(1f),
        )
        item.delta?.let {
            Hspace(8.dp)
            Text(signed(it), style = T.Small.copy(color = if (it >= 0f) C.Lime else C.Red))
        }
    }
}

// ---------------------------------------------------------------- después del partido

@Composable
fun PostMatchScreen(vm: GameViewModel) {
    val r = vm.report ?: return
    val c = vm.career ?: return
    val e = vm.engine ?: return
    val scoreHome = if (r.script.meIsHome) r.myGoals else r.oppGoals
    val scoreAway = if (r.script.meIsHome) r.oppGoals else r.myGoals
    val won = r.myGoals > r.oppGoals
    val lost = r.myGoals < r.oppGoals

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
            Text(
                "$scoreHome - $scoreAway",
                style = T.Display.copy(fontSize = 60.sp, lineHeight = 62.sp),
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            ClubBadge(e.away, 46.dp)
        }
        Vspace(10.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(82.dp)
                    .clip(PxShape)
                    .background(
                        when {
                            r.minutes == 0 -> C.Surface2
                            r.rating >= 7.5f -> C.Lime
                            r.rating >= 6.2f -> C.Surface2
                            else -> C.Amber
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (r.minutes > 0) dec(r.rating) else "–",
                    style = T.Display.copy(fontSize = 41.sp, color = if (r.minutes > 0 && (r.rating >= 7.5f || r.rating < 6.2f)) C.Bg else C.Text),
                )
            }
            Hspace(14.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    if (r.motm) "¡Figura del partido!" else if (r.minutes == 0) "No jugaste" else "${r.minutes} minutos en cancha",
                    style = T.Title.copy(color = if (r.motm) C.Lime else C.Text),
                )
                Text(r.verdict, style = T.Body.copy(color = C.Muted))
                r.objectiveMet?.let {
                    Text(
                        if (it) "Objetivo cumplido" else "Objetivo no cumplido",
                        style = T.Small.copy(color = if (it) C.Lime else C.Amber),
                    )
                }
            }
        }
        Vspace(14.dp)
        if (r.minutes > 0) {
            val l = r.line
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Stat("Goles", "${l.goals}", Modifier.weight(1f))
                Stat("Asist.", "${l.assists}", Modifier.weight(1f))
                Stat("Tiros", "${l.onTarget}/${l.shots}", Modifier.weight(1f))
                Stat("Pases", "${l.passesOk}/${l.passesOk + l.passesBad}", Modifier.weight(1f))
            }
            Vspace(6.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Stat("Regates", "${l.dribblesWon}/${l.dribblesWon + l.dribblesLost}", Modifier.weight(1f))
                Stat("Quites", "${l.tacklesWon}/${l.tacklesWon + l.tacklesLost}", Modifier.weight(1f))
                Stat("Duelos", "${l.duelsWon}/${l.duelsWon + l.duelsLost}", Modifier.weight(1f))
                Stat("Clave", "${l.keyPasses}", Modifier.weight(1f))
            }
            Vspace(18.dp)
            SectionLabel("Tus jugadas, una por una")
            Vspace(6.dp)
            r.plays.forEach { PlayRow(it) }
        }
        if (vm.newSkills.isNotEmpty()) {
            Vspace(14.dp)
            SkillUnlockCard(vm.newSkills, vm::dismissSkills)
        }
        if (r.injuryDays > 0) {
            Vspace(10.dp)
            Text("Te lesionaste: ${r.injuryDays} días afuera.", style = T.Body.copy(color = C.Red))
        }
        if (r.script.cup != null && c.cupNote != null) {
            Vspace(10.dp)
            Panel { Text(c.cupNote.orEmpty(), style = T.Title.copy(color = C.Amber)) }
        }
        Vspace(10.dp)
        Text("Media actual: ${c.player.overall}", style = T.Small)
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

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(PxShape)
            .background(C.Surface)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = T.Title)
        Text(label, style = T.Small.copy(fontSize = 16.sp))
    }
}

@Composable
private fun PlayRow(p: MyPlay) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .then(if (p.big) Modifier.clip(PxShape).background(C.Surface).border(1.dp, C.Line, PxShape).padding(10.dp) else Modifier.padding(horizontal = 10.dp, vertical = 3.dp)),
    ) {
        Text(p.label, style = T.Body.copy(color = C.Faint), modifier = Modifier.width(48.dp))
        Column(Modifier.weight(1f)) {
            Text(p.text, style = if (p.big) T.Title else T.Body)
            p.why?.let { Text(it, style = T.Small) }
        }
        Hspace(8.dp)
        Text(signed(p.delta), style = T.Small.copy(color = if (p.delta >= 0f) C.Lime else C.Red))
    }
}
