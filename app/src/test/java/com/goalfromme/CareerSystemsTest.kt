package com.goalfromme

import com.goalfromme.engine.Activity
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.Contracts
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Prestige
import com.goalfromme.engine.Shop
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Foot
import com.goalfromme.model.PlayStyle
import com.goalfromme.model.Position
import com.goalfromme.model.overall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CareerSystemsTest {
    private fun career(key: String?, club: String?, seed: Long = 11L, pos: Position = Position.DELANTERO) = WorldGen.newCareer(
        NewPlayerInput("Test", "Ortega", "Argentina", pos, Foot.DERECHO, 9, Appearance(), key, club), seed,
    )

    /** Un día de juego: todo lo que pida la pantalla, resuelto con una política simple. */
    private fun day(c0: Career, onOffers: (Career) -> Career): Career {
        var c = c0
        if (c.pendingEvent != null) c = CareerEngine.resolveEvent(c, true).first
        if (c.pendingOffers.isNotEmpty()) return onOffers(c)
        return if (c.hasMatchToday) CareerEngine.skipMatch(c).first
        else if (c.player.isInjured) CareerEngine.recoverDay(c).career
        else CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
    }

    @Test
    fun startingStatsAreLowWithOneStandout() {
        var multi = 0
        var standouts = 0
        var triple = 0
        val n = 400
        for (seed in 1L..n) {
            val c = career(null, null, seed, Position.entries[(seed % 4).toInt()])
            val v = Attr.entries.map { c.player.attr(it) }.sortedDescending()
            if (v[0] - v[3] >= 8f) standouts++
            assertTrue("ninguno debe pasar de 76 al inicio (seed $seed)", v[0] < 76f)
            assertTrue("la media inicial es modesta (seed $seed): ${c.player.overall}", c.player.overall < 58)
            assertTrue("la media inicial no puede ser un desastre (seed $seed): ${c.player.overall}", c.player.overall >= 38)
            val highs = v.count { it >= 56f }
            if (highs >= 2) multi++
            if (highs >= 3) triple++
        }
        // Destacar en algo es lo más común, pero no es obligatorio: hay jugadores parejos.
        assertTrue("con punto fuerte: $standouts de $n", standouts in (n * .35).toInt()..(n * .85).toInt())
        assertTrue("tener varias altas es poco probable ($multi de $n)", multi < n * .45)
        assertTrue("tener tres altas es rarísimo ($triple de $n)", triple < n * .1)
    }

    @Test
    fun bigClubsAreHarderThanSmallOnes() {
        val boca = career("AR", "Boca Juniors")
        val small = career("AR", "Aldosivi")
        assertEquals(Prestige.GIGANTE, Prestige.of(boca.club))
        assertEquals(Prestige.CHICO, Prestige.of(small.club))
        val sBoca = com.goalfromme.ai.AiDirector.selectionScore(boca)
        val sSmall = com.goalfromme.ai.AiDirector.selectionScore(small)
        assertTrue("$sBoca debe ser menor que $sSmall", sBoca < sSmall - 15f)
        assertTrue(Contracts.marketWage(boca.club, 60, 0f, false) > Contracts.marketWage(small.club, 60, 0f, false))
    }

    @Test
    fun clubsPlayTheirCompetitions() {
        val boca = career("AR", "Boca Juniors")
        assertTrue(boca.cups.any { it.id == "COPA_AR" })
        assertTrue(boca.cups.any { it.id == "LIBERT" })
        val mu = career("EN", "Manchester United")
        assertTrue(mu.cups.any { it.id == "FA_CUP" })
        assertTrue(mu.cups.any { it.id == "UCL" || it.id == "UEL" })
        val mex = career("MX", "Monterrey")
        assertTrue(mex.cups.any { it.id == "CONCACAF" })
        val ksa = career("SA", "Al-Hilal")
        assertTrue(ksa.cups.any { it.id == "AFC" })
        // Los rivales de copa están en la lista de clubes y no son tu propio club.
        for (cup in boca.cups) for (id in cup.opps) {
            assertTrue(id < 0 || boca.clubs.any { it.id == id })
            assertTrue(id != boca.clubId)
        }
        // Un club chico no juega copas continentales.
        assertTrue(career("AR", "Aldosivi").cups.none { it.continental })
    }

    @Test
    fun cupMatchesPlayOutAndSeasonsKeepGoing() {
        for ((key, club) in listOf("AR" to "River Plate", "EN" to "Chelsea", "BR" to "Flamengo", "SA" to "Al-Nassr")) {
            var c = career(key, club)
            var cupMatches = 0
            var guard = 0
            while (c.season < 4 && guard++ < 900) {
                val wasCup = c.cupToday != null
                val before = c.cups
                c = day(c) { CareerEngine.acceptOffer(it, it.pendingOffers.first()) }
                if (wasCup) { cupMatches++; assertTrue("la copa avanza o se elimina", c.cups != before || c.season > 1) }
            }
            assertEquals("$club llegó a la temporada 4", 4, c.season)
            assertTrue("$club jugó copas", cupMatches > 0)
            assertTrue(c.contract.endSeason >= c.season)
        }
    }

    @Test
    fun salaryIsPaidTwelveTimesPerSeason() {
        val c = career("EN", "Arsenal")
        val paydays = (0 until 140).count { c.copy(day = it).isPayday }
        assertEquals(12, paydays)
        assertEquals(12, c.copy(day = 0).daysToPayday)
        // Y se cobra de verdad: tras un año de juego se cobraron los 12 sueldos (más primas), el primero al firmar.
        assertEquals("el primer sueldo se cobra al firmar", c.contract.monthlyWage, c.money)
        var d = c
        var guard = 0
        while (d.day < 140 && guard++ < 400) d = if (d.hasMatchToday) CareerEngine.skipMatch(d).first else if (d.pendingEvent != null) CareerEngine.resolveEvent(d, true).first else CareerEngine.doActivity(d, Activity.REST, Intensity.NORMAL).career
        assertTrue("cobró ${d.money} con sueldo ${c.contract.monthlyWage}", d.money >= c.contract.monthlyWage * 12)
    }

    @Test
    fun midSeasonTerminationForcesYouToPickAClub() {
        var c = career("AR", "Boca Juniors", 4L)
        c = c.copy(day = 62, trust = 5f, stats = c.stats.copy(apps = 4, ratingSum = 20f))
        val before = c.money
        c = CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
        assertTrue("rescindido", c.freeAgent)
        assertTrue(c.pendingOffers.isNotEmpty() && c.pendingOffers.all { it.midSeason })
        assertTrue("indemnización", c.money > before)
        val offer = c.pendingOffers.first()
        val joined = CareerEngine.acceptOffer(c, offer)
        assertEquals(offer.clubId, joined.clubId)
        assertTrue(!joined.freeAgent)
        assertEquals("se cierra la fila del club anterior", c.history.size + 1, joined.history.size)
        assertEquals(joined.season, joined.stats.season)
        assertEquals(joined.club.name, joined.stats.clubName)
        assertEquals(offer.contract, joined.contract)
        // Si el club nuevo es de la liga real, sus copas ya reflejan lo jugado hasta hoy.
        if (joined.club.tier == 3) assertTrue(joined.cups.all { it.stage > 0 || !it.alive || it.matchDay >= joined.seasonDay })
        val snap = CareerEngine.snapshot(c, offer.clubId)
        assertTrue(snap.position in 1..snap.clubs)
    }

    @Test
    fun midSeasonLoanComesBackNextSeason() {
        var found = 0
        for (seed in 1L..10L) {
            var c = career("AR", "Boca Juniors", seed)
            c = c.copy(day = 62, trust = 40f)
            c = CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
            val loan = c.pendingOffers.firstOrNull { it.loan } ?: continue
            found++
            val parent = c.clubId
            val moved = CareerEngine.acceptOffer(c, loan)
            assertEquals(loan.clubId, moved.clubId)
            assertEquals(moved.season, moved.loan!!.untilSeason)
            assertEquals(parent, moved.contract.clubId)
            var d = moved
            var guard = 0
            while (d.season < moved.season + 1 && guard++ < 500) d = day(d) { CareerEngine.declineOffers(it) }
            assertNull(d.loan)
            assertEquals(parent, d.clubId)
        }
        assertTrue("hubo cesiones de invierno ($found de 10)", found >= 3)
    }

    @Test
    fun expiringContractGivesRenewalOrExtension() {
        var base = career("ES", "Sevilla")
        base = base.copy(contract = base.contract.copy(endSeason = 1))
        // Hasta el cierre de temporada.
        var c = base
        var guard = 0
        while (c.pendingOffers.isEmpty() && guard++ < 200) c = day(c) { it }
        val renewal = c.pendingOffers.firstOrNull { it.renewal }
        assertNotNull("al vencer el contrato el club ofrece renovar", renewal)
        assertTrue(renewal!!.contract.monthlyWage >= base.contract.monthlyWage)
        assertTrue(renewal.contract.endSeason > c.season)
        // Si no firmas nada: una prórroga de un año.
        val declined = CareerEngine.declineOffers(c)
        assertEquals(c.season + 1, declined.contract.endSeason)
        // Si renuevas, el contrato cambia.
        val renewed = CareerEngine.acceptOffer(c, renewal)
        assertEquals(renewal.contract, renewed.contract)
    }

    @Test
    fun bigClubLoansYouOutAndYouComeBack() {
        var found = 0
        for (seed in 1L..12L) {
            var c = career("AR", "Boca Juniors", seed)
            var guard = 0
            while (c.pendingOffers.isEmpty() && guard++ < 200) c = day(c) { it }
            val loan = c.pendingOffers.firstOrNull { it.loan } ?: continue
            found++
            val parent = c.clubId
            val accepted = CareerEngine.acceptOffer(c, loan)
            assertEquals(loan.clubId, accepted.clubId)
            assertNotNull(accepted.loan)
            assertEquals("el contrato sigue siendo el de tu club", parent, accepted.contract.clubId)
            // Pasa la temporada de la cesión y vuelves.
            var d = accepted
            guard = 0
            while (d.season < accepted.loan!!.untilSeason + 1 && guard++ < 600) d = day(d) { CareerEngine.declineOffers(it) }
            assertNull(d.loan)
            assertEquals(parent, d.clubId)
            // Rechazarla cuesta confianza.
            val refused = CareerEngine.declineOffers(c)
            assertTrue(refused.trust < c.trust)
        }
        assertTrue("Boca cede a un pibe de 38 de media en casi todas las semillas ($found de 12)", found >= 6)
    }

    @Test
    fun shopItemsWork() {
        var c = career("EN", "Arsenal").copy(money = 10_000_000)
        val rep0 = c.reputation
        c = Shop.buy(c, "photo")!!.first
        assertTrue(c.reputation > rep0)
        assertNull("una vez por temporada", Shop.buy(c, "photo"))
        c = Shop.buy(c, "coach_PACE")!!.first
        assertTrue(Shop.trainMult(c).getValue(Attr.PACE) > 1.19f)
        assertEquals(1f, Shop.trainMult(c).getValue(Attr.PASSING), 0.001f)
        assertNull("lo permanente se compra una vez", Shop.buy(c, "coach_PACE"))
        val before = c.player.attr(Attr.PASSING)
        c = Shop.buy(c, "clinic_PASSING")!!.first
        assertTrue(c.player.attr(Attr.PASSING) > before)
        // Sin plata no se compra.
        assertNull(Shop.buy(c.copy(money = 0), "agent"))
    }

    @Test
    fun playStyleFollowsStats() {
        val base = career(null, null).player
        fun with(a: Attr) = base.copy(attrs = Attr.entries.associateWith { if (it == a) 70f else 35f })
        assertEquals(PlayStyle.VELOCISTA, PlayStyle.of(with(Attr.PACE)))
        assertEquals(PlayStyle.REMATADOR, PlayStyle.of(with(Attr.SHOOTING)))
        assertEquals(PlayStyle.ARMADOR, PlayStyle.of(with(Attr.PASSING)))
        assertEquals(PlayStyle.CORTADOR, PlayStyle.of(with(Attr.DEFENDING)))
        assertEquals(PlayStyle.EQUILIBRADO, PlayStyle.of(base.copy(attrs = Attr.entries.associateWith { 40f })))
    }

    @Test
    fun relatorNameDefaultsToSurnameThenGetsNickname() {
        val plain = career(null, null)
        assertEquals("Ortega", plain.player.callName)
        val custom = WorldGen.newCareer(
            NewPlayerInput("Test", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance(), nickname = "Tano"), 5L,
        )
        assertEquals("Tano", custom.player.callName)
        // Sin apodo, a partir de la temporada 4 el público te pone uno; con apodo propio no se toca.
        fun playTo(c0: Career, season: Int): Career {
            var c = c0
            var guard = 0
            while (c.season < season && guard++ < 700) c = day(c) { CareerEngine.declineOffers(it) }
            return c
        }
        val later = playTo(plain, 4)
        assertTrue(later.player.nickname.isNotBlank() && later.player.nicknameAuto)
        assertEquals(later.player.nickname, later.player.callName)
        assertEquals("Tano", playTo(custom, 4).player.callName)
        assertEquals("", playTo(plain, 3).player.nickname)
    }

    @Test
    fun newLeaguesHaveTheirCompetitions() {
        val miami = career("US", "Inter Miami")
        assertTrue(miami.cups.any { it.id == "CONCACAF" })
        assertTrue(miami.cups.any { it.id == "LEAGUES" })
        assertTrue(miami.cups.any { it.id == "US_OPEN" })
        val nacional = career("CO", "Atlético Nacional")
        assertTrue(nacional.cups.any { it.id == "LIBERT" && it.groupMatches == 6 && it.group.size == 4 })
        assertTrue(nacional.cups.any { it.id == "COPA_CO" })
        assertTrue(career("CL", "Colo-Colo").cups.any { it.id == "LIBERT" })
        assertTrue(career("UY", "Peñarol").cups.any { it.id == "LIBERT" })
        assertTrue(career("NL", "PSV").cups.any { it.id == "UCL" })
        assertTrue(career("TR", "Galatasaray").cups.any { it.id == "UCL" })
        assertTrue(career("JP", "Vissel Kobe").cups.any { it.id == "AFC" })
        // Los rivales de grupo son de otros países de la confederación, no de tu liga.
        val libert = nacional.cups.first { it.id == "LIBERT" }
        for (id in libert.group.drop(1)) assertTrue(nacional.clubById(id).country != "Colombia")
        // Argentina tiene Libertadores y Sudamericana: Boca en la primera, un club de media tabla en la segunda.
        assertTrue(career("AR", "Boca Juniors").cups.any { it.id == "LIBERT" })
        assertTrue(career("AR", "Racing Club").cups.any { it.id == "SUDA" || it.id == "LIBERT" })
    }

    @Test
    fun groupStagePlaysSixMatchesThenKnockout() {
        var c = career("AR", "Boca Juniors", 3L)
        var guard = 0
        var groupMatches = 0
        while (c.season < 2 && guard++ < 400) {
            val cup = c.cupToday
            if (cup != null && cup.id == "LIBERT" && cup.inGroup) groupMatches++
            c = day(c) { CareerEngine.declineOffers(it) }
        }
        assertEquals("seis fechas de grupo", 6, groupMatches)
    }

    @Test
    fun moneyIsInRealisticDollars() {
        val boca = career("AR", "Boca Juniors")
        val kid = boca.contract.monthlyWage
        assertTrue("sueldo inicial de un pibe en Boca: $kid", kid in 300..3000)
        val star = career("EN", "Manchester United")
        val wage = Contracts.marketWage(star.club, 85, 50f, false)
        assertTrue("una estrella en el United cobra $wage por mes", wage in 150_000..2_000_000)
        val amateur = career(null, null)
        assertTrue(amateur.contract.monthlyWage in 100..400)
        // La tienda cobra en sueldos: una sesión de fotos vale un sueldo y medio, y lo que es para siempre, muchos.
        val pay = amateur.contract.monthlyWage
        assertTrue(Shop.items(amateur).first { it.id == "photo" }.price in (pay * 1.2).toLong()..(pay * 1.8).toLong())
        assertTrue(Shop.items(amateur).first { it.id == "coach_PACE" }.price >= pay * 8)
    }

    @Test
    fun qualityIsOneGlobalScaleAcrossLeagues() {
        fun top(key: String) = com.goalfromme.world.RealWorld.league(key).clubs.maxOf { it.quality }
        // El mejor club de una liga chica es chico comparado con los de las grandes ligas.
        assertTrue(top("CO") < top("AR") && top("AR") < top("EN") && top("PY") < top("PT"))
        // En una copa continental el rival de otra liga entra con su nivel real, no con el de "su liga".
        val c = career("CO", "Atlético Nacional")
        val libert = c.cups.first { it.id == "LIBERT" }
        val rivals = libert.group.drop(1).map { c.clubById(it) }
        assertTrue(rivals.all { it.tier == com.goalfromme.engine.Competitions.GUEST_TIER })
        assertTrue("el grupo mezcla niveles: ${rivals.map { it.quality }}", rivals.maxOf { it.quality } > rivals.minOf { it.quality })
    }
}
