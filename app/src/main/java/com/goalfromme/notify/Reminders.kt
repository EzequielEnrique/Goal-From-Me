package com.goalfromme.notify

import java.time.LocalTime
import java.time.ZonedDateTime

/** Los dos avisos del juego. Cada uno se activa por separado en Ajustes y viene apagado de fábrica. */
enum class Kind(val tag: String, val channel: String, val notificationId: Int) {
    DAILY("daily", "daily_reward", 1001),
    MISSIONS("missions", "missions", 1002);

    companion object {
        fun of(tag: String?) = entries.firstOrNull { it.tag == tag }
    }
}

/**
 * Lo que sabía el juego la última vez que se cerró: sirve para decidir si un aviso programado todavía tiene sentido
 * cuando llega la hora (si ya cobraste la recompensa de hoy, no se avisa).
 */
class Snapshot(
    /** Día real (días desde 1970) en que se sacó la foto. */
    val day: Int,
    /** Alguna partida guardada tiene la recompensa de [day] sin cobrar. */
    val dailyPending: Boolean,
    /** Misiones de [day] sin cobrar (la mayor cantidad entre las partidas guardadas). */
    val missionsOpen: Int,
)

/** Cuándo y qué se avisa. Es lógica pura (sin Android) para poder probarla. */
object Reminders {
    val DAILY_MORNING: LocalTime = LocalTime.of(10, 0)
    val DAILY_EVENING: LocalTime = LocalTime.of(19, 0)
    val MISSIONS_MIDDAY: LocalTime = LocalTime.of(12, 0)
    val MISSIONS_AFTERNOON: LocalTime = LocalTime.of(17, 0)

    /** Cuántos avisos seguidos se mandan sin que el jugador abra el juego; después se deja de insistir. */
    const val MAX_IGNORED = 3

    /**
     * Próxima hora de un aviso. Si hoy todavía queda algo sin hacer y no pasó la hora del recordatorio, se avisa esta tarde;
     * si no, mañana temprano (cuando hay recompensa y misiones nuevas).
     */
    fun nextTrigger(kind: Kind, now: ZonedDateTime, pending: Boolean): ZonedDateTime {
        val (reminder, tomorrow) = when (kind) {
            Kind.DAILY -> DAILY_EVENING to DAILY_MORNING
            Kind.MISSIONS -> MISSIONS_AFTERNOON to MISSIONS_MIDDAY
        }
        val today = now.toLocalDate()
        if (pending && now.toLocalTime().isBefore(reminder)) return today.atTime(reminder).atZone(now.zone)
        return today.plusDays(1).atTime(tomorrow).atZone(now.zone)
    }

    /** Título y texto (en español: se traducen al idioma del juego al mostrarlos) o null si ya no hay nada que avisar. */
    fun message(kind: Kind, snap: Snapshot?, today: Int): Pair<String, String>? {
        val sameDay = snap != null && snap.day == today
        return when (kind) {
            Kind.DAILY -> {
                if (sameDay && !snap!!.dailyPending) return null
                "¡Tu recompensa diaria te espera!" to "Entra a cobrar tus dólares de hoy. Cada día seguido el premio crece."
            }
            Kind.MISSIONS -> {
                if (sameDay && snap!!.missionsOpen == 0) return null
                if (sameDay) "Te quedan misiones por hacer" to "Complétalas y cobra tus dólares antes de que termine el día."
                else "¡Hay misiones nuevas!" to "Tres misiones te esperan hoy. Cada una paga dólares."
            }
        }
    }
}
