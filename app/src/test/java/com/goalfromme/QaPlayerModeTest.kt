package com.goalfromme

import com.goalfromme.data.SaveCodec
import com.goalfromme.engine.Achievements
import com.goalfromme.engine.Activity
import com.goalfromme.engine.Captaincy
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.Contracts
import com.goalfromme.engine.Grade
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.LiveMatches
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.MatchReport
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Press
import com.goalfromme.engine.Rewards
import com.goalfromme.engine.Shop
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Foot
import com.goalfromme.model.PendingEvent
import com.goalfromme.model.Position
import com.goalfromme.model.SquadMember
import com.goalfromme.model.SEASON_DAYS
import com.goalfromme.model.overall
import com.goalfromme.scene.SceneSim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.random.Random

/**
 * QA del modo jugador: carreras de varias temporadas jugadas "como una persona" (entrenar, partidos con sus jugadas,
 * prensa, tienda, ofertas, cesiones, eventos) revisando cada día que la carrera siga siendo válida.
 */
class QaPlayerModeTest {

    private data class Setup(val seed: Long, val pos: Position, val league: String? = null, val club: String? = null, val tier: Int = 3)

    private fun career(s: Setup): Career = WorldGen.newCareer(
        NewPlayerInput("Test", "Ortega", "Argentina", s.pos, Foot.DERECHO, 9, Appearance(), realLeague = s.league, realClub = s.club, realTier = s.tier),
        s.seed,
    )

    private fun playMatch(c: Career, interruptAt: Int?, forfeitAt: Int? = null): MatchReport {
        var e = MatchEngine(c, CareerEngine.scriptToday(c))
        var guard = 0
        while (!e.ended && guard++ < 400) {
            // A veces se cierra el juego a mitad de partido: se guarda, se recarga y se sigue.
            if (interruptAt != null && e.ticks == interruptAt && e.pendingOccasion == null) {
                val live = SaveCodec.decodeLive(SaveCodec.encodeLive(LiveMatches.of(c, e)))
                assertTrue(LiveMatches.belongsTo(live, c))
                val again = LiveMatches.rebuild(c, live)
                assertEquals("marcador al retomar", e.myGoals to e.oppGoals, again.myGoals to again.oppGoals)
                assertEquals("reloj al retomar", e.clock, again.clock)
                assertEquals("nota al retomar", e.rating, again.rating, 1e-4f)
                e = again
            }
            if (forfeitAt != null && e.ticks == forfeitAt) {
                e.forfeit()
                break
            }
            val t = e.tick()
            t.occasion?.let { spec ->
                val sim = SceneSim(spec)
                sim.runToEnd()
                e.applyScene(sim.result!!)
            }
            if (t.halftime) e.halftimeTalk()
        }
        assertTrue("el partido no terminó (${e.ticks} ticks)", e.ended)
        return e.finishReport()
    }

    private fun press(c0: Career, rep: MatchReport, r: Random): Career {
        var c = c0
        val qs = Press.conference(c, rep)
        assertTrue(qs.isNotEmpty())
        qs.forEachIndexed { i, q ->
            assertTrue("pregunta sin opciones: ${q.text}", q.options.isNotEmpty())
            if (r.nextFloat() < .8f) {
                val o = q.options[r.nextInt(q.options.size)]
                val res = Press.resolve(c, o, Random(c.seed xor (c.day.toLong() shl 8) xor i.toLong()))
                c = Press.apply(c, res, q.text, o.tone)
            }
        }
        return c
    }

    private fun shop(c0: Career, r: Random): Career {
        var c = c0
        val items = Shop.items(c)
        val it = items[r.nextInt(items.size)]
        val bought = if (it.rentable && r.nextBoolean()) Shop.rent(c, it.id) else Shop.buy(c, it.id)
        if (bought != null) {
            assertTrue("la tienda dejó plata negativa", bought.first.money >= 0)
            c = bought.first
        }
        return c
    }

    /** Un día de juego. Devuelve la carrera del día siguiente. */
    private fun day(c0: Career, r: Random): Career {
        var c = c0
        // Decisiones que no pasan el día.
        if (c.pendingEvent != null) c = CareerEngine.resolveEvent(c, r.nextBoolean()).first
        if (c.pendingOffers.isNotEmpty()) {
            val o = c.pendingOffers
            // Lo que la pantalla de ofertas muestra de cada una.
            for (x in o) {
                CareerEngine.snapshot(c, x.clubId)
                assertTrue(Contracts.clauses(c, x.contract, isOffer = true, midSeason = x.midSeason).isNotEmpty())
            }
            c = if (c.freeAgent || r.nextFloat() < .6f) CareerEngine.acceptOffer(c, o[r.nextInt(o.size)]) else CareerEngine.declineOffers(c)
            check(c)
        }
        if (r.nextFloat() < .05f) c = shop(c, r)
        // La recompensa diaria y las misiones (un día del teléfono cada cuatro del juego).
        val stamp = 20_000 + c.day / 4
        c = Rewards.ensureMissions(c, stamp)
        if (r.nextFloat() < .8f) c = Rewards.claimDaily(c, stamp) ?: c
        for (m in c.board.missions) c = Rewards.claimMission(c, m.id) ?: c
        val before = c.day
        c = when {
            c.retired -> return c
            c.hasMatchToday && CareerEngine.canPlayToday(c) -> {
                val rep = playMatch(c, if (r.nextFloat() < .15f) r.nextInt(5, 95) else null, if (r.nextFloat() < .03f) r.nextInt(1, 90) else null)
                checkReport(rep)
                var next = CareerEngine.applyMatch(c, rep)
                if (r.nextFloat() < .7f) next = press(next, rep, r)
                next
            }
            c.hasMatchToday -> CareerEngine.skipMatch(c).first
            c.player.isInjured -> CareerEngine.recoverDay(c).career
            c.player.energy < 40f -> CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
            else -> {
                val acts = Activity.entries.filter { it != Activity.REST }
                val grade = if (r.nextBoolean()) Grade.entries[r.nextInt(Grade.entries.size)] else null
                CareerEngine.doActivity(c, acts[r.nextInt(acts.size)], Intensity.entries[r.nextInt(Intensity.entries.size)], grade).career
            }
        }
        assertEquals("el día avanza de a uno", before + 1, c.day)
        Captaincy.requirements(c)
        c.pendingEvent?.let { assertTrue("evento sin texto", it.title.isNotBlank() && it.optionA.isNotBlank()) }
        return Achievements.evaluate(c).first
    }

    private fun checkReport(rep: MatchReport) {
        assertTrue("nota ${rep.rating}", rep.rating == 0f || rep.rating in 3f..10f)
        assertTrue("minutos ${rep.minutes}", rep.minutes in 0..100)
        assertTrue(rep.myGoals >= 0 && rep.oppGoals >= 0)
        assertTrue(rep.line.goals + rep.line.assists <= rep.myGoals)
    }

    private fun Float.ok() = !isNaN() && !isInfinite()

    private fun check(c: Career) {
        val p = c.player
        val where = "día ${c.day} T${c.season}"
        assertEquals("$where temporada", c.day / SEASON_DAYS + 1, c.season)
        for (a in Attr.entries) assertTrue("$where ${a.name}=${p.attr(a)}", p.attr(a).ok() && p.attr(a) in 0f..99.0001f)
        assertTrue("$where energía ${p.energy}", p.energy.ok() && p.energy in 0f..100f)
        assertTrue("$where forma ${p.form}", p.form.ok() && p.form in 0f..100f)
        assertTrue("$where ánimo ${p.morale}", p.morale.ok() && p.morale in 0f..100f)
        assertTrue("$where confianza ${c.trust}", c.trust.ok() && c.trust in 0f..100f)
        assertTrue("$where fama ${c.reputation}", c.reputation.ok() && c.reputation in 0f..100f)
        assertTrue("$where lesión ${p.injuryDays}", p.injuryDays >= 0)
        assertTrue("$where plata ${c.money}", c.money >= 0)
        assertTrue("$where sueldo ${c.contract.monthlyWage}", c.contract.monthlyWage > 0)
        assertTrue("$where contrato vencido ${c.contract.endSeason}", c.contract.endSeason >= c.season || c.pendingOffers.isNotEmpty() || c.retired)
        assertTrue("$where amarillas ${c.yellowAccum}", c.yellowAccum in 0..4)
        // El club y su liga existen.
        c.club
        c.league
        assertEquals("$where 4 divisiones", 4, c.leagues.size)
        for (lg in c.leagues) {
            assertEquals("$where tabla de ${lg.name}", lg.clubIds.toSet(), lg.table.map { it.clubId }.toSet())
            for (row in lg.table) {
                assertTrue("$where fila", row.played == row.won + row.drawn + row.lost && row.played <= lg.rounds.size)
            }
        }
        assertTrue("$where stats", c.stats.apps >= c.stats.starts && c.stats.minutes >= 0 && c.stats.goals >= 0)
        assertTrue("$where nota media ${c.stats.avgRating}", c.stats.avgRating.ok() && c.stats.avgRating in 0f..10f)
        for (run in c.cups) {
            assertTrue("$where copa ${run.id} stage ${run.stage}", run.stage in 0..run.weeks.size)
            assertEquals("$where copa ${run.id}", run.weeks.size, run.stages.size)
            assertTrue("$where copa ${run.id} rivales", run.opps.size >= run.weeks.size || run.groupMatches > 0)
            if (!run.finished) {
                val opp = run.opps.getOrNull(run.stage)
                assertTrue("$where copa ${run.id} sin rival en ${run.stageName}: $opp", opp != null && opp >= 0)
                c.clubById(opp!!)
            }
            if (run.champion) assertTrue("$where campeón sin terminar", run.finished && run.alive)
        }
        for (o in c.pendingOffers) c.clubById(o.clubId)
        c.loan?.let { c.clubById(it.parentId) }
        assertTrue("$where ${c.history.size} filas", c.history.all { it.apps >= it.starts })
    }

    /** Qué campos de la carrera cambian al guardar y volver a cargar (para que el error diga algo útil). */
    private fun diff(a: Any?, b: Any?, path: String = "career"): String {
        if (a == b) return ""
        if (a is List<*> && b is List<*> && a.size == b.size) return a.indices.map { diff(a[it], b[it], "$path[$it]") }.filter { it.isNotEmpty() }.joinToString("; ")
        if (a == null || b == null || a.javaClass != b.javaClass || !a.javaClass.name.startsWith("com.goalfromme")) return "$path: $a != $b"
        return a.javaClass.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { f ->
            f.isAccessible = true
            diff(f.get(a), f.get(b), "$path.${f.name}")
        }.filter { it.isNotEmpty() }.joinToString("; ").take(800)
    }

    private fun simulate(s: Setup, seasons: Int, saveEvery: Int = 23): Career {
        var c = career(s)
        val r = Random(s.seed * 31 + 7)
        check(c)
        var n = 0
        while (!c.retired && c.season <= seasons) {
            c = day(c, r)
            check(c)
            if (++n % saveEvery == 0) {
                val back = SaveCodec.decode(SaveCodec.encode(c))
                if (back != c) fail("día ${c.day}: el guardado no vuelve igual: ${diff(c, back)}")
            }
            if (n > SEASON_DAYS * (seasons + 2)) fail("la carrera no avanza")
        }
        val seen = listOf("Te rescindieron el contrato", "Cedido a préstamo", "Vuelves de la cesión", "Fichaje", "Fichaje de invierno", "Renovaste", "Prórroga", "¡Ascenso!", "Descenso", "¡Capitán!")
            .associateWith { t -> c.diary.count { it.title == t } }.filterValues { it > 0 }
        println("  ${s.seed}: $seen copas ganadas ${c.diary.count { it.title.startsWith("¡Campeón de") }}")
        return c
    }

    @Test
    fun `carreras inventadas de varias temporadas`() {
        for ((i, pos) in Position.entries.withIndex()) {
            val c = simulate(Setup(1000L + i, pos), seasons = 4)
            println("inventada $pos: T${c.season} ${c.club.name} (T${c.club.tier}) ovr ${c.player.overall} plata ${c.money}")
        }
    }

    @Test
    fun `carreras con ligas reales en distintas divisiones`() {
        val setups = listOf(
            Setup(11L, Position.DELANTERO, "AR", "Argentinos Juniors"),
            Setup(12L, Position.MEDIOCAMPISTA, "AR", "Godoy Cruz", tier = 2),
            Setup(13L, Position.DEFENSOR, "AR", "Excursionistas", tier = 1),
            Setup(14L, Position.EXTREMO, "AR", "Olimpo", tier = 0),
            Setup(15L, Position.DELANTERO, "EN", "Arsenal"),
            Setup(16L, Position.EXTREMO, "EN", "Birmingham City", tier = 2),
            Setup(17L, Position.MEDIOCAMPISTA, "ES", "Alavés"),
            Setup(18L, Position.DEFENSOR, "BR", "Bahia"),
            Setup(19L, Position.DELANTERO, "MX", "Atlas"),
            Setup(20L, Position.MEDIOCAMPISTA, "US", "Austin FC"),
        )
        for (s in setups) {
            val start = career(s)
            assertEquals("${s.club} no quedó elegido", s.club, start.club.name)
            val c = simulate(s, seasons = 3)
            println("${s.league} ${s.club}: T${c.season} ${c.club.name} (T${c.club.tier}) ovr ${c.player.overall} plata ${c.money} copas ${c.cups.map { it.id + ":" + it.note }}")
        }
    }

    @Test
    fun `todas las ligas reales y sus divisiones aguantan dos temporadas`() {
        for ((i, lg) in com.goalfromme.world.RealWorld.LEAGUES.withIndex()) {
            val r = Random(300L + i)
            val divs = lg.divisions
            val d = r.nextInt(divs.size)
            val club = divs[d].clubs[r.nextInt(divs[d].clubs.size)].name
            val s = Setup(300L + i, Position.entries[i % Position.entries.size], lg.key, club, tier = 3 - d)
            assertEquals("${lg.key} $club", club, career(s).club.name)
            simulate(s, seasons = 2)
        }
    }

    @Test
    fun `la misma semilla da la misma carrera`() {
        for (s in listOf(Setup(5L, Position.DELANTERO), Setup(6L, Position.DEFENSOR, "AR", "Aldosivi"))) {
            val a = simulate(s, seasons = 2, saveEvery = 1000)
            val b = simulate(s, seasons = 2, saveEvery = 1000)
            assertEquals("determinismo ${s.seed}", SaveCodec.encode(a), SaveCodec.encode(b))
        }
    }

    @Test
    fun `una carrera entera hasta el retiro`() {
        val c = simulate(Setup(77L, Position.MEDIOCAMPISTA), seasons = 40, saveEvery = 97)
        assertTrue("no se retiró: T${c.season} edad ${c.player.age}", c.retired)
    }

    @Test
    fun `los eventos chicos no pasan la fama ni la confianza de 100`() {
        val c = career(Setup(3L, Position.DELANTERO)).copy(reputation = 99.9f, trust = 99.9f)
        val press = CareerEngine.resolveEvent(c.copy(pendingEvent = PendingEvent("press", "t", "x", "a", "b")), true).first
        assertEquals(100f, press.reputation, 0f)
        val party = CareerEngine.resolveEvent(c.copy(pendingEvent = PendingEvent("party", "t", "x", "a", "b")), false).first
        assertEquals(100f, party.trust, 0f)
    }

    @Test
    fun `el nivel de los planteles vuelve igual del guardado`() {
        val c = career(Setup(4L, Position.DELANTERO, "AR", "Aldosivi"))
        val odd = SquadMember("Juan Pérez", "Pérez", 2, 24, 42.178303f)
        val clubs = c.clubs.map { if (it.id == c.clubId) it.copy(squad = it.squad + odd + odd.copy(name = "Ana Gómez", skill = 61.2f)) else it }
        val back = SaveCodec.decode(SaveCodec.encode(c.copy(clubs = clubs)))
        val squad = back.club.squad
        assertEquals(42.178303f, squad.first { it.name == "Juan Pérez" }.skill, 0f)
        assertEquals(61.2f, squad.first { it.name == "Ana Gómez" }.skill, 0f)
        // Los niveles redondos siguen guardándose cortos.
        assertTrue(SaveCodec.encode(c.copy(clubs = clubs)).contains("|2|24|61.2|-1\""))
    }
}
