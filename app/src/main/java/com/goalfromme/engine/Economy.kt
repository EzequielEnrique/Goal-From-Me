package com.goalfromme.engine

import com.goalfromme.model.Club
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.exp
import kotlin.math.sqrt

/** Todo el dinero del juego está en dólares (US$). Acá viven los sueldos de mercado y la escala de precios. */
object Economy {
    private val es = Locale("es")

    fun fmt(v: Long): String = "US$ " + NumberFormat.getIntegerInstance(es).format(v)

    /** Lo mismo, corto, para donde no hay lugar: "US$ 1,2 M", "US$ 350 k", "US$ 900". Siempre en dólares. */
    fun fmtShort(v: Long): String {
        val a = kotlin.math.abs(v)
        val sign = if (v < 0) "-" else ""
        return when {
            a >= 1_000_000_000L -> "US$ $sign" + String.format(es, "%.1f", a / 1_000_000_000.0).removeSuffix(",0") + " mil M"
            a >= 1_000_000L -> "US$ $sign" + String.format(es, "%.1f", a / 1_000_000.0).removeSuffix(",0") + " M"
            a >= 10_000L -> "US$ $sign" + (a / 1000L) + " k"
            else -> fmt(v)
        }
    }

    /** Cuánto paga cada liga respecto de un club "normal" europeo de media tabla (1.0). */
    private val COUNTRY_WAGE = mapOf(
        "Inglaterra" to 1.6, "Arabia Saudita" to 1.6, "España" to 1.2, "Alemania" to 1.1, "Italia" to 1.0, "Francia" to .9,
        "Estados Unidos" to .75, "Portugal" to .55, "Países Bajos" to .55, "Turquía" to .55, "Brasil" to .55, "México" to .55,
        "Bélgica" to .45, "Japón" to .45, "Argentina" to .4, "Escocia" to .35,
        "Colombia" to .2, "Chile" to .2, "Uruguay" to .2, "Ecuador" to .15, "Paraguay" to .12, "Perú" to .12,
    )
    /** Divisiones ficticias de abajo (0 amateur, 1 tercera, 2 segunda). */
    private val LOWER_TIERS = doubleArrayOf(.12, .3, .6)

    /** Sueldo mensual base según tu media: 900 dólares con 40; unos 8 mil con 60; 24 mil con 70; 73 mil con 80. */
    fun baseWage(ovr: Int): Double = 900.0 * exp((ovr - 40) * 0.11)

    fun leagueFactor(club: Club): Double = when {
        club.tier < 3 -> LOWER_TIERS[club.tier.coerceIn(0, 2)]
        else -> COUNTRY_WAGE[club.country] ?: .5
    }

    /** Sueldo mensual (US$) que paga un club a un jugador de esa media y fama. */
    fun marketWage(club: Club, ovr: Int, reputation: Float, agent: Boolean): Long {
        val raw = baseWage(ovr) * leagueFactor(club) * Prestige.of(club).wageMul * (1.0 + reputation / 200.0) * (if (agent) 1.1 else 1.0)
        val floor = if (club.tier < 3) 120.0 + 90.0 * club.tier else 250.0 + 450.0 * leagueFactor(club)
        return round10(maxOf(raw, floor))
    }

    fun round10(v: Double): Long = Math.round(v / 10.0) * 10L

    /**
     * Escala de los premios (recompensa diaria y misiones): crece con la raíz de lo que cobras. Los precios de la tienda
     * ya no usan esto: valen sueldos mensuales (ver `Shop`), para que lo caro siga siendo caro a medida que subes.
     */
    fun priceScale(monthlyWage: Long): Double = sqrt((monthlyWage / 600.0).coerceAtLeast(1.0)).coerceAtMost(25.0)
}
