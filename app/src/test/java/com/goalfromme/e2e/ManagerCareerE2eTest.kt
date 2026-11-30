package com.goalfromme.e2e

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.goalfromme.Screen
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.Negotiation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Casos de uso de la historia del DT: el menú, el once, el mercado, los entrenamientos y los partidos. */
@RunWith(AndroidJUnit4::class)
class ManagerCareerE2eTest {
    @get:Rule val e2e = E2eRule()

    private fun newManager(): E2e = e2e.launch().also {
        it.createCareer(manager = true, first = "Marcelo", last = "Banco", league = "Liga Profesional", club = "Racing Club")
        it.skipIntro()
    }

    /** CU-19: todas las pestañas del DT y las secciones de EQUIPO y MERCADO se abren. */
    @Test
    fun everyManagerTabOpens() {
        val g = newManager()
        g.tab("EQUIPO")
        for (p in listOf("Táctica", "Plantel", "DT", "Once")) g.tap(p)
        g.tab("LIGA")
        g.tab("MERCADO")
        for (p in listOf("Vender", "Cantera", "Cuerpo técnico", "Fichar")) g.tap(p)
        g.tab("HISTORIA")
        g.tab("METAS")
        g.tab("HOY")
        assertEquals(Screen.Hub, g.vm.screen)
    }

    /** CU-20: "Auto" arma un once válido de 11 titulares. */
    @Test
    fun autoPickBuildsAValidEleven() {
        val g = newManager()
        g.tab("EQUIPO")
        g.tap("Once")
        g.tap("Auto")
        val dt = g.career().dt!!
        assertEquals(11, dt.starters.size)
        assertTrue("El once tiene que salir del plantel", dt.starters.all { n -> dt.squad.any { it.name == n } })
    }

    /** CU-21: un entrenamiento del plantel pasa el día y mueve la energía. */
    @Test
    fun trainingPlanAdvancesDay() {
        val g = newManager()
        val c = g.career()
        g.managerDay("Regenerativo")
        assertTrue(g.career().day > c.day || g.career().pendingEvent != null)
    }

    /** CU-22: la semana y el primer partido dirigido (charla, decisiones, x4), con la rueda de prensa. */
    @Test
    fun firstManagerMatchWithPress() {
        val g = newManager()
        var guard = 0
        while (!g.career().hasMatchToday) {
            g.managerDay()
            if (++guard > 10) throw AssertionError("No llegó el partido en una semana")
        }
        val day = g.career().day
        g.playManagerMatch(press = true)
        val c = g.career()
        assertTrue(c.day > day)
        assertTrue("El partido debería contar en la tabla", c.league.table.any { it.played > 0 })
        assertEquals(1, c.stats.wins + c.stats.draws + c.stats.losses)
    }

    /** CU-23: retocar el once desde la previa y volver al partido con "Aplicar cambios". */
    @Test
    fun retouchLineupFromPreMatch() {
        val g = newManager()
        while (!g.career().hasMatchToday) g.managerDay()
        g.goToPreMatch()
        g.tap("Retocar el once")
        g.waitUntil("volver al menú") { g.vm.screen == Screen.Hub }
        assertTrue(g.vm.dtRetouching)
        g.tap("Aplicar cambios y volver al partido")
        g.waitUntil("volver a la previa") { g.vm.screen == Screen.PreMatch }
    }

    /** CU-24: subir un juvenil de la cantera con el mercado abierto. */
    @Test
    fun promoteYouth() {
        val g = newManager()
        assertTrue("El mercado debería estar abierto la primera semana", DtEngine.windowOpen(g.career()))
        val n = g.career().dt!!.squad.size
        g.tab("MERCADO")
        g.tap("Cantera")
        g.tap("Subir un juvenil")
        assertEquals(n + 1, g.career().dt!!.squad.size)
    }

    /** CU-25: negociar un fichaje: presentar una oferta deja la charla en marcha (o cerrada si dicen que sí). */
    @Test
    fun negotiateASigning() {
        val g = newManager()
        g.tab("MERCADO")
        g.tap("Fichar")
        val c = g.career()
        val target = DtEngine.market(c).firstOrNull { Negotiation.blocker(c, it) == null }
            ?: throw AssertionError("No hay nadie fichable en la primera ventana")
        g.tap(target.name, substring = true)
        g.tap("Negociar el fichaje")
        val before = g.career()
        g.tap("Presentar la oferta")
        assertNotEquals("Presentar una oferta debería cambiar la partida", before, g.career())
        if (g.vm.talkOutcome is com.goalfromme.engine.TalkOutcome.Signed) {
            // Dijeron que sí: la escena de la firma se cierra sola y el jugador pasa al plantel.
            g.waitUntil("terminar la firma") { g.vm.talkOutcome == null }
            assertTrue("El fichado debería estar en el plantel", g.career().dt!!.squad.any { it.name == target.name })
        } else {
            g.tap("Cerrar")
            assertEquals(1, Negotiation.talk(g.career(), target).round)
        }
    }

    /** CU-26: cambiar la táctica en pleno partido y hacer un cambio. */
    @Test
    fun tacticsAndSubsDuringMatch() {
        val g = newManager()
        while (!g.career().hasMatchToday) g.managerDay()
        g.goToPreMatch()
        g.tap("Empezar el partido")
        g.waitUntil("empezar") { g.vm.screen == Screen.Match }
        g.advance(3000)
        g.tap("Táctica y once")
        g.tap("Cerrar")
        g.tap("Cambios", substring = true)
        val e = g.vm.dtEngine!!
        val subsLeft = e.subsLeft
        val starter = e.lineup.first { it.line != 0 }
        val sub = e.bench.first()
        g.tap(starter.name)
        g.tap(sub.name)
        g.tap("Hacer el cambio")
        g.advance(500)
        assertEquals("El cambio debería gastar uno", subsLeft - 1, e.subsLeft)
        assertTrue("El suplente debería estar en cancha", e.lineup.any { it.name == sub.name })
        assertEquals(Screen.Match, g.vm.screen)
    }
}
