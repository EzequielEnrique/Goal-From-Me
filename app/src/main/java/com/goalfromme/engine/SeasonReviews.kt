package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.DiaryKind
import com.goalfromme.model.SeasonReview

/**
 * El resumen de fin de temporada, para las dos historias. No depende de contar días en la pantalla: lo disparan los dos
 * momentos en que el juego de verdad cierra y abre una temporada (`closeSeason` y `startNewSeason` de cada motor). Si
 * cambiaste de club o de liga en el medio, cada club aparece con su fila.
 */
object SeasonReviews {
    /** Al cerrar la tabla: posición en cada club, títulos del año, cómo te fue en las copas y el objetivo del DT. */
    fun draft(c: Career): Career {
        val start = c.day - c.seasonDay
        val rows = (c.history.filter { it.season == c.season } + c.stats).filter { it.clubName.isNotBlank() }
        val titles = c.diary
            .filter { it.day >= start && it.kind == DiaryKind.HITO && (it.title.startsWith("¡Campeón") || it.title == "¡Campeones!") }
            .map { it.title }
            .distinct()
        val cups = c.cups.map { r ->
            r.name to when {
                r.champion -> "¡Campeón!"
                !r.alive && r.stage == r.weeks.lastIndex && r.weeks.size > 1 -> "Subcampeón"
                r.note.isNotBlank() -> r.note
                !r.alive -> "Eliminado"
                else -> r.stageName
            }
        }
        val dt = c.dt
        val review = SeasonReview(
            season = c.season,
            rows = rows,
            titles = titles,
            cups = cups,
            objective = if (c.isManager) dt?.objective.orEmpty() else "",
            objectiveMet = if (c.isManager && dt != null && c.stats.finalPosition > 0) c.stats.finalPosition <= dt.objectiveMaxPos else null,
            clubId = c.clubId,
            retired = c.retired,
            sacked = dt?.sacked == true,
            // Si te retiraste no hay temporada que viene: se muestra ya.
            ready = c.retired,
        )
        return c.copy(seasonReview = review)
    }

    /** Empezó la temporada nueva: ascenso o descenso del club con el que terminaste, y lo que te espera. */
    fun complete(before: Career, after: Career): Career {
        val r = before.seasonReview ?: return after
        if (r.ready || r.season != before.season) return after
        val oldTier = before.clubs.firstOrNull { it.id == r.clubId }?.tier
        val newTier = after.clubs.firstOrNull { it.id == r.clubId }?.tier
        val move = when {
            oldTier == null || newTier == null -> 0
            newTier > oldTier -> 1
            newTier < oldTier -> -1
            else -> 0
        }
        val sacked = after.dt?.sacked == true
        val done = r.copy(
            move = move,
            moveLeague = if (move != 0 && newTier != null) after.tierName(newTier) else "",
            nextClub = if (sacked || after.freeAgent) "" else after.club.name,
            nextLeague = if (sacked || after.freeAgent) "" else after.tierName(after.club.tier),
            nextCups = after.cups.sortedByDescending { it.continental }.map { it.name },
            sacked = sacked,
            retired = after.retired,
            ready = true,
        )
        return after.copy(seasonReview = done)
    }
}
