package com.goalfromme.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.audio.AvSync
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import com.goalfromme.engine.Economy
import com.goalfromme.engine.Headlines
import com.goalfromme.engine.Rewards
import com.goalfromme.engine.Welcome
import com.goalfromme.model.Career
import com.goalfromme.model.NewsLine
import kotlinx.coroutines.delay

private val CoinGold = Color(0xFFFFD84A)
private val Paper = Color(0xFFF3EBD3)
private val PaperInk = Color(0xFF1A1410)

// ---------------------------------------------------------------- la bienvenida

/**
 * Lo primero que se ve al abrir la partida: el premio del día (una racha de siete días, el séptimo es el gordo) y un
 * cuadro con las noticias que salieron desde la última vez, que se pasan con las flechas o deslizando.
 */
@Composable
fun WelcomeOverlay(vm: GameViewModel) {
    val c = vm.career ?: return
    val today = vm.dayStamp
    val claimed = Rewards.claimedToday(c, today)
    val day = Rewards.dayInCycle(c, today)
    val (news, fresh) = remember(c.news, c.board.newsSeen) { Welcome.headlines(c) }
    val fx = rememberFx(withCountdown = false, seed = today.toLong())
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, spring(dampingRatio = .7f, stiffness = Spring.StiffnessMediumLow)) }
    BackHandler(onBack = vm::closeWelcome)

    FxHost(fx, Modifier.fillMaxSize().background(Color(0xF0040F0C)).blockTouches()) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .graphicsLayer {
                    alpha = enter.value.coerceIn(0f, 1f)
                    translationY = (1f - enter.value) * 120f
                },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ClubBadge(c.club, 46.dp)
                Hspace(12.dp)
                Column(Modifier.weight(1f)) {
                    Text("¡HOLA DE NUEVO!", style = T.Display.copy(fontSize = 38.sp, lineHeight = 38.sp, color = C.Lime))
                    Text(c.player.fullName, style = T.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Vspace(14.dp)
            RewardStrip(c, today, day, claimed)
            Vspace(10.dp)
            if (!claimed) {
                val amount = Rewards.dailyAmount(c, day)
                PrimaryButton("Cobrar ${Economy.fmt(amount)}", Modifier.fillMaxWidth()) {
                    vm.claimDaily()
                    GameAudio.play(if (day == Rewards.STREAK_MULT.size) Sfx.JACKPOT else Sfx.COIN)
                    GameAudio.play(if (day == Rewards.STREAK_MULT.size) Sfx.PERFECT else Sfx.COMBO, .6f)
                    fx.confetti(if (day == Rewards.STREAK_MULT.size) 120 else 60)
                    fx.pop("+${Economy.fmt(amount)}", CoinGold, y = .3f, big = true, life = 1.6f)
                }
            } else {
                val next = day % Rewards.STREAK_MULT.size + 1
                Text("Cobrado. Mañana: ${Economy.fmt(Rewards.dailyAmount(c, next))}", style = T.Body.copy(color = C.Lime), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
            Vspace(18.dp)
            SectionLabel(if (fresh) "Mientras no estabas" else "Últimas noticias")
            Vspace(6.dp)
            if (news.isEmpty()) {
                Panel { Text("Todavía no hay noticias.", style = T.Body) }
            } else {
                NewsCarousel(c, news)
            }
            Vspace(18.dp)
            if (claimed) PrimaryButton("¡A jugar!", Modifier.fillMaxWidth(), onClick = vm::closeWelcome)
            else SecondaryButton("Ahora no", Modifier.fillMaxWidth(), onClick = vm::closeWelcome)
            Vspace(8.dp)
        }
    }
}

/** Las siete casillas de la racha: monedas, lo que paga cada día y el séptimo más grande. */
@Composable
private fun RewardStrip(c: Career, today: Int, day: Int, claimed: Boolean) {
    val streak = if (claimed) c.board.streak else Rewards.liveStreak(c, today)
    // Un pulso para la casilla de hoy (la que se cobra). El reloj se lee solo dentro de graphicsLayer: así cada cuadro
    // mueve esa casilla y nada más, sin volver a armar ni a dibujar el resto de la bienvenida (las noticias incluidas).
    // Ya cobrado, no late más.
    val clock = remember { mutableFloatStateOf(0f) }
    if (!claimed) LaunchedEffect(Unit) {
        val t0 = withFrameNanos { it }
        while (true) withFrameNanos { clock.floatValue = (it - t0) / 1_000_000_000f }
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(C.Surface)
            .border(3.dp, C.Amber, PxShape)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel("Premio del día")
                Text(if (streak == 1) "Racha: $streak día" else "Racha: $streak días", style = T.Title.copy(color = C.Amber))
            }
            PixelIcon(NewsSprites.COIN, Modifier.size(34.dp))
        }
        Vspace(10.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
            val last = Rewards.STREAK_MULT.size
            for (i in 1..last) {
                val done = i < day || (i == day && claimed)
                val current = i == day && !claimed
                val big = i == last
                Column(
                    Modifier
                        .weight(if (big) 1.5f else 1f)
                        .graphicsLayer {
                            val s = if (current) pulse(clock.floatValue, 1.4f, .08f) else 1f
                            scaleX = s; scaleY = s
                        }
                        .clip(PxShape)
                        .background(if (current) C.Lime else if (done) C.Surface2 else if (big) Color(0xFF3A2A08) else C.Bg)
                        .border(2.dp, if (current) C.Ink else if (big) CoinGold else C.Line, PxShape)
                        .padding(vertical = if (big) 9.dp else 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("D$i", style = T.Label.copy(fontSize = 8.sp, color = if (current) C.Ink else if (big) CoinGold else C.Muted))
                    Vspace(3.dp)
                    if (done) {
                        Text("✓", style = T.Title.copy(color = C.Lime))
                    } else {
                        if (big) Row { PixelIcon(NewsSprites.COIN, Modifier.size(14.dp)); PixelIcon(NewsSprites.COIN, Modifier.size(14.dp)) }
                        else PixelIcon(NewsSprites.COIN, Modifier.size(14.dp))
                    }
                    Vspace(2.dp)
                    Text(
                        compact(Rewards.dailyAmount(c, i)),
                        style = T.Small.copy(fontSize = 14.sp, lineHeight = 15.sp, color = if (current) C.Ink else if (big) CoinGold else C.Text),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** El cuadro de noticias: una a la vez, con flechas a los costados y también deslizando. */
@Composable
private fun NewsCarousel(c: Career, news: List<NewsLine>) {
    var index by remember(news) { mutableIntStateOf(0) }
    var direction by remember { mutableIntStateOf(1) }
    fun go(d: Int) {
        val n = (index + d).coerceIn(0, news.lastIndex)
        if (n == index) return
        direction = d
        index = n
        GameAudio.play(Sfx.PAPER, .8f, 1.1f)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ArrowButton("‹", enabled = index > 0) { go(-1) }
        Hspace(6.dp)
        Box(
            Modifier
                .weight(1f)
                .pointerInput(news) {
                    var drag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = { if (drag < -60f) go(1) else if (drag > 60f) go(-1) },
                    ) { _, dx -> drag += dx }
                },
        ) {
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    (slideInHorizontally(tween(260)) { w -> w * direction } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(260)) { w -> -w * direction } + fadeOut(tween(160)))
                },
                label = "news",
            ) { i -> news.getOrNull(i)?.let { NewsMini(c, it) } }
        }
        Hspace(6.dp)
        ArrowButton("›", enabled = index < news.lastIndex) { go(1) }
    }
    Vspace(6.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        news.indices.forEach { i ->
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(if (i == index) 10.dp else 7.dp)
                    .clip(PxShape)
                    .background(if (i == index) C.Lime else C.Faint),
            )
        }
    }
}

@Composable
private fun ArrowButton(glyph: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .width(34.dp)
            .height(64.dp)
            .clip(PxShape)
            .background(if (enabled) C.Surface2 else C.Surface)
            .border(2.dp, if (enabled) C.Lime else C.Line, PxShape)
            .tapClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, style = T.Display.copy(fontSize = 34.sp, color = if (enabled) C.Lime else C.Faint))
    }
}

@Composable
private fun NewsMini(c: Career, n: NewsLine) {
    val (a, b) = colorsFor(c, n)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(C.Surface)
            .border(2.dp, C.Line, PxShape),
    ) {
        Box(Modifier.fillMaxWidth()) {
            NewsArt(n.kind, a, b, n.title.hashCode() xor n.day, Modifier.fillMaxWidth())
            Box(Modifier.align(Alignment.TopStart).padding(6.dp).clip(PxShape).background(C.Amber).padding(horizontal = 6.dp, vertical = 3.dp)) {
                Text(kindLabel(n.kind), style = T.Label.copy(fontSize = 7.sp, color = C.Ink))
            }
        }
        Column(Modifier.padding(10.dp)) {
            Text("${n.outlet}  ·  ${newsAgo(c, n.day)}", style = T.Small.copy(fontSize = 14.sp, color = C.Lime), maxLines = 1)
            Text(n.title, style = T.Title.copy(fontSize = 21.sp, lineHeight = 23.sp), maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
            Vspace(2.dp)
            Text(n.text, style = T.Small.copy(fontSize = 16.sp, lineHeight = 18.sp), maxLines = 3, minLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------- el partido a medias

/** Se cerró el juego en pleno partido: se puede seguir donde quedó o darlo por perdido. */
@Composable
fun LiveMatchDialog(vm: GameViewModel) {
    val c = vm.career ?: return
    val m = vm.pendingLive ?: return
    val opp = c.clubs.firstOrNull { it.id == m.oppId } ?: return
    BackHandler { }
    Box(Modifier.fillMaxSize().background(Color(0xF0040F0C)).blockTouches().safeDrawingPadding().padding(20.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .fillMaxWidth()
                .pxShadow()
                .clip(PxShape)
                .background(C.Surface)
                .border(3.dp, C.Lime, PxShape)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SectionLabel("Partido sin terminar")
            Vspace(10.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ClubBadge(c.club, 52.dp)
                Hspace(12.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${m.myGoals} - ${m.oppGoals}", style = T.Display.copy(fontSize = 48.sp, lineHeight = 48.sp))
                    Text(m.clock, style = T.Title.copy(color = C.Lime))
                }
                Hspace(12.dp)
                ClubBadge(opp, 52.dp)
            }
            Vspace(6.dp)
            Text("${c.club.name} - ${opp.name}", style = T.Body, textAlign = TextAlign.Center)
            Vspace(16.dp)
            PrimaryButton("Seguir el partido", Modifier.fillMaxWidth(), onClick = vm::resumeLive)
            Vspace(8.dp)
            SecondaryButton("Darlo por perdido (0-3)", Modifier.fillMaxWidth(), onClick = vm::forfeitLive)
        }
    }
}

// ---------------------------------------------------------------- la tapa del diario

/**
 * Un momento grande (título, ascenso, clasificación, clásico) como la tapa de un diario que entra girando, con su dibujo y,
 * si es para festejar, papelitos.
 */
@Composable
fun HeadlineSplash(vm: GameViewModel) {
    val c = vm.career ?: return
    val h = vm.headlines.firstOrNull() ?: return
    val fx = rememberFx(withCountdown = false, seed = h.title.hashCode().toLong())
    val spin = remember(h) { Animatable(0f) }
    LaunchedEffect(h) {
        GameAudio.play(Sfx.WHOOSH)
        GameAudio.play(Sfx.PAPER)
        delay(AvSync.LEAD_MS)
        spin.animateTo(1f, tween(950, easing = FastOutSlowInEasing))
        GameAudio.play(if (h.party) Sfx.GOAL else Sfx.WHISTLE_SHORT)
        fx.shake(if (h.party) .5f else .8f)
        if (!h.party) return@LaunchedEffect
        while (true) {
            fx.confetti(40)
            delay(700)
        }
    }
    BackHandler(onBack = vm::dismissHeadline)
    val mine = c.clubs.firstOrNull { it.id == h.clubId } ?: c.club
    val rival = c.clubs.firstOrNull { it.id == h.oppId }
    FxHost(fx, Modifier.fillMaxSize().background(Color(0xEE040F0C)).blockTouches()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Vspace(12.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = spin.value
                        rotationZ = (1f - p) * 720f
                        val s = .08f + .92f * p
                        scaleX = s; scaleY = s
                        alpha = (p * 3f).coerceAtMost(1f)
                    }
                    .pxShadow(6.dp)
                    .clip(PxShape)
                    .background(Paper)
                    .border(3.dp, PaperInk, PxShape)
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("EL DIARIO DEL FÚTBOL", style = T.Headline.copy(color = PaperInk), textAlign = TextAlign.Center)
                Box(Modifier.fillMaxWidth().height(2.dp).background(PaperInk))
                Vspace(2.dp)
                Row(Modifier.fillMaxWidth()) {
                    Text(if (h.party) "EDICIÓN ESPECIAL" else "PREVIA", style = T.Label.copy(fontSize = 8.sp, color = Color(0xFFB0281E)), modifier = Modifier.weight(1f))
                    Text("Temporada ${c.season} · semana ${c.week}", style = T.Small.copy(fontSize = 14.sp, color = PaperInk))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(PaperInk))
                Vspace(8.dp)
                Text(up(h.title), style = T.Display.copy(fontSize = 40.sp, lineHeight = 40.sp, color = PaperInk), textAlign = TextAlign.Center)
                Vspace(8.dp)
                NewsArt(
                    h.kind, Color(mine.primary), Color(mine.secondary), h.title.hashCode(),
                    Modifier.fillMaxWidth().border(2.dp, PaperInk),
                    rival = rival?.let { Color(it.primary) to Color(it.secondary) },
                )
                Vspace(8.dp)
                Text(h.text, style = T.Body.copy(color = PaperInk), textAlign = TextAlign.Center)
                if (rival != null) {
                    Vspace(10.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ClubBadge(mine, 40.dp)
                        Hspace(10.dp)
                        Text("VS", style = T.Headline.copy(color = Color(0xFFB0281E)))
                        Hspace(10.dp)
                        ClubBadge(rival, 40.dp)
                    }
                }
            }
            Vspace(20.dp)
            PrimaryButton(
                when (h.kind) {
                    Headlines.DERBY -> "A la cancha"
                    else -> "¡Vamos!"
                },
                Modifier.fillMaxWidth().graphicsLayer { alpha = ((spin.value - .7f) / .3f).coerceIn(0f, 1f) },
                onClick = vm::dismissHeadline,
            )
            Vspace(12.dp)
        }
    }
}
