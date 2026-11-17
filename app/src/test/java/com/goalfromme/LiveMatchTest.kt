package com.goalfromme

import com.goalfromme.data.SaveCodec
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtMatchEngine
import com.goalfromme.engine.Headlines
import com.goalfromme.engine.LiveMatches
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.TalkKind
import com.goalfromme.engine.Welcome
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.CareerMode
import com.goalfromme.model.CupRun
import com.goalfromme.model.Foot
import com.goalfromme.model.Mentality
import com.goalfromme.model.NewsLine
import com.goalfromme.model.Position
import com.goalfromme.scene.SceneResult
import com.goalfromme.scene.SceneSim
import com.goalfromme.scene.SceneSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Retomar un partido después de cerrar el juego, abandonarlo, la bienvenida y las tapas del diario. */
class LiveMatchTest {
    private fun player(pos: Position, seed: Long) =
        WorldGen.newCareer(NewPlayerInput("Test", "Ortega", "Argentina", pos, Foot.DERECHO, 9, Appearance()), seed).copy(day = 6)

    private fun manager(seed: Long) = WorldGen.newCareer(
        NewPlayerInput("Marcelo", "Gallardo", "Argentina", Position.MEDIOCAMPISTA, Foot.DERECHO, 0, Appearance(outfit = 1), mode = CareerMode.DT),
        seed,
    ).copy(day = 6)

    /** La jugada se resuelve sola (sin gestos), siempre igual para la misma jugada. */
    private fun resolve(spec: SceneSpec): SceneResult {
        val sim = SceneSim(spec)
        var frames = 0
        while (sim.phase != SceneSim.Phase.DONE && frames++ < 30_000) sim.update(1f / 60f)
        return sim.result!!
    }

    /** Avanza como la pantalla hasta [stopAt] ticks; si [leaveOpen], deja sin jugar la última ocasión ofrecida. */
    private fun drive(e: MatchEngine, stopAt: Int, leaveOpen: Boolean = false) {
        while (!e.ended && e.ticks < stopAt) {
            val t = e.tick()
            if (t.halftime) e.halftimeTalk()
            val spec = t.occasion ?: continue
            e.applyScene(resolve(spec))
        }
        // Como si se cerrara el juego justo cuando aparece la próxima jugada: queda ofrecida y sin jugar.
        while (leaveOpen && !e.ended) {
            val t = e.tick()
            if (t.halftime) e.halftimeTalk()
            if (t.occasion != null) return
        }
    }

    @Test fun `un partido retomado queda igual que el original y termina igual`() {
        var compared = 0
        var openScenes = 0
        for (pos in Position.entries) for (seed in listOf(21L, 22L, 23L)) {
            val c = player(pos, seed)
            for ((cut, open) in listOf(10 to false, 47 to false, 20 to true, 60 to true)) {
                val a = MatchEngine(c, CareerEngine.scriptToday(c))
                drive(a, cut, leaveOpen = open)
                // Se guarda y se lee como en el teléfono.
                val saved = SaveCodec.decodeLive(SaveCodec.encodeLive(LiveMatches.of(c, a)))
                assertTrue(LiveMatches.belongsTo(saved, c))
                val b = LiveMatches.rebuild(c, saved)
                assertEquals(a.clock, b.clock)
                assertEquals(a.myGoals, b.myGoals)
                assertEquals(a.oppGoals, b.oppGoals)
                assertEquals(a.rating, b.rating, 1e-6f)
                assertEquals(a.feed.toList(), b.feed.toList())
                assertEquals(a.pendingOccasion?.type, b.pendingOccasion?.type)
                assertEquals(a.halftimeNote, b.halftimeNote)
                // La jugada que quedó abierta se juega igual en los dos y el partido sigue idéntico hasta el final.
                a.pendingOccasion?.let { openScenes++; val r = resolve(it); a.applyScene(r); b.applyScene(r) }
                drive(a, 999)
                drive(b, 999)
                val ra = a.finishReport()
                val rb = b.finishReport()
                assertEquals(ra.myGoals, rb.myGoals)
                assertEquals(ra.oppGoals, rb.oppGoals)
                assertEquals(ra.rating, rb.rating, 1e-6f)
                assertEquals(ra.minutes, rb.minutes)
                compared++
            }
        }
        assertTrue(compared >= 48)
        assertTrue("ninguna jugada quedó abierta", openScenes > 0)
        println("LiveMatch: $compared partidos retomados, $openScenes con la jugada abierta")
    }

    @Test fun `el partido del DT retomado queda igual, con cambios, tactica, charla y decisiones`() {
        for (seed in listOf(3L, 4L, 5L, 6L)) {
            val c = manager(seed)
            val a = DtMatchEngine(DtEngine.ensureEleven(c), DtEngine.scriptToday(c))
            var talked = false
            var subbed = false
            // Primera parte del partido con todo lo que puede tocar el DT.
            while (!a.ended && a.ticks < 75) {
                val t = a.tick()
                if (t.halftime) { a.halftimeTalk(TalkKind.SACUDIR); talked = true }
                t.decision?.let { a.decide(it.options.lastIndex) }
                if (a.minute == 20 && a.tactics.mentality != Mentality.OFENSIVA) a.setTactics(a.tactics.copy(mentality = Mentality.OFENSIVA))
                if (a.minute >= 55 && !subbed) {
                    val outs = a.lineup.filter { it.line != 0 }.sortedBy { it.energy }.take(2).map { it.name }
                    val ins = a.bench.take(2).map { it.name }
                    a.substituteAll(outs.zip(ins))
                    subbed = true
                }
            }
            assertTrue(talked && subbed)
            val saved = SaveCodec.decodeLive(SaveCodec.encodeLive(LiveMatches.of(c, a)))
            val b = LiveMatches.rebuildDt(c, saved)
            assertEquals(a.clock, b.clock)
            assertEquals(a.myGoals, b.myGoals)
            assertEquals(a.oppGoals, b.oppGoals)
            assertEquals(a.subsLeft, b.subsLeft)
            assertEquals(a.tactics, b.tactics)
            assertEquals(a.lineup.map { it.name }, b.lineup.map { it.name })
            assertEquals(a.feed.toList(), b.feed.toList())
            assertEquals(a.decision?.id, b.decision?.id)
            for (e in listOf(a, b)) {
                var guard = 0
                while (!e.ended && guard++ < 400) {
                    val t = e.tick()
                    t.decision?.let { e.decide(0) }
                }
            }
            assertEquals(a.finishReport().rating, b.finishReport().rating, 1e-6f)
            assertEquals(a.myGoals to a.oppGoals, b.myGoals to b.oppGoals)
        }
    }

    @Test fun `el vestuario del entretiempo sigue en pantalla al retomar`() {
        val c = manager(9L)
        val a = DtMatchEngine(DtEngine.ensureEleven(c), DtEngine.scriptToday(c))
        while (!a.tick().halftime) a.decision?.let { a.decide(0) }
        assertTrue(a.awaitingTalk)
        val b = LiveMatches.rebuildDt(c, LiveMatches.of(c, a))
        assertTrue(b.awaitingTalk)
        b.halftimeTalk(TalkKind.CALMA)
        assertFalse(b.awaitingTalk)
    }

    @Test fun `abandonar el partido es perderlo 3-0 y no cuenta lo hecho`() {
        val c = player(Position.DELANTERO, 31L)
        val e = MatchEngine(c, CareerEngine.scriptToday(c))
        drive(e, 60)
        e.forfeit()
        assertTrue(e.ended)
        val r = e.finishReport()
        assertEquals(0, r.myGoals)
        assertTrue(r.oppGoals >= 3)
        assertEquals(0, r.line.goals)
        val after = CareerEngine.applyMatch(c, r)
        assertEquals(c.stats.goals, after.stats.goals)
        // Abandonar no paga premios sorpresa (ni el "Por el esfuerzo").
        assertTrue(r.forfeited)
        assertTrue(com.goalfromme.engine.Bonus.playerMatch(c, r).isEmpty())

        val m = manager(32L)
        val d = DtMatchEngine(DtEngine.ensureEleven(m), DtEngine.scriptToday(m))
        repeat(30) { d.tick(); d.decision?.let { d.decide(0) } }
        d.forfeit()
        val dr = d.finishReport()
        assertEquals(0, dr.myGoals)
        assertTrue(dr.oppGoals >= 3)
        assertTrue(dr.lineup.all { it.goals == 0 })
        assertTrue(dr.forfeited)
        assertTrue(com.goalfromme.engine.Bonus.dtMatch(m, dr.myGoals, dr.oppGoals, dr.forfeited).isEmpty())
    }

    @Test fun `un partido guardado de otro dia o de otra carrera no se ofrece`() {
        val c = player(Position.EXTREMO, 41L)
        val e = MatchEngine(c, CareerEngine.scriptToday(c))
        drive(e, 20)
        val m = LiveMatches.of(c, e)
        assertTrue(LiveMatches.belongsTo(m, c))
        assertFalse(LiveMatches.belongsTo(m, c.copy(day = 7)))
        assertFalse(LiveMatches.belongsTo(m, c.copy(seed = c.seed + 1)))
        assertFalse(LiveMatches.belongsTo(m, c.copy(retired = true)))
    }

    @Test fun `la bienvenida muestra lo que salio desde la ultima vez`() {
        val base = player(Position.DELANTERO, 51L)
        fun n(day: Int, t: String) = NewsLine(day, "Diario", t, "texto")
        var c = base.copy(news = listOf(n(1, "a"), n(2, "b"), n(3, "c")))
        // La primera vez todo es nuevo, de lo más nuevo a lo más viejo.
        assertEquals(listOf("c", "b", "a") to true, Welcome.headlines(c).let { (l, f) -> l.map { it.title } to f })
        c = Welcome.markSeen(c)
        // Nada nuevo: se muestran las últimas, marcadas como no nuevas.
        assertFalse(Welcome.headlines(c).second)
        c = c.copy(news = c.news + n(4, "d") + n(4, "e"))
        assertEquals(listOf("e", "d"), Welcome.headlines(c).first.map { it.title })
        assertTrue(Welcome.headlines(c).second)
        // Sin diario no hay nada que mostrar.
        assertTrue(Welcome.headlines(base.copy(news = emptyList())).first.isEmpty())
        // Una partida guardada vieja (sin el campo nuevo) carga igual.
        val old = SaveCodec.encode(c).replace(Regex(""","newsSeen":"[^"]*""""), "")
        assertEquals("", SaveCodec.decode(old).board.newsSeen)
    }

    @Test fun `tapas del diario - campeon, clasificar a una copa internacional y el clasico`() {
        val c = player(Position.DELANTERO, 61L)
        // Un título en el diario de la carrera.
        val champ = with(CareerEngine) { c.copy(diary = c.diary + com.goalfromme.model.DiaryEntry(c.day, "¡Campeones!", "Ganaron la liga.", com.goalfromme.model.DiaryKind.HITO)) }
        assertEquals(listOf(Headlines.TITLE), Headlines.between(c, champ).map { it.kind })
        // La temporada nueva arranca con una copa internacional.
        val cup = CupRun("lib", "Copa Libertadores", true, weeks = listOf(3), stages = listOf("Final"), opps = listOf(c.clubs.last().id), homes = listOf(true))
        val next = c.copy(season = c.season + 1, cups = listOf(cup))
        val got = Headlines.between(c, next)
        assertEquals(listOf(Headlines.QUALIFIED), got.map { it.kind })
        assertTrue(got[0].title.contains("Copa Libertadores"))
        // La misma copa en la misma temporada no se vuelve a anunciar.
        assertTrue(Headlines.between(next, next.copy(day = next.day + 1)).isEmpty())
        // Otra carrera: nada.
        assertTrue(Headlines.between(c, next.copy(seed = 99L)).isEmpty())
        // El clásico: la previa sale contra un rival de la misma zona, y la tapa solo si se gana.
        val derbyOpp = c.clubs.firstOrNull { com.goalfromme.ai.isDerby(c.club, it) }
        val script = CareerEngine.scriptToday(c)
        if (derbyOpp != null) {
            val s = script.copy(oppId = derbyOpp.id)
            assertNotNull(Headlines.derbyPreview(c, s))
            assertNotNull(Headlines.derbyResult(c, s, 2, 1))
            assertNull(Headlines.derbyResult(c, s, 1, 1))
        }
        val notDerby = c.clubs.firstOrNull { it.id != c.clubId && !com.goalfromme.ai.isDerby(c.club, it) }
        if (notDerby != null) assertNull(Headlines.derbyPreview(c, script.copy(oppId = notDerby.id)))
    }
}
