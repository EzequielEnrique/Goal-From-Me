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
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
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
import com.goalfromme.model.Formation
import com.goalfromme.model.Mentality
import com.goalfromme.model.Pressing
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
        EnergyBar(energy, Modifier.fillMaxWidth())
        Text("ENERGÍA", style = T.Label.copy(fontSize = 6.sp, color = C.Muted))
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
    TacticPreset("Equilibrio", "4-4-2, equilibrada, presión media. Lo de siempre.", Tactics(Formation.F442, Mentality.EQUILIBRADA, Pressing.MEDIA)),
    TacticPreset("Dominar el medio", "4-2-3-1 y presión media: la pelota es tuya.", Tactics(Formation.F4231, Mentality.EQUILIBRADA, Pressing.MEDIA)),
    TacticPreset("Contragolpe", "4-3-3 defensivo, presión baja: esperar y salir rápido.", Tactics(Formation.F433, Mentality.DEFENSIVA, Pressing.BAJA)),
    TacticPreset("Cerrar el partido", "5-3-2 defensivo, presión baja: para cuidar un resultado.", Tactics(Formation.F532, Mentality.DEFENSIVA, Pressing.BAJA)),
    TacticPreset("Ir a buscarlo", "3-4-3 ofensivo, presión alta: cuando hace falta un gol.", Tactics(Formation.F343, Mentality.OFENSIVA, Pressing.ALTA)),
)

/** Cuánto cansa cada presión, en palabras. */
private fun fatigueLabel(p: Pressing) = when (p) {
    Pressing.BAJA -> "Cansa poco"
    Pressing.MEDIA -> "Cansa normal"
    Pressing.ALTA -> "Cansa mucho"
}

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
        Text(" · ", style = T.Small.copy(fontSize = 13.sp, color = C.Faint))
        Text("DEF ${sign(dd)}", style = T.Small.copy(fontSize = 13.sp, color = deltaColor(dd)))
    }
}

private fun sign(v: Int) = if (v > 0) "+$v" else if (v < 0) "−${-v}" else "="
private fun deltaColor(v: Int) = if (v > 0) C.Lime else if (v < 0) C.Red else C.Muted

/** La formación dibujada en una canchita: un punto por jugador. */
@Composable
fun MiniFormation(f: Formation, modifier: Modifier = Modifier, dot: Color = C.Lime) {
    val slots = formationSlots(f)
    Canvas(modifier) {
        drawRect(Color(0xFF1E7A3A), Offset.Zero, size)
        drawRect(Color(0x66F6F2E2), Offset(0f, size.height / 2f), Size(size.width, 1.5f))
        val d = size.minDimension * .12f
        for ((u, v) in slots) drawRect(dot, Offset(u * size.width - d / 2f, v * size.height - d / 2f), Size(d, d))
    }
}

/**
 * Elegir la táctica: planes rápidos, formación (con su dibujo), mentalidad y presión. Cada opción dice cuánto cambia el
 * ataque y la defensa de tu once frente a lo que está elegido ahora ([preview] calcula la fuerza con otra táctica).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TacticsEditor(current: Tactics, preview: (Tactics) -> DtEngine.Strength, onChange: (Tactics) -> Unit) {
    val now = preview(current)
    Panel(padding = 12.dp) {
        Column {
            Text("${current.formation.label} · ${current.mentality.label.lowercase()} · presión ${current.pressing.label.lowercase()}", style = T.Title.copy(color = C.Lime))
            Text("Con esta táctica tu once ataca ${now.att.toInt()} y defiende ${now.def.toInt()}.", style = T.Small)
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
                val sel = current.formation == f
                Column(
                    Modifier
                        .weight(1f)
                        .clip(PxShape)
                        .background(if (sel) C.Surface2 else C.Surface)
                        .border(2.dp, if (sel) C.Lime else C.Line, PxShape)
                        .tapClickable { onChange(current.copy(formation = f)) }
                        .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MiniFormation(f, Modifier.fillMaxWidth().height(54.dp), dot = if (sel) C.Lime else C.Text)
                    Vspace(4.dp)
                    Text(f.label, style = T.Title.copy(fontSize = 18.sp, color = if (sel) C.Lime else C.Text))
                    DeltaLine(now, preview(current.copy(formation = f)), sel)
                }
            }
            repeat(3 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
    Text(current.formation.blurb, style = T.Small)
    Vspace(14.dp)
    SectionLabel("Mentalidad")
    Vspace(6.dp)
    OptionRow(Mentality.entries, { it == current.mentality }, { it.label }, { now to preview(current.copy(mentality = it)) }) { onChange(current.copy(mentality = it)) }
    Text(current.mentality.blurb, style = T.Small)
    Vspace(14.dp)
    SectionLabel("Presión")
    Vspace(6.dp)
    OptionRow(Pressing.entries, { it == current.pressing }, { it.label }, { now to preview(current.copy(pressing = it)) }, extra = { fatigueLabel(it) }) { onChange(current.copy(pressing = it)) }
    Text(current.pressing.blurb, style = T.Small)
}

@Composable
private fun <E> OptionRow(
    items: List<E>,
    selected: (E) -> Boolean,
    label: (E) -> String,
    strengths: (E) -> Pair<DtEngine.Strength, DtEngine.Strength>,
    extra: ((E) -> String)? = null,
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
                extra?.let { Text(it(e), style = T.Small.copy(fontSize = 13.sp, color = C.Faint)) }
            }
        }
    }
}
