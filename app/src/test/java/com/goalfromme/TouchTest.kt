package com.goalfromme

import com.goalfromme.ai.AiDirector
import com.goalfromme.ai.MatchScript
import com.goalfromme.ai.SceneContext
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Attr
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.model.Skill
import com.goalfromme.scene.AimInteraction
import com.goalfromme.scene.Grade
import com.goalfromme.scene.HoldInteraction
import com.goalfromme.scene.Interaction
import com.goalfromme.scene.MashInteraction
import com.goalfromme.scene.SceneOutcome
import com.goalfromme.scene.SceneResult
import com.goalfromme.scene.SceneSim
import com.goalfromme.scene.SceneSpec
import com.goalfromme.scene.SceneType
import com.goalfromme.scene.TimingInteraction
import com.goalfromme.scene.TouchKind
import com.goalfromme.scene.TouchNote
import com.goalfromme.scene.TouchTuning
import com.goalfromme.scene.TraceInteraction
import com.goalfromme.scene.TraceShape
import com.goalfromme.scene.Touches
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/** Los gestos de las jugadas: cada uno por separado y la jugada entera con un "jugador robot" que los resuelve. */
class TouchTest {

    // ------------------------------------------------------------------ cada gesto por separado

    private fun timing(ring: Boolean = false, half: Float = .1f, diff: Float = .5f, seed: Long = 7L) =
        TimingInteraction("Remate", "¡PÉGALE!", "", diff, half, seed, ring)

    private fun run(i: Interaction, secs: Float, dt: Float = 1f / 60f) {
        var t = 0f
        while (!i.done && t < secs) {
            i.tick(dt)
            t += dt
        }
    }

    @Test fun `un toque justo en la zona verde es perfecto y uno lejos es un fallo`() {
        val g = timing()
        // Se espera a que el cursor pase por la zona.
        var t = 0f
        while (abs(g.cursor - g.sweet) > .004f && t < 10f) { g.tick(1f / 240f); t += 1f / 240f }
        g.down(.5f, .5f)
        assertTrue(g.done)
        assertTrue("nota ${g.quality}", g.quality >= .95f)
        assertEquals(Grade.PERFECT, g.grade)

        val far = timing()
        run(far, .3f)
        // Lejos de la zona (más de tres anchos).
        while (abs(far.cursor - far.sweet) < .35f && !far.done) far.tick(1f / 240f)
        far.down(.5f, .5f)
        assertTrue("nota ${far.quality}", far.quality < .12f)
    }

    @Test fun `un toque apenas empieza el gesto no cuenta`() {
        val g = timing()
        g.tick(.05f)
        g.down(.5f, .5f)
        assertFalse("un toque anterior no puede disparar el gesto", g.done)
    }

    @Test fun `sin tocar el gesto se resuelve solo y mal`() {
        val g = timing()
        run(g, 20f)
        assertTrue(g.done)
        assertTrue(g.quality < .2f)
        val r = timing(ring = true)
        run(r, 20f)
        assertTrue(r.done)
        assertEquals("¡TARDE!", r.verdict)
    }

    @Test fun `el aro llega a su punto una sola vez y avisa si se toca pronto o tarde`() {
        val early = timing(ring = true)
        run(early, .3f)
        early.down(.5f, .5f)
        assertEquals("¡PRONTO!", early.verdict)
        val onTime = timing(ring = true)
        while (onTime.cursor < onTime.sweet) onTime.tick(1f / 240f)
        onTime.down(.5f, .5f)
        assertTrue(onTime.quality > .85f)
    }

    @Test fun `una zona mas ancha da mejor nota con el mismo error`() {
        // Misma distancia a la zona: el jugador con más estadística (zona más ancha) puntúa mejor.
        fun q(half: Float): Float {
            val g = timing(half = half)
            var t = 0f
            while (abs(g.cursor - (g.sweet + .06f)) > .004f && t < 20f) { g.tick(1f / 240f); t += 1f / 240f }
            g.down(0f, 0f)
            return g.quality
        }
        assertTrue(q(.14f) > q(.075f))
    }

    @Test fun `el pase largo sale corto si se suelta antes y largo si se suelta despues`() {
        fun pass(releaseAt: Float): HoldInteraction {
            val h = HoldInteraction("Pase", "¡PASE!", "", .6f, .1f)
            h.tick(.01f)
            h.down(0f, 0f)
            while (h.level < releaseAt && !h.done) h.tick(1f / 240f)
            if (!h.done) h.up(0f, 0f)
            return h
        }
        val exact = pass(.6f)
        assertTrue("nota ${exact.quality}", exact.quality > .9f)
        assertTrue(abs(exact.signed) < .1f)
        val short = pass(.25f)
        assertTrue(short.signed < -.5f)
        assertEquals("¡CORTO!", short.verdict)
        val long = pass(1f)
        assertTrue(long.signed > .5f)
        assertEquals("¡LARGO!", long.verdict)
        assertTrue(short.quality < .15f && long.quality < .15f)
    }

    @Test fun `mantener sin soltar se suelta solo al llenarse y no se queda colgado`() {
        val h = HoldInteraction("Pase", "¡PASE!", "", .5f, .1f)
        h.down(0f, 0f)
        run(h, 5f)
        assertTrue(h.done)
        assertTrue(h.signed > 0f)
    }

    private fun tracer(shape: TraceShape, tol: Float = .36f) = TraceInteraction("Gambeta", "x", "", shape, tol, shape.seconds)

    /** Dibuja el trazo (pares en la caja de la guía) con el dedo, a 60 cuadros. */
    private fun draw(g: TraceInteraction, boxPts: FloatArray, aspect: Float = .6f) {
        g.aspect = aspect
        g.tick(.3f)
        val pts = TraceInteraction.resample(boxPts, 45)
        for (i in 0 until 45) {
            val x = g.areaX(pts[2 * i])
            val y = g.areaY(pts[2 * i + 1])
            when (i) {
                0 -> g.down(x, y)
                44 -> g.up(x, y)
                else -> g.move(x, y)
            }
            g.tick(1f / 60f)
        }
    }

    @Test fun `calcar bien la forma da buena nota y calcar otra cosa no`() {
        for (shape in TraceShape.entries) {
            val ok = tracer(shape)
            draw(ok, shape.points())
            assertTrue("$shape bien calcada: ${ok.quality}", ok.done && ok.quality >= .9f)
        }
        // Una raya donde se pedía un círculo, y una Z donde se pedía una raya.
        val wrong = tracer(TraceShape.CIRCLE)
        draw(wrong, TraceShape.DOWN.points())
        assertTrue("raya por círculo: ${wrong.quality}", wrong.quality < .3f)
        val wrong2 = tracer(TraceShape.DOWN)
        draw(wrong2, TraceShape.ZIGZAG.points())
        // No tiene por qué ser cero (la raya cruza la Z), pero de ninguna manera cuenta como gambeta lograda.
        assertTrue("Z por raya: ${wrong2.quality}", wrong2.quality < TouchTuning.TRACE_OK - .1f)
        // Medio círculo.
        val half = tracer(TraceShape.CIRCLE)
        draw(half, TraceShape.CIRCLE.points().copyOfRange(0, 30))
        assertTrue("medio círculo: ${half.quality}", half.quality < .4f)
    }

    @Test fun `dibujar al reves una forma con sentido no vale`() {
        val g = tracer(TraceShape.DOWN)
        val p = TraceShape.DOWN.points()
        draw(g, floatArrayOf(p[2], p[3], p[0], p[1]))
        assertTrue("al revés: ${g.quality}", g.quality < .3f)
    }

    @Test fun `un trazo flojo pero parecido pasa y mas permisivo con mas estadistica`() {
        // Temblor de la mano: ±0,07 de la caja.
        val rnd = java.util.Random(5)
        val wobbly = TraceShape.ZIGZAG.points().copyOf()
        val res = TraceInteraction.resample(wobbly, 40)
        for (i in res.indices) res[i] += (rnd.nextGaussian() * .045).toFloat()
        val strict = tracer(TraceShape.ZIGZAG, .30f)
        draw(strict, res)
        val lax = tracer(TraceShape.ZIGZAG, .44f)
        draw(lax, res)
        assertTrue("estricto ${strict.quality} / permisivo ${lax.quality}", lax.quality > strict.quality)
        assertTrue(lax.quality > .5f)
    }

    @Test fun `un toque suelto no cuenta como dibujo y se puede reintentar`() {
        val g = tracer(TraceShape.CIRCLE)
        g.aspect = .6f
        g.tick(.3f)
        g.down(.5f, .5f)
        g.up(.5f, .5f)
        assertFalse(g.done)
        draw(g, TraceShape.CIRCLE.points())
        assertTrue(g.done && g.quality > .8f)
    }

    @Test fun `la guia se ve igual en pantallas altas y anchas`() {
        for (aspect in listOf(.45f, .6f, 1f, 1.8f)) {
            val g = tracer(TraceShape.ZIGZAG)
            draw(g, TraceShape.ZIGZAG.points(), aspect)
            assertTrue("aspecto $aspect: ${g.quality}", g.quality >= .9f)
        }
    }

    @Test fun `machacar rapido da nota alta y velocidad, sin tocar casi nada`() {
        fun mash(tps: Float): MashInteraction {
            val m = MashInteraction("Carrera", "¡CORRE!", "", 2.6f, 6f)
            var t = 0f
            var acc = 0f
            var peak = 0f
            while (!m.done && t < 10f) {
                acc += 1f / 60f
                if (tps > 0f && acc >= 1f / tps) { acc -= 1f / tps; m.down(.5f, .5f) }
                m.tick(1f / 60f)
                peak = max(peak, m.speedFactor)
                t += 1f / 60f
            }
            assertTrue(m.done)
            return m
        }
        val fast = mash(8f)
        val slow = mash(2f)
        val none = mash(0f)
        assertTrue("rápido ${fast.quality}", fast.quality > .85f)
        assertTrue("lento ${slow.quality}", slow.quality in .15f..fast.quality)
        assertTrue("nada ${none.quality}", none.quality < .05f)
        assertTrue(none.speedFactor < 1f)
    }

    @Test fun `apuntar el penal da el rincon elegido`() {
        val a = AimInteraction("Penal", "x", "")
        a.tick(.5f)
        a.down(.5f, .1f) // afuera del arco: no vale
        assertFalse(a.done)
        a.down(.09f, .6f) // abajo a la izquierda
        assertTrue(a.done)
        assertTrue(a.aimX < -.9f && a.aimY < .2f)
        val b = AimInteraction("Penal", "x", "")
        b.tick(.5f)
        b.down(.91f, .31f) // ángulo derecho
        assertTrue(b.aimX > .9f && b.aimY > .9f)
    }

    @Test fun `cualquier cosa que se toque, todos terminan con nota entre 0 y 1`() {
        val rnd = java.util.Random(11)
        repeat(60) { n ->
            val all: List<Interaction> = listOf(
                timing(seed = n.toLong()), timing(ring = true, seed = n.toLong()),
                HoldInteraction("Pase", "x", "", .3f + rnd.nextFloat() * .5f, .1f),
                tracer(TraceShape.entries[n % TraceShape.entries.size]),
                MashInteraction("Carrera", "x", "", 2.4f, 6f), AimInteraction("Penal", "x", ""),
            )
            for (i in all) {
                i.aspect = .4f + rnd.nextFloat()
                var t = 0f
                while (!i.done && t < 30f) {
                    if (rnd.nextFloat() < .1f) i.down(rnd.nextFloat(), rnd.nextFloat())
                    if (rnd.nextFloat() < .3f) i.move(rnd.nextFloat(), rnd.nextFloat())
                    if (rnd.nextFloat() < .08f) i.up(rnd.nextFloat(), rnd.nextFloat())
                    i.tick(1f / 60f)
                    t += 1f / 60f
                }
                assertTrue("${i.kind} no terminó", i.done)
                assertTrue("${i.kind} nota ${i.quality}", i.quality in 0f..1f)
                assertTrue(i.signed in -1f..1f)
            }
        }
    }

    @Test fun `la nota achica el error de forma pareja y la nota media rinde lo mismo que no tocar`() {
        assertTrue(TouchTuning.sigmaMul(1f) < TouchTuning.sigmaMul(.5f))
        assertTrue(TouchTuning.sigmaMul(.5f) < TouchTuning.sigmaMul(0f))
        assertEquals(.4f, TouchTuning.sigmaMul(1f), 1e-4f)
        assertEquals(1.9f, TouchTuning.sigmaMul(0f), 1e-4f)
        // El punto neutro (sigma x1) cae en una nota alcanzable, entre 0,3 y 0,5.
        var q = 0f
        while (TouchTuning.sigmaMul(q) > 1f) q += .01f
        assertTrue("neutro en $q", q in .3f..0.5f)
    }

    // ------------------------------------------------------------------ la jugada entera

    private fun newCareer(pos: Position, seed: Long) =
        WorldGen.newCareer(NewPlayerInput("Test", "Ortega", "Argentina", pos, Foot.DERECHO, 9, Appearance()), seed)

    private fun spec(type: SceneType, level: Float, i: Int): SceneSpec {
        val pos = if (type.defensive) Position.DEFENSOR else Position.DELANTERO
        var c = newCareer(pos, 1000L + i)
        c = c.copy(player = c.player.copy(attrs = Attr.entries.associateWith { level }, form = 50f, morale = 60f))
        val fx = CareerEngine.todaysFixture(c.copy(day = 6))!!
        val script: MatchScript = AiDirector.scriptMatch(c.copy(day = 6), 1, fx)
        val engine = MatchEngine(c.copy(day = 6), script)
        return AiDirector.buildScene(SceneContext(c, script, c.club, engine.opp, 40, 0, 0, 40, emptyList(), mutableSetOf(), type, i))
    }

    /** Una persona jugando: [skill] de 0 (toca cuando se le ocurre) a 1 (clava todo). */
    private class Bot(val skill: Float, seed: Long) {
        val rnd = java.util.Random(seed)
        private val plans = HashMap<Interaction, Any>()
        var asked = 0
        val kinds = HashSet<TouchKind>()

        /** Todo texto que los gestos le muestran a la persona. */
        val texts = HashSet<String>()

        private fun g(sigma: Float) = (rnd.nextGaussian() * sigma).toFloat()

        class Stroke(val pts: ArrayList<FloatArray>, var next: Int = 0)

        fun drive(i: Interaction) {
            if (i !in plans) {
                asked++
                kinds += i.kind
                texts += listOf(i.title, i.hint, i.label)
            }
            when (i) {
                is TimingInteraction -> {
                    val target = (plans.getOrPut(i) { i.sweet + g(lerp(.28f, .018f, skill)) }) as Float
                    // Un cursor que va y viene pasa dos veces por el punto: se toca en cuanto llega.
                    if (i.armed && (if (i.ring) i.cursor >= target else abs(i.cursor - target) < .022f)) i.down(.5f, .5f)
                }
                is HoldInteraction -> {
                    val target = (plans.getOrPut(i) { i.target + g(lerp(.3f, .015f, skill)) }) as Float
                    if (!i.holding) i.down(.5f, .5f)
                    else if (i.level >= target) i.up(.5f, .5f)
                }
                is TraceInteraction -> {
                    i.aspect = .6f
                    val s = plans.getOrPut(i) {
                        // Una mano torpe no tiembla: dibuja la forma corrida, achicada o torcida. Más torpeza, más de todo eso.
                        val sig = lerp(.30f, .01f, skill)
                        val scale = (1f + g(sig * .8f)).coerceIn(.45f, 1.6f)
                        val rot = g(sig * 1.4f)
                        val ox = g(sig)
                        val oy = g(sig)
                        val cs = kotlin.math.cos(rot)
                        val sn = kotlin.math.sin(rot)
                        val r = TraceInteraction.resample(i.guide, 40)
                        Stroke(ArrayList<FloatArray>().also { l ->
                            for (k in 0 until 40) {
                                val u = (r[2 * k] - .5f) * scale
                                val v = (r[2 * k + 1] - .5f) * scale
                                l += floatArrayOf(
                                    i.areaX(.5f + u * cs - v * sn + ox + g(sig * .12f)),
                                    i.areaY(.5f + u * sn + v * cs + oy + g(sig * .12f)),
                                )
                            }
                        })
                    } as Stroke
                    if (s.next < s.pts.size) {
                        val p = s.pts[s.next]
                        if (s.next == 0) i.down(p[0], p[1]) else i.move(p[0], p[1])
                        s.next++
                    } else if (i.drawing) i.up(.5f, .5f)
                }
                is MashInteraction -> {
                    // Toques por segundo entre 1 y 8, con un poco de desorden.
                    if (rnd.nextFloat() < lerp(1f, 8f, skill) / 60f) i.down(.5f, .5f)
                }
                // Una persona apunta a un rincón (derecho o izquierdo), no al medio donde ataja el arquero.
                is AimInteraction -> i.down(if (plans.getOrPut(i) { rnd.nextBoolean() } as Boolean) .1f else .9f, .45f + g(.05f))
                else -> Unit
            }
        }

        private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    }

    /** Juega la jugada cuadro a cuadro, como la pantalla. Devuelve el resultado y el robot. */
    private fun playAs(sp: SceneSpec, skill: Float, seed: Long): Pair<SceneResult, Bot> {
        val sim = SceneSim(sp)
        sim.interactive = true
        val bot = Bot(skill, seed)
        var frames = 0
        while (sim.phase != SceneSim.Phase.DONE && frames++ < 30_000) {
            sim.update(1f / 60f)
            (sim.ask ?: sim.runAsk)?.let { bot.drive(it) }
        }
        assertEquals("la jugada ${sp.type} no terminó", SceneSim.Phase.DONE, sim.phase)
        return sim.result!! to bot
    }

    private fun auto(sp: SceneSpec): SceneResult {
        val sim = SceneSim(sp)
        sim.runToEnd()
        return sim.result!!
    }

    private fun note(kind: TouchKind, grade: Grade) = TouchNote("x", grade.label, grade, 0.5f, kind)

    @Test fun `una ejecucion perfecta es la que clava todo o al menos lo decisivo`() {
        assertFalse(TouchNote.flawless(emptyList()))
        assertTrue(TouchNote.flawless(listOf(note(TouchKind.TIMING, Grade.PERFECT))))
        // Correr mal pero rematar perfecto: lo decisivo salió perfecto.
        assertTrue(TouchNote.flawless(listOf(note(TouchKind.MASH, Grade.POOR), note(TouchKind.TIMING, Grade.PERFECT))))
        // Correr perfecto pero rematar flojo no es perfecto.
        assertFalse(TouchNote.flawless(listOf(note(TouchKind.MASH, Grade.PERFECT), note(TouchKind.TIMING, Grade.POOR))))
        assertFalse(TouchNote.flawless(listOf(note(TouchKind.TIMING, Grade.GOOD))))
        // Si todo lo que hubo fue una carrera perfecta, también cuenta.
        assertTrue(TouchNote.flawless(listOf(note(TouchKind.MASH, Grade.PERFECT))))
        assertFalse(TouchNote.flawless(listOf(note(TouchKind.MASH, Grade.OK))))
    }

    @Test fun `hacerlo perfecto nunca resta nota aunque la jugada salga mal`() {
        var perfectButFailed = 0
        for (type in SceneType.entries) for (i in 0 until 40) {
            val (r, _) = playAs(spec(type, 45f, i), 1f, 900L + i)
            if (TouchNote.flawless(r.touches)) {
                assertTrue("$type: jugada perfecta con nota ${r.ratingDelta} (${r.outcome})", r.ratingDelta >= 0f)
                // Cuando se salvó de un castigo, la pantalla se lo explica.
                if (r.explanation.contains("no te resta nota")) {
                    perfectButFailed++
                    assertTrue("$type: ${r.outcome} con nota ${r.ratingDelta}", r.ratingDelta == 0f)
                }
            }
        }
        // El caso existe de verdad (perfecto y que igual salga mal): si nunca pasara, esta prueba no probaría nada.
        assertTrue("nunca hubo una jugada perfecta que se salvara del castigo", perfectButFailed > 0)
    }

    @Test fun `la nota baja cuando el gesto no fue perfecto y la jugada salio mal`() {
        // El castigo sigue existiendo: lo que se anula es solo el de las jugadas bien ejecutadas.
        var negatives = 0
        for (type in SceneType.entries) for (i in 0 until 30) {
            val (r, _) = playAs(spec(type, 45f, i), 0f, 700L + i)
            if (r.ratingDelta < 0f) {
                negatives++
                assertFalse("$type: nota negativa con ejecución perfecta", TouchNote.flawless(r.touches))
            }
        }
        assertTrue("jugando mal nunca se resta: no tiene sentido ($negatives)", negatives > 0)
    }

    @Test fun `ninguna jugada se cuelga con gestos, juegue como juegue la persona`() {
        for (type in SceneType.entries) for (skill in listOf(0f, .5f, 1f)) for (i in 0 until 12) {
            val sp = spec(type, 55f, i)
            val (r, _) = playAs(sp, skill, i.toLong())
            assertNotNull(r)
            assertTrue("${type} nota fuera de rango ${r.ratingDelta}", r.ratingDelta in -1.5f..2.5f)
        }
    }

    @Test fun `cada tipo de jugada pide los gestos que corresponden`() {
        fun kindsOf(type: SceneType): Set<TouchKind> {
            val all = HashSet<TouchKind>()
            for (i in 0 until 30) {
                val sp = spec(type, 70f, i)
                all += playAs(sp, .8f, i.toLong()).second.kinds
            }
            return all
        }
        assertTrue(TouchKind.MASH in kindsOf(SceneType.BREAKAWAY))
        assertTrue(TouchKind.TIMING in kindsOf(SceneType.BREAKAWAY))
        assertTrue(TouchKind.TIMING in kindsOf(SceneType.EDGE_SHOT))
        assertTrue(TouchKind.TIMING in kindsOf(SceneType.TAP_IN))
        assertTrue(TouchKind.HOLD in kindsOf(SceneType.THROUGH_BALL))
        assertTrue(TouchKind.HOLD in kindsOf(SceneType.CUTBACK))
        assertTrue(TouchKind.TRACE in kindsOf(SceneType.DRIBBLE_DUEL))
        assertTrue(kindsOf(SceneType.PENALTY).containsAll(listOf(TouchKind.AIM, TouchKind.TIMING)))
        assertTrue(TouchKind.TIMING in kindsOf(SceneType.FREE_KICK))
        assertTrue(TouchKind.TIMING in kindsOf(SceneType.CORNER_HEADER))
        assertTrue(kindsOf(SceneType.RECOVERY).containsAll(listOf(TouchKind.MASH, TouchKind.TIMING)))
        assertTrue(TouchKind.TIMING in kindsOf(SceneType.AERIAL_DEFENSE))
    }

    private fun rate(type: SceneType, level: Float, n: Int, skill: Float?, goodIf: (SceneResult) -> Boolean): Float {
        var ok = 0
        for (i in 0 until n) {
            val sp = spec(type, level, i)
            val r = if (skill == null) auto(sp) else playAs(sp, skill, 500L + i).first
            if (goodIf(r)) ok++
        }
        return ok * 100f / n
    }

    private fun goal(r: SceneResult) = r.outcome == SceneOutcome.GOAL
    private fun won(r: SceneResult) = r.outcome == SceneOutcome.WON_BALL || r.outcome == SceneOutcome.CLEARED

    @Test fun `jugar mejor da mejores resultados y la persona media no sale perdiendo contra el modo automatico`() {
        // Se juntan los dos niveles de jugador: con 120 jugadas por celda, una tasa de 7 % tiene ±2 puntos de ruido, así que
        // comparar celda por celda a veces falla por azar aunque el juego esté bien.
        val n = 150
        val problems = ArrayList<String>()
        class Cell(var bad: Float = 0f, var mid: Float = 0f, var best: Float = 0f, var auto: Float = 0f)
        val cells = LinkedHashMap<SceneType, Cell>()
        fun measure(type: SceneType, level: Float, good: (SceneResult) -> Boolean) {
            val c = cells.getOrPut(type) { Cell() }
            val bad = rate(type, level, n, .1f, good)
            val mid = rate(type, level, n, .6f, good)
            val best = rate(type, level, n, 1f, good)
            val auto = rate(type, level, n, null, good)
            println("%-15s nivel %.0f   flojo=%3.0f%%  medio=%3.0f%%  crack=%3.0f%%   (sin gestos: %3.0f%%)".format(type.name, level, bad, mid, best, auto))
            c.bad += bad / 2f; c.mid += mid / 2f; c.best += best / 2f; c.auto += auto / 2f
        }
        for (level in listOf(50f, 70f)) {
            for (type in listOf(SceneType.BREAKAWAY, SceneType.EDGE_SHOT, SceneType.TAP_IN, SceneType.FREE_KICK, SceneType.ONE_TWO, SceneType.CORNER_HEADER)) {
                measure(type, level, ::goal)
            }
            // En el penal el gol lo decide sobre todo a qué lado se tira el arquero (hábitos del jugador): el timing se
            // mide en tiros al arco, que es donde la nota del gesto de verdad manda.
            measure(SceneType.PENALTY, level, { it.onTarget > 0 })
            for (type in listOf(SceneType.RECOVERY, SceneType.AERIAL_DEFENSE)) measure(type, level, ::won)
        }
        for ((type, c) in cells) {
            println("%-15s PROMEDIO   flojo=%3.0f%%  medio=%3.0f%%  crack=%3.0f%%   (sin gestos: %3.0f%%)".format(type.name, c.bad, c.mid, c.best, c.auto))
            // Cerca de 0 % o de 100 % no hay espacio para separar: ahí solo se pide que el crack no quede peor.
            val saturated = c.bad < 12f || c.bad > 92f
            if (c.best <= c.bad + (if (saturated) -2f else 3f)) problems += "$type: el crack (${c.best}) tiene que superar al flojo (${c.bad})"
            if (c.best < c.auto - 3f) problems += "$type: el crack (${c.best}) no puede quedar debajo del automático (${c.auto})"
            if (c.mid < c.auto - 10f) problems += "$type: la persona media (${c.mid}) no puede quedar muy abajo del automático (${c.auto})"
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun `las gambetas con habilidad salen cuando el trazo sale`() {
        // A nivel 50 solo está la pisada; a 58 se suma el caño; a 70 el elástico. Se mide cuántas veces te la quitan.
        fun lost(level: Float, skill: Float?): Float {
            var l = 0
            val n = 200
            for (i in 0 until n) {
                val sp = spec(SceneType.DRIBBLE_DUEL, level, i)
                val r = if (skill == null) auto(sp) else playAs(sp, skill, 900L + i).first
                if (r.outcome == SceneOutcome.TACKLED) l++
            }
            return l * 100f / n
        }
        for (level in listOf(50f, 58f, 70f)) {
            val bad = lost(level, .05f)
            val mid = lost(level, .6f)
            val careful = lost(level, .8f)
            val best = lost(level, 1f)
            val auto = lost(level, null)
            println("DRIBBLE_DUEL nivel %.0f te la quitan:  descuidado=%3.0f%%  regular=%3.0f%%  atento=%3.0f%%  crack=%3.0f%%   (sin gestos: %3.0f%%)".format(level, bad, mid, careful, best, auto))
            // A nivel alto casi nadie pierde la pelota, así que 8 puntos de diferencia es pedir demasiado: alcanza con perder bastante menos.
            assertTrue("nivel $level: el crack ($best) pierde menos que el descuidado ($bad)", best + 8f < bad || best < bad * .6f)
            // Quien sigue la guía con atención no puede salir peor parado que sin gestos; quien la sigue mal sí puede.
            assertTrue("nivel $level: la persona atenta ($careful) no pierde más que sin gestos ($auto)", careful <= auto + 3f)
            assertTrue("nivel $level: ni la regular ($mid) se desploma", mid <= auto + 12f)
        }
        val sp = spec(SceneType.DRIBBLE_DUEL, 75f, 3)
        assertTrue(Skill.ELASTICO in sp.stats.skills && Skill.CANO in sp.stats.skills && Skill.PISADA in sp.stats.skills)
    }

    @Test fun `saltar a mitad de un gesto deja la jugada en manos de las estadisticas`() {
        for (type in SceneType.entries) for (i in 0 until 8) {
            val sim = SceneSim(spec(type, 60f, i))
            sim.interactive = true
            var frames = 0
            // Se juega hasta que aparezca un gesto de los que congelan y ahí se toca "Saltar".
            while (sim.phase != SceneSim.Phase.DONE && sim.ask == null && frames++ < 6000) sim.update(1f / 60f)
            sim.runToEnd()
            assertEquals(SceneSim.Phase.DONE, sim.phase)
            assertNotNull(sim.result)
            assertNull2(sim.ask)
        }
    }

    private fun assertNull2(x: Any?) = assertTrue("quedó un gesto pendiente", x == null)

    @Test fun `el resultado anota como salio cada gesto`() {
        val sp = spec(SceneType.EDGE_SHOT, 70f, 4)
        val (r, bot) = playAs(sp, 1f, 1L)
        assertTrue(bot.asked >= 1)
        assertTrue("sin anotaciones", r.touches.isNotEmpty())
        assertTrue(r.touches.all { it.quality in 0f..1f && it.verdict.isNotBlank() })
        assertEquals(emptyList<Any>(), auto(sp).touches)
    }

    @Test fun `un partido entero se puede jugar con gestos de punta a punta`() {
        var c = newCareer(Position.DELANTERO, 42L)
        c = c.copy(day = 6)
        val script = CareerEngine.scriptToday(c)
        val engine = MatchEngine(c, script)
        var guard = 0
        var scenes = 0
        while (!engine.ended && guard++ < 400) {
            val t = engine.tick()
            t.occasion?.let { spec ->
                scenes++
                engine.applyScene(playAs(spec, .7f, scenes.toLong()).first)
            }
            if (t.halftime) engine.halftimeTalk()
        }
        assertTrue(engine.ended)
        assertNotNull(engine.finishReport())
    }

    @Test fun `todo texto de los gestos esta traducido al ingles`() {
        val keys = listOf("src/main/assets/i18n/en.tsv", "app/src/main/assets/i18n/en.tsv").map(::File).first { it.exists() }
            .readLines().mapNotNull { l -> l.indexOf('\t').takeIf { it > 0 }?.let { l.substring(0, it) } }.toSet()
        val seen = HashSet<String>()
        // Con las habilidades de gambeta (nivel 75) y sin ellas (nivel 40), jugando bien y mal, en todos los tipos de jugada.
        for (type in SceneType.entries) for (level in listOf(40f, 75f)) for (i in 0 until 14) {
            val sp = spec(type, level, i)
            for (skill in listOf(.1f, .9f)) {
                val (r, bot) = playAs(sp, skill, i.toLong())
                seen += bot.texts
                for (t in r.touches) { seen += t.what; seen += t.verdict }
            }
        }
        // Los veredictos que no salen siempre.
        seen += Grade.entries.map { it.label }
        seen += listOf("¡TARDE!", "¡PRONTO!", "¡CORTO!", "¡LARGO!", "SIN FUERZA", "A MEDIAS", "¡TE LEYÓ!", "¡A TOPE!", "¡BUEN PIQUE!", "¡MÁS RÁPIDO!", "SIN PIQUE")
        seen.removeAll { it.isBlank() }
        val missing = seen.filter { it !in keys }
        assertTrue("sin traducción al inglés: $missing", missing.isEmpty())
    }

    @Test fun `la dificultad de los gestos sube con la tension y baja con el temple`() {
        val sp = spec(SceneType.EDGE_SHOT, 60f, 0)
        val calm = Touches.difficulty(sp.stats, 0f, false)
        val hot = Touches.difficulty(sp.stats, 1f, true)
        assertTrue(hot > calm)
        assertTrue(Touches.difficulty(sp.stats, .5f, false) in 0f..1f)
    }
}
