package com.goalfromme.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ====================================================================== VELOCIDAD

/** Vallas: se corre solo y se toca para saltar. */
internal class HurdlesGame(val rng: Random, val d: Float) : Mini() {
    private val total = 14
    internal val xs = FloatArray(total)
    private val done = BooleanArray(total)
    private val hitFlag = BooleanArray(total)
    private var cleared = 0
    private var clock = 0f
    private var jump = -1f
    private var stumble = 0f

    /** Al aterrizar hay un instante en que no se puede volver a saltar: si no, tocando sin parar se pasan todas las vallas. */
    private var recover = 0f
    private val speed get() = .5f + .35f * d
    private val airTime get() = .55f - .1f * d
    override val score get() = (cleared.toFloat() / total).coerceIn(0f, 1f)

    init {
        var x = 1.0f
        for (i in 0 until total) { xs[i] = x; x += (.55f + rng.nextFloat() * .55f) * (1f - .3f * d) + .25f }
    }

    private fun height(): Float = if (jump < 0f) 0f else { val k = jump / airTime; 4f * .22f * k * (1f - k) }

    override fun tick(dt: Float) {
        hud = "Vallas $cleared/$total"
        if (finished) return
        clock += dt
        stumble = max(0f, stumble - dt)
        recover = max(0f, recover - dt)
        val v = speed * (if (stumble > 0f) .5f else 1f)
        for (i in 0 until total) xs[i] -= v * dt
        if (jump >= 0f) { jump += dt; if (jump > airTime) { jump = -1f; recover = RECOVER } }
        for (i in 0 until total) {
            if (done[i]) continue
            if (xs[i] < .25f + .035f && xs[i] > .25f - .035f && height() < .07f && !hitFlag[i]) { hitFlag[i] = true; stumble = .6f; msg = "¡Tropezaste!"; good = false; done[i] = true }
            else if (xs[i] < .25f - .035f) { done[i] = true; if (!hitFlag[i]) { cleared++; msg = "" } }
        }
        if (stumble <= 0f && msg == "¡Tropezaste!") msg = ""
        if (xs[total - 1] < -.1f) finished = true
    }

    override fun tap(x: Float, y: Float) { if (jump < 0f && recover <= 0f && !finished) jump = 0f }

    private companion object { const val RECOVER = .24f }

    override fun draw(s: DrawScope) = with(s) {
        turf()
        val gy = .7f
        rectN(Color(0xFF8A4B2A), 0f, gy, 1f, .22f)
        for (i in 0 until 8) drawLine(Color(0x33FFFFFF), px(((i * .2f) - (clock * speed) % .2f), gy), px(((i * .2f) - (clock * speed) % .2f), gy + .22f), 3f)
        for (i in 0 until total) {
            if (xs[i] < -.1f || xs[i] > 1.1f) continue
            val c = px(xs[i], gy)
            val col = if (hitFlag[i]) Color(0xFF7A5A3A) else Color.White
            drawRect(col, Offset(c.x - size.width * .02f, c.y - size.height * .09f), Size(size.width * .04f, size.height * .09f), style = Stroke(size.width * .008f))
            drawLine(col, Offset(c.x - size.width * .02f, c.y - size.height * .09f), Offset(c.x + size.width * .02f, c.y - size.height * .09f), size.width * .012f)
        }
        val h = height()
        player(px(.25f, gy - .06f - h), size.width * .05f, Color(0xFF3B82D6))
        drawCircle(Color(0x55000000), size.width * .03f * (1f - h), px(.25f, gy + .01f))
    }
}

@Composable
internal fun HurdlesScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { HurdlesGame(Random(seed), d) }
    MiniHost("Vallas", "Toca para saltar justo antes de cada valla.", st, onFinish)
}

/** Arranques: se mantiene apretado para cargar y se suelta dentro de la zona verde. */
internal class LaunchGame(val rng: Random, val d: Float) : Mini() {
    private val rounds = 5
    private var round = 0
    private var p = 0f
    private var holding = false
    private var zone = .6f
    private var wait = 0f
    private var sum = 0f
    private var lastScore = 0f
    private var run = 0f
    private val zw get() = .12f - .05f * d
    private val rate get() = 1.0f + 1.0f * d
    override val score get() = (sum / rounds).coerceIn(0f, 1f)

    init { newZone() }
    private fun newZone() { zone = .35f + rng.nextFloat() * .55f; p = 0f }

    override fun tick(dt: Float) {
        hud = "Arranque ${min(round + 1, rounds)}/$rounds"
        if (finished) return
        if (wait > 0f) {
            wait -= dt
            run += dt * (.4f + lastScore)
            if (wait <= 0f) { msg = ""; run = 0f; if (round >= rounds) finished = true else newZone() }
            return
        }
        if (holding) p = min(1f, p + dt * rate)
        // Se pasa de rosca si llega al tope.
        if (holding && p >= 1f) release()
    }

    override fun down() { if (wait <= 0f && !finished) holding = true }
    override fun up() { if (holding) release() }

    private fun release() {
        holding = false
        val e = abs(p - zone)
        lastScore = if (e <= zw) 1f else (1f - (e - zw) / .35f).coerceIn(0f, 1f) * .7f
        if (p >= 1f) lastScore = 0f
        sum += lastScore
        msg = when { lastScore >= 1f -> "¡Salida perfecta!"; lastScore > .4f -> "Buena salida"; else -> "Mala salida" }
        good = lastScore > .4f
        round++
        wait = 1.2f
    }

    override fun draw(s: DrawScope) = with(s) {
        turf()
        val bx = .12f; val bw = .76f; val by = .2f; val bh = .09f
        rectN(Color(0xFF0E1A12), bx, by, bw, bh)
        rectN(Good.copy(alpha = .5f), bx + bw * (zone - zw), by, bw * zw * 2f, bh)
        rectN(if (holding) Color.White else Color(0xFF9AA79F), bx, by + bh * .2f, bw * p, bh * .6f)
        drawRect(Color.White, px(bx, by), Size(size.width * bw, size.height * bh), style = Stroke(size.width * .008f))
        // Corredor que arranca según la calidad de la salida.
        val rx = .14f + (if (wait > 0f) min(.7f, run * .5f) else 0f)
        for (i in 0 until 3) drawLine(Color(0x33FFFFFF), px(0f, .55f + i * .1f), px(1f, .55f + i * .1f), 3f)
        player(px(rx, .65f), size.width * .05f, Color(0xFF3B82D6))
    }
}

@Composable
internal fun LaunchScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { LaunchGame(Random(seed), d) }
    MiniHost("Arranques", "Mantén apretado para cargar y suelta dentro de la zona verde.", st, onFinish)
}

// ====================================================================== MARCA

/** Marca al hombre: seguir con el dedo al atacante. */
internal class ShadowGame(val rng: Random, val d: Float) : Mini() {
    private val duration = 14f
    private var t = 0f
    private var ax = .5f
    private var ay = .4f
    private var gx = .5f
    private var gy = .4f
    private var mx = .5f
    private var my = .7f
    private var tx = .5f
    private var ty = .7f
    private var next = 0f
    private var inside = 0f
    private val r get() = .13f - .045f * d
    override val score get() = (inside / duration * 1.1f).coerceIn(0f, 1f)

    override fun drag(x: Float, y: Float) { tx = x.coerceIn(.04f, .96f); ty = y.coerceIn(.06f, .94f) }

    override fun tick(dt: Float) {
        hud = "${max(0f, duration - t).toInt() + 1}s"
        if (finished) return
        t += dt
        next -= dt
        if (next <= 0f) {
            gx = .1f + rng.nextFloat() * .8f; gy = .1f + rng.nextFloat() * .75f
            next = (1.2f - .6f * d) * (.6f + rng.nextFloat() * .8f)
            // Amague: cambia de golpe.
            if (d > .5f && rng.nextFloat() < .3f) { ax = gx; ay = gy }
        }
        val sp = .35f + .45f * d
        val dx = gx - ax; val dy = gy - ay
        val len = max(.001f, kotlin.math.hypot(dx, dy))
        ax += dx / len * sp * dt * min(1f, len * 4f); ay += dy / len * sp * dt * min(1f, len * 4f)
        mx += (tx - mx) * min(1f, dt * 9f); my += (ty - my) * min(1f, dt * 9f)
        if (dist(mx, my, ax, ay) < r) inside += dt
        if (t >= duration) finished = true
    }

    override fun draw(s: DrawScope) = with(s) {
        turf()
        val close = dist(mx, my, ax, ay) < r
        drawCircle((if (close) Good else Bad).copy(alpha = .22f), rh(r), px(ax, ay))
        drawCircle(if (close) Good else Bad, rh(r), px(ax, ay), style = Stroke(size.width * .01f))
        player(px(ax, ay), size.width * .05f, Bad)
        ball(px(ax + .04f, ay + .02f), size.width * .02f)
        player(px(mx, my), size.width * .05f, Color(0xFF3B82D6))
    }
}

@Composable
internal fun ShadowScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { ShadowGame(Random(seed), d) }
    MiniHost("Marca al hombre", "Arrastra el dedo para quedarte pegado al atacante rojo.", st, onFinish)
}

/** Contra la contra: atacantes por cuatro carriles; tocar el carril cuando entran a la zona de quite. */
internal class LanesDefGame(val rng: Random, val d: Float) : Mini() {
    private val total = 12
    private val lanes = 4
    private val spawnAt = FloatArray(total)
    private val lane = IntArray(total) { rng.nextInt(lanes) }
    private val y = FloatArray(total) { -1f }
    private val state = IntArray(total) // 0 espera, 1 corre, 2 detenido, 3 gol
    private val cool = FloatArray(lanes)
    private var clock = 0f
    private var stopped = 0
    private val speed get() = .30f + .26f * d
    override val score get() = (stopped.toFloat() / total).coerceIn(0f, 1f)

    init {
        var t = 1.0f
        for (i in 0 until total) { spawnAt[i] = t; t += (1.5f - .7f * d) * (.6f + rng.nextFloat() * .8f) }
    }

    override fun tick(dt: Float) {
        hud = "Frenados $stopped/$total"
        if (finished) return
        clock += dt
        for (l in 0 until lanes) cool[l] = max(0f, cool[l] - dt)
        for (i in 0 until total) {
            if (state[i] == 0 && clock >= spawnAt[i]) { state[i] = 1; y[i] = 0f }
            if (state[i] == 1) { y[i] += speed * dt; if (y[i] >= .93f) { state[i] = 3; msg = "¡Gol en contra!"; good = false } }
        }
        if (state.all { it >= 2 }) finished = true
    }

    override fun tap(x: Float, yy: Float) {
        if (finished) return
        val l = (x * lanes).toInt().coerceIn(0, lanes - 1)
        if (cool[l] > 0f) return
        val i = (0 until total).firstOrNull { state[it] == 1 && lane[it] == l && y[it] in .5f..(.82f) }
        if (i != null) { state[i] = 2; stopped++; msg = "¡Quite!"; good = true }
        else { cool[l] = .7f; msg = "Mal momento"; good = false }
    }

    override fun draw(s: DrawScope) = with(s) {
        turf()
        for (l in 0 until lanes) {
            val x0 = l.toFloat() / lanes
            if (l > 0) drawLine(Color(0x22FFFFFF), px(x0, 0f), px(x0, 1f), 2f)
            if (cool[l] > 0f) rectN(Bad.copy(alpha = .25f), x0, 0f, 1f / lanes, 1f)
        }
        rectN(Good.copy(alpha = .12f), 0f, .5f, 1f, .32f)
        drawLine(Good.copy(alpha = .5f), px(0f, .5f), px(1f, .5f), 2f)
        drawLine(Good.copy(alpha = .5f), px(0f, .82f), px(1f, .82f), 2f)
        rectN(Color.White.copy(alpha = .3f), 0f, .95f, 1f, .02f)
        for (i in 0 until total) if (state[i] == 1 || state[i] == 2) {
            val cx = (lane[i] + .5f) / lanes
            val col = if (state[i] == 2) Color(0xFF556B5A) else Bad
            player(px(cx, y[i]), size.width * .06f, col)
            if (state[i] == 1) ball(px(cx + .04f, y[i] + .02f), size.width * .02f)
        }
    }
}

@Composable
internal fun LanesDefScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { LanesDefGame(Random(seed), d) }
    MiniHost("Contra la contra", "Toca el carril cuando el atacante está en la franja verde.", st, onFinish)
}

// ====================================================================== GIMNASIO

/** Pulso: mantener el marcador dentro de la franja que se mueve. */
internal class PulseGame(val rng: Random, val d: Float) : Mini() {
    private val duration = 14f
    private var t = 0f
    private var p = .3f
    private var v = 0f
    private var holding = false
    private var inside = 0f
    private val w get() = .26f - .10f * d
    private fun zone() = .5f + (.28f - w / 2f) * sin(t * (.9f + 1.1f * d)) * (if (d > .5f) cos(t * .7f + 1f) else 1f)
    override val score get() = (inside / duration * 1.08f).coerceIn(0f, 1f)

    override fun down() { holding = true }
    override fun up() { holding = false }

    override fun tick(dt: Float) {
        hud = "${max(0f, duration - t).toInt() + 1}s"
        if (finished) return
        t += dt
        v += ((if (holding) 2.6f else -2.1f) - v * 3.2f) * dt
        p = (p + v * dt).coerceIn(0f, 1f)
        if (p == 0f || p == 1f) v = 0f
        if (abs(p - zone()) <= w / 2f) inside += dt
        if (t >= duration) finished = true
    }

    override fun draw(s: DrawScope) = with(s) {
        drawRect(Color(0xFF101A14))
        val bx = .38f; val bw = .24f; val by = .08f; val bh = .8f
        rectN(Color(0xFF0B120E), bx, by, bw, bh)
        val z = zone()
        rectN(Good.copy(alpha = .45f), bx, by + bh * (1f - z - w / 2f), bw, bh * w)
        val my = by + bh * (1f - p)
        val ok = abs(p - z) <= w / 2f
        rectN(if (ok) Good else Bad, bx - .04f, my - .01f, bw + .08f, .02f)
        drawRect(Color.White, px(bx, by), Size(size.width * bw, size.height * bh), style = Stroke(size.width * .008f))
        // Barra de pesas que sube con el marcador.
        val bar = .94f - p * .1f
        drawLine(Color(0xFFBBBBBB), px(.15f, bar), px(.85f, bar), size.width * .012f)
    }
}

@Composable
internal fun PulseScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { PulseGame(Random(seed), d) }
    MiniHost("Pulso", "Mantén apretado para subir, suelta para bajar. Quédate en la franja verde.", st, onFinish)
}

/** Tabata: tocar rápido sin pasarse de fatiga. */
internal class TabataGame(val rng: Random, val d: Float) : Mini() {
    private val duration = 12f
    private var t = 0f
    private var reps = 0
    internal var fatigue = 0f
        private set
    private var locked = false

    /**
     * Repeticiones que se piden. Antes eran 38 + 34·d: a nivel alto (72) superaban el máximo que permite la fatiga (~46), o sea
     * que la A era imposible. Ahora se pide una fracción de ese máximo teórico, que sube con el nivel: .55 (sobrado) a .88 (justo).
     */
    val target = (maxReps(d, duration) * (.55f + .33f * d)).toInt().coerceAtLeast(10)
    override val score get() = (reps.toFloat() / target).coerceIn(0f, 1f)

    companion object {
        /** Cuánto baja la fatiga por segundo si se respira, y bloqueado (más lento: bloquearse sale caro). */
        const val FREE_DECAY = .38f
        const val LOCKED_DECAY = .30f

        /** Tocar estando bloqueado cansa más todavía: tocar a lo loco no sirve. */
        const val LOCKED_TAP = .03f

        /** Cuánto cansa cada repetición. */
        fun cost(d: Float) = .075f + .045f * d

        /** Máximo de repeticiones en [duration] segundos manteniéndose justo debajo del tope de fatiga. */
        fun maxReps(d: Float, duration: Float): Float = (FREE_DECAY * duration + 1f - cost(d)) / cost(d)
    }

    override fun tick(dt: Float) {
        hud = "Reps $reps · ${max(0f, duration - t).toInt() + 1}s"
        if (finished) return
        t += dt
        fatigue = max(0f, fatigue - dt * (if (locked) LOCKED_DECAY else FREE_DECAY))
        if (locked && fatigue < .35f) { locked = false; msg = "" }
        if (t >= duration) finished = true
    }

    override fun tap(x: Float, y: Float) {
        if (finished) return
        if (locked) { fatigue = min(1f, fatigue + LOCKED_TAP); return }
        reps++
        fatigue += cost(d)
        if (fatigue >= 1f) { fatigue = 1f; locked = true; msg = "¡Sin aire! Recupera"; good = false }
    }

    override fun draw(s: DrawScope) = with(s) {
        drawRect(Color(0xFF101A14))
        val bx = .12f; val bw = .76f; val by = .1f; val bh = .07f
        rectN(Color(0xFF0B120E), bx, by, bw, bh)
        val col = when { locked -> Bad; fatigue > .7f -> Color(0xFFFFB020); else -> Good }
        rectN(col, bx, by, bw * fatigue, bh)
        drawRect(Color.White, px(bx, by), Size(size.width * bw, size.height * bh), style = Stroke(size.width * .008f))
        // Atleta: sube y baja con cada repetición.
        val bob = if (locked) .0f else (reps % 2) * .04f
        player(px(.5f, .55f + bob), size.width * .09f, if (locked) Color(0xFF7A8A80) else Color(0xFF3B82D6))
        drawLine(Color(0xFFBBBBBB), px(.22f, .42f + bob), px(.78f, .42f + bob), size.width * .014f)
        rectN(Good, bx, .9f, bw * (reps.toFloat() / target).coerceAtMost(1f), .02f)
    }
}

@Composable
internal fun TabataScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { TabataGame(Random(seed), d) }
    MiniHost("Tabata", "Toca rápido, pero sin pasarte de fatiga: si llega al tope te trabas.", st, onFinish)
}

// ====================================================================== VIDEO Y TÁCTICA

/** Pizarra: tocar al único compañero sin marca. */
internal class FreeManGame(val rng: Random, val d: Float) : Mini() {
    private val rounds = 8
    private var round = 0
    private val mx = FloatArray(5)
    private val my = FloatArray(5)
    private val rx = FloatArray(4)
    private val ry = FloatArray(4)
    private var free = 0
    private var t = 0f
    private var pause = 0f
    private var sum = 0f
    private val limit get() = 4.5f - 2.0f * d
    override val score get() = (sum / rounds).coerceIn(0f, 1f)
    private val free_r = .2f

    init { layout() }

    private fun layout() {
        t = 0f
        var tries = 0
        do {
            for (i in 0 until 5) { mx[i] = .12f + rng.nextFloat() * .76f; my[i] = .1f + rng.nextFloat() * .8f }
            for (i in 0 until 4) { rx[i] = .12f + rng.nextFloat() * .76f; ry[i] = .1f + rng.nextFloat() * .8f }
            val frees = (0 until 5).filter { m -> (0 until 4).none { dist(mx[m], my[m], rx[it], ry[it]) < free_r } }
            val spaced = (0 until 5).all { a -> (0 until 5).all { b -> a == b || dist(mx[a], my[a], mx[b], my[b]) > .12f } }
            if (frees.size == 1 && spaced) { free = frees[0]; return }
        } while (++tries < 400)
        // Último recurso: forzamos un compañero libre.
        free = 0; mx[0] = .5f; my[0] = .5f
        for (i in 0 until 4) { rx[i] = if (i % 2 == 0) .1f else .9f; ry[i] = if (i < 2) .1f else .9f }
        for (m in 1 until 5) { mx[m] = if (m % 2 == 0) .2f else .8f; my[m] = if (m < 3) .2f else .8f; rx[m - 1] = mx[m] + .02f; ry[m - 1] = my[m] }
    }

    override fun tick(dt: Float) {
        hud = "Jugada ${min(round + 1, rounds)}/$rounds"
        if (finished) return
        if (pause > 0f) {
            pause -= dt
            if (pause <= 0f) { msg = ""; if (round >= rounds) finished = true else layout() }
            return
        }
        t += dt
        if (t >= limit) { msg = "Se te fue el tiempo"; good = false; round++; pause = 1f }
    }

    override fun tap(x: Float, y: Float) {
        if (pause > 0f || finished) return
        val m = (0 until 5).minByOrNull { dist(x, y, mx[it], my[it]) } ?: return
        if (dist(x, y, mx[m], my[m]) > .1f) return
        if (m == free) { sum += .6f + .4f * (1f - t / limit); msg = "¡Libre!"; good = true }
        else { msg = "Ese tiene marca"; good = false }
        round++
        pause = 1f
    }

    override fun draw(s: DrawScope) = with(s) {
        drawRect(Color(0xFF0F2A1A))
        drawRect(Color(0x44FFFFFF), px(.05f, .04f), Size(size.width * .9f, size.height * .92f), style = Stroke(size.width * .006f))
        drawLine(Color(0x33FFFFFF), px(.05f, .5f), px(.95f, .5f), 2f)
        for (i in 0 until 4) player(px(rx[i], ry[i]), size.width * .045f, Bad)
        for (i in 0 until 5) player(px(mx[i], my[i]), size.width * .045f, Color(0xFF3B82D6), if (pause > 0f && i == free) Good else null)
        rectN(Good, .05f, .97f, .9f * (1f - t / limit).coerceIn(0f, 1f), .015f)
    }
}

@Composable
internal fun FreeManScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { FreeManGame(Random(seed), d) }
    MiniHost("El que está libre", "Toca al compañero azul que no tiene un rival cerca.", st, onFinish)
}

/** ¿Qué cambió? Una formación se muestra, desaparece y vuelve con un jugador movido. */
internal class SpotChangeGame(val rng: Random, val d: Float) : Mini() {
    private val rounds = 8
    private val n = 7
    private var round = 0
    private val bx = FloatArray(n)
    private val by = FloatArray(n)
    private val ax = FloatArray(n)
    private val ay = FloatArray(n)
    private var moved = 0
    private var phase = 0 // 0 muestra A, 1 oculta, 2 muestra B (se responde), 3 resultado
    private var t = 0f
    private var sum = 0f
    private val show get() = 2.4f - 1.1f * d
    private val delta get() = .17f - .08f * d
    override val score get() = (sum / rounds).coerceIn(0f, 1f)

    init { layout() }

    private fun layout() {
        for (i in 0 until n) {
            var tries = 0
            do { bx[i] = .12f + rng.nextFloat() * .76f; by[i] = .1f + rng.nextFloat() * .8f } while ((0 until i).any { dist(bx[it], by[it], bx[i], by[i]) < .14f } && ++tries < 60)
            ax[i] = bx[i]; ay[i] = by[i]
        }
        moved = rng.nextInt(n)
        val a = rng.nextFloat() * 6.283f
        ax[moved] = (bx[moved] + cos(a) * delta / aspect.coerceAtLeast(.3f)).coerceIn(.08f, .92f)
        ay[moved] = (by[moved] + sin(a) * delta).coerceIn(.08f, .92f)
        phase = 0; t = 0f
    }

    override fun tick(dt: Float) {
        hud = "Formación ${min(round + 1, rounds)}/$rounds"
        if (finished) return
        t += dt
        when (phase) {
            0 -> if (t > show) { phase = 1; t = 0f }
            1 -> if (t > .8f) { phase = 2; t = 0f }
            3 -> if (t > 1.0f) { msg = ""; if (round >= rounds) finished = true else layout() }
            2 -> if (t > 6f) { msg = "Se acabó el tiempo"; good = false; round++; phase = 3; t = 0f }
        }
    }

    override fun tap(x: Float, y: Float) {
        if (phase != 2 || finished) return
        val m = (0 until n).minByOrNull { dist(x, y, ax[it], ay[it]) } ?: return
        if (dist(x, y, ax[m], ay[m]) > .1f) return
        if (m == moved) { sum += 1f; msg = "¡Ese se movió!"; good = true } else { msg = "Ese estaba igual"; good = false }
        round++
        phase = 3; t = 0f
    }

    override fun draw(s: DrawScope) = with(s) {
        drawRect(Color(0xFF0F2A1A))
        drawRect(Color(0x44FFFFFF), px(.05f, .04f), Size(size.width * .9f, size.height * .92f), style = Stroke(size.width * .006f))
        drawLine(Color(0x33FFFFFF), px(.05f, .5f), px(.95f, .5f), 2f)
        when (phase) {
            0 -> for (i in 0 until n) player(px(bx[i], by[i]), size.width * .045f, Color(0xFF3B82D6))
            2, 3 -> for (i in 0 until n) player(px(ax[i], ay[i]), size.width * .045f, Color(0xFF3B82D6), if (phase == 3 && i == moved) Good else null)
        }
        if (phase == 1) rectN(Color(0x22FFFFFF), .3f, .45f, .4f, .1f)
        if (phase == 0) rectN(Good, .05f, .97f, .9f * (1f - t / show).coerceIn(0f, 1f), .015f)
    }
}

@Composable
internal fun SpotChangeScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { SpotChangeGame(Random(seed), d) }
    MiniHost("¿Qué cambió?", "Memoriza la formación y toca al jugador que se movió.", st, onFinish)
}
