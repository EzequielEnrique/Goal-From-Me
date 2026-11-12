package com.goalfromme.ui

import com.goalfromme.ui.training.px
import com.goalfromme.ui.training.rectN
import com.goalfromme.ui.training.rh
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Haptics
import com.goalfromme.audio.Sfx
import com.goalfromme.scene.AimInteraction
import com.goalfromme.scene.Grade
import com.goalfromme.scene.HoldInteraction
import com.goalfromme.scene.Interaction
import com.goalfromme.scene.MashInteraction
import com.goalfromme.scene.TimingInteraction
import com.goalfromme.scene.TouchKind
import com.goalfromme.scene.TraceInteraction
import com.goalfromme.ui.pixel.PixelDraw
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val TInk = Color(0xFF0B120E)
private val TGood = Color(0xFFD9F24A)
private val TMid = Color(0xFFFFC030)
private val TRedBase = Color(0xFF6A2528)
private val TBad = Color(0xFFE5484D)

/** Color con que se muestra cómo salió un gesto. */
internal fun gradeColor(g: Grade): Color = when (g) {
    Grade.PERFECT -> C.Lime
    Grade.GOOD -> C.Sky
    Grade.OK -> C.Amber
    Grade.POOR -> C.Amber
    Grade.FAIL -> C.Red
}

/**
 * Lo que se ve, se escucha y se siente cuando la jugada pide un gesto: el título que entra de golpe, el control dibujado en
 * pixel-art (con estelas, brillos y llamas), partículas en cada toque y, al resolverse, el veredicto con destello, sacudida,
 * sonido y vibración. La lógica de cada gesto está en `scene/Interaction.kt`; acá solo se dibuja y se le pasan los dedos.
 *
 * @param ask el gesto que congela la jugada; @param run la carrera (tocar rápido), que corre a la par; @param flash el último resuelto.
 */
@Composable
internal fun TouchLayer(
    frame: IntState,
    ask: Interaction?,
    run: MashInteraction?,
    flash: Interaction?,
    modifier: Modifier = Modifier,
) {
    val live: Interaction? = ask ?: run
    val view = LocalView.current
    val fx = remember { Fx(view, withCountdown = false, seed = 31L) }
    // Cada gesto resuelto se festeja o se lamenta una sola vez.
    LaunchedEffect(flash) { flash?.let { react(fx, view, it) } }
    Box(modifier.then(if (live != null) Modifier.touchInput(live, fx, view) else Modifier)) {
        FxHost(fx, Modifier.fillMaxSize()) {
            // Con la jugada congelada se apaga un poco el resto para que se vea qué hay que hacer.
            if (ask != null) Box(Modifier.fillMaxSize().background(Color(0x66000000)))
            if (live != null) {
                PixelDraw(Modifier.fillMaxSize(), frame, escala = 4) { drawTouch(live) }
                Title(live)
            }
        }
        if (flash != null) VerdictFlash(flash, Modifier.align(Alignment.Center))
    }
}

/** El título y la instrucción: entran de golpe, con rebote. */
@Composable
private fun Title(i: Interaction) {
    val pop = remember(i) { Animatable(.5f) }
    val fade = remember(i) { Animatable(0f) }
    LaunchedEffect(i) {
        fade.animateTo(1f, tween(120))
    }
    LaunchedEffect(i) {
        pop.animateTo(1f, spring(dampingRatio = .4f, stiffness = 420f))
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 16.dp, start = 10.dp, end = 10.dp)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                    alpha = fade.value
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box {
                Text(i.title, style = T.Display.copy(fontSize = 46.sp, color = Color.Black), textAlign = TextAlign.Center, modifier = Modifier.offset(3.dp, 3.dp))
                Text(i.title, style = T.Display.copy(fontSize = 46.sp, color = C.Lime), textAlign = TextAlign.Center)
            }
            Vspace(4.dp)
            Text(
                i.hint,
                style = T.Body.copy(color = Color.White),
                textAlign = TextAlign.Center,
                modifier = Modifier.clip(PxShape).background(Color(0xB005100E)).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** El veredicto grande en el medio: entra pasándose de tamaño, con sombra, y se va solo. */
@Composable
private fun VerdictFlash(i: Interaction, modifier: Modifier) {
    if (i.verdict.isEmpty()) return
    val pop = remember(i) { Animatable(.3f) }
    val fade = remember(i) { Animatable(1f) }
    LaunchedEffect(i) {
        pop.animateTo(1f, spring(dampingRatio = .32f, stiffness = 500f))
    }
    LaunchedEffect(i) {
        kotlinx.coroutines.delay(650)
        fade.animateTo(0f, tween(350))
    }
    val color = gradeColor(i.grade)
    val size = if (i.grade == Grade.PERFECT) 66.sp else 54.sp
    Column(
        modifier.graphicsLayer {
            scaleX = pop.value
            scaleY = pop.value
            alpha = fade.value
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(i.label.uppercase(), style = T.Body.copy(color = Color.White), modifier = Modifier.background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 2.dp))
        Box {
            Text(i.verdict, style = T.Display.copy(fontSize = size, color = Color.Black), textAlign = TextAlign.Center, modifier = Modifier.offset(4.dp, 4.dp))
            Text(i.verdict, style = T.Display.copy(fontSize = size, color = color), textAlign = TextAlign.Center)
        }
    }
}

// ------------------------------------------------------------------------------------------ cómo se siente

/** Dónde se dibuja el resultado de un gesto (en 0..1 del área). */
private fun anchor(i: Interaction): Offset = when (i) {
    is TimingInteraction -> if (i.ring) Offset(.5f, .52f) else Offset(BX + BW * i.cursor, BY + BH / 2f)
    is HoldInteraction -> Offset(BX + BW * i.level, BY + BH / 2f)
    is TraceInteraction -> if (i.sx.isNotEmpty()) Offset(i.sx.last(), i.sy.last()) else Offset(.5f, .5f)
    is MashInteraction -> Offset(.5f, .79f)
    else -> Offset(.5f, .5f)
}

/** El festejo (o el lamento) de un gesto resuelto: partículas, destello, sacudida, sonido y vibración. */
private fun react(fx: Fx, view: View, i: Interaction) {
    if (i.verdict.isEmpty()) return
    val a = anchor(i)
    when (i.grade) {
        Grade.PERFECT -> {
            fx.burst(a.x, a.y, Gold, 46, 1.05f, .017f)
            fx.confetti(30)
            fx.flash(Gold, .32f)
            fx.shake(.45f)
            GameAudio.play(Sfx.PERFECT)
            Haptics.big(view)
        }
        Grade.GOOD -> {
            fx.burst(a.x, a.y, C.Lime, 24, .75f, .013f)
            fx.flash(C.Lime, .12f)
            GameAudio.play(Sfx.GOOD)
            Haptics.good(view)
        }
        Grade.OK -> {
            fx.burst(a.x, a.y, C.Amber, 12, .5f, .011f)
            GameAudio.play(Sfx.TAP, .9f, .8f)
        }
        Grade.POOR, Grade.FAIL -> {
            fx.burst(a.x, a.y, TBad, 20, .65f, .012f)
            fx.shake(.6f)
            fx.flash(TBad, .28f)
            GameAudio.play(Sfx.BAD)
            Haptics.bad(view)
        }
    }
}

// ------------------------------------------------------------------------------------------ dedos

/** Pasa los dedos al gesto, con las coordenadas de 0 a 1 sobre esta área. Correr cuenta cada toque, con cualquier dedo. */
private fun Modifier.touchInput(i: Interaction, fx: Fx, view: View): Modifier = pointerInput(i) {
    awaitPointerEventScope {
        var track: PointerId? = null
        var sparkAt = 0L
        while (true) {
            val ev = awaitPointerEvent()
            val w = size.width.toFloat().coerceAtLeast(1f)
            val h = size.height.toFloat().coerceAtLeast(1f)
            i.aspect = w / h
            for (c in ev.changes) {
                val x = c.position.x / w
                val y = c.position.y / h
                when {
                    c.changedToDown() -> {
                        if (i.kind == TouchKind.MASH) {
                            i.down(x, y)
                            val m = i as MashInteraction
                            // Cada toque chispea en el botón, suena más agudo cuanto más rápido vas y vibra de a ratos.
                            fx.burst(.5f + (x - .5f) * .15f, .79f, if (m.energy > .7f) Spice else TGood, 4, .38f, .01f, life = .45f)
                            GameAudio.play(Sfx.TAP, .75f, 1f + .6f * m.energy)
                            if (m.taps % 2 == 0) Haptics.tick(view)
                        } else if (track == null) {
                            track = c.id
                            i.down(x, y)
                            fx.burst(x, y, TGood, 7, .42f, .01f, life = .45f)
                            GameAudio.play(Sfx.TAP, .85f)
                            Haptics.tick(view)
                        }
                        c.consume()
                    }
                    c.changedToUp() -> {
                        if (c.id == track) {
                            i.up(x, y)
                            track = null
                            if (i.kind == TouchKind.TRACE || i.kind == TouchKind.HOLD) GameAudio.play(Sfx.WHOOSH, .8f)
                        }
                        c.consume()
                    }
                    c.pressed && c.positionChanged() && c.id == track -> {
                        i.move(x, y)
                        // El trazo deja chispas por donde pasa el dedo.
                        if (i.kind == TouchKind.TRACE) {
                            val now = System.nanoTime()
                            if (now - sparkAt > 35_000_000L) {
                                sparkAt = now
                                fx.burst(x, y, TGood, 2, .22f, .009f, gravity = .3f, life = .5f)
                            }
                        }
                        c.consume()
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------------------------------ dibujo

private fun DrawScope.drawTouch(i: Interaction) {
    when (i) {
        is TimingInteraction -> if (i.ring) drawRing(i) else drawBar(i)
        is HoldInteraction -> drawHold(i)
        is TraceInteraction -> drawTrace(i)
        is MashInteraction -> drawMash(i)
        is AimInteraction -> drawAim(i)
        else -> Unit
    }
}

private const val BX = .08f
private const val BW = .84f
private const val BY = .58f
private const val BH = .09f

/** Las franjas de la barra: rojo (mal), amarillo (bien) y verde (perfecto) alrededor de [center], con un brillo que late. */
private fun DrawScope.zoneBar(center: Float, half: Float, perfect: Float, t: Float, hot: Boolean) {
    // Resplandor detrás de la zona buena.
    val glow = (.10f + .08f * sin(t * 7f)) * (if (hot) 2f else 1f)
    rectN(TGood.copy(alpha = glow.coerceIn(0f, .4f)), BX + BW * (center - half) - .02f, BY - .035f, BW * half * 2f + .04f, BH + .07f)
    rectN(TInk, BX - .012f, BY - .012f, BW + .024f, BH + .024f)
    rectN(TRedBase, BX, BY, BW, BH)
    rectN(TMid, BX + BW * (center - half), BY, BW * half * 2f, BH)
    rectN(TGood, BX + BW * (center - perfect), BY, BW * perfect * 2f, BH)
    // Flechitas que señalan la zona perfecta.
    val bob = .012f * sin(t * 9f)
    val cx = BX + BW * center
    for (k in 0 until 3) {
        val w = .035f - k * .01f
        rectN(TGood, cx - w / 2f, BY - .05f - k * .012f + bob, w, .008f)
    }
}

private fun DrawScope.drawBar(g: TimingInteraction) {
    val inGood = abs(g.cursor - g.sweet) <= g.half
    val inPerfect = abs(g.cursor - g.sweet) <= g.perfect
    zoneBar(g.sweet, g.half, g.perfect, g.age, inGood)
    // Estela detrás del cursor.
    for (k in 3 downTo 1) {
        val x = BX + BW * (g.cursor - g.velocity * .028f * k).coerceIn(0f, 1f)
        rectN(Color.White.copy(alpha = .14f * (4 - k)), x - .007f, BY - .02f, .014f, BH + .04f)
    }
    val cx = BX + BW * g.cursor
    val col = if (inPerfect) TGood else if (inGood) TMid else Color.White
    rectN(TInk, cx - .016f, BY - .05f, .032f, BH + .1f)
    rectN(col, cx - .01f, BY - .045f, .02f, BH + .09f)
}

private fun DrawScope.drawRing(g: TimingInteraction) {
    val c = px(.5f, .52f)
    val target = rh(.075f)
    val start = rh(.27f)
    val k = (g.cursor / g.sweet).coerceIn(0f, 1.3f)
    val r = max(2f, start + (target - start) * k)
    val line = max(2f, rh(.016f))
    val near = abs(g.cursor - g.sweet) <= g.half
    // El círculo objetivo late y se enciende cuando el aro está cerca.
    val pulse = 1f + (if (near) .22f else .06f) * (.5f + .5f * sin(g.age * 14f))
    drawCircle(TGood.copy(alpha = if (near) .45f else .18f), target * pulse * 1.5f, c)
    drawCircle(TInk, target * pulse + line * 1.4f, c)
    drawCircle(TMid.copy(alpha = .35f), target * pulse, c)
    drawCircle(TGood, target * pulse, c, style = Stroke(line))
    drawCircle(TInk, r, c, style = Stroke(line * 2.4f))
    drawCircle(if (near) TGood else Color.White, r, c, style = Stroke(line))
    // Marcas del aro que se cierra.
    if (g.cursor > .02f) for (n in 0 until 8) {
        val a = n * 0.7854f + g.age * 2f
        val p = Offset(c.x + kotlin.math.cos(a) * r, c.y + kotlin.math.sin(a) * r)
        drawCircle(if (near) TGood else Color.White, line * .9f, p)
    }
}

private fun DrawScope.drawHold(h: HoldInteraction) {
    val inGood = h.holding && abs(h.level - h.target) <= h.half
    val inPerfect = h.holding && abs(h.level - h.target) <= h.perfect
    zoneBar(h.target, h.half, h.perfect, h.age, inGood)
    // Lo cargado hasta ahora: el relleno crece de izquierda a derecha y cambia de color al acercarse a la zona.
    val fill = if (inPerfect) TGood else if (inGood) TMid else Color(0xDDFFFFFF)
    rectN(fill, BX, BY + BH * .30f, BW * h.level, BH * .40f)
    val x = BX + BW * h.level
    // La pelota del final tiembla cuanto más cargada está.
    val jitter = if (h.holding) .006f * h.level * sin(h.age * 80f) else 0f
    val r = rh(.034f + .012f * h.level)
    drawCircle(TInk, r * 1.2f, px(x, BY + BH / 2f + jitter))
    drawCircle(Color.White, r, px(x, BY + BH / 2f + jitter))
    drawCircle(TInk, r * .38f, px(x, BY + BH / 2f + jitter))
    rectN(Color.White, BX - .004f, BY - .03f, .008f, BH + .06f)
    if (inPerfect) for (n in 0 until 6) {
        val a = n * 1.047f + h.age * 5f
        drawCircle(TGood, rh(.008f), px(x + .05f * kotlin.math.cos(a), BY + BH / 2f + .05f * kotlin.math.sin(a)))
    }
}

private fun DrawScope.drawTrace(g: TraceInteraction) {
    g.aspect = size.width / size.height
    val dot = max(2f, rh(.011f))
    // La guía, punteada, con los puntos corriendo en el sentido del trazo.
    val d = g.guideDots
    val n = d.size / 2
    val march = (g.age * 14f).toInt()
    var k = 0
    while (k < n) {
        val lit = (k + march) % 8 == 0
        val at = px(g.areaX(d[2 * k]), g.areaY(d[2 * k + 1]))
        drawCircle(if (lit) TGood else Color(0xCCFFFFFF), if (lit) dot * 1.7f else dot, at)
        k += 2
    }
    // Dónde empieza (verde, latiendo) y, si importa el sentido, dónde termina (amarillo).
    val sx = g.areaX(g.guide[0])
    val sy = g.areaY(g.guide[1])
    val beat = 1f + .25f * (.5f + .5f * sin(g.age * 9f))
    drawCircle(TInk, rh(.036f) * beat, px(sx, sy))
    drawCircle(TGood, rh(.027f) * beat, px(sx, sy))
    if (g.shape.directional) {
        val ex = g.areaX(g.guide[g.guide.size - 2])
        val ey = g.areaY(g.guide[g.guide.size - 1])
        drawCircle(TInk, rh(.034f), px(ex, ey))
        drawCircle(TMid, rh(.026f), px(ex, ey))
    }
    // El trazo del dedo, con un resplandor.
    val line = max(2f, rh(.014f))
    for (m in 1 until g.sx.size) drawLine(TGood.copy(alpha = .3f), px(g.sx[m - 1], g.sy[m - 1]), px(g.sx[m], g.sy[m]), line * 3.4f)
    for (m in 1 until g.sx.size) drawLine(TInk, px(g.sx[m - 1], g.sy[m - 1]), px(g.sx[m], g.sy[m]), line * 2.2f)
    for (m in 1 until g.sx.size) drawLine(TGood, px(g.sx[m - 1], g.sy[m - 1]), px(g.sx[m], g.sy[m]), line)
    if (g.drawing && g.sx.isNotEmpty()) {
        val last = px(g.sx.last(), g.sy.last())
        drawCircle(Color.White, rh(.022f), last)
        drawCircle(TGood, rh(.014f), last)
    }
    // El tiempo que queda para dibujar.
    if (g.drawing) {
        rectN(TInk, .08f, .90f, .84f, .035f)
        rectN(if (g.timeLeft > .3f) TGood else TBad, .085f, .905f, .83f * g.timeLeft, .025f)
    }
}

private fun DrawScope.drawMash(m: MashInteraction) {
    val e = m.energy
    // Líneas de velocidad en los costados, más y más largas cuanto mejor vas.
    val lines = 3 + (e * 11f).toInt()
    for (k in 0 until lines) {
        val side = if (k % 2 == 0) .06f + (k * 7 % 10) * .012f else .94f - (k * 7 % 10) * .012f
        val speed = 1.4f + (k % 5) * .35f
        val y = ((m.age * speed + k * .137f) % 1f)
        val len = .05f + .12f * e
        rectN(Color.White.copy(alpha = .18f + .35f * e), side - .004f, y - len, .008f, len)
    }
    // El botón late con cada toque; con buen ritmo se prende fuego.
    val beat = (1f - (m.sinceTap / .14f)).coerceIn(0f, 1f)
    val c = px(.5f, .79f)
    if (e > .5f) {
        for (k in 0 until 7) {
            val fx0 = .5f + (k - 3) * .028f
            val h = .03f + .05f * e + .02f * sin(m.age * 22f + k * 1.9f)
            rectN(if (k % 2 == 0) Spice else Gold, fx0 - .012f, .79f - .06f - h, .024f, h)
        }
    }
    drawCircle(TInk, rh(.064f + .014f * beat), c)
    drawCircle(Color.White.copy(alpha = .2f + .5f * beat), rh(.056f + .014f * beat), c)
    drawCircle(if (e > .7f) Spice else TGood, rh(.056f + .014f * beat), c, style = Stroke(max(2f, rh(.012f))))
    // El ritmo: una barra que se llena a medida que se toca rápido.
    val y = .875f
    val h = .04f
    rectN(TInk, .08f - .012f, y - .008f, .84f + .024f, h + .016f)
    rectN(TRedBase, .08f, y, .84f, h)
    rectN(if (e > .75f) TGood else if (e > .4f) TMid else TBad, .08f, y, .84f * e, h)
    if (e > .75f) rectN(Color.White.copy(alpha = .35f + .3f * sin(m.age * 30f)), .08f, y, .84f * e, h * .4f)
    // El tiempo que falta.
    val left = 1f - m.progress
    rectN(TInk, .08f, .93f, .84f, .02f)
    rectN(Color.White, .085f, .934f, .83f * left, .012f)
}

private fun DrawScope.drawAim(a: AimInteraction) {
    val x0 = AimInteraction.GX0
    val x1 = AimInteraction.GX1
    val y0 = AimInteraction.GY0
    val y1 = AimInteraction.GY1
    rectN(Color(0xCC0E2A1F), x0, y0, x1 - x0, y1 - y0)
    // La red.
    val netColor = Color(0x55FFFFFF)
    var x = x0
    while (x < x1) {
        drawLine(netColor, px(x, y0), px(x, y1), 1f)
        x += (x1 - x0) / 14f
    }
    var y = y0
    while (y < y1) {
        drawLine(netColor, px(x0, y), px(x1, y), 1f)
        y += (y1 - y0) / 6f
    }
    // Los palos.
    val post = max(2f, rh(.012f))
    drawLine(Color.White, px(x0, y1), px(x0, y0), post * 2f)
    drawLine(Color.White, px(x1, y1), px(x1, y0), post * 2f)
    drawLine(Color.White, px(x0, y0), px(x1, y0), post * 2f)
    // Los cuatro rincones latiendo: ahí se juega el penal.
    val pulse = 1f + .3f * (.5f + .5f * sin(a.age * 8f))
    val mark = Color(0xCCD9F24A)
    for (cx in listOf(x0 + .07f, x1 - .07f)) for (cy in listOf(y0 + .06f, y1 - .06f)) {
        drawCircle(mark, rh(.018f) * pulse, px(cx, cy), style = Stroke(max(1f, rh(.006f))))
        drawCircle(mark.copy(alpha = .35f), rh(.007f), px(cx, cy))
    }
    // El arquero esperando.
    val kx = (x0 + x1) / 2f + .03f * sin(a.age * 3f)
    rectN(Color(0xFFFFB020), kx - .035f, y1 - .1f, .07f, .1f)
    drawCircle(Color(0xFFE8BC98), rh(.018f), px(kx, y1 - .115f))
}
