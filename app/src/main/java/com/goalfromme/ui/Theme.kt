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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    val Bg = Color(0xFF07130E)
    val Surface = Color(0xFF0F2119)
    val Surface2 = Color(0xFF16301F)
    val Line = Color(0xFF274536)
    val Lime = Color(0xFFC6FF3D)
    val LimeDim = Color(0xFF7FA828)
    val Amber = Color(0xFFFFB020)
    val Red = Color(0xFFFF5A4F)
    val Sky = Color(0xFF5CC8FF)
    val Text = Color(0xFFEEF5EC)
    val Muted = Color(0xFF93AC9E)
    val Faint = Color(0xFF5E7869)
}

val Barlow = FontFamily(
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
    Font(R.font.barlow_extrabold_italic, FontWeight.ExtraBold, FontStyle.Italic),
)

object T {
    val Display = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic, fontSize = 34.sp, lineHeight = 36.sp, color = C.Text)
    val Headline = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp, color = C.Text)
    val Title = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 23.sp, color = C.Text)
    val Body = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 22.sp, color = C.Text)
    val Small = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 19.sp, color = C.Muted)
    val Label = TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 1.1.sp, color = C.Muted)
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

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) C.Lime else C.Surface2)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text.uppercase(), style = T.Display.copy(fontSize = 22.sp, color = if (enabled) C.Bg else C.Faint))
    }
}

@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, if (enabled) C.Line else C.Surface2, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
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
            .clip(RoundedCornerShape(16.dp))
            .background(C.Surface)
            .border(1.dp, C.Line, RoundedCornerShape(16.dp))
            .padding(padding),
    ) { content() }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = T.Label, modifier = modifier)
}

@Composable
fun SelectChip(text: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) C.Lime else C.Surface2)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = T.Body.copy(color = if (selected) C.Bg else if (enabled) C.Text else C.Faint, fontWeight = FontWeight.SemiBold))
    }
}

/** Barra de medidor: energía, forma, ánimo. */
@Composable
fun Meter(label: String, value: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label.uppercase(), style = T.Label)
            Text("${value.toInt()}", style = T.Label.copy(color = C.Text))
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(C.Surface2)) {
            Box(Modifier.fillMaxWidth((value / 100f).coerceIn(0f, 1f)).height(7.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
    }
}

/** Escudo dibujado con los colores del club. */
@Composable
fun ClubBadge(club: Club, size: Dp = 40.dp) {
    val a = Color(club.primary)
    val b = Color(club.secondary)
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val p = Path().apply {
                moveTo(w * .08f, h * .08f)
                lineTo(w * .92f, h * .08f)
                lineTo(w * .92f, h * .55f)
                quadraticTo(w * .86f, h * .84f, w * .5f, h * .98f)
                quadraticTo(w * .14f, h * .84f, w * .08f, h * .55f)
                close()
            }
            drawPath(p, a)
            drawRect(b.copy(alpha = .9f), Offset(w * .08f, h * .08f), Size(w * .84f, h * .13f))
            drawPath(p, Color(0x55FFFFFF), style = androidx.compose.ui.graphics.drawscope.Stroke(w * .03f))
        }
        Text(
            club.short.take(3),
            style = T.Label.copy(fontSize = (size.value * .27f).sp, color = b, fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
            modifier = Modifier.padding(top = size * .1f),
        )
    }
}

/** Retrato del jugador: se actualiza con cada cambio de look. */
@Composable
fun PlayerPortrait(look: Appearance, primary: Color, secondary: Color, number: Int, modifier: Modifier = Modifier) {
    val skin = Color(Palette.skins[look.skin.coerceIn(0, Palette.skins.lastIndex)])
    val hair = Color(Palette.hairColors[look.hairColor.coerceIn(0, Palette.hairColors.lastIndex)])
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val headR = w * .2f
        val headY = h * .42f

        // Hombros y camiseta.
        val shirt = Path().apply {
            moveTo(cx - w * .46f, h)
            quadraticTo(cx - w * .44f, h * .74f, cx - w * .13f, h * .68f)
            lineTo(cx + w * .13f, h * .68f)
            quadraticTo(cx + w * .44f, h * .74f, cx + w * .46f, h)
            close()
        }
        drawPath(shirt, primary)
        // Cuello.
        drawRoundRect(skin.copy(red = skin.red * .88f, green = skin.green * .88f, blue = skin.blue * .88f), Offset(cx - w * .08f, headY + headR * .6f), Size(w * .16f, h * .17f), CornerRadius(w * .04f))
        // Escote.
        drawArc(secondary, 0f, 180f, false, Offset(cx - w * .11f, h * .62f), Size(w * .22f, h * .11f), style = androidx.compose.ui.graphics.drawscope.Stroke(w * .02f, cap = StrokeCap.Round))

        // Pelo de atrás para la melena.
        if (look.hairStyle == 4) {
            drawRoundRect(hair, Offset(cx - headR * 1.2f, headY - headR * .4f), Size(headR * 2.4f, headR * 2.1f), CornerRadius(headR * .6f))
        }
        // Orejas y cara.
        drawCircle(skin, headR * .2f, Offset(cx - headR * .98f, headY + headR * .08f))
        drawCircle(skin, headR * .2f, Offset(cx + headR * .98f, headY + headR * .08f))
        drawOval(skin, Offset(cx - headR, headY - headR * 1.1f), Size(headR * 2, headR * 2.3f))

        // Ojos, cejas, boca.
        val eyeY = headY - headR * .02f
        val dark = Color(0xFF1C1512)
        drawOval(Color.White, Offset(cx - headR * .6f, eyeY - headR * .1f), Size(headR * .42f, headR * .24f))
        drawOval(Color.White, Offset(cx + headR * .18f, eyeY - headR * .1f), Size(headR * .42f, headR * .24f))
        drawCircle(dark, headR * .1f, Offset(cx - headR * .39f, eyeY + headR * .02f))
        drawCircle(dark, headR * .1f, Offset(cx + headR * .39f, eyeY + headR * .02f))
        drawLine(hair, Offset(cx - headR * .66f, eyeY - headR * .25f), Offset(cx - headR * .18f, eyeY - headR * .3f), headR * .09f, StrokeCap.Round)
        drawLine(hair, Offset(cx + headR * .18f, eyeY - headR * .3f), Offset(cx + headR * .66f, eyeY - headR * .25f), headR * .09f, StrokeCap.Round)
        drawLine(skin.copy(red = skin.red * .8f, green = skin.green * .78f, blue = skin.blue * .78f), Offset(cx, eyeY + headR * .12f), Offset(cx - headR * .06f, eyeY + headR * .42f), headR * .06f, StrokeCap.Round)
        drawArc(Color(0xFF6E3A32), 20f, 140f, false, Offset(cx - headR * .3f, eyeY + headR * .4f), Size(headR * .6f, headR * .28f), style = androidx.compose.ui.graphics.drawscope.Stroke(headR * .07f, cap = StrokeCap.Round))

        // Pelo.
        val top = headY - headR * 1.1f
        when (look.hairStyle) {
            0 -> drawArc(hair.copy(alpha = .4f), 180f, 180f, true, Offset(cx - headR, top), Size(headR * 2, headR * 1.3f))
            1 -> {
                drawArc(hair, 180f, 180f, true, Offset(cx - headR * 1.03f, top - headR * .12f), Size(headR * 2.06f, headR * 1.3f))
            }
            2 -> {
                drawArc(hair, 180f, 180f, true, Offset(cx - headR * 1.03f, top - headR * .12f), Size(headR * 2.06f, headR * 1.3f))
                for (i in -3..3) {
                    val x = cx + i * headR * .34f
                    val y = top + headR * (.02f + kotlin.math.abs(i) * .1f)
                    drawCircle(hair, headR * .3f, Offset(x, y))
                }
            }
            3 -> {
                drawArc(hair.copy(alpha = .35f), 180f, 180f, true, Offset(cx - headR, top), Size(headR * 2, headR * 1.3f))
                drawRoundRect(hair, Offset(cx - headR * .24f, top - headR * .42f), Size(headR * .48f, headR * 1f), CornerRadius(headR * .2f))
            }
            4 -> drawArc(hair, 180f, 180f, true, Offset(cx - headR * 1.12f, top - headR * .14f), Size(headR * 2.24f, headR * 1.4f))
            else -> {
                drawArc(hair, 180f, 180f, true, Offset(cx - headR * 1.03f, top - headR * .12f), Size(headR * 2.06f, headR * 1.3f))
                drawOval(hair, Offset(cx - headR * .35f, top - headR * .32f), Size(headR * 1.4f, headR * .7f))
            }
        }
    }
}

@Composable
fun Hspace(w: Dp) = Spacer(Modifier.width(w))

@Composable
fun Vspace(h: Dp) = Spacer(Modifier.height(h))
