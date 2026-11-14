package com.goalfromme

import com.goalfromme.engine.PlayerCards
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La ficha con estrellas del DT: siempre la misma para el mismo jugador, en escala global y dentro de rango. */
class PlayerCardTest {
    @Test
    fun starsAreGlobalMonotonicAndHalfSteps() {
        assertEquals(1f, PlayerCards.stars(30f))
        assertEquals(2f, PlayerCards.stars(54f))
        assertEquals(3f, PlayerCards.stars(64f))
        assertEquals(5f, PlayerCards.stars(90f))
        var prev = 0f
        for (s in 25..95) {
            val v = PlayerCards.stars(s.toFloat())
            assertTrue(v in 1f..5f && (v * 2f) % 1f == 0f)
            assertTrue(v >= prev)
            prev = v
        }
        // Un jugador de un club chico colombiano (nivel ~48) contra uno de la Premier (~80).
        assertTrue(PlayerCards.stars(48f) < PlayerCards.stars(80f))
    }

    @Test
    fun theCardIsDeterministicAndComplete() {
        val a = PlayerCards.of("Juan Pérez", 3, 19, 58f)
        val b = PlayerCards.of("Juan Pérez", 3, 19, 58f)
        assertEquals(a, b)
        assertEquals(4, a.attrs.size)
        assertEquals(2, a.traits.size)
        assertEquals(2, a.traits.distinct().size)
        assertTrue(a.attrs.all { it.second in 1f..5f })
        assertTrue(a.style.isNotBlank() && a.styleBlurb.isNotBlank())
        assertTrue("una promesa puede crecer", a.potential >= a.stars)
        assertEquals("Promesa", a.ageLabel)
        val old = PlayerCards.of("Juan Pérez", 3, 34, 58f)
        assertEquals("Veterano", old.ageLabel)
        assertEquals(old.stars, old.potential)
        // Otra línea, otro set de atributos.
        val gk = PlayerCards.of("Juan Pérez", 0, 25, 58f)
        assertTrue(gk.attrs.map { it.first } != a.attrs.map { it.first })
    }
}
