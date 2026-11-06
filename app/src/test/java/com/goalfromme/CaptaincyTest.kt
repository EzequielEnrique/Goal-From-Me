package com.goalfromme

import com.goalfromme.engine.Captaincy
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.Foot
import com.goalfromme.model.Loan
import com.goalfromme.model.Position
import com.goalfromme.model.SeasonStats
import com.goalfromme.model.overall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** La cinta de capitán la da el club según experiencia y estadísticas: no se elige. */
class CaptaincyTest {
    private fun fresh(): Career =
        WorldGen.newCareer(NewPlayerInput("Test", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance(armband = true)), 42L)

    /** Un jugador veterano del club: muchos partidos, el DT confía, buena forma y nivel de sobra. */
    private fun veteran(c: Career): Career {
        val name = c.club.name
        val p = c.player.copy(ageDays = 25 * 365, attrs = c.player.attrs.mapValues { 95f })
        return c.copy(
            player = p,
            trust = 80f,
            recentRatings = listOf(7.2f, 6.9f, 7.5f, 7.0f),
            stats = SeasonStats(season = c.season, clubName = name, tier = c.club.tier, apps = 40),
        )
    }

    @Test
    fun notCaptainJustBecauseOfTheCreationFlag() {
        val c = fresh()
        assertFalse(Captaincy.isCaptain(c))
        assertFalse(Captaincy.requirements(c).all { it.ok })
        assertEquals(-1, Captaincy.review(c).captainClubId)
    }

    @Test
    fun clubGivesTheArmbandToAVeteranAndLogsIt() {
        val c = veteran(fresh())
        assertTrue(Captaincy.requirements(c).all { it.ok })
        val r = Captaincy.review(c)
        assertTrue(Captaincy.isCaptain(r))
        assertTrue(r.diary.any { it.title == "¡Capitán!" })
        // No se repite el aviso.
        assertEquals(r.diary.size, Captaincy.review(r).diary.size)
    }

    @Test
    fun needsExperienceAndTrust() {
        val v = veteran(fresh())
        assertFalse(Captaincy.isCaptain(Captaincy.review(v.copy(stats = v.stats.copy(apps = 5)))))
        assertFalse(Captaincy.isCaptain(Captaincy.review(v.copy(trust = 20f))))
        assertFalse(Captaincy.isCaptain(Captaincy.review(v.copy(player = v.player.copy(ageDays = 19 * 365)))))
    }

    @Test
    fun armbandBelongsToTheClubAndCanBeTakenAway() {
        val cap = Captaincy.review(veteran(fresh()))
        assertTrue(Captaincy.isCaptain(cap))
        // En otro club (o cedido) ya no la llevas.
        val other = cap.clubs.first { it.id != cap.clubId }
        assertFalse(Captaincy.isCaptain(cap.copy(clubId = other.id)))
        assertFalse(Captaincy.isCaptain(cap.copy(loan = Loan(parentId = cap.clubId, untilSeason = 3))))
        // Si el DT deja de confiar, te la saca.
        val stripped = Captaincy.review(cap.copy(trust = 10f))
        assertFalse(Captaincy.isCaptain(stripped))
        assertTrue(stripped.diary.any { it.title == "Sin la cinta" })
    }

    @Test
    fun overallStillComputes() {
        assertTrue(veteran(fresh()).player.overall >= 90)
    }
}
