package com.goalfromme

import com.goalfromme.data.SaveCodec
import com.goalfromme.engine.Achievements
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.ClubFinance
import com.goalfromme.engine.DtNews
import com.goalfromme.engine.Economy
import com.goalfromme.engine.LeagueRulesBook
import com.goalfromme.engine.MarketPlayer
import com.goalfromme.engine.Negotiation
import com.goalfromme.engine.Proposal
import com.goalfromme.engine.RolePromise
import com.goalfromme.engine.TalkOutcome
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtMatchEngine
import com.goalfromme.engine.DtPlan
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Rewards
import com.goalfromme.engine.TalkKind
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Foot
import com.goalfromme.model.Mentality
import com.goalfromme.model.Philosophy
import com.goalfromme.model.Position
import com.goalfromme.model.SquadMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** La historia del DT: arranque, una temporada entera, el mercado, el despido y que las partidas viejas sigan cargando. */
class DtModeTest {
    private fun manager(seed: Long = 7L, league: String? = null, club: String? = null, phil: Philosophy = Philosophy.EQUILIBRADA): Career =
        WorldGen.newCareer(
            NewPlayerInput(
                "Marcelo", "Gallardo", "Argentina", Position.MEDIOCAMPISTA, Foot.DERECHO, 0, Appearance(outfit = 1),
                realLeague = league, realClub = club, mode = CareerMode.DT, philosophy = phil,
            ),
            seed,
        )

    @Test
    fun startsWithASquadAnEleven_aContractAndAnObjective() {
        val c = manager()
        val dt = c.dt
        assertTrue(c.isManager)
        assertNotNull(dt)
        dt!!
        assertTrue("plantel ${dt.squad.size}", dt.squad.size in 16..DtEngine.MAX_SQUAD)
        assertEquals(11, dt.starters.size)
        assertEquals(11, dt.starters.distinct().size)
        assertTrue(dt.starters.all { n -> dt.squad.any { it.name == n } })
        assertEquals(1, DtEngine.starters(c).count { it.line == 0 })
        assertEquals("Director técnico", c.contract.role)
        assertTrue(c.contract.monthlyWage > 0)
        assertTrue(dt.budget > 0)
        assertTrue(dt.objective.isNotBlank())
        assertEquals(Philosophy.EQUILIBRADA, dt.philosophy)
        assertEquals(35, c.player.age)
        // El club del juego refleja el plantel: tiene a todos tus jugadores.
        assertEquals(dt.squad.size, c.club.squad.size)
    }

    @Test
    fun realClubKeepsItsNamesWhenTheSquadArrives() {
        var c = manager(seed = 3L, league = "AR", club = "Boca Juniors", phil = Philosophy.CANTERA)
        assertEquals("Boca Juniors", c.club.name)
        assertEquals("AR", c.realWorld)
        // Llegan los planteles reales (acá, uno inventado con nombres reconocibles) y el DT se rearma con ellos.
        val names = (1..22).map { i -> SquadMember("Real Jugador $i", "RJ$i", if (i <= 3) 0 else if (i <= 10) 1 else if (i <= 17) 2 else 3, 20 + i % 12, 60f + i % 9) }
        c = c.copy(clubs = c.clubs.map { if (it.id == c.clubId) it.copy(squad = names) else it })
        c = DtEngine.start(c)
        assertTrue(c.dt!!.squad.all { it.name.startsWith("Real Jugador") })
        assertEquals(Philosophy.CANTERA, c.dt!!.philosophy)
        assertEquals(11, c.dt!!.starters.size)
        assertTrue("copas de un club real", c.cups.isNotEmpty())
    }

    private fun playMatch(c: Career, rng: Random): Career {
        val e = DtMatchEngine(c, CareerEngine.scriptToday(c))
        var guard = 0
        var subbed = false
        while (!e.ended && guard++ < 600) {
            val t = e.tick()
            if (t.halftime) e.halftimeTalk(TalkKind.entries[rng.nextInt(TalkKind.entries.size)])
            t.decision?.let { d -> e.decide(rng.nextInt(d.options.size)) }
            if (e.minute == 30 && e.tactics.mentality != Mentality.OFENSIVA) e.setTactics(e.tactics.copy(mentality = Mentality.OFENSIVA))
            if (e.minute >= 60 && !subbed) {
                val out = e.lineup.filter { it.line != 0 }.minByOrNull { it.energy }
                val inn = e.bench.firstOrNull()
                if (out != null && inn != null) assertTrue(e.substitute(out.name, inn.name))
                subbed = true
            }
        }
        assertTrue("el partido termina", e.ended)
        val rep = e.finishReport()
        assertTrue(rep.lineup.size >= 11)
        assertTrue(rep.rating in 3f..10f)
        assertTrue(rep.subsUsed >= 1)
        assertEquals(c.clubById(e.script.oppId).name, e.opp.name)
        return DtEngine.applyMatch(c, rep)
    }

    @Test
    fun aWholeSeasonAsManager_trainingsMatchesAndTheRollover() {
        var c = manager(seed = 11L)
        val rng = Random(5)
        var matches = 0
        var guard = 0
        while (c.season == 1 && guard++ < 400) {
            if (c.pendingOffers.isNotEmpty()) c = if (c.dt!!.sacked) DtEngine.acceptOffer(c, c.pendingOffers.first()) else DtEngine.declineOffers(c)
            if (c.pendingEvent != null) c = DtEngine.resolveEvent(c, rng.nextBoolean()).first
            c = if (c.hasMatchToday) { matches++; playMatch(c, rng) } else DtEngine.doPlan(c, DtPlan.entries[rng.nextInt(DtPlan.entries.size)]).career
            // Nada se sale de rango.
            c.dt!!.squad.forEach { p ->
                assertTrue("energía ${p.energy}", p.energy in 0f..100f)
                assertTrue("ánimo ${p.morale}", p.morale in 0f..100f)
                assertTrue(p.skill in 25f..96f)
            }
            assertEquals(11, c.dt!!.starters.size)
        }
        assertTrue("partidos dirigidos: $matches", matches >= 18)
        assertEquals(2, c.season)
        val s1 = c.history.last()
        assertEquals(s1.apps, s1.wins + s1.draws + s1.losses)
        assertTrue(s1.finalPosition in 1..10)
        assertTrue(c.diary.any { it.title == "Fin de la temporada 1" })
        assertTrue(c.diary.any { it.title.startsWith("Temporada 2") })
        assertTrue(c.dt!!.squad.size >= 18)
        assertTrue(c.dt!!.squad.all { it.energy == 100f && it.yellows == 0 && !it.suspended })
        assertTrue("el DT envejece", c.player.age >= 36)
        // Lo que se guarda vuelve igual (los planteles guardan el nivel con un decimal: se compara tras una primera vuelta).
        val back = SaveCodec.decode(SaveCodec.encode(c))
        assertEquals(back, SaveCodec.decode(SaveCodec.encode(back)))
        assertEquals(c.dt, back.dt)
        assertEquals(c.season, back.season)
        assertEquals(c.clubId, back.clubId)
        assertTrue(back.isManager)
    }

    @Test
    fun theMarket_buySellAndPromote() {
        var c = manager(seed = 21L)
        assertTrue(DtEngine.windowOpen(c))
        val market = DtEngine.market(c)
        assertTrue("hay jugadores en el mercado", market.isNotEmpty())
        assertEquals(market, DtEngine.market(c)) // siempre el mismo para la misma ventana
        val target = market.first { it.price <= c.dt!!.budget }
        val before = c.dt!!
        val (bought, msg) = DtEngine.buy(c, target)!!
        assertTrue(msg.contains(target.name))
        assertEquals(before.squad.size + 1, bought.dt!!.squad.size)
        assertEquals(before.budget - target.price, bought.dt!!.budget)
        assertNull("no se puede comprar dos veces", DtEngine.buy(bought, target))
        c = bought
        val spare = DtEngine.bench(c).first()
        val (sold, _) = DtEngine.sell(c, spare.name)!!
        assertEquals(c.dt!!.budget + DtEngine.sellPrice(spare), sold.dt!!.budget)
        assertFalse(sold.dt!!.squad.any { it.name == spare.name })
        c = sold
        val (promoted, _) = DtEngine.promoteYouth(c)!!
        assertEquals(c.dt!!.squad.size + 1, promoted.dt!!.squad.size)
        assertTrue(promoted.dt!!.squad.last().youth)
        assertNull("uno por ventana", DtEngine.promoteYouth(promoted))
        // Fuera de ventana no hay mercado.
        val closed = promoted.copy(day = 20)
        assertFalse(DtEngine.windowOpen(closed))
        assertTrue(DtEngine.market(closed).isEmpty())
        assertNull(DtEngine.buy(closed, target))
    }

    @Test
    fun staffIsBoughtWithTheManagersOwnMoney() {
        val c = manager(seed = 2L).let { it.copy(money = 1_000_000) }
        val item = DtEngine.STAFF.first { it.id == "fisio" }
        val (next, _) = DtEngine.buyStaff(c, "fisio")!!
        assertTrue(DtEngine.hasStaff(next, "fisio"))
        assertEquals(c.money - DtEngine.staffPrice(c, item), next.money)
        assertNull(DtEngine.buyStaff(next, "fisio"))
        assertNull(DtEngine.buyStaff(c.copy(money = 0), "fisio"))
    }

    @Test
    fun aSackedManagerGetsOffersAndCanSignElsewhere() {
        var c = manager(seed = 9L)
        c = c.copy(day = CareerEngine.MID_SEASON_DAY - 1, dt = c.dt!!.copy(boardTrust = 5f))
        c = DtEngine.doPlan(c, DtPlan.TACTICA).career
        assertTrue(c.dt!!.sacked)
        assertTrue(c.freeAgent)
        assertTrue("llegan ofertas", c.pendingOffers.isNotEmpty())
        val offer = c.pendingOffers.first()
        val next = DtEngine.acceptOffer(c, offer)
        assertEquals(offer.clubId, next.clubId)
        assertFalse(next.dt!!.sacked)
        assertFalse(next.freeAgent)
        assertEquals(11, next.dt!!.starters.size)
        assertTrue(next.dt!!.clubsManaged.size >= 2)
        assertTrue(next.diary.any { it.title.startsWith("Nuevo banco") })
    }

    @Test
    fun tacticsAndLineupCanBeChanged() {
        var c = manager(seed = 4L)
        val dt = c.dt!!
        val out = dt.starters[5]
        val inn = DtEngine.bench(c).first { it.available }.name
        c = DtEngine.swapStarter(c, out, inn)!!
        assertEquals(inn, c.dt!!.starters[5])
        assertNull(DtEngine.swapStarter(c, out, inn)) // ya no es titular
        c = DtEngine.setTactics(c, dt.tactics.copy(formation = com.goalfromme.model.Formation.F343))
        assertEquals(11, c.dt!!.starters.size)
        assertEquals(3, DtEngine.starters(c).count { it.line == 1 }.coerceAtMost(3))
        val s = DtEngine.strengthToday(c)
        assertTrue(s.att > 20f && s.def > 20f)
    }

    @Test
    fun missionsAndAchievementsFollowTheMode() {
        val c = Rewards.ensureMissions(manager(seed = 6L), 20_000)
        assertEquals(3, c.board.missions.size)
        c.board.missions.forEach { m -> assertTrue(m.id, CareerMode.DT in Rewards.def(m.id)!!.modes) }
        assertTrue(Achievements.forMode(CareerMode.DT).none { it.id.startsWith("goals_") })
        assertTrue(Achievements.forMode(CareerMode.JUGADOR).none { it.id.startsWith("dt_") })
        assertTrue("puntos de Play Games", Achievements.totalPoints <= 1000)
    }

    @Test
    fun theManagerScriptHasNoPlayerArcsAndFixesTheEleven() {
        var c = manager(seed = 8L)
        // Un titular lesionado no puede salir: el once se rearma solo al ir al partido.
        val hurt = c.dt!!.starters[3]
        c = c.copy(dt = c.dt!!.copy(squad = c.dt!!.squad.map { if (it.name == hurt) it.copy(injuryDays = 9) else it }))
        c = c.copy(day = 6) // domingo: hay partido de liga
        assertTrue(c.hasMatchToday)
        val s = DtEngine.scriptToday(c)
        assertNull(s.objectiveRating)
        assertTrue(s.headline, s.headline.startsWith("Fecha ") || s.arc == com.goalfromme.ai.MatchArc.DERBY || s.arc == com.goalfromme.ai.MatchArc.TITLE_RACE || s.arc == com.goalfromme.ai.MatchArc.RELEGATION)
        val e = DtMatchEngine(DtEngine.ensureEleven(c), s)
        assertEquals(11, e.lineup.size)
        assertFalse(e.lineup.any { it.name == hurt })
        assertTrue(e.lineup.all { it.base.available })
    }

    // ---------------------------------------------------------------- negociación, reglas, títulos y prensa

    @Test
    fun negotiation_asksAreCoherentAndACheapOfferIsRejectedWhileAskingPriceSigns() {
        var c = manager(seed = 31L, league = "AR", club = "River Plate").let { it.copy(reputation = 30f) }
        val market = DtEngine.market(c)
        assertTrue(market.isNotEmpty())
        assertTrue("todos tienen país", market.all { it.country.isNotEmpty() })
        val m = market.first { Negotiation.blocker(c, it) == null }
        val talk = Negotiation.talk(c, m)
        assertEquals(m.price, talk.askFee)
        assertTrue(talk.askWage >= DtEngine.wageFor(c.club, m.skill))
        // Una oferta ridícula: nadie la acepta y la charla queda registrada con su temperatura.
        val low = Proposal(fee = talk.askFee / 4, wage = talk.askWage / 3, years = 1, bonus = 0, role = RolePromise.SUPLENTE)
        val (afterLow, out1) = Negotiation.offer(c, m, low)
        assertTrue(out1.toString(), out1 is TalkOutcome.Rejected)
        val t1 = Negotiation.talk(afterLow, m)
        assertEquals(1, t1.round)
        assertTrue(t1.reply.isNotBlank())
        assertTrue(t1.clubHeat < Negotiation.YES || t1.playerHeat < Negotiation.YES)
        // Pagando lo que piden, con un sueldo generoso, titular y prima: se cierra.
        val rich = Proposal(fee = t1.askFee, wage = t1.askWage * 2, years = Negotiation.idealYears(m.age), bonus = t1.askFee / 10, role = RolePromise.TITULAR)
        c = afterLow.copy(dt = afterLow.dt!!.copy(budget = rich.total * 2))
        val (signed, out2) = Negotiation.offer(c, m, rich)
        assertTrue(out2.toString(), out2 is TalkOutcome.Signed)
        val p = signed.dt!!.squad.first { it.name == m.name }
        assertEquals(rich.wage, p.wage)
        assertEquals(m.country, p.country)
        assertTrue(p.contractEnd >= signed.season)
        assertEquals(c.dt!!.budget - rich.total, signed.dt!!.budget)
        assertEquals(rich.total, signed.dt!!.spentThisSeason)
        assertTrue("la charla se borra al fichar", Negotiation.talks(signed)[m.name] == null)
        assertTrue(signed.dt!!.news.any { it.kind == "MERCADO" })
        assertTrue(signed.dt!!.starters.contains(m.name)) // prometiste el puesto
    }

    @Test
    fun negotiation_threeBadOffersAndTheyWalkAway() {
        val c = manager(seed = 32L)
        val m = DtEngine.market(c).first { Negotiation.blocker(c, it) == null }
        val low = Proposal(fee = 100, wage = 10, years = 1, bonus = 0, role = RolePromise.SUPLENTE)
        var cur = c
        var last: TalkOutcome? = null
        repeat(Negotiation.MAX_ROUNDS) { val (n, o) = Negotiation.offer(cur, m, low); cur = n; last = o }
        assertTrue(last.toString(), last is TalkOutcome.WalkedAway)
        assertTrue(Negotiation.talk(cur, m).closed)
        assertTrue(Negotiation.offer(cur, m, low).second is TalkOutcome.WalkedAway)
        assertTrue(cur.dt!!.news.any { it.kind == "RUMOR" })
        // Misma propuesta, mismo día: misma respuesta (determinista).
        assertEquals(Negotiation.offer(c, m, low).second, Negotiation.offer(c, m, low).second)
    }

    @Test
    fun leagueRulesBlockForeignersSquadSizeAndWages() {
        val c = manager(seed = 33L, league = "AR", club = "Boca Juniors")
        val rules = LeagueRulesBook.forCareer(c)
        assertEquals(6, rules.maxForeign)
        assertFalse(rules.foreignByContinent)
        val foreignCount = LeagueRulesBook.foreignCount(c)
        assertTrue("hay locales y extranjeros", c.dt!!.squad.any { it.country == "Argentina" })
        // Lleno el cupo: un extranjero más no entra.
        val uruguayos = c.dt!!.squad.mapIndexed { i, p -> if (i < rules.maxForeign - foreignCount) p.copy(country = "Uruguay") else p }
        val full = c.copy(dt = c.dt!!.copy(squad = uruguayos))
        assertEquals(rules.maxForeign, LeagueRulesBook.foreignCount(full))
        val m = MarketPlayer("Jugador Extranjero", "Extranjero", 3, 25, 70f, -1, 50_000, "Brasil")
        assertTrue(Negotiation.blocker(full, m)!!.contains("extranjeros"))
        val local = m.copy(country = "Argentina")
        assertNull(Negotiation.blocker(full, local))
        // Plantel lleno según la liga (no el tope absoluto del juego).
        val many = c.copy(dt = c.dt!!.copy(squad = c.dt!!.squad + (1..(rules.squadMax - c.dt!!.squad.size)).map { c.dt!!.squad.first().copy(name = "Relleno $it") }))
        assertTrue(Negotiation.blocker(many, local)!!.contains("Plantel completo"))
        // Masa salarial: un sueldo que la rompe se rechaza antes de hablar.
        val cap = ClubFinance.wageCap(c, c.club)
        val bill = LeagueRulesBook.wageBill(c.dt!!.squad)
        assertTrue(bill in 1 until cap)
        val huge = Proposal(fee = 1, wage = cap - bill + 1, years = 2, bonus = 0, role = RolePromise.ROTACION)
        assertTrue(Negotiation.blocker(c.copy(dt = c.dt!!.copy(budget = 1_000_000)), local, huge)!!.contains("masa salarial"))
        // Europa: el cupo es de fuera del continente.
        val eng = manager(seed = 34L, league = "EN", club = "Arsenal")
        assertTrue(LeagueRulesBook.forCareer(eng).foreignByContinent)
        assertFalse(LeagueRulesBook.isForeign(LeagueRulesBook.forCareer(eng), eng.club, "España"))
        assertTrue(LeagueRulesBook.isForeign(LeagueRulesBook.forCareer(eng), eng.club, "Brasil"))
    }

    @Test
    fun budgetsFollowTheClubAndTheLeague() {
        val en = manager(seed = 35L, league = "EN", club = "Manchester City")
        val co = manager(seed = 36L, league = "CO", club = "Once Caldas")
        val small = manager(seed = 37L)
        assertTrue("${en.dt!!.budget} > ${co.dt!!.budget}", en.dt!!.budget > co.dt!!.budget * 20)
        assertTrue(co.dt!!.budget >= small.dt!!.budget)
        // Con el presupuesto se puede fichar a alguien del mercado de cada club.
        listOf(en, co, small).forEach { c ->
            val market = DtEngine.market(c)
            assertTrue(c.club.name, market.any { it.price <= c.dt!!.budget })
        }
        assertTrue(ClubFinance.wageCap(en, en.club) > ClubFinance.wageCap(co, co.club))
        assertTrue(ClubFinance.spendCap(en, en.club) >= en.dt!!.budget)
        // Todo en dólares.
        assertTrue(Economy.fmt(1500).startsWith("US$"))
        assertEquals("US$ 1,2 M", Economy.fmtShort(1_230_000))
        assertEquals("US$ 350 k", Economy.fmtShort(350_000))
        assertEquals("US$ 2 M", Economy.fmtShort(2_000_000))
    }

    @Test
    fun winningACupFinalAddsATrophyAPrizeAndACelebration() {
        var c = manager(seed = 38L, league = "ES", club = "Real Madrid")
        val cup = c.cups.first { !it.continental }
        // La copa en la final, hoy.
        val finalStage = cup.weeks.lastIndex
        val day = (cup.weeks[finalStage] - 1) * 7 + cup.dow
        val opp = c.clubs.first { it.id != c.clubId && it.tier == 3 }
        val run = cup.copy(stage = finalStage, opps = cup.opps.mapIndexed { i, o -> if (i == finalStage) opp.id else o }.let { if (it.size <= finalStage) it + opp.id else it }, homes = List(cup.weeks.size) { true })
        c = c.copy(day = day, cups = c.cups.map { if (it.id == cup.id) run else it })
        assertEquals(cup.id, c.cupToday?.id)
        val e = DtMatchEngine(c, DtEngine.scriptToday(c))
        var guard = 0
        while (!e.ended && guard++ < 600) e.tick()
        val rep = e.finishReport().copy(myGoals = 3, oppGoals = 1)
        val budget = c.dt!!.budget
        val next = DtEngine.applyMatch(c, rep)
        val t = next.dt!!.pendingTrophy
        assertNotNull("hay festejo pendiente", t)
        assertEquals("COPA", t!!.kind)
        assertEquals(cup.name, t.name)
        assertEquals(1, next.dt!!.trophies.size)
        assertTrue("premio al presupuesto", next.dt!!.budget > budget)
        assertTrue(next.dt!!.news.any { it.kind == "TITULO" })
        assertTrue(next.cups.first { it.id == cup.id }.champion)
        val seen = DtEngine.dismissTrophy(next)
        assertNull(seen.dt!!.pendingTrophy)
        assertEquals(1, seen.dt!!.trophies.size)
    }

    @Test
    fun thePressWritesAboutMatchesAndTheWeek() {
        var c = manager(seed = 39L)
        val rng = Random(3)
        var guard = 0
        while (c.dt!!.news.count { it.kind == "RESULTADO" } < 2 && guard++ < 60) {
            if (c.pendingEvent != null) c = DtEngine.resolveEvent(c, true).first
            c = if (c.hasMatchToday) playMatch(c, rng) else DtEngine.doPlan(c, DtPlan.TACTICA).career
        }
        val news = c.dt!!.news
        assertTrue(news.count { it.kind == "RESULTADO" } >= 2)
        assertTrue("resumen semanal", news.any { it.kind == "LIGA" })
        assertTrue(news.all { it.title.isNotBlank() && it.text.isNotBlank() && it.outlet.isNotBlank() })
        assertTrue(news.size <= DtNews.MAX)
    }

    @Test
    fun anOldManagerSaveGetsWagesAndCountries() {
        val c = manager(seed = 40L, league = "AR", club = "Racing Club")
        val stripped = c.copy(dt = c.dt!!.copy(squad = c.dt!!.squad.map { it.copy(wage = 0, country = "", contractEnd = 0) }, trophies = emptyList(), news = emptyList()))
        val json = SaveCodec.encode(stripped)
            .replace(Regex(""","wage":0"""), "").replace(Regex(""","country":"""""), "").replace(Regex(""","contractEnd":0"""), "")
            .replace(""","spentThisSeason":0""", "").replace(""","trophies":[]""", "").replace(""","pendingTrophy":null""", "")
            .replace(""","news":[]""", "").replace(""","talks":{}""", "").replace(""","talksWindow":"""""", "")
        val back = DtEngine.migrate(SaveCodec.decode(json))
        assertTrue(back.dt!!.squad.all { it.wage > 0 && it.country.isNotEmpty() && it.contractEnd > 0 })
        assertTrue(back.dt!!.trophies.isEmpty())
        assertEquals(0L, back.dt!!.spentThisSeason)
    }

    @Test
    fun aPlayerSaveWithoutTheNewFieldsStillLoads() {
        val player = WorldGen.newCareer(NewPlayerInput("Ana", "Pérez", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance()), 1L)
        val json = SaveCodec.encode(player).replace(",\"mode\":\"JUGADOR\"", "").replace(",\"dt\":null", "")
        val back = SaveCodec.decode(json)
        assertEquals(CareerMode.JUGADOR, back.mode)
        assertNull(back.dt)
        assertFalse(back.isManager)
        assertEquals(player.player.fullName, back.player.fullName)
    }
}
