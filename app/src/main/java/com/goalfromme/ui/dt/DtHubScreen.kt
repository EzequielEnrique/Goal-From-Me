package com.goalfromme.ui.dt

import androidx.compose.runtime.LaunchedEffect
import com.goalfromme.audio.Sfx
import com.goalfromme.audio.GameAudio
import com.goalfromme.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtPlan
import com.goalfromme.engine.Economy
import com.goalfromme.engine.MarketPlayer
import com.goalfromme.engine.PlayerCards
import com.goalfromme.engine.Rewards
import com.goalfromme.model.Career
import com.goalfromme.model.DiaryKind
import com.goalfromme.model.DtPlayer
import com.goalfromme.model.Formation
import com.goalfromme.model.Mentality
import com.goalfromme.model.Pressing
import com.goalfromme.model.TransferOffer
import com.goalfromme.ui.hub.BottomTabs
import com.goalfromme.ui.hub.EventCard
import com.goalfromme.ui.hub.LeagueTab
import com.goalfromme.ui.hub.SettingsDialog
import com.goalfromme.ui.hub.SigningOverlay
import com.goalfromme.ui.hub.TotalBox
import kotlin.math.roundToInt

private fun money(v: Long) = Economy.fmt(v)

/** Color de la energía de un jugador: verde entero, ámbar cansado, rojo fundido. */
internal fun energyColor(e: Float): Color = when {
    e >= 65f -> C.Lime
    e >= 35f -> C.Amber
    else -> C.Red
}

/** El menú principal de la historia del DT: hoy, equipo, liga, mercado, historia y metas. */
@Composable
fun DtHubScreen(vm: GameViewModel) {
    val c = vm.career ?: return
    if (c.dt == null) return
    Column(Modifier.fillMaxSize()) {
        DtHeader(c)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (vm.hubTab) {
                0 -> DtTodayTab(vm, c)
                1 -> DtTeamTab(vm, c)
                2 -> LeagueTab(c)
                3 -> DtMarketTab(vm, c)
                5 -> GoalsTab(vm, c)
                else -> DtStoryTab(c)
            }
        }
        // Volviste de la previa a retocar el once: los cambios ya quedaron guardados, este botón te lleva de nuevo al
        // partido con el once nuevo.
        if (vm.dtRetouching && c.hasMatchToday && !c.dt!!.sacked && c.pendingEvent == null) {
            Box(Modifier.fillMaxWidth().background(C.Bg).padding(horizontal = 16.dp, vertical = 8.dp)) {
                PrimaryButton("Aplicar cambios y volver al partido", onClick = vm::goToMatch)
            }
        }
        BottomTabs(
            vm.hubTab, false, Rewards.hasSomethingToCollect(c, vm.dayStamp),
            tabs = listOf("HOY", "EQUIPO", "LIGA", "MERCADO", "HISTORIA", "METAS"),
        ) { vm.hubTab = it }
    }
}

@Composable
private fun DtHeader(c: Career) {
    val p = c.player
    val dt = c.dt ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .background(C.Surface)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerPortrait(
            p.look, Color(c.club.primary), Color(c.club.secondary), 0,
            Modifier.size(50.dp).clip(PxShape).background(C.Surface2),
            outfit = p.look.outfit,
        )
        Hspace(12.dp)
        Column(Modifier.weight(1f)) {
            Text(p.fullName, style = T.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (dt.sacked) "DT sin club · ${money(c.money)}" else "DT de ${c.club.name} · ${money(c.money)}",
                style = T.Small, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        ClubBadge(c.club, 42.dp)
    }
}

// ---------------------------------------------------------------- HOY

@Composable
private fun DtTodayTab(vm: GameViewModel, c: Career) {
    val dt = c.dt ?: return
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(up(c.weekday), style = T.Display)
            Hspace(10.dp)
            Text("Temporada ${c.season} · semana ${c.week}", style = T.Small, modifier = Modifier.padding(bottom = 5.dp))
        }
        Vspace(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Meter("Confianza", dt.boardTrust, if (dt.boardTrust < 25f) C.Red else C.Lime, Modifier.weight(1f))
            Meter("Hinchada", dt.fans, C.Sky, Modifier.weight(1f))
        }
        Vspace(8.dp)
        // La moral va abajo, junto a la energía del plantel (donde se decide el entrenamiento).
        Meter("Cohesión", dt.cohesion, C.Amber, Modifier.fillMaxWidth())
        Vspace(4.dp)
        Text("Objetivo: ${dt.objective.lowercase()} · presupuesto ${money(dt.budget)}", style = T.Small)
        Vspace(14.dp)
        NewsPromoCard(vm)
        Vspace(14.dp)
        vm.message?.let { m ->
            if (m.isNotEmpty()) {
                Panel { Text(m, style = T.Body) }
                Vspace(12.dp)
            }
        }
        when {
            dt.sacked || c.pendingOffers.isNotEmpty() -> {
                if (c.pendingOffers.isNotEmpty()) LaunchedEffect(c.day) { GameAudio.once("of:${c.seed}:${c.day}", Sfx.NOTIFY) }
                DtOffersCard(vm, c)
            }
            c.pendingEvent != null -> EventCard(vm, c)
            c.hasMatchToday -> DtMatchDayCard(vm, c)
            else -> DtTrainingCard(vm, c)
        }
    }
}

@Composable
private fun DtMatchDayCard(vm: GameViewModel, c: Career) {
    val fx = CareerEngine.todaysFixture(c) ?: return
    val home = fx.home == c.clubId
    val opp = c.clubById(if (home) fx.away else fx.home)
    val s = DtEngine.strengthToday(c)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(C.Surface2)
            .border(2.dp, C.Lime, PxShape)
            .padding(18.dp),
    ) {
        val cup = c.cupToday
        Text(if (cup != null) "PARTIDO DE COPA" else "DÍA DE PARTIDO", style = T.Display.copy(color = if (cup != null) C.Amber else C.Lime, fontSize = 36.sp))
        Text(
            (if (cup != null) "${cup.name} · ${cup.stageName}" else "Fecha ${c.matchRound}") + " · ${if (home) "Local" else "Visitante"}",
            style = T.Small,
        )
        Vspace(14.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            ClubBadge(if (home) c.club else opp, 52.dp)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("VS", style = T.Display.copy(fontSize = 31.sp, color = C.Muted))
            }
            ClubBadge(if (home) opp else c.club, 52.dp)
        }
        Vspace(6.dp)
        Text(opp.name, style = T.Title)
        Text("Estilo: ${opp.style.label.lowercase()} · ataque ${opp.attack.toInt()} · defensa ${opp.defense.toInt()}", style = T.Small)
        Vspace(10.dp)
        Text("Tu once: ${c.dt?.tactics?.label} · ataque ${s.att.toInt()} · defensa ${s.def.toInt()}", style = T.Body)
        val tired = DtEngine.starters(c).count { it.energy < 50f }
        if (tired == 1) Text("Un titular con poca energía.", style = T.Small.copy(color = C.Amber))
        else if (tired > 1) Text("$tired titulares con poca energía.", style = T.Small.copy(color = C.Amber))
        Vspace(12.dp)
        PrimaryButton("Ir al estadio", onClick = vm::goToMatch)
    }
}

@Composable
private fun DtTrainingCard(vm: GameViewModel, c: Career) {
    val dt = c.dt ?: return
    val days = c.daysToMatch
    Panel(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel(if (c.isOffSeason) "Pretemporada" else "Próximo partido")
                val next = if (!c.isOffSeason) c.league.rounds[c.nextRound - 1].firstOrNull { it.home == c.clubId || it.away == c.clubId } else null
                val cupNext = c.nextCup?.takeIf { it.second < c.daysToLeagueMatch }
                if (cupNext != null) {
                    val (run, _) = cupNext
                    Text(c.clubById(run.opps[run.stage]).name, style = T.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${run.name} · ${run.stageName}", style = T.Small.copy(color = C.Amber), maxLines = 1)
                } else if (next != null) {
                    val opp = c.clubById(if (next.home == c.clubId) next.away else next.home)
                    Text(opp.name, style = T.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } else {
                    Text("Sin partidos hasta la próxima temporada", style = T.Body)
                }
            }
            Text("$days", style = T.Display.copy(color = C.Lime, fontSize = 41.sp))
            Hspace(4.dp)
            Text(if (days == 1) "día" else "días", style = T.Small)
        }
    }
    Vspace(16.dp)
    val avgEnergy = DtEngine.squadEnergy(c)
    val hurt = dt.squad.count { it.injuryDays > 0 }
    Text("¿Qué entrena el plantel hoy?", style = T.Headline)
    Vspace(8.dp)
    // La energía del plantel (el promedio de los sanos: los lesionados no entrenan) y la moral del equipo.
    Panel(padding = 12.dp) {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Meter("Energía del plantel", avgEnergy, energyColor(avgEnergy), Modifier.weight(1f))
                TeamMoraleMeter(dt, Modifier.weight(1f))
            }
            Vspace(4.dp)
            Text("Recuperación por noche: +${DtEngine.nightRecovery(c).toInt()}", style = T.Small)
            if (hurt > 0) Text(
                if (hurt == 1) "1 lesionado: no entrena hasta recuperarse." else "$hurt lesionados: no entrenan hasta recuperarse.",
                style = T.Small.copy(color = C.Amber),
            )
        }
    }
    Vspace(10.dp)
    DtPlan.entries.forEach { plan ->
        val same = dt.weekPlans[plan.name] ?: 0
        val rest = plan == DtPlan.REGENERATIVO
        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(PxShape)
                .background(if (rest && avgEnergy < 40f) C.Lime else C.Surface)
                .border(1.dp, C.Line, PxShape)
                .tapClickable { vm.dtPlan(plan) }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val onLime = rest && avgEnergy < 40f
            Column(Modifier.weight(1f)) {
                Text(plan.label, style = T.Title.copy(color = if (onLime) C.Bg else C.Text))
                Text(plan.blurb + if (same > 0) " · ${same}x esta semana" else "", style = T.Small.copy(color = if (onLime) C.Bg else C.Muted))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    if (plan.energy > 0) "+${plan.energy.toInt()} energía" else "−${(-plan.energy).toInt()} energía",
                    style = T.Small.copy(fontSize = 16.sp, color = if (onLime) C.Bg else if (plan.energy > 0) C.Sky else C.Muted),
                )
                Text(
                    "mañana: ${DtEngine.energyTomorrow(c, plan).roundToInt()}",
                    style = T.Small.copy(fontSize = 13.sp, color = if (onLime) C.Bg else C.Faint),
                )
            }
        }
    }
}

/** Ofertas para el DT: renovar, cambiar de club o, si te echaron, elegir dónde seguir. */
@Composable
private fun DtOffersCard(vm: GameViewModel, c: Career) {
    val dt = c.dt ?: return
    var signing by remember { mutableStateOf<TransferOffer?>(null) }
    val expiring = c.contract.endSeason <= c.season
    Column {
        Text(
            when {
                dt.sacked -> "TE ECHARON"
                c.pendingOffers.any { it.midSeason } -> "TE TIENTAN"
                expiring -> "TU CONTRATO VENCE"
                else -> "TE LLAMAN"
            },
            style = T.Display.copy(fontSize = 34.sp),
        )
        Text(
            when {
                dt.sacked -> "Te quedaste sin club."
                expiring -> "Se termina tu contrato. Lee cada propuesta con calma."
                else -> "Otros clubes quieren que los dirijas."
            },
            style = T.Body.copy(color = C.Muted),
        )
        Vspace(12.dp)
        if (c.pendingOffers.isEmpty() && dt.sacked) {
            Panel { Text("Nadie llama todavía.", style = T.Body) }
        }
        c.pendingOffers.forEach { o ->
            val club = c.clubById(o.clubId)
            val (objective, _) = DtEngine.objectiveFor(c, club)
            Panel(Modifier.padding(bottom = 10.dp)) {
                Column {
                    Text(if (o.renewal) "RENOVACIÓN" else "OFERTA", style = T.Label.copy(color = C.Amber))
                    Vspace(6.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ClubBadge(club, 44.dp)
                        Hspace(12.dp)
                        Column(Modifier.weight(1f)) {
                            Text(club.name, style = T.Title)
                            Text("${c.tierName(club.tier)} · ataque ${club.attack.toInt()} · defensa ${club.defense.toInt()}", style = T.Small)
                        }
                    }
                    Vspace(8.dp)
                    Text(o.pitch, style = T.Body)
                    Text("Objetivo: ${objective.lowercase()} · presupuesto ${money(DtEngine.budgetFor(club))}", style = T.Small.copy(color = C.Sky))
                    Text("${money(o.contract.monthlyWage)} por mes · hasta T${o.contract.endSeason} · ${money(o.contract.perAppearance)} por victoria", style = T.Small)
                    Vspace(10.dp)
                    PrimaryButton(if (o.renewal) "Renovar" else "Firmar") { signing = o }
                }
            }
        }
        if (!dt.sacked) SecondaryButton(
            if (expiring) "No firmo (sigo un año más igual)" else "Me quedo en ${c.club.name}",
            Modifier.fillMaxWidth(),
            onClick = vm::declineOffers,
        )
    }
    signing?.let { o ->
        SigningOverlay(player = c.player.fullName, club = c.clubById(o.clubId), kind = if (o.renewal) "Renovación" else "Contrato de DT") {
            signing = null
            vm.acceptOffer(o)
        }
    }
}

// ---------------------------------------------------------------- EQUIPO

private enum class TeamPage(val label: String) { ONCE("Once"), TACTICS("Táctica"), SQUAD("Plantel"), DT("DT") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DtTeamTab(vm: GameViewModel, c: Career) {
    var page by remember { mutableStateOf(TeamPage.ONCE) }
    Column(Modifier.fillMaxSize()) {
        FlowRow(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TeamPage.entries.forEach { pg -> SelectChip(pg.label, page == pg) { page = pg } }
        }
        key(page) {
            PageScroll {
                when (page) {
                    TeamPage.ONCE -> LineupPage(vm, c)
                    TeamPage.TACTICS -> c.dt?.let { dt ->
                        TacticsEditor(
                            dt.tactics, { DtEngine.strengthWith(c, it) },
                            board = {
                                val xi = DtEngine.starters(c)
                                TacticsBoard(dt.tactics, xi.firstOrNull(), xi.drop(1), vm::dtSetLayout) { vm.dtSetTactics(dt.tactics.copy(spots = emptyList())) }
                            },
                        ) { vm.dtSetTactics(it) }
                    }
                    TeamPage.SQUAD -> SquadPage(c)
                    TeamPage.DT -> ManagerPage(vm, c)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PageScroll(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
    ) { content() }
}

/** El once sobre una cancha: se toca un titular y después al suplente que entra. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LineupPage(vm: GameViewModel, c: Career) {
    val dt = c.dt ?: return
    val starters = DtEngine.starters(c)
    val bench = DtEngine.bench(c).sortedWith(compareBy<DtPlayer> { !it.available }.thenBy { it.line }.thenByDescending { it.skill })
    var picked by remember { mutableStateOf<String?>(null) }
    var profile by remember { mutableStateOf<DtPlayer?>(null) }
    val s = DtEngine.strengthToday(c)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${dt.tactics.label} · ${dt.tactics.mentality.label} · presión ${dt.tactics.pressing.label.lowercase()}", style = T.Title)
            Text("Ataque ${s.att.toInt()} · defensa ${s.def.toInt()} · cohesión ${dt.cohesion.toInt()}", style = T.Small)
        }
        SecondaryButton("Auto") { picked = null; vm.dtAutoPick() }
    }
    Vspace(8.dp)
    PlayerLegend()
    Vspace(6.dp)
    Pitch(dt.tactics, starters, picked) { picked = if (picked == it) null else it }
    picked?.let { out ->
        Vspace(6.dp)
        Text("Sale ${starters.firstOrNull { it.name == out }?.short ?: out}", style = T.Small.copy(color = C.Lime))
    }
    Vspace(10.dp)
    SectionLabel("Banco (${bench.size})")
    Vspace(6.dp)
    val groups = bench.groupBy { it.line }.toSortedMap()
    groups.forEach { (line, group) ->
        LineHeader(line, first = line == groups.firstKey())
        group.sortedWith(compareBy<DtPlayer> { !it.available }.thenByDescending { it.skill }).forEach { p ->
            PlayerRow(p, highlight = picked != null && p.available, enabled = picked == null || p.available) {
                val out = picked
                if (out == null) profile = p
                else { vm.dtSwap(out, p.name); picked = null }
            }
        }
    }
    profile?.let { p -> SquadPlayerDialog(c, p) { profile = null } }
}

/** La cancha con los once: cada uno es una casilla con su número y su apellido; el borde dice cuánta energía le queda. */
@Composable
internal fun Pitch(tactics: com.goalfromme.model.Tactics, starters: List<DtPlayer>, picked: String?, onTap: (String) -> Unit) {
    val slots = tactics.slots()
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(330.dp)
            .clip(PxShape)
            .background(Color(0xFF1E7A3A)),
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Canvas(Modifier.fillMaxSize()) {
            val line = Color(0xCCF6F2E2)
            // Franjas de pasto y líneas.
            for (i in 0 until 6) if (i % 2 == 0) drawRect(Color(0xFF176330), Offset(0f, h * i / 6f), Size(w, h / 6f))
            drawRect(line, Offset(w * .04f, h * .03f), Size(w * .92f, h * .94f), style = Stroke(3f))
            drawRect(line, Offset(w * .3f, h * .03f), Size(w * .4f, h * .12f), style = Stroke(3f))
            drawRect(line, Offset(w * .3f, h * .85f), Size(w * .4f, h * .12f), style = Stroke(3f))
            drawRect(line, Offset(w * .04f, h * .5f), Size(w * .92f, 2f))
            drawCircle(line, w * .12f, Offset(w / 2f, h / 2f), style = Stroke(3f))
        }
        val box = 62.dp
        val boxPx = with(androidx.compose.ui.platform.LocalDensity.current) { box.toPx() }
        starters.forEachIndexed { i, p ->
            val spot = slots.getOrElse(i) { com.goalfromme.model.Spot(.5f, .5f) }
            val u = spot.x
            val v = spot.y
            val sel = p.name == picked
            // Cada ficha: dorsal (camisetita) y media arriba, apellido en el medio, barra de energía abajo.
            Column(
                Modifier
                    .offset { IntOffset((u * w - boxPx / 2f).roundToInt(), (v * h - boxPx / 2f).roundToInt()) }
                    .width(box)
                    .clip(PxShape)
                    .background(if (sel) C.Lime else Color(0xE607130E))
                    .border(2.dp, if (sel) C.Ink else C.Line, PxShape)
                    .tapClickable { onTap(p.name) }
                    .padding(horizontal = 3.dp, vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ShirtNumber(p.number, 18.dp, color = if (sel) C.Ink else C.Text, ink = if (sel) C.Lime else C.Ink)
                    Text(
                        "${p.skill.toInt()}",
                        style = T.Title.copy(fontSize = 15.sp, lineHeight = 15.sp, color = if (sel) C.Ink else C.Lime),
                        textAlign = TextAlign.End, modifier = Modifier.weight(1f),
                    )
                }
                Text(p.short, style = T.Small.copy(fontSize = 13.sp, lineHeight = 14.sp, color = if (sel) C.Ink else C.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                EnergyBar(p.energy, Modifier.fillMaxWidth(), height = 4.dp)
            }
        }
    }
}

@Composable
internal fun PlayerRow(p: DtPlayer, highlight: Boolean = false, enabled: Boolean = true, trailing: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(PxShape)
            .background(C.Surface)
            .border(1.dp, if (highlight && enabled) C.Lime else C.Line, PxShape)
            .then(if (onClick != null) Modifier.tapClickable(enabled = enabled, onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShirtNumber(p.number, 30.dp, color = if (p.available) C.Text else C.Faint)
        Hspace(8.dp)
        MediaBox(p.skill, 38.dp, dim = !p.available)
        Hspace(10.dp)
        Column(Modifier.weight(1f)) {
            Text(p.name, style = T.Body.copy(color = if (p.available) C.Text else C.Faint), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(DtPlayer.LINE_SHORT[p.line]); append(" · ${p.age} años")
                    if (p.injuryDays > 0) append(" · lesionado ${p.injuryDays} d")
                    if (p.suspended) append(" · suspendido")
                    if (p.yellows > 0 && !p.suspended) append(" · ${p.yellows} amarilla${if (p.yellows > 1) "s" else ""}")
                    if (p.goals > 0) append(" · ${p.goals} gol${if (p.goals > 1) "es" else ""}")
                    if (p.youth) append(" · juvenil")
                },
                style = T.Small.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Hspace(8.dp)
        if (trailing != null) {
            Text(trailing, style = T.Title.copy(fontSize = 20.sp, color = C.Lime))
        } else {
            EnergyBlock(p.energy)
        }
    }
}

@Composable
private fun SquadPage(c: Career) {
    val dt = c.dt ?: return
    val starters = dt.starters.toSet()
    var profile by remember { mutableStateOf<DtPlayer?>(null) }
    Text("${dt.squad.size} jugadores · ${dt.squad.count { it.injuryDays > 0 }} lesionados · ${dt.squad.count { it.suspended }} suspendidos", style = T.Small)
    Vspace(8.dp)
    PlayerLegend()
    Vspace(8.dp)
    for (line in 0..3) {
        SectionLabel(linePlural(line))
        Vspace(6.dp)
        dt.squad.filter { it.line == line }.sortedByDescending { it.skill }.forEach { p ->
            PlayerRow(p, highlight = p.name in starters) { profile = p }
        }
        Vspace(6.dp)
    }
    profile?.let { p -> SquadPlayerDialog(c, p) { profile = null } }
}

@Composable
private fun ManagerPage(vm: GameViewModel, c: Career) {
    val dt = c.dt ?: return
    val p = c.player
    Row(verticalAlignment = Alignment.CenterVertically) {
        PlayerPortrait(
            p.look, Color(c.club.primary), Color(c.club.secondary), 0,
            Modifier.size(112.dp).clip(PxShape).background(C.Surface2),
            outfit = p.look.outfit,
        )
        Hspace(14.dp)
        Column(Modifier.weight(1f)) {
            Text(p.lastName.uppercase(), style = T.Display.copy(fontSize = 36.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Director técnico · ${p.age} años · ${p.country}", style = T.Small)
            Text("Filosofía: ${dt.philosophy.label.lowercase()}", style = T.Small)
            Vspace(6.dp)
            Text("Prestigio ${c.reputation.toInt()}", style = T.Title.copy(color = C.Lime))
            Text("${dt.matchesInCharge} partidos dirigidos · ${dt.clubsManaged.distinct().size} club${if (dt.clubsManaged.distinct().size != 1) "es" else ""}", style = T.Small)
            Text("${dt.trophies.size} título${if (dt.trophies.size != 1) "s" else ""}", style = T.Small.copy(color = C.Amber))
        }
    }
    Vspace(12.dp)
    Text(dt.philosophy.blurb, style = T.Small)
    Vspace(16.dp)
    SectionLabel("Contrato")
    Vspace(8.dp)
    Panel {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ClubBadge(c.club, 40.dp)
                Hspace(10.dp)
                Column(Modifier.weight(1f)) {
                    Text(c.club.name, style = T.Title)
                    Text("Hasta la temporada ${c.contract.endSeason}", style = T.Small)
                }
            }
            Vspace(8.dp)
            Text("${money(c.contract.monthlyWage)} por mes (12 pagos por temporada) · próximo pago en ${c.daysToPayday} días", style = T.Body)
            Text("Prima: ${money(c.contract.perAppearance)} por partido ganado.", style = T.Small)
            Text("Objetivo de la temporada: ${dt.objective.lowercase()}.", style = T.Small.copy(color = C.Amber))
        }
    }
    Vspace(16.dp)
    SectionLabel("Cuerpo técnico")
    Vspace(8.dp)
    val staff = DtEngine.STAFF.filter { DtEngine.hasStaff(c, it.id) }
    if (staff.isEmpty()) Text("Sin cuerpo técnico.", style = T.Small)
    staff.forEach { s -> Text("✔ ${s.name}", style = T.Body.copy(color = C.Lime)) }
    Vspace(20.dp)
    SecondaryButton("Ver el tutorial", Modifier.fillMaxWidth(), onClick = vm::openTutorial)
    Vspace(8.dp)
    var settings by remember { mutableStateOf(false) }
    SecondaryButton("Ajustes", Modifier.fillMaxWidth()) { settings = true }
    if (settings) SettingsDialog(vm) { settings = false }
    Vspace(8.dp)
    SecondaryButton("Volver al menú", Modifier.fillMaxWidth(), onClick = vm::goBackToTitle)
}

// ---------------------------------------------------------------- MERCADO

private enum class MarketPage(val label: String) { BUY("Fichar"), SELL("Vender"), YOUTH("Cantera"), STAFF("Cuerpo técnico") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DtMarketTab(vm: GameViewModel, c: Career) {
    val dt = c.dt ?: return
    var page by remember { mutableStateOf(MarketPage.BUY) }
    var buying by remember { mutableStateOf<MarketPlayer?>(null) }
    var negotiating by remember { mutableStateOf<MarketPlayer?>(null) }
    var selling by remember { mutableStateOf<DtPlayer?>(null) }
    var viewing by remember { mutableStateOf<DtPlayer?>(null) }
    var filter by remember { mutableStateOf(MarketFilter()) }
    val open = DtEngine.windowOpen(c)
    val rules = com.goalfromme.engine.LeagueRulesBook.forCareer(c)
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    SectionLabel("Presupuesto del club")
                    Text(money(dt.budget), style = T.Title.copy(color = C.Lime))
                }
                Column(Modifier.weight(1f)) {
                    SectionLabel("Tu dinero")
                    Text(money(c.money), style = T.Title.copy(color = C.Sky))
                }
            }
            Vspace(4.dp)
            Text(
                if (open) "Ventana abierta: ${windowLeft(c)}." else "Ventana cerrada: ${windowOpensIn(c)}.",
                style = T.Small.copy(color = if (open) C.Lime else C.Muted),
            )
            Vspace(8.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MarketPage.entries.forEach { pg -> SelectChip(pg.label, page == pg) { page = pg } }
            }
        }
        key(page) {
            PageScroll {
                when (page) {
                    MarketPage.BUY -> {
                        FinanceCard(c)
                        Vspace(10.dp)
                        val market = DtEngine.market(c)
                        val talks = com.goalfromme.engine.Negotiation.talks(c)
                        if (!open) Text("Mercado cerrado.", style = T.Body)
                        else if (market.isEmpty()) Text("No hay nadie a tu alcance en esta ventana.", style = T.Body)
                        if (market.isNotEmpty()) {
                            MarketFilters(filter) { filter = it }
                            Vspace(8.dp)
                        }
                        val shown = filter.apply(c, market)
                        if (market.isNotEmpty()) {
                            Text("${shown.size} de ${market.size}", style = T.Small)
                            Vspace(6.dp)
                        }
                        shown.forEach { m ->
                            val from = c.clubs.firstOrNull { it.id == m.fromClubId }
                            val talk = talks[m.name]
                            val foreign = com.goalfromme.engine.LeagueRulesBook.isForeign(rules, c.club, m.country)
                            val can = com.goalfromme.engine.Negotiation.blocker(c, m) == null && talk?.closed != true
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .clip(PxShape)
                                    .background(C.Surface)
                                    .border(1.dp, C.Line, PxShape)
                                    .tapClickable { buying = m }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MediaBox(m.skill, 38.dp)
                                Hspace(10.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(m.name, style = T.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        DtPlayer.LINE_SHORT[m.line] + " · ${m.age} años" + (if (m.country.isNotEmpty()) " · ${m.country}" else "") + (if (foreign) " · extranjero" else ""),
                                        style = T.Small.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    from?.let { Text(it.name, style = T.Small.copy(fontSize = 14.sp, color = C.Sky), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                }
                                Hspace(8.dp)
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(Economy.fmtShort(talk?.askFee ?: m.price), style = T.Small.copy(fontSize = 15.sp, color = if (can) C.Lime else C.Faint))
                                    Text(
                                        when {
                                            talk?.closed == true -> "cortaron"
                                            talk != null -> "charla ${talk.round}/${com.goalfromme.engine.Negotiation.MAX_ROUNDS}"
                                            else -> "pide el club"
                                        },
                                        style = T.Small.copy(fontSize = 12.sp, color = if (talk?.closed == true) C.Red else C.Muted),
                                    )
                                }
                            }
                        }
                        if (dt.squad.size >= rules.squadMax) Text("Plantel completo (${rules.squadMax}).", style = T.Small.copy(color = C.Amber))
                    }
                    MarketPage.SELL -> {
                        Text("${dt.squad.size} jugadores · mínimo ${DtEngine.MIN_SQUAD}", style = T.Small)
                        Vspace(8.dp)
                        dt.squad.sortedByDescending { it.skill }.forEach { p ->
                            PlayerRow(p, trailing = money(DtEngine.sellPrice(p))) { selling = p }
                        }
                    }
                    MarketPage.YOUTH -> {
                        PrimaryButton("Subir un juvenil", enabled = open && dt.youthThisWindow == 0 && dt.squad.size < DtEngine.MAX_SQUAD, onClick = vm::dtPromoteYouth)
                        if (dt.youthThisWindow > 0) { Vspace(6.dp); Text("Ya subiste uno en esta ventana.", style = T.Small) }
                        Vspace(14.dp)
                        val youths = dt.squad.filter { it.youth }
                        if (youths.isNotEmpty()) {
                            SectionLabel("Tus juveniles")
                            Vspace(6.dp)
                            youths.forEach { y -> PlayerRow(y) { viewing = y } }
                        }
                    }
                    MarketPage.STAFF -> {
                        DtEngine.STAFF.forEach { s ->
                            val have = DtEngine.hasStaff(c, s.id)
                            val price = DtEngine.staffPrice(c, s)
                            val can = !have && c.money >= price
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                                    .clip(PxShape)
                                    .background(C.Surface)
                                    .border(1.dp, if (have) C.Lime else C.Line, PxShape)
                                    .padding(12.dp),
                            ) {
                                Text(s.name, style = T.Title.copy(color = if (have) C.Lime else C.Text))
                                Text(s.blurb, style = T.Small)
                                Vspace(8.dp)
                                if (have) Text("✔ En tu cuerpo técnico", style = T.Small.copy(color = C.Lime))
                                else Box(
                                    Modifier
                                        .clip(PxShape)
                                        .background(if (can) C.Lime else C.Surface2)
                                        .tapClickable(enabled = can) { GameAudio.play(Sfx.COIN, .8f, .85f); vm.dtBuyStaff(s.id) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text("Contratar · ${money(price)}", style = T.Body.copy(color = if (can) C.Bg else C.Faint))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    buying?.let { m -> MarketPlayerDialog(c, m, onNegotiate = { negotiating = m }, onClose = { buying = null }) }
    negotiating?.let { m -> NegotiationDialog(vm, c, m) { negotiating = null } }
    selling?.let { p -> SquadPlayerDialog(c, p, onSell = { vm.dtSell(p.name) }, onClose = { selling = null }) }
    viewing?.let { p -> SquadPlayerDialog(c, p, onClose = { viewing = null }) }
}

/** Cómo ordenar el mercado. */
private enum class MarketSort(val label: String) { MEDIA("Media"), PRECIO("Precio"), EDAD("Edad") }

/** Los filtros del mercado: texto (nombre, club o país), puesto, orden y solo lo que alcanza con el presupuesto. */
private data class MarketFilter(
    val query: String = "",
    val line: Int = -1,
    val sort: MarketSort = MarketSort.MEDIA,
    val affordable: Boolean = false,
) {
    fun apply(c: Career, all: List<MarketPlayer>): List<MarketPlayer> {
        val q = com.goalfromme.world.RealSquads.fold(query)
        val budget = c.dt?.budget ?: 0L
        return all.filter { m ->
            (line < 0 || m.line == line) &&
                (!affordable || m.price <= budget) &&
                (q.isEmpty() || listOf(m.name, m.country, c.clubs.firstOrNull { it.id == m.fromClubId }?.name.orEmpty()).any { com.goalfromme.world.RealSquads.fold(it).contains(q) })
        }.let { list ->
            when (sort) {
                MarketSort.MEDIA -> list.sortedByDescending { it.skill }
                MarketSort.PRECIO -> list.sortedBy { it.price }
                MarketSort.EDAD -> list.sortedBy { it.age }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketFilters(f: MarketFilter, onChange: (MarketFilter) -> Unit) {
    androidx.compose.material3.OutlinedTextField(
        value = f.query, onValueChange = { onChange(f.copy(query = it.take(24))) },
        label = { Text("Buscar nombre, club o país") }, singleLine = true,
        colors = com.goalfromme.ui.hub.inputColors, shape = PxShape, textStyle = T.Body,
        modifier = Modifier.fillMaxWidth(),
    )
    Vspace(8.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SelectChip("Todos", f.line < 0) { onChange(f.copy(line = -1)) }
        DtPlayer.LINE_SHORT.forEachIndexed { i, l -> SelectChip(l, f.line == i) { onChange(f.copy(line = i)) } }
    }
    Vspace(6.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MarketSort.entries.forEach { s -> SelectChip(s.label, f.sort == s) { onChange(f.copy(sort = s)) } }
        SelectChip("Me alcanza", f.affordable) { onChange(f.copy(affordable = !f.affordable)) }
    }
}

/** Cuántos días faltan para que abra la próxima ventana. */
private fun windowOpensIn(c: Career): String {
    var d = 1
    while (d < com.goalfromme.model.SEASON_DAYS && !DtEngine.windowOpen(c.copy(day = c.day + d))) d++
    return if (d == 1) "abre mañana" else "abre en $d días"
}

/** Cuántos días quedan de ventana. */
private fun windowLeft(c: Career): String {
    val d = c.seasonDay
    val left = when {
        d < 7 -> 7 - d
        c.isOffSeason -> com.goalfromme.model.SEASON_DAYS - d
        else -> CareerEngine.MID_SEASON_DAY + 14 - d
    }
    return if (left == 1) "queda 1 día" else "quedan $left días"
}

// ---------------------------------------------------------------- HISTORIA

@Composable
private fun DtStoryTab(c: Career) {
    val all = c.history + c.stats
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text("TU HISTORIA", style = T.Display.copy(fontSize = 34.sp))
        Text("Capítulo ${c.chapter} · ${c.tierName(c.chapter - 1)}", style = T.Small)
        Vspace(12.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TotalBox("PJ", "${all.sumOf { it.apps }}", Modifier.weight(1f))
            TotalBox("G", "${all.sumOf { it.wins }}", Modifier.weight(1f))
            TotalBox("E", "${all.sumOf { it.draws }}", Modifier.weight(1f))
            TotalBox("P", "${all.sumOf { it.losses }}", Modifier.weight(1f))
        }
        Vspace(18.dp)
        TrophyCabinet(c.dt?.trophies.orEmpty())
        Vspace(18.dp)
        com.goalfromme.ui.hub.PersonalityCard(c)
        Vspace(18.dp)
        SectionLabel("Temporadas")
        Vspace(6.dp)
        all.asReversed().forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("T${s.season}", style = T.Body.copy(color = C.Muted), modifier = Modifier.width(36.dp))
                Text(s.clubName, style = T.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${s.wins}G ${s.draws}E ${s.losses}P" + if (s.finalPosition > 0) " · ${s.finalPosition}º" else "", style = T.Small)
            }
        }
        Vspace(18.dp)
        SectionLabel("Diario")
        Vspace(6.dp)
        c.diary.asReversed().take(60).forEach { d ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(9.dp)
                        .clip(PxShape)
                        .background(
                            when (d.kind) {
                                DiaryKind.HITO -> C.Lime
                                DiaryKind.PARTIDO -> C.Sky
                                DiaryKind.MERCADO -> C.Amber
                                DiaryKind.LESION -> C.Red
                                DiaryKind.VIDA -> C.Muted
                            },
                        ),
                )
                Hspace(10.dp)
                Column {
                    Text(d.title, style = T.Title)
                    Text(d.text, style = T.Small)
                }
            }
        }
    }
}
