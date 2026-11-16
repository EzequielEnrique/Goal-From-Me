package com.goalfromme.engine

import com.goalfromme.model.Career

/**
 * La personalidad del jugador ante la prensa: cada respuesta suma a su tono ([Tone]) y la forma del heptágono (siete tonos)
 * dice quién eres. El tono que más pesa da una ventaja: algunas en la rueda de prensa y otras cada mes, con el sueldo.
 */
object Personality {
    /** Respuestas necesarias para que se defina una personalidad. */
    const val MIN_ANSWERS = 6

    /** Cada tono, en el orden de los vértices del heptágono. */
    val ORDER = listOf(Tone.HUMILDE, Tone.SINCERO, Tone.GRACIOSO, Tone.POLEMICO, Tone.ARROGANTE, Tone.EVASIVO, Tone.DIPLOMATICO)

    fun record(c: Career, tone: Tone): Career = c.copy(persona = c.persona + (tone.name to (c.persona[tone.name] ?: 0) + 1))

    fun count(c: Career, t: Tone) = c.persona[t.name] ?: 0

    fun total(c: Career) = c.persona.values.sum()

    /** Cuánto pesa cada tono (0..1, el más usado vale 1): es la forma del heptágono. */
    fun shape(c: Career): Map<Tone, Float> {
        val top = ORDER.maxOf { count(c, it) }.coerceAtLeast(1)
        return ORDER.associateWith { count(c, it).toFloat() / top }
    }

    /** El tono que manda (null hasta tener [MIN_ANSWERS] respuestas). Si hay empate gana el más reciente en el orden. */
    fun dominant(c: Career): Tone? {
        if (total(c) < MIN_ANSWERS) return null
        return ORDER.maxByOrNull { count(c, it) }
    }

    fun title(t: Tone): String = when (t) {
        Tone.HUMILDE -> "El humilde"
        Tone.SINCERO -> "El frontal"
        Tone.DIPLOMATICO -> "El político"
        Tone.GRACIOSO -> "El showman"
        Tone.POLEMICO -> "El polémico"
        Tone.ARROGANTE -> "La estrella"
        Tone.EVASIVO -> "El misterioso"
    }

    /** La ventaja de cada personalidad, en una línea. En la historia del DT ([manager]) algunas cambian de destinatario. */
    fun perk(t: Tone, manager: Boolean = false): String = when (t) {
        Tone.HUMILDE -> if (manager) "La gente te banca: la dirigencia confía un poco más en ti cada mes." else "El vestuario te banca: el DT confía un poco más en ti cada mes."
        Tone.SINCERO -> if (manager) "El plantel te cree: su ánimo sube cada mes." else "La gente te cree: tu ánimo sube cada mes."
        Tone.ARROGANTE -> if (manager) "Marca personal: un buen extra con cada sueldo, aunque a la dirigencia no le encanta." else "Marca personal: un buen extra con cada sueldo, aunque al DT no le encanta."
        Tone.DIPLOMATICO -> "Nunca una mala: las respuestas arriesgadas te salen mal menos seguido."
        Tone.GRACIOSO -> "Las marcas te aman: cobras un extra con cada sueldo."
        Tone.POLEMICO -> "Siempre en los titulares: la prensa te da más fama."
        Tone.EVASIVO -> "Nadie te descifra: lo que dices en la prensa casi no te quita confianza."
    }

    // ------------------------------------------------ las ventajas

    /** Lo que llega con el sueldo, una vez por mes. */
    fun monthly(c: Career): Career {
        val wage = c.contract.monthlyWage
        val dt = c.dt
        if (c.isManager && dt != null) return when (dominant(c)) {
            Tone.HUMILDE -> c.copy(dt = dt.copy(boardTrust = (dt.boardTrust + .6f).coerceAtMost(100f)))
            Tone.SINCERO -> c.copy(dt = dt.copy(squad = dt.squad.map { it.copy(morale = (it.morale + 2f).coerceAtMost(100f)) }))
            Tone.GRACIOSO -> c.copy(money = c.money + (wage * .10).toLong())
            Tone.ARROGANTE -> c.copy(money = c.money + (wage * .15).toLong(), dt = dt.copy(boardTrust = (dt.boardTrust - .3f).coerceAtLeast(0f)))
            else -> c
        }
        val p = c.player
        return when (dominant(c)) {
            Tone.HUMILDE -> c.copy(trust = (c.trust + .6f).coerceAtMost(100f))
            Tone.SINCERO -> c.copy(player = p.copy(morale = (p.morale + 3f).coerceAtMost(100f)))
            Tone.GRACIOSO -> c.copy(money = c.money + (wage * .10).toLong())
            Tone.ARROGANTE -> c.copy(money = c.money + (wage * .15).toLong(), trust = (c.trust - .3f).coerceAtLeast(0f))
            else -> c
        }
    }

    /** En la prensa: cuánto se multiplica la chance de que una respuesta arriesgada salga mal. */
    fun backfireMult(c: Career): Float = if (dominant(c) == Tone.DIPLOMATICO) .6f else 1f

    /** En la prensa: cuánto se multiplica la fama que se gana. */
    fun fameMult(c: Career): Float = if (dominant(c) == Tone.POLEMICO) 1.3f else 1f

    /** En la prensa: cuánto se multiplica la confianza que se pierde. */
    fun trustLossMult(c: Career): Float = if (dominant(c) == Tone.EVASIVO) .5f else 1f
}
