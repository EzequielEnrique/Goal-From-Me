package com.goalfromme.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Casos largos: una temporada entera jugada desde las pantallas (cada día y cada partido). Tardan varios minutos, así que
 * solo corren con la variable de entorno E2E_LONG=1:
 *
 *     E2E_LONG=1 ./gradlew :app:testDebugUnitTest --tests 'com.goalfromme.e2e.SeasonE2eTest'
 */
@RunWith(AndroidJUnit4::class)
class SeasonE2eTest {
    @get:Rule val e2e = E2eRule()

    @Before
    fun onlyWhenAsked() = assumeTrue("Caso largo: correr con E2E_LONG=1", System.getenv("E2E_LONG") != null)

    /** CU-33: una temporada completa del jugador: entrenar, descansar, jugar cada partido y ver el resumen de temporada. */
    @Test
    fun fullPlayerSeason() {
        val g = e2e.launch()
        g.createCareer()
        g.skipIntro()
        val season = g.career().season
        var matches = 0
        var days = 0
        while (g.career().season == season && !g.career().retired) {
            if (g.playerDay(train = days % 2 == 0)) matches++
            if (++days > 400) throw AssertionError("La temporada no termina")
        }
        println("TEMPORADA: $days días, $matches partidos")
        assertTrue("Debería haber jugado al menos 18 partidos", matches >= 18)
        assertTrue("Debería quedar el resumen de la temporada", g.career().history.isNotEmpty())
        // Unas semanas de la temporada nueva: calendario nuevo, tabla en cero y partidos que se siguen jugando.
        var next = 0
        repeat(30) { if (g.playerDay(train = it % 2 == 0)) next++ }
        println("TEMPORADA 2: $next partidos en 30 días, día ${g.career().day}, club ${g.career().club.name}")
        assertTrue("La temporada nueva debería tener partidos", next >= 2)
    }

    /** CU-34: una temporada completa del DT en un club real, con copas. */
    @Test
    fun fullManagerSeason() {
        val g = e2e.launch()
        g.createCareer(manager = true, league = "Liga Profesional", club = "River Plate")
        g.skipIntro()
        val season = g.career().season
        var matches = 0
        var days = 0
        while (g.career().season == season) {
            if (g.managerDay(if (days % 3 == 0) "Regenerativo" else "Táctica")) matches++
            if (++days > 400) throw AssertionError("La temporada no termina")
        }
        println("TEMPORADA DT: $days días, $matches partidos")
        assertTrue(matches >= 18)
        var next = 0
        repeat(30) { if (g.managerDay(if (it % 3 == 0) "Regenerativo" else "Táctica")) next++ }
        println("TEMPORADA DT 2: $next partidos en 30 días, club ${g.career().club.name}, confianza ${g.career().dt?.boardTrust}")
        assertTrue("La temporada nueva debería tener partidos", next >= 2)
    }
}
