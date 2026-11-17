package com.goalfromme

import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtMatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.TalkKind
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.ClubStyle
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.model.Spot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La pizarra en pleno partido, los cambios que respetan la posición y las decisiones que dependen del partido. */
class DtLiveLineupTest {
    private fun manager(seed: Long = 7L): Career = WorldGen.newCareer(
        NewPlayerInput(
            "Marcelo", "Gallardo", "Argentina", Position.MEDIOCAMPISTA, Foot.DERECHO, 0, Appearance(outfit = 1),
            mode = CareerMode.DT,
        ),
        seed,
    ).copy(day = 6) // domingo: hay partido de liga

    private fun engine(c: Career = manager()) = DtMatchEngine(DtEngine.ensureEleven(c), DtEngine.scriptToday(c))

    /** Tick hasta [minute] contestando lo que pregunte el partido (siempre la primera opción). */
    private fun playTo(e: DtMatchEngine, minute: Int) {
        var guard = 0
        while (!e.ended && e.minute < minute && guard++ < 400) {
            val t = e.tick()
            if (t.halftime) e.halftimeTalk(TalkKind.MOTIVAR)
            t.decision?.let { e.decide(0) }
        }
    }

    /** Un 3-4-3 armado a mano con los diez de campo en cualquier orden. */
    private fun scratchLayout(names: List<String>): List<Pair<String, Spot>> = names.mapIndexed { i, n ->
        when {
            i < 3 -> n to Spot((i + 1f) / 4f, .7f)
            i < 7 -> n to Spot((i - 2f) / 5f, .45f)
            else -> n to Spot((i - 6f) / 4f, .2f)
        }
    }

    @Test
    fun theBoardWorksInTheMiddleOfAMatch() {
        val e = engine()
        playTo(e, 20)
        val gk = e.keeper
        assertNotNull(gk)
        val names = e.outfield.map { it.name }.reversed()
        val sorted = DtEngine.sortLayout(scratchLayout(names))
        e.setTactics(e.tactics.copy(spots = sorted.map { it.second }), sorted.map { it.first })
        assertTrue(e.tactics.custom)
        assertEquals("Propia 3-4-3", e.tactics.label)
        assertEquals(sorted.map { it.first }, e.outfield.map { it.name })
        assertEquals(gk!!.name, e.keeper?.name)
        assertEquals(11, e.lineup.size)
        // Se sigue jugando sin problemas hasta el final.
        playTo(e, 95)
        while (!e.ended) e.tick()
        assertTrue(e.finishReport().rating in 3f..10f)
    }

    @Test
    fun aLayoutWithOtherPlayersIsIgnored() {
        val e = engine()
        playTo(e, 10)
        val before = e.tactics
        val wrong = e.outfield.map { it.name }.drop(1) + e.bench.first().name
        e.setTactics(before.copy(spots = scratchLayout(wrong).map { it.second }), wrong)
        assertEquals(e.outfield.map { it.name }.toSet().size, 10)
        assertTrue("el banco no entra por la pizarra", wrong.last() !in e.outfield.map { it.name })
    }

    @Test
    fun theSubTakesThePlaceOfTheOneWhoLeaves() {
        val e = engine()
        playTo(e, 30)
        val order = e.outfield.map { it.name }
        val out = order[4]
        val inn = e.bench.first { it.line != 0 }.name
        assertTrue(e.substitute(out, inn))
        assertEquals(order.toMutableList().also { it[4] = inn }, e.outfield.map { it.name })
    }

    @Test
    fun aResumedMatchKeepsTheBoardAndTheSubs() {
        val c = manager(11L)
        val a = engine(c)
        playTo(a, 25)
        val sorted = DtEngine.sortLayout(scratchLayout(a.outfield.map { it.name }))
        a.setTactics(a.tactics.copy(spots = sorted.map { it.second }), sorted.map { it.first })
        playTo(a, 55)
        a.substituteAll(listOf(a.outfield[2].name to a.bench.first { it.line != 0 }.name))
        playTo(a, 70)
        val b = engine(c)
        b.replay(a.ticks, a.journal())
        assertEquals(a.myGoals, b.myGoals)
        assertEquals(a.oppGoals, b.oppGoals)
        assertEquals(a.tactics, b.tactics)
        assertEquals(a.outfield.map { it.name }, b.outfield.map { it.name })
        assertEquals(a.subsLeft, b.subsLeft)
    }

    // ------------------------------------------------------------ decisiones

    private fun sit(
        energy: Float = 70f, morale: Float = 55f, cohesion: Float = 55f, home: Float = 0f, away: Float = 0f,
        ref: Float = 1f, style: ClubStyle = ClubStyle.POSESION, gap: Float = 0f, diff: Int = 0, momentum: Float = 0f,
    ) = DtMatchEngine.Situation(energy, morale, cohesion, home, away, ref, false, style, gap, momentum, 30, diff, 1f)

    @Test
    fun pressingHighOnlyPaysWithFreshLegs() {
        val fresh = DtMatchEngine.effectOf("bandas", 1, sit(energy = 85f))
        val tired = DtMatchEngine.effectOf("bandas", 1, sit(energy = 35f))
        assertTrue(fresh.att > tired.att)
        assertTrue(fresh.def > tired.def)
    }

    @Test
    fun goingForItIsBetterWithAFullHomeCrowd() {
        val home = DtMatchEngine.effectOf("remontar", 0, sit(home = .9f))
        val away = DtMatchEngine.effectOf("remontar", 0, sit(away = .9f))
        assertTrue(home.att > away.att)
        assertTrue(home.momentum > away.momentum)
        // Contra un equipo de contragolpe, irse arriba deja más espacio atrás.
        assertTrue(DtMatchEngine.effectOf("remontar", 0, sit(style = ClubStyle.CONTRA)).def < DtMatchEngine.effectOf("remontar", 0, sit()).def)
    }

    @Test
    fun aStrictRefereeMakesTimeWastingRiskier() {
        val strict = DtMatchEngine.effectOf("cerrar", 2, sit(ref = 1.3f))
        val soft = DtMatchEngine.effectOf("cerrar", 2, sit(ref = .8f))
        assertTrue(strict.card > soft.card)
    }

    @Test
    fun manMarkingDependsOnWhoIsBetter() {
        assertTrue(DtMatchEngine.effectOf("crack", 0, sit(gap = 5f)).def > DtMatchEngine.effectOf("crack", 0, sit(gap = -9f)).def)
    }

    @Test
    fun halftimeTalksDependOnScoreAndMorale() {
        val happy = DtMatchEngine.talkOf(TalkKind.MOTIVAR, sit(morale = 85f), .5f).first
        val down = DtMatchEngine.talkOf(TalkKind.MOTIVAR, sit(morale = 25f), .5f).first
        assertTrue(happy.att > down.att * 1.5f)
        // Sacudir cuando vas ganando confunde; cuando vas perdiendo y el grupo está bien, rinde.
        assertTrue(DtMatchEngine.talkOf(TalkKind.SACUDIR, sit(diff = 1), .9f).first.att < 0f)
        assertTrue(DtMatchEngine.talkOf(TalkKind.SACUDIR, sit(diff = -1), .9f).first.att > 0f)
        // Con el ánimo bajo y el grupo partido, el mismo grito se vuelve en contra más seguido.
        assertTrue(DtMatchEngine.talkOf(TalkKind.SACUDIR, sit(diff = -1, morale = 30f, cohesion = 30f), .45f).first.att < 0f)
        assertTrue(DtMatchEngine.talkOf(TalkKind.SACUDIR, sit(diff = -1, morale = 70f, cohesion = 70f), .45f).first.att > 0f)
    }

    @Test
    fun decisionsReallyChangeTheTeamStrength() {
        // Misma situación, distintas órdenes: la fuerza del equipo en cancha cambia.
        var found = false
        for (seed in 1L..40L) {
            val c = manager(seed)
            val probe = engine(c)
            var guard = 0
            var d: com.goalfromme.engine.DtDecision? = null
            while (!probe.ended && guard++ < 400) {
                val t = probe.tick()
                if (t.halftime) probe.halftimeTalk(TalkKind.CALMA)
                if (t.decision != null) { d = t.decision; break }
            }
            if (d == null || d.id !in setOf("remontar", "cerrar", "empate", "bandas")) continue
            val strengths = d.options.indices.map { i ->
                val e = engine(c)
                e.replay(probe.ticks, probe.journal())
                e.decide(i)
                e.strength()
            }
            assertTrue("${d.id}: ${strengths}", strengths.distinct().size > 1)
            found = true
            break
        }
        assertTrue("apareció alguna decisión de partido", found)
    }

    @Test
    fun injuredPlayersDoNotTrain() {
        var c = manager()
        val hurt = c.dt!!.squad.first { it.line != 0 }.name
        c = c.copy(dt = c.dt!!.copy(squad = c.dt!!.squad.map { if (it.name == hurt) it.copy(injuryDays = 20, energy = 60f) else it }))
        val before = c.dt!!.squad.first { it.name == hurt }
        for (plan in com.goalfromme.engine.DtPlan.entries) {
            // El día de entrenamiento, sin la noche: el lesionado queda igual (ni mejora ni se cansa).
            val after = DtEngine.doPlan(c, plan).career.dt!!.squad.first { it.name == hurt }
            assertEquals(plan.name, before.skill, after.skill, 0f)
            assertTrue(plan.name, after.injuryDays > 0)
            assertTrue("${plan.name}: no gasta energía entrenando", after.energy >= before.energy)
        }
        // La energía del plantel es la de los sanos.
        val healthy = c.dt!!.squad.filter { it.injuryDays == 0 }.map { it.energy }.average().toFloat()
        assertEquals(healthy, DtEngine.squadEnergy(c), .01f)
    }
}
