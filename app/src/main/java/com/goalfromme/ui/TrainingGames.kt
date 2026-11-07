package com.goalfromme.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.engine.Activity
import com.goalfromme.ui.pixel.PixelDraw
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Los minijuegos de entrenamiento. Todos reciben la dificultad `d` (0..1, sale de la estadística que se
 * entrena) y devuelven un puntaje 0..1 que se convierte en nota. Cuanto más alta la estadística,
 * más rápido, más chico y con más trampas el juego.
 */
@Composable
fun TrainingGame(activity: Activity, d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val v = TrainingVariants.pick(activity, seed)
    // Todos los juegos comparten los efectos y la cuenta regresiva 3-2-1-¡YA! del arranque. Van en modo calmo: sin rachas con
    // cartel, papelitos, destellos ni sacudidas, para no cargar la pantalla mientras se juega.
    val fx = rememberFx(seed = seed, calm = true)
    val scope = rememberCoroutineScope()
    val finish: (Float) -> Unit = { score ->
        // Un instante de silbato y "¡FIN!" antes de mostrar la nota: se disfruta el último toque.
        fx.announce("¡FIN!")
        GameAudio.play(Sfx.WHISTLE_SHORT, .9f)
        scope.launch {
            delay(1000)
            onFinish(score)
        }
    }
    CompositionLocalProvider(LocalFx provides fx) {
        when (activity) {
            Activity.FINISHING -> when (v) { 1 -> PenaltyScreen(d, seed, finish); 2 -> TargetsScreen(d, seed, finish); else -> FinishingGame(d, seed, finish) }
            Activity.PASSING -> when (v) { 1 -> ChainScreen(d, seed, finish); 2 -> AimPassScreen(d, seed, finish); else -> PassingGame(d, seed, finish) }
            Activity.DRIBBLING -> when (v) { 1 -> SlalomScreen(d, seed, finish); 2 -> MovesScreen(d, seed, finish); else -> DribblingGame(d, seed, finish) }
            Activity.SPRINT -> when (v) { 1 -> HurdlesScreen(d, seed, finish); 2 -> LaunchScreen(d, seed, finish); else -> SprintGame(d, seed, finish) }
            Activity.DEFENDING -> when (v) { 1 -> ShadowScreen(d, seed, finish); 2 -> LanesDefScreen(d, seed, finish); else -> DefendingGame(d, seed, finish) }
            Activity.GYM -> when (v) { 1 -> PulseScreen(d, seed, finish); 2 -> TabataScreen(d, seed, finish); else -> GymGame(d, seed, finish) }
            Activity.VIDEO -> when (v) { 1 -> FreeManScreen(d, seed, finish); 2 -> SpotChangeScreen(d, seed, finish); else -> VideoGame(d, seed, finish) }
            Activity.REST -> Unit
        }
    }
}

object TrainingInfo {
    fun title(a: Activity) = when (a) {
        Activity.FINISHING -> "Definición"
        Activity.PASSING -> "Pase"
        Activity.DRIBBLING -> "Regate"
        Activity.SPRINT -> "Velocidad"
        Activity.DEFENDING -> "Marca"
        Activity.GYM -> "Gimnasio"
        Activity.VIDEO -> "Video y táctica"
        Activity.REST -> "Descanso"
    }

    fun howTo(a: Activity) = when (a) {
        Activity.FINISHING -> "La mira se mueve sola. Toca la pantalla para patear cuando esté sobre el círculo verde. Con más nivel, la mira es más rápida, el círculo más chico y aparece un arquero."
        Activity.PASSING -> "Un compañero se ilumina en verde: tócalo antes de que se cierre el aro. No lo hagas si hay un rival cruzando la línea de pase. Con más nivel hay menos tiempo y más rivales."
        Activity.DRIBBLING -> "Esquiva a los rivales y conos. Toca la mitad izquierda o derecha de la pantalla para cambiar de carril. Con más nivel hay más carriles, velocidad y marcadores que se mueven."
        Activity.SPRINT -> "Espera la señal y toca IZQ y DER alternando lo más rápido que puedas. Si repites el mismo lado, trastabillas."
        Activity.DEFENDING -> "El atacante hace amagues. Toca para quitarle la pelota justo cuando pase por la zona verde. Con más nivel la zona se achica, se mueve y el atacante cambia de ritmo."
        Activity.GYM -> "Toca justo cuando el aro llega al círculo, al ritmo de cada repetición. Con más nivel el ritmo se acelera y se vuelve irregular."
        Activity.VIDEO -> "Memoriza el orden en que se iluminan los jugadores en la pizarra y repítelo. Con más nivel hay más jugadores, secuencias más largas y rondas al revés."
        Activity.REST -> ""
    }
}

// ------------------------------------------------------------------ base

@Composable
internal fun rememberFrame(onTick: (Float) -> Unit): IntState {
    val frame = remember { mutableIntStateOf(0) }
    val cb = rememberUpdatedState(onTick)
    val fx = LocalFx.current
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { n ->
                val dt = ((n - last) / 1_000_000_000f).coerceAtMost(.05f)
                last = n
                // Durante la cuenta regresiva el juego espera: se ve el escenario pero el reloj no corre.
                if (fx == null || fx.ready) cb.value(dt)
                frame.intValue++
            }
        }
    }
    return frame
}

@Composable
internal fun GameShell(title: String, hud: String, hint: String, content: @Composable () -> Unit) {
    val fx = LocalFx.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(up(title), style = T.Display.copy(fontSize = 31.sp, color = C.Lime))
            Box(Modifier.weight(1f))
            Text(hud, style = T.Title)
        }
        val area = Modifier.weight(1f).fillMaxWidth()
        if (fx != null) FxHost(fx, area, content) else Box(area) { content() }
        Text(
            hint,
            style = T.Small,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

internal val Turf = Color(0xFF14391F)
internal val TurfLight = Color(0xFF1B4A29)
internal val Bad = Color(0xFFFF5A4F)
internal val Good = Color(0xFFC6FF3D)

internal fun DrawScope.turf() {
    drawRect(Turf)
    val n = 8
    for (i in 0 until n step 2) drawRect(TurfLight, Offset(0f, size.height * i / n), Size(size.width, size.height / n))
}

internal fun DrawScope.ball(c: Offset, r: Float) {
    drawCircle(Color(0x55000000), r, Offset(c.x + r * .25f, c.y + r * .45f))
    drawCircle(Color.White, r, c)
    drawCircle(Color(0xFF222222), r * .38f, c)
}

internal fun DrawScope.player(c: Offset, r: Float, body: Color, ring: Color? = null) {
    drawCircle(Color(0x55000000), r, Offset(c.x + r * .2f, c.y + r * .35f))
    drawCircle(body, r, c)
    drawCircle(Color(0xFFE8BC98), r * .5f, Offset(c.x, c.y - r * .1f))
    if (ring != null) drawCircle(ring, r * 1.25f, c, style = Stroke(r * .18f))
}

private fun Modifier.onPress(block: (Offset, Float, Float) -> Unit): Modifier =
    pointerInput(Unit) {
        detectTapGestures(onPress = {
            val w = size.width.toFloat().coerceAtLeast(1f)
            val h = size.height.toFloat().coerceAtLeast(1f)
            LastTap.set(it.x / w, it.y / h)
            block(it, w, h)
        })
    }

@Composable
internal fun CenterText(text: String, color: Color = C.Text, size: Int = 34) {
    if (text.isEmpty()) return
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = T.Display.copy(fontSize = size.sp, color = color, lineHeight = (size + 4).sp),
            textAlign = TextAlign.Center,
            modifier = Modifier.background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

// ------------------------------------------------------------------ 1. definición

internal class FinState(val rng: Random, val d: Float) : MsgSource() {
    companion object { const val SHOTS = 5 }
    var clock = 0f
    var t = 0f
    var shot = 0
    var phase = 0
    var phaseT = 0f
    var ph1 = 0f
    var ph2 = 0f
    var tu = .5f
    var tv = .5f
    var u = .5f
    var v = .5f
    var lu = .5f
    var lv = .5f
    var kx = .5f
    var total = 0f
    var good = true
    var finished = false
    var reported = false
    val r = .10f - .045f * d
    val w1 = 1.5f + 2.3f * d
    val w2 = 1.1f + 2.0f * d
    val keeper = d > .3f
    val score get() = total / SHOTS
    private val aspect = .4f

    init { newTarget() }

    private fun newTarget() {
        tu = if (rng.nextBoolean()) .16f + rng.nextFloat() * .14f else .70f + rng.nextFloat() * .14f
        tv = .2f + rng.nextFloat() * .55f
        ph1 = rng.nextFloat() * 6.28f
        ph2 = rng.nextFloat() * 6.28f
        t = 0f
    }

    fun tick(dt: Float) {
        if (finished) return
        clock += dt
        kx = .5f + .36f * sin(clock * (.9f + 1.6f * d))
        if (phase == 0) {
            t += dt
            u = .5f + .62f * sin(w1 * t + ph1)
            v = .5f + .62f * sin(w2 * t + ph2)
            // Si nadie patea, patea solo: el juego no queda esperando para siempre.
            if (t > 7f) shoot()
        } else {
            phaseT += dt
            if (phaseT > 1f) {
                shot++
                if (shot >= SHOTS) finished = true else { phase = 0; msg = ""; newTarget() }
            }
        }
    }

    fun shoot() {
        if (phase != 0 || finished) return
        phase = 1
        phaseT = 0f
        lu = u
        lv = v
        val dist = hypot(u - tu, (v - tv) * aspect)
        val inGoal = u in 0f..1f && v in 0f..1f
        val saved = keeper && inGoal && abs(u - kx) < .09f && v > .3f && dist > r * .6f
        val pts = when {
            !inGoal -> { msg = "¡Afuera!"; good = false; 0f }
            saved -> { msg = "¡Atajó el arquero!"; good = false; .12f }
            dist <= r -> { msg = "¡AL ÁNGULO!"; good = true; 1f }
            else -> { msg = "¡Gol!"; good = true; .3f + .35f * (1f - (dist / .5f).coerceAtMost(1f)) }
        }
        total += pts
    }

    fun draw(s: DrawScope) = with(s) {
        turf()
        val gw = size.width * .88f
        val gh = gw * aspect
        val gx = size.width * .06f
        val gy = size.height * .1f
        drawRect(Color(0x33FFFFFF), Offset(gx, gy), Size(gw, gh))
        for (i in 1 until 14) drawLine(Color(0x22FFFFFF), Offset(gx + gw * i / 14, gy), Offset(gx + gw * i / 14, gy + gh), 1.5f)
        for (i in 1 until 5) drawLine(Color(0x22FFFFFF), Offset(gx, gy + gh * i / 5), Offset(gx + gw, gy + gh * i / 5), 1.5f)
        drawRect(Color.White, Offset(gx, gy), Size(gw, gh), style = Stroke(size.width * .012f))
        if (keeper) {
            val kw = gw * .18f
            val kh = gh * .72f
            val kcx = gx + kx * gw
            drawRoundRect(Color(0xFFFFB020), Offset(kcx - kw / 2, gy + gh - kh), Size(kw, kh), CornerRadius(kw / 3))
            drawCircle(Color(0xFFE8BC98), kw * .26f, Offset(kcx, gy + gh - kh - kw * .12f))
        }
        if (phase == 0 || phaseT < .35f) {
            drawCircle(Good.copy(alpha = .28f), r * gw, Offset(gx + tu * gw, gy + tv * gh))
            drawCircle(Good, r * gw, Offset(gx + tu * gw, gy + tv * gh), style = Stroke(size.width * .008f))
        }
        val home = Offset(size.width / 2, size.height * .86f)
        val rb = size.width * .035f
        if (phase == 0) {
            val cx = gx + u * gw
            val cy = gy + v * gh
            val cr = size.width * .05f
            drawCircle(Color.White, cr, Offset(cx, cy), style = Stroke(3f))
            drawLine(Color.White, Offset(cx - cr * 1.4f, cy), Offset(cx + cr * 1.4f, cy), 3f)
            drawLine(Color.White, Offset(cx, cy - cr * 1.4f), Offset(cx, cy + cr * 1.4f), 3f)
            ball(home, rb)
        } else {
            val k = (phaseT / .35f).coerceIn(0f, 1f)
            val px = lerp(home.x, gx + lu * gw, k)
            val py = lerp(home.y, gy + lv * gh, k) - sin(k * 3.14f) * size.height * .05f
            ball(Offset(px, py), rb * lerp(1f, .55f, k))
        }
    }
}

@Composable
private fun FinishingGame(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { FinState(Random(seed), d) }
    val fx = LocalFx.current
    val watch = remember { SeqWatch() }
    var hud by remember { mutableStateOf("Tiro 1/${FinState.SHOTS}") }
    val frame = rememberFrame { dt ->
        st.tick(dt)
        val h = "Tiro ${min(st.shot + 1, FinState.SHOTS)}/${FinState.SHOTS}"
        if (h != hud) hud = h
        watch.react(fx, st.msgSeq, st.good, st.msg)
        if (st.finished && !st.reported) { st.reported = true; onFinish(st.score) }
    }
    GameShell("Definición", hud, "Toca para patear cuando la mira esté sobre el círculo verde.") {
        Box(Modifier.fillMaxSize().onPress { _, _, _ -> st.shoot() }) {
            PixelDraw(Modifier.fillMaxSize(), frame) { st.draw(this) }
        }
    }
}

// ------------------------------------------------------------------ 2. pase

internal class PassState(val rng: Random, val d: Float) : MsgSource() {
    companion object { const val ROUNDS = 10 }
    val px = floatArrayOf(.18f, .82f, .5f, .14f, .86f)
    val py = floatArrayOf(.3f, .3f, .17f, .58f, .58f)
    var clock = 0f
    var round = 0
    var target = 0
    var marked = -1
    var elapsed = 0f
    var gap = 0f
    var live = false
    var fb = -1
    var fbGood = true
    var total = 0f
    var finished = false
    var reported = false
    val limit = 1.8f - 1.05f * d
    val score get() = total / ROUNDS

    init { next() }

    private fun nodeX(i: Int) = px[i] + (if (d > .25f) .03f * sin(clock * (.8f + d) + i * 1.7f) else 0f)
    private fun nodeY(i: Int) = py[i] + (if (d > .25f) .02f * sin(clock * (.7f + d) + i * 2.3f) else 0f)
    fun foeX(i: Int) = .5f + .38f * sin(clock * (.7f + .7f * d) + i * 2.6f)
    fun foeY(i: Int) = .46f + i * .1f
    val foes = if (d > .3f) (if (d > .65f) 3 else 2) else 0
    fun nx(i: Int) = nodeX(i)
    fun ny(i: Int) = nodeY(i)

    private fun next() {
        if (round >= ROUNDS) { finished = true; return }
        target = rng.nextInt(5)
        marked = if (d > .5f && rng.nextFloat() < .45f) (target + 1 + rng.nextInt(4)) % 5 else -1
        elapsed = 0f
        live = true
        fb = -1
    }

    fun tick(dt: Float) {
        if (finished) return
        clock += dt
        if (live) {
            elapsed += dt
            if (elapsed >= limit) { msg = "¡Tarde!"; fbGood = false; live = false; gap = .55f; round++ }
        } else {
            gap -= dt
            if (gap <= 0f) { msg = ""; next() }
        }
    }

    fun tap(x: Float, y: Float) {
        if (!live || finished) return
        var best = -1
        var bd = .13f
        for (i in 0 until 5) {
            val dd = hypot(x - nodeX(i), (y - nodeY(i)) * 1.4f)
            if (dd < bd) { bd = dd; best = i }
        }
        if (best < 0) return
        live = false
        gap = .6f
        round++
        fb = best
        if (best != target) { msg = if (best == marked) "¡Estaba marcado!" else "¡Ese no era!"; fbGood = false; return }
        // ¿Hay un rival cruzando la línea de pase?
        var cut = false
        for (i in 0 until foes) {
            val ax = .5f; val ay = .88f
            val bx = nodeX(target); val by = nodeY(target)
            val ux = bx - ax; val uy = by - ay
            val l2 = ux * ux + uy * uy
            val tt = (((foeX(i) - ax) * ux + (foeY(i) - ay) * uy) / l2).coerceIn(0f, 1f)
            if (hypot(foeX(i) - (ax + ux * tt), (foeY(i) - (ay + uy * tt)) * 1.2f) < .075f) cut = true
        }
        if (cut) { msg = "¡Interceptado!"; fbGood = false; total += .15f; return }
        total += .55f + .45f * (1f - elapsed / limit)
        msg = if (elapsed < limit * .35f) "¡Pase perfecto!" else "Buen pase"
        fbGood = true
    }

    fun draw(s: DrawScope) = with(s) {
        turf()
        val w = size.width
        val h = size.height
        val r = w * .055f
        // La línea de pase hacia el objetivo.
        if (live) drawLine(Good.copy(alpha = .3f), Offset(w * .5f, h * .88f), Offset(nodeX(target) * w, nodeY(target) * h), w * .01f)
        for (i in 0 until foes) {
            val c = Offset(foeX(i) * w, foeY(i) * h)
            player(c, r * .9f, Color(0xFFD03030))
        }
        for (i in 0 until 5) {
            val c = Offset(nodeX(i) * w, nodeY(i) * h)
            val ring = when {
                fb == i -> if (fbGood) Good else Bad
                live && i == target -> Good
                live && i == marked -> Color(0xFFFFB020)
                else -> null
            }
            player(c, r, Color(0xFF3B82D6), ring)
            if (live && i == target) {
                val k = (1f - elapsed / limit).coerceIn(0f, 1f)
                drawCircle(Good, r * (1.3f + 1.4f * k), c, style = Stroke(w * .008f))
            }
            if (live && i == marked) drawLine(Color(0xFFFFB020), c - Offset(r, r), c + Offset(r, r), w * .008f)
        }
        player(Offset(w * .5f, h * .88f), r, Color(0xFF3B82D6))
        ball(Offset(w * .5f, h * .88f - r * 1.4f), r * .4f)
    }
}

@Composable
private fun PassingGame(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { PassState(Random(seed), d) }
    val fx = LocalFx.current
    val watch = remember { SeqWatch() }
    var hud by remember { mutableStateOf("Pase 1/${PassState.ROUNDS}") }
    val frame = rememberFrame { dt ->
        st.tick(dt)
        val h = "Pase ${min(st.round + 1, PassState.ROUNDS)}/${PassState.ROUNDS}"
        if (h != hud) hud = h
        watch.react(fx, st.msgSeq, st.fbGood, st.msg)
        if (st.finished && !st.reported) { st.reported = true; onFinish(st.score) }
    }
    GameShell("Pase", hud, "Toca al compañero en verde. Evita a los marcados (naranja) y a los rivales sobre la línea.") {
        Box(Modifier.fillMaxSize().onPress { o, w, h -> st.tap(o.x / w, o.y / h) }) {
            PixelDraw(Modifier.fillMaxSize(), frame) { st.draw(this) }
        }
    }
}

// ------------------------------------------------------------------ 3. regate

internal class Row3(val t: Float, val lanes: IntArray, val mover: Int) {
    var hit = false
    var passed = false
}

internal class DribState(val rng: Random, val d: Float) {
    val lanes = if (d < .55f) 3 else 4
    val duration = 16f + 6f * d
    val travel = 1.8f - .8f * d
    val gap = 1.25f - .6f * d
    val rows = ArrayList<Row3>()
    var clock = 0f
    var lane = lanes / 2
    var px = lane.toFloat()
    var hits = 0

    /** Filas que pasaron sin tocarte (para la racha). */
    var cleared = 0
    var invuln = 0f
    var finished = false
    var reported = false
    val yp = .8f
    val score get() = (1f - hits * .2f).coerceIn(0f, 1f)

    init {
        var tt = .6f
        while (tt < duration) {
            val k = if (d < .35f) 1 else if (rng.nextFloat() < d * .8f) min(2, lanes - 1) + (if (lanes == 4 && d > .8f && rng.nextFloat() < .3f) 1 else 0) else 1
            val set = (0 until lanes).shuffled(rng).take(k).toIntArray()
            val mover = if (k == 1 && d > .5f && rng.nextFloat() < .45f) (if (rng.nextBoolean()) 1 else -1) else 0
            rows += Row3(tt, set, if (mover != 0 && (set[0] + mover) in 0 until lanes) mover else 0)
            tt += gap * (.85f + rng.nextFloat() * .4f)
        }
    }

    fun laneX(row: Row3, l: Int, y: Float): Float {
        val k = ((y - .25f) / .4f).coerceIn(0f, 1f)
        return l + if (row.mover != 0 && row.lanes.size == 1) row.mover * k * k * (3 - 2 * k) else 0f
    }

    fun tick(dt: Float) {
        if (finished) return
        clock += dt
        invuln = max(0f, invuln - dt)
        px += (lane - px) * min(1f, 14f * dt)
        for (r in rows) {
            val y = (clock - r.t) / travel
            if (!r.hit && abs(y - yp) < .05f && invuln <= 0f) {
                for (l in r.lanes) if (abs(laneX(r, l, y) - px) < .62f) {
                    r.hit = true; hits++; invuln = .8f
                    break
                }
            }
            if (!r.passed && y > yp + .06f) {
                r.passed = true
                if (!r.hit) cleared++
            }
        }
        if (clock >= duration) finished = true
    }

    fun tap(x: Float) {
        lane = if (x < .5f) max(0, lane - 1) else min(lanes - 1, lane + 1)
    }

    fun draw(s: DrawScope) = with(s) {
        turf()
        val w = size.width
        val h = size.height
        val lw = w * .9f / lanes
        val x0 = w * .05f
        for (i in 0..lanes) drawLine(Color(0x44FFFFFF), Offset(x0 + lw * i, 0f), Offset(x0 + lw * i, h), 3f)
        val scroll = (clock * 420f) % 120f
        var yy = -120f + scroll
        while (yy < h) { drawLine(Color(0x22FFFFFF), Offset(x0, yy), Offset(x0 + lw * lanes, yy), 2f); yy += 120f }
        for (r in rows) {
            val y = (clock - r.t) / travel
            if (y < -.1f || y > 1.15f) continue
            for (l in r.lanes) {
                val cx = x0 + lw * (laneX(r, l, y) + .5f)
                val cy = y * h
                if (r.mover != 0) player(Offset(cx, cy), lw * .3f, Color(0xFFD03030))
                else {
                    val c = lw * .26f
                    drawPath(
                        androidx.compose.ui.graphics.Path().apply {
                            moveTo(cx, cy - c); lineTo(cx + c, cy + c * .8f); lineTo(cx - c, cy + c * .8f); close()
                        },
                        Color(0xFFFF7A1A),
                    )
                }
            }
        }
        val pc = Offset(x0 + lw * (px + .5f), yp * h)
        if (invuln <= 0f || ((invuln * 10f).toInt() % 2 == 0)) {
            player(pc, lw * .3f, Color(0xFF3B82D6))
            ball(Offset(pc.x, pc.y - lw * .42f), lw * .12f)
        }
        // Avance.
        drawRect(Color(0x55000000), Offset(0f, h - 8f), Size(w, 8f))
        drawRect(Good, Offset(0f, h - 8f), Size(w * (clock / duration).coerceIn(0f, 1f), 8f))
    }
}

@Composable
private fun DribblingGame(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { DribState(Random(seed), d) }
    val fx = LocalFx.current
    var hud by remember { mutableStateOf("Choques 0") }
    val seen = remember { IntArray(2) }
    val frame = rememberFrame { dt ->
        st.tick(dt)
        val h = "Choques ${st.hits}"
        if (h != hud) hud = h
        // Cada fila esquivada suma a la racha; un choque la corta con sacudida.
        val px = .05f + .9f * (st.px + .5f) / st.lanes
        if (st.hits != seen[0]) { seen[0] = st.hits; fx?.hit(false, px, st.yp, "¡Choque!") }
        if (st.cleared != seen[1]) { seen[1] = st.cleared; fx?.nice(px, st.yp) }
        if (st.finished && !st.reported) { st.reported = true; onFinish(st.score) }
    }
    GameShell("Regate", hud, "Toca la mitad izquierda o derecha para cambiar de carril.") {
        Box(Modifier.fillMaxSize().onPress { o, w, _ -> st.tap(o.x / w) }) {
            PixelDraw(Modifier.fillMaxSize(), frame) { st.draw(this) }
        }
    }
}

// ------------------------------------------------------------------ 4. velocidad

internal class SprintState(val rng: Random, val d: Float) {
    val runTime = 5f
    val target = 14f + 14f * d
    var phase = 0
    var tt = 0f
    val waitT = 1.2f + rng.nextFloat() * 1.4f
    var goT = 0f
    var react = 1f
    var falseStart = false
    var runT = 0f
    var steps = 0
    var last = -1
    var stumbles = 0
    var flash = 0f
    var finished = false
    var reported = false
    val score: Float
        get() {
            val rs = if (falseStart) 0f else (1f - (react - .3f) / .6f).coerceIn(0f, 1f)
            return (.15f * rs + .85f * min(1f, steps / target)).coerceIn(0f, 1f)
        }

    fun tick(dt: Float) {
        flash = max(0f, flash - dt)
        when (phase) {
            0 -> { tt += dt; if (tt >= waitT) phase = 1 }
            1 -> {
                goT += dt
                // Si nadie reacciona a la señal, arranca igual (sin puntos de reacción): el juego nunca se queda esperando.
                if (goT > 2.5f) { react = goT; phase = 2; steps = 0; last = -1 }
            }
            2 -> { runT += dt; if (runT >= runTime) { phase = 3; finished = true } }
        }
    }

    fun tap(side: Int) {
        when (phase) {
            0 -> falseStart = true
            1 -> { react = goT; phase = 2; steps = 1; last = side }
            2 -> if (side != last) { steps++; last = side } else { stumbles++; flash = .25f }
        }
    }

    fun draw(s: DrawScope) = with(s) {
        turf()
        val w = size.width
        val h = size.height
        val off = (steps * 36f) % 90f
        var yy = -90f + off
        while (yy < h) { drawLine(Color(0x22FFFFFF), Offset(0f, yy), Offset(w, yy), 3f); yy += 90f }
        val k = (steps / target).coerceIn(0f, 1f)
        val cy = h * (.8f - .55f * k)
        player(Offset(w / 2, cy), w * .07f, Color(0xFF3B82D6))
        drawRect(Color(0x44FFFFFF), Offset(w * .93f, h * .1f), Size(w * .02f, h * .7f))
        drawCircle(Good, w * .02f, Offset(w * .94f, h * (.8f - .7f * k)))
        if (flash > 0f) drawRect(Bad.copy(alpha = flash * 1.2f), Offset.Zero, size)
    }
}

@Composable
private fun SprintGame(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { SprintState(Random(seed), d) }
    val fx = LocalFx.current
    var hud by remember { mutableStateOf("") }
    var big by remember { mutableStateOf("Preparados…") }
    val seen = remember { IntArray(3) }
    val frame = rememberFrame { dt ->
        st.tick(dt)
        val h = if (st.phase >= 2) "${st.steps} pasos · ${max(0f, st.runTime - st.runT).toInt() + 1}s" else ""
        if (h != hud) hud = h
        val b = when (st.phase) { 0 -> if (st.falseStart) "¡Te adelantaste!" else "Preparados…"; 1 -> "¡YA!"; else -> "" }
        if (b != big) {
            big = b
            if (st.phase == 1 && fx != null) {
                // La señal: destello y pitido para reaccionar a ella (se ve y se escucha).
                fx.flash(Color.White, .3f)
                GameAudio.play(Sfx.GO)
            }
        }
        // Cada paso bien alternado suma a la racha (y el tono sube); repetir el mismo lado la corta.
        if (st.steps != seen[0]) { seen[0] = st.steps; if (st.steps > 0) fx?.nice(.5f, .6f - .35f * (st.steps / st.target).coerceIn(0f, 1f)) }
        if (st.stumbles != seen[1]) { seen[1] = st.stumbles; fx?.hit(false, .5f, .5f, "¡Trastabillas!") }
        val fs = if (st.falseStart) 1 else 0
        if (fs != seen[2]) { seen[2] = fs; fx?.hit(false, .5f, .4f, "¡Te adelantaste!") }
        if (st.finished && !st.reported) { st.reported = true; onFinish(st.score) }
    }
    GameShell("Velocidad", hud, "Alterna IZQ y DER. Si repites el mismo lado, trastabillas.") {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                PixelDraw(Modifier.fillMaxSize(), frame) { st.draw(this) }
                CenterText(big, if (big == "¡YA!") C.Lime else C.Text, 48)
            }
            Row(Modifier.fillMaxWidth().height(170.dp)) {
                for (side in 0..1) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxSize()
                            .padding(6.dp)
                            .background(if (side == st.last) C.Surface2 else C.Surface, PxShape)
                            .onPress { _, _, _ -> st.tap(side) },
                        contentAlignment = Alignment.Center,
                    ) { Text(if (side == 0) "IZQ" else "DER", style = T.Display.copy(fontSize = 48.sp, color = C.Lime)) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ 5. marca

internal class DefState(val rng: Random, val d: Float) : MsgSource() {
    companion object { const val ROUNDS = 6 }
    var round = 0
    var phase = 0
    var t = 0f
    var ph = 0f
    var phi = 0f
    var phi2 = 0f
    var gapT = 0f
    var good = true
    var total = 0f
    var finished = false
    var reported = false
    val limit = 5f
    val zoneW = .26f - .13f * d
    val score get() = total / ROUNDS
    val x get() = .5f + .4f * sin(ph)
    val zoneC get() = .5f + (if (d > .55f) .12f * sin(t * .9f + phi2) else 0f)

    init { start() }

    private fun start() {
        t = 0f
        ph = rng.nextFloat() * 6.28f
        phi = rng.nextFloat() * 6.28f
        phi2 = rng.nextFloat() * 6.28f
        phase = 0
    }

    fun tick(dt: Float) {
        if (finished) return
        if (phase == 0) {
            t += dt
            val w = (1.6f + 1.8f * d) * (1f + .7f * d * sin(1.9f * t + phi))
            ph += w * dt
            if (t >= limit) end("Se te escapó", false, 0f)
        } else {
            gapT -= dt
            if (gapT <= 0f) {
                round++
                if (round >= ROUNDS) finished = true else { msg = ""; start() }
            }
        }
    }

    private fun end(m: String, g: Boolean, pts: Float) {
        msg = m; good = g; total += pts; phase = 1; gapT = .8f
    }

    fun tap() {
        if (phase != 0 || finished) return
        val off = abs(x - zoneC)
        if (off < zoneW / 2f) end("¡Quite limpio!", true, 1f - .45f * off / (zoneW / 2f))
        else end(if (x > zoneC) "Llegaste tarde: falta" else "Te lanzaste antes: lo pasó", false, 0f)
    }

    fun draw(s: DrawScope) = with(s) {
        turf()
        val w = size.width
        val h = size.height
        val zc = zoneC * w
        val zw = zoneW * w
        drawRect(Good.copy(alpha = .16f), Offset(zc - zw / 2, h * .22f), Size(zw, h * .6f))
        drawRect(Good, Offset(zc - zw / 2, h * .22f), Size(zw, h * .6f), style = Stroke(3f))
        player(Offset(zc, h * .74f), w * .06f, Color(0xFF3B82D6))
        val ax = x * w
        player(Offset(ax, h * .38f), w * .06f, Color(0xFFD03030))
        ball(Offset(ax + sin(ph * 2f) * w * .035f, h * .38f + w * .07f), w * .022f)
        drawRect(Color(0x55000000), Offset(0f, h - 8f), Size(w, 8f))
        drawRect(Color(0xFFFFB020), Offset(0f, h - 8f), Size(w * ((limit - t) / limit).coerceIn(0f, 1f), 8f))
    }
}

@Composable
private fun DefendingGame(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { DefState(Random(seed), d) }
    val fx = LocalFx.current
    val watch = remember { SeqWatch() }
    var hud by remember { mutableStateOf("Duelo 1/${DefState.ROUNDS}") }
    val frame = rememberFrame { dt ->
        st.tick(dt)
        val h = "Duelo ${min(st.round + 1, DefState.ROUNDS)}/${DefState.ROUNDS}"
        if (h != hud) hud = h
        watch.react(fx, st.msgSeq, st.good, st.msg)
        if (st.finished && !st.reported) { st.reported = true; onFinish(st.score) }
    }
    GameShell("Marca", hud, "Toca para quitar la pelota cuando el atacante cruce la zona verde.") {
        Box(Modifier.fillMaxSize().onPress { _, _, _ -> st.tap() }) {
            PixelDraw(Modifier.fillMaxSize(), frame) { st.draw(this) }
        }
    }
}

// ------------------------------------------------------------------ 6. gimnasio

internal class GymState(val rng: Random, val d: Float) : MsgSource() {
    companion object { const val REPS = 12 }
    val beats = FloatArray(REPS)
    val result = FloatArray(REPS) { -1f }
    var clock = 0f
    var finished = false
    var reported = false
    var good = true
    var lift = 0f
    val lead = 1.05f
    val perfect = .10f - .045f * d
    val okWin = .24f - .08f * d
    val score get() = result.sum() / REPS

    init {
        var tt = 1.6f
        val iv = 1.15f - .5f * d
        for (i in 0 until REPS) {
            beats[i] = tt
            val f = if (d > .5f) listOf(1f, 1.35f, .8f)[rng.nextInt(3)] else 1f
            tt += iv * f
        }
    }

    fun tick(dt: Float) {
        if (finished) return
        clock += dt
        lift = max(0f, lift - dt * 2.5f)
        for (i in 0 until REPS) if (result[i] < 0f && clock > beats[i] + okWin + .1f) { result[i] = 0f; msg = "Fallaste la repetición"; good = false }
        if (clock > beats[REPS - 1] + .8f) finished = true
    }

    fun tap() {
        var best = -1
        var be = 9f
        for (i in 0 until REPS) if (result[i] < 0f) {
            val e = abs(clock - beats[i])
            if (e < be) { be = e; best = i }
        }
        if (best < 0 || be > .45f) return
        when {
            be <= perfect -> { result[best] = 1f; msg = "¡Perfecta!"; good = true }
            be <= okWin -> { result[best] = .6f; msg = if (clock < beats[best]) "Un poco antes" else "Un poco tarde"; good = true }
            else -> { result[best] = .2f; msg = "Fuera de ritmo"; good = false }
        }
        lift = 1f
    }

    fun draw(s: DrawScope) = with(s) {
        drawRect(Color(0xFF101A14))
        val w = size.width
        val h = size.height
        val c = Offset(w / 2, h * .62f)
        val r = w * .13f
        drawCircle(Good.copy(alpha = .15f), r, c)
        drawCircle(Good, r, c, style = Stroke(w * .01f))
        var shown = 0
        for (i in 0 until REPS) {
            if (result[i] >= 0f) continue
            val k = 1f - (beats[i] - clock) / lead
            if (k < 0f) break
            val rr = r + (w * .42f - r) * (1f - k.coerceIn(0f, 1f))
            drawCircle(Color.White.copy(alpha = .35f + .65f * k.coerceIn(0f, 1f)), rr.coerceAtLeast(r * .6f), c, style = Stroke(w * .012f))
            if (++shown >= 2) break
        }
        // Barra con discos: sube con cada repetición.
        val by = h * .22f - lift * h * .1f
        drawLine(Color(0xFFBBBBBB), Offset(w * .2f, by), Offset(w * .8f, by), w * .012f)
        for (sx in listOf(.26f, .74f)) {
            drawRoundRect(Color(0xFF444C48), Offset(w * sx - w * .03f, by - w * .09f), Size(w * .06f, w * .18f), CornerRadius(8f))
            drawRoundRect(Color(0xFF2B312E), Offset(w * sx - w * .03f + (if (sx < .5f) -w * .05f else w * .06f), by - w * .06f), Size(w * .04f, w * .12f), CornerRadius(8f))
        }
        // Progreso.
        val done = result.count { it >= 0f }
        drawRect(Color(0x55000000), Offset(0f, h - 8f), Size(w, 8f))
        drawRect(Good, Offset(0f, h - 8f), Size(w * done / REPS, 8f))
    }
}

@Composable
private fun GymGame(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { GymState(Random(seed), d) }
    val fx = LocalFx.current
    val watch = remember { SeqWatch() }
    var hud by remember { mutableStateOf("Rep 0/${GymState.REPS}") }
    val frame = rememberFrame { dt ->
        st.tick(dt)
        val h = "Rep ${st.result.count { it >= 0f }}/${GymState.REPS}"
        if (h != hud) hud = h
        watch.react(fx, st.msgSeq, st.good, st.msg)
        if (st.finished && !st.reported) { st.reported = true; onFinish(st.score) }
    }
    GameShell("Gimnasio", hud, "Toca justo cuando el aro blanco llega al círculo verde.") {
        Box(Modifier.fillMaxSize().onPress { _, _, _ -> st.tap() }) {
            PixelDraw(Modifier.fillMaxSize(), frame) { st.draw(this) }
        }
    }
}

// ------------------------------------------------------------------ 7. video y táctica

internal class VideoState(val rng: Random, val d: Float) : MsgSource() {
    companion object { const val ROUNDS = 3 }
    val cols = if (d < .5f) 3 else 4
    val cells = cols * 3
    val flash = .65f - .3f * d
    var round = 0
    var seq = IntArray(0)
    var reversed = false
    var phase = 0
    var pt = 0f
    var idx = 0
    var hot = -1
    var fbCell = -1
    var fbGood = true
    var good = true
    var fbT = 0f
    var total = 0f
    var finished = false
    var reported = false
    var info = ""
    val score get() = total / ROUNDS

    init { begin() }

    private fun begin() {
        val n = 3 + round + (d * 3f).toInt()
        var prev = -1
        seq = IntArray(n) {
            var c: Int
            do { c = rng.nextInt(cells) } while (c == prev)
            prev = c
            c
        }
        reversed = d > .6f && round == ROUNDS - 1
        info = if (reversed) "¡EN ORDEN INVERSO!" else "Memoriza el orden"
        phase = 0; pt = 0f; idx = 0; hot = -1
    }

    private fun expected(i: Int) = if (reversed) seq[seq.size - 1 - i] else seq[i]

    private fun endRound(correct: Int) {
        total += correct.toFloat() / seq.size
        phase = 3; pt = 0f; hot = -1
    }

    /** Cuánto se espera la respuesta: más corta con secuencias cortas, pero nunca queda esperando para siempre. */
    private fun answerTime() = 5f + 1.6f * seq.size

    fun tick(dt: Float) {
        if (finished) return
        fbT = max(0f, fbT - dt)
        pt += dt
        when (phase) {
            0 -> if (pt > .9f) { phase = 1; pt = 0f }
            1 -> {
                val step = flash + .22f
                val i = (pt / step).toInt()
                if (i >= seq.size) { phase = 2; pt = 0f; idx = 0; hot = -1; info = if (reversed) "Ahora, al revés" else "Repite la secuencia" }
                else hot = if (pt - i * step < flash) seq[i] else -1
            }
            2 -> if (pt > answerTime()) {
                good = false
                msg = "Se acabó el tiempo"
                endRound(idx)
            }
            3 -> if (pt > 1f) {
                round++
                if (round >= ROUNDS) finished = true else begin()
            }
        }
    }

    fun tap(x: Float, y: Float) {
        if (phase != 2) return
        val gx = ((x - .08f) / .84f * cols).toInt()
        val gy = ((y - .1f) / .8f * 3).toInt()
        if (gx !in 0 until cols || gy !in 0 until 3) return
        val cell = gy * cols + gx
        fbCell = cell
        fbT = .3f
        if (cell == expected(idx)) {
            fbGood = true
            good = true
            idx++
            if (idx >= seq.size) {
                msg = "¡Secuencia perfecta!"
                endRound(seq.size)
            } else msg = "¡Bien!"
        } else {
            fbGood = false
            good = false
            msg = "Era otro jugador"
            endRound(idx)
        }
    }

    fun draw(s: DrawScope) = with(s) {
        turf()
        val w = size.width
        val h = size.height
        drawRect(Color(0x66FFFFFF), Offset(w * .04f, h * .06f), Size(w * .92f, h * .88f), style = Stroke(3f))
        drawLine(Color(0x44FFFFFF), Offset(w * .04f, h * .5f), Offset(w * .96f, h * .5f), 3f)
        drawCircle(Color(0x44FFFFFF), w * .12f, Offset(w / 2, h * .5f), style = Stroke(3f))
        for (c in 0 until cells) {
            val cx = w * (.08f + .84f * ((c % cols) + .5f) / cols)
            val cy = h * (.1f + .8f * ((c / cols) + .5f) / 3f)
            val lit = c == hot
            val fb = fbT > 0f && c == fbCell
            val col = when {
                lit -> Good
                fb -> if (fbGood) Good else Bad
                else -> Color(0xFF3B82D6)
            }
            if (lit || fb) drawCircle(col.copy(alpha = .3f), w * .1f, Offset(cx, cy))
            player(Offset(cx, cy), w * .05f, col)
        }
    }
}

@Composable
private fun VideoGame(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { VideoState(Random(seed), d) }
    val fx = LocalFx.current
    val watch = remember { SeqWatch() }
    var hud by remember { mutableStateOf("Ronda 1/${VideoState.ROUNDS}") }
    var info by remember { mutableStateOf("") }
    val frame = rememberFrame { dt ->
        st.tick(dt)
        val h = "Ronda ${min(st.round + 1, VideoState.ROUNDS)}/${VideoState.ROUNDS}"
        if (h != hud) hud = h
        if (st.info != info) info = st.info
        watch.react(fx, st.msgSeq, st.good, st.msg)
        if (st.finished && !st.reported) { st.reported = true; onFinish(st.score) }
    }
    GameShell("Video y táctica", hud, "Repite el orden en que se iluminan los jugadores.") {
        Box(Modifier.fillMaxSize().onPress { o, w, h -> st.tap(o.x / w, o.y / h) }) {
            PixelDraw(Modifier.fillMaxSize(), frame) { st.draw(this) }
            Box(Modifier.align(Alignment.TopCenter).padding(top = 6.dp)) {
                Text(info, style = T.Title.copy(color = if (st.reversed) C.Amber else C.Text), modifier = Modifier.background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
    }
}
