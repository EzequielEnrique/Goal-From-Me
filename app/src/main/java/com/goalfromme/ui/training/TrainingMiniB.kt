package com.goalfromme.ui.training

import com.goalfromme.ui.*

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.goalfromme.scene.Pose
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// ====================================================================== VELOCIDAD

/** Una valla de atletismo: dos patas blancas y la barra a rayas rojas y blancas. [h] es el alto en píxeles. */
private fun DrawScope.hurdle(base: Offset, h: Float, fallen: Boolean) {
    val bx = base.x.toInt().toFloat()
    val by = base.y.toInt().toFloat()
    val wd = max(6f, h * .9f)
    drawRect(Color(0x55000000), Offset(bx - wd * .5f, by - 1f), Size(wd, 2f))
    if (fallen) {
        for (i in 0 until 6) drawRect(if (i % 2 == 0) Color(0xFFD8453B) else Color.White, Offset(bx - wd * .5f + i * wd / 6f, by - 4f), Size(wd / 6f + .5f, 3f))
        return
    }
    drawRect(Color(0xFFF2F2F2), Offset(bx - wd * .45f, by - h), Size(2f, h))
    drawRect(Color(0xFFF2F2F2), Offset(bx + wd * .45f - 2f, by - h), Size(2f, h))
    for (i in 0 until 6) drawRect(if (i % 2 == 0) Color(0xFFD8453B) else Color.White, Offset(bx - wd * .5f + i * wd / 6f, by - h - 1f), Size(wd / 6f + .5f, 4f))
    drawRect(Color(0xFF8E2A22), Offset(bx - wd * .5f, by - h + 3f), Size(wd, 1f))
}

/** Vallas: se corre solo y se toca para saltar. Con nivel, más rápidas, más juntas y más altas. */
internal class HurdlesGame(val rng: Random, val d: Float) : Mini() {
    private val total = 16
    internal val xs = FloatArray(total)
    private val done = BooleanArray(total)
    private val hitFlag = BooleanArray(total)
    internal var cleared = 0
        private set
    private var clock = 0f
    private var run = 0f
    private var jump = -1f
    private var stumble = 0f

    /** Al aterrizar hay un instante en que no se puede volver a saltar: si no, tocando sin parar se pasan todas las vallas. */
    private var recover = 0f
    private val speed get() = speedOf(d)
    private val airTime get() = airOf(d)

    /** Cuánto hay que haber subido para pasar la valla: las del nivel alto son más altas. */
    internal val clearH get() = .07f + .05f * d
    override val score get() = (cleared.toFloat() / total).coerceIn(0f, 1f)

    companion object {
        /** Velocidad de carrera (anchos de pantalla por segundo) y duración del salto, según el nivel. */
        fun speedOf(d: Float) = .6f + .4f * d
        fun airOf(d: Float) = .5f - .1f * d
        const val RECOVER = .26f
    }

    init {
        // Las vallas se separan en tiempo: lo justo para saltar, aterrizar y volver a saltar, más un margen que se achica con el nivel.
        var x = 1.0f
        for (i in 0 until total) { xs[i] = x; x += speedOf(d) * (airOf(d) + RECOVER + .1f + rng.nextFloat() * .5f * (1f - .5f * d)) }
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
        run += v * dt
        if (jump >= 0f) { jump += dt; if (jump > airTime) { jump = -1f; recover = RECOVER } }
        for (i in 0 until total) {
            if (done[i]) continue
            if (xs[i] < .25f + .04f && xs[i] > .25f - .04f && height() < clearH && !hitFlag[i]) { hitFlag[i] = true; stumble = .6f; msg = "¡Tropezaste!"; good = false; done[i] = true }
            else if (xs[i] < .25f - .04f) { done[i] = true; if (!hitFlag[i]) { cleared++; msg = "" } }
        }
        if (stumble <= 0f && msg == "¡Tropezaste!") msg = ""
        if (xs[total - 1] < -.1f) finished = true
    }

    override fun tap(x: Float, y: Float) { if (jump < 0f && recover <= 0f && !finished) jump = 0f }

    override fun draw(s: DrawScope) = with(s) {
        val w = size.width
        val h = size.height
        val gy = .74f
        trackSideView(gy)
        val sh = w * .2f
        // Las marcas de la pista pasan hacia atrás.
        for (i in 0 until 8) {
            val x = (i * .2f) - run % .2f
            drawLine(Color(0x33FFFFFF), px(x, gy + .03f), px(x, gy + .06f), 2f)
        }
        for (i in 0 until total) {
            if (xs[i] < -.1f || xs[i] > 1.1f) continue
            // Alto dibujado = alto que hay que superar: así no se ve al jugador atravesando la barra.
            hurdle(px(xs[i], gy), clearH * h * .45f, hitFlag[i])
        }
        val up = height() * h * .45f
        val pose = when {
            stumble > .3f -> Pose.FALLEN
            jump >= 0f -> Pose.JUMP
            else -> Pose.RUN
        }
        athlete(0, Who.ME, px(.25f, gy), height = sh, heading = Facing.RIGHT, pose = pose, poseT = max(0f, jump), moving = stumble <= .3f, pace = if (stumble > 0f) .6f else 1.5f, lift = up)
    }
}

@Composable
internal fun HurdlesScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { HurdlesGame(Random(seed), d) }
    MiniHost("Vallas", "Toca para saltar justo antes de cada valla.", st, onFinish)
}

/** Arranques: se mantiene apretado para cargar y se suelta dentro de la zona verde. */
internal class LaunchGame(val rng: Random, val d: Float) : Mini() {
    private val rounds = 6
    private var round = 0
    internal var p = 0f
        private set
    internal var holding = false
        private set
    internal var zone = .6f
        private set
    private var wait = 0f
    private var sum = 0f
    private var lastScore = 0f
    private var run = 0f
    private var base = .6f
    private var clock = 0f
    internal val zw get() = .09f - .02f * d
    internal val rate get() = 1.3f + .9f * d
    override val score get() = (sum / rounds).coerceIn(0f, 1f)

    init { newZone() }
    private fun newZone() { base = .4f + rng.nextFloat() * .5f; zone = base; clock = 0f; p = 0f }

    override fun tick(dt: Float) {
        hud = "Arranque ${min(round + 1, rounds)}/$rounds"
        if (finished) return
        if (wait > 0f) {
            wait -= dt
            run += dt * (.4f + lastScore)
            if (wait <= 0f) { msg = ""; run = 0f; if (round >= rounds) finished = true else newZone() }
            return
        }
        // Con nivel, la zona se mueve mientras cargas.
        clock += dt
        zone = (base + .06f * d * sin(clock * 2f)).coerceIn(.05f, .97f)
        if (holding) p = min(1f, p + dt * rate)
        // Se pasa de rosca si llega al tope.
        if (holding && p >= 1f) release()
    }

    override fun down() { if (wait <= 0f && !finished) holding = true }
    override fun up() { if (holding) release() }

    private fun release() {
        holding = false
        val e = abs(p - zone)
        lastScore = if (e <= zw) 1f else (1f - (e - zw) / .3f).coerceIn(0f, 1f) * .7f
        if (p >= 1f) lastScore = 0f
        sum += lastScore
        msg = when { lastScore >= 1f -> "¡Salida perfecta!"; lastScore > .4f -> "Buena salida"; else -> "Mala salida" }
        good = lastScore > .4f
        round++
        wait = 1.2f
    }

    override fun draw(s: DrawScope) = with(s) {
        val w = size.width
        val h = size.height
        val gy = .74f
        trackSideView(gy)
        val bx = .12f; val bw = .76f; val by = .07f; val bh = .07f
        rectN(Color(0xCC0E1A12), bx - .01f, by - .01f, bw + .02f, bh + .02f)
        rectN(Good.copy(alpha = .55f), bx + bw * (zone - zw), by, bw * zw * 2f, bh)
        rectN(if (holding) Color.White else Color(0xFF9AA79F), bx, by + bh * .2f, bw * p, bh * .6f)
        drawRect(Color.White, px(bx, by), Size(w * bw, h * bh), style = Stroke(w * .006f))
        // Salida desde los tacos: agachado mientras cargas y arranca a correr según la calidad de la salida.
        val sh = w * .2f
        val rx = .14f + (if (wait > 0f) min(.7f, run * .5f) else 0f)
        val running = wait > 0f && lastScore > .15f
        athlete(0, Who.ME, px(rx, gy), height = sh, heading = Facing.RIGHT, pose = if (running) Pose.RUN else Pose.CROUCH, moving = running, pace = .8f + lastScore)
    }
}

@Composable
internal fun LaunchScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { LaunchGame(Random(seed), d) }
    MiniHost("Arranques", "Mantén apretado para cargar y suelta dentro de la zona verde.", st, onFinish)
}

// ====================================================================== MARCA

/** Marca al hombre: seguir con el dedo al atacante, que cambia de ritmo y amaga. */
internal class ShadowGame(val rng: Random, val d: Float) : Mini() {
    private val duration = 16f
    private var t = 0f
    internal var ax = .5f
        private set
    internal var ay = .4f
        private set
    private var gx = .5f
    private var gy = .4f
    private var mx = .5f
    private var my = .7f
    private var tx = .5f
    private var ty = .7f
    private var next = 0f
    private var burst = 0f
    private var inside = 0f
    internal val r get() = .115f - .04f * d
    override val score get() = (inside / duration * 1.05f).coerceIn(0f, 1f)

    override fun drag(x: Float, y: Float) { tx = x.coerceIn(.04f, .96f); ty = y.coerceIn(.06f, .94f) }

    override fun tick(dt: Float) {
        hud = "${max(0f, duration - t).toInt() + 1}s"
        if (finished) return
        t += dt
        next -= dt
        burst = max(0f, burst - dt)
        if (next <= 0f) {
            gx = .1f + rng.nextFloat() * .8f; gy = .1f + rng.nextFloat() * .75f
            next = (1.0f - .5f * d) * (.6f + rng.nextFloat() * .8f)
            // Amague: cambia de ritmo con un pique corto (antes saltaba de golpe al destino).
            if (d > .25f && rng.nextFloat() < .35f) burst = .35f
        }
        val sp = (.42f + .42f * d) * (if (burst > 0f) 2.2f else 1f)
        val dx = gx - ax; val dy = gy - ay
        val len = max(.001f, kotlin.math.hypot(dx, dy))
        ax += dx / len * sp * dt * min(1f, len * 4f); ay += dy / len * sp * dt * min(1f, len * 4f)
        mx += (tx - mx) * min(1f, dt * 11f); my += (ty - my) * min(1f, dt * 11f)
        if (dist(mx, my, ax, ay) < r) inside += dt
        if (t >= duration) finished = true
    }

    override fun draw(s: DrawScope) = with(s) {
        pitchGround(0f, 52.5f, 9f)
        val w = size.width
        val sh = w * .16f
        val close = dist(mx, my, ax, ay) < r
        val a = px(ax, ay)
        // El aro de marca: verde si estás pegado, rojo si se te escapa.
        drawCircle((if (close) Good else Bad).copy(alpha = .18f), rh(r), a)
        drawCircle(if (close) Good else Bad, rh(r), a, style = Stroke(w * .008f))
        val head = atan2(gy - ay, gx - ax)
        val me = px(mx, my)
        // El atacante corre con la pelota hacia donde quiere ir; tú lo marcas de cerca, de cara a él.
        athlete(1, Who.RIVAL, Offset(a.x, a.y + sh * .45f), height = sh, heading = head, moving = true, pace = 1.3f)
        pixelBall(Offset(a.x + cos(head) * sh * .38f, a.y + sh * .4f + sin(head) * sh * .12f), w * .014f, spin = t * 10f)
        athlete(0, Who.ME, Offset(me.x, me.y + sh * .45f), height = sh * 1.05f, heading = atan2(ay - my, ax - mx), moving = abs(tx - mx) + abs(ty - my) > .01f, pace = 1.3f)
    }
}

@Composable
internal fun ShadowScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { ShadowGame(Random(seed), d) }
    MiniHost("Marca al hombre", "Arrastra el dedo para quedarte pegado al atacante rojo.", st, onFinish)
}

/** Contra la contra: atacantes por varios carriles; tocar el carril cuando entran a la zona de quite. */
internal class LanesDefGame(val rng: Random, val d: Float) : Mini() {
    private val total = 14
    internal val lanes = if (d < .45f) 4 else 5
    internal val spawnAt = FloatArray(total)
    internal val lane = IntArray(total) { rng.nextInt(lanes) }
    internal val y = FloatArray(total) { -1f }
    internal val state = IntArray(total) // 0 espera, 1 corre, 2 detenido, 3 gol
    private val cool = FloatArray(lanes)
    internal var clock = 0f
        private set
    private var stopped = 0
    private var tackleLane = -1
    private var tackleY = 0f
    private var tackleAge = 9f
    private val speed get() = .38f + .30f * d
    override val score get() = (stopped.toFloat() / total).coerceIn(0f, 1f)

    init {
        var t = 1.0f
        for (i in 0 until total) { spawnAt[i] = t; t += (1.2f - .6f * d) * (.6f + rng.nextFloat() * .8f) }
    }

    override fun tick(dt: Float) {
        hud = "Frenados $stopped/$total"
        tackleAge += dt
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
        val i = (0 until total).firstOrNull { state[it] == 1 && lane[it] == l && y[it] in ZONE_TOP..ZONE_BOTTOM }
        if (i != null) { state[i] = 2; stopped++; msg = "¡Quite!"; good = true; tackleLane = l; tackleY = y[i]; tackleAge = 0f }
        else { cool[l] = .7f; msg = "Mal momento"; good = false }
    }

    internal companion object {
        const val ZONE_TOP = .55f
        const val ZONE_BOTTOM = .8f
    }

    override fun draw(s: DrawScope) = with(s) {
        val w = size.width
        // Nuestro arco abajo: los atacantes bajan corriendo hacia él.
        pitchGround(0f, 91f, 10f)
        miniArt?.goalFrames(this)
        val sh = w * (if (lanes == 4) .17f else .15f)
        for (l in 0 until lanes) {
            val x0 = l.toFloat() / lanes
            if (l > 0) drawLine(Color(0x33FFFFFF), px(x0, 0f), px(x0, 1f), 1f)
            if (cool[l] > 0f) rectN(Bad.copy(alpha = .22f), x0, 0f, 1f / lanes, 1f)
        }
        rectN(Good.copy(alpha = .12f), 0f, ZONE_TOP, 1f, ZONE_BOTTOM - ZONE_TOP)
        drawLine(Good.copy(alpha = .6f), px(0f, ZONE_TOP), px(1f, ZONE_TOP), 1.5f)
        drawLine(Good.copy(alpha = .6f), px(0f, ZONE_BOTTOM), px(1f, ZONE_BOTTOM), 1.5f)
        for (i in 0 until total) if (state[i] == 1 || state[i] == 2) {
            val cx = (lane[i] + .5f) / lanes
            val c = px(cx, y[i])
            if (state[i] == 1) {
                athlete(i, Who.RIVAL, Offset(c.x, c.y + sh * .45f), height = sh, heading = Facing.DOWN, moving = true, pace = 1.4f)
                pixelBall(Offset(c.x + sh * .2f, c.y + sh * .5f), w * .014f, spin = clock * 12f)
            } else athlete(i, Who.RIVAL, Offset(c.x, c.y + sh * .45f), height = sh, heading = Facing.DOWN, pose = Pose.FALLEN)
        }
        // Tu barrida: aparece en el carril donde cortaste la jugada.
        if (tackleLane >= 0 && tackleAge < .55f) {
            val c = px((tackleLane + .5f) / lanes, tackleY)
            athlete(99, Who.ME, Offset(c.x, c.y + sh * .5f), height = sh * 1.05f, heading = Facing.DOWN, pose = Pose.SLIDE, poseT = tackleAge)
        }
    }
}

@Composable
internal fun LanesDefScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { LanesDefGame(Random(seed), d) }
    MiniHost("Contra la contra", "Toca el carril cuando el atacante está en la franja verde.", st, onFinish)
}

// ====================================================================== GIMNASIO

/** Pulso: mantener el marcador dentro de la franja que se mueve, levantando la barra. */
internal class PulseGame(val rng: Random, val d: Float) : Mini() {
    private val duration = 16f
    internal var t = 0f
        private set
    internal var p = .3f
        private set
    private var v = 0f
    internal var holding = false
        private set
    private var inside = 0f
    internal val w get() = .21f - .08f * d
    internal fun zone() = .5f + (.3f - w / 2f) * sin(t * (1.1f + 1.3f * d)) * (if (d > .3f) cos(t * .7f + 1f) else 1f)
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
        gymView()
        val sw = size.width
        // El marcador, a la izquierda: la franja verde se mueve y hay que mantener la línea adentro.
        val bx = .06f; val bw = .15f; val by = .08f; val bh = .8f
        rectN(Color(0xDD0B120E), bx, by, bw, bh)
        val z = zone()
        rectN(Good.copy(alpha = .5f), bx, by + bh * (1f - z - w / 2f), bw, bh * w)
        val my = by + bh * (1f - p)
        val ok = abs(p - z) <= w / 2f
        rectN(if (ok) Good else Bad, bx - .03f, my - .008f, bw + .06f, .016f)
        drawRect(Color.White, px(bx, by), Size(sw * bw, size.height * bh), style = Stroke(sw * .006f))
        // El atleta sube y baja la barra al mismo tiempo que el marcador.
        val ht = sw * .4f
        val feet = Offset(sw * .62f, size.height * .9f)
        val barY = feet.y - ht * (.7f + .45f * p)
        val pose = when { p > .62f -> Pose.CELEBRATE; p < .25f -> Pose.CROUCH; else -> Pose.IDLE }
        athlete(0, Who.ME, feet, height = ht, heading = Facing.DOWN, pose = pose)
        drawRect(Color(0xFFD5DAE0), Offset(sw * .3f, barY), Size(sw * .64f, 2f))
        for (sx in listOf(.3f, .94f)) {
            val x = sw * sx
            drawRect(Color(0xFF2B312E), Offset(x - (if (sx < .5f) 4f else 1f), barY - 13f), Size(5f, 28f))
            drawRect(Color(0xFF444C48), Offset(x - (if (sx < .5f) 4f else 1f) + (if (sx < .5f) -5f else 5f), barY - 9f), Size(4f, 20f))
        }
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
    private var tapAge = 9f

    /**
     * Repeticiones que se piden. Se pide una fracción del máximo teórico que permite la fatiga (si no, la A sería imposible),
     * que sube con el nivel: .62 (sobrado) a .9 (justo).
     */
    val target = (maxReps(d, duration) * (.62f + .28f * d)).toInt().coerceAtLeast(10)
    override val score get() = (reps.toFloat() / target).coerceIn(0f, 1f)

    companion object {
        /** Cuánto baja la fatiga por segundo si se respira, y bloqueado (más lento: bloquearse sale caro). */
        const val FREE_DECAY = .38f
        const val LOCKED_DECAY = .30f

        /** Tocar estando bloqueado cansa más todavía: tocar a lo loco no sirve. */
        const val LOCKED_TAP = .03f

        /** Cuánto cansa cada repetición. */
        fun cost(d: Float) = .085f + .05f * d

        /** Máximo de repeticiones en [duration] segundos manteniéndose justo debajo del tope de fatiga. */
        fun maxReps(d: Float, duration: Float): Float = (FREE_DECAY * duration + 1f - cost(d)) / cost(d)
    }

    override fun tick(dt: Float) {
        hud = "Reps $reps · ${max(0f, duration - t).toInt() + 1}s"
        tapAge += dt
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
        tapAge = 0f
        fatigue += cost(d)
        if (fatigue >= 1f) { fatigue = 1f; locked = true; msg = "¡Sin aire! Recupera"; good = false }
    }

    override fun draw(s: DrawScope) = with(s) {
        gymView()
        val w = size.width
        val h = size.height
        val bx = .12f; val bw = .76f; val by = .06f; val bh = .06f
        rectN(Color(0xDD0B120E), bx - .01f, by - .01f, bw + .02f, bh + .02f)
        val col = when { locked -> Bad; fatigue > .7f -> Color(0xFFFFB020); else -> Good }
        rectN(col, bx, by, bw * fatigue, bh)
        drawRect(Color.White, px(bx, by), Size(w * bw, h * bh), style = Stroke(w * .006f))
        // Sentadillas con salto: cada toque es una repetición; sin aire, queda agachado recuperando.
        val ht = w * .46f
        val jumping = !locked && tapAge < .14f
        val pose = when {
            locked -> Pose.CROUCH
            jumping -> Pose.JUMP
            reps % 2 == 0 -> Pose.IDLE
            else -> Pose.CROUCH
        }
        athlete(0, Who.ME, Offset(w / 2, h * .88f), height = ht, heading = Facing.DOWN, pose = pose, lift = if (jumping) (1f - tapAge / .14f) * ht * .22f else 0f)
        rectN(Good, bx, .95f, bw * (reps.toFloat() / target).coerceAtMost(1f), .02f)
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
    private val rounds = 10
    private var round = 0
    internal val mx = FloatArray(5)
    internal val my = FloatArray(5)
    private val rivals = if (d > .6f) 5 else 4
    internal val rx = FloatArray(5)
    internal val ry = FloatArray(5)
    internal var free = 0
        private set
    internal var t = 0f
        private set
    internal var pause = 0f
        private set
    private var sum = 0f
    internal val limit get() = 3.8f - 1.6f * d
    override val score get() = (sum / rounds).coerceIn(0f, 1f)
    private val free_r = .26f
    private var passTo = -1
    private companion object { const val MARKED = .13f }

    init { layout() }

    private fun layout() {
        t = 0f
        var tries = 0
        do {
            for (i in 0 until 5) { mx[i] = .12f + rng.nextFloat() * .76f; my[i] = .1f + rng.nextFloat() * .68f }
            val spaced = (0 until 5).all { a -> (0 until 5).all { b -> a == b || dist(mx[a], my[a], mx[b], my[b]) > .14f } }
            if (!spaced) continue
            val f = rng.nextInt(5)
            // Un rival pegado a cada compañero marcado; los que sobran, lejos del libre.
            val marked = (0 until 5).filter { it != f }.shuffled(rng)
            for (i in 0 until rivals) {
                if (i < marked.size) {
                    val m = marked[i]
                    val ang = rng.nextFloat() * 6.283f
                    val r = .05f + rng.nextFloat() * .05f
                    rx[i] = (mx[m] + cos(ang) * r).coerceIn(.06f, .94f); ry[i] = (my[m] + sin(ang) * r).coerceIn(.06f, .86f)
                } else { rx[i] = .12f + rng.nextFloat() * .76f; ry[i] = .1f + rng.nextFloat() * .68f }
            }
            // El libre tiene que verse libre: nadie cerca de él y los demás bien marcados (sin casos dudosos).
            val near = (0 until 5).map { m -> (0 until rivals).minOf { dist(mx[m], my[m], rx[it], ry[it]) } }
            val frees = (0 until 5).filter { near[it] > free_r }
            val clear = (0 until 5).all { it in frees || near[it] < MARKED }
            if (frees == listOf(f) && clear) { free = f; passTo = -1; return }
        } while (++tries < 400)
        // Último recurso: forzamos un compañero libre.
        passTo = -1
        free = 0; mx[0] = .5f; my[0] = .5f
        for (i in 0 until rivals) { rx[i] = if (i % 2 == 0) .1f else .9f; ry[i] = if (i < 2) .1f else .75f }
        for (m in 1 until 5) { mx[m] = if (m % 2 == 0) .2f else .8f; my[m] = if (m < 3) .2f else .7f; rx[m - 1] = mx[m] + .02f; ry[m - 1] = my[m] }
        if (rivals > 4) { rx[4] = .5f; ry[4] = .78f }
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
        passTo = m
        if (m == free) { sum += .6f + .4f * (1f - t / limit); msg = "¡Libre!"; good = true }
        else { msg = "Ese tiene marca"; good = false }
        round++
        pause = 1f
    }

    override fun draw(s: DrawScope) = with(s) {
        boardView()
        val w = size.width
        val sh = w * .12f
        for (i in 0 until rivals) athlete(10 + i, Who.RIVAL, Offset(px(rx[i], ry[i]).x, px(rx[i], ry[i]).y + sh * .45f), height = sh, heading = Facing.DOWN)
        for (i in 0 until 5) {
            val c = px(mx[i], my[i])
            athlete(i, Who.MATE, Offset(c.x, c.y + sh * .45f), height = sh, heading = Facing.DOWN, ring = if (pause > 0f && i == free) Good else null)
        }
        // Tú, con la pelota, abajo: eres el que tiene que pasar.
        athlete(0, Who.ME, px(.5f, .95f), height = sh * 1.1f, heading = Facing.UP)
        // La pelota va hacia el compañero que tocaste.
        val k = if (pause > 0f && passTo >= 0) ((1f - pause) / .3f).coerceIn(0f, 1f) else 0f
        val to = if (passTo >= 0) Offset(mx[passTo], my[passTo] + .03f) else Offset(.55f, .94f)
        pixelBall(px(lerp(.55f, to.x, k), lerp(.94f, to.y, k)), w * .014f)
        rectN(Good, .05f, .985f, .9f * (1f - t / limit).coerceIn(0f, 1f), .012f)
    }
}

@Composable
internal fun FreeManScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { FreeManGame(Random(seed), d) }
    MiniHost("El que está libre", "Toca al compañero azul que no tiene un rival cerca.", st, onFinish)
}

/** ¿Qué cambió? Una formación se muestra, desaparece y vuelve con un jugador movido. */
internal class SpotChangeGame(val rng: Random, val d: Float) : Mini() {
    private val rounds = 10
    private val n = if (d > .5f) 9 else 8
    private var round = 0
    internal val bx = FloatArray(n)
    internal val by = FloatArray(n)
    internal val ax = FloatArray(n)
    internal val ay = FloatArray(n)
    internal var moved = 0
        private set
    internal var phase = 0 // 0 muestra A, 1 oculta, 2 muestra B (se responde), 3 resultado
        private set
    private var t = 0f
    private var sum = 0f
    private val show get() = 1.9f - .9f * d
    private val delta get() = .13f - .07f * d
    override val score get() = (sum / rounds).coerceIn(0f, 1f)

    init { layout() }

    private fun layout() {
        for (i in 0 until n) {
            var tries = 0
            do { bx[i] = .12f + rng.nextFloat() * .76f; by[i] = .1f + rng.nextFloat() * .8f } while ((0 until i).any { dist(bx[it], by[it], bx[i], by[i]) < .13f } && ++tries < 60)
            ax[i] = bx[i]; ay[i] = by[i]
        }
        moved = rng.nextInt(n)
        var tries = 0
        do {
            val a = rng.nextFloat() * 6.283f
            ax[moved] = (bx[moved] + cos(a) * delta / aspect.coerceAtLeast(.3f)).coerceIn(.08f, .92f)
            ay[moved] = (by[moved] + sin(a) * delta).coerceIn(.08f, .92f)
        } while ((dist(ax[moved], ay[moved], bx[moved], by[moved]) < delta * .8f ||
                (0 until n).any { it != moved && dist(ax[moved], ay[moved], bx[it], by[it]) < .12f }) && ++tries < 40)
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
        boardView()
        val w = size.width
        val sh = w * .12f
        fun who(i: Int) = if (i == 0) Who.ME else Who.MATE
        when (phase) {
            0 -> for (i in 0 until n) { val c = px(bx[i], by[i]); athlete(i, who(i), Offset(c.x, c.y + sh * .45f), height = sh, heading = Facing.DOWN) }
            2, 3 -> for (i in 0 until n) {
                val c = px(ax[i], ay[i])
                athlete(i, who(i), Offset(c.x, c.y + sh * .45f), height = sh, heading = Facing.DOWN, ring = if (phase == 3 && i == moved) Good else null)
            }
        }
        if (phase == 1) rectN(Color(0x22FFFFFF), .3f, .45f, .4f, .1f)
        if (phase == 0) rectN(Good, .05f, .985f, .9f * (1f - t / show).coerceIn(0f, 1f), .012f)
    }
}

@Composable
internal fun SpotChangeScreen(d: Float, seed: Long, onFinish: (Float) -> Unit) {
    val st = remember { SpotChangeGame(Random(seed), d) }
    MiniHost("¿Qué cambió?", "Memoriza la formación y toca al jugador que se movió.", st, onFinish)
}
