package com.goalfromme

import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.world.RealWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Ascensos y descensos entre temporadas (por liga) y la copa local de cada liga real. */
class PromotionAndCupsTest {
    private fun career(key: String?, club: String?, mode: CareerMode = CareerMode.JUGADOR, tier: Int = 3) = WorldGen.newCareer(
        NewPlayerInput("Test", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance(), key, club, tier, mode = mode),
        7L,
    )

    /** Pone la tabla de cada división de modo que [last] termine último en la suya y el resto ordenado por id. */
    private fun finishWith(c: Career, last: Int): Career = c.copy(
        leagues = c.leagues.map { lg ->
            lg.copy(table = lg.table.map { r -> r.copy(won = if (r.clubId == last) 0 else 40 - r.clubId % 35) })
        },
    )

    @Test
    fun lastPlacesGoDownInEveryLeagueWithARealSecondDivision() {
        val expected = mapOf("AR" to 2, "BR" to 4, "EN" to 3, "ES" to 3, "DE" to 2, "IT" to 3, "FR" to 2)
        for ((key, n) in expected) {
            val top = RealWorld.league(key).clubs.first().name
            val c = finishWith(career(key, top), last = career(key, top).clubId)
            assertEquals(key, n, CareerEngine.promotionSlots(c, 2))
            val next = CareerEngine.rolloverWorld(c, Random(1))
            assertEquals("$key: tu club baja", 2, next.clubs.first { it.id == c.clubId }.tier)
            assertEquals("$key: la primera conserva su tamaño", c.leagues[3].clubIds.size, next.leagues[3].clubIds.size)
            val relegated = c.leagues[3].clubIds.filter { id -> next.clubs.first { it.id == id }.tier == 2 }
            val promoted = c.leagues[2].clubIds.filter { id -> next.clubs.first { it.id == id }.tier == 3 }
            assertEquals(key, n, relegated.size)
            assertEquals(key, n, promoted.size)
            assertTrue(key, next.diary.any { it.title == "Descenso" })
            assertTrue(key, next.leagues[3].clubIds.all { id -> next.clubs.first { it.id == id }.country.isNotEmpty() })
        }
    }

    @Test
    fun leaguesWithoutARealSecondDivisionKeepTheirTopFlight() {
        for (key in listOf("PT", "MX", "US", "JP")) {
            val top = RealWorld.league(key).clubs.first().name
            val c = finishWith(career(key, top), last = career(key, top).clubId)
            assertEquals(key, 0, CareerEngine.promotionSlots(c, 2))
            val next = CareerEngine.rolloverWorld(c, Random(1))
            assertEquals(key, c.leagues[3].clubIds.toSet(), next.leagues[3].clubIds.toSet())
        }
    }

    @Test
    fun invertedWorldMovesOneClubPerDivision() {
        val c0 = career(null, null)
        val c = finishWith(c0, last = -1)
        val next = CareerEngine.rolloverWorld(c, Random(1))
        for (tier in 0..3) assertEquals(c.leagues[tier].clubIds.size, next.leagues[tier].clubIds.size)
        for (tier in 0..2) {
            assertEquals(1, CareerEngine.promotionSlots(c, tier))
            val up = c.leagues[tier].clubIds.count { id -> next.clubs.first { it.id == id }.tier == tier + 1 }
            assertEquals(1, up)
        }
    }

    @Test
    fun theDtIsAskedToAvoidRelegationInARealTopFlight() {
        val key = "EN"
        val weakest = RealWorld.league(key).clubs.minBy { it.quality }.name
        val c = career(key, weakest, CareerMode.DT)
        assertEquals("Mantener la categoría", c.dt!!.objective)
    }

    @Test
    fun copaArgentinaIsPlayedByLigaProfesionalClubs() {
        for (mode in CareerMode.entries) {
            for (club in RealWorld.league("AR").clubs.map { it.name }) {
                val c = career("AR", club, mode)
                assertTrue("$mode $club: ${c.cups.map { it.name }}", c.cups.any { it.id == "COPA_AR" })
            }
        }
    }

    @Test
    fun ascensoClubsPlayTheCopaArgentinaButNoContinentalCup() {
        val ar = RealWorld.league("AR")
        for (tier in 0..2) {
            val club = ar.division(tier)!!.clubs.first().name
            for (mode in CareerMode.entries) {
                val c = career("AR", club, mode, tier)
                assertEquals(tier, c.club.tier)
                assertEquals("$mode tier $tier: ${c.cups.map { it.name }}", listOf("COPA_AR"), c.cups.map { it.id })
                val cup = c.cups.single()
                assertTrue(cup.opps.none { it == c.clubId })
                assertTrue(cup.opps.all { id -> c.clubById(id).country.isNotEmpty() })
            }
        }
    }

    @Test
    fun aClubThatGoesDownStillPlaysItsDomesticCupNextSeason() {
        val top = RealWorld.league("EN").clubs.first().name
        val c = finishWith(career("EN", top), last = career("EN", top).clubId)
        val next = CareerEngine.rolloverWorld(c, Random(1))
        val cups = com.goalfromme.engine.Competitions.setup(next, 99, Random(2))
        assertEquals(listOf("FA_CUP"), cups.map { it.id })
    }
}
