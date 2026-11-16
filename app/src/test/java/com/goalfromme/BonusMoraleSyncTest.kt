package com.goalfromme

import com.goalfromme.audio.AvSync
import com.goalfromme.engine.Activity
import com.goalfromme.engine.Bonus
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtMatchEngine
import com.goalfromme.engine.DtPlan
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.TalkKind
import com.goalfromme.engine.TeamMorale
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.engine.Grade
import com.goalfromme.scene.SceneSim
import com.goalfromme.ui.Fx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Los premios sorpresa, la moral del equipo del DT y el sonido que se adelanta a la imagen. */
class BonusMoraleSyncTest {
    private fun player(seed: Long = 31L) =
        WorldGen.newCareer(NewPlayerInput("Ana", "Pérez", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance()), seed)

    private fun manager(seed: Long = 32L) = DtEngine.start(
        WorldGen.newCareer(
            NewPlayerInput("Marcelo", "Gallardo", "Argentina", Position.MEDIOCAMPISTA, Foot.DERECHO, 0, Appearance(outfit = 1), mode = CareerMode.DT),
            seed,
        ),
    )

    // ------------------------------------------------------------ premios sorpresa

    @Test fun `muchos premios chicos y pocos grandes - y a veces nada`() {
        val c = player()
        val drops = (0 until 4000).map { Bonus.roll(c.copy(day = it), 7L, 10.0, "x") }
        val big = drops.count { it?.jackpot == true } / 4000f
        val small = drops.count { it != null && !it.jackpot } / 4000f
        val none = drops.count { it == null } / 4000f
        assertTrue("grandes: $big", big in .03f..0.07f)
        assertTrue("chicos: $small", small in .52f..0.68f)
        assertTrue("nada: $none", none > .25f)
        // El grande es mucho más grande que el chico promedio.
        val avgSmall = drops.filter { it != null && !it.jackpot }.map { it!!.amount }.average()
        val avgBig = drops.filter { it?.jackpot == true }.map { it!!.amount }.average()
        assertTrue("grande $avgBig vs chico $avgSmall", avgBig > avgSmall * 6)
    }

    @Test fun `un gol o una asistencia siempre pagan y la pantalla ve lo mismo que cobra el motor`() {
        val c = player()
        for (k in 0 until 50) {
            val a = Bonus.contribution(c.copy(day = k), 0, true)
            assertTrue(a.amount > 0)
            assertEquals(a, Bonus.contribution(c.copy(day = k), 0, true))
        }
        // Un partido jugado de punta a punta: el motor paga exactamente los premios que la pantalla muestra.
        var found = false
        for (seed in 40L until 70L) {
            var cc = player(seed).copy(day = 6)
            if (!CareerEngine.canPlayToday(cc)) continue
            val e = MatchEngine(cc, CareerEngine.scriptToday(cc))
            val shown = ArrayList<Long>()
            var guard = 0
            while (!e.ended && guard++ < 400) {
                val t = e.tick()
                if (t.halftime) e.halftimeTalk()
                t.occasion?.let {
                    val r = SceneSim(it).also { s -> s.runToEnd() }.result!!
                    val mine = r.outcome == com.goalfromme.scene.SceneOutcome.GOAL || r.outcome == com.goalfromme.scene.SceneOutcome.ASSIST
                    if (mine) shown += Bonus.contribution(cc, e.contributions.size, r.outcome == com.goalfromme.scene.SceneOutcome.GOAL).amount
                    e.applyScene(r)
                }
            }
            val rep = e.finishReport()
            val drops = Bonus.playerMatch(cc, rep)
            assertEquals(shown, drops.take(shown.size).map { it.amount })
            val before = cc.money
            cc = CareerEngine.applyMatch(cc, rep)
            assertTrue("el premio no llegó a la cuenta", cc.money - before >= Bonus.total(drops))
            if (shown.isNotEmpty()) { found = true; break }
        }
        assertTrue("ningún partido con gol o asistencia", found)
    }

    @Test fun `entrenar con minijuego a veces deja premio y el DT tambien cobra los suyos`() {
        var hits = 0
        for (d in 1..60) {
            val c = player().copy(day = d * 2)
            val r = CareerEngine.doActivity(c, Activity.entries.first { it != Activity.REST }, Intensity.NORMAL, Grade.B)
            if (r.drop != null) hits++
            // Sin minijuego (descanso) no hay premio.
            assertEquals(null, CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).drop)
        }
        assertTrue("premios en el entrenamiento: $hits de 60", hits in 15..48)
        var dtHits = 0
        for (d in 1..60) if (DtEngine.doPlan(manager().copy(day = d), DtPlan.TACTICA).drop != null) dtHits++
        assertTrue("premios en el DT: $dtHits de 60", dtHits in 12..45)
    }

    // ------------------------------------------------------------ moral del equipo

    @Test fun `la moral del equipo pesa en cancha y se mueve con los resultados`() {
        val c = manager()
        val dt = c.dt!!
        val high = dt.copy(squad = dt.squad.map { it.copy(morale = 95f) })
        val low = dt.copy(squad = dt.squad.map { it.copy(morale = 5f) })
        assertTrue(TeamMorale.of(high) > 90f && TeamMorale.of(low) < 10f)
        val sHigh = DtEngine.strengthToday(c.copy(dt = high))
        val sLow = DtEngine.strengthToday(c.copy(dt = low))
        assertTrue("alta ${sHigh.att} vs baja ${sLow.att}", sHigh.att > sLow.att * 1.06f)
        // Una goleada sube la moral de todos; tres derrotas seguidas la bajan.
        val m0 = TeamMorale.of(dt)
        val thrash = TeamMorale.afterMatch(dt, 4, 0, m0)
        assertTrue(TeamMorale.of(thrash) > m0)
        assertEquals("G", thrash.form)
        var losing = dt
        repeat(3) { losing = TeamMorale.afterMatch(losing, 0, 1, TeamMorale.of(losing)) }
        assertEquals("PPP", losing.form)
        assertTrue(TeamMorale.of(losing) < m0)
        assertEquals(-1, TeamMorale.trend(losing.copy(moraleLast = TeamMorale.of(losing) + 5f)))
        // Por las nubes el grupo se une; por el piso se parte.
        assertTrue(TeamMorale.overnight(high).cohesion > high.cohesion)
        assertTrue(TeamMorale.overnight(low).cohesion < low.cohesion)
        // Una partida vieja (sin los campos nuevos) carga igual.
        val old = com.goalfromme.data.SaveCodec.encode(c).replace(Regex(""","moraleLast":[-0-9.]+"""), "")
        assertEquals(-1f, com.goalfromme.data.SaveCodec.decode(old).dt!!.moraleLast, 0f)
    }

    @Test fun `despues de un partido del DT queda registrada la moral de antes y la racha`() {
        var c = manager().copy(day = 6)
        val e = DtMatchEngine(DtEngine.ensureEleven(c), DtEngine.scriptToday(c))
        while (!e.ended) { val t = e.tick(); if (t.halftime) e.halftimeTalk(TalkKind.MOTIVAR); t.decision?.let { e.decide(0) } }
        val before = TeamMorale.of(c)
        val rep = e.finishReport()
        val money = c.money
        c = DtEngine.applyMatch(c, rep)
        assertEquals(before, c.dt!!.moraleLast, .01f)
        assertEquals(1, c.dt!!.form.length)
        assertTrue(c.money - money >= Bonus.total(Bonus.dtMatch(e.career, rep.myGoals, rep.oppGoals)))
    }

    // ------------------------------------------------------------ el sonido primero

    @Test fun `los efectos visuales esperan al sonido`() {
        val heard = ArrayList<String>()
        val fx = Fx(null, false, 1L).also { it.sound = { s, _, _ -> heard += s.name } }
        fx.hit(true, .5f, .5f, "¡Bien!")
        // El sonido ya salió; la imagen todavía no.
        assertTrue(heard.isNotEmpty())
        assertTrue(fx.sparks.isEmpty() && fx.pops.isEmpty())
        var t = 0f
        while (t < AvSync.LEAD_S + .02f) { fx.tick(1f / 120f); t += 1f / 120f }
        assertTrue(fx.sparks.isNotEmpty() && fx.pops.isNotEmpty())
        // El adelanto es chico: dentro de la ventana en que sonido e imagen se sienten como uno solo.
        assertTrue(AvSync.LEAD_S in .02f..0.08f)
    }

    @Test fun `en la jugada el golpe suena antes de que la pelota salga y el destello llega despues del gol`() {
        var goals = 0
        val outs = ArrayList<String>()
        for (i in 0 until 200) {
            var c = player(5000L + i).copy(day = 6)
            c = c.copy(player = c.player.copy(attrs = com.goalfromme.model.Attr.entries.associateWith { 90f }))
            val script = CareerEngine.scriptToday(c)
            val engine = MatchEngine(c, script)
            val spec = com.goalfromme.ai.AiDirector.buildScene(
                com.goalfromme.ai.SceneContext(c, script, c.club, engine.opp, 40, 0, 0, 40, emptyList(), mutableSetOf(), com.goalfromme.scene.SceneType.EDGE_SHOT, i),
            )
            val sim = SceneSim(spec)
            var resultAt = -1f
            var flashAt = -1f
            var clock = 0f
            while (sim.phase != SceneSim.Phase.DONE && clock < 40f) {
                sim.update(1f / 120f)
                clock += 1f / 120f
                if (resultAt < 0f && sim.result != null) resultAt = clock
                if (flashAt < 0f && sim.flash > .5f) flashAt = clock
            }
            if (sim.result?.outcome == com.goalfromme.scene.SceneOutcome.GOAL && flashAt > 0f) {
                goals++
                // El grito de gol suena cuando se decide la jugada; el destello llega unos milisegundos después.
                assertTrue("destello $flashAt vs resultado $resultAt", flashAt - resultAt >= AvSync.LEAD_S - 1f / 120f)
                assertFalse(flashAt - resultAt > .2f)
            }
            outs += "${sim.result?.outcome}/${flashAt >= 0f}"
            if (goals >= 3) break
        }
        assertTrue("no hubo goles para medir: ${outs.groupingBy { it }.eachCount()}", goals > 0)
    }
}
