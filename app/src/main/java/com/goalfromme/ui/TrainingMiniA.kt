package com.goalfromme.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ====================================================================== DEFINICIÓN

/** Seis penales: elegir zona del arco; el arquero aprende hacia dónde sueles tirar. */
internal class PenaltyGame(val rng: Random, val d: Float) : Mini() {
    private val shots = 6
    private var n = 0
    private var sum = 0f
    private var phase = 0
    private var t = 0f
    private var pick = -1
    private var keeper = -1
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
        // El arquero lee tus hábitos: cuanto más difícil, más pesa lo que ya tiraste.
        val weights = DoubleArray(6) { 1.0 + d * 3.0 * counts[it] }
        keeper = if (rng.nextFloat() < .25f + .5f * d) {
            var r = rng.nextDouble() * weights.sum()
            var k = 0
            while (k < 5 && r > weights[k]) { r -= weights[k]; k++ }
            k
        } else rng.nextInt(6)
        counts[pick]++
        val corner = row == 0 && col != 1
        val post = rng.nextFloat() < (if (corner) .1f + .3f * d else .03f)
        result = when {
            keeper == pick -> 0
            post -> 1
            else -> 2
        }
        if (result == 2) { sum += 1f; msg = "¡GOL!"; good = true }
        else { msg = if (result == 0) "¡Lo atajó!" else "¡Al palo!"; good = false }
        phase = 1
        t = 0f
    }

    override fun draw(s: DrawScope) = with(s) {
        turf()
        rectN(Color(0x33FFFFFF), .12f, .12f, .76f, .36f)
        for (i in 1..2) drawLine(Color(0x33FFFFFF), px(.12f + .76f * i / 3f, .12f), px(.12f + .76f * i / 3f, .48f), 2f)
        drawLine(Color(0x33FFFFFF), px(.12f, .3f), px(.88f, .3f), 2f)
        drawRect(Color.White, px(.12f, .12f), androidx.compose.ui.geometry.Size(size.width * .76f, size.height * .36f), style = Stroke(size.width * .012f))
        // Zonas jugadas: se ve cuánto las usaste.
        for (c in 0 until 6) if (counts[c] > 0) drawCircle(Bad.copy(alpha = (.12f * counts[c]).coerceAtMost(.5f)), size.width * .07f, px(cellCenter(c).x, cellCenter(c).y))
        // Arquero.
        val kc = if (phase == 0 || keeper < 0) Offset(.5f, .36f) else {
            val k = (t / .45f).coerceIn(0f, 1f); val c = cellCenter(keeper); Offset(.5f + (c.x - .5f) * k, .36f + (c.y - .36f) * k)
        }
        player(px(kc.x, kc.y), size.width * .05f, Color(0xFFFFB020))
        // Pelota.
        val bp = if (phase == 0 || pick < 0) Offset(.5f, .78f) else {
            val k = (t / .4f).coerceIn(0f, 1f); val c = cellCenter(pick)
            Offset(.5f + (c.x - .5f) * k, .78f + (c.y - .78f) * k)
        }
        ball(px(bp.x, bp.y), size.width * .03f)
        player(px(.5f, .88f), size.width * .05f, Color(0xFF3B82D6))
    }
}

@Composable
internal fun PenaltyScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { PenaltyGame(Random(seed), d) }
    MiniHost("Penales", "Toca la zona del arco donde quieres patear.", st, onFinish)
}

/** Blancos que aparecen en el arco y se esfuman. */
internal class TargetsGame(val rng: Random, val d: Float) : Mini() {
    private val total = 12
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
    private val r get() = .085f - .035f * d
    private val maxLife get() = 1.6f - .8f * d
    override val score get() = (hits.toFloat() / total).coerceIn(0f, 1f)

    override fun tick(dt: Float) {
        hud = "Blancos $hits/$total"
        if (finished) return
        if (alive) {
            life -= dt
            if (life <= 0f) { alive = false; gap = .25f; msg = "" }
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
        turf()
        rectN(Color(0x22FFFFFF), .08f, .08f, .84f, .6f)
        drawRect(Color.White, px(.08f, .08f), androidx.compose.ui.geometry.Size(size.width * .84f, size.height * .6f), style = Stroke(size.width * .012f))
        if (alive) {
            val rr = rh(r)
            val k = (life / maxLife).coerceIn(0f, 1f)
            drawCircle(Bad, rr, px(x, y))
            drawCircle(Color.White, rr * .66f, px(x, y))
            drawCircle(Bad, rr * .33f, px(x, y))
            drawCircle(Good, rr * (1f + .6f * k), px(x, y), style = Stroke(size.width * .008f))
        }
        ball(px(.5f, .86f), size.width * .035f)
    }
}

@Composable
internal fun TargetsScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { TargetsGame(Random(seed), d) }
    MiniHost("Tiro a los blancos", "Toca los blancos antes de que se esfumen.", st, onFinish)
}

// ====================================================================== PASE

/** Tocar a los compañeros en orden numérico; con nivel se mueven. */
internal class ChainGame(val rng: Random, val d: Float) : Mini() {
    private val rounds = 3
    private val count = 5 + (d * 4).toInt()
    private var round = 0
    private var next = 1
    private var timeLeft = 0f
    private var limit = 0f
    private var flash = 0f
    private var pause = 0f
    private var sum = 0f
    private val xs = FloatArray(count)
    private val ys = FloatArray(count)
    private val vx = FloatArray(count)
    private val vy = FloatArray(count)
    override val score get() = (sum / rounds).coerceIn(0f, 1f)

    init { layout() }

    private fun layout() {
        limit = count * (1.5f - .7f * d)
        timeLeft = limit
        next = 1
        for (i in 0 until count) {
            var ok: Boolean
            var tries = 0
            do {
                xs[i] = .12f + rng.nextFloat() * .76f
                ys[i] = .12f + rng.nextFloat() * .7f
                ok = (0 until i).all { dist(xs[it], ys[it], xs[i], ys[i]) > .13f }
            } while (!ok && ++tries < 60)
            val a = rng.nextFloat() * 6.28f
            vx[i] = cos(a) * .05f * d
            vy[i] = sin(a) * .05f * d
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
        if (finished) return
        if (pause > 0f) {
            pause -= dt
            if (pause <= 0f) { msg = ""; if (round >= rounds) finished = true else layout() }
            return
        }
        timeLeft -= dt
        for (i in 0 until count) {
            xs[i] += vx[i] * dt; ys[i] += vy[i] * dt
            if (xs[i] < .1f || xs[i] > .9f) vx[i] = -vx[i]
            if (ys[i] < .1f || ys[i] > .84f) vy[i] = -vy[i]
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
            next++
            if (next > count) endRound(true)
        } else { timeLeft -= 1.2f; flash = .3f }
    }

    override fun draw(s: DrawScope) = with(s) {
        turf()
        for (i in 0 until count) {
            val done = i + 1 < next
            val isNext = i + 1 == next
            val c = px(xs[i], ys[i])
            player(c, size.width * .05f, if (done) Color(0xFF556B5A) else Color(0xFF3B82D6), if (isNext) Good else null)
            drawNumber(i + 1, Offset(c.x, c.y - size.width * .085f), size.width * .012f, Color.White)
        }
        if (flash > 0f) drawRect(Bad.copy(alpha = flash), Offset.Zero, size)
    }
}

@Composable
internal fun ChainScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { ChainGame(Random(seed), d) }
    MiniHost("Cadena de pases", "Toca a los compañeros en orden: 1, 2, 3…", st, onFinish)
}

/** Una mira barre de lado a lado: tocar cuando apunta al compañero iluminado. */
internal class AimPassGame(val rng: Random, val d: Float) : Mini() {
    private val rounds = 8
    private val angles = floatArrayOf(-50f, -25f, 0f, 25f, 50f)
    private var round = 0
    private var target = 2
    private var clock = 0f
    private var wait = 0f
    private var sum = 0f
    private var shot = Float.NaN
    private val tol get() = 9f - 4f * d
    private val omega get() = 1.6f + 2.4f * d
    override val score get() = (sum / rounds).coerceIn(0f, 1f)

    init { target = rng.nextInt(5) }
    private fun aim() = 62f * sin(clock * omega)

    override fun tick(dt: Float) {
        hud = "Pase ${min(round + 1, rounds)}/$rounds"
        if (finished) return
        clock += dt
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
        val e = abs(a - angles[target])
        when {
            e <= tol -> { sum += 1f; msg = "¡Al pie!"; good = true }
            e <= tol * 2f -> { sum += .5f; msg = "Un poco larga"; good = true }
            else -> { msg = "Pase perdido"; good = false }
        }
        round++
        wait = .8f
    }

    override fun draw(s: DrawScope) = with(s) {
        turf()
        val base = px(.5f, .88f)
        val len = size.height * .66f
        fun tip(deg: Float, k: Float = 1f): Offset {
            val r = (deg - 90f) * (PI / 180.0).toFloat()
            return Offset(base.x + cos(r) * len * k, base.y + sin(r) * len * k)
        }
        for ((i, a) in angles.withIndex()) {
            val p = tip(a)
            drawLine(Color(0x22FFFFFF), base, p, 2f)
            player(p, size.width * .045f, Color(0xFF3B82D6), if (i == target) Good else null)
            // Rival marcando una de las otras líneas cuando sube el nivel.
            if (d > .4f && i != target && (i + round) % 3 == 0) player(tip(a, .55f), size.width * .035f, Bad)
        }
        val a = if (wait > 0f && !shot.isNaN()) shot else aim()
        drawLine(if (wait > 0f) Color.White else Good, base, tip(a), size.width * .012f)
        drawCircle(Good, size.width * .015f, tip(a))
        player(base, size.width * .05f, Color(0xFFD9F24A))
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
    private val total = 22
    private val gap = .26f - .06f * d
    private val ty = FloatArray(total) { .6f + it * gap }
    private val cx = FloatArray(total) { .15f + rng.nextFloat() * .7f }
    private val sway = FloatArray(total) { if (d > .45f && rng.nextFloat() < d) .06f + .06f * d else 0f }
    private val phase = FloatArray(total) { rng.nextFloat() * 6f }
    private val hit = BooleanArray(total)
    private var s = 0f
    private var bx = .5f
    private var tx = .5f
    private var slow = 0f
    private var clock = 0f
    private var flash = 0f
    private val speed get() = .38f + .30f * d
    private val half get() = .075f - .02f * d
    override val score get() = (1f - hit.count { it }.toFloat() / total * 1.15f).coerceIn(0f, 1f)

    private fun coneX(i: Int) = cx[i] + sin(clock * 1.8f + phase[i]) * sway[i]

    override fun drag(x: Float, y: Float) { tx = x.coerceIn(.06f, .94f) }

    override fun tick(dt: Float) {
        hud = "Conos tocados ${hit.count { it }}"
        if (finished) return
        clock += dt
        flash = max(0f, flash - dt)
        slow = max(0f, slow - dt)
        bx += (tx - bx) * min(1f, dt * 14f)
        s += speed * dt * (if (slow > 0f) .55f else 1f)
        for (i in 0 until total) {
            if (!hit[i] && abs(ty[i] - s) < .03f && abs(coneX(i) - bx) * aspect < half) { hit[i] = true; slow = .5f; flash = .3f; msg = "¡Cono!"; good = false }
        }
        if (msg.isNotEmpty() && flash <= 0f) msg = ""
        if (s > ty[total - 1] + .35f) finished = true
    }

    override fun draw(s0: DrawScope) = with(s0) {
        turf()
        var yy = -.1f + (s * 1f) % .2f
        while (yy < 1.1f) { drawLine(Color(0x14FFFFFF), px(0f, 1f - yy), px(1f, 1f - yy), 3f); yy += .2f }
        for (i in 0 until total) {
            val sy = .8f - (ty[i] - s)
            if (sy < -.1f || sy > 1.1f) continue
            val c = px(coneX(i), sy)
            val col = if (hit[i]) Color(0xFF7A5A3A) else Color(0xFFFF8A1F)
            val path = Path().apply { moveTo(c.x, c.y - size.height * .035f); lineTo(c.x - size.height * .03f, c.y + size.height * .025f); lineTo(c.x + size.height * .03f, c.y + size.height * .025f); close() }
            drawPath(path, col)
        }
        val me = px(bx, .8f)
        player(me, size.width * .05f, Color(0xFF3B82D6))
        ball(Offset(me.x + size.width * .06f, me.y + size.width * .02f), size.width * .025f)
        if (flash > 0f) drawRect(Bad.copy(alpha = flash * .8f), Offset.Zero, size)
    }
}

@Composable
internal fun SlalomScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { SlalomGame(Random(seed), d) }
    MiniHost("Slalom", "Arrastra el dedo para esquivar los conos.", st, onFinish)
}

/** Flechas: tocar ese lado de la pantalla antes de que se cierre el aro. Rojas = no tocar. */
internal class MovesGame(val rng: Random, val d: Float) : Mini() {
    private val total = 14
    private var n = 0
    private var dir = 0
    private var fake = false
    private var t = 0f
    private var pause = .5f
    private var sum = 0f
    private var answered = false
    private val window get() = 1.4f - .65f * d
    override val score get() = (sum / total).coerceIn(0f, 1f)

    private fun nextPrompt() {
        dir = rng.nextInt(4)
        fake = d > .35f && rng.nextFloat() < .22f * d + .08f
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
        val dy = (y - .5f) / 1.4f
        val got = if (abs(dx) > abs(dy)) (if (dx < 0) 2 else 3) else (if (dy < 0) 0 else 1)
        if (fake) { msg = "¡Era trampa!"; good = false }
        else if (got == dir) { sum += (.6f + .4f * (1f - t / window)); msg = "¡Limpio!"; good = true }
        else { msg = "Lado equivocado"; good = false }
        n++; pause = .45f
    }

    override fun draw(s: DrawScope) = with(s) {
        turf()
        val c = px(.5f, .45f)
        val col = if (fake) Bad else Good
        val k = if (pause > 0f) 0f else (1f - t / window).coerceIn(0f, 1f)
        drawCircle(col.copy(alpha = .25f), size.width * .30f * (.4f + .6f * k), c)
        drawCircle(col, size.width * .30f, c, style = Stroke(size.width * .015f))
        val ux = listOf(0f to -1f, 0f to 1f, -1f to 0f, 1f to 0f)[dir]
        val a = size.width * .17f
        val path = Path().apply {
            moveTo(c.x + ux.first * a, c.y + ux.second * a)
            lineTo(c.x - ux.second * a * .8f - ux.first * a * .6f, c.y + ux.first * a * .8f - ux.second * a * .6f)
            lineTo(c.x + ux.second * a * .8f - ux.first * a * .6f, c.y - ux.first * a * .8f - ux.second * a * .6f)
            close()
        }
        drawPath(path, col)
        // Jugador que se desplaza hacia donde acertaste.
        val sx = if (pause > 0f) ux.first * .12f else 0f
        player(px(.5f + sx, .86f), size.width * .05f, Color(0xFF3B82D6))
        ball(px(.5f + sx + .08f, .88f), size.width * .025f)
    }
}

@Composable
internal fun MovesScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { MovesGame(Random(seed), d) }
    MiniHost("Gambetas", "Toca el lado que marca la flecha. Si es roja, no toques.", st, onFinish)
}
