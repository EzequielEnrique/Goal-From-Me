package com.goalfromme.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Las ilustraciones del diario: todas se pintan enteras, y las del mismo tipo no salen siempre iguales. */
class NewsArtTest {
    private val kinds = listOf("RESULTADO", "LIGA", "MERCADO", "PRESTAMO", "RETIRO", "RUMOR", "CHISME", "TITULO", "DIRIGENCIA", "TU", "LESION", "CLASICO", "CLASICO_GANADO", "ASCENSO", "CLASIFICA")
    private val clubs = listOf(0xFF1E5AC8.toInt() to 0xFFFFD35A.toInt(), 0xFFFFFFFF.toInt() to 0xFF101010.toInt(), 0xFFC8102E.toInt() to 0xFFFFFFFF.toInt(), 0xFF111111.toInt() to 0xFF111111.toInt())

    @Test
    fun everySceneFillsTheWholePicture() {
        for (k in kinds) for ((p, s) in clubs) for (seed in 0 until 8) {
            val px = newsPixels(k, p, s, seed * 7919, if (k == "CLASICO") 0xFF2050C0.toInt() to 0xFFFFFFFF.toInt() else null)
            val empty = px.count { it ushr 24 == 0 }
            assertTrue("$k ($seed) tiene $empty píxeles vacíos", empty == 0)
        }
    }

    @Test
    fun theSameKindHasSeveralScenes() {
        for (k in listOf("RESULTADO", "LIGA", "MERCADO", "PRESTAMO", "TITULO")) {
            val distinct = (0 until 12).map { newsPixels(k, clubs[0].first, clubs[0].second, it * 104729).toList() }.distinct().size
            assertTrue("$k: $distinct", distinct >= 3)
        }
    }

    /** Con la variable NEWSART_OUT=carpeta deja cada escena como imagen PPM para mirarla. */
    @Test
    fun dumpForReview() {
        val out = System.getenv("NEWSART_OUT") ?: return
        File(out).mkdirs()
        for (k in kinds) for (v in 0 until 3) {
            val (p, s) = clubs[v % clubs.size]
            val px = newsPixels(k, p, s, v * 2 + 1, if (k == "CLASICO") 0xFF2050C0.toInt() to 0xFFFFFFFF.toInt() else null)
            val sb = StringBuilder("P3\n96 40\n255\n")
            for (c in px) sb.append((c ushr 16) and 255).append(' ').append((c ushr 8) and 255).append(' ').append(c and 255).append('\n')
            File(out, "${k}_$v.ppm").writeText(sb.toString())
        }
    }
}
