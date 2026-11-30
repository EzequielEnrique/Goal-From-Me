package com.goalfromme.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.goalfromme.Screen
import com.goalfromme.model.CareerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Casos de uso de la pantalla de inicio y de la creación de una historia. */
@RunWith(AndroidJUnit4::class)
class TitleCreationE2eTest {
    @get:Rule val e2e = E2eRule()

    /** CU-01: la primera vez se ven las dos ranuras vacías, cada una con su botón para empezar. */
    @Test
    fun firstLaunchShowsTwoEmptySlots() {
        val g = e2e.launch()
        assertEquals(Screen.Title, g.vm.screen)
        assertTrue(g.exists("Partida 1"))
        assertTrue(g.exists("Partida 2"))
        assertEquals(2, g.count("Vacía"))
        assertTrue(g.existsClickable("Empezar mi historia"))
    }

    /** CU-02: sin nombre y apellido no se puede pasar del primer paso. */
    @Test
    fun nameIsRequired() {
        val g = e2e.launch()
        g.tap("Empezar mi historia")
        assertEquals(Screen.Creation, g.vm.screen)
        g.tap("Siguiente")
        assertTrue("Sin nombre no debería avanzar", g.exists("Paso 1 de 4"))
        g.type("Nombre", "Ana")
        g.tap("Siguiente")
        assertTrue("Falta el apellido: no debería avanzar", g.exists("Paso 1 de 4"))
        g.type("Apellido", "Gómez")
        g.tap("Siguiente")
        assertTrue(g.exists("Paso 2 de 4"))
    }

    /** CU-03: "Atrás" vuelve un paso sin perder lo escrito, y el botón atrás del teléfono vuelve al inicio. */
    @Test
    fun backKeepsDataAndReturnsToTitle() {
        val g = e2e.launch()
        g.tap("Empezar mi historia")
        g.type("Nombre", "Ana")
        g.type("Apellido", "Gómez")
        g.tap("Siguiente")
        g.tap("Atrás")
        assertTrue(g.exists("Paso 1 de 4"))
        assertTrue("Se perdió el nombre escrito", g.exists("Ana Gómez"))
        g.pressBack()
        assertEquals(Screen.Title, g.vm.screen)
        assertTrue("Volver no debería crear una partida", g.vm.slots.all { it == null })
    }

    /** CU-04: crear un jugador en un club inventado, ver el tutorial entero y llegar al menú. */
    @Test
    fun createPlayerAndWatchTutorial() {
        val g = e2e.launch()
        g.createCareer(first = "Lionel", last = "Prueba")
        val c = g.career()
        assertEquals(CareerMode.JUGADOR, c.mode)
        assertEquals("Lionel Prueba", c.player.fullName)
        assertTrue("El club inventado no debería tener país", c.club.country.isEmpty())
        g.tap("Continuar")
        g.tap("Sí, ver el tutorial")
        var pages = 0
        while (g.vm.screen == Screen.Intro) {
            g.tap(g.waitFor("Siguiente ›", "¡A jugar!"))
            if (++pages > 40) throw AssertionError("El tutorial no termina")
        }
        assertTrue("El tutorial debería tener varias páginas", pages > 2)
        assertEquals(Screen.Hub, g.vm.screen)
        assertNotNull(g.vm.slots[0])
    }

    /** CU-05: crear un jugador en un club real; los planteles reales salen de la foto de la app (sin Internet). */
    @Test
    fun createPlayerInRealClub() {
        val g = e2e.launch()
        g.createCareer(league = "Liga Profesional", club = "Racing Club")
        g.skipIntro()
        val c = g.career()
        assertEquals("Racing Club", c.club.name)
        assertTrue("Racing debería tener su plantel real", c.club.squad.isNotEmpty())
        assertTrue("Debería haber copas", c.cups.isNotEmpty() || c.diary.isNotEmpty())
    }

    /** CU-06: crear un DT en un club real: arranca con plantel, táctica y presupuesto. */
    @Test
    fun createManagerInRealClub() {
        val g = e2e.launch()
        g.createCareer(manager = true, first = "Marcelo", last = "Banco", league = "Liga Profesional", club = "Boca Juniors")
        g.skipIntro()
        val c = g.career()
        assertTrue(c.isManager)
        assertEquals("Boca Juniors", c.club.name)
        val dt = c.dt!!
        assertTrue("El DT necesita al menos 18 jugadores", dt.squad.size >= 18)
        assertFalse(dt.sacked)
        assertTrue(g.exists("MERCADO"))
    }

    /** CU-07: crear la segunda partida no toca la primera. */
    @Test
    fun twoSlotsAreIndependent() {
        val g = e2e.launch()
        g.createCareer(first = "Uno", last = "Primero")
        g.skipIntro()
        g.goToTitle()
        g.createCareer(manager = true, first = "Dos", last = "Segundo", slot = 1)
        g.skipIntro()
        g.goToTitle()
        assertEquals("Uno Primero", g.vm.slots[0]!!.player.fullName)
        assertTrue(g.vm.slots[1]!!.isManager)
        assertTrue(g.exists("Uno Primero", substring = true))
    }
}
