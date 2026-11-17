package com.goalfromme

import com.goalfromme.data.PromiedosFeed
import com.goalfromme.data.SquadCatalog
import com.goalfromme.data.SquadSync
import com.goalfromme.engine.Activity
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.world.RawPlayer
import com.goalfromme.world.RawSquad
import com.goalfromme.world.RealSquads
import com.goalfromme.world.RealWorld
import com.goalfromme.engine.Roster
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** Planteles reales: lectura de la fuente, foto guardada, descarga, y cómo cambian con el tiempo. */
class RealSquadsTest {
    private val today = LocalDate.of(2026, 11, 6)

    private fun snapshot(): Map<String, RawSquad> {
        val dir = File("src/main/assets/squads")
        assertTrue("falta assets/squads (corre tools/fetch_promiedos.py)", dir.isDirectory)
        return dir.listFiles { f -> f.extension == "json" }!!.flatMap { SquadCatalog.parseSnapshot(it.readText()) }.associateBy { it.key }
    }

    private fun career(key: String, club: String, tier: Int = 3, seed: Long = 11L): Career = WorldGen.newCareer(
        NewPlayerInput("Test", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance(), key, club, tier), seed,
    )

    private fun withSquads(c: Career) = c.copy(clubs = RealSquads.assign(c.clubs, snapshot(), today))

    // ------------------------------------------------------------ la página de Promiedos

    @Test
    fun teamPageGivesPlayersWithoutStaff() {
        val html = javaClass.getResource("/promiedos_team.html")!!.readText()
        val players = PromiedosFeed.parseTeamPage(html)!!
        assertTrue(players.size in 20..45)
        assertFalse("el cuerpo técnico no es plantel", players.any { it.name == "Pablo de Muner" })
        assertEquals(setOf(0, 1, 2, 3), players.map { it.line }.toSet())
        assertTrue(players.any { it.line == 0 })
        assertTrue(players.all { it.birth.isEmpty() || Regex("\\d{4}-\\d{2}-\\d{2}").matches(it.birth) })
        assertNull(PromiedosFeed.parseTeamPage("<html>nada</html>"))
    }

    @Test
    fun namesAreShortenedAndKeysIgnoreAccents() {
        assertEquals("Strumia", RealSquads.shortName("Juan Strumia", "J. Strumia"))
        assertEquals("Fernández", RealSquads.shortName("Rodrigo Fernández", "Fernandez"))
        assertEquals("Romero", RealSquads.shortName("Gaston Gil Romero", "Romero"))
        assertEquals(RealSquads.clubKey("Argentina", "Atlético Tucumán"), RealSquads.clubKey("argentina", "Atletico Tucuman"))
        assertEquals(RealSquads.clubKey("España", "Real Madrid"), RealSquads.clubKey("España", "Real Madrid CF"))
    }

    // ------------------------------------------------------------ la foto que trae la app

    @Test
    fun snapshotCoversTheArgentinePyramid() {
        val snap = snapshot()
        for (div in RealWorld.league("AR").divisions) {
            val missing = div.clubs.filter { snap[RealSquads.clubKey("Argentina", it.name)] == null }.map { it.name }
            // Algunos clubes chicos no tienen plantel publicado: esos quedan con plantel inventado.
            assertTrue("${div.name}: sin plantel ${missing}", missing.size <= div.clubs.size * .15)
        }
    }

    @Test
    fun mostLeaguesHaveRealSquadsAndTheyAreUsable() {
        val snap = snapshot()
        val covered = listOf("AR", "BR", "EN", "ES", "DE", "IT", "FR", "PT", "MX", "CO", "CL", "UY", "PY", "US")
        for (k in covered) {
            val l = RealWorld.league(k)
            val have = l.clubs.count { snap[RealSquads.clubKey(l.country, it.name)] != null }
            assertTrue("$k: solo $have de ${l.clubs.size} clubes con plantel", have >= l.clubs.size * .8)
        }
    }

    @Test
    fun worldGetsRealSquadsAndRosterUsesThem() {
        val c = withSquads(career("AR", "Boca Juniors"))
        val boca = c.club
        assertTrue(boca.squad.size >= 20)
        val roster = Roster.of(boca)
        assertEquals(17, roster.size)
        val names = boca.squad.map { it.name }.toSet()
        assertTrue(roster.all { it.name in names })
        assertEquals(1, roster.take(11).count { it.line == 0 })
        assertEquals(roster.size, roster.map { it.name }.toSet().size)
        // El mundo sin datos sigue inventando, como antes.
        assertEquals(17, Roster.of(career("AR", "Boca Juniors").club).size)
    }

    // ------------------------------------------------------------ la pirámide argentina

    @Test
    fun argentinaHasFourRealDivisions() {
        val c = career("AR", "Boca Juniors")
        assertEquals(listOf("Federal A", "Primera B Metropolitana", "Primera Nacional", "Liga Profesional"), c.leagues.map { it.name })
        assertEquals(listOf(36, 22, 36, 30), c.leagues.map { it.clubIds.size })
        for (lg in c.leagues) {
            assertEquals(0, lg.clubIds.size % 2)
            assertEquals(18, lg.rounds.size)
            for (round in lg.rounds) assertEquals(lg.clubIds.size, round.flatMap { listOf(it.home, it.away) }.toSet().size)
        }
        assertEquals(c.clubs.size, c.clubs.map { it.id }.toSet().size)
        assertTrue(c.clubs.filter { it.tier <= 3 }.all { it.country == "Argentina" })
    }

    @Test
    fun youCanStartInALowerDivision() {
        val c = career("AR", "Godoy Cruz", tier = 2)
        assertEquals("Godoy Cruz", c.club.name)
        assertEquals(2, c.club.tier)
        assertEquals(3, c.chapter)
        assertEquals("AR", c.realWorld)
        // Abajo no hay copas continentales, pero sí la Copa Argentina.
        assertEquals(listOf("COPA_AR"), c.cups.map { it.id })
        // Y la temporada se juega entera, también abajo.
        var s = c
        var guard = 0
        while (s.season < 2 && guard++ < 300) {
            if (s.pendingEvent != null) s = CareerEngine.resolveEvent(s, true).first
            if (s.pendingOffers.isNotEmpty()) s = CareerEngine.declineOffers(s)
            s = if (s.hasMatchToday) CareerEngine.skipMatch(s).first else CareerEngine.doActivity(s, Activity.REST, Intensity.NORMAL).career
        }
        assertEquals(2, s.season)
    }

    // ------------------------------------------------------------ la descarga

    private fun raw(key: String, url: String?, at: Long) = RawSquad(key, url, listOf(RawPlayer("Viejo Jugador", "Jugador", 1, "1990-01-01")), at)

    @Test
    fun syncReplacesWhatItDownloadsAndKeepsTheRest() = runBlocking {
        val now = 1_000_000_000L
        val known = mapOf(
            "a" to raw("a", "x/1", 0), "b" to raw("b", "x/2", 0), "c" to raw("c", "x/3", now), "d" to raw("d", null, 0),
        )
        val html = javaClass.getResource("/promiedos_team.html")!!.readText()
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        val r = SquadSync.refresh(known, listOf("a", "b", "c", "d", "zzz"), { path -> asked += path; if (path == "x/2") null else html }, now = now)
        // c es reciente y d no tiene dirección: sólo se piden a y b; b falla y queda como estaba.
        assertEquals(listOf("x/1", "x/2"), asked.sorted())
        assertEquals(1, r.updated)
        assertEquals(2, r.attempted)
        assertTrue(r.squads.getValue("a").players.size > 10)
        assertEquals(now, r.squads.getValue("a").atMillis)
        assertEquals("Viejo Jugador", r.squads.getValue("b").players.single().name)
    }

    @Test
    fun syncGivesUpAtTheDeadlineWithoutBlocking() = runBlocking {
        val known = (1..12).associate { "k$it" to raw("k$it", "x/$it", 0) }
        val t0 = System.currentTimeMillis()
        val r = SquadSync.refresh(known, known.keys.toList(), { delay(30_000); null }, parallel = 4, deadlineMs = 300)
        assertTrue("tardó ${System.currentTimeMillis() - t0} ms", System.currentTimeMillis() - t0 < 3000)
        assertEquals(0, r.updated)
        assertEquals(12, r.squads.size)
    }

    @Test
    fun cacheRoundTrips() {
        val a = RawSquad("argentina|boca", "boca/abc", listOf(RawPlayer("Juan Pérez", "Pérez", 3, "2000-02-03")), 123L)
        val back = SquadCatalog.parseCache(SquadCatalog.encodeCache(listOf(a))).single()
        assertEquals(a, back)
        assertNotNull(back.url)
    }

    // ------------------------------------------------------------ el paso del tiempo

    @Test
    fun squadsChangeEverySeasonButStayPlayable() {
        var c = withSquads(career("AR", "Boca Juniors"))
        val before = c.clubs.associate { it.id to it.squad.map { m -> m.name }.toSet() }
        val oldest = c.clubs.flatMap { it.squad }.maxOf { it.age }
        fun dupes(cl: Career) = cl.clubs.flatMap { x -> x.squad.map { RealSquads.fold(it.name) } }.let { it.size - it.toSet().size }
        val dupesBefore = dupes(c)   // homónimos que ya vienen en los datos reales
        var guard = 0
        while (c.season < 4 && guard++ < 700) {
            if (c.pendingEvent != null) c = CareerEngine.resolveEvent(c, true).first
            if (c.pendingOffers.isNotEmpty()) c = CareerEngine.declineOffers(c)
            c = if (c.hasMatchToday) CareerEngine.skipMatch(c).first else CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
        }
        assertEquals(4, c.season)
        val real = c.clubs.filter { it.squad.isNotEmpty() }
        assertTrue(real.size >= 100)
        for (club in real) {
            val s = club.squad
            assertTrue("${club.name}: ${s.size} jugadores", s.size in 22..30)
            assertTrue("${club.name} sin arquero", s.count { it.line == 0 } >= 2)
            assertTrue(s.count { it.line == 1 } >= 7 && s.count { it.line == 2 } >= 7 && s.count { it.line == 3 } >= 5)
            assertEquals("${club.name} tiene nombres repetidos", s.size, s.map { RealSquads.fold(it.name) }.toSet().size)
            assertTrue(s.all { it.age in 15..45 && it.skill in 25f..94f })
            assertEquals(17, Roster.of(club).size)
        }
        // Un mismo jugador no está en dos clubes a la vez.
        assertTrue("jugadores en dos clubes: ${dupes(c)} (antes ${dupesBefore})", dupes(c) <= dupesBefore + 15)
        // Con los años hay caras nuevas y se fueron veteranos.
        val changed = real.count { it.squad.map { m -> m.name }.toSet() != before[it.id] }
        assertTrue("sólo cambiaron $changed clubes", changed > real.size * .9)
        assertTrue(c.clubs.flatMap { it.squad }.maxOf { it.age } <= oldest + 3)
        assertTrue(c.diary.any { it.title == "Mercado de pases" })
        // Hubo cesiones y vuelven.
        assertTrue(c.clubs.flatMap { it.squad }.any { it.loanOf >= 0 })
    }

    @Test
    fun savedCareerWithSquadsRoundTripsAndStaysSmall() {
        val c = withSquads(career("AR", "Boca Juniors"))
        val text = com.goalfromme.data.SaveCodec.encode(c)
        val back = com.goalfromme.data.SaveCodec.decode(text)
        assertEquals(c.club.squad.map { it.name }, back.club.squad.map { it.name })
        assertEquals(c.club.squad.first().skill, back.club.squad.first().skill, .06f)
        assertTrue("la partida pesa ${text.length / 1024} KB", text.length < 1_200_000)
    }
}
