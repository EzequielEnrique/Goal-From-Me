package com.goalfromme

import com.goalfromme.engine.Activity
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtMatchEngine
import com.goalfromme.engine.DtPlan
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Personality
import com.goalfromme.engine.Press
import com.goalfromme.engine.SeasonReviews
import com.goalfromme.engine.TalkKind
import com.goalfromme.engine.Tone
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.CupRun
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.model.SeasonStats
import com.goalfromme.scene.SceneSim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** El resumen de fin de temporada en las dos historias y la rueda de prensa del DT. */
class SeasonReviewTest {
    private fun player(league: String? = null, club: String? = null, seed: Long = 21L) = WorldGen.newCareer(
        NewPlayerInput("Ana", "Pérez", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance(), realLeague = league, realClub = club),
        seed,
    )

    private fun manager(league: String? = null, club: String? = null, seed: Long = 22L) = DtEngine.start(
        WorldGen.newCareer(
            NewPlayerInput("Marcelo", "Gallardo", "Argentina", Position.MEDIOCAMPISTA, Foot.DERECHO, 0, Appearance(outfit = 1), realLeague = league, realClub = club, mode = CareerMode.DT),
            seed,
        ),
    )

    private fun playerMatch(c: Career): Career {
        if (!CareerEngine.canPlayToday(c)) return CareerEngine.skipMatch(c).first
        val e = MatchEngine(c, CareerEngine.scriptToday(c))
        var guard = 0
        while (!e.ended && guard++ < 400) {
            val t = e.tick()
            if (t.halftime) e.halftimeTalk()
            t.occasion?.let { e.applyScene(SceneSim(it).also { s -> s.runToEnd() }.result!!) }
        }
        return CareerEngine.applyMatch(c, e.finishReport())
    }

    private fun dtMatch(c: Career): Career {
        val e = DtMatchEngine(DtEngine.ensureEleven(c), DtEngine.scriptToday(c))
        var guard = 0
        while (!e.ended && guard++ < 600) {
            val t = e.tick()
            if (t.halftime) e.halftimeTalk(TalkKind.MOTIVAR)
            t.decision?.let { e.decide(0) }
        }
        return DtEngine.applyMatch(c, e.finishReport())
    }

    /** Juega días hasta [untilDay] (o hasta que haya un resumen listo, si [stopAtReady]). */
    private fun play(c0: Career, untilDay: Int, stopAtReady: Boolean = false): Career {
        var c = c0
        val rng = Random(3)
        var guard = 0
        while (c.day < untilDay && !c.retired && guard++ < 1000) {
            if (stopAtReady && c.seasonReview?.ready == true) return c
            if (c.pendingOffers.isNotEmpty()) {
                c = if (c.isManager) (if (c.dt!!.sacked) DtEngine.acceptOffer(c, c.pendingOffers.first()) else DtEngine.declineOffers(c))
                else CareerEngine.declineOffers(c)
            }
            if (c.pendingEvent != null) c = (if (c.isManager) DtEngine.resolveEvent(c, rng.nextBoolean()) else CareerEngine.resolveEvent(c, rng.nextBoolean())).first
            c = if (c.isManager) {
                if (c.hasMatchToday) dtMatch(c) else DtEngine.doPlan(c, DtPlan.entries[rng.nextInt(DtPlan.entries.size)]).career
            } else {
                if (c.hasMatchToday) playerMatch(c) else CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
            }
        }
        return c
    }

    private fun checkSeason(start: Career) {
        // Antes del final de la liga no hay resumen.
        var c = play(start, 125)
        assertNull(c.seasonReview)
        // Al cerrar la tabla se arma, pero todavía no se muestra.
        c = play(c, 128)
        val draft = c.seasonReview
        assertNotNull("no se armó el resumen al cerrar la liga", draft)
        assertFalse(draft!!.ready)
        assertEquals(1, draft.season)
        assertTrue(draft.rows.isNotEmpty())
        assertTrue(draft.rows.last().finalPosition in 1..20)
        // Al empezar la temporada 2 queda listo, con lo que viene.
        c = play(c, 141)
        assertEquals(2, c.season)
        val r = c.seasonReview!!
        assertTrue(r.ready)
        assertEquals(1, r.season)
        assertTrue(r.retired || r.sacked || r.nextClub.isNotBlank())
        assertTrue(r.nextLeague.isNotBlank() || r.sacked || r.retired)
        // Lo de la temporada que viene coincide con la carrera.
        assertEquals(c.cups.map { it.name }.toSet(), r.nextCups.toSet())
        // Se guarda y se lee.
        val back = com.goalfromme.data.SaveCodec.decode(com.goalfromme.data.SaveCodec.encode(c))
        assertEquals(r, back.seasonReview)
        println("${c.mode}: ${r.rows.map { "${it.clubName} ${it.finalPosition}º" }} títulos=${r.titles} copas=${r.cups} sube/baja=${r.move} próxima=${r.nextClub} ${r.nextCups}")
    }

    @Test fun `resumen de temporada - jugador en el mundo inventado`() = checkSeason(player())

    @Test fun `resumen de temporada - jugador en un club real con copas`() = checkSeason(player("AR", "Boca Juniors"))

    @Test fun `resumen de temporada - DT en el mundo inventado`() = checkSeason(manager())

    @Test fun `resumen de temporada - DT en un club real con copas`() = checkSeason(manager("AR", "River Plate"))

    @Test fun `cambiar de club a mitad de temporada deja una fila por club`() {
        val c = player().let { it.copy(day = 126) }
        val left = SeasonStats(season = 1, clubName = c.clubs.first { it.id != c.clubId }.name, tier = 0, apps = 7, goals = 2, finalPosition = 4)
        val old = SeasonStats(season = 0, clubName = "Otro", tier = 0)
        val r = SeasonReviews.draft(c.copy(history = listOf(old, left), stats = c.stats.copy(finalPosition = 2))).seasonReview!!
        assertEquals(listOf(left.clubName, c.stats.clubName), r.rows.map { it.clubName })
    }

    @Test fun `ascenso, descenso, titulos y copas salen bien`() {
        val c = player().copy(day = 126)
        val cup = CupRun("copa", "Copa del País", false, weeks = listOf(3, 6, 9), stages = listOf("Octavos", "Cuartos", "Final"), opps = listOf(1, 2, 3), homes = listOf(true, true, true), stage = 1, alive = false, note = "Eliminado en cuartos")
        val won = with(c) {
            copy(
                cups = listOf(cup),
                diary = diary + com.goalfromme.model.DiaryEntry(120, "¡Campeones!", "x", com.goalfromme.model.DiaryKind.HITO) +
                    com.goalfromme.model.DiaryEntry(10, "¡Campeón del Apertura!", "x", com.goalfromme.model.DiaryKind.HITO),
            )
        }
        val drafted = SeasonReviews.draft(won)
        val r = drafted.seasonReview!!
        assertEquals(listOf("¡Campeón del Apertura!", "¡Campeones!").toSet(), r.titles.toSet())
        assertEquals(listOf("Copa del País" to "Eliminado en cuartos"), r.cups)
        // Perder la final es salir subcampeón.
        val final = SeasonReviews.draft(won.copy(cups = listOf(cup.copy(stage = 2, note = "Eliminado en final")))).seasonReview!!
        assertEquals(listOf("Copa del País" to "Subcampeón"), final.cups)
        // Un título de la temporada anterior no entra.
        val prev = drafted.copy(diary = drafted.diary + com.goalfromme.model.DiaryEntry(-5, "¡Campeón de algo!", "x", com.goalfromme.model.DiaryKind.HITO))
        assertFalse(SeasonReviews.draft(prev).seasonReview!!.titles.contains("¡Campeón de algo!"))
        // El club sube una división.
        val before = drafted.copy(day = 140)
        val promoted = before.copy(season = 2, clubs = before.clubs.map { if (it.id == before.clubId) it.copy(tier = it.tier + 1) else it })
        val up = SeasonReviews.complete(before, promoted).seasonReview!!
        assertTrue(up.ready)
        assertEquals(1, up.move)
        val relegated = before.copy(season = 2, clubs = before.clubs.map { if (it.id == before.clubId) it.copy(tier = it.tier - 1) else it })
        assertEquals(-1, SeasonReviews.complete(before, relegated).seasonReview!!.move)
        // Sin borrador (partida vieja a mitad del cierre) no se inventa nada.
        assertNull(SeasonReviews.complete(before.copy(seasonReview = null), promoted.copy(seasonReview = null)).seasonReview)
    }

    @Test fun `el DT tambien tiene rueda de prensa y personalidad`() {
        var c = manager().copy(day = 6)
        val e = DtMatchEngine(DtEngine.ensureEleven(c), DtEngine.scriptToday(c))
        while (!e.ended) { val t = e.tick(); if (t.halftime) e.halftimeTalk(TalkKind.CALMA); t.decision?.let { e.decide(0) } }
        val rep = e.finishReport()
        c = DtEngine.applyMatch(c, rep)
        val qs = Press.dtConference(c, rep)
        assertEquals(3, qs.size)
        assertTrue(qs.all { it.options.size >= 3 })
        // Entre todas las preguntas posibles aparecen los siete tonos.
        val tones = HashSet<Tone>()
        for (d in 0 until 60) {
            val cc = c.copy(day = c.day + d, reputation = 30f, dt = c.dt!!.copy(boardTrust = 30f))
            Press.dtConference(cc, rep).forEach { q -> q.options.forEach { tones += it.tone } }
        }
        assertEquals(Tone.entries.toSet(), tones)
        // Contestar mueve a la dirigencia y al vestuario (no la confianza del jugador) y arma la personalidad.
        val opt = qs.first().options.first()
        val res = Press.resolve(c, opt, Random(1))
        val after = Press.apply(c, res, qs.first().text, opt.tone)
        assertEquals(1, Personality.count(after, opt.tone))
        assertEquals(c.trust, after.trust, 0f)
        if (res.trust != 0f) assertTrue(after.dt!!.boardTrust != c.dt!!.boardTrust)
        // El humilde: la dirigencia confía un poco más cada mes.
        var h = c
        repeat(6) { h = Personality.record(h, Tone.HUMILDE) }
        assertTrue(Personality.monthly(h).dt!!.boardTrust > h.dt!!.boardTrust)
    }
}
