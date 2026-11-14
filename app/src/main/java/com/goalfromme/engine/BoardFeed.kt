package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.Club

/**
 * Lo que el tablero del partido (`ui/match/Board.kt`) necesita saber de un partido en curso, sea el de la historia del
 * jugador ([MatchEngine]) o el de la historia del DT ([DtMatchEngine]). El tablero solo acompaña: no decide nada.
 */
interface BoardFeed {
    val career: Career
    val my: Club
    val opp: Club
    val myGoals: Int
    val oppGoals: Int
    /** Territorio de la pelota: 0 pegada al arco rival, 1 pegada al tuyo. */
    val ballY: Float
    /** Tu personaje está en la cancha (solo en la historia del jugador; el DT mira desde el banco). */
    val onPitch: Boolean
}
