package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.DtPlayer
import com.goalfromme.model.NewsLine
import com.goalfromme.model.Trophy
import kotlin.random.Random

/**
 * La prensa del juego para el DT: titulares cortos que escribe el propio juego con lo que pasa (resultados, fichajes,
 * rumores, títulos, la dirigencia). No usa Internet: eso es `data/NewsFeed`. Las notas se guardan en
 * `ManagerState.news` (las últimas [MAX]) y se muestran en HOY.
 */
object DtNews {
    const val MAX = 40

    private val OUTLETS = listOf("Diario Deportivo", "Radio Pampa", "El Tablón Digital", "Fútbol al Día", "Mundo Pelota", "Sportcast", "La Cancha FM", "Canal 7 Deportes")

    private fun rng(c: Career, salt: Long) = Random(c.seed xor (c.day.toLong() * 6151L) xor salt)

    private fun push(c: Career, title: String, text: String, kind: String, salt: Long = 0L): Career {
        val dt = c.dt ?: return c
        val outlet = OUTLETS[rng(c, salt + 11L).nextInt(OUTLETS.size)]
        val line = NewsLine(c.day, outlet, title, text, kind)
        return c.copy(dt = dt.copy(news = (dt.news + line).takeLast(MAX)))
    }

    // ------------------------------------------------------------ partidos

    fun afterMatch(c: Career, rep: DtMatchReport, opp: Club): Career {
        val r = rng(c, 71L)
        val me = c.club
        val won = rep.myGoals > rep.oppGoals
        val lost = rep.myGoals < rep.oppGoals
        val score = "${rep.myGoals}-${rep.oppGoals}"
        val cup = rep.script.cup != null
        val upset = won && opp.quality - rep.myQuality >= 7f
        val bad = lost && rep.myQuality - opp.quality >= 7f
        val dtName = c.player.lastName
        val title = when {
            upset -> listOf("Batacazo de ${me.short}", "${me.name} se come a un grande", "La noche de $dtName").random(r)
            rep.myGoals >= 4 && won -> listOf("Goleada de ${me.short}", "Festival de goles en ${if (rep.script.meIsHome) me.city else opp.city}", "${me.name} no tuvo piedad").random(r)
            won && cup -> listOf("${me.short} sigue en la copa", "Paso firme de ${me.name}").random(r)
            won -> listOf("Tres puntos para ${me.short}", "${me.name} se queda con el partido", "$dtName acierta otra vez").random(r)
            bad -> listOf("Papelón de ${me.short}", "${me.name} regala los puntos", "Silbidos para $dtName").random(r)
            lost && rep.oppGoals - rep.myGoals >= 3 -> listOf("Baile a ${me.short}", "Noche negra de ${me.name}").random(r)
            lost -> listOf("Derrota de ${me.short}", "${opp.name} se lo lleva", "$dtName no encuentra la vuelta").random(r)
            else -> listOf("Reparto de puntos", "${me.short} y ${opp.short} no se sacan ventaja", "Empate con sabor a poco").random(r)
        }
        val motm = rep.motm?.let { " Figura: $it." } ?: ""
        val text = when {
            cup -> "${me.name} $score ${opp.name} por ${rep.script.competition.ifEmpty { "la copa" }}.$motm"
            else -> "${me.name} $score ${opp.name} por la fecha ${rep.script.round}. Nota del DT: ${String.format(java.util.Locale("es"), "%.1f", rep.rating)}.$motm"
        }
        var next = push(c, title, text, "RESULTADO", 71L)
        val dt = next.dt ?: return next
        // La dirigencia habla cuando la cosa aprieta.
        if (dt.boardTrust < 30f && lost) {
            next = push(
                next, "Rumores en ${me.short}",
                listOf(
                    "La dirigencia de ${me.name} evalúa el futuro de $dtName. \"Confianza hasta el próximo partido\", dicen cerca del presidente.",
                    "Nombres de otros entrenadores empiezan a sonar en ${me.city}. $dtName, en la cuerda floja.",
                ).random(r),
                "DIRIGENCIA", 72L,
            )
        }
        return next
    }

    fun eliminated(c: Career, cupName: String, opp: Club): Career =
        push(c, "${c.club.short} afuera de $cupName", "${opp.name} deja a ${c.club.name} sin copa. Ahora, toda la cabeza en la liga.", "RESULTADO", 73L)

    // ------------------------------------------------------------ mercado

    fun signing(c: Career, p: DtPlayer, from: Club?, fee: Long): Career {
        val r = rng(c, 81L)
        val stars = PlayerCards.stars(p.skill)
        val title = when {
            stars >= 4.5f -> listOf("Bombazo de ${c.club.short}", "${p.short} ya es de ${c.club.name}").random(r)
            fee <= 0L -> "${c.club.short} suma a ${p.short}"
            else -> listOf("Refuerzo para ${c.club.short}", "${p.short} firma con ${c.club.name}", "Llega ${p.short}").random(r)
        }
        val origin = from?.let { " desde ${it.name}" } ?: ""
        val money = if (fee > 0) " El pase: ${Economy.fmt(fee)}." else ""
        return push(c, title, "${p.name} (${p.lineLabel.lowercase()}, ${p.age} años) llega a ${c.club.name}$origin.$money Lo pidió el DT ${c.player.lastName}.", "MERCADO", 81L)
    }

    fun sale(c: Career, p: DtPlayer, price: Long): Career =
        push(c, "${p.short} deja ${c.club.short}", "${c.club.name} vende a ${p.name} por ${Economy.fmt(price)}. La hinchada se despide con aplausos.", "MERCADO", 82L)

    fun youth(c: Career, y: DtPlayer): Career =
        push(c, "Un pibe de la casa", "${c.club.name} sube a ${y.name} (${y.age}) al primer equipo. En la cantera dicen que es de los buenos.", "MERCADO", 83L)

    fun walkedAway(c: Career, m: MarketPlayer, from: Club?): Career {
        val r = rng(c, 84L)
        val who = from?.name ?: "su club"
        return push(
            c, listOf("Se cae ${m.short}", "${m.short} no viene", "Portazo de ${m.short}").random(r),
            listOf(
                "Las charlas entre ${c.club.name} y $who por ${m.name} se rompieron. \"No hubo acuerdo\", dicen las partes.",
                "${m.name} seguirá en $who: ${c.club.name} no llegó a lo que pedían.",
            ).random(r),
            "RUMOR", 84L,
        )
    }

    fun windowOpen(c: Career): Career {
        val dt = c.dt ?: return c
        val rules = LeagueRulesBook.forCareer(c)
        val cupo = if (rules.unlimitedForeign) "" else " Cupo de extranjeros: ${LeagueRulesBook.foreignCount(c)} de ${rules.maxForeign}."
        return push(c, "Abre el mercado", "${c.club.name} tiene ${Economy.fmt(dt.budget)} para gastar. Plantel: ${dt.squad.size} de ${rules.squadMax}.$cupo", "MERCADO", 85L)
    }

    // ------------------------------------------------------------ títulos y dirigencia

    fun trophy(c: Career, t: Trophy): Career {
        val r = rng(c, 91L)
        val title = when (t.kind) {
            "LIGA" -> listOf("¡${t.clubName} campeón!", "${c.club.short} da la vuelta", "La liga es de ${c.club.short}").random(r)
            "ASCENSO" -> listOf("¡${t.clubName} asciende!", "${c.club.short} sube de categoría").random(r)
            "TORNEO" -> "¡${c.club.short} campeón del ${t.name}!"
            else -> listOf("¡${c.club.short} campeón de ${t.name}!", "La copa se queda en ${c.club.city}").random(r)
        }
        return push(c, title, "${t.detail} El DT ${c.player.fullName} ya es historia en ${c.club.name}.", "TITULO", 91L)
    }

    fun sacked(c: Career, club: Club): Career =
        push(c, "${club.short} echa a ${c.player.lastName}", "${club.name} rescinde el contrato de su director técnico. \"Los resultados no acompañaron\", dice el comunicado.", "DIRIGENCIA", 92L)

    fun newJob(c: Career, club: Club): Career =
        push(c, "${c.player.lastName}, nuevo DT de ${club.short}", "${club.name} presenta a ${c.player.fullName}. Objetivo: ${c.dt?.objective?.lowercase().orEmpty()}.", "DIRIGENCIA", 93L)

    fun offers(c: Career): Career {
        val names = c.pendingOffers.filter { !it.renewal }.map { c.clubById(it.clubId).name }
        if (names.isEmpty()) return c
        return push(c, "${c.player.lastName} suena en ${names.first()}", "${names.joinToString(" y ")} quieren al DT de ${c.club.name}. En ${c.club.city} cruzan los dedos.", "RUMOR", 94L)
    }

    fun seasonEnd(c: Career, pos: Int, met: Boolean): Career {
        val r = rng(c, 95L)
        val title = if (met) listOf("Objetivo cumplido en ${c.club.short}", "Temporada aprobada para ${c.player.lastName}").random(r)
        else listOf("Temporada para el olvido en ${c.club.short}", "${c.player.lastName}, bajo la lupa").random(r)
        return push(c, title, "${c.club.name} terminó ${pos}º. El objetivo era ${c.dt?.objective?.lowercase()}.", "DIRIGENCIA", 95L)
    }

    // ------------------------------------------------------------ la semana

    /** Cada lunes: cómo está la liga y quién es tu goleador. */
    fun weekly(c: Career): Career {
        val dt = c.dt ?: return c
        if (c.isOffSeason) return c
        val table = CareerEngine.sortedTable(c.league)
        if (table.firstOrNull()?.played == 0) return c
        val r = rng(c, 96L)
        val leader = c.clubById(table.first().clubId)
        val pos = table.indexOfFirst { it.clubId == c.clubId } + 1
        val scorer = dt.squad.maxByOrNull { it.goals }
        val mine = if (pos == 1) "${c.club.name} manda con ${table.first().points} puntos." else "${c.club.name} está ${pos}º, a ${table.first().points - table[pos - 1].points} del líder."
        val goals = scorer?.takeIf { it.goals > 0 }?.let { " Goleador de ${c.club.short}: ${it.short} (${it.goals})." } ?: ""
        val title = when {
            pos == 1 -> listOf("${c.club.short} arriba de todos", "Semana ${c.week}: ${c.club.short} líder").random(r)
            else -> listOf("Así va la ${c.league.name}", "${leader.short} manda; ${c.club.short}, ${pos}º").random(r)
        }
        return push(c, title, "$mine$goals", "LIGA", 96L)
    }
}
