package com.goalfromme

import com.goalfromme.engine.Activity
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtMatchEngine
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.engine.WorldNews
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Foot
import com.goalfromme.model.Formation
import com.goalfromme.model.NewsLine
import com.goalfromme.model.Position
import com.goalfromme.model.SEASON_DAYS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** El diario del juego (las dos historias), los cambios de a varios y el cambio de formación sin desarmar el once. */
class WorldNewsTest {
    private fun player(seed: Long = 5L) = WorldGen.newCareer(
        NewPlayerInput("Test", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance()), seed,
    )

    private fun manager(seed: Long = 7L) = WorldGen.newCareer(
        NewPlayerInput("Marcelo", "Gallardo", "Argentina", Position.MEDIOCAMPISTA, Foot.DERECHO, 0, Appearance(outfit = 1), mode = CareerMode.DT),
        seed,
    )

    /** Juega días de jugador (sin minijuegos) hasta pasar [days] días. */
    private fun livePlayer(c0: Career, days: Int): Career {
        var c = c0
        var guard = 0
        while (c.day < c0.day + days && guard++ < days * 3) {
            if (c.pendingEvent != null) c = CareerEngine.resolveEvent(c, true).first
            if (c.pendingOffers.isNotEmpty()) c = CareerEngine.declineOffers(c)
            c = if (c.hasMatchToday) CareerEngine.skipMatch(c).first else CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
        }
        return c
    }

    @Test
    fun aPlayerSeasonFillsTheDiaryWithTransfersGossipAndResults() {
        val c = livePlayer(player(), SEASON_DAYS + 10)
        val kinds = c.news.map { it.kind }.toSet()
        assertTrue("mercado: $kinds", WorldNews.MERCADO in kinds)
        assertTrue("chismes o rumores: $kinds", WorldNews.CHISME in kinds || WorldNews.RUMOR in kinds)
        assertTrue("resumen de la liga: $kinds", WorldNews.LIGA in kinds)
        assertTrue(c.news.size <= WorldNews.MAX)
        assertTrue(c.news.all { it.title.isNotBlank() && it.text.isNotBlank() && it.outlet.isNotBlank() })
        // Las notas del mercado hablan de clubes que existen en la partida.
        assertTrue(c.news.filter { it.kind == WorldNews.MERCADO && it.clubId >= 0 }.all { n -> c.clubs.any { it.id == n.clubId } })
    }

    @Test
    fun theDiaryIsReproducible() {
        val a = livePlayer(player(seed = 9L), 40)
        val b = livePlayer(player(seed = 9L), 40)
        assertEquals(a.news, b.news)
    }

    @Test
    fun oldManagerNewsMoveToTheCommonDiary() {
        val c = manager()
        val old = NewsLine(1, "Radio Pampa", "Titular viejo", "Texto", "RESULTADO")
        val migrated = DtEngine.migrate(c.copy(news = emptyList(), dt = c.dt!!.copy(news = listOf(old))))
        assertTrue(migrated.news.contains(old))
        assertTrue(migrated.dt!!.news.isEmpty())
    }

    @Test
    fun changingTheFormationKeepsYourStarters() {
        val c = manager()
        val dt = c.dt!!
        val chosen = dt.starters.toSet()
        val next = DtEngine.setTactics(c, dt.tactics.copy(formation = Formation.F433))
        val xi = DtEngine.starters(next)
        assertEquals(11, xi.size)
        assertEquals(1, xi.count { it.line == 0 })
        // Casi todos siguen: solo cambia quien no entra en la nueva forma.
        assertTrue("se fueron ${11 - xi.count { it.name in chosen }}", xi.count { it.name in chosen } >= 9)
    }

    @Test
    fun severalSubstitutionsAtOnce() {
        var c = manager()
        var guard = 0
        while (!c.hasMatchToday && guard++ < 30) c = DtEngine.doPlan(c, com.goalfromme.engine.DtPlan.REGENERATIVO).career.let { if (it.pendingEvent != null) DtEngine.resolveEvent(it, true).first else it }
        val e = DtMatchEngine(c, CareerEngine.scriptToday(c))
        val outs = e.lineup.filter { it.line != 0 }.take(3)
        val ins = e.bench.filter { it.line != 0 }.take(3)
        val before = e.subsLeft
        val done = e.substituteAll(outs.zip(ins).map { (o, i) -> o.name to i.name })
        assertEquals(3, done)
        assertEquals(before - 3, e.subsLeft)
        assertEquals(11, e.lineup.size)
        assertTrue(ins.all { it.onPitch } && outs.none { it.onPitch })
        assertTrue(e.feed.first().text.startsWith("Triple cambio"))
    }
}
