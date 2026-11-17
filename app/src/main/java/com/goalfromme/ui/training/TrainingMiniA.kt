package com.goalfromme.ui.training

import com.goalfromme.ui.*

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.goalfromme.scene.Pose
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ====================================================================== DEFINICIÓN

/** Seis penales: elegir zona del arco; el arquero aprende hacia dónde sueles tirar, llega con la punta de los dedos y los ángulos se van afuera. */
internal class PenaltyGame(val rng: Random, val d: Float) : Mini() {
    private val shots = 6
    private var n = 0
    private var sum = 0f
    private var phase = 0
    private var t = 0f
    private var pick = -1
    private var keeper = -1
    private var diveTo = -1
    private val counts = IntArray(6)
    private var result = 0
    override val score get() = (sum / shots).coerceIn(0f, 1f)

    // Arco: x .12..88, y .12..48. Zonas 3 columnas x 2 filas.
    private fun cellCenter(c: Int) = Offset(.12f + .76f * ((c % 3) + .5f) / 3f, .12f + .36f * ((c / 3) + .5f) / 2f)

    override fun tick(dt: Float) {
        hud = "Penal ${min(n + 1, shots)}/$shots · goles ${sum.toInt()}"
        if (phase == 0) return
        t += dt
        if (phase == 1 && t > .8f) { phase = 2; t = 0f }
        else if (phase == 2 && t > 1.0f) {
            msg = ""
            n++
            phase = 0
            if (n >= shots) finished = true
        }
    }

    override fun tap(x: Float, y: Float) {
        if (phase != 0 || finished) return
        if (x !in .1f..0.9f || y !in .1f..0.5f) return
        val col = (((x - .12f) / .76f) * 3).toInt().coerceIn(0, 2)
        val row = if (y < .3f) 0 else 1
        pick = row * 3 + col
        // El arquero lee tus hábitos: cuanto más difícil, más seguido adivina y más pesa lo que ya tiraste.
        val weights = DoubleArray(6) { 1.0 + d * 4.0 * counts[it] }
        keeper = if (rng.nextFloat() < .35f + .5f * d) {
            var r = rng.nextDouble() * weights.sum()
            var k = 0
            while (k < 5 && r > weights[k]) { r -= weights[k]; k++ }
            k
        } else rng.nextInt(6)
        counts[pick]++
        val corner = row == 0 && col != 1
        // Si se tira cerca de donde adivinó, llega con la punta de los dedos.
        val reach = keeper != pick && keeper / 3 == row && abs(keeper % 3 - col) == 1 && rng.nextFloat() < .1f + .25f * d
        val post = rng.nextFloat() < (if (corner) .12f + .33f * d else .04f)
        // Arriba hay riesgo de que se vaya por encima del travesaño.
        val over = row == 0 && rng.nextFloat() < .04f + .10f * d
        result = when {
            keeper == pick || reach -> 0
            post -> 1
            over -> 3
            else -> 2
        }
        diveTo = if (result == 0) pick else keeper
        when (result) {
            2 -> { sum += 1f; msg = "¡GOL!"; good = true }
            0 -> { msg = "¡Lo atajó!"; good = false }
            1 -> { msg = "¡Al palo!"; good = false }
            else -> { msg = "¡Afuera!"; good = false }
        }
        phase = 1
        t = 0f
    }

    override fun draw(s: DrawScope) = with(s) {
        val w = size.width
        goalView(.12f, .12f, .76f, .36f)
        // Las zonas del arco (donde se elige tirar) y cuánto usaste cada una.
        for (i in 1..2) drawLine(Color(0x33FFFFFF), px(.12f + .76f * i / 3f, .12f), px(.12f + .76f * i / 3f, .48f), 1f)
        drawLine(Color(0x33FFFFFF), px(.12f, .3f), px(.88f, .3f), 1f)
        for (c in 0 until 6) if (counts[c] > 0) drawCircle(Bad.copy(alpha = (.14f * counts[c]).coerceAtMost(.5f)), w * .06f, px(cellCenter(c).x, cellCenter(c).y))
        // Arquero: se mueve sobre la línea y, cuando patean, se tira hacia el lado que eligió.
        val kh = size.height * .18f
        val lineY = .48f
        // Tiempo desde el remate: no se reinicia al pasar de la fase 1 a la 2 (si no, el tiro se repetía).
        val at = if (phase == 1) t else .8f + t
        if (phase == 0 || diveTo < 0) {
            athlete(7, Who.KEEPER, px(.5f, lineY), height = kh, heading = Facing.DOWN, moving = true, pace = .7f)
        } else {
            val k = (at / .45f).coerceIn(0f, 1f)
            val c = cellCenter(diveTo)
            val fx = .5f + (c.x - .5f) * k
            val up = if (diveTo / 3 == 0) k * size.height * .12f else 0f
            athlete(7, Who.KEEPER, px(fx, lineY), height = kh, heading = Facing.DOWN, pose = Pose.DIVE, poseT = at, lift = up, diveDir = if (c.x >= .5f) 1f else -1f)
        }
        // Pelota y tu jugador (de espaldas, con la pelota en el punto penal).
        val target = when {
            pick < 0 -> Offset(.5f, .3f)
            result == 3 -> Offset(cellCenter(pick).x, .06f)
            // Al palo: la pelota va al poste más cercano, no adentro del arco.
            result == 1 -> Offset(if (pick % 3 == 2) .88f else if (pick % 3 == 0) .12f else cellCenter(pick).x, if (pick % 3 == 1) .12f else cellCenter(pick).y)
            else -> cellCenter(pick)
        }
        val bp = if (phase == 0 || pick < 0) Offset(.5f, .78f) else {
            val k = (at / .4f).coerceIn(0f, 1f)
            Offset(.5f + (target.x - .5f) * k, .78f + (target.y - .78f) * k)
        }
        athlete(0, Who.ME, px(.43f, .985f), height = w * .34f, heading = Facing.UP, pose = if (phase == 1 && t < .5f) Pose.KICK else Pose.IDLE, poseT = t)
        pixelBall(px(bp.x, bp.y), w * .028f, spin = at * 14f)
    }
}

@Composable
internal fun PenaltyScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { PenaltyGame(Random(seed), d) }
    MiniHost("Penales", "Toca la zona del arco donde quieres patear.", st, onFinish)
}

/** Blancos que aparecen en el arco y se esfuman. */
internal class TargetsGame(val rng: Random, val d: Float) : Mini() {
    private val total = 14
    private var spawned = 0
    private var hits = 0
    internal var x = 0f
        private set
    internal var y = 0f
        private set
    private var life = 0f
    internal var alive = false
        private set
    private var gap = .6f
    private var kickAge = 9f
    private var shotX = .5f
    private var shotY = .86f
    private val r get() = .072f - .030f * d
    private val maxLife get() = 1.25f - .6f * d
    override val score get() = (hits.toFloat() / total).coerceIn(0f, 1f)

    override fun tick(dt: Float) {
        hud = "Blancos $hits/$total"
        kickAge += dt
        if (finished) return
        if (alive) {
            life -= dt
            if (life <= 0f) { alive = false; gap = .22f; msg = "" }
        } else {
            gap -= dt
            if (gap <= 0f) {
                if (spawned >= total) { finished = true; return }
                spawned++
                x = .15f + rng.nextFloat() * .7f
                y = .12f + rng.nextFloat() * .5f
                life = maxLife
                alive = true
            }
        }
    }

    override fun tap(x0: Float, y0: Float) {
        if (!alive || finished) return
        kickAge = 0f
        shotX = x0; shotY = y0
        if (dist(x0, y0, x, y) < r * 1.15f) { hits++; alive = false; gap = .2f; msg = "¡Al ángulo!"; good = true }
        else {
            // Un tiro errado le quita tiempo al blanco: así no sirve tocar a lo loco por todo el arco.
            life -= MISS_COST
            msg = "Fallaste"
            good = false
        }
    }

    private companion object { const val MISS_COST = .35f }

    override fun draw(s: DrawScope) = with(s) {
        val w = size.width
        goalView(.08f, .08f, .84f, .6f)
        if (alive) {
            val rr = rh(r)
            val k = (life / maxLife).coerceIn(0f, 1f)
            drawCircle(Bad, rr, px(x, y))
            drawCircle(Color.White, rr * .66f, px(x, y))
            drawCircle(Bad, rr * .33f, px(x, y))
            drawCircle(Good, rr * (1f + .6f * k), px(x, y), style = Stroke(w * .008f))
        }
        athlete(0, Who.ME, px(.4f, .995f), height = w * .3f, heading = Facing.UP, pose = if (kickAge < .35f) Pose.KICK else Pose.IDLE, poseT = kickAge)
        // La pelota vuela hacia donde tocaste y vuelve al punto de remate.
        val k = (kickAge / .3f).coerceIn(0f, 1f)
        val bp = if (kickAge < .45f) px(lerp(.5f, shotX, k), lerp(.86f, shotY, k)) else px(.5f, .86f)
        pixelBall(bp, w * .03f * (1f - .45f * if (kickAge < .45f) k else 0f), spin = kickAge * 14f)
    }
}

@Composable
internal fun TargetsScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { TargetsGame(Random(seed), d) }
    MiniHost("Tiro a los blancos", "Toca los blancos antes de que se esfumen.", st, onFinish)
}

// ====================================================================== PASE

/** Tocar a los compañeros en orden numérico; se mueven por la cancha y con nivel corren más rápido. */
internal class ChainGame(val rng: Random, val d: Float) : Mini() {
    private val rounds = 3
    internal val count = 6 + (d * 4).toInt()
    private var round = 0
    internal var next = 1
        private set
    private var timeLeft = 0f
    internal var limit = 0f
        private set
    private var flash = 0f
    private var pause = 0f
    private var sum = 0f
    internal val xs = FloatArray(count)
    internal val ys = FloatArray(count)
    private val vx = FloatArray(count)
    private val vy = FloatArray(count)
    private var passAge = 9f
    private var passFrom = Offset(.5f, .93f)
    private var passTo = Offset(.5f, .5f)
    override val score get() = (sum / rounds).coerceIn(0f, 1f)

    init { layout() }

    private fun layout() {
        limit = count * (1.3f - .55f * d)
        timeLeft = limit
        next = 1
        for (i in 0 until count) {
            var ok: Boolean
            var tries = 0
            do {
                xs[i] = .12f + rng.nextFloat() * .76f
                ys[i] = .12f + rng.nextFloat() * .66f
                ok = (0 until i).all { dist(xs[it], ys[it], xs[i], ys[i]) > .13f }
            } while (!ok && ++tries < 60)
            val a = rng.nextFloat() * 6.28f
            val sp = .035f + .075f * d
            vx[i] = cos(a) * sp
            vy[i] = sin(a) * sp
        }
    }

    private fun endRound(done: Boolean) {
        val frac = if (done) .5f + .5f * (timeLeft / limit).coerceIn(0f, 1f) else .5f * (next - 1) / count
        sum += frac
        round++
        msg = if (done) "¡Cadena completa!" else "Se acabó el tiempo"
        good = done
        pause = 1.1f
    }

    override fun tick(dt: Float) {
        hud = "Ronda ${min(round + 1, rounds)}/$rounds · ${max(0f, timeLeft).toInt() + 1}s"
        flash = max(0f, flash - dt)
        passAge += dt
        if (finished) return
        if (pause > 0f) {
            pause -= dt
            if (pause <= 0f) { msg = ""; if (round >= rounds) finished = true else layout() }
            return
        }
        timeLeft -= dt
        for (i in 0 until count) {
            xs[i] += vx[i] * dt; ys[i] += vy[i] * dt
            if (xs[i] < .1f) vx[i] = abs(vx[i]) else if (xs[i] > .9f) vx[i] = -abs(vx[i])
            if (ys[i] < .1f) vy[i] = abs(vy[i]) else if (ys[i] > .78f) vy[i] = -abs(vy[i])
        }
        if (timeLeft <= 0f) endRound(false)
    }

    override fun tap(x: Float, y: Float) {
        if (pause > 0f || finished) return
        var best = -1
        var bd = .09f
        for (i in 0 until count) { val dd = dist(x, y, xs[i], ys[i]); if (dd < bd) { bd = dd; best = i } }
        if (best < 0) return
        if (best + 1 == next) {
            passFrom = if (next == 1) Offset(.5f, .93f) else Offset(xs[next - 2], ys[next - 2])
            passTo = Offset(xs[best], ys[best])
            passAge = 0f
            next++
            if (next > count) endRound(true)
        } else { timeLeft -= 1.2f; flash = .3f }
    }

    override fun draw(s: DrawScope) = with(s) {
        pitchGround(0f, 52.5f, 9f)
        val w = size.width
        val sh = w * .13f
        for (i in 0 until count) {
            val done = i + 1 < next
            val isNext = i + 1 == next
            val c = px(xs[i], ys[i])
            val heading = if (abs(vx[i]) + abs(vy[i]) > .001f) atan2(vy[i], vx[i]) else Facing.DOWN
            athlete(i, Who.MATE, Offset(c.x, c.y + sh * .4f), height = sh, heading = heading, moving = !done, ring = if (isNext) Good else null)
            if (isNext) caret(c.x, c.y - sh * .75f - 18f, Good)
            drawNumber(i + 1, Offset(c.x, c.y - sh * .75f), w * .011f, if (done) Color(0x88FFFFFF) else Color.White)
        }
        // Tú, abajo, repartiendo: la pelota va de pie en pie.
        athlete(99, Who.ME, px(.5f, .995f), height = sh * 1.25f, heading = Facing.UP, pose = if (passAge < .3f) Pose.KICK else Pose.IDLE, poseT = passAge)
        val bp = if (passAge < .25f) {
            val k = passAge / .25f
            Offset(passFrom.x + (passTo.x - passFrom.x) * k, passFrom.y + (passTo.y - passFrom.y) * k).let { px(it.x, it.y + .03f) }
        } else if (next > 1 && next <= count + 1) px(xs[(next - 2).coerceAtLeast(0)], ys[(next - 2).coerceAtLeast(0)] + .03f) else px(.54f, .96f)
        pixelBall(bp, w * .016f, spin = passAge * 12f)
        if (flash > 0f) drawRect(Bad.copy(alpha = flash * .5f), Offset.Zero, size)
    }
}

@Composable
internal fun ChainScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { ChainGame(Random(seed), d) }
    MiniHost("Cadena de pases", "Toca a los compañeros en orden: 1, 2, 3…", st, onFinish)
}

/** Una mira barre de lado a lado: tocar cuando apunta al compañero iluminado. */
internal class AimPassGame(val rng: Random, val d: Float) : Mini() {
    private val rounds = 10
    internal val angles = floatArrayOf(-50f, -25f, 0f, 25f, 50f)
    private var round = 0
    internal var target = 2
        private set
    private var clock = 0f
    private var wait = 0f
    private var sum = 0f
    private var shot = Float.NaN
    private var passAge = 9f
    internal val tol get() = 7.5f - 3f * d
    private val omega get() = 2.0f + 2.2f * d
    override val score get() = (sum / rounds).coerceIn(0f, 1f)

    init { target = rng.nextInt(5) }
    internal fun aim() = 62f * sin(clock * omega)

    override fun tick(dt: Float) {
        hud = "Pase ${min(round + 1, rounds)}/$rounds"
        if (finished) return
        clock += dt
        passAge += dt
        if (wait > 0f) {
            wait -= dt
            if (wait <= 0f) {
                msg = ""; shot = Float.NaN
                if (round >= rounds) finished = true
                else { var t: Int; do { t = rng.nextInt(5) } while (t == target); target = t }
            }
        }
    }

    override fun tap(x: Float, y: Float) {
        if (wait > 0f || finished) return
        val a = aim()
        shot = a
        passAge = 0f
        val e = abs(a - angles[target])
        when {
            e <= tol -> { sum += 1f; msg = "¡Al pie!"; good = true }
            e <= tol * 2f -> { sum += .5f; msg = "Un poco larga"; good = true }
            else -> { msg = "Pase perdido"; good = false }
        }
        round++
        wait = .7f
    }

    override fun draw(s: DrawScope) = with(s) {
        pitchGround(0f, 52.5f, 9f)
        val w = size.width
        val sh = w * .14f
        val base = px(.5f, .9f)
        // El abanico entra en el ancho: si no, los compañeros de los costados (y la mira) quedaban fuera de la pantalla.
        val len = min(size.height * .64f, size.width * .44f / sin(Math.toRadians(62.0)).toFloat())
        fun tip(deg: Float, k: Float = 1f): Offset {
            val r = (deg - 90f) * (PI / 180.0).toFloat()
            return Offset(base.x + cos(r) * len * k, base.y + sin(r) * len * k)
        }
        for ((i, a) in angles.withIndex()) {
            val p = tip(a)
            drawLine(Color(0x33FFFFFF), base, p, 1f)
            athlete(i, Who.MATE, Offset(p.x, p.y + sh * .4f), height = sh, heading = Facing.DOWN, ring = if (i == target) Good else null)
            if (i == target) caret(p.x, p.y - sh * .75f - 9f, Good)
            // Rival marcando una de las otras líneas cuando sube el nivel.
            if (d > .4f && i != target && (i + round) % 3 == 0) {
                val rp = tip(a, .55f)
                athlete(20 + i, Who.RIVAL, Offset(rp.x, rp.y + sh * .35f), height = sh * .9f, heading = Facing.DOWN)
            }
        }
        val a = if (wait > 0f && !shot.isNaN()) shot else aim()
        drawLine(if (wait > 0f) Color.White else Good, base, tip(a), w * .008f)
        drawCircle(Good, w * .012f, tip(a))
        athlete(0, Who.ME, Offset(base.x, base.y + sh * .5f), height = sh * 1.2f, heading = Facing.UP, pose = if (wait > .4f) Pose.KICK else Pose.IDLE, poseT = .7f - wait)
        // La pelota sale por la línea de la mira.
        val bk = if (wait > 0f && !shot.isNaN()) (passAge / .3f).coerceIn(0f, 1f) else 0f
        val end = tip(a)
        pixelBall(Offset(lerp(base.x, end.x, bk), lerp(base.y, end.y, bk)), w * .016f, spin = passAge * 12f)
    }
}

@Composable
internal fun AimPassScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { AimPassGame(Random(seed), d) }
    MiniHost("Pase con mira", "Toca cuando la mira apunta al compañero iluminado.", st, onFinish)
}

// ====================================================================== REGATE

/** Slalom: la pelota sigue el dedo entre conos que avanzan. */
internal class SlalomGame(val rng: Random, val d: Float) : Mini() {
    private val total = 26
    private val gap = .23f - .06f * d
    internal val ty = FloatArray(total) { .6f + it * gap }
    internal val cx = FloatArray(total) { .15f + rng.nextFloat() * .7f }
    private val sway = FloatArray(total) { if (d > .25f && rng.nextFloat() < .4f + d * .6f) .06f + .07f * d else 0f }
    private val phase = FloatArray(total) { rng.nextFloat() * 6f }
    private val hit = BooleanArray(total)
    internal var s = 0f
        private set
    private var bx = .5f
    private var tx = .5f
    private var slow = 0f
    internal var clock = 0f
        private set
    private val speed get() = .44f + .30f * d
    /** Medio ancho de choque: el cono dibujado (≈.05 del ancho) más el cuerpo del jugador. */
    internal val half get() = .085f + .01f * d
    override val score get() = (1f - hit.count { it }.toFloat() / total * 1.15f).coerceIn(0f, 1f)

    internal fun coneX(i: Int) = cx[i] + sin(clock * 1.8f + phase[i]) * sway[i]

    override fun drag(x: Float, y: Float) { tx = x.coerceIn(.06f, .94f) }

    override fun tick(dt: Float) {
        hud = "Conos tocados ${hit.count { it }}"
        if (finished) return
        clock += dt
        slow = max(0f, slow - dt)
        bx += (tx - bx) * min(1f, dt * 14f)
        s += speed * dt * (if (slow > 0f) .55f else 1f)
        for (i in 0 until total) {
            if (!hit[i] && abs(ty[i] - s) < .03f && abs(coneX(i) - bx) < half) { hit[i] = true; slow = .5f; msg = "¡Cono!"; good = false }
        }
        if (msg.isNotEmpty() && slow <= 0f) msg = ""
        if (s > ty[total - 1] + .35f) finished = true
    }

    override fun draw(s0: DrawScope) = with(s0) {
        val w = size.width
        // El césped pasa hacia abajo al ritmo en que avanzas.
        grassScroll(s * size.height)
        val sh = w * .13f
        for (i in 0 until total) {
            val sy = .8f - (ty[i] - s)
            if (sy < -.1f || sy > 1.1f) continue
            val c = px(coneX(i), sy)
            cone(Offset(c.x, c.y + sh * .1f), sh * .9f, fallen = hit[i])
        }
        val me = px(bx, .8f)
        athlete(0, Who.ME, Offset(me.x, me.y + sh * .5f), height = sh * 1.3f, heading = Facing.UP, moving = true, pace = if (slow > 0f) .7f else 1.3f)
        pixelBall(Offset(me.x + sh * .1f, me.y - sh * .75f), w * .02f, spin = clock * 12f)
    }
}

@Composable
internal fun SlalomScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { SlalomGame(Random(seed), d) }
    MiniHost("Slalom", "Arrastra el dedo para esquivar los conos.", st, onFinish)
}

/** Flechas: tocar ese lado de la pantalla antes de que se cierre el aro. Rojas = no tocar. */
internal class MovesGame(val rng: Random, val d: Float) : Mini() {
    private val total = 16
    private var n = 0
    internal var dir = 0
        private set
    internal var fake = false
        private set
    internal var t = 0f
        private set
    internal var pause = .5f
        private set
    private var sum = 0f
    private var answered = false
    internal val window get() = 1.15f - .5f * d
    override val score get() = (sum / total).coerceIn(0f, 1f)

    private fun nextPrompt() {
        dir = rng.nextInt(4)
        fake = d > .15f && rng.nextFloat() < .12f + .25f * d
        t = 0f
        answered = false
    }

    init { nextPrompt() }

    override fun tick(dt: Float) {
        hud = "Gambeta ${min(n + 1, total)}/$total"
        if (finished) return
        if (pause > 0f) {
            pause -= dt
            if (pause <= 0f) { msg = ""; if (n >= total) finished = true else nextPrompt() }
            return
        }
        t += dt
        if (t >= window) {
            if (fake) { sum += 1f; msg = "¡Bien ahí!"; good = true } else { msg = "Tarde"; good = false }
            n++; pause = .45f
        }
    }

    override fun tap(x: Float, y: Float) {
        if (pause > 0f || finished || answered) return
        answered = true
        val dx = x - .5f
        val dy = y - .5f
        val got = if (abs(dx) > abs(dy)) (if (dx < 0) 2 else 3) else (if (dy < 0) 0 else 1)
        if (fake) { msg = "¡Era trampa!"; good = false }
        else if (got == dir) { sum += (.6f + .4f * (1f - t / window)); msg = "¡Limpio!"; good = true }
        else { msg = "Lado equivocado"; good = false }
        n++; pause = .45f
    }

    override fun draw(s: DrawScope) = with(s) {
        pitchGround(0f, 52.5f, 9f)
        val w = size.width
        val c = px(.5f, .4f)
        val col = if (fake) Bad else Good
        val k = if (pause > 0f) 0f else (1f - t / window).coerceIn(0f, 1f)
        drawCircle(col.copy(alpha = .22f), w * .26f * (.4f + .6f * k), c)
        drawCircle(col, w * .26f, c, style = Stroke(w * .012f))
        val ux = listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f)[dir]
        val a = w * .15f
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(c.x + ux.first * a, c.y + ux.second * a)
            lineTo(c.x - ux.second * a * .8f - ux.first * a * .6f, c.y + ux.first * a * .8f - ux.second * a * .6f)
            lineTo(c.x + ux.second * a * .8f - ux.first * a * .6f, c.y - ux.first * a * .8f - ux.second * a * .6f)
            close()
        }
        drawPath(path, col)
        // Tú, de espaldas con la pelota: amagas mientras esperas la orden y arrancas hacia donde acertaste.
        val sh = w * .22f
        val sx = if (pause > 0f && good && !fake) ux.first * .14f * (1f - pause / .45f) else 0f
        val moving = pause > 0f && (ux.first != 0f || good)
        athlete(
            0, Who.ME, px(.5f + sx, .93f), height = sh,
            heading = if (pause > 0f && ux.first != 0f && !fake) (if (ux.first < 0f) Facing.LEFT else Facing.RIGHT) else Facing.UP,
            pose = if (pause <= 0f) Pose.FEINT else Pose.IDLE, poseT = t * 1.5f, moving = moving, pace = 1.4f,
        )
        pixelBall(px(.5f + sx + .1f, .915f), w * .022f, spin = t * 6f)
    }
}

@Composable
internal fun MovesScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { MovesGame(Random(seed), d) }
    MiniHost("Gambetas", "Toca el lado que marca la flecha. Si es roja, no toques.", st, onFinish)
}
