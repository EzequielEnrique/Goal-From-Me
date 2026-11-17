package com.goalfromme.engine

import com.goalfromme.model.Career

/** Un premio que cae en el momento. [jackpot]: el grande y raro. [why]: por qué cayó ("Gol", "Victoria"...). */
data class BonusDrop(val amount: Long, val jackpot: Boolean, val why: String)

/**
 * Los premios sorpresa: monedas que caen en el momento, a la vista. Casi siempre son chicas y seguidas, y muy de vez en
 * cuando cae una grande. Ese reparto (refuerzo variable: muchas chicas y alguna enorme, en vez de una mediana fija)
 * engancha más que pagar siempre lo mismo.
 *
 * Todo sale de `CareerEngine.dayRng`, así la pantalla puede mostrar el premio en el momento (con la carrera de antes del
 * partido o del entrenamiento) y el motor paga exactamente lo mismo después. Los montos escalan con el sueldo, igual
 * que la recompensa diaria.
 */
object Bonus {
    /** Probabilidad del premio grande. */
    const val JACKPOT_P = .05f

    /** Cuántas veces más que uno chico vale el grande (en promedio). */
    const val JACKPOT_MULT = 9.0

    private fun scale(c: Career) = Economy.priceScale(c.contract.monthlyWage)

    private fun money(c: Career, v: Double) = Economy.round10(v * scale(c)).coerceAtLeast(10L)

    /**
     * Un premio con base [base] (en dólares, antes de escalar). Si [always], siempre cae algo; si no, a veces no cae nada
     * (de ahí la sorpresa). [salt] separa una tirada de otra del mismo día.
     */
    fun roll(c: Career, salt: Long, base: Double, why: String, always: Boolean = false, smallP: Float = .6f): BonusDrop? {
        val rng = CareerEngine.dayRng(c, 0x5EED_B0L xor salt)
        val r = rng.nextFloat()
        val jitter = .5 + rng.nextDouble() * .7
        return when {
            r < JACKPOT_P -> BonusDrop(money(c, base * JACKPOT_MULT * (.8 + rng.nextDouble() * .5)), true, why)
            always || r < JACKPOT_P + smallP -> BonusDrop(money(c, base * jitter), false, why)
            else -> null
        }
    }

    // ------------------------------------------------------------ jugador

    /** El premio del gol o la asistencia número [k] (desde 0) del partido de hoy: un gol o una asistencia siempre pagan algo. */
    fun contribution(c: Career, k: Int, goal: Boolean): BonusDrop =
        roll(c, 1000L + k, 14.0, if (goal) "Gol" else "Asistencia", always = true)!!

    /** Lo que se cobra al terminar el partido según el resultado (puede no caer nada). */
    fun result(c: Career, won: Boolean, drew: Boolean): BonusDrop? = when {
        won -> roll(c, 2000L, 10.0, "Victoria", smallP = .7f)
        drew -> roll(c, 2001L, 6.0, "Empate", smallP = .45f)
        else -> roll(c, 2002L, 5.0, "Por el esfuerzo", smallP = .2f)
    }

    /** Todos los premios de un partido del jugador: uno por gol y asistencia (en el orden en que pasaron) y el del resultado. */
    fun playerMatch(c: Career, rep: MatchReport): List<BonusDrop> {
        if (rep.minutes <= 0 || rep.forfeited) return emptyList()
        val order = rep.contributions.ifEmpty { List(rep.line.goals) { true } + List(rep.line.assists) { false } }
        val drops = order.mapIndexed { k, goal -> contribution(c, k, goal) }
        return drops + listOfNotNull(result(c, rep.myGoals > rep.oppGoals, rep.myGoals == rep.oppGoals))
    }

    /** Un entrenamiento jugado (con minijuego): a veces cae algo chico; muy de vez en cuando, algo grande. */
    fun training(c: Career): BonusDrop? = roll(c, 3000L, 6.0, "Entrenamiento", smallP = .5f)

    // ------------------------------------------------------------ DT

    /** El premio del gol número [k] (desde 0) de tu equipo en el partido de hoy. */
    fun dtGoal(c: Career, k: Int): BonusDrop? = roll(c, 4000L + k, 8.0, "Gol del equipo", smallP = .7f)

    fun dtMatch(c: Career, myGoals: Int, oppGoals: Int, forfeited: Boolean = false): List<BonusDrop> =
        if (forfeited) emptyList() else (0 until myGoals).mapNotNull { dtGoal(c, it) } + listOfNotNull(result(c, myGoals > oppGoals, myGoals == oppGoals))

    /** Un día de entrenamiento del plantel. */
    fun dtPlan(c: Career): BonusDrop? = roll(c, 5000L, 5.0, "Entrenamiento", smallP = .45f)

    fun total(drops: List<BonusDrop>): Long = drops.sumOf { it.amount }
}
