package com.goalfromme

import com.goalfromme.audio.Sfx
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.scene.SceneSim
import com.goalfromme.ui.match.BoardSim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cuando el árbitro pita el final, el tablero tiene que frenar y quedarse quieto. */
class BoardFullTimeTest {
    private fun playedEngine(): MatchEngine {
        val c = WorldGen.newCareer(NewPlayerInput("Test", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance()), 42L)
            .let { it.copy(day = 6) }
        val e = MatchEngine(c, CareerEngine.scriptToday(c))
        var guard = 0
        while (!e.ended && guard++ < 400) {
            val t = e.tick()
            t.occasion?.let { spec -> val sim = SceneSim(spec); sim.runToEnd(); e.applyScene(sim.result!!) }
        }
        assertTrue(e.ended)
        return e
    }

    @Test
    fun boardFreezesAfterTheRefereeWhistles() {
        val e = playedEngine()
        val board = BoardSim(e)
        val sounds = mutableListOf<Sfx>()
        board.onSound = { sounds += it }
        // Un rato de juego antes del final.
        repeat(600) { board.update(1f / 60f) }
        board.fullTime()
        assertFalse(board.frozen)
        var steps = 0
        while (!board.frozen && steps++ < 60 * 40) board.update(1f / 60f)
        assertTrue("el tablero tiene que pausarse solo", board.frozen)
        assertEquals("el árbitro pita una sola vez", 1, sounds.count { it == Sfx.WHISTLE_END })
        assertEquals("con el brazo en alto", 1f, board.ref.arm, 0f)

        // Quieto de verdad: más actualizaciones no mueven a nadie ni a la pelota.
        val before = board.players.map { it.x to it.y } + listOf(board.bx to board.by)
        repeat(300) { board.update(1f / 60f) }
        val after = board.players.map { it.x to it.y } + listOf(board.bx to board.by)
        assertEquals(before, after)
        assertEquals(1, sounds.count { it == Sfx.WHISTLE_END })
    }

    @Test
    fun everyoneStopsBeforeTheFreeze() {
        val board = BoardSim(playedEngine())
        repeat(900) { board.update(1f / 60f) }
        board.fullTime()
        repeat(60 * 3) { board.update(1f / 60f) }
        // A los 3 segundos del pitazo final nadie corre.
        val fastest = board.players.maxOf { kotlin.math.hypot(it.vx, it.vy) }
        assertTrue("sigue corriendo a $fastest m/s", fastest < .3f)
    }
}
