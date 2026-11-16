package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.NewsLine

/**
 * La bienvenida al abrir una partida: el premio del día (ver [Rewards]) y las noticias que salieron desde la última vez
 * que la viste.
 */
object Welcome {
    /** Cuántas noticias entran en el cuadro (las más nuevas). */
    const val MAX = 8

    private fun key(n: NewsLine) = "${n.day}|${n.title}"

    /**
     * Las noticias para el cuadro, de la más nueva a la más vieja, y si son nuevas. Son las que salieron después de la
     * última que se vio; si no hay ninguna, las tres últimas (para que el cuadro nunca quede vacío si hay diario).
     */
    fun headlines(c: Career): Pair<List<NewsLine>, Boolean> {
        val seen = c.news.indexOfLast { key(it) == c.board.newsSeen }
        val fresh = if (seen < 0) c.news else c.news.drop(seen + 1)
        return if (fresh.isNotEmpty()) fresh.takeLast(MAX).asReversed() to true else c.news.takeLast(3).asReversed() to false
    }

    /** Ya se vio la bienvenida: lo que hay en el diario deja de ser nuevo. */
    fun markSeen(c: Career): Career {
        val last = c.news.lastOrNull() ?: return c
        if (c.board.newsSeen == key(last)) return c
        return c.copy(board = c.board.copy(newsSeen = key(last)))
    }
}
