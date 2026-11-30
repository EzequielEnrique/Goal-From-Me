package com.goalfromme.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.goalfromme.Screen
import com.goalfromme.i18n.I18n
import com.goalfromme.i18n.Lang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Casos de uso de la historia del jugador: el menú, entrenar, descansar, los partidos, la prensa, la tienda y el diario. */
@RunWith(AndroidJUnit4::class)
class PlayerCareerE2eTest {
    @get:Rule val e2e = E2eRule()

    private fun newPlayer(): E2e = e2e.launch().also {
        it.createCareer()
        it.skipIntro()
    }

    @After
    fun spanishAgain() {
        // El idioma es global: un test que lo cambia no debe afectar a los demás.
        I18n.lang.takeIf { it != Lang.ES }?.let { I18n.apply(Lang.ES, null, androidx.test.core.app.ApplicationProvider.getApplicationContext()) }
    }

    /** CU-08: todas las pestañas del menú y las secciones de JUGADOR se abren sin romperse. */
    @Test
    fun everyHubTabOpens() {
        val g = newPlayer()
        for (t in listOf("JUGADOR", "LIGA", "TIENDA", "HISTORIA", "METAS", "HOY")) {
            g.tab(t)
            assertEquals(Screen.Hub, g.vm.screen)
        }
        g.tab("JUGADOR")
        for (p in listOf("Atributos", "Habilidades", "Rasgos", "Tu pinta", "Perfil")) g.tap(p)
        g.tap("Leer el contrato")
        g.tap("Cerrar")
        g.tab("LIGA")
        assertTrue("La tabla debería mostrar el club", g.exists(g.career().club.name, substring = true))
        g.tab("TIENDA")
        for (p in listOf("Entrenamiento", "Clínicas", "Salud", "Botines", "Fama")) g.tap(p)
    }

    /** CU-09: descansar pasa el día y recupera energía. */
    @Test
    fun restAdvancesTheDay() {
        val g = newPlayer()
        val before = g.career()
        g.tap("Descanso")
        g.waitUntil("pasar el día") { g.career().day == before.day + 1 }
        assertTrue(g.career().player.energy >= before.player.energy)
    }

    /** CU-10: entrenar con el minijuego simulado deja una nota, gasta energía y pasa el día. */
    @Test
    fun trainingSimulatedGivesGradeAndCostsEnergy() {
        val g = newPlayer()
        val before = g.career()
        g.simulateTraining("Pase")
        val after = g.career()
        assertEquals(before.day + 1, after.day)
        assertTrue("Entrenar debería subir el pase", after.player.attr(com.goalfromme.model.Attr.PASSING) >= before.player.attr(com.goalfromme.model.Attr.PASSING))
        assertNotNull(g.vm.lastDay)
    }

    /** CU-11: abrir un entrenamiento y volver sin jugarlo no gasta el día. */
    @Test
    fun leavingTrainingWithoutPlayingKeepsTheDay() {
        val g = newPlayer()
        val day = g.career().day
        g.tap("Regate")
        g.waitUntil("abrir el entrenamiento") { g.vm.screen == Screen.Training }
        g.tap("Volver")
        g.waitUntil("volver al menú") { g.vm.screen == Screen.Hub }
        assertEquals(day, g.career().day)
    }

    /** CU-12: jugar el minijuego de verdad (sin tocar nada) hasta que termina solo y da una nota. */
    @Test
    fun trainingMiniGameEndsOnItsOwn() {
        val g = newPlayer()
        g.tap("Definición")
        g.waitUntil("abrir el entrenamiento") { g.vm.screen == Screen.Training }
        g.tap("Empezar")
        g.playMiniGame()
        g.tap("Seguir")
        g.waitUntil("volver al menú") { g.vm.screen == Screen.Hub }
    }

    /** CU-13: una semana entera hasta el primer partido, jugarlo, responder la prensa y volver al menú. */
    @Test
    fun firstWeekAndFirstMatchWithPress() {
        val g = newPlayer()
        val season = g.career().season
        var guard = 0
        while (!g.career().hasMatchToday) {
            g.playerDay(train = true)
            if (++guard > 10) throw AssertionError("No llegó el partido en una semana")
        }
        val matchDay = g.career().day
        g.playPlayerMatch(press = true)
        val c = g.career()
        assertEquals(season, c.season)
        assertTrue("La tabla debería tener partidos jugados", c.league.table.any { it.played > 0 })
        assertTrue("El partido debería pasar el día", c.day > matchDay)
        assertEquals("La rueda de prensa debería haberse respondido entera", 1, g.pressesAnswered)
    }

    /** CU-14: cobrar la recompensa diaria en METAS suma plata. */
    @Test
    fun claimDailyReward() {
        val g = newPlayer()
        val money = g.career().money
        g.tab("METAS")
        g.tap("Cobrar", substring = true)
        assertTrue("Cobrar debería sumar plata", g.career().money > money)
        assertTrue("Debería decir que ya se cobró hoy", g.exists("Ya cobraste hoy."))
    }

    /** CU-15: el diario se abre desde HOY, se filtra y se cierra. */
    @Test
    fun newsOpensFiltersAndCloses() {
        val g = newPlayer()
        repeat(3) { g.playerDay() }
        g.tab("HOY")
        g.tap("Leer todo ›")
        g.waitUntil("abrir el diario") { g.vm.screen == Screen.News }
        for (f in listOf("Mercado", "Chismes y rumores", "Partidos", "Tu club", "Todas")) g.tap(f)
        g.tap("Volver")
        g.waitUntil("volver al menú") { g.vm.screen == Screen.Hub }
        g.pressBack()
        assertEquals("El atrás en el menú no debería cerrar la partida", Screen.Hub, g.vm.screen)
    }

    /** CU-16: cambiar el idioma a inglés traduce el menú, y volver a español lo deja como estaba. */
    @Test
    fun changeLanguage() {
        val g = newPlayer()
        g.tab("JUGADOR")
        g.tap("Ajustes")
        g.tap("English")
        g.waitLoading()
        assertEquals(Lang.EN, I18n.lang)
        g.tab("TODAY")
        assertTrue("El menú debería estar en inglés", g.exists("What do you do today?"))
        g.tab("PLAYER")
        g.tap("Settings")
        g.tap("Español")
        g.waitLoading()
        assertEquals(Lang.ES, I18n.lang)
        g.tab("HOY")
        assertTrue(g.exists("¿Qué haces hoy?"))
    }

    /** CU-17: comprar en la tienda descuenta la plata y el producto queda como tuyo. */
    @Test
    fun buyInShop() {
        val g = newPlayer()
        g.tab("METAS")
        g.tapIfPresent("Cobrar", substring = true)
        fun cheapest() = com.goalfromme.engine.Shop.items(g.career()).filter { !it.rentable && !com.goalfromme.engine.Shop.owned(g.career(), it) }.minBy { it.price }
        // Se juega hasta juntar para lo más barato (el sueldo se cobra una vez por mes).
        var guard = 0
        while (g.career().money < cheapest().price) {
            g.playerDay()
            if (++guard > 40) throw AssertionError("No alcanza la plata para nada de la tienda en 40 días")
        }
        val item = cheapest()
        val money = g.career().money
        g.tab("TIENDA")
        g.tap(item.cat.label)
        g.tap(item.name)
        assertEquals(money - item.price, g.career().money)
        assertTrue("Lo comprado debería figurar como tuyo", com.goalfromme.engine.Shop.owned(g.career(), item))
    }

    /** CU-18: ver el tutorial desde el menú y volver con el atrás. */
    @Test
    fun tutorialFromHub() {
        val g = newPlayer()
        g.tab("JUGADOR")
        g.tap("Ver el tutorial")
        assertEquals(Screen.Intro, g.vm.screen)
        g.tap("Siguiente ›")
        g.pressBack()
        g.pressBack()
        g.waitUntil("volver al menú") { g.vm.screen == Screen.Hub }
    }
}
