package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.DtPlayer
import com.goalfromme.world.RealWorld

/** De qué continente es cada país (para "no conoce tu club" en las negociaciones y para los cupos de extranjeros). */
object Geo {
    private val EXTRA = mapOf(
        "Bolivia" to "Sudamérica", "Venezuela" to "Sudamérica",
        "Costa Rica" to "Norteamérica", "Honduras" to "Norteamérica", "Guatemala" to "Norteamérica", "El Salvador" to "Norteamérica",
        "República Dominicana" to "Norteamérica", "Canadá" to "Norteamérica", "Panamá" to "Norteamérica",
        "Nigeria" to "África", "Senegal" to "África", "Marruecos" to "África", "Ghana" to "África", "Camerún" to "África", "Costa de Marfil" to "África",
        "Corea del Sur" to "Asia", "Australia" to "Asia", "Irán" to "Asia", "Catar" to "Asia",
        "Croacia" to "Europa", "Serbia" to "Europa", "Suiza" to "Europa", "Austria" to "Europa", "Dinamarca" to "Europa", "Suecia" to "Europa",
        "Noruega" to "Europa", "Polonia" to "Europa", "Grecia" to "Europa", "Irlanda" to "Europa", "Gales" to "Europa", "Ucrania" to "Europa",
    )

    fun continentOf(country: String): String =
        RealWorld.LEAGUES.firstOrNull { it.country == country }?.continent ?: EXTRA[country] ?: ""

    /** De dónde vienen los extranjeros de una liga: los vecinos primero, después el resto del mundo. */
    fun importsFor(country: String): List<String> = when (continentOf(country)) {
        "Sudamérica" -> listOf("Argentina", "Uruguay", "Colombia", "Paraguay", "Brasil", "Chile", "Venezuela", "Ecuador", "Perú", "Bolivia")
        "Europa" -> listOf("Brasil", "Argentina", "Francia", "España", "Portugal", "Países Bajos", "Nigeria", "Senegal", "Marruecos", "Croacia", "Serbia", "Dinamarca", "Colombia", "Uruguay", "Japón", "Corea del Sur", "Ghana", "Suiza")
        "Norteamérica" -> listOf("Argentina", "Colombia", "Uruguay", "Brasil", "España", "Costa Rica", "Honduras", "Paraguay", "Chile", "Ecuador", "Canadá", "Venezuela")
        "Asia" -> listOf("Brasil", "Argentina", "Portugal", "España", "Francia", "Nigeria", "Corea del Sur", "Marruecos", "Senegal", "Colombia", "Croacia", "Australia")
        else -> emptyList()
    }.filter { it != country }

    /**
     * De qué país es un jugador de un plantel (los datos reales no lo traen): casi siempre del país del club; una parte,
     * de donde esa liga suele importar. Sale del nombre, así que es siempre el mismo para el mismo jugador.
     */
    fun nationality(name: String, club: Club): String {
        if (club.country.isEmpty()) return ""
        val h = (name.hashCode() xor club.country.hashCode()).toLong() and 0x7fffffffL
        val localShare = when (club.country) {
            "Inglaterra", "Arabia Saudita", "Estados Unidos", "Portugal", "Bélgica", "Turquía" -> 50
            "Italia", "Alemania", "Francia", "Países Bajos", "Escocia", "España" -> 60
            "México", "Brasil" -> 80
            else -> 78
        }
        if ((h % 100L).toInt() < localShare) return club.country
        val imports = importsFor(club.country)
        if (imports.isEmpty()) return club.country
        return imports[((h / 100L) % imports.size).toInt()]
    }
}

/**
 * Las reglas de una liga para armar el plantel. Son una versión simple de las de verdad:
 *  - [squadMax]: cuántos jugadores se pueden inscribir.
 *  - [maxForeign]: cuántos extranjeros (99 = sin límite). En Europa "extranjero" es de fuera de Europa
 *    ([foreignByContinent]); en el resto, de otro país.
 *  - [wageMul]: cuánta masa salarial deja la liga respecto de lo "normal" para el club (1.0 = lo del club; menos, más
 *    estricto). Con [flatWageCap] todos los clubes tienen el mismo tope (MLS).
 *  - [spendMul]: tope de gasto de la temporada en pases = presupuesto × este número (lo que vendes se puede
 *    reinvertir hasta ahí).
 */
data class LeagueRules(
    val squadMax: Int,
    val maxForeign: Int,
    val foreignByContinent: Boolean,
    val wageMul: Double,
    val spendMul: Double,
    val flatWageCap: Boolean = false,
    /** Un nombre corto para la regla de dinero, para mostrarla ("Fair play financiero", "Tope salarial"…). */
    val moneyRule: String,
) {
    val unlimitedForeign get() = maxForeign >= 99
}

object LeagueRulesBook {
    private val EU = LeagueRules(25, 4, true, 1.0, 1.5, moneyRule = "Fair play financiero")
    private val RULES: Map<String, LeagueRules> = mapOf(
        "EN" to LeagueRules(25, 99, true, 1.0, 1.6, moneyRule = "Control de pérdidas (PSR)"),
        "ES" to LeagueRules(25, 3, true, .85, 1.3, moneyRule = "Límite salarial de LaLiga"),
        "IT" to LeagueRules(25, 3, true, 1.0, 1.5, moneyRule = "Índice de liquidez"),
        "DE" to LeagueRules(26, 99, true, 1.0, 1.4, moneyRule = "Licencia de la DFL"),
        "FR" to LeagueRules(25, 4, true, .9, 1.5, moneyRule = "Control de la DNCG"),
        "PT" to EU.copy(squadMax = 25, maxForeign = 99),
        "NL" to EU.copy(squadMax = 26, maxForeign = 99),
        "TR" to EU.copy(squadMax = 26, maxForeign = 14),
        "BE" to EU.copy(squadMax = 26, maxForeign = 99),
        "SC" to EU.copy(squadMax = 26, maxForeign = 99),
        "AR" to LeagueRules(26, 6, false, 1.0, 2.0, moneyRule = "Cupo de extranjeros"),
        "BR" to LeagueRules(26, 9, false, 1.0, 2.0, moneyRule = "Cupo de extranjeros"),
        "MX" to LeagueRules(26, 10, false, 1.0, 2.0, moneyRule = "Cupo de no formados en México"),
        "US" to LeagueRules(26, 8, false, 1.0, 2.0, flatWageCap = true, moneyRule = "Tope salarial de la MLS"),
        "SA" to LeagueRules(25, 10, false, 1.3, 3.0, moneyRule = "Cupo de extranjeros"),
        "JP" to LeagueRules(26, 5, false, 1.0, 1.8, moneyRule = "Cupo de extranjeros"),
        "CO" to LeagueRules(25, 4, false, 1.0, 2.0, moneyRule = "Cupo de extranjeros"),
        "CL" to LeagueRules(25, 7, false, 1.0, 2.0, moneyRule = "Cupo de extranjeros"),
        "UY" to LeagueRules(25, 5, false, 1.0, 2.0, moneyRule = "Cupo de extranjeros"),
        "EC" to LeagueRules(25, 5, false, 1.0, 2.0, moneyRule = "Cupo de extranjeros"),
        "PY" to LeagueRules(25, 4, false, 1.0, 2.0, moneyRule = "Cupo de extranjeros"),
        "PE" to LeagueRules(25, 6, false, 1.0, 2.0, moneyRule = "Cupo de extranjeros"),
    )
    /** Divisiones de abajo (reales o inventadas): planteles más cortos y sin cupo de extranjeros. */
    private val LOWER = listOf(
        LeagueRules(22, 99, false, 1.0, 2.0, moneyRule = "Sin control: lo que haya en la caja"),
        LeagueRules(23, 99, false, 1.0, 2.0, moneyRule = "Sin control: lo que haya en la caja"),
        LeagueRules(24, 99, false, 1.0, 2.0, moneyRule = "Licencia de la federación"),
    )

    /** Las reglas que rigen para [club] en esta carrera. */
    fun forClub(c: Career, club: Club): LeagueRules {
        if (club.tier < 3) return LOWER[club.tier.coerceIn(0, 2)]
        val key = c.realWorld ?: return LeagueRules(26, 99, false, 1.0, 2.0, moneyRule = "Sin control: lo que haya en la caja")
        return RULES[key] ?: EU
    }

    fun forCareer(c: Career): LeagueRules = forClub(c, c.club)

    /** ¿Cuenta como extranjero en [club]? Con el país vacío (jugador viejo o club inventado) nunca. */
    fun isForeign(rules: LeagueRules, club: Club, country: String): Boolean {
        if (country.isEmpty() || club.country.isEmpty() || country == club.country) return false
        if (!rules.foreignByContinent) return true
        return Geo.continentOf(country) != Geo.continentOf(club.country)
    }

    fun foreignCount(c: Career): Int {
        val rules = forCareer(c)
        return c.dt?.squad?.count { isForeign(rules, c.club, it.country) } ?: 0
    }

    /** Lo que gana todo el plantel por mes. */
    fun wageBill(squad: List<DtPlayer>): Long = squad.sumOf { it.wage }
}

/**
 * La plata de un club: cuánto da para fichar en una temporada, cuánto puede pagar de sueldos por mes y hasta cuánto
 * puede gastar en pases. Todo sale del nivel del club, de lo que mueve su liga y de su tamaño dentro de ella: un gigante
 * inglés tiene cientos de veces más que un club chico de Colombia, y la escala es la misma que la de los precios del mercado.
 */
object ClubFinance {
    /** Cuánta plata mueve cada liga, además de lo que ya dicen los sueldos (`Economy.leagueFactor`). */
    private val RICH = mapOf("Inglaterra" to 1.4, "Arabia Saudita" to 1.8, "Estados Unidos" to 1.1, "Alemania" to 1.1, "España" to 1.05)

    fun moneyFactor(club: Club): Double = if (club.tier < 3) 1.0 else RICH[club.country] ?: 1.0

    private fun prestigeMul(club: Club): Double = when (Prestige.of(club)) {
        Prestige.CHICO -> .22
        Prestige.MEDIANO -> .32
        Prestige.GRANDE -> .45
        Prestige.GIGANTE -> .6
    }

    /** Lo que vale, más o menos, el once de un club: once jugadores un poco por encima de su media, en edad de rendir. */
    fun squadValue(club: Club): Long = 11L * DtEngine.value(club.quality + 2f, 26)

    /** Presupuesto de fichajes de una temporada (US$). */
    fun budget(club: Club): Long = Economy.round10(squadValue(club) * prestigeMul(club) * moneyFactor(club)).coerceAtLeast(3_000L)

    /** Lo que el club puede pagar de sueldos por mes a todo el plantel (sin contar las reglas de la liga). */
    fun wageBase(club: Club): Long {
        val typical = Economy.marketWage(club, club.quality.toInt(), 0f, false)
        return Economy.round10(typical * 24.0 * (.9 + prestigeMul(club)))
    }

    /** El tope de masa salarial según la liga. En la MLS es el mismo para todos. */
    fun wageCap(c: Career, club: Club): Long {
        val rules = LeagueRulesBook.forClub(c, club)
        if (rules.flatWageCap) {
            val peers = c.clubs.filter { it.tier == club.tier && it.country == club.country }
            val avg = if (peers.isEmpty()) wageBase(club) else peers.sumOf { wageBase(it) } / peers.size
            return Economy.round10(avg * 1.15)
        }
        return Economy.round10(wageBase(club) * rules.wageMul)
    }

    /** Hasta cuánto se puede gastar en pases en la temporada. */
    fun spendCap(c: Career, club: Club): Long = Economy.round10(budget(club) * LeagueRulesBook.forClub(c, club).spendMul)

    /** Premio por un título: una parte del presupuesto, más si es continental. */
    fun prizeFor(club: Club, continental: Boolean, league: Boolean): Long =
        Economy.round10(budget(club) * (if (continental) .5 else if (league) .35 else .2)).coerceAtLeast(1_000L)
}
