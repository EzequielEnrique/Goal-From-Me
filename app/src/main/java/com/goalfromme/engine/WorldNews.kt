package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.NewsLine
import kotlin.random.Random

/**
 * El diario del juego, para las dos historias (jugador y DT). Todo lo que cuenta sale de la propia partida: los pases y
 * préstamos que hacen los demás clubes (`SquadMarket`), los retiros, los resultados de la fecha, los chismes de vestuario
 * y lo que te pasa a ti. No usa Internet. Las notas se guardan en `Career.news` (las últimas [MAX]).
 *
 * Igual que el resto del motor, el azar sale de `Random(seed xor día xor sal)`: la misma partida escribe las mismas notas.
 */
object WorldNews {
    const val MAX = 60

    /** Tipos de nota. */
    const val RESULTADO = "RESULTADO"
    const val MERCADO = "MERCADO"
    const val PRESTAMO = "PRESTAMO"
    const val RETIRO = "RETIRO"
    const val RUMOR = "RUMOR"
    const val CHISME = "CHISME"
    const val TITULO = "TITULO"
    const val DIRIGENCIA = "DIRIGENCIA"
    const val LIGA = "LIGA"
    const val TU = "TU"

    private val OUTLETS = listOf(
        "Diario Deportivo", "Radio Pampa", "El Tablón Digital", "Fútbol al Día", "Mundo Pelota", "Sportcast",
        "La Cancha FM", "Canal 7 Deportes", "El Vestuario", "Pasión Futbolera",
    )
    /** Los que viven del chisme. */
    private val GOSSIP_OUTLETS = listOf("Revista Botines", "El Chismógrafo", "Radio Pasillo", "Vestuario Secreto")

    private fun rng(c: Career, salt: Long) = Random(c.seed xor (c.day.toLong() * 6151L) xor salt)

    /** Agrega una nota al diario. */
    fun push(c: Career, title: String, text: String, kind: String, salt: Long = 0L, clubId: Int = -1): Career {
        val pool = if (kind == CHISME) GOSSIP_OUTLETS else OUTLETS
        val outlet = pool[rng(c, salt + 11L).nextInt(pool.size)]
        val line = NewsLine(c.day, outlet, title, text, kind, clubId)
        return c.copy(news = (c.news + line).takeLast(MAX))
    }

    /** Quién protagoniza la historia, en tercera persona (como lo nombra la prensa). */
    private fun me(c: Career) = c.player.lastName

    // ------------------------------------------------------------ mercado de los demás

    /**
     * Los movimientos del mercado (de pretemporada o de invierno) que vale la pena contar: lo de tu club, lo más
     * llamativo de tu liga y algún retiro de peso. [winter]: es el mercado de mitad de temporada.
     */
    internal fun market(c0: Career, moves: List<SquadMarket.Move>, winter: Boolean): Career {
        if (moves.isEmpty()) return c0
        var c = c0
        val mine = c.clubId
        val league = c.league.clubIds.toSet()
        fun touches(m: SquadMarket.Move, ids: Set<Int>) = m.from.id in ids || m.to?.id in ids
        val ownClub = moves.filter { touches(it, setOf(mine)) }.sortedByDescending { it.player.skill }.take(3)
        val transfers = moves.filter { it.kind == SquadMarket.Move.Kind.TRANSFER && touches(it, league) && it !in ownClub }
            .sortedByDescending { it.player.skill }.take(if (winter) 3 else 5)
        val loans = moves.filter { it.kind == SquadMarket.Move.Kind.LOAN && touches(it, league) && it !in ownClub }
            .sortedByDescending { it.player.skill }.take(2)
        val retired = moves.filter { it.kind == SquadMarket.Move.Kind.RETIRED && it !in ownClub }
            .sortedWith(compareByDescending<SquadMarket.Move> { it.from.id in league }.thenByDescending { it.player.skill }).take(2)
        val chosen = ownClub + transfers + loans + retired
        chosen.forEachIndexed { i, m -> c = move(c, m, i.toLong()) }
        val nT = moves.count { it.kind == SquadMarket.Move.Kind.TRANSFER }
        val nL = moves.count { it.kind == SquadMarket.Move.Kind.LOAN }
        if (nT + nL > chosen.size) {
            c = push(
                c, if (winter) "Cierra el mercado de invierno" else "Cierra el mercado de pases",
                "Balance de la ventana: $nT pases y $nL préstamos entre todos los clubes.", MERCADO, 400L,
            )
        }
        return c
    }

    private fun move(c: Career, m: SquadMarket.Move, salt: Long): Career {
        val r = rng(c, 300L + salt)
        val p = m.player
        val age = "${p.age} años"
        return when (m.kind) {
            SquadMarket.Move.Kind.TRANSFER -> {
                val to = m.to!!
                val big = to.quality - m.from.quality >= 5f
                val title = when {
                    big -> listOf("${p.short} da el salto a ${to.short}", "${to.name} se queda con ${p.short}").random(r)
                    else -> listOf("${p.short} ya es de ${to.short}", "${p.short} cambia de aire", "Pase cerrado: ${p.short} a ${to.short}").random(r)
                }
                val text = "${p.name} ($age) deja ${m.from.name} y firma con ${to.name}. " + listOf(
                    "Lo presentan esta semana.",
                    "Era un pedido del cuerpo técnico.",
                    "La hinchada de ${m.from.short} lo despide con bronca.",
                    "Dicen que pesó la propuesta económica.",
                ).random(r)
                push(c, title, text, MERCADO, 310L + salt, to.id)
            }
            SquadMarket.Move.Kind.LOAN -> {
                val to = m.to!!
                push(
                    c, listOf("${p.short}, a préstamo", "${p.short} se va cedido a ${to.short}").random(r),
                    "${m.from.name} presta a ${p.name} ($age) a ${to.name} por un año para que sume minutos. Después vuelve.",
                    PRESTAMO, 320L + salt, to.id,
                )
            }
            SquadMarket.Move.Kind.RETIRED -> push(
                c, listOf("Adiós a ${p.short}", "${p.short} cuelga los botines").random(r),
                "${p.name} se retira a los ${p.age} años. Su último club fue ${m.from.name}. " +
                    listOf("Hubo lágrimas en la despedida.", "Ya piensa en ser entrenador.", "Dice que ahora va a dormir la siesta.").random(r),
                RETIRO, 330L + salt, m.from.id,
            )
        }
    }

    // ------------------------------------------------------------ la fecha

    /** Lo llamativo de una fecha de tu liga que no jugaste tú: la goleada y el batacazo. */
    internal fun round(c: Career, round: Int): Career {
        val lg = c.league
        val fixtures = lg.rounds.getOrNull(round - 1) ?: return c
        val others = fixtures.filter { it.home != c.clubId && it.away != c.clubId && it.homeGoals != null && it.awayGoals != null }
        if (others.isEmpty()) return c
        val r = rng(c, 500L)
        var next = c
        val rout = others.maxByOrNull { kotlin.math.abs(it.homeGoals!! - it.awayGoals!!) }
        if (rout != null && kotlin.math.abs(rout.homeGoals!! - rout.awayGoals!!) >= 3) {
            val homeWon = rout.homeGoals > rout.awayGoals!!
            val w = c.clubById(if (homeWon) rout.home else rout.away)
            val l = c.clubById(if (homeWon) rout.away else rout.home)
            val score = "${maxOf(rout.homeGoals, rout.awayGoals)}-${minOf(rout.homeGoals, rout.awayGoals)}"
            next = push(
                next, listOf("Goleada de ${w.short}", "${w.name} no tuvo piedad", "Paliza en la fecha $round").random(r),
                "${w.name} le ganó $score a ${l.name}. " + listOf("En ${l.city} piden explicaciones.", "Fue un baile de principio a fin.", "El técnico de ${l.short} no habló con la prensa.").random(r),
                RESULTADO, 501L, w.id,
            )
        }
        val upset = others.filter { it != rout && it.homeGoals != it.awayGoals }.maxByOrNull { fx ->
            val w = c.clubById(if (fx.homeGoals!! > fx.awayGoals!!) fx.home else fx.away)
            val l = c.clubById(if (fx.homeGoals > fx.awayGoals) fx.away else fx.home)
            l.quality - w.quality
        }
        if (upset != null) {
            val w = c.clubById(if (upset.homeGoals!! > upset.awayGoals!!) upset.home else upset.away)
            val l = c.clubById(if (upset.homeGoals > upset.awayGoals) upset.away else upset.home)
            if (l.quality - w.quality >= 7f) {
                next = push(
                    next, listOf("Batacazo de ${w.short}", "${w.name} da el golpe", "Sorpresa: cae ${l.short}").random(r),
                    "${w.name} venció ${upset.homeGoals}-${upset.awayGoals} a ${l.name}, que era favorito. Nadie lo esperaba.",
                    RESULTADO, 502L, w.id,
                )
            }
        }
        return next
    }

    /** Cada lunes: cómo va la liga y el goleador de tu equipo. */
    internal fun weekly(c: Career): Career {
        if (c.isOffSeason) return c
        val table = CareerEngine.sortedTable(c.league)
        if (table.firstOrNull()?.played == 0) return c
        val r = rng(c, 96L)
        val leader = c.clubById(table.first().clubId)
        val pos = table.indexOfFirst { it.clubId == c.clubId } + 1
        if (pos <= 0) return c
        val mine = if (pos == 1) "${c.club.name} manda con ${table.first().points} puntos." else "${c.club.name} está ${pos}º, a ${table.first().points - table[pos - 1].points} del líder (${leader.name})."
        val goals = when (val dt = c.dt) {
            null -> c.stats.goals.takeIf { it > 0 }?.let { " ${me(c)} lleva $it gol${if (it > 1) "es" else ""} en la temporada." } ?: ""
            else -> dt.squad.maxByOrNull { it.goals }?.takeIf { it.goals > 0 }?.let { " Goleador de ${c.club.short}: ${it.short} (${it.goals})." } ?: ""
        }
        val last = table.last()
        val bottom = if (table.size > 4 && last.clubId != c.clubId) " Último: ${c.clubById(last.clubId).name}." else ""
        val title = when {
            pos == 1 -> listOf("${c.club.short} arriba de todos", "Semana ${c.week}: ${c.club.short} líder").random(r)
            else -> listOf("Así va la ${c.league.name}", "${leader.short} manda; ${c.club.short}, ${pos}º").random(r)
        }
        return push(c, title, "$mine$goals$bottom", LIGA, 96L, leader.id)
    }

    // ------------------------------------------------------------ chismes y rumores

    /** Un día cualquiera, a veces, sale un chisme o un rumor de algún club de tu liga (o de ti). */
    internal fun daily(c: Career): Career {
        if (c.retired) return c
        val r = rng(c, 600L)
        if (r.nextFloat() >= .32f) return c
        val clubs = c.league.clubIds.map { c.clubById(it) }
        if (clubs.size < 2) return c
        // Con fama, a veces el chisme es sobre ti.
        if (c.dt == null && c.reputation >= 15f && r.nextFloat() < .22f) return aboutMe(c, r)
        val club = clubs[r.nextInt(clubs.size)]
        val roster = Roster.of(club)
        if (roster.size < 2) return c
        val p = roster[r.nextInt(roster.size)]
        val p2 = roster.filter { it.name != p.name }.random(r)
        val bigger = c.clubs.filter { it.tier >= club.tier && it.quality > club.quality + 4f && it.id != club.id && (it.country == club.country || club.country.isEmpty()) }
            .sortedByDescending { it.quality }.take(4).randomOrNull(r)
        val gossip = listOf(
            "Noche larga para ${p.short}" to "A ${p.name} (${club.short}) lo vieron en un boliche de ${club.city} hasta las 5 de la mañana, a dos días del partido. En el club no dicen nada.",
            "${p.short} y ${p2.short}, distanciados" to "En el vestuario de ${club.name} cuentan que ${p.name} y ${p2.name} no se hablan desde la última práctica.",
            "Boda en ${club.city}" to "${p.name} se casa este verano y la mitad del plantel de ${club.name} está invitada. La fiesta promete.",
            "${p.short} estrena auto" to "${p.name} llegó a la práctica de ${club.short} con un auto importado. La foto ya da vueltas por las redes.",
            "Cruce en la práctica de ${club.short}" to "Dicen que el técnico de ${club.name} y ${p.name} tuvieron una fuerte discusión en el entrenamiento. Nadie lo confirma.",
            "${p.short}, el rey del asado" to "En ${club.name} el asado del plantel lo hace ${p.name}. \"Es mejor parrillero que jugador\", bromean sus compañeros.",
            "Tatuaje nuevo para ${p.short}" to "${p.name} se tatuó el escudo de ${club.name} en el brazo. La hinchada, feliz.",
            "${p.short} cambia de look" to "${p.name} apareció en ${club.city} con el pelo teñido de rubio. En el vestuario de ${club.short} no paran de cargarlo.",
        )
        val rumors = buildList {
            if (bigger != null) {
                add("${bigger.short} mira a ${p.short}" to "${bigger.name} mandó un ojeador a ver a ${p.name} (${club.short}). Podría haber oferta en la próxima ventana.")
                add("${p.short}, en la agenda de ${bigger.short}" to "Desde ${bigger.city} preguntaron por ${p.name}. En ${club.name} dicen que no está a la venta… por ahora.")
            }
            add("${p.short} cambió de representante" to "${p.name} tiene nuevo representante. En ${club.name} temen que pida salir en el próximo mercado.")
            add("${p.short} pide aumento" to "${p.name} quiere mejorar su contrato con ${club.name}. Si no hay acuerdo, no renueva.")
        }
        val isRumor = r.nextFloat() < .4f
        val (title, text) = if (isRumor) rumors.random(r) else gossip.random(r)
        return push(c, title, text, if (isRumor) RUMOR else CHISME, 601L, club.id)
    }

    private fun aboutMe(c: Career, r: Random): Career {
        val n = c.player.fullName
        val bigger = c.clubs.filter { it.quality > c.club.quality + 4f && it.tier >= c.club.tier }.sortedByDescending { it.quality }.take(4).randomOrNull(r)
        val pool = buildList {
            add(Triple("${me(c)}, en todas partes", "A $n lo pararon diez veces para sacarse fotos en un shopping de ${c.club.city}. La fama ya se nota.", CHISME))
            add(Triple("¿Romance a la vista?", "Dicen que a $n lo vieron cenando con alguien misterioso en ${c.club.city}. Él no quiso hablar.", CHISME))
            add(Triple("${me(c)} y su ritual", "Cuentan en ${c.club.name} que $n siempre entra a la cancha con el pie derecho y no deja que nadie le toque los botines.", CHISME))
            if (bigger != null) add(Triple("${bigger.short} sigue a ${me(c)}", "Un ojeador de ${bigger.name} estuvo en la tribuna para ver a $n. En ${c.club.city} se preocupan.", RUMOR))
        }
        val (title, text, kind) = pool.random(r)
        return push(c, title, text, kind, 602L, c.clubId)
    }

    // ------------------------------------------------------------ lo tuyo (historia de jugador)

    /** Después de tu partido, si diste que hablar: goles, una gran nota, un mal día o una expulsión. */
    internal fun playerMatch(c: Career, opp: Club, myGoals: Int, oppGoals: Int, goals: Int, assists: Int, rating: Float, minutes: Int, red: Boolean): Career {
        if (minutes <= 0) return c
        val r = rng(c, 700L)
        val n = me(c)
        val score = "${c.club.short} $myGoals-$oppGoals ${opp.short}"
        val pick: Pair<String, String>? = when {
            goals >= 3 -> listOf("¡Triplete de $n!", "$n, imparable").random(r) to "$n metió $goals goles en el $score. La pelota se la lleva a casa."
            red -> listOf("$n, expulsado", "Roja para $n").random(r) to "$n se fue antes en el $score y se pierde el próximo partido."
            goals == 2 -> "Doblete de $n" to "$n la metió dos veces en el $score. Nota: ${fmt(rating)}."
            rating >= 8f -> listOf("$n la rompió", "Partidazo de $n").random(r) to "La figura del $score fue $n: nota ${fmt(rating)}" + (if (assists > 0) " y $assists asistencia${if (assists > 1) "s" else ""}." else ".")
            goals == 1 && myGoals > oppGoals && myGoals - oppGoals == 1 -> "$n le da el triunfo a ${c.club.short}" to "El gol de $n valió tres puntos: $score."
            rating < 5.2f -> listOf("Tarde para el olvido de $n", "$n, apagado").random(r) to "$n no tuvo su día en el $score (nota ${fmt(rating)}). La tribuna lo hizo saber."
            else -> null
        }
        return pick?.let { (t, x) -> push(c, t, x, TU, 701L, c.clubId) } ?: c
    }

    /** Fichaste, te cedieron o renovaste. */
    internal fun playerMove(c: Career, club: Club, loan: Boolean, renewal: Boolean): Career {
        val n = c.player.fullName
        return when {
            renewal -> push(c, "${me(c)} renueva con ${club.short}", "$n firmó su nuevo contrato con ${club.name} hasta la temporada ${c.contract.endSeason}.", TU, 710L, club.id)
            loan -> push(c, "${me(c)}, a préstamo", "$n se va cedido a ${club.name} para sumar minutos.", PRESTAMO, 711L, club.id)
            else -> push(c, "${me(c)} es de ${club.short}", "${club.name} anunció la llegada de $n. Lo presentan con la camiseta esta semana.", MERCADO, 712L, club.id)
        }
    }

    private fun fmt(v: Float) = String.format(java.util.Locale("es"), "%.1f", v)
}
