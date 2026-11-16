package com.goalfromme.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.audio.AvSync
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import com.goalfromme.engine.BonusDrop
import com.goalfromme.engine.Economy
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos

/*
 * Los premios sorpresa a la vista (ver engine/Bonus.kt): la moneda que gira, el número que sube y, cuando cae el grande,
 * un brillo dorado. Primero suena y apenas después se mueve (AvSync). Todo es chico a propósito: el premio acompaña la
 * jugada, no la tapa.
 */

private val CoinDark = Color(0xFFB07A10)

/** Una moneda de píxeles. [turn] (0..1) la hace girar: se achica de costado como una moneda que da vueltas. */
@Composable
fun CoinIcon(size: Dp = 22.dp, turn: Float = 0f) {
    Canvas(Modifier.size(size).graphicsLayer { scaleX = abs(cos(turn * Math.PI.toFloat())).coerceAtLeast(.15f) }) {
        val u = this.size.width / 8f
        // Contorno, cara y brillo, en una grilla de 8x8.
        val rows = listOf("..####..", ".#oooo#.", "#oo**oo#", "#o*oo*o#", "#o*oo*o#", "#oo**oo#", ".#oooo#.", "..####..")
        for ((y, r) in rows.withIndex()) for ((x, ch) in r.withIndex()) {
            val col = when (ch) {
                '#' -> CoinDark
                'o' -> Gold
                '*' -> Color(0xFFFFF3B0)
                else -> continue
            }
            drawRect(col, Offset(x * u, y * u), Size(u + .5f, u + .5f))
        }
    }
}

/**
 * El premio de una jugada: la moneda gira, el monto sube de cero y, si es el grande, aparece "¡PREMIO GORDO!".
 * [delayMs] lo hace entrar más tarde (para encadenar varios).
 */
@Composable
internal fun BonusChip(drop: BonusDrop, modifier: Modifier = Modifier, delayMs: Long = 0L, fx: Fx? = null, showWhy: Boolean = true) {
    val enter = remember(drop) { Animatable(0f) }
    val count = remember(drop) { Animatable(0f) }
    val spin = remember(drop) { Animatable(0f) }
    LaunchedEffect(drop) {
        if (delayMs > 0) delay(delayMs)
        GameAudio.play(if (drop.jackpot) Sfx.JACKPOT else Sfx.COIN)
        delay(AvSync.LEAD_MS)
        if (drop.jackpot) {
            fx?.burst(.5f, .5f, Gold, 36, .9f, .014f)
            fx?.flash(Gold, .18f)
        }
        enter.animateTo(1f, spring(dampingRatio = .5f, stiffness = Spring.StiffnessMediumLow))
    }
    LaunchedEffect(drop) {
        if (delayMs > 0) delay(delayMs)
        delay(AvSync.LEAD_MS)
        spin.animateTo(if (drop.jackpot) 4f else 2f, tween(if (drop.jackpot) 1100 else 650, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(drop) {
        if (delayMs > 0) delay(delayMs)
        delay(AvSync.LEAD_MS)
        count.animateTo(drop.amount.toFloat(), tween(if (drop.jackpot) 1200 else 550, easing = FastOutSlowInEasing))
    }
    val edge = if (drop.jackpot) Gold else C.Line
    Row(
        modifier
            .graphicsLayer {
                alpha = enter.value.coerceIn(0f, 1f)
                scaleX = .6f + .4f * enter.value
                scaleY = .6f + .4f * enter.value
            }
            .clip(PxShape)
            .background(if (drop.jackpot) Color(0xFF3A2A05) else C.Surface2)
            .border(2.dp, edge, PxShape)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoinIcon(if (drop.jackpot) 28.dp else 20.dp, spin.value)
        Box(Modifier.size(8.dp))
        Column {
            if (drop.jackpot) Text("¡PREMIO GORDO!", style = T.Label.copy(color = Gold))
            Text(
                "+" + Economy.fmt(Economy.round10(count.value.toDouble()).coerceAtMost(drop.amount)),
                style = T.Title.copy(color = if (drop.jackpot) Gold else C.Text, fontSize = if (drop.jackpot) 24.sp else 20.sp),
            )
        }
        if (showWhy) {
            Box(Modifier.size(8.dp))
            Text(drop.why, style = T.Small)
        }
    }
}

/** Los premios de un partido, uno detrás de otro, como monedas que van cayendo. */
@Composable
internal fun BonusList(drops: List<BonusDrop>, fx: Fx? = null) {
    if (drops.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel("Premios sorpresa")
        drops.forEachIndexed { i, d -> BonusChip(d, delayMs = 500L + i * 380L, fx = fx) }
    }
}

/** El premio sorpresa de un día de entrenamiento, arriba de la pantalla y por un momento. */
@Composable
fun BonusToast(drop: BonusDrop, onDone: () -> Unit) {
    LaunchedEffect(drop) {
        delay(if (drop.jackpot) 3600 else 2300)
        onDone()
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(12.dp), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.pxShadow().tapClickable(onClick = onDone)) {
            BonusChip(drop, Modifier.fillMaxWidth())
        }
    }
}
