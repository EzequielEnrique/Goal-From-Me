package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.world.RealSquads
import com.goalfromme.model.Club
import com.goalfromme.model.DiaryEntry
import com.goalfromme.model.DiaryKind
import com.goalfromme.model.SquadMember
import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

/**
 * El mercado de los demás: al empezar cada temporada los planteles reales cambian solos. Los jugadores envejecen y
 * suben o bajan de nivel, los veteranos se retiran, se hacen pases entre clubes (de la misma liga y de las divisiones
 * de abajo), algunos jóvenes salen cedidos por un año y vuelven, y las canteras suben pibes nuevos para tapar los huecos.
 */
object SquadMarket {
    /** Un movimiento que vale la pena contar. */
    class Move(val player: SquadMember, val from: Club, val to: Club?, val kind: Kind) {
        enum class Kind { TRANSFER, LOAN, RETIRED }
    }

    private const val MIN_LINES_GK = 2
    private const val MAX_SQUAD = 30
    private val MIN_BY_LINE = intArrayOf(MIN_LINES_GK, 7, 7, 5)

    /** Cuánto cambia el nivel de un jugador en un año según su edad. */
    private fun drift(age: Int, rng: Random): Float {
        val base = when {
            age <= 21 -> 2.2f
            age <= 24 -> 1.2f
            age <= 28 -> .2f
            age <= 31 -> -.6f
            age <= 34 -> -1.6f
            else -> -2.6f
        }
        return base + (rng.nextFloat() - .5f) * 2.4f
    }

    private fun retires(m: SquadMember, rng: Random): Boolean {
        val limit = if (m.line == 0) m.age - 2 else m.age   // los arqueros duran más
        val p = when {
            limit >= 40 -> 1.0
            limit >= 36 -> .45 + (limit - 36) * .15
            limit >= 34 -> .12 + (limit - 34) * .12
            else -> 0.0
        }
        // El que sigue siendo muy bueno aguanta un año más.
        val keeps = if (m.skill >= 70f) .6 else 1.0
        return rng.nextDouble() < p * keeps
    }

    /**
     * Pasa un año a todos los planteles con datos y devuelve la carrera con los cambios y una nota en el diario.
     * [keep]: un club que no se toca (el que maneja el DT: su plantel lo lleva `DtEngine`).
     */
    fun offseason(c0: Career, rng: Random, keep: Int = -1): Career {
        val c = ensureSquads(c0, keep)
        if (c.clubs.none { it.squad.isNotEmpty() && it.id != keep }) return c
        val squads: MutableMap<Int, MutableList<SquadMember>> =
            c.clubs.filter { it.squad.isNotEmpty() && it.id != keep }.associate { it.id to it.squad.toMutableList() }.toMutableMap()
        val byId = c.clubs.associateBy { it.id }
        val news = ArrayList<Move>()

        // 1) Vuelven los cedidos.
        for ((id, list) in squads.entries.toList()) {
            val back = list.filter { it.loanOf >= 0 }
            if (back.isEmpty()) continue
            list.removeAll(back.toSet())
            for (m in back) {
                val owner = squads[m.loanOf]
                (owner ?: list).add(m.copy(loanOf = -1))
            }
            @Suppress("UNUSED_VARIABLE") val unused = id
        }

        // 2) Un año más: edad, nivel y retiros.
        for ((id, list) in squads) {
            val club = byId.getValue(id)
            val it = list.listIterator()
            while (it.hasNext()) {
                val m = it.next()
                val aged = m.copy(age = m.age + 1)
                if (retires(aged, rng)) {
                    it.remove()
                    if (aged.skill >= club.quality + 3f && aged.age >= 34) news += Move(aged, club, null, Move.Kind.RETIRED)
                } else {
                    it.set(aged.copy(skill = (aged.skill + drift(aged.age, rng)).coerceIn(25f, 94f)))
                }
            }
        }

        // 3) Pases entre clubes, dentro de cada país (y de cada tipo de club: liga o invitados).
        val groups = c.clubs.filter { it.id in squads }.groupBy { it.country to (it.tier == Competitions.GUEST_TIER) }
        for ((_, clubs) in groups) {
            if (clubs.size < 2) continue
            for (club in clubs) {
                val list = squads.getValue(club.id)
                val n = (list.size * (.06f + rng.nextFloat() * .08f)).toInt()
                val candidates = list.filter { it.loanOf < 0 && it.age in 19..33 }.shuffled(rng).take(n)
                for (m in candidates) {
                    val dest = pickDestination(club, m, clubs, rng) ?: continue
                    if (squads.getValue(dest.id).any { RealSquads.fold(it.name) == RealSquads.fold(m.name) }) continue
                    if (squads.getValue(club.id).count { it.line == m.line } <= MIN_BY_LINE[m.line] - 1) continue
                    squads.getValue(club.id).remove(m)
                    squads.getValue(dest.id).add(m)
                    news += Move(m, club, dest, Move.Kind.TRANSFER)
                }
            }
        }

        // 4) Cesiones de jóvenes con pocos minutos, a clubes del mismo nivel o más abajo.
        for ((_, clubs) in groups) {
            if (clubs.size < 2) continue
            for (club in clubs) {
                val list = squads.getValue(club.id)
                val median = list.map { it.skill }.sorted().getOrElse(list.size / 2) { club.quality }
                val loanees = list.filter { it.loanOf < 0 && it.age <= 23 && it.skill < median - 2f && it.line != 0 }.shuffled(rng).take(1 + rng.nextInt(2))
                for (m in loanees) {
                    val hosts = clubs.filter { it.id != club.id && it.quality <= club.quality + 1f }
                    val host = hosts.randomOrNull(rng) ?: continue
                    if (squads.getValue(host.id).any { RealSquads.fold(it.name) == RealSquads.fold(m.name) }) continue
                    list.remove(m)
                    squads.getValue(host.id).add(m.copy(loanOf = club.id))
                    news += Move(m, club, host, Move.Kind.LOAN)
                }
            }
        }

        // 5) Las canteras tapan huecos y se recortan los planteles que se pasaron.
        // Los nombres de los juveniles no repiten ninguno del mundo (si no, aparecen "el mismo jugador" en dos clubes).
        val used = squads.values.flatMap { l -> l.map { RealSquads.fold(it.name) } }.toMutableSet()
        for ((id, list) in squads) {
            val club = byId.getValue(id)
            for (line in 0..3) {
                var missing = MIN_BY_LINE[line] - list.count { it.line == line }
                while (missing-- > 0) list += youth(club, line, used, rng)
            }
            while (list.size < 22) list += youth(club, 1 + rng.nextInt(3), used, rng)
            while (list.size > MAX_SQUAD) {
                val drop = list.filter { it.loanOf < 0 && list.count { x -> x.line == it.line } > MIN_BY_LINE[it.line] }.minByOrNull { it.skill - (if (it.age <= 21) 4f else 0f) } ?: break
                list.remove(drop)
            }
        }

        val newClubs = c.clubs.map { club -> squads[club.id]?.let { club.copy(squad = it.toList()) } ?: club }
        return report(c.copy(clubs = newClubs), news)
    }

    /**
     * Los clubes inventados no tienen plantel guardado (sus jugadores salen de `Roster`, siempre los mismos). Para que
     * también se muevan en el mercado y salgan en el diario, se guarda su plantel la primera vez: mismos nombres, con edad.
     * Si un nombre ya lo usa otro jugador de cualquier club, se le da otro (un jugador no puede estar en dos clubes).
     */
    internal fun ensureSquads(c: Career, keep: Int = -1): Career {
        if (c.clubs.none { it.id != keep && it.tier in 0..3 && it.squad.size < 14 }) return c
        val used = c.clubs.flatMap { cl -> cl.squad.map { RealSquads.fold(it.name) } }.toMutableSet()
        return c.copy(clubs = c.clubs.map { club ->
            if (club.id == keep || club.tier !in 0..3 || club.squad.size >= 14) return@map club
            val r = Random(club.seed xor 0x5A9L)
            club.copy(squad = Roster.of(club).map { n ->
                val age = 18 + r.nextInt(16)
                if (used.add(RealSquads.fold(n.name))) return@map SquadMember(n.name, n.short, n.line, age, n.skill)
                val name = freshName(club.country, used, r)
                SquadMember(name, name.substringAfterLast(' '), n.line, age, n.skill)
            })
        })
    }

    /**
     * El mercado de invierno (a mitad de temporada): pocos pases y algunos préstamos entre los demás clubes. [keep]: tu
     * club, que no se toca (lo manejas tú o es donde juegas). Nadie envejece ni se retira.
     */
    fun winter(c0: Career, rng: Random, keep: Int): Career {
        val c = ensureSquads(c0, keep)
        val squads: MutableMap<Int, MutableList<SquadMember>> =
            c.clubs.filter { it.squad.isNotEmpty() && it.id != keep }.associate { it.id to it.squad.toMutableList() }.toMutableMap()
        if (squads.size < 2) return c
        val news = ArrayList<Move>()
        val groups = c.clubs.filter { it.id in squads }.groupBy { it.country to (it.tier == Competitions.GUEST_TIER) }
        for ((_, clubs) in groups) {
            if (clubs.size < 2) continue
            for (club in clubs) {
                val list = squads.getValue(club.id)
                if (rng.nextFloat() < .55f) {
                    val m = list.filter { it.loanOf < 0 && it.age in 19..32 }.randomOrNull(rng)
                    val dest = m?.let { pickDestination(club, it, clubs, rng) }
                    if (m != null && dest != null && squads.getValue(dest.id).none { RealSquads.fold(it.name) == RealSquads.fold(m.name) } &&
                        list.count { it.line == m.line } > MIN_BY_LINE[m.line]
                    ) {
                        list.remove(m)
                        squads.getValue(dest.id).add(m)
                        news += Move(m, club, dest, Move.Kind.TRANSFER)
                    }
                }
                if (rng.nextFloat() < .3f) {
                    val median = list.map { it.skill }.sorted().getOrElse(list.size / 2) { club.quality }
                    val m = list.filter { it.loanOf < 0 && it.age <= 22 && it.skill < median - 2f && it.line != 0 }.randomOrNull(rng)
                    val host = clubs.filter { it.id != club.id && it.quality <= club.quality + 1f }.randomOrNull(rng)
                    if (m != null && host != null && squads.getValue(host.id).none { RealSquads.fold(it.name) == RealSquads.fold(m.name) }) {
                        list.remove(m)
                        squads.getValue(host.id).add(m.copy(loanOf = club.id))
                        news += Move(m, club, host, Move.Kind.LOAN)
                    }
                }
            }
        }
        val newClubs = c.clubs.map { club -> squads[club.id]?.let { club.copy(squad = it.toList()) } ?: club }
        return WorldNews.market(c.copy(clubs = newClubs), news, winter = true)
    }

    /** Un club destino: los de nivel parecido al del jugador, con preferencia por los de la misma división. */
    private fun pickDestination(from: Club, m: SquadMember, clubs: List<Club>, rng: Random): Club? {
        val options = clubs.filter { it.id != from.id }
        val weights = options.map { d ->
            val fit = exp(-(((d.quality - m.skill) / 7f) * ((d.quality - m.skill) / 7f)).toDouble())
            val tierPenalty = when (abs(d.tier - from.tier)) { 0 -> 1.0; 1 -> .55; else -> .2 }
            fit * tierPenalty + 1e-6
        }
        val total = weights.sum()
        var t = rng.nextDouble() * total
        for ((i, w) in weights.withIndex()) {
            t -= w
            if (t <= 0) return options[i]
        }
        return options.lastOrNull()
    }

    /**
     * Un nombre que no está en [used] (y lo agrega). Primero con los nombres del país; si están casi todos tomados (pasa
     * con muchos planteles inventados de un mismo país), con los generales y, al final, con dos apellidos.
     */
    internal fun freshName(country: String, used: MutableSet<String>, rng: Random): String {
        val firsts = Names.firstFor(country)
        val lasts = Names.lastFor(country)
        repeat(30) {
            val name = "${firsts[rng.nextInt(firsts.size)]} ${lasts[rng.nextInt(lasts.size)]}"
            if (used.add(RealSquads.fold(name))) return name
        }
        repeat(30) {
            val name = "${Names.FIRST[rng.nextInt(Names.FIRST.size)]} ${Names.LAST[rng.nextInt(Names.LAST.size)]}"
            if (used.add(RealSquads.fold(name))) return name
        }
        while (true) {
            val name = "${firsts[rng.nextInt(firsts.size)]} ${lasts[rng.nextInt(lasts.size)]} ${lasts[rng.nextInt(lasts.size)]}"
            if (used.add(RealSquads.fold(name))) return name
        }
    }

    private fun youth(club: Club, line: Int, used: MutableSet<String>, rng: Random): SquadMember {
        val name = freshName(club.country, used, rng)
        val base = if (line >= 3) club.attack else if (line == 2) club.quality else club.defense
        return SquadMember(name, name.substringAfterLast(' '), line, 17 + rng.nextInt(3), (base - 9f + rng.nextFloat() * 5f).coerceIn(25f, 94f))
    }

    /** Una nota en el diario con lo más llamativo: lo de tu club y lo de tu liga. */
    private fun report(c0: Career, news: List<Move>): Career {
        if (news.isEmpty()) return c0
        val c = WorldNews.market(c0, news, winter = false)
        val mine = c.clubId
        val leagueIds = c.league.clubIds.toSet()
        fun inMyLeague(m: Move) = m.from.id in leagueIds || (m.to?.id in leagueIds)
        val lines = ArrayList<String>()
        news.filter { it.from.id == mine || it.to?.id == mine }.sortedByDescending { it.player.skill }.take(3).forEach { lines += describe(it, true) }
        news.filter { inMyLeague(it) && it.from.id != mine && it.to?.id != mine && it.kind != Move.Kind.LOAN }
            .sortedByDescending { it.player.skill }.take(3).forEach { lines += describe(it, false) }
        val transfers = news.count { it.kind == Move.Kind.TRANSFER }
        val loans = news.count { it.kind == Move.Kind.LOAN }
        val retired = news.count { it.kind == Move.Kind.RETIRED }
        if (lines.isEmpty() && transfers + loans + retired == 0) return c
        val text = buildString {
            if (lines.isNotEmpty()) append(lines.joinToString(" ")).append(' ')
            append("En total hubo $transfers pases, $loans cesiones y ${retired} retiros destacados entre todos los clubes.")
        }
        return c.copy(diary = c.diary + DiaryEntry(c.day, "Mercado de pases", text, DiaryKind.MERCADO))
    }

    private fun describe(m: Move, mine: Boolean): String = when (m.kind) {
        Move.Kind.TRANSFER -> "${m.player.name} deja ${m.from.name} y firma con ${m.to!!.name}."
        Move.Kind.LOAN -> "${m.player.name} sale cedido de ${m.from.name} a ${m.to!!.name}."
        Move.Kind.RETIRED -> "${m.player.name} se retira del fútbol" + if (mine) " con la camiseta de ${m.from.name}." else "."
    }
}
