package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.CupRun
import kotlin.random.Random

/**
 * Copas de cada liga real. Formato simplificado: llave de 4 fases (octavos, cuartos, semifinal y final), un partido
 * por fase, miércoles. Si empatas se define por penales. Las continentales se clasifican según la posición de liga.
 */
object Competitions {
    const val GUEST_TIER = 9
    private val STAGES = listOf("Octavos de final", "Cuartos de final", "Semifinal", "Final")
    private val DOMESTIC_WEEKS = listOf(3, 7, 11, 15)
    private val CONTINENTAL_WEEKS = listOf(4, 8, 12, 16)

    private class Def(
        val id: String,
        val name: String,
        val continental: Boolean,
        /** Puestos de liga que clasifican (1 = campeón). Las copas locales las juegan todos. */
        val ranks: IntRange = 1..99,
        /** Ligas (o grupos de invitados) de donde salen los rivales de una copa continental. */
        val pools: List<String> = emptyList(),
    )

    private val UEFA = listOf("EN", "ES", "DE", "IT", "FR", "PT")
    private val CONMEBOL = listOf("AR", "BR")

    private fun euro(national: String, nationalId: String, cl: IntRange, el: IntRange) = listOf(
        Def(nationalId, national, false),
        Def("UCL", "UEFA Champions League", true, cl, UEFA),
        Def("UEL", "UEFA Europa League", true, el, UEFA),
    )

    private val BY_LEAGUE: Map<String, List<Def>> = mapOf(
        "AR" to listOf(
            Def("COPA_AR", "Copa Argentina", false),
            Def("LIBERT", "Copa Libertadores", true, 1..4, CONMEBOL),
            Def("SUDA", "Copa Sudamericana", true, 5..8, CONMEBOL),
        ),
        "BR" to listOf(
            Def("COPA_BR", "Copa do Brasil", false),
            Def("LIBERT", "Copa Libertadores", true, 1..6, CONMEBOL),
            Def("SUDA", "Copa Sudamericana", true, 7..12, CONMEBOL),
        ),
        "EN" to euro("FA Cup", "FA_CUP", 1..4, 5..6),
        "ES" to euro("Copa del Rey", "COPA_REY", 1..4, 5..6),
        "DE" to euro("DFB-Pokal", "POKAL", 1..4, 5..6),
        "IT" to euro("Coppa Italia", "COPPA", 1..4, 5..6),
        "FR" to euro("Coupe de France", "COUPE_FR", 1..3, 4..5),
        "PT" to euro("Taça de Portugal", "TACA", 1..2, 3..4),
        "MX" to listOf(Def("CONCACAF", "Concacaf Champions Cup", true, 1..4, listOf("MLS"))),
        "SA" to listOf(
            Def("COPA_SA", "Copa del Rey de Arabia", false),
            Def("AFC", "AFC Champions League Elite", true, 1..4, listOf("AFC")),
        ),
    )

    /** Competiciones que existen en la liga (para mostrarlas al elegir club). */
    fun namesFor(leagueKey: String): List<String> = BY_LEAGUE[leagueKey].orEmpty().map { it.name }

    /** Clubes que solo existen como rivales de copas continentales (liga real con rivales de fuera). */
    fun guestClubs(leagueKey: String, startId: Int, rng: Random): List<Club> {
        val defs = BY_LEAGUE[leagueKey].orEmpty().filter { it.continental }
        val keys = defs.flatMap { it.pools }.distinct().filter { it != leagueKey }
        val out = ArrayList<Club>()
        var id = startId
        for (k in keys) {
            val lg = (RealWorld.GUEST_POOLS[k] ?: RealWorld.LEAGUES.firstOrNull { it.key == k }) ?: continue
            for (rc in lg.clubs) {
                val tilt = rng.nextFloat() * 2f - 1f
                out += Club(
                    id = id++, name = rc.name, short = rc.short, city = rc.city, stadium = rc.stadium, tier = GUEST_TIER,
                    attack = rc.quality + tilt, defense = rc.quality - tilt,
                    style = rc.style ?: com.goalfromme.model.ClubStyle.entries[rng.nextInt(5)],
                    primary = rc.primary, secondary = rc.secondary, seed = rng.nextLong(), country = lg.country,
                )
            }
        }
        return out
    }

    /** Las copas de la temporada para el club del jugador. `rank` es su puesto en la liga la temporada pasada. */
    fun setup(c: Career, rank: Int, rng: Random): List<CupRun> {
        val key = c.realWorld ?: return emptyList()
        val club = c.club
        if (club.tier != 3 || c.loan != null) return emptyList()
        val real = c.clubs.filter { it.tier == 3 && it.id != club.id }
        val lower = c.clubs.filter { it.tier == 2 }
        val out = mutableListOf<CupRun>()
        for (d in BY_LEAGUE[key].orEmpty()) {
            if (d.continental && rank !in d.ranks) continue
            val opps: List<Int> = if (d.continental) {
                val countries = d.pools.flatMap { k ->
                    val lg = RealWorld.GUEST_POOLS[k] ?: RealWorld.LEAGUES.firstOrNull { it.key == k }
                    listOfNotNull(lg?.country)
                }.toSet()
                val pool = c.clubs.filter { it.tier == GUEST_TIER && it.country in countries }.sortedBy { it.quality }
                if (pool.size < 4) continue
                val band = pool.size / 4
                (0 until 4).map { i ->
                    val lo = i * band
                    val hi = if (i == 3) pool.size else (i + 1) * band
                    pool[rng.nextInt(lo, hi.coerceAtLeast(lo + 1))].id
                }
            } else {
                if (lower.isEmpty() || real.size < 4) continue
                val used = mutableSetOf<Int>()
                val first = lower.random(rng).id
                fun pick(from: List<Club>): Int {
                    val c2 = from.filter { it.id !in used }.ifEmpty { from }
                    return c2.random(rng).id.also { used += it }
                }
                listOf(first, pick(real), pick(real), pick(real.sortedByDescending { it.quality }.take(6)))
            }
            out += CupRun(
                id = d.id, name = d.name, continental = d.continental,
                weeks = if (d.continental) CONTINENTAL_WEEKS else DOMESTIC_WEEKS,
                stages = STAGES, opps = opps, homes = List(4) { rng.nextBoolean() },
            )
        }
        return out
    }

    /** Puesto estimado por nivel (para la primera temporada, antes de que haya una tabla). */
    fun rankByQuality(c: Career): Int =
        c.clubs.filter { it.tier == 3 }.sortedByDescending { it.quality }.indexOfFirst { it.id == c.clubId } + 1
}
