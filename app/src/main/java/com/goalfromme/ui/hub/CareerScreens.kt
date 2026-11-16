package com.goalfromme.ui.hub

import com.goalfromme.audio.Sfx
import com.goalfromme.audio.GameAudio
import com.goalfromme.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.goalfromme.GameViewModel
import com.goalfromme.engine.Contracts
import com.goalfromme.engine.Shop
import com.goalfromme.engine.ShopCat
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Contract
import com.goalfromme.model.CupRun
import com.goalfromme.model.PlayerState
import com.goalfromme.model.Palette
import com.goalfromme.model.TransferOffer
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val esLoc = Locale("es")
internal fun moneyText(v: Long) = com.goalfromme.engine.Economy.fmt(v)

// ------------------------------------------------------------------ hexágono de estadísticas

private val HEX_AXES = listOf(Attr.PACE, Attr.SHOOTING, Attr.PASSING, Attr.DRIBBLING, Attr.DEFENDING, Attr.PHYSICAL)

/** Radar de seis puntas con las estadísticas: la forma es tu estilo de juego. */
@Composable
fun StatHexagon(p: PlayerState, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = T.Label.copy(fontSize = 9.sp, color = C.Muted)
    val valueStyle = T.Label.copy(fontSize = 9.sp, color = C.Lime)
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = min(size.width, size.height) / 2f - 34.dp.toPx()
        fun pt(i: Int, k: Float): Offset {
            val a = -PI / 2 + i * PI / 3
            return Offset(cx + (cos(a) * r * k).toFloat(), cy + (sin(a) * r * k).toFloat())
        }
        fun poly(k: (Int) -> Float): Path = Path().also { path ->
            HEX_AXES.indices.forEach { i -> pt(i, k(i)).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
            path.close()
        }
        for (ring in listOf(.34f, .67f, 1f)) drawPath(poly { ring }, C.Line, style = Stroke(2.dp.toPx()))
        HEX_AXES.indices.forEach { i -> drawLine(C.Line, Offset(cx, cy), pt(i, 1f), 1.dp.toPx()) }
        val shape = poly { i -> (p.attr(HEX_AXES[i]) / 100f).coerceIn(.05f, 1f) }
        drawPath(shape, C.Lime.copy(alpha = .30f))
        drawPath(shape, C.Lime, style = Stroke(3.dp.toPx()))
        HEX_AXES.forEachIndexed { i, a ->
            val v = pt(i, (p.attr(a) / 100f).coerceIn(.05f, 1f))
            drawRect(C.Lime, Offset(v.x - 3.dp.toPx(), v.y - 3.dp.toPx()), Size(6.dp.toPx(), 6.dp.toPx()))
            val lp = pt(i, 1.24f)
            val name = measurer.measure(com.goalfromme.i18n.I18n.pixelSafe(com.goalfromme.i18n.I18n.tr(a.short)), labelStyle)
            val num = measurer.measure("${p.attr(a).toInt()}", valueStyle)
            drawText(name, topLeft = Offset(lp.x - name.size.width / 2f, lp.y - name.size.height))
            drawText(num, topLeft = Offset(lp.x - num.size.width / 2f, lp.y + 1.dp.toPx()))
        }
    }
}

@Composable
fun PlayStyleCard(c: Career) {
    val p = c.player
    val style = com.goalfromme.model.PlayStyle.of(p)
    val fit = style.fit(c.club.style)
    Panel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(up(style.label), style = T.Display.copy(fontSize = 34.sp, color = C.Lime))
            Text(style.blurb, style = T.Small, modifier = Modifier.padding(horizontal = 6.dp))
            StatHexagon(p, Modifier.fillMaxWidth().height(250.dp))
            Text(
                "Tu club juega ${c.club.style.label.lowercase()}: " + when {
                    fit > 0 -> "tu estilo encaja y el DT confía más rápido en ti."
                    fit < 0 -> "tu estilo choca con su idea: cuesta más ganar confianza."
                    else -> "tu estilo no cambia nada."
                },
                style = T.Body.copy(color = if (fit > 0) C.Lime else if (fit < 0) C.Amber else C.Muted),
            )
            Text("Temple ${p.attr(Attr.COMPOSURE).toInt()} (no entra en el hexágono)", style = T.Small)
        }
    }
}

// ------------------------------------------------------------------ personalidad

/** Radar de siete puntas con los tonos que usas en la prensa: la forma es tu personalidad. */
@Composable
fun PersonaHeptagon(c: Career, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = T.Label.copy(fontSize = 8.sp, color = C.Muted)
    val shape = com.goalfromme.engine.Personality.shape(c)
    val axes = com.goalfromme.engine.Personality.ORDER
    val n = axes.size
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = min(size.width, size.height) / 2f - 30.dp.toPx()
        fun pt(i: Int, k: Float): Offset {
            val a = -PI / 2 + i * 2 * PI / n
            return Offset(cx + (cos(a) * r * k).toFloat(), cy + (sin(a) * r * k).toFloat())
        }
        fun poly(k: (Int) -> Float): Path = Path().also { path ->
            axes.indices.forEach { i -> pt(i, k(i)).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
            path.close()
        }
        for (ring in listOf(.34f, .67f, 1f)) drawPath(poly { ring }, C.Line, style = Stroke(2.dp.toPx()))
        axes.indices.forEach { i -> drawLine(C.Line, Offset(cx, cy), pt(i, 1f), 1.dp.toPx()) }
        if (com.goalfromme.engine.Personality.total(c) > 0) {
            val p = poly { i -> (shape[axes[i]] ?: 0f).coerceIn(.06f, 1f) }
            drawPath(p, C.Amber.copy(alpha = .30f))
            drawPath(p, C.Amber, style = Stroke(3.dp.toPx()))
        }
        axes.forEachIndexed { i, t ->
            val lp = pt(i, 1.2f)
            val name = measurer.measure(com.goalfromme.i18n.I18n.pixelSafe(com.goalfromme.i18n.I18n.tr(t.label).uppercase()), labelStyle)
            drawText(name, topLeft = Offset(lp.x - name.size.width / 2f, lp.y - name.size.height / 2f))
        }
    }
}

@Composable
fun PersonalityCard(c: Career) {
    val P = com.goalfromme.engine.Personality
    val dom = P.dominant(c)
    Panel {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            SectionLabel("Personalidad")
            Text(if (dom != null) up(P.title(dom)) else "SIN DEFINIR", style = T.Display.copy(fontSize = 34.sp, color = C.Amber))
            PersonaHeptagon(c, Modifier.fillMaxWidth().height(230.dp))
            if (dom != null) {
                Text(P.perk(dom, c.isManager), style = T.Body.copy(color = C.Lime))
            } else {
                Text("Respuestas en la prensa: ${P.total(c)} de ${P.MIN_ANSWERS}", style = T.Small)
            }
        }
    }
}

// ------------------------------------------------------------------ contrato

@Composable
fun ContractPanel(c: Career) {
    val k = c.contract
    val parent = c.clubById(k.clubId)
    val untilPay = c.daysToPayday
    var open by remember { mutableStateOf(false) }
    Panel {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ClubBadge(parent, 40.dp)
                Hspace(10.dp)
                Column(Modifier.weight(1f)) {
                    Text(parent.name, style = T.Title)
                    Text("Hasta la temporada ${k.endSeason}", style = T.Small, maxLines = 2)
                }
            }
            Vspace(8.dp)
            Text("${moneyText(k.monthlyWage)} por mes (12 pagos por temporada) · próximo pago en $untilPay días", style = T.Body)
            c.loan?.let { l ->
                Text("Cedido a ${c.club.name} hasta la temporada ${l.untilSeason}.", style = T.Body.copy(color = C.Amber))
            }
            Vspace(10.dp)
            SecondaryButton("Leer el contrato", Modifier.fillMaxWidth()) { open = true }
        }
    }
    if (open) ContractDialog(c, k, "Tu contrato", null, "Cerrar") { open = false }
}

@Composable
fun ContractDialog(c: Career, k: Contract, title: String, onSign: (() -> Unit)?, actionLabel: String, isOffer: Boolean = false, midSeason: Boolean = false, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .clip(PxShape)
                .background(C.Surface)
                .border(3.dp, C.Lime, PxShape)
                .padding(16.dp),
        ) {
            Text(up(title), style = T.Display.copy(fontSize = 30.sp, color = C.Lime))
            Text(c.clubById(k.clubId).name, style = T.Title)
            Vspace(8.dp)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                Contracts.clauses(c, k, isOffer, midSeason).forEach { (h, body) ->
                    Text(up(h), style = T.Label.copy(color = C.Amber))
                    Text(body, style = T.Body)
                    Vspace(8.dp)
                }
            }
            Vspace(6.dp)
            if (onSign != null) {
                PrimaryButton(actionLabel) { onSign(); onClose() }
                Vspace(8.dp)
                SecondaryButton("Cerrar", Modifier.fillMaxWidth(), onClick = onClose)
            } else {
                PrimaryButton(actionLabel, onClick = onClose)
            }
        }
    }
}

// ------------------------------------------------------------------ mercado: ofertas, renovación y cesiones

@Composable
fun OffersCard(vm: GameViewModel, c: Career) {
    val expiring = c.contract.endSeason <= c.season
    val hasLoan = c.pendingOffers.any { it.loan }
    var reading by remember { mutableStateOf<TransferOffer?>(null) }
    var signing by remember { mutableStateOf<TransferOffer?>(null) }
    val winter = c.pendingOffers.any { it.midSeason }
    Column {
        Text(
            when {
                c.freeAgent -> "TE RESCINDIERON"
                winter -> "MERCADO DE INVIERNO"
                expiring -> "TU CONTRATO VENCE"
                else -> "MERCADO DE PASES"
            },
            style = T.Display.copy(fontSize = 34.sp),
        )
        Text(
            when {
                c.freeAgent -> "${c.club.name} rescindió tu contrato a mitad de temporada. Tienes que elegir dónde sigues."
                winter && hasLoan -> "${c.club.name} quiere que juegues en otro lado lo que queda de la temporada."
                winter -> "Se abrió el mercado de invierno y hay clubes que te quieren ya."
                expiring -> "Se termina tu contrato con ${c.club.name}. Lee las propuestas con calma antes de firmar."
                hasLoan -> "${c.club.name} tiene algo para decirte sobre tu futuro."
                else -> "Terminó la temporada y te llamaron. Decide con calma."
            },
            style = T.Body.copy(color = C.Muted),
        )
        Vspace(12.dp)
        c.pendingOffers.forEach { o ->
            val club = c.clubById(o.clubId)
            Panel(Modifier.padding(bottom = 10.dp)) {
                Column {
                    Text(
                        when {
                            o.renewal -> "RENOVACIÓN"
                            o.loan -> "CESIÓN A PRÉSTAMO"
                            else -> "OFERTA"
                        },
                        style = T.Label.copy(color = C.Amber),
                    )
                    Vspace(6.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ClubBadge(club, 44.dp)
                        Hspace(12.dp)
                        Column(Modifier.weight(1f)) {
                            Text(club.name, style = T.Title)
                            Text(c.tierName(club.tier), style = T.Small)
                        }
                    }
                    Vspace(8.dp)
                    Text(o.pitch, style = T.Body)
                    if (o.midSeason) {
                        // Cómo está ese club hoy: tabla y copas (para no firmar a ciegas).
                        val snap = remember(o) { com.goalfromme.engine.CareerEngine.snapshot(c, o.clubId) }
                        if (snap.position > 0) Text("Hoy es ${snap.position}º de ${snap.clubs} en la ${snap.leagueName} (${snap.points} pts).", style = T.Small.copy(color = C.Sky))
                        snap.cups.forEach { run ->
                            Text(
                                when {
                                    run.champion -> "${run.name}: campeón"
                                    !run.alive -> "${run.name}: ya está eliminado"
                                    else -> "${run.name}: sigue en ${run.stageName.lowercase()}"
                                },
                                style = T.Small.copy(color = if (run.alive) C.Lime else C.Faint),
                            )
                        }
                    }
                    if (o.loan) {
                        Text("${o.role} · sigues cobrando ${moneyText(c.contract.monthlyWage)} por mes", style = T.Small)
                    } else {
                        Text("${o.role} · ${moneyText(o.contract.monthlyWage)} por mes · hasta T${o.contract.endSeason}", style = T.Small)
                        if (o.contract.signingBonus > 0) Text("Prima por firmar: ${moneyText(o.contract.signingBonus)}", style = T.Small.copy(color = C.Lime))
                    }
                    Vspace(10.dp)
                    if (!o.loan) {
                        SecondaryButton("Leer el contrato", Modifier.fillMaxWidth()) { reading = o }
                        Vspace(8.dp)
                    }
                    PrimaryButton(if (o.renewal) "Renovar" else if (o.loan) "Aceptar la cesión" else "Firmar") { signing = o }
                }
            }
        }
        if (!c.freeAgent) SecondaryButton(
            when {
                hasLoan -> "Rechazo la cesión y me quedo (el club se enoja)"
                winter -> "No me interesa, sigo en ${c.club.name}"
                expiring -> "No firmo (me quedo un año más igual)"
                else -> "Me quedo en ${c.club.name}"
            },
            Modifier.fillMaxWidth(),
            onClick = vm::declineOffers,
        )
    }
    reading?.let { o ->
        ContractDialog(
            c, o.contract, if (o.renewal) "Renovación" else "Oferta de contrato",
            onSign = { signing = o },
            actionLabel = if (o.renewal) "Renovar" else "Firmar",
            isOffer = true,
            midSeason = o.midSeason,
        ) { reading = null }
    }
    signing?.let { o ->
        SigningOverlay(
            player = c.player.fullName,
            club = c.clubById(o.clubId),
            kind = when { o.renewal -> "Renovación"; o.loan -> "Cesión a préstamo"; o.midSeason -> "Fichaje de invierno"; else -> "Contrato profesional" },
        ) { signing = null; vm.acceptOffer(o) }
    }
}

// ------------------------------------------------------------------ tienda

/**
 * La tienda muestra una sección por vez (Fama, Entrenamiento, Clínicas, Salud y Botines). Los botones de sección quedan
 * fijos arriba y solo la lista se mueve: aunque se sumen productos, nunca hay que recorrer toda la tienda.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShopTab(vm: GameViewModel, c: Career) {
    // null = los botines (que no son productos comunes: se compran y se visten).
    var page by remember { mutableStateOf<ShopCat?>(ShopCat.FAMA) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ShopCat.entries.forEach { cat -> SelectChip(cat.label, page == cat) { page = cat } }
                SelectChip("Botines", page == null) { page = null }
            }
            // La confirmación de la última compra queda a la vista aunque la lista esté scrolleada.
            vm.message?.takeIf { it.startsWith("Compraste") || it.startsWith("Alquilaste") }?.let {
                Vspace(8.dp)
                Text(it, style = T.Small.copy(color = C.Lime))
            }
        }
        // Al cambiar de sección la lista vuelve a empezar desde arriba.
        key(page) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                val cat = page
                if (cat == null) BootsSection(vm, c) else ShopSection(vm, c, cat)
                Vspace(14.dp)
                Text("Tienes ${moneyText(c.money)}", style = T.Small)
            }
        }
    }
}

/** Una sección de productos: primero lo que se puede comprar y, plegado aparte, lo que ya tienes. */
@Composable
private fun ShopSection(vm: GameViewModel, c: Career, cat: ShopCat) {
    val (available, mine) = Shop.section(c, cat)
    var showMine by remember(cat) { mutableStateOf(false) }
    if (available.isEmpty()) {
        Text("Ya tienes todo lo de esta sección.", style = T.Body.copy(color = C.Lime))
    }
    available.forEach { item ->
        if (item.rentable) RentableRow(vm, c, item)
        else ShopRow(item, have = false, can = c.money >= item.price) { GameAudio.play(Sfx.COIN, .8f, .85f); vm.buyItem(item.id) }
    }
    if (mine.isNotEmpty()) {
        Vspace(6.dp)
        Row(
            Modifier.fillMaxWidth().clip(PxShape).tapClickable { showMine = !showMine }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Ya comprado · ${mine.size}", style = T.Label, modifier = Modifier.weight(1f))
            Text(if (showMine) "Ocultar" else "Ver", style = T.Body.copy(color = C.Lime))
        }
        if (showMine) mine.forEach { item -> ShopRow(item, have = true, can = false) {} }
    }
}

@Composable
private fun ShopRow(item: com.goalfromme.engine.ShopItem, have: Boolean, can: Boolean, onBuy: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(PxShape)
            .background(C.Surface)
            .border(1.dp, if (can) C.Line else C.Surface2, PxShape)
            .tapClickable(enabled = can, onClick = onBuy)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(item.name, style = T.Title.copy(color = if (have) C.Lime else C.Text))
            Text(item.blurb, style = T.Small)
        }
        Hspace(8.dp)
        Text(
            when {
                have && item.perSeason -> "Esta temporada"
                have -> "Tuyo"
                else -> moneyText(item.price)
            },
            style = T.Body.copy(color = if (have) C.Lime else if (can) C.Text else C.Faint),
        )
    }
}

/**
 * Un producto que también se alquila: el nombre y lo que da arriba, y abajo dos botones con su precio, el del alquiler
 * (corto, barato) y el de siempre (caro). Si ya hay un alquiler en marcha dice cuántos días quedan.
 */
@Composable
private fun RentableRow(vm: GameViewModel, c: Career, item: com.goalfromme.engine.ShopItem) {
    val left = Shop.daysLeft(c, item.id)
    val canRent = Shop.canRent(c, item) && c.money >= item.rentPrice
    val canBuy = c.money >= item.price
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(PxShape)
            .background(C.Surface)
            .border(1.dp, if (canRent || canBuy) C.Line else C.Surface2, PxShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(item.name, style = T.Title)
        Text(item.blurb, style = T.Small)
        Text(item.rentBlurb, style = T.Small.copy(color = C.Sky))
        if (left > 0) {
            Vspace(2.dp)
            Text(if (left == 1) "Activo · queda 1 día" else "Activo · quedan $left días", style = T.Small.copy(color = C.Lime))
        }
        Vspace(8.dp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ShopButton(Shop.rentLabel(item, left > 0), moneyText(item.rentPrice), canRent, Modifier.weight(1f)) { GameAudio.play(Sfx.COIN, .8f, .85f); vm.rentItem(item.id) }
            ShopButton("Para siempre", moneyText(item.price), canBuy, Modifier.weight(1f)) { GameAudio.play(Sfx.COIN, .8f, .85f); vm.buyItem(item.id) }
        }
    }
}

@Composable
private fun ShopButton(label: String, price: String, can: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(PxShape)
            .background(C.Surface2)
            .border(1.dp, if (can) C.Line else C.Surface2, PxShape)
            .tapClickable(enabled = can, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(label, style = T.Small.copy(color = if (can) C.Text else C.Faint))
        Text(price, style = T.Body.copy(color = if (can) C.Lime else C.Faint))
    }
}

@Composable
private fun BootsSection(vm: GameViewModel, c: Career) {
    val p = c.player
    Palette.boots.forEachIndexed { i, b ->
        val owned = i in p.ownedBoots
        val equipped = p.look.boots == i
        val canBuy = c.money >= b.price
        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
                .clip(PxShape)
                .background(C.Surface)
                .tapClickable(enabled = owned || canBuy) { vm.buyOrEquipBoots(i) }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(38.dp).height(18.dp).clip(PxShape).background(androidx.compose.ui.graphics.Color(b.color)).border(1.dp, C.Line, PxShape))
            Hspace(12.dp)
            Text(b.name, style = T.Body, modifier = Modifier.weight(1f))
            Text(
                when {
                    equipped -> "Puestos"
                    owned -> "Usar"
                    else -> moneyText(b.price)
                },
                style = T.Body.copy(color = if (equipped) C.Lime else if (owned || canBuy) C.Text else C.Faint),
            )
        }
    }
}

// ------------------------------------------------------------------ copas

@Composable
fun CupsSection(c: Career) {
    if (c.cups.isEmpty()) return
    SectionLabel("Copas de la temporada")
    Vspace(8.dp)
    c.cups.forEach { run -> CupCard(c, run); Vspace(8.dp) }
    Vspace(8.dp)
}

private val DAY_NAMES = listOf("lunes", "martes", "miércoles", "jueves", "viernes", "sábado", "domingo")

@Composable
private fun CupCard(c: Career, run: CupRun) {
    Panel(padding = 12.dp) {
        Column {
            Text(run.name, style = T.Title.copy(color = if (run.continental) C.Sky else C.Lime))
            Vspace(6.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                run.stages.forEachIndexed { i, _ ->
                    val done = i < run.stage
                    val now = i == run.stage && run.alive
                    Box(
                        Modifier
                            .weight(1f)
                            .height(8.dp)
                            .background(
                                when {
                                    done -> C.Lime
                                    now -> C.Amber
                                    i == run.stage && !run.alive -> C.Red
                                    else -> C.Surface2
                                },
                            ),
                    )
                }
            }
            Vspace(6.dp)
            val text = when {
                run.champion -> "¡Campeón!"
                !run.alive -> run.note.ifBlank { "Eliminado." }
                else -> {
                    val opp = c.clubById(run.opps[run.stage])
                    "${run.stageName}: semana ${run.weeks[run.stage]} (${DAY_NAMES[run.dow]}) ante ${opp.name} · ${if (run.homes[run.stage]) "local" else "visitante"}"
                }
            }
            Text(text, style = T.Body.copy(color = if (run.champion) C.Amber else C.Text))
            if (run.groupMatches > 0 && run.table.isNotEmpty() && (run.inGroup || run.stage > 0)) {
                Vspace(8.dp)
                Row(Modifier.fillMaxWidth()) {
                    Text("GRUPO", style = T.Label, modifier = Modifier.weight(1f))
                    Text("PJ", style = T.Label, modifier = Modifier.width(30.dp))
                    Text("PTS", style = T.Label, modifier = Modifier.width(36.dp))
                }
                val pass = TableZone(1..2, "Pasan a octavos", C.Lime)
                run.table.sortedWith(compareByDescending<com.goalfromme.model.TableRow> { it.points }.thenByDescending { it.diff }.thenByDescending { it.gf }).forEachIndexed { i, r ->
                    val mine = r.clubId == c.clubId
                    val zone = pass.takeIf { i + 1 in it.ranks }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp)
                            .background(zoneTint(C.Surface, zone))
                            .zoneStripe(zone)
                            .padding(start = 8.dp, top = 2.dp, bottom = 2.dp),
                    ) {
                        Text(c.clubById(r.clubId).name, style = T.Small.copy(color = if (mine) C.Lime else C.Text), maxLines = 1, modifier = Modifier.weight(1f))
                        Text("${r.played}", style = T.Small, modifier = Modifier.width(30.dp))
                        Text("${r.points}", style = T.Body, modifier = Modifier.width(36.dp))
                    }
                }
                ZoneLegend(listOf(pass))
            }
        }
    }
}
