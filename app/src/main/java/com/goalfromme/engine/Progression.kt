package com.goalfromme.engine

import com.goalfromme.model.Attr
import com.goalfromme.model.PlayerState
import com.goalfromme.model.overall
import kotlin.math.pow
import kotlin.random.Random

enum class Activity(
    val label: String,
    val blurb: String,
    val main: Attr?,
    val secondary: Attr?,
    val energyCost: Float,
) {
    FINISHING("Definición", "Remates y mano a mano", Attr.SHOOTING, Attr.COMPOSURE, 14f),
    PASSING("Pase", "Toques y visión de juego", Attr.PASSING, Attr.COMPOSURE, 11f),
    DRIBBLING("Regate", "Conducción y encare", Attr.DRIBBLING, Attr.PACE, 14f),
    SPRINT("Velocidad", "Pasadas y arranques", Attr.PACE, Attr.PHYSICAL, 17f),
    DEFENDING("Marca", "Anticipo y quite", Attr.DEFENDING, Attr.PHYSICAL, 15f),
    GYM("Gimnasio", "Fuerza y resistencia", Attr.PHYSICAL, Attr.PACE, 18f),
    VIDEO("Video y táctica", "Analizar y pensar el juego", Attr.COMPOSURE, Attr.PASSING, 5f),
    REST("Descanso", "Recuperas energía", null, null, 0f),
}

enum class Intensity(val label: String, val gain: Float, val cost: Float, val risk: Float) {
    SUAVE("Suave", .7f, .65f, 0f),
    NORMAL("Normal", 1f, 1f, .4f),
    INTENSA("Intensa", 1.3f, 1.45f, 1f),
}

/** Nota del minijuego de entrenamiento: decide cuánto rinde la sesión. */
enum class Grade(val letter: String, val mult: Float, val label: String) {
    A("A", 1.35f, "Sesión sobresaliente"),
    B("B", 1.1f, "Buena sesión"),
    C("C", .8f, "Sesión discreta"),
    D("D", .5f, "Sesión floja");

    companion object {
        /** `score` va de 0 a 1. */
        fun of(score: Float): Grade = when {
            score >= .8f -> A
            score >= .55f -> B
            score >= .3f -> C
            else -> D
        }
    }
}

data class TrainingOutcome(
    val player: PlayerState,
    val gains: Map<Attr, Float>,
    val injuryDays: Int,
    val note: String,
)

/**
 * Toda la lentitud del juego vive acá. Una sesión mueve décimas de punto, nunca un punto entero:
 * subir la media es cosa de temporadas, no de días. Pero que sea lento no es que sea aburrido: con entrenamiento
 * constante la media sube unos 8 puntos la primera temporada y se nota mes a mes.
 */
object Progression {
    const val BASE_GAIN = 0.36f
    const val SECONDARY_SHARE = 0.3f
    const val REST_ENERGY = 38f
    const val OVERNIGHT_ENERGY = 5f

    fun ageFactor(age: Int): Float = when {
        age <= 20 -> 1f
        age <= 24 -> .85f
        age <= 28 -> .55f
        age <= 31 -> .3f
        else -> .12f
    }

    /** Cuanto más alto el atributo, más cuesta el siguiente punto. */
    fun levelFactor(value: Float): Float = ((100f - value) / 60f).coerceAtLeast(0f).pow(1.4f)

    /** Frena fuerte en los últimos 10 puntos antes del techo oculto del jugador. */
    fun capFactor(value: Float, potential: Float): Float = ((potential - value) / 10f).coerceIn(.03f, 1f)

    /** Repetir lo mismo en la semana rinde cada vez menos. */
    fun freshness(sameThisWeek: Int): Float = when (sameThisWeek) {
        0 -> 1f
        1 -> .85f
        2 -> .65f
        else -> .4f
    }

    fun energyFactor(energy: Float): Float = when {
        energy >= 60f -> 1f
        energy >= 30f -> .7f
        energy >= 15f -> .5f
        else -> .3f
    }

    fun coachFactor(tier: Int): Float = when (tier) {
        0 -> .9f
        1 -> 1f
        2 -> 1.1f
        else -> 1.2f
    }

    fun gainFor(p: PlayerState, a: Attr, share: Float, intensity: Intensity, sameThisWeek: Int, tier: Int): Float =
        BASE_GAIN * share * intensity.gain *
            ageFactor(p.age) *
            levelFactor(p.attr(a)) *
            capFactor(p.attr(a), p.potential) *
            freshness(sameThisWeek) *
            energyFactor(p.energy) *
            coachFactor(tier)

    fun train(
        p: PlayerState,
        activity: Activity,
        intensity: Intensity,
        sameThisWeek: Int,
        tier: Int,
        rng: Random,
        grade: Grade? = null,
        boost: Map<Attr, Float> = emptyMap(),
    ): TrainingOutcome {
        if (activity == Activity.REST) {
            val rested = p.copy(
                energy = (p.energy + REST_ENERGY).coerceAtMost(100f),
                form = (p.form - .8f).coerceAtLeast(10f),
                morale = (p.morale + 1f).coerceAtMost(100f),
            )
            return TrainingOutcome(rested, emptyMap(), 0, "Día tranquilo. El cuerpo lo agradece.")
        }
        val main = activity.main!!
        val second = activity.secondary!!
        val gm = grade?.mult ?: 1f
        val mainGain = gainFor(p, main, 1f, intensity, sameThisWeek, tier) * gm * (boost[main] ?: 1f)
        val secondGain = gainFor(p, second, SECONDARY_SHARE, intensity, sameThisWeek, tier) * gm * (boost[second] ?: 1f)

        val attrs = p.attrs.toMutableMap()
        attrs[main] = (p.attr(main) + mainGain).coerceAtMost(99f)
        attrs[second] = (p.attr(second) + secondGain).coerceAtMost(99f)

        val energy = (p.energy - activity.energyCost * intensity.cost).coerceAtLeast(0f)
        // Forzar cansado es lo que lesiona: el riesgo crece rápido bajo 35 de energía.
        val riskBase = ((38f - energy) / 38f).coerceIn(0f, 1f)
        val risk = riskBase * riskBase * .16f * intensity.risk + .0008f * intensity.risk
        val injury = if (rng.nextFloat() < risk) rng.nextInt(4, 19) else 0

        val note = when {
            injury > 0 -> "Mal paso en la práctica. Te lesionas: $injury días afuera."
            grade == Grade.D -> "Nota D: no estuviste fino. Casi no se notó el trabajo."
            grade == Grade.A && mainGain >= .03f -> "Nota A: ${PRAISE[rng.nextInt(PRAISE.size)]}"
            sameThisWeek >= 3 -> "Ya lo hiciste mucho esta semana. Rindió poco."
            p.energy < 30f -> "Entrenaste sin piernas. Rindió poco y es peligroso."
            mainGain < .03f -> "Cada vez cuesta más mejorar en esto."
            else -> PRAISE[rng.nextInt(PRAISE.size)]
        }
        return TrainingOutcome(
            p.copy(
                attrs = attrs,
                energy = energy,
                form = (p.form + 1.6f * intensity.gain * (if (grade == null) 1f else .5f + gm * .5f)).coerceAtMost(100f),
                injuryDays = injury,
            ),
            mapOf(main to mainGain, second to secondGain),
            injury,
            note,
        )
    }

    /** Jugar también enseña, pero poco y en proporción a los minutos. */
    fun matchExperience(p: PlayerState, minutes: Int, tier: Int): PlayerState {
        if (minutes <= 0) return p
        val share = minutes / 90f
        val attrs = p.attrs.toMutableMap()
        fun bump(a: Attr, amount: Float) {
            val v = p.attr(a)
            val g = amount * share * ageFactor(p.age) * levelFactor(v) * capFactor(v, p.potential) * coachFactor(tier)
            attrs[a] = (v + g).coerceAtMost(99f)
        }
        bump(Attr.COMPOSURE, .18f)
        com.goalfromme.model.OVERALL_WEIGHTS.getValue(p.position).entries
            .sortedByDescending { it.value }
            .take(3)
            .forEach { (a, _) -> bump(a, .09f) }
        return p.copy(attrs = attrs)
    }

    /** Desde los 31 el cuerpo empieza a cobrar: primero piernas, después todo lo demás. */
    fun dailyAging(p: PlayerState): PlayerState {
        val age = p.age
        if (age < 31) return p
        val attrs = p.attrs.toMutableMap()
        val legs = if (age >= 34) .012f else .005f
        val rest = if (age >= 34) .004f else 0f
        for (a in Attr.entries) {
            val decay = if (a == Attr.PACE || a == Attr.PHYSICAL) legs else rest
            if (decay > 0f) attrs[a] = (p.attr(a) - decay).coerceAtLeast(20f)
        }
        return p.copy(attrs = attrs)
    }

    fun grantTraitPoints(p: PlayerState): PlayerState {
        var next = p.nextTraitAt
        var pts = p.traitPoints
        while (p.overall >= next && next <= 85) {
            pts++
            next += 5
        }
        return p.copy(traitPoints = pts, nextTraitAt = next)
    }

    private val PRAISE = listOf(
        "Buena sesión. El preparador asiente.",
        "Se te queda mirando el DT un rato largo.",
        "Hoy salió casi todo.",
        "Trabajo silencioso. Ya se notará.",
        "Te quedas un rato más cuando todos se van.",
        "Un detalle técnico que antes no te salía.",
    )
}
