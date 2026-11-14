package com.goalfromme.engine

import com.goalfromme.model.Career

/**
 * Los números que cuentan logros y misiones. Los que ya salen de la carrera (goles, partidos, asistencias…) se leen directo;
 * los demás (victorias, notas A, títulos…) son contadores que solo suben, guardados en [Career.counters].
 *
 * Que sean monótonos importa: una misión mide "cuánto subió esta métrica desde que se asignó".
 */
object Metrics {
    const val TRAININGS = "trainings"
    const val TRAIN_AB = "trainAB"
    const val TRAIN_A = "trainA"
    const val RESTS = "rests"
    const val WINS = "wins"
    const val CLEAN_SHEETS = "cleanSheets"
    const val HAT_TRICKS = "hatTricks"
    const val BIG_RATINGS = "rating8"
    const val CUP_TITLES = "cupTitles"
    const val LEAGUE_TITLES = "leagueTitles"
    const val PROMOTIONS = "promotions"
    const val TRANSFERS = "transfers"
    const val PRESS = "press"
    const val PURCHASES = "purchases"

    // Solo en la historia del DT.
    const val TACTIC_SESSIONS = "tacticSessions"
    const val SIGNINGS = "signings"
    const val YOUTH = "youthPromoted"

    // Salen de la carrera.
    const val GOALS = "goals"
    const val ASSISTS = "assists"
    const val APPS = "apps"
    const val MOTM = "motm"
    const val DAYS = "days"

    fun get(c: Career, key: String): Int = when (key) {
        GOALS -> c.history.sumOf { it.goals } + c.stats.goals
        ASSISTS -> c.history.sumOf { it.assists } + c.stats.assists
        APPS -> c.history.sumOf { it.apps } + c.stats.apps
        MOTM -> c.history.sumOf { it.motm } + c.stats.motm
        DAYS -> c.day
        else -> c.counters[key] ?: 0
    }

    fun bump(c: Career, key: String, n: Int = 1): Career =
        if (n == 0) c else c.copy(counters = c.counters + (key to ((c.counters[key] ?: 0) + n)))
}
