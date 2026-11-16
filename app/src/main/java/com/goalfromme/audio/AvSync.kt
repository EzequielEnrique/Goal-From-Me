package com.goalfromme.audio

/**
 * El sonido sale un poquito antes que la imagen.
 *
 * Vroomen y Keetels (2010, "Perception of intersensory synchrony: a tutorial review") muestran que el cerebro junta un
 * sonido y una imagen como un solo evento dentro de una ventana de unas decenas de milisegundos, y que un sonido arrastra
 * hacia él el momento en que se percibe un destello ("ventriloquía temporal"). Un golpe que suena apenas antes de verse
 * se siente simultáneo y con más pegada; y como el audio del teléfono ya llega tarde (el SoundPool de Android suele
 * tardar entre 20 y 60 ms en sonar), disparar el sonido primero evita que el sonido llegue después de la imagen.
 *
 * Por eso los efectos (el destello, la sacudida, las partículas, los carteles) arrancan [LEAD_S] después del sonido que
 * los acompaña. El adelanto es chico a propósito: más grande, ya se nota el desfase. Este archivo no usa Android:
 * lo comparten la jugada (`scene/`) y las pantallas.
 */
object AvSync {
    /** Cuánto se adelanta el sonido a su animación, en segundos. */
    const val LEAD_S = .05f

    /** Lo mismo en milisegundos, para `delay` en las pantallas. */
    const val LEAD_MS = 50L
}
