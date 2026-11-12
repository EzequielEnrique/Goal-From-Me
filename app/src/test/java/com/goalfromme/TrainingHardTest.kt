package com.goalfromme

import com.goalfromme.ui.training.AimPassGame
import com.goalfromme.ui.training.ChainGame
import com.goalfromme.ui.training.DefState
import com.goalfromme.ui.training.DribState
import com.goalfromme.ui.training.FinState
import com.goalfromme.ui.training.FreeManGame
import com.goalfromme.ui.training.GymState
import com.goalfromme.ui.training.LanesDefGame
import com.goalfromme.ui.training.LaunchGame
import com.goalfromme.ui.training.MovesGame
import com.goalfromme.ui.training.PassState
import com.goalfromme.ui.training.PulseGame
import com.goalfromme.ui.training.ShadowGame
import com.goalfromme.ui.training.SlalomGame
import com.goalfromme.ui.training.SpotChangeGame
import com.goalfromme.ui.training.SprintState
import com.goalfromme.ui.training.VideoState
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Los minijuegos se subieron de dificultad: acá un "robot" que juega perfecto tiene que seguir llegando a la A en todos los
 * niveles (si no, el juego sería imposible), y uno que juega flojo o a lo loco no. Los números salen impresos para poder ajustarlos.
 */
class TrainingHardTest {
    private val dt = 1f / 60f
    private val levels = listOf(0f, .5f, 1f)

    private fun report(name: String, d: Float, good: Float, bad: Float) =
        println("DIFICIL %-12s d=%.1f  perfecto=%.2f  flojo=%.2f".format(name, d, good, bad))

    // ------------------------------------------------------------------ definición

    @Test fun `definicion - esperar a que la mira pase por el blanco da A y patear apenas se puede no`() {
        for (d in levels) {
            val good = FinState(Random(2), d)
            var t = 0f
            while (!good.finished && t < 120f) {
                if (good.phase == 0) {
                    val dist = hypot(good.u - good.tu, (good.v - good.tv) * .4f)
                    val blocked = good.keeper && kotlin.math.abs(good.u - good.kx) < .10f && good.v > .3f && dist > good.r * .6f
                    if (dist <= good.r * .85f && !blocked) good.shoot()
                }
                good.tick(dt / 4f); t += dt / 4f   // la mira es rapida: el robot mira cuatro veces por cuadro, como quien anticipa el cruce
            }
            val rush = FinState(Random(2), d)
            t = 0f
            while (!rush.finished && t < 120f) { if (rush.phase == 0) rush.shoot(); rush.tick(dt); t += dt }
            report("definicion", d, good.score, rush.score)
            assertTrue("d=$d terminó", good.finished)
            assertTrue("d=$d: esperando el momento tiene que dar A y dio ${good.score}", good.score >= .8f)
            assertTrue("d=$d: patear apenas se puede no puede dar A y dio ${rush.score}", rush.score < .8f)
        }
    }

    // ------------------------------------------------------------------ pase

    private fun passGame(d: Float, careful: Boolean): PassState {
        val g = PassState(Random(5), d)
        var t = 0f
        while (!g.finished && t < 200f) {
            if (g.live) {
                if (careful) {
                    val ax = .5f; val ay = .88f
                    val bx = g.nx(g.target); val by = g.ny(g.target)
                    val ux = bx - ax; val uy = by - ay
                    val l2 = ux * ux + uy * uy
                    var cut = false
                    for (i in 0 until g.foes) {
                        val k = (((g.foeX(i) - ax) * ux + (g.foeY(i) - ay) * uy) / l2).coerceIn(0f, 1f)
                        if (hypot(g.foeX(i) - (ax + ux * k), (g.foeY(i) - (ay + uy * k)) * 1.2f) < .075f + .02f) cut = true
                    }
                    if (!cut) g.tap(bx, by)
                } else g.tap(g.nx(g.target), g.ny(g.target))   // pasa sin mirar a los rivales
            }
            g.tick(dt); t += dt
        }
        return g
    }

    @Test fun `pase - mirar a los rivales da A y pasar sin mirar no`() {
        for (d in levels) {
            val good = passGame(d, true)
            val blind = passGame(d, false)
            report("pase", d, good.score, blind.score)
            assertTrue("d=$d terminó", good.finished)
            assertTrue("d=$d: pasando cuando la línea está libre tiene que dar A y dio ${good.score}", good.score >= .8f)
            if (d >= .5f) assertTrue("d=$d: pasar sin mirar no puede dar A y dio ${blind.score}", blind.score < .8f)
        }
    }

    // ------------------------------------------------------------------ regate (carriles)

    @Test fun `regate - esquivar a tiempo da A y quedarse quieto no`() {
        for (d in levels) {
            val g = DribState(Random(3), d)
            var t = 0f
            var cool = 0f
            while (!g.finished && t < 120f) {
                cool -= dt
                // La próxima fila que todavía no pasó: se busca el carril libre más cercano para cuando llegue.
                val row = g.rows.firstOrNull { (g.clock - it.t) / g.travel < g.yp + .06f }
                if (row != null && cool <= 0f) {
                    val blocked = row.lanes.map { g.laneX(row, it, g.yp) }
                    val safe = (0 until g.lanes).filter { l -> blocked.all { abs(it - l) >= .85f } }
                    val goal = safe.minByOrNull { abs(it - g.lane) } ?: g.lane
                    if (goal != g.lane) { g.tap(if (goal < g.lane) .1f else .9f); cool = .09f }
                }
                g.tick(dt); t += dt
            }
            val idle = DribState(Random(3), d)
            t = 0f
            while (!idle.finished && t < 120f) { idle.tick(dt); t += dt }
            report("regate", d, g.score, idle.score)
            assertTrue("d=$d: esquivando tiene que dar A y dio ${g.score} (choques ${g.hits})", g.score >= .8f)
            assertTrue("d=$d: quieto no puede dar A y dio ${idle.score}", idle.score < .8f)
        }
    }

    // ------------------------------------------------------------------ velocidad

    @Test fun `velocidad - alternar rapido da A y repetir el mismo lado no`() {
        for (d in levels) {
            val g = SprintState(Random(2), d)
            var t = 0f
            var acc = 0f
            var side = 0
            while (!g.finished && t < 60f) {
                when (g.phase) {
                    1 -> { g.tap(0); side = 1; acc = 0f }
                    2 -> { acc += dt; if (acc >= 1f / 9f) { acc = 0f; g.tap(side); side = 1 - side } }
                }
                g.tick(dt); t += dt
            }
            val same = SprintState(Random(2), d)
            t = 0f
            acc = 0f
            while (!same.finished && t < 60f) {
                if (same.phase >= 1) { acc += dt; if (acc >= 1f / 9f) { acc = 0f; same.tap(0) } }
                same.tick(dt); t += dt
            }
            report("velocidad", d, g.score, same.score)
            assertTrue("d=$d: alternando a 9 toques por segundo tiene que dar A y dio ${g.score} (pasos ${g.steps} de ${g.target})", g.score >= .8f)
            assertTrue("d=$d: repetir el lado no puede dar A y dio ${same.score}", same.score < .8f)
        }
    }

    // ------------------------------------------------------------------ marca

    @Test fun `marca - tocar con el atacante en la zona da A y tocar al arrancar no`() {
        for (d in levels) {
            val g = DefState(Random(4), d)
            var t = 0f
            while (!g.finished && t < 120f) {
                if (g.phase == 0 && abs(g.x - g.zoneC) < g.zoneW * .2f) g.tap()
                g.tick(dt); t += dt
            }
            val early = DefState(Random(4), d)
            t = 0f
            while (!early.finished && t < 120f) { if (early.phase == 0 && early.t < .2f) early.tap(); early.tick(dt); t += dt }
            report("marca", d, g.score, early.score)
            assertTrue("d=$d: tocando en la zona tiene que dar A y dio ${g.score}", g.score >= .8f)
            assertTrue("d=$d: tocar apenas arranca no puede dar A y dio ${early.score}", early.score < .8f)
        }
    }

    // ------------------------------------------------------------------ gimnasio

    @Test fun `gimnasio - tocar al ritmo da A y llegar tarde no`() {
        for (d in levels) {
            val g = GymState(Random(1), d)
            var t = 0f
            while (!g.finished && t < 60f) {
                val i = (0 until GymState.REPS).firstOrNull { g.result[it] < 0f }
                if (i != null && g.clock >= g.beats[i]) g.tap()
                g.tick(dt); t += dt
            }
            val late = GymState(Random(1), d)
            t = 0f
            while (!late.finished && t < 60f) {
                val i = (0 until GymState.REPS).firstOrNull { late.result[it] < 0f }
                if (i != null && late.clock >= late.beats[i] + .13f) late.tap()
                late.tick(dt); t += dt
            }
            report("gimnasio", d, g.score, late.score)
            assertTrue("d=$d: al ritmo tiene que dar A y dio ${g.score}", g.score >= .8f)
            if (d >= .5f) assertTrue("d=$d: 130 ms tarde no puede dar A y dio ${late.score}", late.score < .8f)
        }
    }

    // ------------------------------------------------------------------ video y táctica

    @Test fun `video - recordar la secuencia da A y tocar al azar no`() {
        for (d in levels) {
            val g = VideoState(Random(4), d)
            var t = 0f
            while (!g.finished && t < 400f) {
                if (g.phase == 2) {
                    val cell = if (g.reversed) g.seq[g.seq.size - 1 - g.idx] else g.seq[g.idx]
                    g.tap(.08f + .84f * ((cell % g.cols) + .5f) / g.cols, .1f + .8f * ((cell / g.cols) + .5f) / 3f)
                }
                g.tick(dt); t += dt
            }
            val rnd = java.util.Random(8)
            val guess = VideoState(Random(4), d)
            t = 0f
            while (!guess.finished && t < 400f) {
                if (guess.phase == 2) guess.tap(rnd.nextFloat(), rnd.nextFloat())
                guess.tick(dt); t += dt
            }
            report("video", d, g.score, guess.score)
            assertTrue("d=$d: recordando tiene que dar A y dio ${g.score}", g.score >= .8f)
            assertTrue("d=$d: al azar no puede dar A y dio ${guess.score}", guess.score < .8f)
        }
    }

    // ------------------------------------------------------------------ pase con mira

    @Test fun `pase con mira - tocar cuando apunta da A y tocar a destiempo no`() {
        for (d in levels) {
            val g = AimPassGame(Random(6), d)
            var t = 0f
            while (!g.finished && t < 120f) {
                if (abs(g.aim() - g.angles[g.target]) <= g.tol * .5f) g.tap(.5f, .5f)
                g.tick(dt); t += dt
            }
            val off = AimPassGame(Random(6), d)
            t = 0f
            while (!off.finished && t < 120f) {
                // Toca cuando la mira está "más o menos" cerca: a unos 3 márgenes del compañero.
                if (abs(off.aim() - off.angles[off.target]) in (off.tol * 2.5f)..(off.tol * 3.5f)) off.tap(.5f, .5f)
                off.tick(dt); t += dt
            }
            report("mira", d, g.score, off.score)
            assertTrue("d=$d: apuntando bien tiene que dar A y dio ${g.score}", g.score >= .8f)
            assertTrue("d=$d: tocar a destiempo no puede dar A y dio ${off.score}", off.score < .8f)
        }
    }

    // ------------------------------------------------------------------ arranques

    @Test fun `arranques - soltar en la zona da A y soltar a ojo no`() {
        for (d in levels) {
            val g = LaunchGame(Random(7), d)
            var t = 0f
            while (!g.finished && t < 200f) {
                g.down()
                if (g.holding && g.p >= g.zone) g.up()
                g.tick(dt); t += dt
            }
            val eye = LaunchGame(Random(7), d)
            t = 0f
            var held = 0f
            while (!eye.finished && t < 200f) {
                eye.down()
                if (eye.holding) { held += dt; if (held >= .55f / eye.rate) { eye.up(); held = 0f } } else held = 0f
                eye.tick(dt); t += dt
            }
            report("arranques", d, g.score, eye.score)
            assertTrue("d=$d: soltando en la zona tiene que dar A y dio ${g.score}", g.score >= .8f)
            assertTrue("d=$d: soltar siempre al mismo tiempo no puede dar A y dio ${eye.score}", eye.score < .8f)
        }
    }

    // ------------------------------------------------------------------ pulso

    @Test fun `pulso - seguir la franja da A y no tocar nada no`() {
        for (d in levels) {
            val g = PulseGame(Random(2), d)
            var t = 0f
            var last = g.p
            var lastZ = g.zone()
            while (!g.finished && t < 60f) {
                val v = (g.p - last) / dt
                val z = g.zone()
                val zv = (z - lastZ) / dt
                last = g.p
                lastZ = z
                // Velocidad que hace falta para alcanzar a la franja: la de ella mÃ¡s una correcciÃ³n por el error.
                val want = zv + 3.5f * (z - g.p)
                if (v < want) g.down() else g.up()
                g.tick(dt); t += dt
            }
            val idle = PulseGame(Random(2), d)
            t = 0f
            while (!idle.finished && t < 60f) { idle.tick(dt); t += dt }
            report("pulso", d, g.score, idle.score)
            assertTrue("d=$d: siguiendo la franja tiene que dar A y dio ${g.score}", g.score >= .8f)
            assertTrue("d=$d: sin tocar no puede dar A y dio ${idle.score}", idle.score < .8f)
        }
    }

    // ------------------------------------------------------------------ contra la contra

    @Test fun `contra la contra - tocar cada carril a tiempo da A y tocar sin mirar no`() {
        for (d in levels) {
            val g = LanesDefGame(Random(3), d)
            var t = 0f
            var cd = 0f
            while (!g.finished && t < 120f) {
                cd -= dt
                if (cd <= 0f) {
                    val i = (0 until g.state.size).firstOrNull { g.state[it] == 1 && g.y[it] in (LanesDefGame.ZONE_TOP + .04f)..(LanesDefGame.ZONE_BOTTOM - .04f) }
                    if (i != null) { g.tap((g.lane[i] + .5f) / g.lanes, 0f); cd = .15f }
                }
                g.tick(dt); t += dt
            }
            val spam = LanesDefGame(Random(3), d)
            t = 0f
            var acc = 0f
            var k = 0
            while (!spam.finished && t < 120f) {
                acc += dt
                if (acc >= .12f) { acc = 0f; spam.tap(((k++ % spam.lanes) + .5f) / spam.lanes, 0f) }
                spam.tick(dt); t += dt
            }
            report("carriles", d, g.score, spam.score)
            assertTrue("d=$d: tocando a tiempo tiene que dar A y dio ${g.score}", g.score >= .8f)
            assertTrue("d=$d: tocar todos los carriles sin mirar no puede dar A y dio ${spam.score}", spam.score < .8f)
        }
    }

    // ------------------------------------------------------------------ gambetas

    private fun movesScore(d: Float, reaction: Float): Float {
        val g = MovesGame(Random(6), d)
        var t = 0f
        while (!g.finished && t < 120f) {
            if (g.pause <= 0f && !g.fake && g.t >= reaction) {
                val (x, y) = when (g.dir) { 0 -> .5f to .1f; 1 -> .5f to .9f; 2 -> .1f to .5f; else -> .9f to .5f }
                g.tap(x, y)
            }
            g.tick(dt); t += dt
        }
        return g.score
    }

    @Test fun `gambetas - reaccionar rapido da A y reaccionar lento no`() {
        for (d in levels) {
            val quick = movesScore(d, .15f)
            val slow = movesScore(d, .6f)
            report("gambetas", d, quick, slow)
            assertTrue("d=$d: reaccionando en 150 ms tiene que dar A y dio $quick", quick >= .8f)
            if (d >= 1f) assertTrue("d=$d: reaccionar en 600 ms no puede dar A y dio $slow", slow < .8f)
        }
    }

    // ------------------------------------------------------------------ slalom

    @Test fun `slalom - elegir el hueco entre los conos da A y quedarse quieto no`() {
        for (d in levels) {
            val g = SlalomGame(Random(4), d)
            var t = 0f
            while (!g.finished && t < 120f) {
                // Entre los conos que vienen (los próximos .3), el lugar más lejos de todos.
                val ahead = (0 until g.ty.size).filter { g.ty[it] >= g.s - .04f && g.ty[it] <= g.s + .3f }
                if (ahead.isNotEmpty()) {
                    var bestX = .5f
                    var bestGap = -1f
                    var x = .08f
                    while (x <= .92f) {
                        val gap = ahead.minOf { abs(g.coneX(it) - x) }
                        if (gap > bestGap) { bestGap = gap; bestX = x }
                        x += .02f
                    }
                    g.drag(bestX, .5f)
                }
                g.tick(dt); t += dt
            }
            val idleScores = (1L..6L).map { seed ->
                val idle = SlalomGame(Random(seed), d)
                var ti = 0f
                while (!idle.finished && ti < 120f) { idle.tick(dt); ti += dt }
                idle.score
            }
            val idleAvg = idleScores.average().toFloat()
            report("slalom", d, g.score, idleAvg)
            assertTrue("d=$d: esquivando tiene que dar A y dio ${g.score}", g.score >= .8f)
            assertTrue("d=$d: quieto no puede dar A de promedio y dio $idleAvg", idleAvg < .8f)
        }
    }

    // ------------------------------------------------------------------ marca al hombre

    @Test fun `marca al hombre - seguirlo adelantandose da A y quedarse quieto no`() {
        for (d in levels) {
            val g = ShadowGame(Random(5), d)
            var t = 0f
            var pax = g.ax
            var pay = g.ay
            while (!g.finished && t < 60f) {
                val vx = (g.ax - pax) / dt
                val vy = (g.ay - pay) / dt
                pax = g.ax; pay = g.ay
                g.drag(g.ax + vx * .09f, g.ay + vy * .09f)
                g.tick(dt); t += dt
            }
            val idle = ShadowGame(Random(5), d)
            t = 0f
            while (!idle.finished && t < 60f) { idle.tick(dt); t += dt }
            report("sombra", d, g.score, idle.score)
            assertTrue("d=$d: siguiéndolo tiene que dar A y dio ${g.score}", g.score >= .8f)
            assertTrue("d=$d: quieto no puede dar A y dio ${idle.score}", idle.score < .8f)
        }
    }

    // ------------------------------------------------------------------ cadena de pases

    @Test fun `cadena - tocar en orden a buen ritmo da A y tocar lento no`() {
        for (d in levels) {
            fun play(gap: Float): Float {
                val g = ChainGame(Random(8), d)
                var t = 0f
                var acc = 0f
                while (!g.finished && t < 200f) {
                    acc += dt
                    if (acc >= gap && g.next <= g.count) { acc = 0f; g.tap(g.xs[g.next - 1], g.ys[g.next - 1]) }
                    g.tick(dt); t += dt
                }
                return g.score
            }
            val quick = play(.25f)
            val slow = play(.6f)
            report("cadena", d, quick, slow)
            assertTrue("d=$d: a 4 toques por segundo tiene que dar A y dio $quick", quick >= .8f)
            if (d >= .5f) assertTrue("d=$d: a un toque cada 600 ms no puede dar A y dio $slow", slow < .8f)
        }
    }

    // ------------------------------------------------------------------ el que está libre y qué cambió

    @Test fun `el que esta libre - encontrarlo rapido da A y llegar tarde no`() {
        for (d in levels) {
            fun play(wait: Float): Float {
                val g = FreeManGame(Random(2), d)
                var t = 0f
                while (!g.finished && t < 200f) {
                    if (g.pause <= 0f && g.t >= wait) g.tap(g.mx[g.free], g.my[g.free])
                    g.tick(dt); t += dt
                }
                return g.score
            }
            val quick = play(.6f)
            val slow = play(2.6f)
            report("libre", d, quick, slow)
            assertTrue("d=$d: encontrándolo en .6 s tiene que dar A y dio $quick", quick >= .8f)
            if (d >= .5f) assertTrue("d=$d: encontrándolo en 2,6 s no puede dar A y dio $slow", slow < .8f)
        }
    }

    @Test fun `que cambio - saber cual se movio da A y adivinar no`() {
        for (d in levels) {
            val g = SpotChangeGame(Random(3), d)
            var t = 0f
            while (!g.finished && t < 400f) {
                if (g.phase == 2) g.tap(g.ax[g.moved], g.ay[g.moved])
                g.tick(dt); t += dt
            }
            val rnd = java.util.Random(5)
            val guess = SpotChangeGame(Random(3), d)
            t = 0f
            while (!guess.finished && t < 400f) {
                if (guess.phase == 2) { val i = rnd.nextInt(guess.ax.size); guess.tap(guess.ax[i], guess.ay[i]) }
                guess.tick(dt); t += dt
            }
            report("cambio", d, g.score, guess.score)
            assertTrue("d=$d: sabiendo cuál se movió tiene que dar A y dio ${g.score}", g.score >= .8f)
            assertTrue("d=$d: adivinando no puede dar A y dio ${guess.score}", guess.score < .8f)
        }
    }
}
