package com.goalfromme

import com.goalfromme.engine.Competitions
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtPlan
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Foot
import com.goalfromme.model.Formation
import com.goalfromme.model.Position
import com.goalfromme.model.Pressing
import com.goalfromme.model.Spot
import com.goalfromme.model.Tactics
import com.goalfromme.world.RealWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Formaciones, la pizarra, la energía de mañana y las segundas divisiones reales. */
class DtTacticsTest {
    private fun manager(seed: Long = 7L, league: String? = null, club: String? = null, tier: Int = 3): Career = WorldGen.newCareer(
        NewPlayerInput(
            "Marcelo", "Gallardo", "Argentina", Position.MEDIOCAMPISTA, Foot.DERECHO, 0, Appearance(outfit = 1),
            realLeague = league, realClub = club, realTier = tier, mode = CareerMode.DT,
        ),
        seed,
    )

    @Test
    fun everyFormationHasTenOutfieldersAndElevenSlots() {
        assertTrue(Formation.entries.size >= 12)
        for (f in Formation.entries) {
            assertEquals(f.label, 10, f.rows.sum())
            assertEquals(f.label, 10, f.def + f.mid + f.att)
            val slots = Tactics(f).slots()
            assertEquals(11, slots.size)
            // Las filas van de atrás hacia adelante y cada una cae en su línea.
            assertEquals(f.label, f.def, slots.drop(1).count { it.line == 1 })
            assertEquals(f.label, f.att, slots.drop(1).count { it.line == 3 })
        }
    }

    @Test
    fun everyFormationBuildsAFullEleven() {
        for (f in Formation.entries) {
            val c = DtEngine.setTactics(manager(), Tactics(f))
            val xi = DtEngine.starters(c)
            assertEquals(f.label, 11, xi.toSet().size)
            assertEquals(f.label, 1, xi.count { it.line == 0 })
        }
    }

    @Test
    fun theBoardKeepsYourElevenAndTheShapeFollowsTheHeights() {
        val c = manager()
        val xi = DtEngine.starters(c)
        // Tres atrás, cinco en el medio y dos arriba, con los mismos diez de campo.
        val ys = listOf(.7f, .7f, .7f, .45f, .45f, .45f, .45f, .45f, .2f, .2f)
        val layout = xi.drop(1).mapIndexed { i, p -> p.name to Spot((i % 5 + 1f) / 6f, ys[i]) }
        val next = DtEngine.setLayout(c, layout)
        assertNotNull(next)
        next!!
        val t = next.dt!!.tactics
        assertTrue(t.custom)
        assertEquals("Propia 3-5-2", t.label)
        assertEquals(xi.map { it.name }.toSet(), next.dt!!.starters.toSet())
        assertEquals(xi.first().name, next.dt!!.starters.first())
        // Cambiar la mentalidad no desarma la pizarra; elegir una formación, sí.
        val calmer = DtEngine.setTactics(next, t.copy(pressing = Pressing.BAJA))
        assertEquals(t.spots, calmer.dt!!.tactics.spots)
        val back = DtEngine.setTactics(next, t.copy(formation = Formation.F442, spots = emptyList()))
        assertTrue(!back.dt!!.tactics.custom)
        assertEquals(11, DtEngine.starters(back).size)
    }

    @Test
    fun tomorrowsEnergyIsWhatYouGetAfterThePlanAndTheNight() {
        var c = manager()
        // Primero se cansan un poco, para que el tope de 100 no tape la cuenta.
        repeat(2) { c = DtEngine.doPlan(c, DtPlan.FISICO).career.let { if (it.pendingEvent != null) DtEngine.resolveEvent(it, false).first else it } }
        for (plan in DtPlan.entries) {
            if (c.hasMatchToday) break
            val predicted = DtEngine.energyTomorrow(c, plan)
            val after = DtEngine.doPlan(c, plan).career
            assertEquals(plan.name, predicted, DtEngine.squadEnergy(after), .05f)
        }
    }

    @Test
    fun highPressingCostsMoreEnergyThanLow() {
        val low = DtEngine.matchEnergyCost(Tactics(pressing = Pressing.BAJA))
        val mid = DtEngine.matchEnergyCost(Tactics(pressing = Pressing.MEDIA))
        val high = DtEngine.matchEnergyCost(Tactics(pressing = Pressing.ALTA))
        assertTrue("$low < $mid < $high", low < mid && mid < high)
    }

    @Test
    fun secondDivisionsAreRealAndDoNotRepeatClubs() {
        for (key in listOf("BR", "EN", "ES", "DE", "IT", "FR")) {
            val lg = RealWorld.league(key)
            assertEquals(key, 1, lg.lower.size)
            val top = lg.clubs.map { it.name }.toSet()
            val second = lg.lower.first().clubs
            assertTrue(key, second.size % 2 == 0)
            assertTrue("$key repite: ${second.filter { it.name in top }}", second.none { it.name in top })
            assertEquals(key, second.size, second.map { it.name }.toSet().size)
        }
        // Se puede dirigir en la segunda: abajo siguen dos divisiones inventadas.
        val c = manager(seed = 11L, league = "EN", club = "Burnley", tier = 2)
        assertEquals("Burnley", c.club.name)
        assertEquals(2, c.club.tier)
        assertEquals("Championship", c.leagues[2].name)
        assertEquals(24, c.leagues[2].clubIds.size)
        assertEquals(WorldGen.CLUBS_PER_LEAGUE, c.leagues[1].clubIds.size)
        assertEquals(WorldGen.CLUBS_PER_LEAGUE, c.leagues[0].clubIds.size)
        assertTrue(c.dt!!.squad.size >= DtEngine.MIN_SQUAD)
    }

    @Test
    fun cupZonesComeFromTheLeague() {
        val ar = Competitions.zones("AR")
        assertEquals(1..4, ar.first().ranks)
        assertEquals("Copa Libertadores", ar.first().name)
        assertTrue(Competitions.zones("EN").map { it.name }.containsAll(listOf("UEFA Champions League", "UEFA Europa League")))
    }
}
