package com.goalfromme.e2e

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.goalfromme.Screen
import com.goalfromme.i18n.I18n
import com.goalfromme.i18n.Lang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Casos de uso "de jugador apurado": dobles toques, el botón atrás en cada pantalla, girar o recrear la pantalla. */
@RunWith(AndroidJUnit4::class)
class RobustnessE2eTest {
    @get:Rule val e2e = E2eRule()

    @After
    fun spanishAgain() {
        I18n.lang.takeIf { it != Lang.ES }?.let { I18n.apply(Lang.ES, null, androidx.test.core.app.ApplicationProvider.getApplicationContext()) }
    }

    private fun newPlayer(): E2e = e2e.launch().also {
        it.createCareer()
        it.skipIntro()
    }

    /** Toca dos veces seguidas el mismo botón, sin dejar pasar tiempo entre los dos toques. */
    private fun E2e.doubleTap(text: String) {
        val n = node(text)
        n.performSemanticsAction(SemanticsActions.OnClick)
        runCatching { n.performSemanticsAction(SemanticsActions.OnClick) }
        advance(500)
    }

    /** CU-36: un doble toque en "Descanso" pasa un solo día. */
    @Test
    fun doubleTapRestPassesOneDay() {
        val g = newPlayer()
        val day = g.career().day
        g.doubleTap("Descanso")
        assertEquals(day + 1, g.career().day)
    }

    /** CU-37: un doble toque en "Ir al estadio" abre un solo partido y el día no pasa antes de jugarlo. */
    @Test
    fun doubleTapGoToMatch() {
        val g = newPlayer()
        while (!g.career().hasMatchToday) g.playerDay()
        val day = g.career().day
        g.doubleTap("Ir al estadio")
        g.waitLoading()
        g.waitUntil("llegar a la previa") { g.vm.screen == Screen.PreMatch }
        assertEquals("El día no debería pasar antes del partido", day, g.career().day)
        g.clearOverlays()
        g.doubleTap("Empezar el partido")
        g.waitUntil("empezar") { g.vm.screen == Screen.Match }
    }

    /** CU-38: el botón atrás en cada pantalla hace algo razonable y nunca deja la partida a medias. */
    @Test
    fun backButtonEverywhere() {
        val g = newPlayer()
        // Menú: no sale.
        g.pressBack()
        assertEquals(Screen.Hub, g.vm.screen)
        // Entrenamiento sin empezar: vuelve al menú sin gastar el día.
        val day = g.career().day
        g.tap("Pase")
        g.waitUntil("entrenamiento") { g.vm.screen == Screen.Training }
        g.pressBack()
        g.waitUntil("volver") { g.vm.screen == Screen.Hub }
        assertEquals(day, g.career().day)
        // Diario: vuelve al menú.
        g.tap("Leer todo ›")
        g.waitUntil("diario") { g.vm.screen == Screen.News }
        g.pressBack()
        g.waitUntil("volver del diario") { g.vm.screen == Screen.Hub }
        // Partido: atrás no hace nada.
        while (!g.career().hasMatchToday) g.playerDay()
        g.goToPreMatch()
        g.pressBack()
        if (g.vm.screen == Screen.Hub) {
            // Volver a la previa no puede haber jugado el partido.
            assertTrue(g.career().hasMatchToday)
            g.goToPreMatch()
        }
        g.tap("Empezar el partido")
        g.waitUntil("partido") { g.vm.screen == Screen.Match }
        g.advance(2000)
        g.pressBack()
        assertEquals("En pleno partido atrás no sale", Screen.Match, g.vm.screen)
        // Prensa: atrás sale de la sala sin romper el resumen.
        var guard = 0
        while (g.vm.screen == Screen.Match) {
            g.fastForward()
            if (!g.tapIfPresent("Segundo tiempo") && !g.tapIfPresent("Ver cómo jugaste")) g.advance(500)
            if (++guard > 3000) throw AssertionError("El partido no termina")
        }
        g.waitUntil("resumen") { g.vm.screen == Screen.PostMatch }
        g.clearOverlays()
        g.tap("Rueda de prensa (opcional)")
        g.waitUntil("prensa") { g.vm.screen == Screen.Press }
        g.pressBack()
        g.advance(500)
        if (g.vm.screen == Screen.Press) g.tap("Terminar sin responder más")
        g.waitUntil("volver al resumen") { g.vm.screen == Screen.PostMatch }
        g.pressBack()
        g.advance(500)
        if (g.vm.screen == Screen.PostMatch) g.tap("Seguir con mi historia")
        g.waitUntil("menú") { g.vm.screen == Screen.Hub }
        assertTrue("El partido debería haber contado", !g.career().hasMatchToday || g.career().day > day)
    }

    /** CU-39: recrear la pantalla (cambio de tema o de idioma del sistema) en pleno partido no pierde el partido. */
    @Test
    fun recreateDuringMatchKeepsIt() {
        val g = newPlayer()
        while (!g.career().hasMatchToday) g.playerDay()
        g.goToPreMatch()
        g.tap("Empezar el partido")
        g.waitUntil("partido") { g.vm.screen == Screen.Match }
        g.fastForward()
        g.advance(6000)
        val clock = g.vm.engine!!.clock
        g.scenario.recreate()
        g.scenario.onActivity { g.vm = androidx.lifecycle.ViewModelProvider(it)[com.goalfromme.GameViewModel::class.java] }
        g.advance(1000)
        assertEquals(Screen.Match, g.vm.screen)
        assertTrue("El reloj no debería volver atrás", g.vm.engine!!.clock >= clock)
        var guard = 0
        while (g.vm.screen == Screen.Match) {
            g.fastForward()
            if (!g.tapIfPresent("Segundo tiempo") && !g.tapIfPresent("Ver cómo jugaste")) g.advance(500)
            if (++guard > 3000) throw AssertionError("El partido no termina después de recrear")
        }
        g.waitUntil("resumen") { g.vm.screen == Screen.PostMatch }
    }

    /**
     * CU-40: en inglés, el menú, cada pestaña, un entrenamiento, un partido entero y su resumen no muestran textos en
     * español (salvo nombres de clubes, jugadores, ciudades y estadios).
     */
    @Test
    fun englishHasNoSpanishLeftovers() {
        val g = newPlayer()
        g.tab("JUGADOR")
        g.tap("Ajustes")
        g.tap("English")
        g.waitLoading()
        val seen = linkedSetOf<String>()
        fun look() { seen += g.visibleTexts() }
        for (t in listOf("HOY", "JUGADOR", "LIGA", "TIENDA", "HISTORIA", "METAS")) { g.tab(t); look() }
        g.tab("JUGADOR")
        for (p in listOf("Atributos", "Habilidades", "Rasgos", "Tu pinta", "Perfil")) { g.tapIfPresent(p); look() }
        g.tab("TIENDA")
        for (p in listOf("Entrenamiento", "Clínicas", "Salud", "Botines", "Fama")) { g.tapIfPresent(p); look() }
        g.tab("HOY")
        var guard = 0
        while (!g.career().hasMatchToday) {
            look()
            g.playerDay(train = true)
            look()
            if (++guard > 10) break
        }
        g.tap("Ir al estadio")
        g.waitLoading()
        g.waitUntil("previa") { g.vm.screen == Screen.PreMatch }
        look()
        g.clearOverlays()
        g.tap("Empezar el partido")
        g.waitUntil("partido") { g.vm.screen == Screen.Match }
        guard = 0
        while (g.vm.screen == Screen.Match) {
            look()
            g.fastForward()
            if (!g.tapIfPresent("Segundo tiempo") && !g.tapIfPresent("Ver cómo jugaste")) g.advance(700)
            if (++guard > 3000) throw AssertionError("El partido no termina")
        }
        g.waitUntil("resumen") { g.vm.screen == Screen.PostMatch }
        look()
        assertNoSpanish(g, seen)
    }

    /** CU-41: lo mismo en la historia del DT: menú, equipo, mercado, un partido dirigido y su resumen. */
    @Test
    fun englishManagerHasNoSpanishLeftovers() {
        val g = e2e.launch()
        g.createCareer(manager = true, first = "Marcelo", last = "Banco", league = "Liga Profesional", club = "Racing Club")
        g.skipIntro()
        g.tab("EQUIPO")
        g.tap("DT")
        g.tap("Ajustes")
        g.tap("English")
        g.waitLoading()
        val seen = linkedSetOf<String>()
        fun look() { seen += g.visibleTexts() }
        for (t in listOf("HOY", "EQUIPO", "LIGA", "MERCADO", "HISTORIA", "METAS")) { g.tab(t); look() }
        g.tab("EQUIPO")
        for (p in listOf("Once", "Táctica", "Plantel", "DT")) { g.tapIfPresent(p); look() }
        g.tab("MERCADO")
        for (p in listOf("Fichar", "Vender", "Cantera", "Cuerpo técnico")) { g.tapIfPresent(p); look() }
        g.tab("HOY")
        var guard = 0
        while (!g.career().hasMatchToday) {
            look()
            g.managerDay()
            look()
            if (++guard > 10) break
        }
        g.tap("Ir al estadio")
        g.waitLoading()
        g.waitUntil("previa") { g.vm.screen == Screen.PreMatch }
        look()
        g.clearOverlays()
        g.tap("Empezar el partido")
        g.waitUntil("partido") { g.vm.screen == Screen.Match }
        guard = 0
        while (g.vm.screen == Screen.Match) {
            look()
            g.fastForward()
            val d = g.vm.dtEngine?.decision
            when {
                d != null && g.existsClickable(d.options.first().label) -> g.tap(d.options.first().label)
                g.existsClickable("Motivar") -> g.tap("Motivar")
                g.existsClickable("Segundo tiempo") -> g.tap("Segundo tiempo")
                g.existsClickable("Ver el resumen") -> g.tap("Ver el resumen")
                else -> g.advance(700)
            }
            if (++guard > 3000) throw AssertionError("El partido no termina")
        }
        g.waitUntil("resumen") { g.vm.screen == Screen.PostMatch }
        look()
        assertNoSpanish(g, seen)
    }

    private fun assertNoSpanish(g: E2e, seen: Set<String>) {
        val c = g.career()
        val names = (c.clubs.flatMap { listOf(it.name, it.short, it.city, it.stadium) + it.squad.map { m -> m.name } } +
            listOf(c.player.fullName, c.player.firstName, c.player.lastName) + (c.dt?.squad?.map { it.name } ?: emptyList()))
            .filter { it.length > 2 }.sortedByDescending { it.length }
        // Signos de español, palabras en minúscula con acento o eñe (los nombres propios, con mayúscula, no cuentan) y
        // palabras muy comunes del español.
        val spanish = Regex("(?U)[¿¡]|\\b[a-zñáéíóú]*[ñáéíóú][a-zñáéíóú]*\\b|\\b(el|los|las|del|tu|tus|con|para|por|que|una|hoy|ayer|partido|semana|temporada|sueldo|fecha)\\b")
        val leftovers = seen.map { t -> names.fold(t) { acc, n -> acc.replace(n, "") } to t }
            .filter { (clean, _) -> spanish.containsMatchIn(clean) }
            .map { it.second }
        println("EN-ES (${leftovers.size}): " + leftovers.joinToString(" ‖ "))
        assertTrue("Textos sin traducir en inglés:\n" + leftovers.joinToString("\n"), leftovers.isEmpty())
    }
}
