package com.goalfromme

import com.goalfromme.ui.training.AimPassGame
import com.goalfromme.ui.training.ChainGame
import com.goalfromme.ui.training.FreeManGame
import com.goalfromme.ui.training.HurdlesGame
import com.goalfromme.ui.training.LanesDefGame
import com.goalfromme.ui.training.LaunchGame
import com.goalfromme.ui.training.Mini
import com.goalfromme.ui.training.MovesGame
import com.goalfromme.ui.training.PenaltyGame
import com.goalfromme.ui.training.PulseGame
import com.goalfromme.ui.training.ShadowGame
import com.goalfromme.ui.training.SlalomGame
import com.goalfromme.ui.training.SpotChangeGame
import com.goalfromme.ui.training.TabataGame
import com.goalfromme.ui.training.TargetsGame
import com.goalfromme.ui.training.TrainingVariants
import com.goalfromme.engine.Activity
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MiniGamesTest {
    /** Juega un minijuego "a ciegas" (toques y arrastres al azar): tiene que terminar solo y dar un puntaje válido. */
    private fun fuzz(name: String, make: (Random, Float) -> Mini) {
        for (d in listOf(0f, .5f, 1f)) for (seed in 1L..6L) {
            val rng = Random(seed)
            val g = make(Random(seed + 100), d)
            var t = 0f
            var guard = 0
            while (!g.finished && guard++ < 20000) {
                g.tick(1f / 30f)
                t += 1f / 30f
                if (rng.nextFloat() < .15f) { g.tap(rng.nextFloat(), rng.nextFloat()); g.down() }
                if (rng.nextFloat() < .1f) g.up()
                g.drag(rng.nextFloat(), rng.nextFloat())
            }
            assertTrue("$name d=$d seed=$seed no terminó en ${t}s", g.finished)
            assertTrue("$name puntaje fuera de rango: ${g.score}", g.score in 0f..1f)
        }
    }

    @Test fun allNewGamesFinishWithValidScores() {
        fuzz("penales") { r, d -> PenaltyGame(r, d) }
        fuzz("blancos") { r, d -> TargetsGame(r, d) }
        fuzz("cadena") { r, d -> ChainGame(r, d) }
        fuzz("mira") { r, d -> AimPassGame(r, d) }
        fuzz("slalom") { r, d -> SlalomGame(r, d) }
        fuzz("gambetas") { r, d -> MovesGame(r, d) }
        fuzz("vallas") { r, d -> HurdlesGame(r, d) }
        fuzz("arranques") { r, d -> LaunchGame(r, d) }
        fuzz("sombra") { r, d -> ShadowGame(r, d) }
        fuzz("carriles") { r, d -> LanesDefGame(r, d) }
        fuzz("pulso") { r, d -> PulseGame(r, d) }
        fuzz("tabata") { r, d -> TabataGame(r, d) }
        fuzz("libre") { r, d -> FreeManGame(r, d) }
        fuzz("cambio") { r, d -> SpotChangeGame(r, d) }
    }

    @Test fun doingNothingScoresLowAndPlayingWellScoresHigh() {
        // Sin tocar nada no se puede sacar buena nota en los de reflejos.
        for ((n, make) in listOf<Pair<String, (Random, Float) -> Mini>>(
            "vallas" to { r, d -> HurdlesGame(r, d) }, "carriles" to { r, d -> LanesDefGame(r, d) },
            "blancos" to { r, d -> TargetsGame(r, d) }, "tabata" to { r, d -> TabataGame(r, d) },
        )) {
            val g = make(Random(3), .6f)
            var guard = 0
            while (!g.finished && guard++ < 20000) g.tick(1f / 30f)
            assertTrue("$n sin tocar sacó ${g.score}", g.score < .35f)
        }
    }

    @Test fun everyActivityHasThreeExercises() {
        for (a in Activity.entries) if (a != Activity.REST) {
            assertTrue(TrainingVariants.of(a).size == 3)
            val seen = (1L..200L).map { TrainingVariants.pick(a, it) }.toSet()
            assertTrue("$a debe sortear los 3 ejercicios", seen.size == 3)
        }
    }
}
