package com.goalfromme.engine

import com.goalfromme.model.Club
import com.goalfromme.model.SquadMember
import java.text.Normalizer
import java.time.LocalDate
import kotlin.math.abs

/** Un jugador tal como lo publica la fuente de datos. [line]: 0 arquero, 1 defensa, 2 medio, 3 delantero. [birth]: aaaa-mm-dd o vacío. */
data class RawPlayer(val name: String, val short: String, val line: Int, val birth: String)

/** El plantel de un club según la fuente, con la dirección de donde se vuelve a bajar y cuándo se bajó. */
data class RawSquad(val key: String, val url: String?, val players: List<RawPlayer>, val atMillis: Long)

/** De los datos crudos (nombres reales) a jugadores del juego. */
object RealSquads {
    private val ACCENTS = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun fold(s: String): String = ACCENTS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase().trim()

    private val STOP = setOf("fc", "cf", "club", "de", "del", "la", "el", "the", "sc", "ac", "as", "cd", "ca", "afc", "bk", "fk", "sv", "rc", "ssc", "us", "ud")

    /** Misma clave para el nombre que usa el juego y el que usa la fuente ("Atlético Tucumán" = "Atletico Tucuman"). */
    fun clubKey(country: String, name: String): String {
        val words = fold(name).replace(Regex("[^a-z0-9 ]"), " ").split(' ').filter { it.isNotBlank() && it !in STOP }
        return "${fold(country)}|${words.joinToString(" ")}"
    }

    /** "J. Strumia" → "Strumia"; el acento se recupera del nombre completo ("Fernandez" → "Fernández"). */
    fun shortName(name: String, sname: String): String {
        var s = sname.trim().replace(Regex("^([A-ZÁÉÍÓÚÑ]\\.\\s*)+"), "").trim()
        if (s.isEmpty()) s = name.trim().substringAfterLast(' ')
        val words = name.trim().split(Regex("\\s+"))
        val target = fold(s)
        for (start in words.indices) {
            val cand = words.drop(start).joinToString(" ")
            if (fold(cand) == target) return cand
        }
        return s
    }

    fun ageOf(birth: String, today: LocalDate): Int {
        val m = Regex("(\\d{4})-(\\d{2})-(\\d{2})").matchEntire(birth) ?: return 26
        val born = runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull() ?: return 26
        return java.time.Period.between(born, today).years.coerceIn(15, 45)
    }

    /** Estable: el mismo nombre da siempre el mismo número, así el plantel no cambia cada vez que se arma. */
    private fun spread(name: String): Int = ((name.hashCode() % 11) + 11) % 11 - 5

    /** Nivel de un jugador: la fuerza de su línea en el club, un poco de azar fijo por nombre y la edad. */
    fun skillOf(club: Club, line: Int, name: String, age: Int): Float {
        val base = if (line >= 3) club.attack else if (line == 2) club.quality else club.defense
        val ageAdj = when {
            age <= 19 -> -6f
            age <= 21 -> -3f
            age <= 23 -> -1f
            age <= 30 -> 0f
            age <= 33 -> -1.5f
            else -> -3.5f
        }
        return (base + spread(name) + ageAdj).coerceIn(25f, 94f)
    }

    /** Null si el plantel no sirve para jugar (pocos jugadores o sin arquero): ahí se inventa uno como antes. */
    fun build(club: Club, raw: List<RawPlayer>, today: LocalDate): List<SquadMember>? {
        val seen = HashSet<String>()
        val members = raw.filter { it.name.isNotBlank() && seen.add(fold(it.name)) }.map {
            val age = ageOf(it.birth, today)
            SquadMember(it.name.trim(), shortName(it.name, it.short), it.line.coerceIn(0, 3), age, skillOf(club, it.line, it.name, age))
        }
        if (members.size < 14 || members.count { it.line == 0 } < 1 || members.count { it.line == 1 } < 3 ||
            members.count { it.line == 2 } < 3 || members.count { it.line == 3 } < 2
        ) return null
        return members
    }

    /** Pone el plantel real a cada club que lo tenga en [sources]; los demás siguen con plantel inventado. */
    fun assign(clubs: List<Club>, sources: Map<String, RawSquad>, today: LocalDate): List<Club> =
        clubs.map { c ->
            if (c.country.isEmpty()) c
            else sources[clubKey(c.country, c.name)]?.let { src -> build(c, src.players, today) }?.let { c.copy(squad = it) } ?: c
        }

    /** Distancia entre nombres de club, para decidir si dos son el mismo (por si la fuente escribe distinto). */
    internal fun sameClub(a: String, b: String) = abs(a.length - b.length) < 12 && fold(a) == fold(b)
}
