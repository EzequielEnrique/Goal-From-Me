package com.goalfromme.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.goalfromme.Screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Casos de uso del guardado: seguir una partida, cerrar la app, borrar y el partido que quedó a medias. */
@RunWith(AndroidJUnit4::class)
class SaveE2eTest {
    @get:Rule val e2e = E2eRule()

    /** CU-27: volver al inicio y seguir la partida: la bienvenida deja cobrar el premio del día y se llega al menú. */
    @Test
    fun continueFromTitleShowsWelcome() {
        val g = e2e.launch()
        g.createCareer()
        g.skipIntro()
        repeat(2) { g.playerDay() }
        val day = g.career().day
        g.goToTitle()
        assertTrue(g.exists("Lionel Prueba"))
        g.tap("Continuar")
        g.waitLoading()
        g.waitUntil("abrir la partida") { g.vm.screen == Screen.Hub }
        assertTrue("Debería verse la bienvenida", g.vm.showWelcome)
        val money = g.career().money
        g.tap("Cobrar", substring = true)
        assertTrue(g.career().money > money)
        g.tap("¡A jugar!")
        assertTrue(!g.vm.showWelcome)
        assertEquals(day, g.career().day)
    }

    /** CU-28: la partida sobrevive a cerrar y abrir la app. */
    @Test
    fun careerSurvivesRelaunch() {
        val g = e2e.launch()
        g.createCareer()
        g.skipIntro()
        repeat(3) { g.playerDay(train = true) }
        val saved = g.career()
        g.relaunch()
        assertEquals(Screen.Title, g.vm.screen)
        val loaded = g.vm.slots[0]
        assertNotNull(loaded)
        assertEquals(saved.day, loaded!!.day)
        assertEquals(saved.player, loaded.player)
        g.continueSlot(0)
        g.clearOverlays()
        assertEquals(saved.day, g.career().day)
    }

    /** CU-29: borrar una partida pide confirmación y deja la ranura vacía (también en disco). */
    @Test
    fun deleteSlot() {
        val g = e2e.launch()
        g.createCareer()
        g.skipIntro()
        g.goToTitle()
        g.tap("Borrar")
        g.tap("Sí, borrar")
        assertNull(g.vm.slots[0])
        g.relaunch()
        assertNull("La partida borrada volvió al abrir la app", g.vm.slots[0])
        assertEquals(2, g.count("Vacía"))
    }

    /** CU-30: "Otra historia aquí" pisa la partida de esa ranura con una nueva. */
    @Test
    fun overwriteSlot() {
        val g = e2e.launch()
        g.createCareer(first = "Viejo", last = "Jugador")
        g.skipIntro()
        g.goToTitle()
        g.tap("Otra historia aquí")
        g.tap("Sí, empezar otra")
        g.waitUntil("abrir la creación") { g.vm.screen == Screen.Creation }
        g.type("Nombre", "Nuevo")
        g.type("Apellido", "Jugador")
        repeat(3) { g.tap("Siguiente") }
        g.tap("Empezar la historia")
        g.waitUntil("crear", 120_000) { g.vm.screen == Screen.Intro && g.vm.loading == null }
        g.skipIntro()
        assertEquals("Nuevo Jugador", g.vm.slots[0]!!.player.fullName)
        assertNull(g.vm.slots[1])
    }

    /** CU-31: cerrar la app en pleno partido y, al volver, seguir el partido donde estaba. */
    @Test
    fun resumeMatchAfterClosingApp() {
        val g = e2e.launch()
        g.createCareer()
        g.skipIntro()
        while (!g.career().hasMatchToday) g.playerDay()
        g.goToPreMatch()
        g.tap("Empezar el partido")
        g.waitUntil("partido") { g.vm.screen == Screen.Match }
        g.fastForward()
        g.advance(8000)
        val day = g.career().day
        g.relaunch()
        g.continueSlot(0)
        assertNotNull("Debería ofrecer retomar el partido", g.vm.pendingLive)
        g.tap("Seguir el partido")
        g.waitLoading()
        g.waitUntil("volver al partido") { g.vm.screen == Screen.Match }
        assertEquals(day, g.career().day)
    }

    /** CU-32: cerrar la app en pleno partido y darlo por perdido 0-3. */
    @Test
    fun forfeitMatchAfterClosingApp() {
        val g = e2e.launch()
        g.createCareer()
        g.skipIntro()
        while (!g.career().hasMatchToday) g.playerDay()
        g.goToPreMatch()
        g.tap("Empezar el partido")
        g.waitUntil("partido") { g.vm.screen == Screen.Match }
        g.advance(5000)
        g.relaunch()
        g.continueSlot(0)
        assertNotNull(g.vm.pendingLive)
        g.tap("Darlo por perdido (0-3)")
        g.waitLoading()
        g.waitUntil("terminar el partido perdido") { g.vm.screen == Screen.Match || g.vm.screen == Screen.PostMatch }
        var guard = 0
        while (g.vm.screen == Screen.Match) {
            if (!g.tapIfPresent("Ver cómo jugaste")) g.advance(500)
            if (++guard > 400) throw AssertionError("El partido perdido no termina")
        }
        g.waitUntil("resumen") { g.vm.screen == Screen.PostMatch }
        val r = g.vm.report!!
        println("PERDIDO: ${r.myGoals}-${r.oppGoals}")
        g.tap("Seguir con mi historia")
        g.waitUntil("menú") { g.vm.screen == Screen.Hub }
    }
}
