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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
        SectionLabel("Fecha ${s.round} · ${e.home.stadium}")
        Vspace(4.dp)
        Text(s.headline.uppercase(), style = T.Display.copy(fontSize = 38.sp, lineHeight = 40.sp, color = C.Lime))
        Vspace(6.dp)
        Text(s.subtitle, style = T.Body)
        Vspace(24.dp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TeamBlock(e.home, Modifier.weight(1f))
            Text("VS", style = T.Display.copy(fontSize = 28.sp, color = C.Muted))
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

    LaunchedEffect(e, occasion, flashing, halftime, ended, speed) {
        if (occasion != null || flashing != null || halftime != null || ended) return@LaunchedEffect
        while (true) {
            delay((1050L / speed).coerceAtLeast(120L))
            val t = e.tick()
            version++
            if (t.halftime) {
                halftime = e.halftimeTalk()
                return@LaunchedEffect
            }
            if (t.ended) {
                ended = true
                return@LaunchedEffect
            }
            if (t.occasion != null) {
                flashing = t.occasion
                return@LaunchedEffect
            }
        }
    }

    LaunchedEffect(flashing) {
        val pending = flashing ?: return@LaunchedEffect
        delay(1100)
        occasion = pending
        flashing = null
    }

    val spec = occasion
    if (spec != null) {
        SceneScreen(spec) { result ->
            e.applyScene(result)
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
            LivePitch(e, Modifier.fillMaxWidth().height(200.dp).padding(horizontal = 12.dp))
            RatingStrip(e.career.player.lastName, live, speed) { speed = it }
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

        if (flashing != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xE607130E)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("MINUTO ${flashing?.minute}", style = T.Label.copy(fontSize = 16.sp, color = C.Lime))
                    Vspace(8.dp)
                    Text("¡OCASIÓN!", style = T.Display.copy(fontSize = 66.sp, lineHeight = 68.sp, color = C.Text))
                    Text(e.career.player.lastName, style = T.Headline.copy(color = C.Muted))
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
                    Text("ENTRETIEMPO", style = T.Display.copy(fontSize = 44.sp, color = C.Lime))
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
            Text("${live.home} - ${live.away}", style = T.Display.copy(fontSize = 38.sp, lineHeight = 40.sp))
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
        listOf(1, 2, 4).forEach { s ->
            Box(
                Modifier
                    .padding(start = 6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (speed == s) C.Lime else C.Surface2)
                    .clickable { onSpeed(s) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text("x$s", style = T.Body.copy(color = if (speed == s) C.Bg else C.Text))
            }
        }
    }
}

@Composable
private fun FeedRow(item: FeedItem) {
    val color = when (item.kind) {
        FeedKind.GOAL_MINE -> C.Lime
        FeedKind.GOAL_OPP -> C.Red
        FeedKind.MY_GOOD -> C.Text
        FeedKind.MY_BAD -> C.Amber
        FeedKind.MY_BIG -> C.Sky
        FeedKind.CARD -> C.Amber
        FeedKind.SUB -> C.Sky
        FeedKind.WHISTLE -> C.Text
        FeedKind.INFO -> C.Muted
    }
    val isGoal = item.kind == FeedKind.GOAL_MINE || item.kind == FeedKind.GOAL_OPP
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(item.label, style = T.Body.copy(color = C.Faint), modifier = Modifier.width(52.dp))
        Text(
            item.text,
            style = (if (isGoal) T.Title else T.Body).copy(color = color),
            modifier = Modifier.weight(1f),
        )
        item.delta?.let {
            Hspace(8.dp)
            Text(signed(it), style = T.Small.copy(color = if (it >= 0f) C.Lime else C.Red))
        }
    }
}

/** Minipartido visto desde arriba. Es ambientación: lo que decide está en MatchEngine. */
@Composable
private fun LivePitch(e: MatchEngine, modifier: Modifier) {
    var t by remember { mutableFloatStateOf(0f) }
    var bx by remember { mutableFloatStateOf(.5f) }
    var by by remember { mutableFloatStateOf(.5f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceAtMost(.05f)
                last = now
                t += dt
                val targetX = if (e.mySpotlight > .3f && e.onPitch) myBase(e.career.player.position).first else 1f - e.ballY
                val targetY = if (e.mySpotlight > .3f && e.onPitch) myBase(e.career.player.position).second else e.ballX
                bx += (targetX - bx) * dt * 2.6f
                by += (targetY - by) * dt * 2.6f
            }
        }
    }
    val mine = Color(e.my.primary)
    val theirs = Color(e.opp.primary).let { if (kotlin.math.abs(it.red - mine.red) + kotlin.math.abs(it.green - mine.green) + kotlin.math.abs(it.blue - mine.blue) < .4f) Color.White else it }
    Canvas(modifier.clip(RoundedCornerShape(12.dp))) {
        val w = size.width
        val h = size.height
        val stripes = 10
        for (i in 0 until stripes) {
            drawRect(
                if (i % 2 == 0) Color(0xFF1E6B34) else Color(0xFF1A5F2E),
                Offset(w * i / stripes, 0f), Size(w / stripes + 1f, h),
            )
        }
        val line = Color(0xB3FFFFFF)
        val sw = Stroke(2f)
        val m = 6f
        drawRoundRect(line, Offset(m, m), Size(w - m * 2, h - m * 2), CornerRadius(2f), style = sw)
        drawLine(line, Offset(w / 2f, m), Offset(w / 2f, h - m), 2f)
        drawCircle(line, h * .18f, Offset(w / 2f, h / 2f), style = sw)
        val boxW = w * .13f
        val boxH = h * .56f
        drawRect(line, Offset(m, (h - boxH) / 2f), Size(boxW, boxH), style = sw)
        drawRect(line, Offset(w - m - boxW, (h - boxH) / 2f), Size(boxW, boxH), style = sw)

        val pull = (bx - .5f) * .32f
        val dotR = h * .036f
        val layout = FORMATION
        layout.forEachIndexed { i, (fx, fy) ->
            val wob = sin(t * .9f + i * 1.7f) * .012f
            val wobY = sin(t * .7f + i * 2.3f) * .018f
            // Equipo propio: ataca a la derecha.
            val x = (fx + pull * (if (i == 0) .25f else 1f) + wob).coerceIn(.02f, .98f)
            val y = (fy + (by - .5f) * .14f + wobY).coerceIn(.04f, .96f)
            drawCircle(mine, dotR, Offset(x * w, y * h))
            // Rival, espejado.
            val rx = (1f - fx + pull * (if (i == 0) .25f else 1f) - wob).coerceIn(.02f, .98f)
            val ry = (1f - fy + (by - .5f) * .14f - wobY).coerceIn(.04f, .96f)
            drawCircle(theirs, dotR, Offset(rx * w, ry * h))
            drawCircle(Color(0x66000000), dotR, Offset(rx * w, ry * h), style = Stroke(1.2f))
        }
        if (e.onPitch) {
            val (bfx, bfy) = myBase(e.career.player.position)
            val x = (bfx + pull + sin(t * .9f) * .012f).coerceIn(.03f, .97f)
            val y = (bfy + (by - .5f) * .14f + sin(t * .7f) * .018f).coerceIn(.05f, .95f)
            val c = Offset(x * w, y * h)
            val pulse = e.mySpotlight
            drawCircle(C.Lime.copy(alpha = .28f + pulse * .3f), dotR * (2.3f + pulse * 1.7f), c)
            drawCircle(C.Lime, dotR * 1.25f, c)
            drawCircle(C.Bg, dotR * 1.25f, c, style = Stroke(1.6f))
        }
        // Pelota.
        val ball = Offset(bx.coerceIn(.02f, .98f) * w, by.coerceIn(.04f, .96f) * h)
        drawCircle(Color(0x66000000), dotR * .85f, ball + Offset(1.5f, 2f))
        drawCircle(Color.White, dotR * .8f, ball)
    }
}

private fun myBase(p: Position): Pair<Float, Float> = when (p) {
    Position.DELANTERO -> .74f to .5f
    Position.EXTREMO -> .69f to .16f
    Position.MEDIOCAMPISTA -> .5f to .36f
    Position.DEFENSOR -> .2f to .62f
}

private val FORMATION = listOf(
    .04f to .5f,
    .2f to .16f, .19f to .38f, .19f to .62f, .2f to .84f,
    .4f to .24f, .37f to .5f, .4f to .76f,
    .62f to .18f, .66f to .5f, .62f to .82f,
)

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
                style = T.Display.copy(fontSize = 50.sp, lineHeight = 52.sp),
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
                    .clip(CircleShape)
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
                    style = T.Display.copy(fontSize = 34.sp, color = if (r.minutes > 0 && (r.rating >= 7.5f || r.rating < 6.2f)) C.Bg else C.Text),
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
        if (r.injuryDays > 0) {
            Vspace(10.dp)
            Text("Te lesionaste: ${r.injuryDays} días afuera.", style = T.Body.copy(color = C.Red))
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
            .clip(RoundedCornerShape(10.dp))
            .background(C.Surface)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = T.Title)
        Text(label, style = T.Small.copy(fontSize = 13.sp))
    }
}

@Composable
private fun PlayRow(p: MyPlay) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .then(if (p.big) Modifier.clip(RoundedCornerShape(10.dp)).background(C.Surface).border(1.dp, C.Line, RoundedCornerShape(10.dp)).padding(10.dp) else Modifier.padding(horizontal = 10.dp, vertical = 3.dp)),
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
