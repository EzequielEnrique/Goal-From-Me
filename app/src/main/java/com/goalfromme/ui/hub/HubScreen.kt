package com.goalfromme.ui.hub

import com.goalfromme.audio.Sfx
import com.goalfromme.audio.GameAudio
import com.goalfromme.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import kotlinx.coroutines.delay
import com.goalfromme.ai.AiDirector
import com.goalfromme.engine.Activity
import com.goalfromme.engine.Captaincy
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.Fame
import com.goalfromme.engine.Grade
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.Progression
import com.goalfromme.engine.Rewards
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.DiaryKind
import com.goalfromme.model.OVERALL_WEIGHTS
import com.goalfromme.model.PlayerState
import com.goalfromme.model.Skill
import com.goalfromme.model.Skills
import com.goalfromme.model.Palette
import com.goalfromme.model.TIER_NAMES
import com.goalfromme.model.TableRow
import com.goalfromme.model.Trait
import com.goalfromme.model.overall
import com.goalfromme.model.overallExact
import java.text.NumberFormat
import java.util.Locale

private val es = Locale("es")
private fun money(v: Long) = com.goalfromme.engine.Economy.fmt(v)
private fun dec(v: Float, d: Int = 2) = String.format(es, "%.${d}f", v)

@Composable
fun HubScreen(vm: GameViewModel) {
    val c = vm.career ?: return
    // La primera vez que se abre cada pestaña Compose tiene que cargar clases, fuentes y armar todo desde cero, y eso
    // congelaba el juego unos segundos al tocarla. Se evita "calentándolas" una por una, invisibles, apenas aparece el menú.
    var warm by remember { mutableStateOf(-1) }
    LaunchedEffect(Unit) {
        delay(700)
        for (t in 0..5) {
            if (t == vm.hubTab) continue
            warm = t
            delay(450)
        }
        warm = -1
    }
    Column(Modifier.fillMaxSize()) {
        HubHeader(c)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // Abajo de todo y casi transparente (alpha 0 no llegaría a dibujarse): se arma, se mide y se dibuja sin que se note ni reciba toques.
            if (warm >= 0 && warm != vm.hubTab) {
                Box(Modifier.fillMaxSize().alpha(0.004f)) { HubTab(warm, vm, c) }
            }
            HubTab(vm.hubTab, vm, c)
        }
        BottomTabs(vm.hubTab, c.player.traitPoints > 0, Rewards.hasSomethingToCollect(c, vm.dayStamp)) { vm.hubTab = it }
    }
}

@Composable
private fun HubTab(tab: Int, vm: GameViewModel, c: Career) {
    when (tab) {
        0 -> TodayTab(vm, c)
        1 -> PlayerTab(vm, c)
        2 -> LeagueTab(c)
        3 -> ShopTab(vm, c)
        5 -> GoalsTab(vm, c)
        else -> StoryTab(c)
    }
}

@Composable
private fun HubHeader(c: Career) {
    val p = c.player
    Row(
        Modifier
            .fillMaxWidth()
            .background(C.Surface)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(50.dp)
                .clip(PxShape)
                .background(C.Lime),
            contentAlignment = Alignment.Center,
        ) {
            Text("${p.overall}", style = T.Display.copy(color = C.Bg, fontSize = 36.sp))
        }
        Hspace(12.dp)
        Column(Modifier.weight(1f)) {
            Text(p.fullName, style = T.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${p.position.label} · ${p.age} años · ${money(c.money)}", style = T.Small, maxLines = 1)
        }
        ClubBadge(c.club, 42.dp)
    }
}

@Composable
internal fun BottomTabs(
    selected: Int,
    playerDot: Boolean,
    goalsDot: Boolean,
    tabs: List<String> = listOf("HOY", "JUGADOR", "LIGA", "TIENDA", "HISTORIA", "METAS"),
    onPick: (Int) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(C.Surface)
            .border(2.dp, C.Ink)
            .navigationBarsPadding(),
    ) {
        tabs.forEachIndexed { i, t ->
            Box(
                Modifier
                    .weight(1f)
                    .height(56.dp)
                    .tapClickable { onPick(i) },
                contentAlignment = Alignment.Center,
            ) {
                // Con seis pestañas el ancho justo: el texto va más chico y el puntito de aviso se pone en la esquina.
                Text(
                    t,
                    maxLines = 1,
                    style = T.Label.copy(
                        fontSize = 7.sp,
                        color = if (selected == i) C.Lime else C.Muted,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                if ((i == 1 && playerDot) || (i == 5 && goalsDot)) {
                    Box(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 5.dp).size(8.dp).clip(PxShape).background(C.Amber))
                }
                if (selected == i) {
                    Box(Modifier.align(Alignment.TopCenter).fillMaxWidth(.7f).height(3.dp).background(C.Lime))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- HOY

@Composable
private fun TodayTab(vm: GameViewModel, c: Career) {
    val p = c.player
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
            Meter("Energía", p.energy, if (p.energy < 35f) C.Red else C.Lime, Modifier.weight(1f))
            Meter("Forma", p.form, C.Sky, Modifier.weight(1f))
            Meter("Ánimo", p.morale, C.Amber, Modifier.weight(1f))
        }
        Vspace(14.dp)
        NewsPromoCard(vm)
        Vspace(14.dp)

        if (vm.newSkills.isNotEmpty()) {
            SkillUnlockCard(vm.newSkills, vm::dismissSkills)
            Vspace(12.dp)
        }
        vm.lastDay?.let { day ->
            if (day.gains.isNotEmpty() || day.note.isNotEmpty()) {
                Panel {
                    Column {
                        if (day.gains.isNotEmpty()) {
                            Text(
                                day.gains.entries.joinToString("   ") { (a, g) -> "+${dec(g)} ${a.label}" },
                                style = T.Title.copy(color = C.Lime),
                            )
                            Vspace(2.dp)
                        }
                        Text(day.note, style = T.Body.copy(color = C.Muted))
                    }
                }
                Vspace(12.dp)
            }
        }
        vm.message?.let { m ->
            if (m.isNotEmpty()) {
                Panel { Text(m, style = T.Body) }
                Vspace(12.dp)
            }
        }

        when {
            c.retired -> RetiredCard(vm, c)
            c.pendingEvent != null -> EventCard(vm, c)
            c.pendingOffers.isNotEmpty() -> {
                LaunchedEffect(c.day) { GameAudio.once("of:${c.seed}:${c.day}", Sfx.NOTIFY) }
                OffersCard(vm, c)
            }
            c.hasMatchToday -> MatchDayCard(vm, c)
            p.isInjured -> InjuryCard(vm, c)
            else -> TrainingCard(vm, c)
        }
    }
}

@Composable
private fun MatchDayCard(vm: GameViewModel, c: Career) {
    val fx = CareerEngine.todaysFixture(c) ?: return
    val home = fx.home == c.clubId
    val opp = c.clubById(if (home) fx.away else fx.home)
    val score = AiDirector.selectionScore(c)
    val playable = CareerEngine.canPlayToday(c)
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
        Text("Estilo: ${opp.style.label.lowercase()}", style = T.Small)
        Vspace(14.dp)
        if (playable) {
            Text("Tu rol: ${AiDirector.roleLabel(score)}", style = T.Body)
            Vspace(12.dp)
            PrimaryButton("Ir al estadio", onClick = vm::goToMatch)
        } else {
            Text(if (c.player.isInjured) "Estás lesionado: ${c.player.injuryDays} días más." else "Estás suspendido por esta fecha.", style = T.Body.copy(color = C.Amber))
            Vspace(12.dp)
            PrimaryButton("Ver el resultado", onClick = vm::goToMatch)
        }
    }
}

@Composable
private fun InjuryCard(vm: GameViewModel, c: Career) {
    Panel {
        Column {
            Text("Lesionado", style = T.Headline.copy(color = C.Red))
            Text("Te quedan ${c.player.injuryDays} días de recuperación. No se puede entrenar.", style = T.Body)
            Vspace(12.dp)
            PrimaryButton("Kinesiología y avanzar el día", onClick = vm::recoverDay)
        }
    }
}

@Composable
internal fun EventCard(vm: GameViewModel, c: Career) {
    val e = c.pendingEvent ?: return
    LaunchedEffect(e.id, c.day) { GameAudio.once("ev:${c.seed}:${c.day}:${e.id}", Sfx.NOTIFY) }
    Panel {
        Column {
            SectionLabel("Algo pasó hoy")
            Vspace(2.dp)
            Text(e.title, style = T.Headline)
            Vspace(4.dp)
            Text(e.text, style = T.Body)
            Vspace(14.dp)
            PrimaryButton(e.optionA) { vm.resolveEvent(true) }
            Vspace(8.dp)
            SecondaryButton(e.optionB, Modifier.fillMaxWidth()) { vm.resolveEvent(false) }
        }
    }
}

@Composable
private fun RetiredCard(vm: GameViewModel, c: Career) {
    val all = c.history + c.stats
    Panel {
        Column {
            Text("FIN DE LA HISTORIA", style = T.Display.copy(fontSize = 34.sp, color = C.Lime))
            Vspace(6.dp)
            Text("${c.player.fullName} colgó los botines a los ${c.player.age} años.", style = T.Body)
            Vspace(8.dp)
            Text("${all.sumOf { it.apps }} partidos · ${all.sumOf { it.goals }} goles · ${all.sumOf { it.assists }} asistencias", style = T.Title)
            Vspace(14.dp)
            PrimaryButton("Volver al inicio", onClick = vm::goBackToTitle)
        }
    }
}

@Composable
private fun TrainingCard(vm: GameViewModel, c: Career) {
    var intensity by remember { mutableStateOf(Intensity.NORMAL) }
    val p = c.player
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
            Text(
                "$days",
                style = T.Display.copy(color = C.Lime, fontSize = 41.sp),
            )
            Hspace(4.dp)
            Text(if (days == 1) "día" else "días", style = T.Small)
        }
    }
    Vspace(16.dp)
    Text("¿Qué haces hoy?", style = T.Headline)
    Vspace(8.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(if (p.energy < 35f) C.Lime else C.Surface2)
            .tapClickable { vm.doActivity(Activity.REST, Intensity.NORMAL) }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(Activity.REST.label, style = T.Title.copy(color = if (p.energy < 35f) C.Bg else C.Text))
            Text(
                if (p.energy < 35f) "Estás sin piernas. Entrenar así puede lesionarte." else Activity.REST.blurb,
                style = T.Small.copy(color = if (p.energy < 35f) C.Bg else C.Muted),
            )
        }
        Text("+${Progression.REST_ENERGY.toInt()} energía", style = T.Title.copy(color = if (p.energy < 35f) C.Bg else C.Sky))
    }
    Vspace(10.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Intensity.entries.forEach { i ->
            SelectChip(i.label, intensity == i, Modifier.weight(1f)) { intensity = i }
        }
    }
    Vspace(10.dp)
    Activity.entries.filter { it != Activity.REST }.forEach { a ->
        val same = c.weekFocus[a.name] ?: 0
        val main = a.main!!
        val gain = Progression.gainFor(p, main, 1f, intensity, same, c.club.tier)
        val cost = a.energyCost * intensity.cost
        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(PxShape)
                .background(C.Surface)
                .border(1.dp, C.Line, PxShape)
                .tapClickable { vm.startTraining(a, intensity) }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(a.label, style = T.Title)
                Text(a.blurb + if (same > 0) " · ${same}x esta semana" else "", style = T.Small)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("hasta +${dec(gain * Grade.A.mult)}", style = T.Title.copy(color = C.Lime))
                Text("-${cost.toInt()} energía", style = T.Small.copy(fontSize = 16.sp))
            }
        }
    }
}

// ---------------------------------------------------------------- JUGADOR

/** Las secciones de la pestaña JUGADOR: se ve una por vez, así que sumar cosas nuevas no alarga la pantalla. */
private enum class PlayerPage(val label: String) {
    PROFILE("Perfil"), ATTRS("Atributos"), SKILLS("Habilidades"), TRAITS("Rasgos"), LOOK("Tu pinta"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerTab(vm: GameViewModel, c: Career) {
    val p = c.player
    var page by remember { mutableStateOf(PlayerPage.PROFILE) }
    Column(Modifier.fillMaxSize()) {
        // Los botones de sección quedan fijos arriba; solo se mueve el contenido de cada una.
        FlowRow(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PlayerPage.entries.forEach { pg ->
                Box {
                    SelectChip(pg.label, page == pg) { page = pg }
                    // Hay un rasgo para elegir: el aviso va en la esquina del botón.
                    if (pg == PlayerPage.TRAITS && p.traitPoints > 0) {
                        Box(Modifier.align(Alignment.TopEnd).size(10.dp).clip(PxShape).background(C.Amber))
                    }
                }
            }
        }
        // Cada sección arranca desde arriba.
        key(page) {
            when (page) {
                PlayerPage.SKILLS -> SkillsPage(p)
                else -> PageScroll {
                    when (page) {
                        PlayerPage.PROFILE -> ProfilePage(vm, c)
                        PlayerPage.ATTRS -> AttributesPage(p)
                        PlayerPage.TRAITS -> TraitsPage(vm, p)
                        else -> LookPage(vm, c)
                    }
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

@Composable
private fun ProfilePage(vm: GameViewModel, c: Career) {
    val p = c.player
    Row(verticalAlignment = Alignment.CenterVertically) {
        PlayerPortrait(
            p.look.copy(armband = Captaincy.isCaptain(c)), Color(c.club.primary), Color(c.club.secondary), p.number,
            Modifier
                .size(112.dp)
                .clip(PxShape)
                .background(C.Surface2),
        )
        Hspace(14.dp)
        Column(Modifier.weight(1f)) {
            Text(p.lastName.uppercase(), style = T.Display.copy(fontSize = 36.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Dorsal ${p.number} · ${p.position.label} · pie ${p.foot.label.lowercase()}", style = T.Small)
            Text(if (p.nickname.isNotBlank()) "${p.country} · \"${p.nickname}\"" else p.country, style = T.Small)
            Vspace(6.dp)
            Text("Media ${dec(p.overallExact, 1)}", style = T.Title.copy(color = C.Lime))
            val next = (p.overall + 1)
            Text("Siguiente: $next · confianza del DT ${c.trust.toInt()}", style = T.Small)
            Text("Fama: ${Fame.title(c.reputation)} (${c.reputation.toInt()})", style = T.Small.copy(color = C.Amber))
        }
    }
    Vspace(12.dp)
    CaptainCard(c)
    Vspace(16.dp)
    SectionLabel("Estilo de juego")
    Vspace(8.dp)
    PlayStyleCard(c)
    Vspace(12.dp)
    PersonalityCard(c)
    Vspace(16.dp)
    SectionLabel("Contrato")
    Vspace(8.dp)
    ContractPanel(c)
    Vspace(20.dp)
    SecondaryButton("Ver el tutorial", Modifier.fillMaxWidth(), onClick = vm::openTutorial)
    Vspace(8.dp)
    var langOpen by remember { mutableStateOf(false) }
    SecondaryButton("Ajustes", Modifier.fillMaxWidth()) { langOpen = true }
    if (langOpen) SettingsDialog(vm) { langOpen = false }
    Vspace(8.dp)
    SecondaryButton("Volver al menú", Modifier.fillMaxWidth(), onClick = vm::goBackToTitle)
}

@Composable
private fun AttributesPage(p: PlayerState) {
    val weights = OVERALL_WEIGHTS.getValue(p.position)
    Attr.entries.sortedByDescending { weights[it] ?: 0f }.forEach { a ->
        AttrRow(a, p.attr(a), (weights[a] ?: 0f) >= .14f)
    }
}

/**
 * Las habilidades en una grilla de dos columnas (cada una ocupa una casilla chica) y el detalle de la elegida fijo abajo:
 * aunque se sumen muchas, la lista casi no se recorre. Al entrar se ve la que está más cerca de desbloquearse.
 */
@Composable
private fun ColumnScope.SkillsPage(p: PlayerState) {
    val all = Skill.entries
    var picked by remember { mutableStateOf<Skill?>(null) }
    val shown = picked ?: Skills.next(p) ?: all.last()
    PageScroll {
        Text("Tienes ${all.count { Skills.isUnlocked(p, it) }} de ${all.size}", style = T.Small)
        Vspace(8.dp)
        all.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { sk -> SkillTile(sk, p, sk == shown, Modifier.weight(1f)) { picked = sk } }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
    val ok = Skills.isUnlocked(p, shown)
    Panel(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), padding = 12.dp) {
        Column {
            Text(shown.label + if (shown.passive) " · pasiva" else "", style = T.Title.copy(color = if (ok) C.Lime else C.Faint))
            Text(
                if (ok) shown.blurb else "Se desbloquea con ${shown.attr.label} ${shown.need}. Llevas ${p.attr(shown.attr).toInt()}.",
                style = T.Small.copy(color = if (ok) C.Muted else C.Faint),
            )
        }
    }
}

@Composable
private fun SkillTile(sk: Skill, p: PlayerState, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ok = Skills.isUnlocked(p, sk)
    Column(
        modifier
            .clip(PxShape)
            .background(C.Surface)
            .border(2.dp, if (selected) C.Lime else C.Surface2, PxShape)
            .tapClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(sk.label, style = T.Title.copy(fontSize = 23.sp, color = if (ok) C.Lime else C.Faint), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (ok) "✓" else "${sk.need}", style = T.Small.copy(color = if (ok) C.Lime else C.Faint))
            Hspace(6.dp)
            Text(sk.attr.label, style = T.Small.copy(color = C.Faint), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TraitsPage(vm: GameViewModel, p: PlayerState) {
    if (p.traits.isEmpty() && p.traitPoints == 0) {
        Text("Ganarás tu primer rasgo al llegar a media ${p.nextTraitAt}.", style = T.Body.copy(color = C.Muted))
    }
    p.traits.forEach { t ->
        Panel(Modifier.padding(bottom = 8.dp), padding = 12.dp) {
            Column {
                Text(t.label, style = T.Title.copy(color = C.Lime))
                Text(t.blurb, style = T.Small)
            }
        }
    }
    if (p.traitPoints > 0) {
        Text("Tienes ${p.traitPoints} rasgo${if (p.traitPoints > 1) "s" else ""} para elegir", style = T.Title.copy(color = C.Amber))
        Vspace(8.dp)
        Trait.entries.filter { it !in p.traits }.forEach { t ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(PxShape)
                    .background(C.Surface)
                    .border(1.dp, C.Amber, PxShape)
                    .tapClickable { vm.pickTrait(t) }
                    .padding(12.dp),
            ) {
                Text(t.label, style = T.Title)
                Text(t.blurb, style = T.Small)
            }
        }
    } else if (p.traits.isNotEmpty() && p.nextTraitAt <= 85) {
        Text("Siguiente rasgo: media ${p.nextTraitAt}.", style = T.Small)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookPage(vm: GameViewModel, c: Career) {
    val p = c.player
    // El retrato se ve acá mismo para ver el cambio al instante.
    PlayerPortrait(
        p.look.copy(armband = Captaincy.isCaptain(c)), Color(c.club.primary), Color(c.club.secondary), p.number,
        Modifier
            .size(112.dp)
            .clip(PxShape)
            .background(C.Surface2),
    )
    Vspace(12.dp)
    LookEditor(p.look, c.club.primary, c.club.secondary) { vm.setLook(it) }
    Vspace(16.dp)
    SectionLabel("Número de camiseta")
    Vspace(8.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(7, 8, 9, 10, 11, 14, 19, 21, 22, 30, 77, 99, p.number).distinct().forEach { n ->
            SelectChip("$n", n == p.number) { vm.setNumber(n) }
        }
    }
}

@Composable
internal fun AttrRow(a: Attr, value: Float, key: Boolean) {
    val whole = value.toInt()
    val frac = value - whole
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(a.label, style = T.Body.copy(color = if (key) C.Text else C.Muted), modifier = Modifier.width(92.dp))
        Text("$whole", style = T.Title.copy(color = if (key) C.Lime else C.Text), modifier = Modifier.width(34.dp))
        Box(Modifier.weight(1f).height(10.dp).clip(PxShape).background(C.Surface2)) {
            Box(Modifier.fillMaxWidth((value / 99f).coerceIn(0f, 1f)).height(10.dp).clip(PxShape).background(if (key) C.LimeDim else C.Line))
        }
        Hspace(10.dp)
        Text("+${dec(frac)}", style = T.Small.copy(fontSize = 16.sp), modifier = Modifier.width(36.dp))
    }
}

// ---------------------------------------------------------------- LIGA

/** Una franja de una tabla: los puestos, qué significan y su color. */
internal data class TableZone(val ranks: IntRange, val name: String, val color: Color)

/**
 * Las franjas de la tabla de una liga: copas internacionales (en primera de una liga real), campeón, ascenso y
 * descenso. [torneo] 0 o 1 es la tabla del Apertura o del Clausura (ahí solo cuenta el campeón); -1, la de la temporada.
 */
internal fun tableZones(c: Career, tier: Int, torneo: Int, size: Int): List<TableZone> {
    val out = ArrayList<TableZone>()
    val real = c.realWorld
    if (torneo >= 0) return listOf(TableZone(1..1, "Campeón del ${if (torneo == 0) "Apertura" else "Clausura"}", C.Amber))
    if (tier == 3 && real != null) {
        val colors = listOf(C.Lime, C.Sky, C.Amber)
        com.goalfromme.engine.Competitions.zones(real).forEach { z ->
            val r = z.ranks.first..minOf(z.ranks.last, size)
            if (!r.isEmpty()) out += TableZone(r, z.name, colors.getOrElse(z.level) { C.Muted })
        }
    } else if (tier == 3) out += TableZone(1..1, "Campeón", C.Amber)
    // Ascenso: los primeros suben; descenso: los últimos bajan (cuántos depende de la liga, ver promotionSlots).
    val up = if (tier < 3) com.goalfromme.engine.CareerEngine.promotionSlots(c, tier) else 0
    if (up > 0) out += TableZone(1..minOf(up, size), "Ascenso", C.Lime)
    val down = if (tier > 0) com.goalfromme.engine.CareerEngine.promotionSlots(c, tier - 1) else 0
    if (down > 0 && size > down) out += TableZone(size - down + 1..size, "Descenso", C.Red)
    return out
}

/** El fondo de una fila con el color de su franja, apenas. */
internal fun zoneTint(base: Color, zone: TableZone?): Color =
    if (zone == null) base else androidx.compose.ui.graphics.lerp(base, zone.color, .16f)

/** Una rayita a la izquierda con el color de la franja. */
internal fun Modifier.zoneStripe(zone: TableZone?): Modifier = if (zone == null) this else drawBehind {
    drawRect(zone.color, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height))
}

/** Qué es cada color de la tabla. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ZoneLegend(zones: List<TableZone>) {
    if (zones.isEmpty()) return
    Vspace(6.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        zones.forEach { z ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(z.color))
                Hspace(5.dp)
                Text(z.name, style = T.Small.copy(fontSize = 14.sp))
            }
        }
    }
}

private fun sorted(rows: List<TableRow>) = rows.sortedWith(
    compareByDescending<TableRow> { it.points }.thenByDescending { it.diff }.thenByDescending { it.gf },
)

@Composable
internal fun LeagueTab(c: Career) {
    val lg = c.league
    val torneos = c.realWorld in CareerEngine.TORNEO_LEAGUES && c.club.tier == 3
    var view by remember { mutableStateOf(2) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(up(lg.name), style = T.Display.copy(fontSize = 34.sp))
        Text("Temporada ${c.season}", style = T.Small)
        Vspace(12.dp)
        CupsSection(c)
        if (torneos) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Apertura", "Clausura", "Anual").forEachIndexed { i, n -> SelectChip(n, view == i) { view = i } }
            }
            Vspace(10.dp)
        }
        val rows = when {
            !torneos || view == 2 -> lg.table
            view == 0 -> CareerEngine.torneoTable(lg, 1, 9)
            else -> CareerEngine.torneoTable(lg, 10, 18)
        }
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text("", style = T.Label, modifier = Modifier.width(26.dp))
            Text("CLUB", style = T.Label, modifier = Modifier.weight(1f))
            Text("PJ", style = T.Label, modifier = Modifier.width(30.dp))
            Text("DG", style = T.Label, modifier = Modifier.width(36.dp))
            Text("PTS", style = T.Label, modifier = Modifier.width(34.dp))
        }
        val zones = tableZones(c, lg.tier, if (torneos && view != 2) view else -1, rows.size)
        sorted(rows).forEachIndexed { i, row ->
            val mine = row.clubId == c.clubId
            val club = c.clubById(row.clubId)
            val zone = zones.firstOrNull { i + 1 in it.ranks }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 3.dp)
                    .clip(PxShape)
                    .background(zoneTint(if (mine) C.Surface2 else C.Surface, zone))
                    .zoneStripe(zone)
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${i + 1}",
                    style = T.Body.copy(color = zone?.color ?: C.Muted),
                    modifier = Modifier.width(26.dp),
                )
                Text(club.name, style = T.Body.copy(color = if (mine) C.Lime else C.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${row.played}", style = T.Body.copy(color = C.Muted), modifier = Modifier.width(30.dp))
                Text("${row.diff}", style = T.Body.copy(color = C.Muted), modifier = Modifier.width(36.dp))
                Text("${row.points}", style = T.Title, modifier = Modifier.width(34.dp))
            }
        }
        ZoneLegend(zones)
        Vspace(16.dp)
        val played = lg.rounds.indexOfLast { r -> r.any { it.played } }
        if (played >= 0) {
            SectionLabel("Última fecha (${played + 1})")
            Vspace(6.dp)
            lg.rounds[played].forEach { f ->
                val mine = f.home == c.clubId || f.away == c.clubId
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(c.clubById(f.home).name, style = T.Small.copy(color = if (mine) C.Lime else C.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("${f.homeGoals} - ${f.awayGoals}", style = T.Body, modifier = Modifier.padding(horizontal = 8.dp))
                    Text(c.clubById(f.away).name, style = T.Small.copy(color = if (mine) C.Lime else C.Text), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// ---------------------------------------------------------------- HISTORIA

@Composable
private fun StoryTab(c: Career) {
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
            TotalBox("Goles", "${all.sumOf { it.goals }}", Modifier.weight(1f))
            TotalBox("Asist.", "${all.sumOf { it.assists }}", Modifier.weight(1f))
            val apps = all.sumOf { it.apps }
            val sum = all.fold(0f) { a, s -> a + s.ratingSum }
            TotalBox("Nota", if (apps > 0) dec(sum / apps, 1) else "–", Modifier.weight(1f))
        }
        Vspace(18.dp)
        SectionLabel("Temporadas")
        Vspace(6.dp)
        all.asReversed().forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("T${s.season}", style = T.Body.copy(color = C.Muted), modifier = Modifier.width(36.dp))
                Text(s.clubName, style = T.Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${s.apps} PJ · ${s.goals} G · ${s.assists} A", style = T.Small)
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

@Composable
internal fun TotalBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(PxShape)
            .background(C.Surface)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = T.Display.copy(fontSize = 31.sp, color = C.Lime))
        Text(up(label), style = T.Label)
    }
}


/** La cinta de capitán no se elige: acá se ve si la tienes y qué falta para ganártela. */
@Composable
private fun CaptainCard(c: Career) {
    val captain = Captaincy.isCaptain(c)
    Panel {
      Column {
        Text(if (captain) "Capitán de ${c.club.name}" else "Cinta de capitán", style = T.Title.copy(color = if (captain) C.Amber else C.Text))
        Vspace(4.dp)
        when {
            captain -> {}
            c.loan != null || c.freeAgent -> Text("Sin cinta a préstamo ni sin club.", style = T.Small)
            else -> {
                Captaincy.requirements(c).forEach { r ->
                    Row {
                        val col = if (r.ok) C.Lime else C.Muted
                        Text(if (r.ok) "✔ " else "· ", style = T.Small.copy(color = col))
                        Text("${r.label}: ${r.have} / ${r.need}", style = T.Small.copy(color = col))
                    }
                }
            }
        }
      }
    }
}
