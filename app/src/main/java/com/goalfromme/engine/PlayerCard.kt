package com.goalfromme.engine

import kotlin.random.Random

/**
 * La ficha "de revista" de un jugador para el DT: estrellas en vez de números. Todo sale del nivel, la edad, la línea y
 * el nombre (para que sea siempre la misma ficha), así que no hay que guardar nada nuevo en la partida.
 *
 * [stars] y las estrellas de cada atributo van de 1 a 5, de a media. Son **globales**: un jugador de un club chico de
 * Colombia anda por 1½–2½ y uno de la Premier por 4–5, porque el nivel que las decide ya compara a todos en la misma escala.
 */
data class PlayerCard(
    val stars: Float,
    /** Hasta dónde puede llegar (igual a [stars] si ya está en su techo). */
    val potential: Float,
    val style: String,
    val styleBlurb: String,
    val traits: List<String>,
    /** Cuatro atributos de su puesto, con estrellas. */
    val attrs: List<Pair<String, Float>>,
    val ageLabel: String,
)

object PlayerCards {
    /** Nivel global en estrellas: 44 → 1, 54 → 2, 64 → 3, 74 → 4, 84 o más → 5 (de a media estrella). */
    fun stars(skill: Float): Float = (Math.round((skill - 34f) / 10f * 2f) / 2f).coerceIn(1f, 5f)

    fun ageLabel(age: Int): String = when {
        age <= 21 -> "Promesa"
        age <= 24 -> "Joven"
        age <= 30 -> "En su mejor momento"
        age <= 33 -> "Experimentado"
        else -> "Veterano"
    }

    /** Cuánto le queda por crecer, según la edad. */
    private fun growth(age: Int): Float = when {
        age <= 19 -> 14f
        age <= 21 -> 10f
        age <= 23 -> 7f
        age <= 25 -> 4f
        age <= 27 -> 2f
        else -> 0f
    }

    private class Style(val name: String, val blurb: String, val key: Int)

    /** Atributos y formas de jugar por línea (0 arquero … 3 delantero). [Style.key] es el atributo que destaca. */
    private val ATTRS: List<List<String>> = listOf(
        listOf("Reflejos", "Juego aéreo", "Con los pies", "Achique"),
        listOf("Marca", "Juego aéreo", "Velocidad", "Salida"),
        listOf("Pase", "Visión", "Marca", "Resistencia"),
        listOf("Definición", "Velocidad", "Regate", "Juego aéreo"),
    )
    private val STYLES: List<List<Style>> = listOf(
        listOf(
            Style("Gato", "Atajadas imposibles abajo. Sufre con los centros.", 0),
            Style("Dueño del área", "Sale a todo lo que vuela y manda a la defensa.", 1),
            Style("Líbero", "Juega lejos del arco y saca con los pies.", 2),
            Style("Pared", "En el mano a mano se agranda.", 3),
        ),
        listOf(
            Style("Muro", "No pasa nadie. Con la pelota, lo justo.", 0),
            Style("Torre", "Gana todo por arriba, en las dos áreas.", 1),
            Style("Lateral volador", "Sube y baja toda la banda.", 2),
            Style("Salida limpia", "El primer pase sale siempre bien.", 3),
        ),
        listOf(
            Style("Cerebro", "El equipo juega al ritmo que él marca.", 0),
            Style("Enganche", "Ve el pase que nadie ve.", 1),
            Style("Recuperador", "Corta, muerde y entrega corto.", 2),
            Style("Motor", "Corre los 90 minutos como si fueran 10.", 3),
        ),
        listOf(
            Style("Killer del área", "Dos toques y adentro. No lo busques fuera del área.", 0),
            Style("Velocista", "Al espacio es imparable.", 1),
            Style("Gambeteador", "Encara siempre, a veces de más.", 2),
            Style("Nueve de referencia", "Aguanta, baja la pelota y gana por arriba.", 3),
        ),
    )
    private val TRAITS = listOf(
        "Zurdo", "Pegada", "Líder", "Pulmón", "Temperamental", "De cristal", "Cabeceador", "Frío en el área", "Trabajador", "Pícaro", "Tiros libres", "Lento al arrancar",
    )

    fun of(name: String, line: Int, age: Int, skill: Float): PlayerCard {
        val l = line.coerceIn(0, 3)
        val r = Random(name.hashCode().toLong() * 31L + l)
        val base = stars(skill)
        val style = STYLES[l][r.nextInt(4)]
        val weak = (0..3).filter { it != style.key }[r.nextInt(3)]
        val attrs = ATTRS[l].mapIndexed { i, label ->
            val d = when (i) {
                style.key -> 1f
                weak -> if (r.nextBoolean()) -.5f else -1f
                else -> if (r.nextBoolean()) .5f else 0f
            }
            label to (base + d).coerceIn(1f, 5f)
        }
        val potential = maxOf(base, stars(skill + growth(age) + r.nextFloat() * 4f))
        val traits = TRAITS.shuffled(r).take(2)
        return PlayerCard(base, potential, style.name, style.blurb, traits, attrs, ageLabel(age))
    }
}
