package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.DtPlayer
import com.goalfromme.model.ManagerState

/**
 * La moral del equipo en la historia del DT: el ánimo de todo el plantel en un solo número (0..100). Los titulares pesan
 * el doble que los suplentes, porque son los que más contagian.
 *
 * Qué la mueve: los resultados (más una goleada o una racha), la charla y las decisiones del vestuario, la rueda de prensa
 * y la personalidad del DT. Qué hace: el equipo rinde hasta un 5% más o menos en cancha, y si se sostiene muy alta o
 * muy baja el grupo se une o se parte (cohesión).
 */
object TeamMorale {
    /** Lo que rinde de más (o de menos) el equipo en cancha en los extremos. */
    const val MAX_EFFECT = .05f

    fun of(dt: ManagerState): Float {
        if (dt.squad.isEmpty()) return 50f
        val xi = dt.starters.toSet()
        var w = 0f
        var s = 0f
        for (p in dt.squad) {
            val k = if (p.name in xi) 2f else 1f
            w += k
            s += k * p.morale
        }
        return (s / w).coerceIn(0f, 100f)
    }

    fun of(c: Career): Float = c.dt?.let { of(it) } ?: 50f

    /** La moral de los que salen a la cancha. */
    fun ofXi(players: List<DtPlayer>): Float = if (players.isEmpty()) 50f else players.map { it.morale }.average().toFloat()

    /** Cuánto se multiplica la fuerza del equipo: 0,95 con la moral por el piso, 1 en 50, 1,05 por las nubes. */
    fun factor(morale: Float): Float = 1f + ((morale - 50f) / 50f).coerceIn(-1f, 1f) * MAX_EFFECT

    fun label(m: Float): String = when {
        m >= 80f -> "Por las nubes"
        m >= 62f -> "Buena"
        m >= 45f -> "Normal"
        m >= 30f -> "Baja"
        else -> "Por el piso"
    }

    /** Suma (o resta) [delta] al ánimo de todo el plantel. */
    fun shift(dt: ManagerState, delta: Float): ManagerState =
        if (delta == 0f) dt else dt.copy(squad = dt.squad.map { it.copy(morale = (it.morale + delta).coerceIn(0f, 100f)) })

    /**
     * Lo que pasa además del ánimo de cada uno después de un partido: una goleada (a favor o en contra) y las rachas pegan
     * a todo el grupo. [dt] ya trae el ánimo de cada uno después del partido; [before] es la moral que había antes.
     */
    fun afterMatch(dt: ManagerState, myGoals: Int, oppGoals: Int, before: Float): ManagerState {
        val result = if (myGoals > oppGoals) 'G' else if (myGoals < oppGoals) 'P' else 'E'
        val form = (dt.form + result).takeLast(5)
        var d = dt
        val margin = myGoals - oppGoals
        if (margin >= 3) d = shift(d, 3f)
        if (margin <= -3) d = shift(d, -3f)
        val last3 = form.takeLast(3)
        if (last3 == "GGG") d = shift(d, 2f)
        if (last3 == "PPP") d = shift(d, -2f)
        return d.copy(moraleLast = before, form = form)
    }

    /** Una noche: con la moral muy alta el grupo se une un poco más; muy baja, se parte. */
    fun overnight(dt: ManagerState): ManagerState {
        val m = of(dt)
        return when {
            m >= 75f -> dt.copy(cohesion = (dt.cohesion + .15f).coerceAtMost(100f))
            m < 30f -> dt.copy(cohesion = (dt.cohesion - .15f).coerceAtLeast(0f))
            else -> dt
        }
    }

    /** -1, 0 o 1: cómo viene la moral desde antes del último partido (para la flechita). */
    fun trend(dt: ManagerState): Int {
        if (dt.moraleLast < 0f) return 0
        val d = of(dt) - dt.moraleLast
        return if (d >= 1.5f) 1 else if (d <= -1.5f) -1 else 0
    }
}
