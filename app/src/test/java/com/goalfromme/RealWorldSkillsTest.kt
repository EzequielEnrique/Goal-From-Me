package com.goalfromme

import com.goalfromme.engine.Activity
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.RealWorld
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Attr
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.model.Skill
import com.goalfromme.model.Skills
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealWorldSkillsTest {
    private fun real(key: String, club: String) = WorldGen.newCareer(
        NewPlayerInput("Test", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance(), key, club), 11L,
    )

    @Test
    fun everyLeagueIsConsistent() {
        for (l in RealWorld.LEAGUES) {
            assertTrue("${l.name} debe tener cantidad par de clubes", l.clubs.size % 2 == 0)
            assertEquals("${l.name} tiene nombres repetidos", l.clubs.size, l.clubs.map { it.name }.toSet().size)
            val c = real(l.key, l.clubs.first().name)
            assertEquals(l.name, c.league.name)
            assertEquals(l.clubs.size, c.league.clubIds.size)
            assertEquals(l.clubs.first().name, c.club.name)
            assertEquals(18, c.league.rounds.size)
            // En cada fecha juega todo el mundo una sola vez.
            for (round in c.league.rounds) {
                val ids = round.flatMap { listOf(it.home, it.away) }
                assertEquals(l.clubs.size, ids.toSet().size)
            }
        }
    }

    @Test
    fun realLeagueSurvivesTwoSeasons() {
        var c = real("AR", "Boca Juniors")
        val players = c.player.fullName
        var guard = 0
        while (c.season < 3 && guard++ < 400) {
            if (c.pendingEvent != null) c = CareerEngine.resolveEvent(c, true).first
            if (c.pendingOffers.isNotEmpty()) c = CareerEngine.declineOffers(c)
            c = if (c.hasMatchToday) CareerEngine.skipMatch(c).first else CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
        }
        assertEquals(3, c.season)
        assertEquals(players, c.player.fullName)
        // La liga real conserva sus clubes: nadie sube ni baja de ella.
        assertEquals(30, c.leagues[3].clubIds.size)
        assertEquals("Liga Profesional", c.leagues[3].name)
        assertEquals("AR", c.realWorld)
    }

    @Test
    fun skillsUnlockWithStats() {
        val c = real("EN", "Arsenal")
        // Los atributos iniciales se sortean (alguno puede destacar): para el caso base los dejamos todos bajos.
        val p = c.player.copy(attrs = Attr.entries.associateWith { 30f })
        assertTrue(Skills.unlocked(p).isEmpty())
        val strong = p.copy(attrs = Attr.entries.associateWith { 71f })
        assertEquals(Skill.entries.size, Skills.unlocked(strong).size)
        val mid = p.copy(attrs = p.attrs + (Attr.SHOOTING to 56f))
        val got = Skills.unlocked(mid)
        assertTrue(Skill.VASELINA in got)
        assertFalse(Skill.CHILENA in got)
        // La historia registra cada desbloqueo una sola vez.
        val lvl = c.copy(player = strong)
        assertEquals(Skill.entries.size, CareerEngine.newSkills(lvl).size)
        val reg = CareerEngine.registerSkills(lvl)
        assertTrue(CareerEngine.newSkills(reg).isEmpty())
    }
}
