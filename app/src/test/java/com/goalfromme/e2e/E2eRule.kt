package com.goalfromme.e2e

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * La regla de cada test de punta a punta: prepara Compose y, al terminar el caso (pase o falle), cierra el juego. Sin
 * cerrarlo, la pantalla del caso anterior seguía viva y el siguiente leía sus botones.
 *
 *     @get:Rule val e2e = E2eRule()
 *     val g = e2e.launch()
 */
class E2eRule : TestRule {
    val compose = createEmptyComposeRule()
    private var game: E2e? = null

    /** Abre el juego como la primera vez. */
    fun launch(): E2e = E2e(compose).also { game = it }.launch()

    override fun apply(base: Statement, description: Description): Statement = compose.apply(
        object : Statement() {
            override fun evaluate() {
                try {
                    base.evaluate()
                } finally {
                    game?.let { g -> runCatching { g.scenario.close() } }
                    game = null
                    // Compose despacha sus cambios con un despachador global atado al hilo principal. Si el caso termina
                    // con un despacho pendiente (un minijuego o un partido animan sin parar), Robolectric vacía la cola
                    // entre casos y ese despachador queda "programado" para siempre: en el caso siguiente la pantalla ya
                    // no se redibuja. Con el juego cerrado no quedan animaciones, así que la cola se vacía sola.
                    repeat(20) { org.robolectric.shadows.ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS) }
                }
            }
        },
        description,
    )
}
