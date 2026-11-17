package com.goalfromme.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.R
import com.goalfromme.model.Appearance
import com.goalfromme.model.Club
import com.goalfromme.model.Palette
import androidx.compose.material3.Typography

object C {
    val Bg = Color(0xFF0A1F1C)
    val Surface = Color(0xFF123A34)
    val Surface2 = Color(0xFF1B5148)
    val Line = Color(0xFF2F8A74)
    val Ink = Color(0xFF05100E)
    val Lime = Color(0xFFD9F24A)
    val LimeDim = Color(0xFF8CA02C)
    val Amber = Color(0xFFFFC030)
    val Red = Color(0xFFE5484D)
    val Sky = Color(0xFF5CC8FF)
    val Text = Color(0xFFF6F2E2)
    val Muted = Color(0xFF9CC9B8)
    val Faint = Color(0xFF5F8F80)
}

/** Fuentes pixel: Jersey 10 (títulos), Jersey 15 (texto) y Press Start 2P (etiquetas). Todas con licencia OFL. */
val Jersey = FontFamily(Font(R.font.jersey10, FontWeight.Normal))
val Jersey15 = FontFamily(Font(R.font.jersey15, FontWeight.Normal))
val PressStart = FontFamily(Font(R.font.press_start_2p, FontWeight.Normal))

object T {
    val Display = TextStyle(fontFamily = Jersey, fontSize = 44.sp, lineHeight = 44.sp, color = C.Text)
    val Headline = TextStyle(fontFamily = Jersey, fontSize = 32.sp, lineHeight = 34.sp, color = C.Text)
    val Title = TextStyle(fontFamily = Jersey, fontSize = 26.sp, lineHeight = 28.sp, color = C.Text)
    val Body = TextStyle(fontFamily = Jersey15, fontSize = 21.sp, lineHeight = 24.sp, color = C.Text)
    val Small = TextStyle(fontFamily = Jersey15, fontSize = 18.sp, lineHeight = 21.sp, color = C.Muted)
    val Label = TextStyle(fontFamily = PressStart, fontSize = 10.sp, lineHeight = 14.sp, color = C.Muted)
}

/** Esquinas escalonadas: un "píxel" menos en cada vértice, en lugar de curvas. */
object PxShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val n = 3f * density.density
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(n, 0f); lineTo(w - n, 0f); lineTo(w - n, n); lineTo(w, n)
            lineTo(w, h - n); lineTo(w - n, h - n); lineTo(w - n, h); lineTo(n, h)
            lineTo(n, h - n); lineTo(0f, h - n); lineTo(0f, n); lineTo(n, n); close()
        }
        return Outline.Generic(p)
    }
}

/** Sombra dura, sin desenfoque, abajo a la derecha. */
fun Modifier.pxShadow(offset: Dp = 3.dp, color: Color = Color(0x99000000)): Modifier = drawBehind {
    val o = offset.toPx()
    drawRect(color, Offset(o, o), size)
}

@Composable
fun GoalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Lime,
            onPrimary = C.Bg,
            background = C.Bg,
            surface = C.Surface,
            onSurface = C.Text,
            onBackground = C.Text,
            outline = C.Line,
        ),
        typography = Typography(bodyLarge = T.Body, bodyMedium = T.Body, labelLarge = T.Title, titleLarge = T.Headline),
        content = content,
    )
}

/** Como `clickable`, pero además hace el "clic" del juego. */
fun Modifier.tapClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier =
    clickable(enabled = enabled) {
        com.goalfromme.audio.GameAudio.click()
        onClick()
    }

/**
 * Para las ventanas que van encima de una pantalla: los toques que caen en su fondo no llegan a los botones de abajo
 * (sin esto, un toque fuera de los botones de la ventana apretaba lo que había debajo, por ejemplo "Jugar").
 */
fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val fill = if (enabled) C.Lime else C.Surface2
    val edge = if (enabled) C.LimeDim else C.Surface
    Box(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .pxShadow()
            .clip(PxShape)
            .background(fill)
            .drawBehind { drawRect(edge, Offset(0f, size.height - 6.dp.toPx()), Size(size.width, 6.dp.toPx())) }
            .border(3.dp, C.Ink, PxShape)
            .tapClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(up(text), style = T.Display.copy(fontSize = 30.sp, lineHeight = 30.sp, color = if (enabled) C.Ink else C.Faint), modifier = Modifier.padding(bottom = 4.dp))
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .height(50.dp)
            .pxShadow()
            .clip(PxShape)
            .background(C.Surface)
            .border(3.dp, if (enabled) C.Line else C.Surface2, PxShape)
            .tapClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = T.Title.copy(color = if (enabled) C.Text else C.Faint), textAlign = TextAlign.Center)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .pxShadow()
            .clip(PxShape)
            .background(C.Surface)
            .border(3.dp, C.Line, PxShape)
            .padding(padding),
    ) { content() }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(up(text), style = T.Label, modifier = modifier)
}

@Composable
fun SelectChip(text: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .clip(PxShape)
            .background(if (selected) C.Lime else C.Surface2)
            .border(2.dp, if (selected) C.Ink else C.Line, PxShape)
            .tapClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = T.Title.copy(fontSize = 22.sp, color = if (selected) C.Ink else if (enabled) C.Text else C.Faint))
    }
}

/** Barra segmentada: energía, forma, ánimo. */
@Composable
fun Meter(label: String, value: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        // El rótulo se corta con "…" si no entra; el número nunca se parte (antes un rótulo largo lo apretaba hasta
        // dejar "1", "0", "0" uno debajo del otro).
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(up(label), style = T.Label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(6.dp))
            Text("${value.toInt()}", style = T.Label.copy(color = C.Text), maxLines = 1, softWrap = false)
        }
        Spacer(Modifier.height(5.dp))
        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
            val n = 20
            val gap = 2.dp.toPx()
            val seg = (size.width - gap * (n - 1)) / n
            val on = ((value / 100f).coerceIn(0f, 1f) * n + .5f).toInt()
            for (i in 0 until n) {
                drawRect(if (i < on) color else C.Surface2, Offset(i * (seg + gap), 0f), Size(seg, size.height))
            }
        }
    }
}

/** Escudo de píxeles con los colores del club. */
@Composable
fun ClubBadge(club: Club, size: Dp = 40.dp) {
    val a = Color(club.primary)
    val b = Color(club.secondary)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val u = this.size.width / 12f
            val widths = intArrayOf(12, 12, 12, 12, 12, 10, 10, 8, 6, 4, 2)
            for ((row, wd) in widths.withIndex()) {
                val x0 = (12 - wd) / 2f
                drawRect(C.Ink, Offset((x0 - .5f).coerceAtLeast(0f) * u, row * u * 1.0f), Size((wd + 1f).coerceAtMost(12f) * u, u))
            }
            for ((row, wd) in widths.withIndex()) {
                val x0 = (12 - wd) / 2f + .5f
                drawRect(if (row < 2) b else a, Offset(x0 * u, row * u), Size((wd - 1f).coerceAtLeast(1f) * u, u))
            }
        }
        Text(
            club.short.take(3),
            style = T.Label.copy(fontSize = (size.value * .2f).sp, lineHeight = (size.value * .22f).sp, color = b, letterSpacing = 0.sp),
            modifier = Modifier.padding(top = size * .1f),
        )
    }
}

/**
 * Retrato en píxeles: se actualiza con cada cambio de look. Con [outfit] >= 0 es el DT y en vez de la camiseta lleva
 * traje (0), buzo del club (1) o campera (2); la corbata y los detalles van en los colores del club.
 */
@Composable
fun PlayerPortrait(look: Appearance, primary: Color, secondary: Color, number: Int, modifier: Modifier = Modifier, outfit: Int = -1) {
    val skin = Color(Palette.skins[look.skin.coerceIn(0, Palette.skins.lastIndex)])
    val hair = Color(Palette.hairColors[look.hairColor.coerceIn(0, Palette.hairColors.lastIndex)])
    val shade = Color(skin.red * .82f, skin.green * .8f, skin.blue * .8f)
    Canvas(modifier) {
        val g = 20
        val u = kotlin.math.floor(minOf(size.width, size.height) / g).coerceAtLeast(1f)
        val ox = (size.width - u * g) / 2f
        val oy = (size.height - u * g) / 2f
        fun r(x: Float, y: Float, w: Float, h: Float, c: Color) = drawRect(c, Offset(ox + x * u, oy + y * u), Size(w * u, h * u))
        val dark = Color(0xFF1C1512)
        when (outfit) {
            0 -> {
                // Traje oscuro, camisa blanca y corbata del color del club.
                r(2f, 15f, 16f, 5f, Color(0xFF1C2333))
                r(7f, 15f, 6f, 5f, Color(0xFFF2F2EA))
                r(6f, 15f, 1f, 5f, Color(0xFF2B3550)); r(13f, 15f, 1f, 5f, Color(0xFF2B3550))
                r(9f, 15.5f, 2f, 4.5f, primary)
                r(9f, 15.5f, 2f, 1f, secondary)
            }
            1 -> {
                // Buzo del club con cierre.
                r(2f, 15f, 16f, 5f, primary)
                r(2f, 15f, 16f, 1f, Color(0x33FFFFFF))
                r(7f, 15f, 6f, 1f, secondary)
                r(9.5f, 15f, 1f, 5f, secondary)
            }
            2 -> {
                // Campera oscura con una franja del club.
                r(2f, 15f, 16f, 5f, Color(0xFF2A2A2E))
                r(2f, 16f, 16f, 1f, primary)
                r(9.5f, 15f, 1f, 5f, Color(0xFF55555C))
            }
            else -> {
                // Camiseta y cuello.
                r(2f, 15f, 16f, 5f, primary)
                r(2f, 15f, 16f, 1f, Color(0x33FFFFFF))
                r(8f, 15f, 4f, 1f, secondary)
            }
        }
        r(7f, 13f, 6f, 2f, shade)
        // Pelo de atrás (melena).
        when (look.hairStyle) {
            4 -> r(3f, 5f, 14f, 10f, hair)
            6 -> r(2f, 1f, 16f, 10f, hair)
            7 -> { r(3f, 6f, 2f, 9f, hair); r(15f, 6f, 2f, 9f, hair) }
            8 -> r(14f, 3f, 3f, 7f, hair)
            9 -> { r(3f, 5f, 2f, 8f, hair); r(15f, 5f, 2f, 8f, hair) }
        }
        // Orejas y cara.
        r(4f, 8f, 1f, 3f, skin); r(15f, 8f, 1f, 3f, skin)
        r(5f, 4f, 10f, 10f, skin)
        r(5f, 13f, 10f, 1f, shade)
        // Ojos, cejas, boca.
        r(7f, 8f, 2f, 2f, Color.White); r(11f, 8f, 2f, 2f, Color.White)
        r(8f, 8f, 1f, 2f, dark); r(12f, 8f, 1f, 2f, dark)
        r(7f, 7f, 2f, 1f, hair); r(11f, 7f, 2f, 1f, hair)
        r(9f, 10f, 2f, 2f, shade)
        when (look.facial) {
            1 -> { r(5f, 11f, 10f, 3f, hair); r(7f, 10f, 6f, 1f, hair) }
            2 -> r(7f, 10.5f, 6f, 1f, hair)
            3 -> r(9f, 12.5f, 2f, 2f, hair)
        }
        r(8f, 12f, 4f, 1f, Color(0xFF8A3A32))
        // Pelo.
        when (look.hairStyle) {
            0 -> r(5f, 4f, 10f, 1f, hair.copy(alpha = .55f))
            1 -> { r(5f, 3f, 10f, 2f, hair); r(4f, 5f, 1f, 2f, hair); r(15f, 5f, 1f, 2f, hair) }
            2 -> { r(4f, 2f, 12f, 3f, hair); r(3f, 4f, 2f, 3f, hair); r(15f, 4f, 2f, 3f, hair); r(6f, 1f, 3f, 1f, hair); r(11f, 1f, 3f, 1f, hair) }
            3 -> { r(5f, 4f, 10f, 1f, hair.copy(alpha = .5f)); r(8f, 0f, 4f, 5f, hair) }
            4 -> { r(4f, 3f, 12f, 3f, hair); r(4f, 6f, 2f, 5f, hair); r(14f, 6f, 2f, 5f, hair) }
            6 -> { r(3f, 1f, 14f, 4f, hair); r(2f, 3f, 3f, 5f, hair); r(15f, 3f, 3f, 5f, hair) }
            7 -> { r(5f, 3f, 10f, 2f, hair); r(4f, 5f, 1f, 2f, hair); r(15f, 5f, 1f, 2f, hair) }
            8 -> { r(5f, 3f, 10f, 2f, hair); r(4f, 5f, 1f, 2f, hair); r(15f, 5f, 1f, 2f, hair) }
            9 -> { r(4f, 2f, 12f, 3f, hair); r(5f, 5f, 1f, 2f, hair); r(8f, 5f, 1f, 1f, hair); r(12f, 5f, 1f, 2f, hair); r(14f, 5f, 1f, 2f, hair) }
            10 -> r(7f, 4f, 4f, 1f, Color(0x33FFFFFF))
            else -> { r(5f, 3f, 10f, 2f, hair); r(4f, 4f, 3f, 3f, hair); r(8f, 2f, 7f, 1f, hair); r(14f, 4f, 1f, 2f, hair) }
        }
        if (look.headband) r(4f, 5f, 12f, 1f, Color(Palette.accColors[look.accColor.coerceIn(0, Palette.accColors.lastIndex)]))
    }
}

@Composable
fun Hspace(w: Dp) = Spacer(Modifier.width(w))

@Composable
fun Vspace(h: Dp) = Spacer(Modifier.height(h))


/** Aviso de habilidades nuevas: se muestra donde sea que el jugador las haya desbloqueado. */
@Composable
fun SkillUnlockCard(skills: List<com.goalfromme.model.Skill>, onDismiss: () -> Unit) {
    if (skills.isEmpty()) return
    androidx.compose.runtime.LaunchedEffect(skills) { com.goalfromme.audio.GameAudio.play(com.goalfromme.audio.Sfx.PERFECT) }
    Column(
        Modifier
            .fillMaxWidth()
            .pxShadow()
            .clip(PxShape)
            .background(C.Lime)
            .border(3.dp, C.Ink, PxShape)
            .tapClickable(onClick = onDismiss)
            .padding(14.dp),
    ) {
        Text("¡HABILIDAD DESBLOQUEADA!", style = T.Label.copy(color = C.Ink))
        Spacer(Modifier.height(4.dp))
        skills.forEach { sk ->
            Text(sk.label, style = T.Headline.copy(color = C.Ink))
            Text("${sk.attr.label} ${sk.need} · ${sk.blurb}", style = T.Small.copy(color = C.Ink))
            Spacer(Modifier.height(4.dp))
        }
        Text("Toca para cerrar. La verás en las jugadas.", style = T.Small.copy(color = C.Ink))
    }
}
