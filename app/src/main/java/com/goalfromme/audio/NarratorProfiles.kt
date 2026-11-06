package com.goalfromme.audio

import com.goalfromme.i18n.Lang
import kotlin.random.Random

/** Cuánta emoción lleva lo que se dice. */
enum class Mood { CALM, NORMAL, EXCITED, SHOUT, GROAN }

/**
 * Un relator: cómo suena (voz, tono y ritmo), cuánto dramatiza y qué muletillas usa. Cada liga tiene el suyo.
 * Las voces del teléfono no dicen si son de hombre o de mujer: por eso todos hablan grave y el jugador puede elegir
 * la voz que prefiera en Ajustes.
 */
class NarratorProfile(
    val id: String,
    val name: String,
    /** Etiquetas de idioma en orden de preferencia ("es-AR", "es-US", "es-419"…). */
    val esLocales: List<String>,
    val enLocales: List<String>,
    /** Tono (1 = el normal de la voz; menos de 1 = más grave) y ritmo. */
    val pitch: Float,
    val rate: Float,
    /** Cuánto exagera la entonación: 1 normal, 1.3 muy teatral. */
    val drama: Float,
    /** Voces neuronales de Google Cloud (si el jugador pone su clave): una en español y una en inglés. */
    val cloudEs: String,
    val cloudEn: String,
    /** Muletillas de emoción, antes de lo que pasa. */
    val hypeEs: List<String>,
    val hypeEn: List<String>,
    val goalEs: List<String>,
    val goalEn: List<String>,
    val concededEs: List<String>,
    val concededEn: List<String>,
) {
    fun hype(lang: Lang, r: Random): String = (if (lang == Lang.ES) hypeEs else hypeEn).random(r)
    fun goal(lang: Lang, r: Random): String = (if (lang == Lang.ES) goalEs else goalEn).random(r)
    fun conceded(lang: Lang, r: Random): String = (if (lang == Lang.ES) concededEs else concededEn).random(r)
}

object NarratorProfiles {
    private val EN_GENERIC_HYPE = listOf("Oh, what a moment!", "Unbelievable!", "Here we go!", "Oh my word!", "Listen to the crowd!")
    private val EN_GOALS = listOf("Gooooal! Goal, goal, goal!", "And it's in! Goooooal!", "Gooal! What a goal!", "He's done it! Goooal!")
    private val EN_CONCEDED = listOf("The rival scores. Ouch.", "A goal for them. That hurts.", "Oh no. They've scored.")

    val ARGENTINA = NarratorProfile(
        "AR", "El Tano", listOf("es-AR", "es-US", "es-419", "es-MX"), listOf("en-US", "en-GB"), .84f, 1.07f, 1.3f,
        "es-US-Neural2-B", "en-US-Neural2-J",
        listOf("¡Qué barbaridad!", "¡Ay, ay, ay!", "¡Mamita querida!", "¡Atención, atención!", "¡Qué jugada, por favor!"),
        EN_GENERIC_HYPE,
        listOf("¡Gooooool! ¡Gol, gol, gol! ¡Qué golazo!", "¡Y es gooool! ¡Gooooool, por favor!", "¡Adentro, adentro! ¡Gooooool!", "¡Se grita, se grita! ¡Gooool!"),
        EN_GOALS,
        listOf("Gol de ellos. Qué lástima.", "Gol del rival. Duele.", "Ay, no. Nos hicieron el gol."), EN_CONCEDED,
    )

    private val RIOPLATENSE = NarratorProfile(
        "UY", "El Charrúa", listOf("es-UY", "es-AR", "es-US", "es-419"), listOf("en-US", "en-GB"), .87f, 1.04f, 1.15f,
        "es-US-Neural2-C", "en-GB-Neural2-D",
        listOf("¡Ojo, ojo!", "¡Atención!", "¡Qué lindo!", "¡Madre mía!"),
        EN_GENERIC_HYPE,
        listOf("¡Gooooool! ¡Qué golazo!", "¡Gol, gol, gol! ¡Gooool!", "¡Y se abre el marcador! ¡Gooool!"),
        EN_GOALS,
        listOf("Gol del rival. Se complica.", "Nos hicieron el gol. Duele."), EN_CONCEDED,
    )

    private val ANDINO = NarratorProfile(
        "CL", "El Andino", listOf("es-CL", "es-US", "es-419", "es-MX"), listOf("en-US", "en-GB"), .9f, 1.03f, 1.1f,
        "es-US-Neural2-B", "en-US-Neural2-D",
        listOf("¡Increíble!", "¡Cuidado, cuidado!", "¡Qué jugada!", "¡Atento ahí!"),
        EN_GENERIC_HYPE,
        listOf("¡Gooooool! ¡Qué golazo!", "¡Gol, gol! ¡Gooool!", "¡Adentro! ¡Gooooool!"),
        EN_GOALS,
        listOf("Gol del rival. Qué pena.", "Nos hicieron el gol."), EN_CONCEDED,
    )

    private val CARIBE_ANDINO = NarratorProfile(
        "CO", "El Paisa", listOf("es-CO", "es-US", "es-419", "es-MX"), listOf("en-US", "en-GB"), .88f, 1.06f, 1.2f,
        "es-US-Neural2-C", "en-US-Neural2-J",
        listOf("¡Ay, hermano!", "¡Qué belleza!", "¡Uy, uy, uy!", "¡Qué jugadón!"),
        EN_GENERIC_HYPE,
        listOf("¡Gooooool! ¡Qué belleza de gol!", "¡Gol, gol, gol! ¡Gooool!", "¡Uy, qué golazo! ¡Gooooool!"),
        EN_GOALS,
        listOf("Gol de ellos, hermano. Qué dolor.", "Nos hicieron el gol. Uy."), EN_CONCEDED,
    )

    private val MEXICO = NarratorProfile(
        "MX", "El Chilango", listOf("es-MX", "es-US", "es-419"), listOf("en-US", "en-GB"), .88f, 1.1f, 1.25f,
        "es-US-Neural2-C", "en-US-Neural2-D",
        listOf("¡Aaah, caray!", "¡Qué barbaridad!", "¡Ándale!", "¡Increíble, amigos!"),
        EN_GENERIC_HYPE,
        listOf("¡Gooooool! ¡Gol, gol, gol! ¡Qué golazo!", "¡Y es gooool, amigos! ¡Gooooool!", "¡Adentro, adentro! ¡Goool!"),
        EN_GOALS,
        listOf("Gol del rival. Qué lástima, amigos.", "Nos hicieron el gol. Qué barbaridad."), EN_CONCEDED,
    )

    private val ESPANA = NarratorProfile(
        "ES", "El Madrileño", listOf("es-ES", "es-US", "es-419"), listOf("en-GB", "en-US"), .9f, 1.1f, 1.2f,
        "es-ES-Neural2-B", "en-GB-Neural2-B",
        listOf("¡Madre mía!", "¡Qué barbaridad!", "¡Increíble!", "¡Uf, qué jugada!", "¡Fíjate!"),
        listOf("Oh, what a moment!", "Unbelievable!", "Oh my word!", "What a piece of play!"),
        listOf("¡Gooooool! ¡Gol, gol, gol! ¡Madre mía, qué golazo!", "¡Y es gooool! ¡Gooooool!", "¡Dentro, dentro! ¡Gooool!"),
        EN_GOALS,
        listOf("Gol del rival. Qué faena.", "Nos han hecho el gol. Duele."), EN_CONCEDED,
    )

    private val EUROPA = NarratorProfile(
        "EU", "El Europeo", listOf("es-ES", "es-US", "es-419"), listOf("en-GB", "en-US"), .9f, 1.06f, 1.1f,
        "es-ES-Neural2-B", "en-GB-Neural2-B",
        listOf("¡Qué jugada!", "¡Increíble!", "¡Atención!", "¡Madre mía!"),
        listOf("Oh, what a moment!", "Unbelievable!", "Here we go!", "What a piece of play!"),
        listOf("¡Gooooool! ¡Qué golazo!", "¡Gol, gol! ¡Gooool!", "¡Adentro! ¡Gooooool!"),
        EN_GOALS,
        listOf("Gol del rival. Qué lástima.", "Nos hicieron el gol."), EN_CONCEDED,
    )

    private val INGLES = NarratorProfile(
        "EN", "The Pundit", listOf("es-ES", "es-US", "es-419"), listOf("en-GB", "en-US"), .88f, 1.04f, 1.15f,
        "es-ES-Neural2-B", "en-GB-Neural2-B",
        listOf("¡Qué jugada!", "¡Increíble!", "¡Atención, atención!"),
        listOf("Oh, what a ball!", "Unbelievable stuff!", "Oh, my word!", "Here comes the danger!"),
        listOf("¡Gooooool! ¡Qué golazo!", "¡Gol, gol, gol! ¡Gooool!"),
        listOf("Goal! What a strike!", "And it's in! Goooal!", "He's scored! What a goal!"),
        listOf("Gol del rival. Qué lástima."), EN_CONCEDED,
    )

    private val MUNDO = NarratorProfile(
        "WW", "El Mundial", listOf("es-US", "es-MX", "es-419", "es-ES"), listOf("en-US", "en-GB"), .9f, 1.05f, 1.1f,
        "es-US-Neural2-C", "en-US-Neural2-J",
        listOf("¡Qué jugada!", "¡Increíble!", "¡Atención!", "¡Ay, ay, ay!"),
        EN_GENERIC_HYPE,
        listOf("¡Gooooool! ¡Qué golazo!", "¡Gol, gol, gol! ¡Gooool!", "¡Y es gooool! ¡Gooooool!"),
        EN_GOALS,
        listOf("Gol del rival. Qué lástima.", "Nos hicieron el gol."), EN_CONCEDED,
    )

    val ALL = listOf(ARGENTINA, RIOPLATENSE, ANDINO, CARIBE_ANDINO, MEXICO, ESPANA, EUROPA, INGLES, MUNDO)

    /** El relator de cada liga ([key] es la clave de la liga real; null o desconocida: el argentino de siempre). */
    fun forLeague(key: String?): NarratorProfile = when (key) {
        "AR" -> ARGENTINA
        "UY", "PY" -> RIOPLATENSE
        "CL", "PE", "EC" -> ANDINO
        "CO" -> CARIBE_ANDINO
        "MX" -> MEXICO
        "ES" -> ESPANA
        "EN", "SC" -> INGLES
        "DE", "IT", "FR", "PT", "NL", "BE", "TR" -> EUROPA
        "BR", "US", "JP", "SA" -> MUNDO
        else -> ARGENTINA
    }
}

/**
 * Cómo se dice un texto: lo parte en frases y le da a cada una su tono, su ritmo y su pausa, para que no salga todo
 * plano. Lo usan la voz del teléfono y la voz neuronal.
 */
object Delivery {
    /** [pitch] y [rate] son multiplicadores sobre el perfil; [gapMs], la pausa después de la frase. */
    data class Chunk(val text: String, val pitch: Float, val rate: Float, val gapMs: Int, val loud: Boolean)

    private val SPLIT = Regex("(?<=[.!?…])\\s+")
    private val CAPS = Regex("\\b[A-ZÁÉÍÓÚÑ]{4,}\\b")
    private val STRETCH = Regex("(?i)([aeiouáéíóú])\\1{2,}")

    /** Quita lo que el sintetizador lee mal: símbolos y apóstrofos de minuto. Las MAYÚSCULAS gritadas pasan a minúsculas. */
    fun clean(text: String): String {
        var s = text.replace("'", " ").replace("✦", "").replace("…", "...").replace("·", ",").trim()
        s = CAPS.replace(s) { it.value.lowercase() }
        return s.replace(Regex("\\s{2,}"), " ")
    }

    fun shoutedIn(text: String) = CAPS.containsMatchIn(text)

    fun chunks(raw: String, mood0: Mood, drama: Float): List<Chunk> {
        val mood = if (mood0 < Mood.EXCITED && mood0 != Mood.GROAN && shoutedIn(raw)) Mood.EXCITED else mood0
        val parts = clean(raw).split(SPLIT).filter { it.isNotBlank() }
        val out = ArrayList<Chunk>()
        for ((i, p) in parts.withIndex()) {
            var pitch = 1f
            var rate = 1f
            var gap = 140
            val last = i == parts.lastIndex
            when (mood) {
                Mood.CALM -> { rate -= .04f; pitch -= .02f }
                Mood.EXCITED -> { pitch += .05f * drama; rate += .06f * drama }
                Mood.SHOUT -> { pitch += .08f * drama; rate += .04f * drama }
                Mood.GROAN -> { rate -= .12f; pitch -= .08f }
                Mood.NORMAL -> Unit
            }
            val end = p.trimEnd().lastOrNull()
            when (end) {
                '!' -> { pitch += .06f * drama; rate += .05f * drama; gap = 90 }
                '?' -> { pitch += .05f; gap = 160 }
                '.' -> { gap = if (p.endsWith("...")) 380 else 200; if (p.endsWith("...")) rate -= .08f else if (last) { pitch -= .04f; rate -= .03f } }
            }
            // "Goooool" se estira: más despacio para que se note.
            if (STRETCH.containsMatchIn(p)) rate -= .2f
            out += Chunk(p, pitch.coerceIn(.7f, 1.4f), rate.coerceIn(.6f, 1.5f), if (last) 0 else gap, mood == Mood.SHOUT || end == '!')
        }
        return out
    }
}
