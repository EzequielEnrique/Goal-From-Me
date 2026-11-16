package com.goalfromme.ui.dt

import com.goalfromme.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.Economy
import com.goalfromme.engine.LeagueRulesBook
import com.goalfromme.engine.MarketPlayer
import com.goalfromme.engine.Negotiation
import com.goalfromme.engine.PlayerCards
import com.goalfromme.model.Career
import com.goalfromme.model.DtPlayer

/** Una estrella en píxeles (7x7). */
private val STAR = listOf(
    "...X...",
    "..XXX..",
    "XXXXXXX",
    ".XXXXX.",
    "..XXX..",
    ".XX.XX.",
    "X.....X",
)

/** Cinco estrellas: llenas, media (la mitad izquierda) o apagadas. [value] va de 0 a 5. */
@Composable
fun StarRow(value: Float, modifier: Modifier = Modifier, size: Dp = 16.dp, color: Color = C.Amber) {
    Canvas(modifier.width(size * 5 + 4.dp * 4).height(size)) {
        val u = size.toPx() / 7f
        val gap = 4.dp.toPx()
        for (s in 0 until 5) {
            val x0 = s * (size.toPx() + gap)
            val fill = (value - s).coerceIn(0f, 1f)
            STAR.forEachIndexed { y, row ->
                row.forEachIndexed { x, ch ->
                    if (ch != 'X') return@forEachIndexed
                    val on = fill >= 1f || (fill >= .5f && x <= 3)
                    drawRect(if (on) color else C.Surface2, Offset(x0 + x * u, y * u), Size(u + .5f, u + .5f))
                }
            }
        }
    }
}

/** La ficha de un jugador: estrellas, potencial, forma de jugar, rasgos y atributos. Con un botón de acción opcional. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerProfileDialog(
    name: String,
    line: Int,
    age: Int,
    skill: Float,
    subtitle: String?,
    priceLine: String?,
    energy: Float? = null,
    morale: Float? = null,
    /** Dorsal (solo los de tu plantel). */
    number: Int? = null,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null,
    onClose: () -> Unit,
) {
    val card = remember(name, line, age, skill) { PlayerCards.of(name, line, age, skill) }
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .clip(PxShape)
                .background(C.Surface)
                .border(3.dp, C.Lime, PxShape)
                .padding(16.dp),
        ) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (number != null) {
                        ShirtNumber(number, 40.dp)
                        Hspace(10.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(name, style = T.Headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${DtPlayer.LINE_LABELS[line.coerceIn(0, 3)]} · $age años · ${card.ageLabel}", style = T.Small)
                    }
                    Hspace(8.dp)
                    MediaBox(skill, 52.dp)
                }
                subtitle?.let { Text(it, style = T.Small) }
                Vspace(6.dp)
                Text(
                    "Media ${skill.toInt()}: lo bueno que es hoy, de 0 a 100." + if (number != null) " Usa la camiseta ${number}." else "",
                    style = T.Small.copy(color = C.Faint, fontSize = 15.sp),
                )
                Vspace(10.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SectionLabel("Nivel global")
                        Vspace(4.dp)
                        StarRow(card.stars, size = 20.dp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        SectionLabel("Potencial")
                        Vspace(4.dp)
                        StarRow(card.potential, size = 14.dp, color = C.Sky)
                    }
                }
                Text(
                    if (card.potential > card.stars) "Puede llegar más arriba si juega y entrena." else "Ya está en su techo.",
                    style = T.Small.copy(color = if (card.potential > card.stars) C.Sky else C.Muted),
                )
                Vspace(12.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(PxShape)
                        .background(C.Surface2)
                        .padding(10.dp),
                ) {
                    SectionLabel("Forma de jugar")
                    Text(card.style, style = T.Title.copy(color = C.Lime))
                    Text(card.styleBlurb, style = T.Small)
                }
                Vspace(10.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    card.traits.forEach { t ->
                        Text(
                            t,
                            style = T.Small.copy(color = C.Text),
                            modifier = Modifier.clip(PxShape).background(C.Bg).border(1.dp, C.Line, PxShape).padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                Vspace(12.dp)
                SectionLabel("Atributos")
                Vspace(4.dp)
                card.attrs.forEach { (label, v) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = T.Body, modifier = Modifier.weight(1f))
                        StarRow(v, size = 14.dp)
                    }
                }
                if (energy != null && morale != null) {
                    Vspace(12.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Meter("Energía", energy, energyColor(energy), Modifier.weight(1f))
                        Meter("Ánimo", morale, C.Amber, Modifier.weight(1f))
                    }
                }
                priceLine?.let {
                    Vspace(10.dp)
                    Text(it, style = T.Title.copy(color = C.Amber, fontSize = 22.sp))
                }
            }
            Vspace(10.dp)
            if (actionLabel != null && onAction != null) {
                PrimaryButton(actionLabel, enabled = actionEnabled) { onAction(); onClose() }
                Vspace(8.dp)
            }
            SecondaryButton("Cerrar", Modifier.fillMaxWidth(), onClick = onClose)
        }
    }
}

/** La ficha de un jugador del mercado, con el botón para sentarse a negociar. */
@Composable
fun MarketPlayerDialog(c: Career, m: MarketPlayer, onNegotiate: () -> Unit, onClose: () -> Unit) {
    if (c.dt == null) return
    val from = c.clubs.firstOrNull { it.id == m.fromClubId }
    val talk = Negotiation.talk(c, m)
    val blocker = Negotiation.blocker(c, m)
    val rules = LeagueRulesBook.forCareer(c)
    val foreign = LeagueRulesBook.isForeign(rules, c.club, m.country)
    PlayerProfileDialog(
        name = m.name, line = m.line, age = m.age, skill = m.skill,
        subtitle = buildString {
            if (m.country.isNotEmpty()) append(m.country).append(if (foreign) " (extranjero para tu liga)" else "").append(". ")
            from?.let { append("Juega en ${it.name}.") }
        }.trim().ifEmpty { null },
        priceLine = "Pide el club: ${Economy.fmt(talk.askFee)} · pide él: ${Economy.fmt(talk.askWage)} por mes" + (blocker?.let { "\n$it" } ?: ""),
        actionLabel = if (talk.closed) "Cortaron la negociación" else if (talk.round > 0) "Seguir negociando" else "Negociar el fichaje",
        actionEnabled = blocker == null && !talk.closed, onAction = onNegotiate, onClose = onClose,
    )
}

/** La ficha de un jugador de tu plantel; si se pasa [onSell], con el botón para venderlo. */
@Composable
fun SquadPlayerDialog(c: Career, p: DtPlayer, onSell: (() -> Unit)? = null, onClose: () -> Unit) {
    val dt = c.dt ?: return
    val canSell = DtEngine.windowOpen(c) && dt.squad.size > DtEngine.MIN_SQUAD
    val state = buildString {
        if (p.country.isNotEmpty()) append("${p.country}. ")
        if (p.wage > 0) append("Cobra ${Economy.fmt(p.wage)} por mes" + (if (p.contractEnd > 0) ", contrato hasta T${p.contractEnd}" else "") + ". ")
        if (p.injuryDays > 0) append("Lesionado: ${p.injuryDays} días. ")
        if (p.suspended) append("Suspendido para el próximo partido. ")
        if (p.apps > 0) append("${p.apps} partidos y ${p.goals} goles esta temporada.")
        if (p.youth) append(" Subió de tu cantera.")
    }.trim().ifEmpty { null }
    PlayerProfileDialog(
        name = p.name, line = p.line, age = p.age, skill = p.skill,
        subtitle = state,
        priceLine = if (onSell != null) "Se vende por ${Economy.fmt(DtEngine.sellPrice(p))}" else null,
        energy = p.energy, morale = p.morale, number = p.number,
        actionLabel = if (onSell != null) "Vender por ${Economy.fmt(DtEngine.sellPrice(p))}" else null,
        actionEnabled = canSell, onAction = onSell, onClose = onClose,
    )
}
