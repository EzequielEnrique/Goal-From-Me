package com.goalfromme.model

/**
 * Habilidades especiales: se desbloquean solas cuando una estadística llega a cierto valor y después
 * aparecen en las jugadas (a veces: no siempre sale lo que uno quiere).
 */
enum class Skill(val label: String, val attr: Attr, val need: Int, val blurb: String, val passive: Boolean = false) {
    PISADA("La pisada", Attr.DRIBBLING, 50, "Pisa la pelota y clava al marcador. Más chances de gambetear."),
    TACO("Taco", Attr.PASSING, 52, "Pase de taco cuando hay poco espacio."),
    VASELINA("Vaselina", Attr.SHOOTING, 54, "Pique por arriba del arquero cuando sale a achicar."),
    BARRIDA("Barrida limpia", Attr.DEFENDING, 54, "Los cierres con barrida ganan la pelota más seguido."),
    CANO("Caño", Attr.DRIBBLING, 58, "Se la pasa entre las piernas al rival."),
    PALOMITA("Palomita", Attr.PHYSICAL, 60, "Cabezazo en palomita, volando de cabeza."),
    ARRANQUE("Cambio de ritmo", Attr.PACE, 60, "Arranca más rápido cuando lleva la pelota.", passive = true),
    PASE_QUIRURGICO("Pase quirúrgico", Attr.PASSING, 62, "Pases mucho más precisos.", passive = true),
    VOLEA("Volea", Attr.SHOOTING, 62, "Le pega de aire a las pelotas altas sin dejarla caer."),
    CHILENA("Chilena", Attr.SHOOTING, 70, "Gol de chilena: difícil, pero inolvidable."),
    ELASTICO("Elástico", Attr.DRIBBLING, 70, "Amaga para un lado y sale para el otro: deja pagando al defensor."),
    RABONA("Rabona", Attr.PASSING, 70, "Pase de rabona, con la pierna cruzada por detrás."),
}

object Skills {
    fun unlocked(p: PlayerState): List<Skill> = Skill.entries.filter { p.attr(it.attr) >= it.need }

    fun isUnlocked(p: PlayerState, s: Skill) = p.attr(s.attr) >= s.need

    /** La habilidad todavía bloqueada a la que le faltan menos puntos de estadística (null si ya tienes todas). */
    fun next(p: PlayerState): Skill? =
        Skill.entries.filter { !isUnlocked(p, it) }.minByOrNull { it.need - p.attr(it.attr) }
}
