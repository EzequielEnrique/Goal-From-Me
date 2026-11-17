package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Tactics
import com.goalfromme.scene.SceneResult
import kotlinx.serialization.Serializable

/**
 * Una cosa que hizo la persona durante el partido, con el minuto (en "ticks" del motor) en que la hizo. Los motores de
 * partido son deterministas: con la misma carrera, los mismos ticks y estos pasos en el mismo orden, el partido queda
 * exactamente igual. Así se puede retomar un partido después de cerrar el juego sin guardar todo el motor.
 */
@Serializable
data class MatchStep(
    /** Cuántos ticks se habían jugado cuando se hizo. */
    val at: Int,
    /** SCENE (jugada del jugador), DECIDE, TACTICS, SUBS, TALK (cosas del DT). */
    val kind: String,
    val scene: SceneResult? = null,
    val index: Int = 0,
    val tactics: Tactics? = null,
    val subs: List<Pair<String, String>> = emptyList(),
    val talk: TalkKind? = null,
    /** En un TACTICS con pizarra: el orden de los jugadores de campo (cada uno va a la posición de [tactics] con su índice). */
    val order: List<String> = emptyList(),
) {
    companion object {
        const val SCENE = "SCENE"
        const val DECIDE = "DECIDE"
        const val TACTICS = "TACTICS"
        const val SUBS = "SUBS"
        const val TALK = "TALK"
    }
}

/**
 * Un partido a medias: a qué carrera y a qué día pertenece, cuántos ticks se jugaron y qué hizo la persona. Además lleva
 * el marcador y el reloj para mostrarlos sin tener que rearmar el partido.
 */
@Serializable
data class LiveMatch(
    val seed: Long,
    val day: Int,
    val mode: CareerMode,
    val ticks: Int,
    val steps: List<MatchStep>,
    val oppId: Int,
    val clock: String,
    val myGoals: Int,
    val oppGoals: Int,
    /** El relato como se veía (de lo más nuevo a lo más viejo). */
    val feed: List<FeedItem> = emptyList(),
    /** Lo que va al resumen: las jugadas del jugador o lo que hizo el DT. */
    val plays: List<MyPlay> = emptyList(),
    val events: List<FeedItem> = emptyList(),
    /** La charla del entretiempo, si se cerró el juego en el vestuario. */
    val halftime: String? = null,
)

/** Lo que queda pendiente en pantalla al retomar: una jugada a medio jugar o el vestuario del entretiempo. */
class MatchResume(val occasion: com.goalfromme.scene.SceneSpec? = null, val halftime: String? = null)

object LiveMatches {
    /** ¿Este partido guardado es de esta carrera y de hoy? Si la carrera avanzó (o es otra), ya no sirve. */
    fun belongsTo(m: LiveMatch, c: Career): Boolean = m.seed == c.seed && m.day == c.day && m.mode == c.mode && !c.retired

    fun of(c: Career, e: MatchEngine) =
        LiveMatch(c.seed, c.day, c.mode, e.ticks, e.journal(), e.opp.id, e.clock, e.myGoals, e.oppGoals, feed = e.feed.toList(), plays = e.plays.toList(), halftime = e.halftimeNote)

    fun of(c: Career, e: DtMatchEngine) =
        LiveMatch(c.seed, c.day, c.mode, e.ticks, e.journal(), e.opp.id, e.clock, e.myGoals, e.oppGoals, feed = e.feed.toList(), events = e.events.toList())

    /** Rearma el partido del jugador hasta donde quedó. */
    fun rebuild(c: Career, m: LiveMatch): MatchEngine = MatchEngine(c, CareerEngine.scriptToday(c)).also {
        it.replay(m.ticks, m.steps)
        it.restoreText(m.feed, m.plays, m.halftime)
    }

    /** Rearma el partido del DT hasta donde quedó. */
    fun rebuildDt(c: Career, m: LiveMatch): DtMatchEngine =
        DtMatchEngine(DtEngine.ensureEleven(c), DtEngine.scriptToday(c)).also {
            it.replay(m.ticks, m.steps)
            it.restoreText(m.feed, m.events)
        }

    /** El resultado que queda cuando se abandona un partido: se pierde 3-0 (o por más, si ya ibas perdiendo por más). */
    fun forfeitScore(oppGoals: Int): Pair<Int, Int> = 0 to maxOf(3, oppGoals)
}
