package com.goalfromme

import com.goalfromme.data.SquadCatalog
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtMatchEngine
import com.goalfromme.engine.DtPlan
import com.goalfromme.engine.LeagueRulesBook
import com.goalfromme.engine.Negotiation
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Proposal
import com.goalfromme.engine.RolePromise
import com.goalfromme.engine.TalkKind
import com.goalfromme.engine.TeamMorale
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Foot
import com.goalfromme.model.Formation
import com.goalfromme.model.Mentality
import com.goalfromme.model.Philosophy
import com.goalfromme.model.Position
import com.goalfromme.model.Pressing
import com.goalfromme.model.ROUNDS_PER_SEASON
import com.goalfromme.model.Spot
import com.goalfromme.model.TransferOffer
import com.goalfromme.world.RawSquad
import com.goalfromme.world.RealSquads
import com.goalfromme.world.RealWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.time.LocalDate
import kotlin.random.Random

/**
 * QA del modo DT: carreras enteras de varias temporadas jugadas por un "bot" que toca todo lo que puede tocar una persona
 * (once, táctica, pizarra, cambios, charlas, decisiones, mercado, juveniles, ofertas, despidos) y revisa que nada se rompa.
 */
class QaDtModeTest {
    private val today = LocalDate.of(2026, 11, 6)

    private val snapshot: Map<String, RawSquad> by lazy {
        val dir = File("src/main/assets/squads")
        if (!dir.isDirectory) emptyMap()
        else dir.listFiles { f -> f.extension == "json" }!!.flatMap { SquadCatalog.parseSnapshot(it.readText()) }.associateBy { it.key }
    }

    private fun manager(seed: Long, league: String? = null, club: String? = null, tier: Int = 3, phil: Philosophy = Philosophy.EQUILIBRADA): Career {
        var c = WorldGen.newCareer(
            NewPlayerInput(
                "Qa", "Tester", "Argentina", Position.MEDIOCAMPISTA, Foot.DERECHO, 0, Appearance(),
                realLeague = league, realClub = club, realTier = tier, mode = CareerMode.DT, philosophy = phil,
            ),
            seed,
        )
        if (league != null && snapshot.isNotEmpty()) {
            c = c.copy(clubs = RealSquads.assign(c.clubs, snapshot, today))
            c = DtEngine.start(c)
        }
        return c
    }

    // ------------------------------------------------------------ invariantes

    private fun check(c: Career, where: String) {
        val dt = c.dt
        assertNotNull("$where: sin DT", dt)
        dt!!
        val names = dt.squad.map { it.name }
        // Ningún club (tampoco los que maneja la máquina) tiene dos jugadores con el mismo nombre.
        c.clubs.firstOrNull { cl -> cl.squad.map { it.name }.let { it.size != it.toSet().size } }?.let { cl ->
            fail("$where: ${cl.name} tiene nombres repetidos: ${cl.squad.groupBy { it.name }.filter { it.value.size > 1 }.keys}")
        }
        assertEquals("$where: nombres repetidos en el plantel", names.size, names.toSet().size)
        assertTrue("$where: plantel de ${dt.squad.size}", dt.squad.size in 11..DtEngine.MAX_SQUAD)
        assertTrue("$where: plantel sin arquero", dt.squad.any { it.line == 0 })
        val numbers = dt.squad.map { it.number }
        assertEquals("$where: dorsales repetidos $numbers", numbers.size, numbers.toSet().size)
        assertTrue("$where: presupuesto ${dt.budget}", dt.budget >= 0)
        assertTrue("$where: plata ${c.money}", c.money >= 0)
        for ((label, v) in listOf("confianza" to dt.boardTrust, "hinchas" to dt.fans, "cohesión" to dt.cohesion, "moral" to TeamMorale.of(dt), "reputación" to c.reputation)) {
            assertFalse("$where: $label NaN", v.isNaN())
            assertTrue("$where: $label $v", v in 0f..100f)
        }
        dt.squad.forEach { p ->
            assertTrue("$where: energía ${p.name} ${p.energy}", p.energy in 0f..100f)
            assertTrue("$where: ánimo ${p.name} ${p.morale}", p.morale in 0f..100f)
            assertTrue("$where: nivel ${p.name} ${p.skill}", p.skill in 25f..96f)
            assertTrue("$where: lesión ${p.injuryDays}", p.injuryDays >= 0)
            assertTrue("$where: línea ${p.line}", p.line in 0..3)
        }
        if (!dt.sacked) {
            assertEquals("$where: titulares ${dt.starters} disponibles ${dt.squad.count { it.available }} de ${dt.squad.size} táctica ${dt.tactics}", 11, dt.starters.size)
            assertEquals("$where: titulares repetidos", 11, dt.starters.toSet().size)
            assertTrue("$where: titular que no está en el plantel", dt.starters.all { n -> names.contains(n) })
        }
    }

    private fun checkEleven(c: Career, where: String) {
        val dt = c.dt!!
        val xi = DtEngine.starters(c)
        assertEquals("$where: once incompleto", 11, xi.size)
        if (dt.squad.count { it.available } >= 11) assertTrue("$where: juega un lesionado o suspendido: ${xi.filter { !it.available }.map { it.name }}", xi.all { it.available })
        if (dt.squad.any { it.line == 0 && it.available }) assertEquals("$where: el primero del once no es arquero", 0, xi.first().line)
    }

    // ------------------------------------------------------------ el bot

    private fun playMatch(c0: Career, bot: Random): Career {
        val c = DtEngine.ensureEleven(c0)
        checkEleven(c, "día ${c.day} previa")
        val e = DtMatchEngine(c, DtEngine.scriptToday(c))
        // El once que sale: 11, sin repetidos, sin lesionados ni suspendidos.
        val start = e.lineup
        assertEquals("día ${c.day}: salen ${start.size}", 11, start.size)
        assertTrue(start.all { it.base.available })
        assertNotNull("día ${c.day}: sale sin arquero", e.keeper)
        var guard = 0
        while (!e.ended && guard++ < 400) {
            val t = e.tick()
            if (t.halftime) e.halftimeTalk(TalkKind.entries[bot.nextInt(TalkKind.entries.size)])
            t.decision?.let { d -> e.decide(bot.nextInt(d.options.size + 1)) }
            when (bot.nextInt(40)) {
                0 -> e.setTactics(e.tactics.copy(mentality = Mentality.entries.random(bot), pressing = Pressing.entries.random(bot)))
                1 -> e.setTactics(e.tactics.copy(formation = Formation.entries.random(bot), spots = emptyList()))
                2 -> {
                    val out = e.lineup.randomOrNull(bot)
                    val inn = e.bench.randomOrNull(bot)
                    if (out != null && inn != null) e.substitute(out.name, inn.name)
                }
                3 -> {
                    val outs = e.lineup.shuffled(bot).take(2)
                    val ins = e.bench.shuffled(bot).take(2)
                    e.substituteAll(outs.zip(ins).map { it.first.name to it.second.name })
                }
                4 -> {
                    val field = e.outfield.map { it.name }.shuffled(bot)
                    e.setTactics(e.tactics, field)
                }
            }
            assertTrue("en cancha ${e.lineup.size}", e.lineup.size in 1..11)
            assertEquals(e.lineup.size, e.lineup.map { it.name }.toSet().size)
            assertTrue(e.subsLeft >= 0)
        }
        assertTrue("día ${c.day}: el partido no termina", e.ended)
        val rep = e.finishReport()
        assertTrue(rep.rating in 3f..10f)
        assertTrue(rep.myGoals >= 0 && rep.oppGoals >= 0)
        assertTrue(rep.subsUsed in 0..DtEngine.SUBS)
        return DtEngine.applyMatch(c, rep)
    }

    private fun market(c0: Career, bot: Random): Career {
        var c = c0
        if (!DtEngine.windowOpen(c) || c.dt!!.sacked) return c
        val list = DtEngine.market(c)
        when (bot.nextInt(6)) {
            0 -> list.filter { it.price <= c.dt!!.budget }.randomOrNull(bot)?.let { m ->
                DtEngine.buy(c, m)?.let {
                    c = it.first
                    assertTrue("${m.name} sigue en su club", c.clubById(m.fromClubId).squad.none { x -> x.name == m.name })
                    assertTrue(c.dt!!.squad.any { x -> x.name == m.name })
                }
            }
            1 -> list.randomOrNull(bot)?.let { m ->
                val ask = DtEngine.askingProposal(c, m)
                val p = Proposal(
                    fee = (ask.fee * (0.6 + bot.nextDouble() * 0.6)).toLong(),
                    wage = (ask.wage * (0.8 + bot.nextDouble() * 0.5)).toLong(),
                    years = 1 + bot.nextInt(5), bonus = if (bot.nextBoolean()) ask.fee / 10 else 0L,
                    role = RolePromise.entries.random(bot),
                )
                c = Negotiation.offer(c, m, p).first
            }
            2 -> DtEngine.bench(c).randomOrNull(bot)?.let { p -> DtEngine.sell(c, p.name)?.let { c = it.first } }
            3 -> DtEngine.promoteYouth(c)?.let { c = it.first }
            // Vender a lo loco, incluidos titulares y arqueros.
            4 -> c.dt!!.squad.randomOrNull(bot)?.let { p -> DtEngine.sell(c, p.name)?.let { c = it.first } }
        }
        return c
    }

    private fun tinker(c0: Career, bot: Random): Career {
        var c = c0
        val dt = c.dt!!
        if (dt.sacked) return c
        when (bot.nextInt(8)) {
            0 -> c = DtEngine.setTactics(c, dt.tactics.copy(formation = Formation.entries.random(bot), spots = emptyList()))
            1 -> {
                val bench = DtEngine.bench(c).filter { it.available }
                val out = dt.starters.randomOrNull(bot)
                val inn = bench.randomOrNull(bot)
                if (out != null && inn != null) DtEngine.swapStarter(c, out, inn.name)?.let { c = it }
            }
            2 -> {
                val field = dt.starters.drop(1)
                val layout = field.map { it to Spot(.1f + bot.nextFloat() * .8f, .15f + bot.nextFloat() * .6f) }
                DtEngine.setLayout(c, layout)?.let { c = it }
            }
            3 -> c = DtEngine.autoPick(c)
            4 -> c = DtEngine.buyStaff(c, DtEngine.STAFF.random(bot).id)?.first ?: c
        }
        return c
    }

    /** Juega [seasons] temporadas y devuelve la carrera. */
    private fun career(c0: Career, botSeed: Long, seasons: Int, tag: String): Career {
        var c = c0
        val bot = Random(botSeed)
        val until = c.season + seasons
        var guard = 0
        check(c, "$tag inicio")
        while (c.season < until && guard++ < seasons * 260) {
            val where = "$tag t${c.season} d${c.seasonDay}"
            if (c.dt!!.pendingTrophy != null) c = DtEngine.dismissTrophy(c)
            if (c.pendingOffers.isNotEmpty()) {
                c = if (c.dt!!.sacked || bot.nextInt(4) == 0) DtEngine.acceptOffer(c, c.pendingOffers.random(bot)) else DtEngine.declineOffers(c)
                check(c, "$where ofertas")
            }
            if (c.pendingEvent != null) c = DtEngine.resolveEvent(c, bot.nextBoolean()).first
            c = market(c, bot)
            check(c, "$where mercado")
            c = tinker(c, bot)
            check(c, "$where retoque")
            // Algunos días, la dirigencia se enoja de golpe (para ver despidos).
            if (bot.nextInt(300) == 0) c = c.copy(dt = c.dt!!.copy(boardTrust = 3f))
            c = if (c.hasMatchToday && !c.dt!!.sacked) playMatch(c, bot) else DtEngine.doPlan(c, DtPlan.entries.random(bot)).career
            check(c, "$where día")
            if (c.isOffSeason) {
                // Terminó la liga: todos jugaron lo mismo y tus partidos cierran.
                for (lg in c.leagues) assertEquals("$where: ${lg.name} desparejo", 1, lg.table.map { it.played }.toSet().size)
                val s = c.stats
                assertEquals("$where: partidos ${s}", s.apps, s.wins + s.draws + s.losses)
            }
            c.history.forEach { h -> assertEquals("$where: historia $h", h.apps, h.wins + h.draws + h.losses) }
            assertTrue("$where: contrato ${c.contract.endSeason}", c.contract.endSeason >= c.season || c.pendingOffers.isNotEmpty() || c.isOffSeason)
        }
        assertEquals("$tag: no llegó al final", until, c.season)
        return c
    }

    // ------------------------------------------------------------ las carreras

    @Test
    fun inventedWorld_severalSeedsAndSeasons() {
        for (seed in 1L..6L) {
            val phil = Philosophy.entries[(seed % Philosophy.entries.size).toInt()]
            career(manager(seed, phil = phil), seed * 31, seasons = 4, tag = "inventado $seed")
        }
    }

    @Test
    fun realLeagues_bigAndSmallClubs() {
        val keys = listOf("AR", "EN", "ES", "BR", "US", "IT", "MX", "CO", "DE")
        for ((i, key) in keys.withIndex()) {
            val lg = RealWorld.LEAGUES.first { it.key == key }
            val big = lg.clubs.maxBy { it.quality }.name
            val small = lg.clubs.minBy { it.quality }.name
            career(manager(100L + i, key, big), 7L + i, seasons = 2, tag = "$key grande $big")
            career(manager(200L + i, key, small), 9L + i, seasons = 2, tag = "$key chico $small")
        }
    }

    @Test
    fun argentineLowerDivisions() {
        val lg = RealWorld.LEAGUES.first { it.key == "AR" }
        for (tier in 0..2) {
            val div = lg.lower[2 - tier]
            val club = div.clubs.minBy { it.quality }.name
            career(manager(300L + tier, "AR", club, tier = tier), 13L + tier, seasons = 2, tag = "AR tier $tier $club")
        }
    }

    @Test
    fun theSameCareerTwiceGivesTheSameResult() {
        val a = career(manager(55L, "AR", "Racing Club"), 77L, seasons = 1, tag = "a")
        val b = career(manager(55L, "AR", "Racing Club"), 77L, seasons = 1, tag = "b")
        assertEquals(a, b)
    }

    // ------------------------------------------------------------ casos puntuales

    @Test
    fun withFewerThanElevenFitPlayersTheAcademyFillsTheEleven() {
        val c0 = manager(6L)
        val squad = c0.dt!!.squad
        // Se lesionan todos menos 8 (y ningún arquero queda sano).
        val fit = squad.filter { it.line != 0 }.take(8).map { it.name }.toSet()
        val c = c0.copy(dt = c0.dt!!.copy(squad = squad.map { if (it.name in fit) it else it.copy(injuryDays = 10) }))
        val after = DtEngine.autoPick(c)
        val dt = after.dt!!
        assertEquals(11, dt.starters.size)
        assertEquals(11, dt.starters.toSet().size)
        assertTrue(DtEngine.starters(after).all { it.available })
        assertEquals("primero sube un arquero", 0, DtEngine.starters(after).first().line)
        assertEquals(squad.size + 3, dt.squad.size)
        assertTrue(after.diary.any { it.title == "Urgencia en la cantera" })
        assertEquals(dt.squad.size, dt.squad.map { it.number }.toSet().size)
    }

    @Test
    fun youCannotSellYourLastGoalkeeper() {
        var c = manager(5L)
        // Un plantel grande, para que lo único que frene la venta sea el arco.
        while (c.dt!!.squad.size < LeagueRulesBook.forCareer(c).squadMax) c = DtEngine.promoteYouth(c.copy(dt = c.dt!!.copy(youthThisWindow = 0)))!!.first
        val gks = c.dt!!.squad.filter { it.line == 0 }
        assertTrue(gks.size >= 2)
        for (gk in gks.dropLast(1)) c = DtEngine.sell(c, gk.name)!!.first
        val last = c.dt!!.squad.single { it.line == 0 }
        assertNull("no se puede vender al último arquero", DtEngine.sell(c, last.name))
        assertTrue(DtEngine.starters(c).first().line == 0)
    }

    @Test
    fun whenTheKeeperHealsHeGoesBackToGoal() {
        var c = manager(8L)
        val gks = c.dt!!.squad.filter { it.line == 0 }.map { it.name }.toSet()
        // Se lesionan todos los arqueros: va al arco uno de campo.
        c = c.copy(dt = c.dt!!.copy(squad = c.dt!!.squad.map { if (it.name in gks) it.copy(injuryDays = 2) else it }))
        c = DtEngine.ensureEleven(c)
        assertEquals(11, DtEngine.starters(c).size)
        assertTrue(DtEngine.starters(c).all { it.available })
        assertTrue(DtEngine.starters(c).first().line != 0)
        // Se curan: el arquero vuelve al arco.
        c = c.copy(dt = c.dt!!.copy(squad = c.dt!!.squad.map { it.copy(injuryDays = 0) }))
        c = DtEngine.ensureEleven(c)
        assertEquals(0, DtEngine.starters(c).first().line)
        assertEquals(11, DtEngine.starters(c).toSet().size)
    }

    @Test
    fun aSpareKeeperPlaysOutfieldRatherThanBeingOneShort() {
        val c = manager(12L)
        val squad = c.dt!!.squad
        // Tres arqueros sanos y solo nueve de campo disponibles.
        val outfield = squad.filter { it.line != 0 }
        val keep = outfield.take(9).map { it.name }.toSet()
        val gks = squad.filter { it.line == 0 }.toMutableList()
        while (gks.size < 3) gks += gks.first().copy(name = "Arquero ${gks.size}", number = 90 + gks.size)
        val s2 = gks + outfield.map { if (it.name in keep) it else it.copy(injuryDays = 3) }
        val xi = DtEngine.autoStarters(s2, c.dt!!.tactics)
        assertEquals(11, xi.size)
        assertEquals(11, xi.toSet().size)
        assertEquals(0, s2.first { it.name == xi.first() }.line)
        val refit = DtEngine.refitStarters(s2, c.dt!!.starters, c.dt!!.tactics)
        assertEquals(11, refit.toSet().size)
    }

    @Test
    fun oneYouthPerWindow_notOnePerSeason() {
        var c = manager(14L)
        c = DtEngine.promoteYouth(c)!!.first
        assertNull(DtEngine.promoteYouth(c))
        // Se juega hasta la ventana de mitad de temporada.
        val bot = Random(3)
        while (c.seasonDay < CareerEngine.MID_SEASON_DAY) {
            if (c.dt!!.pendingTrophy != null) c = DtEngine.dismissTrophy(c)
            if (c.pendingOffers.isNotEmpty()) c = if (c.dt!!.sacked) DtEngine.acceptOffer(c, c.pendingOffers.first()) else DtEngine.declineOffers(c)
            if (c.pendingEvent != null) c = DtEngine.resolveEvent(c, true).first
            c = if (c.hasMatchToday) playMatch(c, bot) else DtEngine.doPlan(c, DtPlan.REGENERATIVO).career
        }
        assertTrue(DtEngine.windowOpen(c))
        assertNotNull("en la ventana de invierno se puede subir otro", DtEngine.promoteYouth(c))
    }

    @Test
    fun changingClubAfterTheLeagueEndsKeepsTheSeasonWithTheOldClub() {
        var c = manager(16L)
        val old = c.club
        c = c.copy(day = ROUNDS_PER_SEASON * 7 + 2, stats = c.stats.copy(apps = 18, wins = 9, draws = 5, losses = 4, finalPosition = 3))
        assertTrue(c.isOffSeason)
        val other = c.clubs.first { it.id != c.clubId && it.tier == old.tier }
        val offer = TransferOffer(other.id, DtEngine.contractFor(other, c.season + 1), "Director técnico", "Te quieren.")
        val next = DtEngine.acceptOffer(c.copy(pendingOffers = listOf(offer)), offer)
        assertEquals(other.id, next.clubId)
        assertEquals("la temporada jugada sigue siendo del club anterior", old.name, next.stats.clubName)
        assertEquals(18, next.stats.apps)
    }
}
