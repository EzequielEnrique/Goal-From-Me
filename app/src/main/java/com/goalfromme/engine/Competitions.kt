package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.world.RealWorld
import com.goalfromme.model.Club
import com.goalfromme.model.ClubStyle
import com.goalfromme.model.CupRun
import com.goalfromme.model.TableRow
import kotlin.random.Random

/**
 * Copas de cada liga real. Formatos (simplificados):
 *  - Copa local: llave de 5 fases a un partido (martes).
 *  - Copa continental: fase de grupos (4 clubes, 6 fechas) y llave a un partido (miércoles; jueves las "segundas" copas).
 *  - Concacaf y Leagues Cup: llave de 4 fases.
 * Si empatas en la llave se define por penales; en el grupo, el empate vale 1 punto.
 */
object Competitions {
    const val GUEST_TIER = 9
    private const val TUE = 1
    private const val WED = 2
    private const val THU = 3

    private val STAGES5 = listOf("Dieciseisavos de final", "Octavos de final", "Cuartos de final", "Semifinal", "Final")
    private val STAGES4 = listOf("Octavos de final", "Cuartos de final", "Semifinal", "Final")
    private val DOMESTIC_WEEKS = listOf(3, 6, 10, 14, 17)
    private val GROUP_WEEKS = listOf(2, 3, 5, 6, 8, 9)
    private val KO_AFTER_GROUP_WEEKS = listOf(11, 13, 15, 17)
    private val KO_ONLY_WEEKS = listOf(4, 8, 12, 16)
    private val LEAGUES_CUP_WEEKS = listOf(5, 9, 13, 16)

    private enum class Kind { DOMESTIC, GROUPS, KNOCKOUT }

    private class Def(
        val id: String,
        val name: String,
        val kind: Kind,
        /** Puestos de liga que clasifican (1 = campeón). Las copas locales las juegan todos. */
        val ranks: IntRange = 1..99,
        /** Ligas (claves de [RealWorld]) de donde salen los rivales de una copa que no es local. */
        val pools: List<String> = emptyList(),
        val dow: Int = WED,
        /** Si ganas esta copa local y no clasificaste a otra continental, juegas esta. */
        val winnerTo: String? = null,
        val everyone: Boolean = false,
    ) {
        val continental get() = kind != Kind.DOMESTIC
    }

    private val UEFA = listOf("EN", "ES", "DE", "IT", "FR", "PT", "NL", "TR", "BE", "SC")
    private val CONMEBOL = listOf("AR", "BR", "CO", "CL", "UY", "EC", "PY", "PE")
    private val CONCACAF = listOf("MX", "US")
    private val AFC = listOf("SA", "JP", "AFC")

    private fun euro(national: String, id: String, cl: IntRange, el: IntRange, ecl: IntRange) = listOf(
        Def(id, national, Kind.DOMESTIC, winnerTo = "UEL"),
        Def("UCL", "UEFA Champions League", Kind.GROUPS, cl, UEFA, WED),
        Def("UEL", "UEFA Europa League", Kind.GROUPS, el, UEFA, THU),
        Def("UECL", "UEFA Conference League", Kind.GROUPS, ecl, UEFA, THU),
    )

    private fun south(national: String?, id: String, lib: IntRange, sud: IntRange, winnerTo: String = "SUDA") = listOfNotNull(
        national?.let { Def(id, it, Kind.DOMESTIC, winnerTo = winnerTo) },
        Def("LIBERT", "Copa Libertadores", Kind.GROUPS, lib, CONMEBOL, WED),
        Def("SUDA", "Copa Sudamericana", Kind.GROUPS, sud, CONMEBOL, THU),
    )

    private val BY_LEAGUE: Map<String, List<Def>> = mapOf(
        "AR" to south("Copa Argentina", "COPA_AR", 1..4, 5..9, winnerTo = "LIBERT"),
        "BR" to south("Copa do Brasil", "COPA_BR", 1..6, 7..12, winnerTo = "LIBERT"),
        "CO" to south("Copa Colombia", "COPA_CO", 1..3, 4..7),
        "CL" to south("Copa Chile", "COPA_CL", 1..3, 4..6),
        "UY" to south("Copa Uruguay", "COPA_UY", 1..3, 4..6),
        "EC" to south("Copa Ecuador", "COPA_EC", 1..3, 4..6),
        "PY" to south("Copa Paraguay", "COPA_PY", 1..3, 4..6),
        "PE" to south(null, "", 1..3, 4..6),
        "EN" to euro("FA Cup", "FA_CUP", 1..4, 5..6, 7..7),
        "ES" to euro("Copa del Rey", "COPA_REY", 1..4, 5..6, 7..7),
        "DE" to euro("DFB-Pokal", "POKAL", 1..4, 5..6, 7..7),
        "IT" to euro("Coppa Italia", "COPPA", 1..4, 5..6, 7..7),
        "FR" to euro("Coupe de France", "COUPE_FR", 1..3, 4..5, 6..6),
        "PT" to euro("Taça de Portugal", "TACA", 1..2, 3..4, 5..5),
        "NL" to euro("KNVB Beker", "KNVB", 1..3, 4..5, 6..6),
        "TR" to euro("Copa de Turquía", "COPA_TR", 1..2, 3..4, 5..5),
        "BE" to euro("Copa de Bélgica", "COPA_BE", 1..2, 3..4, 5..5),
        "SC" to euro("Scottish Cup", "SCOT_CUP", 1..2, 3..3, 4..4),
        "MX" to listOf(
            Def("CONCACAF", "Concacaf Champions Cup", Kind.KNOCKOUT, 1..4, CONCACAF, WED),
            Def("LEAGUES", "Leagues Cup", Kind.KNOCKOUT, 1..99, CONCACAF, THU, everyone = true),
        ),
        "US" to listOf(
            Def("US_OPEN", "U.S. Open Cup", Kind.DOMESTIC, winnerTo = "CONCACAF"),
            Def("CONCACAF", "Concacaf Champions Cup", Kind.KNOCKOUT, 1..4, CONCACAF, WED),
            Def("LEAGUES", "Leagues Cup", Kind.KNOCKOUT, 1..99, CONCACAF, THU, everyone = true),
        ),
        "SA" to listOf(
            Def("COPA_SA", "Copa del Rey de Arabia", Kind.DOMESTIC),
            Def("AFC", "AFC Champions League Elite", Kind.GROUPS, 1..4, AFC, WED),
        ),
        "JP" to listOf(
            Def("EMPEROR", "Copa del Emperador", Kind.DOMESTIC),
            Def("AFC", "AFC Champions League Elite", Kind.GROUPS, 1..3, AFC, WED),
        ),
    )

    /** Una franja de la tabla de primera: los puestos que juegan esa copa. [level] 0 es la copa más importante. */
    data class Zone(val ranks: IntRange, val name: String, val level: Int)

    /** Qué puestos de la primera de esa liga clasifican a cada copa internacional (para pintar la tabla). */
    fun zones(leagueKey: String): List<Zone> =
        BY_LEAGUE[leagueKey].orEmpty().filter { it.continental && !it.everyone }.mapIndexed { i, d -> Zone(d.ranks, d.name, i) }

    /** Competiciones que existen en la liga (para mostrarlas al elegir club). */
    fun namesFor(leagueKey: String): List<String> = BY_LEAGUE[leagueKey].orEmpty().map { it.name }

    private fun poolLeagues(keys: List<String>, own: String) = keys.filter { it != own }.mapNotNull { k ->
        RealWorld.GUEST_POOLS[k] ?: RealWorld.LEAGUES.firstOrNull { it.key == k }
    }

    /** Clubes que solo existen como rivales de copas de otros países: los 12 mejores de cada liga invitada. */
    fun guestClubs(leagueKey: String, startId: Int, rng: Random): List<Club> {
        val defs = BY_LEAGUE[leagueKey].orEmpty().filter { it.continental }
        val keys = defs.flatMap { it.pools }.distinct()
        val out = ArrayList<Club>()
        var id = startId
        for (lg in poolLeagues(keys, leagueKey)) {
            for (rc in lg.clubs.sortedByDescending { it.quality }.take(12)) {
                val tilt = rng.nextFloat() * 2f - 1f
                out += Club(
                    id = id++, name = rc.name, short = rc.short, city = rc.city, stadium = rc.stadium, tier = GUEST_TIER,
                    attack = rc.quality + tilt, defense = rc.quality - tilt,
                    style = rc.style ?: ClubStyle.entries[rng.nextInt(5)],
                    primary = rc.primary, secondary = rc.secondary, seed = rng.nextLong(), country = lg.country,
                )
            }
        }
        return out
    }

    private fun guestPool(c: Career, d: Def, own: String): List<Club> {
        val countries = poolLeagues(d.pools, own).map { it.country }.toSet()
        return c.clubs.filter { it.tier == GUEST_TIER && it.country in countries }.sortedBy { it.quality }
    }

    /** Un rival de cada "banda" de calidad (de los más flojos a los más fuertes). */
    private fun byBands(pool: List<Club>, n: Int, rng: Random, exclude: Set<Int> = emptySet()): List<Int> {
        val p = pool.filter { it.id !in exclude }
        val band = (p.size / n).coerceAtLeast(1)
        return (0 until n).map { i ->
            val lo = (i * band).coerceAtMost(p.size - 1)
            val hi = (if (i == n - 1) p.size else (i + 1) * band).coerceAtLeast(lo + 1)
            p[rng.nextInt(lo, hi)].id
        }
    }

    /**
     * Las copas de la temporada para el club del jugador. `rank` es su puesto en la liga la temporada pasada. La copa
     * local la juega cualquier club de una división real (la Copa Argentina, la FA Cup… también son del ascenso); las
     * continentales, solo los de primera, y no a préstamo.
     */
    fun setup(c: Career, rank: Int, rng: Random): List<CupRun> {
        val key = c.realWorld ?: return emptyList()
        val club = c.club
        if (club.tier !in 0..3 || club.country.isEmpty()) return emptyList()
        val top = club.tier == 3 && c.loan == null
        val defs = BY_LEAGUE[key].orEmpty().filter { top || it.kind == Kind.DOMESTIC }
        val real = c.clubs.filter { it.tier == 3 && it.id != club.id }
        // Los rivales de las primeras rondas: la segunda división real (y la propia, si el club es de más abajo).
        val lower = c.clubs.filter { (it.tier == 2 || it.tier == club.tier) && it.tier < 3 && it.id != club.id }
        val wonLast = c.cups.filter { it.champion }.map { it.id }.toSet()

        val chosen = defs.filter { d -> d.continental && (d.everyone || rank in d.ranks) }.toMutableList()
        // El campeón de la copa local se clasifica a otra copa si no estaba en una continental.
        if (chosen.none { it.kind == Kind.GROUPS }) {
            defs.firstOrNull { it.kind == Kind.DOMESTIC && it.id in wonLast && it.winnerTo != null }?.winnerTo?.let { to ->
                defs.firstOrNull { it.id == to }?.let { if (it !in chosen) chosen += it }
            }
        }
        val out = mutableListOf<CupRun>()
        for (d in defs) {
            if (d.kind != Kind.DOMESTIC && d !in chosen) continue
            when (d.kind) {
                Kind.DOMESTIC -> {
                    if (lower.isEmpty() || real.size < 5) continue
                    val used = mutableSetOf<Int>()
                    fun pick(from: List<Club>): Int {
                        val f = from.filter { it.id !in used }.ifEmpty { from }
                        return f.random(rng).id.also { used += it }
                    }
                    val opps = listOf(
                        pick(lower), if (rng.nextBoolean()) pick(lower) else pick(real), pick(real), pick(real),
                        pick(real.sortedByDescending { it.quality }.take(6)),
                    )
                    out += CupRun(d.id, d.name, false, TUE, DOMESTIC_WEEKS, STAGES5, opps, List(5) { rng.nextBoolean() })
                }
                Kind.KNOCKOUT -> {
                    val pool = guestPool(c, d, key)
                    if (pool.size < 4) continue
                    val weeks = if (d.id == "LEAGUES") LEAGUES_CUP_WEEKS else KO_ONLY_WEEKS
                    out += CupRun(d.id, d.name, true, d.dow, weeks, STAGES4, byBands(pool, 4, rng), List(4) { rng.nextBoolean() })
                }
                Kind.GROUPS -> {
                    val pool = guestPool(c, d, key)
                    if (pool.size < 8) continue
                    val rivals = byBands(pool, 3, rng)
                    val homes1 = listOf(true, false, true).let { if (rng.nextBoolean()) it else it.map { h -> !h } }
                    val stages = (1..6).map { "Fase de grupos · fecha $it" } + STAGES4
                    out += CupRun(
                        d.id, d.name, true, d.dow, GROUP_WEEKS + KO_AFTER_GROUP_WEEKS, stages,
                        opps = rivals + rivals + listOf(-1, -1, -1, -1),
                        homes = homes1 + homes1.map { !it } + List(4) { rng.nextBoolean() },
                        groupMatches = 6,
                        group = listOf(club.id) + rivals,
                        table = (listOf(club.id) + rivals).map { TableRow(it) },
                        pool = pool.map { it.id },
                    )
                }
            }
        }
        return out
    }

    /** Sortea los cuatro cruces de la llave después del grupo (de menor a mayor calidad). */
    fun drawKnockout(c: Career, run: CupRun, rng: Random): List<Int> {
        val pool = run.pool.mapNotNull { id -> c.clubs.firstOrNull { it.id == id } }.sortedBy { it.quality }
        return byBands(pool, 4, rng, exclude = run.group.toSet())
    }

    /** Puesto estimado por nivel (para la primera temporada, antes de que haya una tabla). */
    fun rankByQuality(c: Career): Int =
        c.clubs.filter { it.tier == 3 }.sortedByDescending { it.quality }.indexOfFirst { it.id == c.clubId } + 1
}
