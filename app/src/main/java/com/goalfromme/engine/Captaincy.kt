package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.DiaryEntry
import com.goalfromme.model.DiaryKind
import com.goalfromme.model.Trait
import com.goalfromme.model.overall

/**
 * La cinta de capitán no se elige: te la da el club cuando te ganas el vestuario. Hace falta experiencia en ese club
 * (partidos jugados), la confianza del DT, algo de edad, nivel a la altura del plantel y buena forma reciente.
 * Vale sólo para el club que te la dio: si te vas (o te prestan), la cinta se queda. Si el DT deja de confiar, te la saca.
 */
object Captaincy {
    class Req(val label: String, val have: String, val need: String, val ok: Boolean)

    const val MIN_AGE = 21
    private const val STRIP_BELOW_TRUST = 25f

    fun isCaptain(c: Career) = c.captainClubId == c.clubId && c.loan == null && !c.freeAgent

    /** Partidos que jugaste con la camiseta del club actual (temporadas cerradas y la que está en curso). */
    fun appsAtClub(c: Career): Int {
        val name = c.club.name
        return c.history.filter { it.clubName == name }.sumOf { it.apps } + if (c.stats.clubName == name) c.stats.apps else 0
    }

    private fun minApps(c: Career) = if (Trait.LIDER in c.player.traits) 24 else 36
    private fun minTrust(c: Career) = if (Trait.LIDER in c.player.traits) 50 else 60
    private fun minForm(c: Career) = 6.4f

    fun requirements(c: Career): List<Req> {
        val apps = appsAtClub(c)
        val recent = c.recentRatings
        val form = if (recent.size >= 3) recent.average().toFloat() else 0f
        val level = c.club.quality.toInt() - 3
        return listOf(
            Req("Partidos en el club", "$apps", "${minApps(c)}", apps >= minApps(c)),
            Req("Confianza del DT", "${c.trust.toInt()}", "${minTrust(c)}", c.trust >= minTrust(c)),
            Req("Edad", "${c.player.age}", "$MIN_AGE", c.player.age >= MIN_AGE),
            Req("Media vs. el plantel", "${c.player.overall}", "$level", c.player.overall >= level),
            Req("Nota de los últimos partidos", if (recent.size >= 3) String.format(java.util.Locale.US, "%.1f", form) else "–", String.format(java.util.Locale.US, "%.1f", minForm(c)), recent.size >= 3 && form >= minForm(c)),
        )
    }

    /** Se mira después de cada partido y al cambiar de temporada: otorga o quita la cinta. */
    fun review(c: Career): Career {
        if (c.retired || c.freeAgent || c.loan != null) return c
        if (isCaptain(c)) {
            if (c.trust >= STRIP_BELOW_TRUST) return c
            return c.copy(captainClubId = -1).diary("Sin la cinta", "El DT ya no confía en ti: ${c.club.name} le dio la cinta a otro.")
        }
        if (requirements(c).all { it.ok }) {
            return c.copy(captainClubId = c.clubId)
                .diary("¡Capitán!", "Tu experiencia, tu nivel y la confianza del DT hicieron que ${c.club.name} te entregue la cinta. El vestuario te aplaude.")
        }
        return c
    }

    private fun Career.diary(title: String, text: String) = copy(diary = diary + DiaryEntry(day, title, text, DiaryKind.HITO))
}
