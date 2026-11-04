package com.goalfromme.model

/**
 * Estilo de juego: sale solo de tus estadísticas (la forma del hexágono). Encaja mejor o peor con cómo juega tu club
 * y eso se nota en la confianza del DT.
 */
enum class PlayStyle(
    val label: String,
    val blurb: String,
    val weights: Map<Attr, Float>,
    val fits: Set<ClubStyle>,
    val clashes: Set<ClubStyle>,
) {
    VELOCISTA(
        "Velocista", "Vive de la carrera: espacios, contragolpes y diagonales.",
        mapOf(Attr.PACE to 1f, Attr.DRIBBLING to .35f, Attr.SHOOTING to .2f),
        setOf(ClubStyle.CONTRA, ClubStyle.PRESION), setOf(ClubStyle.BLOQUE_BAJO),
    ),
    GAMBETEADOR(
        "Gambeteador", "Encara y desequilibra: el uno contra uno es su casa.",
        mapOf(Attr.DRIBBLING to 1f, Attr.PACE to .4f, Attr.PASSING to .2f),
        setOf(ClubStyle.POSESION, ClubStyle.CONTRA), setOf(ClubStyle.FISICO),
    ),
    ARMADOR(
        "Armador", "Piensa el juego: pases filtrados, pausa y visión.",
        mapOf(Attr.PASSING to 1f, Attr.COMPOSURE to .45f, Attr.DRIBBLING to .2f),
        setOf(ClubStyle.POSESION), setOf(ClubStyle.CONTRA, ClubStyle.FISICO),
    ),
    REMATADOR(
        "Rematador", "Define con frialdad: el área es su lugar en el mundo.",
        mapOf(Attr.SHOOTING to 1f, Attr.COMPOSURE to .4f, Attr.PHYSICAL to .15f),
        setOf(ClubStyle.POSESION, ClubStyle.CONTRA), setOf(ClubStyle.BLOQUE_BAJO),
    ),
    CORTADOR(
        "Cortador", "Anticipa, marca y recupera: le gusta ganar la pelota.",
        mapOf(Attr.DEFENDING to 1f, Attr.PHYSICAL to .4f, Attr.COMPOSURE to .15f),
        setOf(ClubStyle.BLOQUE_BAJO, ClubStyle.PRESION), setOf(ClubStyle.POSESION),
    ),
    TORRE(
        "Torre", "Fuerza y presencia: gana por arriba y aguanta cualquier choque.",
        mapOf(Attr.PHYSICAL to 1f, Attr.SHOOTING to .3f, Attr.DEFENDING to .3f),
        setOf(ClubStyle.FISICO, ClubStyle.BLOQUE_BAJO), setOf(ClubStyle.POSESION),
    ),
    EQUILIBRADO(
        "Equilibrado", "Sin una virtud que sobresalga: todavía no definiste tu juego.",
        emptyMap(), emptySet(), emptySet(),
    ),
    ;

    /** 1 si encaja con el estilo del club, -1 si choca, 0 si es indiferente. */
    fun fit(club: ClubStyle): Int = when (club) {
        in fits -> 1
        in clashes -> -1
        else -> 0
    }

    /** Apodos que "tienen sentido" para ese estilo: el público te bautiza por cómo juegas. */
    val nicknames: List<String>
        get() = when (this) {
            VELOCISTA -> listOf("El Rayo", "La Flecha", "El Cohete", "El Relámpago")
            GAMBETEADOR -> listOf("El Mago", "El Duende", "El Brujo", "El Gambeta")
            ARMADOR -> listOf("El Cerebro", "El Maestro", "El Director", "El Profe")
            REMATADOR -> listOf("El Killer", "El Cañón", "El Verdugo", "El Matador")
            CORTADOR -> listOf("La Muralla", "El Candado", "El Escudo", "El Sheriff")
            TORRE -> listOf("El Toro", "El Tanque", "El Roble", "El Gigante")
            EQUILIBRADO -> listOf("El Pibe", "El Capi", "El Todoterreno", "El Obrero")
        }

    companion object {
        fun of(p: PlayerState): PlayStyle {
            val core = listOf(Attr.PACE, Attr.SHOOTING, Attr.PASSING, Attr.DRIBBLING, Attr.DEFENDING, Attr.PHYSICAL)
            val mean = core.sumOf { p.attr(it).toDouble() }.toFloat() / core.size
            val best = entries.filter { it != EQUILIBRADO }.maxBy { st ->
                st.weights.entries.sumOf { (a, w) -> (w * (p.attr(a) - mean)).toDouble() }
            }
            val peak = best.weights.entries.sumOf { (a, w) -> (w * (p.attr(a) - mean)).toDouble() }
            return if (peak < 6.0) EQUILIBRADO else best
        }
    }
}
