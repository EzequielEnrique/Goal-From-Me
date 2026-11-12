package com.goalfromme

import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.scene.Interaction
import com.goalfromme.scene.SceneSim
import com.goalfromme.ui.match.BoardSim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * El partido completo como lo ve la pantalla: el motor avanza minuto a minuto, el tablero lo acompaña, cuando llega una ocasión
 * el tablero acomoda a todos, se juega la jugada con los gestos y el tablero sigue. Se vigila que nada se trabe ni se rompa.
 */
class MatchFlowTest {
    private fun career(pos: Position, seed: Long) =
        WorldGen.newCareer(NewPlayerInput("Test", "Ortega", "Argentina", pos, Foot.DERECHO, 9, Appearance()), seed).copy(day = 6)

    private fun finite(vararg v: Float) = v.all { it.isFinite() }

    private fun checkBoard(b: BoardSim, where: String) {
        for (p in b.players) {
            assertTrue("$where: jugador ${p.team}/${p.slot} en (${p.x}, ${p.y})", finite(p.x, p.y, p.vx, p.vy, p.heading, p.stride))
            assertTrue("$where: jugador fuera de la cancha (${p.x}, ${p.y})", p.x in -12f..BoardSim.L + 12f && p.y in -12f..BoardSim.W + 12f)
        }
        assertTrue("$where: pelota en (${b.bx}, ${b.by}, ${b.bz})", finite(b.bx, b.by, b.bz))
        assertTrue("$where: pelota fuera (${b.bx}, ${b.by})", b.bx in -15f..BoardSim.L + 15f && b.by in -15f..BoardSim.W + 15f)
        assertTrue("$where: pelota por el aire en ${b.bz}", b.bz in -1f..40f)
    }

    /** Resuelve los gestos como una persona atenta, cuadro a cuadro, como la pantalla. */
    private fun play(sim: SceneSim, seed: Long, dt: Float = 1f / 60f) {
        val rnd = java.util.Random(seed)
        val seen = HashMap<Interaction, Float>()
        var frames = 0
        while (sim.phase != SceneSim.Phase.DONE && frames++ < 30_000) {
            sim.update(dt)
            val a = sim.ask ?: sim.runAsk ?: continue
            val first = a !in seen
            if (first) seen[a] = 0f
            when (a) {
                is com.goalfromme.scene.TimingInteraction -> if (a.armed && (if (a.ring) a.cursor >= a.sweet else abs(a.cursor - a.sweet) < .02f)) a.down(.5f, .5f)
                is com.goalfromme.scene.HoldInteraction -> if (!a.holding) a.down(0f, 0f) else if (a.level >= a.target) a.up(0f, 0f)
                is com.goalfromme.scene.MashInteraction -> if (rnd.nextFloat() < 6f / 60f) a.down(.5f, .5f)
                is com.goalfromme.scene.AimInteraction -> a.down(.15f, .45f)
                is com.goalfromme.scene.TraceInteraction -> {
                    a.aspect = .6f
                    val r = com.goalfromme.scene.TraceInteraction.resample(a.guide, 40)
                    val k = seen[a]!!.toInt()
                    if (k < 40) {
                        if (k == 0) a.down(a.areaX(r[0]), a.areaY(r[1])) else a.move(a.areaX(r[2 * k]), a.areaY(r[2 * k + 1]))
                        seen[a] = k + 1f
                    } else if (a.drawing) a.up(.5f, .5f)
                }
                else -> Unit
            }
        }
        assertEquals("la jugada no terminó", SceneSim.Phase.DONE, sim.phase)
    }

    @Test fun `partidos enteros con tablero y gestos nunca se traban ni dejan nada fuera de la cancha`() {
        var scenes = 0
        var matches = 0
        for (pos in Position.entries) for (seed in listOf(11L, 12L, 13L)) {
            val c = career(pos, seed)
            val engine = MatchEngine(c, CareerEngine.scriptToday(c))
            val board = BoardSim(engine)
            val dt = 1f / 60f
            var guard = 0
            while (!engine.ended && guard++ < 400) {
                val t = engine.tick()
                // Lo que dura un minuto del partido a velocidad normal.
                repeat(63) { board.update(dt) }
                checkBoard(board, "$pos/$seed min ${engine.minute}")
                if (t.halftime) engine.halftimeTalk()
                t.occasion?.let { spec ->
                    scenes++
                    board.stage(spec)
                    // La pantalla espera hasta 7 s a que el tablero acomode la jugada: tiene que lograrlo antes.
                    var waited = 0f
                    while (!board.ready && waited < 7f) { board.update(dt); waited += dt }
                    assertTrue("$pos/$seed ${spec.type}: el tablero no terminó de acomodar la jugada en ${waited}s", board.ready)
                    checkBoard(board, "$pos/$seed ${spec.type} acomodado")
                    val sim = SceneSim(spec)
                    sim.interactive = true
                    play(sim, seed * 7 + scenes)
                    val result = sim.result!!
                    engine.applyScene(result)
                    board.afterScene(result.outcome, spec.type.defensive)
                    repeat(120) { board.update(dt) }
                    checkBoard(board, "$pos/$seed ${spec.type} después")
                }
            }
            assertTrue(engine.ended)
            board.fullTime()
            var steps = 0
            while (!board.frozen && steps++ < 60 * 40) board.update(dt)
            assertTrue("$pos/$seed: el tablero no se frenó al final", board.frozen)
            val rep = engine.finishReport()
            assertTrue("nota fuera de rango ${rep.rating}", rep.rating == 0f || rep.rating in 3f..10f)
            matches++
        }
        println("MatchFlow: $matches partidos, $scenes jugadas con gestos")
        assertTrue("pocas jugadas jugadas: $scenes", scenes >= 10)
    }

    @Test fun `la misma jugada da el mismo resultado siempre, aunque el narrador ya haya hablado antes`() {
        // Antes el narrador evitaba repetir frases con una memoria global y volvía a sortear con el generador de la jugada:
        // lo que pasaba (gol, atajada) dependía de lo narrado antes. Ahora solo cambia el texto, nunca el resultado.
        var scenes = 0
        for (seed in 21L..40L) {
            val c = career(Position.entries[(seed % 4).toInt()], seed)
            val engine = MatchEngine(c, CareerEngine.scriptToday(c))
            var guard = 0
            while (!engine.ended && guard++ < 400) {
                val spec = engine.tick().occasion ?: continue
                val results = (0 until 3).map { SceneSim(spec).also { s -> s.runToEnd() }.result!! }
                for (r in results) {
                    assertEquals("${spec.type}: resultado", results[0].outcome, r.outcome)
                    assertEquals("${spec.type}: nota", results[0].ratingDelta, r.ratingDelta, 0f)
                }
                scenes++
            }
        }
        assertTrue("solo $scenes jugadas", scenes >= 10)
    }

    @Test fun `saltar la presentacion deja la jugada lista y no cambia nada de lo que se juega`() {
        var checked = 0
        for (seed in 21L..30L) {
            val c = career(Position.entries[(seed % 4).toInt()], seed)
            val engine = MatchEngine(c, CareerEngine.scriptToday(c))
            var guard = 0
            while (!engine.ended && guard++ < 400) {
                val t = engine.tick()
                val spec = t.occasion ?: continue
                val a = SceneSim(spec)
                a.interactive = true
                a.skipIntro()
                assertEquals(SceneSim.Phase.PLAY, a.phase)
                // Con la presentación o sin ella, a los mismos gestos, la misma jugada.
                val b = SceneSim(spec)
                b.interactive = true
                var f = 0
                while (b.phase == SceneSim.Phase.INTRO && f++ < 4000) b.update(1f / 120f)
                assertEquals(SceneSim.Phase.PLAY, b.phase)
                play(a, 5L, 1f / 120f)
                play(b, 5L, 1f / 120f)
                assertEquals("${spec.type}: misma jugada con o sin presentación", a.result!!.outcome, b.result!!.outcome)
                checked++
            }
        }
        assertTrue("solo se compararon $checked jugadas", checked >= 6)
    }
}
