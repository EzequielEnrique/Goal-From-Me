package com.goalfromme.ui.dt

import com.goalfromme.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.goalfromme.GameViewModel
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.Economy
import com.goalfromme.engine.MarketPlayer
import com.goalfromme.engine.Negotiation
import com.goalfromme.engine.PlayerCards
import com.goalfromme.engine.Proposal
import com.goalfromme.engine.RolePromise
import com.goalfromme.engine.TalkOutcome
import com.goalfromme.model.Career
import com.goalfromme.model.DtPlayer
import com.goalfromme.ui.hub.SigningOverlay

private val FEE_PCT = listOf(80, 90, 100, 110)
private val WAGE_PCT = listOf(85, 100, 115, 130)
private val BONUS_PCT = listOf(0, 5, 10)

/**
 * La mesa de negociación por un jugador del mercado: eliges cuánto le ofreces al club por el pase, el sueldo, los años,
 * la prima y el rol, y presentas la oferta. El club y el jugador contestan con su "temperatura"; tienes tres intentos
 * por ventana. Con ojeador ves lo que pesa a favor y en contra antes de ofrecer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NegotiationDialog(vm: GameViewModel, c: Career, m: MarketPlayer, onClose: () -> Unit) {
    val dt = c.dt ?: return
    val talk = Negotiation.talk(c, m)
    val from = c.clubs.firstOrNull { it.id == m.fromClubId }
    var feeI by remember { mutableIntStateOf(2) }
    var wageI by remember { mutableIntStateOf(1) }
    var years by remember { mutableIntStateOf(Negotiation.idealYears(m.age)) }
    var bonusI by remember { mutableIntStateOf(0) }
    var role by remember { mutableStateOf(RolePromise.ROTACION) }
    val fee = Economy.round10(talk.askFee * FEE_PCT[feeI] / 100.0)
    val wage = Economy.round10(talk.askWage * WAGE_PCT[wageI] / 100.0)
    val bonus = Economy.round10(fee * BONUS_PCT[bonusI] / 100.0)
    val proposal = Proposal(fee, wage, years, bonus, role)
    val blocker = Negotiation.blocker(c, m, proposal)
    val outcome = vm.talkOutcome
    val scout = DtEngine.hasStaff(c, "ojeador")
    val close = { vm.clearTalkOutcome(); onClose() }

    if (outcome is TalkOutcome.Signed) {
        SigningOverlay(player = m.name, club = c.club, kind = "Fichaje", onDone = close)
        return
    }
    Dialog(onDismissRequest = close) {
        Column(
            Modifier
                .clip(PxShape)
                .background(C.Surface)
                .border(3.dp, C.Amber, PxShape)
                .padding(16.dp),
        ) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                SectionLabel("Negociación")
                Text(m.name, style = T.Headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StarRow(PlayerCards.stars(m.skill), size = 14.dp)
                    Hspace(8.dp)
                    Text("${DtPlayer.LINE_SHORT[m.line.coerceIn(0, 3)]} · ${m.age} años" + if (m.country.isNotEmpty()) " · ${m.country}" else "", style = T.Small)
                }
                from?.let { Text("Su club: ${it.name}", style = T.Small) }
                Vspace(10.dp)

                // Lo que piden hoy y cómo viene la charla.
                Panel(padding = 10.dp) {
                    Column {
                        Row {
                            Column(Modifier.weight(1f)) {
                                SectionLabel("Pide el club")
                                Text(Economy.fmt(talk.askFee), style = T.Title.copy(color = C.Amber))
                            }
                            Column(Modifier.weight(1f)) {
                                SectionLabel("Pide el jugador")
                                Text("${Economy.fmt(talk.askWage)}/mes", style = T.Title.copy(color = C.Amber))
                            }
                        }
                        Vspace(6.dp)
                        Text("Intentos: ${talk.round} de ${Negotiation.MAX_ROUNDS}" + if (talk.closed) " · se cansaron" else "", style = T.Small.copy(color = if (talk.closed) C.Red else C.Muted))
                        if (talk.round > 0) {
                            Vspace(8.dp)
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Meter("Club: ${Negotiation.heatLabel(talk.clubHeat)}", talk.clubHeat, heatColor(talk.clubHeat), Modifier.weight(1f))
                                Meter("Jugador: ${Negotiation.heatLabel(talk.playerHeat)}", talk.playerHeat, heatColor(talk.playerHeat), Modifier.weight(1f))
                            }
                            if (talk.reply.isNotEmpty()) {
                                Vspace(8.dp)
                                Text(talk.reply, style = T.Body.copy(color = C.Text))
                            }
                            (outcome as? TalkOutcome.Rejected)?.let { Text(it.hint, style = T.Small.copy(color = C.Sky)) }
                            (outcome as? TalkOutcome.WalkedAway)?.let { Text(it.text, style = T.Small.copy(color = C.Red)) }
                        }
                    }
                }
                Vspace(10.dp)

                // Lo que ve el ojeador.
                if (scout) {
                    SectionLabel("Lo que dice el ojeador")
                    Vspace(4.dp)
                    val factors = Negotiation.playerFactors(c, m).sortedByDescending { kotlin.math.abs(it.value) }.take(4)
                    factors.forEach { f ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                            Text(f.label, style = T.Small, modifier = Modifier.weight(1f))
                            Text(if (f.value >= 0f) "+${f.value.toInt()}" else "${f.value.toInt()}", style = T.Small.copy(color = if (f.value >= 0f) C.Lime else C.Red))
                        }
                    }
                    Vspace(10.dp)
                } else {
                    Text("Con un ojeador verías qué pesa a favor y en contra antes de ofrecer.", style = T.Small.copy(color = C.Faint))
                    Vspace(10.dp)
                }

                // La propuesta.
                SectionLabel("Pase al club")
                Vspace(4.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FEE_PCT.forEachIndexed { i, pct -> SelectChip("$pct%", feeI == i) { feeI = i } }
                }
                Text(Economy.fmt(fee), style = T.Body.copy(color = C.Lime))
                Vspace(8.dp)
                SectionLabel("Sueldo por mes")
                Vspace(4.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WAGE_PCT.forEachIndexed { i, pct -> SelectChip("$pct%", wageI == i) { wageI = i } }
                }
                Text(Economy.fmt(wage), style = T.Body.copy(color = C.Lime))
                Vspace(8.dp)
                SectionLabel("Años de contrato")
                Vspace(4.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..4).forEach { y -> SelectChip("$y", years == y) { years = y } }
                }
                Vspace(8.dp)
                SectionLabel("Prima de firma")
                Vspace(4.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BONUS_PCT.forEachIndexed { i, pct -> SelectChip(if (pct == 0) "Sin prima" else "$pct%", bonusI == i) { bonusI = i } }
                }
                if (bonus > 0) Text(Economy.fmt(bonus), style = T.Body.copy(color = C.Lime))
                Vspace(8.dp)
                SectionLabel("Rol")
                Vspace(4.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RolePromise.entries.forEach { r -> SelectChip(r.label, role == r) { role = r } }
                }
                Text(role.blurb, style = T.Small)
                Vspace(10.dp)
                Text("Sale del presupuesto: ${Economy.fmt(proposal.total)} · tienes ${Economy.fmt(dt.budget)}", style = T.Body)
                blocker?.let { Text(it, style = T.Small.copy(color = C.Red)) }
            }
            Vspace(10.dp)
            PrimaryButton(if (talk.round == 0) "Presentar la oferta" else "Mejorar la oferta", enabled = blocker == null && !talk.closed) {
                vm.dtOffer(m, proposal)
            }
            Vspace(8.dp)
            SecondaryButton("Cerrar", Modifier.fillMaxWidth(), onClick = close)
        }
    }
}

private fun heatColor(h: Float) = when {
    h >= Negotiation.YES -> C.Lime
    h >= 70f -> C.Amber
    h >= 40f -> C.Sky
    else -> C.Red
}

/** Un bloque con las reglas de la liga y la plata del club, para el mercado. */
@Composable
fun FinanceCard(c: Career) {
    val dt = c.dt ?: return
    val rules = com.goalfromme.engine.LeagueRulesBook.forCareer(c)
    val bill = com.goalfromme.engine.LeagueRulesBook.wageBill(dt.squad)
    val wageCap = com.goalfromme.engine.ClubFinance.wageCap(c, c.club)
    val spendCap = com.goalfromme.engine.ClubFinance.spendCap(c, c.club)
    val foreign = com.goalfromme.engine.LeagueRulesBook.foreignCount(c)
    Panel(padding = 12.dp) {
        Column {
            SectionLabel("Reglas de la ${c.league.name}")
            Vspace(6.dp)
            FinanceLine("Plantel", "${dt.squad.size} de ${rules.squadMax}", dt.squad.size >= rules.squadMax)
            FinanceLine("Extranjeros", if (rules.unlimitedForeign) "sin límite" else "$foreign de ${rules.maxForeign}" + if (rules.foreignByContinent) " (de fuera de Europa)" else "", !rules.unlimitedForeign && foreign >= rules.maxForeign)
            FinanceLine("Masa salarial", "${Economy.fmtShort(bill)} de ${Economy.fmtShort(wageCap)} por mes", bill > wageCap)
            FinanceLine("Gastado esta temporada", "${Economy.fmtShort(dt.spentThisSeason)} de ${Economy.fmtShort(spendCap)}", dt.spentThisSeason >= spendCap)
            Vspace(4.dp)
            Text(rules.moneyRule + ". Lo que vendes suma al presupuesto hasta el tope de gasto.", style = T.Small.copy(fontSize = 15.sp))
        }
    }
}

@Composable
private fun FinanceLine(a: String, b: String, warn: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(a, style = T.Body.copy(color = C.Muted), modifier = Modifier.weight(1f))
        Text(b, style = T.Body.copy(color = if (warn) C.Red else C.Text))
    }
}
