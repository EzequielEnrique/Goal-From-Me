package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.Contract
import com.goalfromme.model.PlayerState
import com.goalfromme.model.overall
import kotlin.random.Random

/** Qué tan grande es un club: decide cuánto cuesta ganarse el puesto, cuánta fama da y cuánto paga. */
enum class Prestige(val label: String, val trustMul: Float, val fameMul: Float, val wageMul: Float, val blurb: String) {
    CHICO("Club chico", 1.1f, .8f, .8f, "Poca presión y minutos más fáciles, pero te mira poca gente."),
    MEDIANO("Club mediano", 1f, 1f, 1f, "Un plantel parejo: si rindes, juegas."),
    GRANDE("Club grande", .85f, 1.25f, 1.4f, "Plantel exigente. Pagan bien y te hacen conocido."),
    GIGANTE("Gigante", .7f, 1.5f, 1.8f, "Estrellas en cada puesto. Ganarse la camiseta lleva años, pero la fama es enorme.");

    companion object {
        fun ofQuality(q: Float): Prestige = when {
            q >= 72f -> GIGANTE
            q >= 64f -> GRANDE
            q >= 54f -> MEDIANO
            else -> CHICO
        }

        fun of(c: Club): Prestige = when {
            c.tier < 3 -> CHICO
            c.prestige in 0..3 -> entries[c.prestige]
            else -> ofQuality(c.quality)
        }

        /** Marca el prestigio de cada club según su puesto de calidad dentro de su liga (arriba, los gigantes). */
        fun assign(clubs: List<Club>): List<Club> {
            val out = clubs.toMutableList()
            val groups = clubs.indices.groupBy { i ->
                val c = clubs[i]
                when { c.tier == 3 -> "liga"; c.tier == Competitions.GUEST_TIER -> "invitados-" + c.country; else -> "bajas-${c.tier}" }
            }
            for ((key, idx) in groups) {
                if (key.startsWith("bajas")) { idx.forEach { out[it] = clubs[it].copy(prestige = 0) }; continue }
                val ranked = idx.sortedByDescending { clubs[it].quality }
                val n = ranked.size
                ranked.forEachIndexed { r, i ->
                    val p = when {
                        r < maxOf(1, Math.round(n * .1f)) -> 3
                        r < Math.round(n * .3f) -> 2
                        r < Math.round(n * .65f) -> 1
                        else -> 0
                    }
                    out[i] = clubs[i].copy(prestige = p)
                }
            }
            return out
        }
    }
}

object Contracts {
    private fun round10(v: Double): Long = Economy.round10(v)

    fun marketWage(club: Club, ovr: Int, reputation: Float, agent: Boolean): Long = Economy.marketWage(club, ovr, reputation, agent)

    private fun years(p: PlayerState, r: Random): Int = when {
        p.age <= 19 -> r.nextInt(3, 6)
        p.age <= 26 -> r.nextInt(2, 5)
        p.age <= 31 -> r.nextInt(2, 4)
        else -> r.nextInt(1, 3)
    }

    /**
     * Arma un contrato. `renewalOf` es el contrato anterior cuando se renueva: nunca baja el sueldo.
     * `loan` es una cesión: no hay prima y el sueldo lo sigue pagando tu club.
     */
    fun build(c: Career, club: Club, role: String, r: Random, renewalOf: Contract? = null, loan: Boolean = false, midSeason: Boolean = false): Contract {
        val agent = Shop.has(c, "agent")
        var wage = marketWage(club, c.player.overall, c.reputation, agent)
        val raise = 10 + r.nextInt(0, 11)
        if (renewalOf != null) wage = maxOf(wage, round10(renewalOf.monthlyWage * (1.0 + raise / 100.0)))
        val prestige = Prestige.of(club)
        val (apps, rating) = when {
            role.startsWith("Titular") -> 12 to 6.5f
            role.startsWith("Pelearás") -> 8 to 6.3f
            else -> 5 to 6.2f
        }
        val length = years(c.player, r)
        return Contract(
            clubId = club.id,
            monthlyWage = wage,
            // Se firma en el mercado de fin de temporada: el contrato corre desde la próxima. En invierno ya cuenta la actual.
            endSeason = c.season + length - if (midSeason) 1 else 0,
            signingBonus = if (loan) 0 else round10(wage * (if (renewalOf != null) .5 else .75)),
            perAppearance = round10(wage * .05),
            perGoal = round10(wage * .12),
            perAssist = round10(wage * .06),
            releaseClause = round10(wage * (14 + c.player.overall / 4.0)),
            role = role,
            renewMinApps = apps,
            renewMinRating = rating + if (prestige >= Prestige.GRANDE) .1f else 0f,
            renewRaise = raise,
            loanClause = club.tier >= 3 && club.quality >= 54f,
        )
    }

    /** Primer contrato de la carrera. */
    fun initial(club: Club, p: PlayerState, real: Boolean): Contract {
        // Primer contrato: un poco menos que el mercado (todavía nadie te conoce).
        val wage = round10(marketWage(club, p.overall, 0f, false) * .85)
        return Contract(
            clubId = club.id, monthlyWage = wage, endSeason = 3,
            signingBonus = 0, perAppearance = wage / 20, perGoal = wage / 8, perAssist = wage / 16,
            releaseClause = wage * 20, role = "Promesa", renewMinApps = 5, renewMinRating = 6.2f, renewRaise = 15,
            loanClause = real && Prestige.of(club) >= Prestige.MEDIANO,
        )
    }

    /** Lo que se lee al abrir el contrato: título y detalle de cada cláusula. */
    fun clauses(c: Career, k: Contract, isOffer: Boolean = false, midSeason: Boolean = false): List<Pair<String, String>> {
        val club = c.clubById(k.clubId)
        val years = k.endSeason - c.season + if (isOffer && !midSeason) 0 else 1
        fun m(v: Long) = Economy.fmt(v)
        return buildList {
            add("Duración" to "Hasta el final de la temporada ${k.endSeason} (${if (years <= 1) "1 temporada" else "$years temporadas"}${if (isOffer && !midSeason) ", desde la próxima" else " contando la actual"}).")
            add("Sueldo" to "${m(k.monthlyWage)} por mes: 12 pagos por temporada, uno cada mes (una temporada del juego es un año). Son ${m(k.monthlyWage * 12)} por año.")
            if (k.signingBonus > 0) add("Prima por firmar" to "${m(k.signingBonus)} una sola vez, al firmar.")
            add("Primas por partido" to "${m(k.perAppearance)} por partido jugado, ${m(k.perGoal)} por gol y ${m(k.perAssist)} por asistencia.")
            add("Rol prometido" to "${k.role}. El DT decide quién juega según tu nivel: no es una garantía.")
            add("Renovación" to "Si en la última temporada juegas al menos ${k.renewMinApps} partidos con nota media de ${"%.1f".format(java.util.Locale.US, k.renewMinRating)} o más, ${club.name} te ofrece renovar con un aumento de al menos ${k.renewRaise}%.")
            add("Cláusula de rescisión" to "${m(k.releaseClause)}. Es lo que pagaría otro club para llevarte antes de tiempo.")
            add("Cesión" to if (k.loanClause) "El club puede cederte a préstamo a otro equipo si no tienes minutos. Si lo rechazas, pierdes confianza." else "El club no puede cederte a préstamo.")
        }
    }

    /** ¿Cumpliste lo pactado en la temporada que termina? */
    fun metRenewal(c: Career): Boolean =
        c.stats.apps >= c.contract.renewMinApps && c.stats.avgRating >= c.contract.renewMinRating
}
