package com.goalfromme.e2e

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.goalfromme.engine.Activity
import com.goalfromme.ui.GoalTheme
import com.goalfromme.ui.training.TrainingGame
import com.goalfromme.ui.training.TrainingVariants
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * CU-35: cada uno de los 21 minijuegos de entrenamiento (3 por actividad), en dificultad baja y alta, se juega con
 * toques y deslizamientos al azar y tiene que terminar solo y dar un puntaje entre 0 y 1. Ninguno puede quedarse
 * esperando para siempre ni romperse con toques en cualquier lado.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
class MiniGamesE2eTest(private val activity: Activity, private val variant: Int, private val difficulty: Float) {
    @get:Rule val rule = createComposeRule()

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0} variante {1} dificultad {2}")
        fun cases(): List<Array<Any>> = Activity.entries.filter { it != Activity.REST }.flatMap { a ->
            TrainingVariants.of(a).indices.flatMap { v -> listOf(.1f, .9f).map { d -> arrayOf<Any>(a, v, d) } }
        }

        /** Una semilla cuyo sorteo cae en la variante [v] de [a]. */
        fun seedFor(a: Activity, v: Int): Long = (1L..10_000L).first { TrainingVariants.pick(a, it) == v }
    }

    @After
    fun drain() = repeat(20) { org.robolectric.shadows.ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS) }

    private fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            val step = minOf(16L, left)
            rule.mainClock.advanceTimeBy(step)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            left -= step
        }
    }

    @Test
    fun finishesWithAValidScore() {
        val seed = seedFor(activity, variant)
        var score: Float? = null
        rule.mainClock.autoAdvance = false
        rule.setContent { GoalTheme { TrainingGame(activity, difficulty, seed) { score = it } } }
        val rnd = kotlin.random.Random(seed)
        var waited = 0L
        while (score == null) {
            if (waited > 240_000) throw AssertionError("${TrainingVariants.of(activity)[variant].name} no termina en 4 minutos de juego")
            rule.onRoot().performTouchInput {
                val p = Offset(width * (.1f + .8f * rnd.nextFloat()), height * (.15f + .75f * rnd.nextFloat()))
                when (rnd.nextInt(4)) {
                    0 -> swipe(p, Offset(width * rnd.nextFloat(), height * rnd.nextFloat()), 200)
                    1 -> { down(p); advanceEventTime(350); up() }
                    else -> click(p)
                }
            }
            advance(200)
            waited += 200
        }
        val s = score!!
        println("MINI ${activity.label} / ${TrainingVariants.of(activity)[variant].name} d=$difficulty → $s en ${waited / 1000}s")
        assertTrue("Puntaje fuera de rango: $s", s in 0f..1f && !s.isNaN())
    }
}
