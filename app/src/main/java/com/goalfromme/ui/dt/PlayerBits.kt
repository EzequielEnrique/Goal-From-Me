package com.goalfromme.ui.dt

import com.goalfromme.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.engine.DtEngine
import com.goalfromme.model.DtPlayer
import com.goalfromme.model.Formation
import com.goalfromme.model.Mentality
import com.goalfromme.model.Pressing
import com.goalfromme.model.Spot
import com.goalfromme.model.Tactics

// ---------------------------------------------------------------- dorsal, media y energía

/** El dorsal: una camisetita de píxeles con el número adentro. */
@Composable
fun ShirtNumber(number: Int, size: Dp = 30.dp, color: Color = C.Lime, ink: Color = C.Ink) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val u = this.size.width / 10f
            // Mangas y cuerpo (10x10 celdas).
            drawRect(color, Offset(0f, u * 1), Size(u * 10, u * 3))
            drawRect(color, Offset(u * 2, u * 1), Size(u * 6, u * 9))
            drawRect(ink, Offset(u * 4, u * 1), Size(u * 2, u * 1))
        }
        Text("$number", style = T.Label.copy(fontSize = (size.value * .3f).sp, color = ink), modifier = Modifier.padding(top = size * .18f))
    }
}

/** La media del jugador (0..100), con su etiqueta para que no se confunda con otro número. */
@Composable
fun MediaBox(skill: Float, size: Dp = 40.dp, dim: Boolean = false) {
    Column(
        Modifier.width(size).clip(PxShape).background(C.Surface2).padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${skill.toInt()}", style = T.Title.copy(fontSize = (size.value * .45f).sp, lineHeight = (size.value * .5f).sp, color = if (dim) C.Faint else C.Lime))
        Text("MEDIA", style = T.Label.copy(fontSize = 6.sp, color = C.Muted))
    }
}

/** Barra de energía de 10 segmentos: verde entera, ámbar cansada, roja fundida. */
@Composable
fun EnergyBar(energy: Float, modifier: Modifier = Modifier, height: Dp = 5.dp) {
    Canvas(modifier.height(height)) {
        val n = 10
        val gap = 1.dp.toPx()
        val seg = (size.width - gap * (n - 1)) / n
        val on = ((energy / 100f).coerceIn(0f, 1f) * n + .5f).toInt()
        val col = energyColor(energy)
        for (i in 0 until n) drawRect(if (i < on) col else C.Surface2, Offset(i * (seg + gap), 0f), Size(seg, size.height))
    }
}

/** La energía con número, barra y etiqueta: para las listas. */
@Composable
fun EnergyBlock(energy: Float, width: Dp = 58.dp) {
    Column(Modifier.width(width), horizontalAlignment = Alignment.End) {
        Text("${energy.toInt()}", style = T.Title.copy(fontSize = 18.sp, lineHeight = 19.sp, color = energyColor(energy)))
        Vspace(1.dp)
        EnergyBar(energy, Modifier.fillMaxWidth())
        Vspace(4.dp)
        Text("ENERGÍA", style = T.Label.copy(fontSize = 6.sp, lineHeight = 7.sp, color = C.Muted))
    }
}

/** "Arqueros", "Defensores"…: el título de cada puesto en las listas. */
private val LINE_PLURALS = listOf("Arqueros", "Defensores", "Mediocampistas", "Delanteros")
fun linePlural(line: Int): String = LINE_PLURALS[line.coerceIn(0, 3)]

/**
 * El separador de un puesto en una lista de jugadores: el nombre del puesto y una raya, con aire arriba para que cada
 * grupo se distinga de un vistazo. [note] va al lado en verde (por ejemplo "misma posición").
 */
@Composable
fun LineHeader(line: Int, note: String? = null, first: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(top = if (first) 2.dp else 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(linePlural(line), style = T.Label.copy(color = C.Muted))
        if (note != null) {
            Hspace(8.dp)
            Text(note, style = T.Small.copy(fontSize = 14.sp, color = C.Lime))
        }
        Hspace(8.dp)
        Box(Modifier.weight(1f).height(1.dp).background(C.Line))
    }
}

/** Qué es cada número. Va arriba de la cancha y de las listas de jugadores. */
@Composable
fun PlayerLegend() {
    Row(
        Modifier.fillMaxWidth().clip(PxShape).background(C.Surface).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ShirtNumber(9, 22.dp)
        Text("dorsal", style = T.Small.copy(fontSize = 14.sp))
        Hspace(4.dp)
        Text("72", style = T.Title.copy(fontSize = 16.sp, color = C.Lime))
        Text("media (0-100)", style = T.Small.copy(fontSize = 14.sp))
        Hspace(4.dp)
        EnergyBar(80f, Modifier.width(26.dp))
        Text("energía", style = T.Small.copy(fontSize = 14.sp))
    }
}

// ---------------------------------------------------------------- táctica

/** Un plan armado: formación, mentalidad y presión de una sola vez. */
data class TacticPreset(val label: String, val blurb: String, val tactics: Tactics)

val TACTIC_PRESETS = listOf(
    TacticPreset("Equilibrio", "4-4-2, equilibrada, presión media.", Tactics(Formation.F442, Mentality.EQUILIBRADA, Pressing.MEDIA)),
    TacticPreset("Dominar el medio", "4-2-3-1, equilibrada, presión media.", Tactics(Formation.F4231, Mentality.EQUILIBRADA, Pressing.MEDIA)),
    TacticPreset("Contragolpe", "4-3-3, defensiva, presión baja.", Tactics(Formation.F433, Mentality.DEFENSIVA, Pressing.BAJA)),
    TacticPreset("Cerrar el partido", "5-4-1, defensiva, presión baja.", Tactics(Formation.F541, Mentality.DEFENSIVA, Pressing.BAJA)),
    TacticPreset("Ir a buscarlo", "3-4-3, ofensiva, presión alta.", Tactics(Formation.F343, Mentality.OFENSIVA, Pressing.ALTA)),
)

/** "ATA +3 · DEF −2": lo que cambia frente a la táctica de ahora. */
@Composable
private fun DeltaLine(now: DtEngine.Strength, then: DtEngine.Strength, selected: Boolean) {
    if (selected) {
        Text("Elegida", style = T.Small.copy(fontSize = 13.sp, color = C.Lime))
        return
    }
    val da = (then.att - now.att).let { kotlin.math.round(it).toInt() }
    val dd = (then.def - now.def).let { kotlin.math.round(it).toInt() }
    Row {
        Text("ATA ${sign(da)}", style = T.Small.copy(fontSize = 13.sp, color = deltaColor(da)))
        Hspace(6.dp)
        Text("DEF ${sign(dd)}", style = T.Small.copy(fontSize = 13.sp, color = deltaColor(dd)))
    }
}

private fun sign(v: Int) = if (v > 0) "+$v" else if (v < 0) "−${-v}" else "="
private fun deltaColor(v: Int) = if (v > 0) C.Lime else if (v < 0) C.Red else C.Muted

/** La formación dibujada en una canchita: un punto por jugador. */
@Composable
fun MiniFormation(t: Tactics, modifier: Modifier = Modifier, dot: Color = C.Lime) {
    val slots = t.slots()
    Canvas(modifier) {
        drawRect(Color(0xFF1E7A3A), Offset.Zero, size)
        drawRect(Color(0x66F6F2E2), Offset(0f, size.height / 2f), Size(size.width, 1.5f))
        val d = size.minDimension * .12f
        for (s in slots) drawRect(dot, Offset(s.x * size.width - d / 2f, s.y * size.height - d / 2f), Size(d, d))
    }
}

/** Energía que gasta un jugador de campo en un partido entero con esa táctica. */
@Composable
private fun EnergyCost(t: Tactics, color: Color = C.Amber) {
    Text("−${DtEngine.matchEnergyCost(t)} energía", style = T.Small.copy(fontSize = 13.sp, color = color))
}

/**
 * Elegir la táctica: planes rápidos, formación (con su dibujo), mentalidad y presión. Cada opción dice cuánto cambia el
 * ataque y la defensa de tu once frente a lo que está elegido ahora ([preview] calcula la fuerza con otra táctica) y
 * cuánta energía gasta por partido. [board] es la pizarra para armar una táctica propia (no está en pleno partido).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TacticsEditor(
    current: Tactics,
    preview: (Tactics) -> DtEngine.Strength,
    board: (@Composable () -> Unit)? = null,
    onChange: (Tactics) -> Unit,
) {
    val now = preview(current)
    Panel(padding = 12.dp) {
        Column {
            Text("${current.label} · ${current.mentality.label.lowercase()} · presión ${current.pressing.label.lowercase()}", style = T.Title.copy(color = C.Lime))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ataque ${now.att.toInt()}", style = T.Body)
                Text("Defensa ${now.def.toInt()}", style = T.Body)
                Text("Energía por partido −${DtEngine.matchEnergyCost(current)}", style = T.Body.copy(color = C.Amber))
            }
        }
    }
    Vspace(12.dp)
    SectionLabel("Planes rápidos")
    Vspace(6.dp)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TACTIC_PRESETS.forEach { p -> SelectChip(p.label, current == p.tactics) { onChange(p.tactics) } }
    }
    TACTIC_PRESETS.firstOrNull { it.tactics == current }?.let { Text(it.blurb, style = T.Small) }
    Vspace(14.dp)
    SectionLabel("Formación")
    Vspace(6.dp)
    Formation.entries.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { f ->
                val sel = !current.custom && current.formation == f
                val t = current.copy(formation = f, spots = emptyList())
                Column(
                    Modifier
                        .weight(1f)
                        .clip(PxShape)
                        .background(if (sel) C.Surface2 else C.Surface)
                        .border(2.dp, if (sel) C.Lime else C.Line, PxShape)
                        .tapClickable { onChange(t) }
                        .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MiniFormation(t, Modifier.fillMaxWidth().height(54.dp), dot = if (sel) C.Lime else C.Text)
                    Vspace(4.dp)
                    Text(f.label, style = T.Title.copy(fontSize = 17.sp, color = if (sel) C.Lime else C.Text), maxLines = 1)
                    DeltaLine(now, preview(t), sel)
                }
            }
            repeat(3 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
    if (!current.custom) Text(current.formation.blurb, style = T.Small)
    if (board != null) {
        Vspace(14.dp)
        SectionLabel("Pizarra")
        Vspace(6.dp)
        board()
    }
    Vspace(14.dp)
    SectionLabel("Mentalidad")
    Vspace(6.dp)
    OptionRow(Mentality.entries, { it == current.mentality }, { it.label }, { now to preview(current.copy(mentality = it)) }, cost = { current.copy(mentality = it) }) { onChange(current.copy(mentality = it)) }
    Text(current.mentality.blurb, style = T.Small)
    Vspace(14.dp)
    SectionLabel("Presión")
    Vspace(6.dp)
    OptionRow(Pressing.entries, { it == current.pressing }, { it.label }, { now to preview(current.copy(pressing = it)) }, cost = { current.copy(pressing = it) }) { onChange(current.copy(pressing = it)) }
    Text(current.pressing.blurb, style = T.Small)
}

@Composable
private fun <E> OptionRow(
    items: List<E>,
    selected: (E) -> Boolean,
    label: (E) -> String,
    strengths: (E) -> Pair<DtEngine.Strength, DtEngine.Strength>,
    cost: (E) -> Tactics,
    onPick: (E) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { e ->
            val sel = selected(e)
            val (a, b) = strengths(e)
            Column(
                Modifier
                    .weight(1f)
                    .clip(PxShape)
                    .background(if (sel) C.Surface2 else C.Surface)
                    .border(2.dp, if (sel) C.Lime else C.Line, PxShape)
                    .tapClickable { onPick(e) }
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(label(e), style = T.Title.copy(fontSize = 18.sp, color = if (sel) C.Lime else C.Text))
                DeltaLine(a, b, sel)
                EnergyCost(cost(e), color = if (sel) C.Amber else C.Faint)
            }
        }
    }
}

/**
 * La pizarra: los diez titulares de campo sobre la cancha, cada uno se arrastra adonde quieras. La altura decide la
 * línea (las franjas marcan defensa, medio y ataque) y al soltar queda guardada como táctica propia.
 */
@Composable
fun TacticsBoard(
    tactics: Tactics,
    keeper: DtPlayer?,
    field: List<DtPlayer>,
    onLayout: (List<Pair<String, Spot>>) -> Unit,
    onReset: () -> Unit,
) {
    val slots = tactics.slots().drop(1)
    // Posiciones mientras arrastras: arrancan donde está cada uno y se guardan al soltar.
    val pos = remember(tactics, field.map { it.name }) {
        mutableStateMapOf<String, Spot>().apply { field.forEachIndexed { i, p -> put(p.name, slots.getOrElse(i) { Spot(.5f, .5f) }) } }
    }
    val shape = listOf(1, 2, 3).map { l -> pos.values.count { it.line == l } }
    fun commit() = onLayout(field.map { it.name to (pos[it.name] ?: Spot(.5f, .5f)) })
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("${shape[0]}-${shape[1]}-${shape[2]}", style = T.Title.copy(color = if (tactics.custom) C.Lime else C.Text), modifier = Modifier.weight(1f))
        SecondaryButton("Desde cero") {
            // Todos al medio, en dos filas que no se tapan: de ahí los llevas adonde quieras.
            field.forEachIndexed { i, p -> pos[p.name] = Spot((i % 5 + 1f) / 6f, if (i < 5) .39f else .55f) }
            commit()
        }
        if (tactics.custom) {
            Hspace(8.dp)
            SecondaryButton(tactics.formation.label, onClick = onReset)
        }
    }
    Vspace(6.dp)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(360.dp)
            .clip(PxShape)
            .background(Color(0xFF1E7A3A)),
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Canvas(Modifier.fillMaxSize()) {
            val line = Color(0xCCF6F2E2)
            for (i in 0 until 6) if (i % 2 == 0) drawRect(Color(0xFF176330), Offset(0f, h * i / 6f), Size(w, h / 6f))
            drawRect(line, Offset(w * .04f, h * .03f), Size(w * .92f, h * .94f), style = Stroke(3f))
            drawRect(line, Offset(w * .3f, h * .03f), Size(w * .4f, h * .12f), style = Stroke(3f))
            drawRect(line, Offset(w * .3f, h * .85f), Size(w * .4f, h * .12f), style = Stroke(3f))
            // Las dos fronteras entre líneas, punteadas.
            for (y in listOf(Tactics.ATT_UNTIL, Tactics.DEF_FROM)) {
                var x = w * .04f
                while (x < w * .96f) { drawRect(Color(0x99FFE45C), Offset(x, h * y - 1f), Size(10f, 3f)); x += 18f }
            }
        }
        Text("ATAQUE", style = T.Label.copy(fontSize = 7.sp, color = Color(0xCCFFE45C)), modifier = Modifier.padding(start = 8.dp, top = 8.dp))
        Text("MEDIO", style = T.Label.copy(fontSize = 7.sp, color = Color(0xCCFFE45C)), modifier = Modifier.offset { IntOffset((w * .03f).roundToInt(), (h * (Tactics.ATT_UNTIL + .02f)).roundToInt()) })
        Text("DEFENSA", style = T.Label.copy(fontSize = 7.sp, color = Color(0xCCFFE45C)), modifier = Modifier.offset { IntOffset((w * .03f).roundToInt(), (h * (Tactics.DEF_FROM + .02f)).roundToInt()) })
        val box = 58.dp
        val boxPx = with(LocalDensity.current) { box.toPx() }
        // El arquero no se mueve.
        keeper?.let { gk -> BoardTile(gk, .5f * w - boxPx / 2f, .9f * h - boxPx / 2f, box, fixed = true) }
        field.forEach { p ->
            val s = pos[p.name] ?: return@forEach
            key(p.name) {
                BoardTile(
                    p, s.x * w - boxPx / 2f, s.y * h - boxPx / 2f, box,
                    // [pos] va en las claves: al guardar se arma un mapa nuevo y el gesto tiene que usar ese, no el
                    // de antes (si no, el siguiente arrastre vuelve a guardar las posiciones viejas).
                    Modifier.pointerInput(p.name, w, h, pos) {
                        detectDragGestures(onDragEnd = { commit() }, onDragCancel = { commit() }) { change, drag ->
                            change.consume()
                            val cur = pos[p.name] ?: return@detectDragGestures
                            pos[p.name] = Spot((cur.x + drag.x / w).coerceIn(.06f, .94f), (cur.y + drag.y / h).coerceIn(.1f, .8f))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun BoardTile(p: DtPlayer, x: Float, y: Float, box: Dp, modifier: Modifier = Modifier, fixed: Boolean = false) {
    Column(
        Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .width(box)
            .clip(PxShape)
            .background(Color(0xE607130E))
            .border(2.dp, if (fixed) C.Line else C.Lime, PxShape)
            .then(modifier)
            .padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ShirtNumber(p.number, 18.dp)
        Text(p.short, style = T.Small.copy(fontSize = 13.sp, lineHeight = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Text(DtPlayer.LINE_SHORT[p.line], style = T.Label.copy(fontSize = 6.sp, color = C.Muted))
    }
}
