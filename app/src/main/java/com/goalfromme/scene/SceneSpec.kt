package com.goalfromme.scene

import com.goalfromme.model.Attr
import com.goalfromme.model.Appearance
import com.goalfromme.model.Trait
import kotlinx.serialization.Serializable

enum class SceneType(val label: String, val defensive: Boolean = false) {
    BREAKAWAY("Mano a mano"),
    EDGE_SHOT("Remate de media distancia"),
    ONE_TWO("Pared"),
    THROUGH_BALL("Pase filtrado"),
    CUTBACK("Centro desde la banda"),
    TAP_IN("Pelota en el área"),
    DRIBBLE_DUEL("Encare"),
    FREE_KICK("Tiro libre"),
    PENALTY("Penal"),
    CORNER_HEADER("Córner a favor"),
    /** El córner lo pateas tú: el centro va a la cabeza de un compañero. */
    CORNER_KICK("Córner: lo pateas tú"),
    /** Despejan un centro y la pelota te cae del cielo en la puerta del área: de volea. */
    VOLLEY("Volea en la puerta del área"),
    RECOVERY("Contragolpe rival", true),
    AERIAL_DEFENSE("Córner en contra", true),
}

/** Sonidos que la cinemática pide a la pantalla: un golpe suave (pase, centro) o un remate. */
enum class SceneSound { PASS, SHOT }

enum class SceneOutcome(val headline: String, val good: Boolean) {
    GOAL("¡GOOOOOL!", true),
    ASSIST("¡ASISTENCIA!", true),
    SAVED("¡LA SACÓ EL ARQUERO!", false),
    MISSED("¡AFUERA!", false),
    POST("¡AL PALO!", false),
    BLOCKED("¡BLOQUEADA!", false),
    TACKLED("TE LA QUITARON", false),
    INTERCEPTED("PASE CORTADO", false),
    BAD_PASS("PASE LARGO", false),
    LOST_DUEL("GANÓ LA MARCA", false),
    MATE_MISSED("BUEN PASE, SIN PREMIO", true),
    FOUL_WON("¡FALTA A FAVOR!", true),
    WON_BALL("¡QUÉ CIERRE!", true),
    CLEARED("¡DESPEJADA!", true),
    KEEPER_RESCUE("SALVÓ EL ARQUERO", false),
    RIVAL_MISSED("SE SALVARON", true),
    CONCEDED("GOL DEL RIVAL", false),
    FOUL_COMMITTED("FALTA COMETIDA", false),
}

enum class Weather(val label: String) {
    SOL("Sol"), NUBLADO("Nublado"), LLUVIA("Lluvia"), TORMENTA("Tormenta"), VIENTO("Viento fuerte"), NIEBLA("Niebla"),
}

enum class TimeOfDay(val label: String) {
    MEDIODIA("Mediodía"), TARDE("Tarde"), ATARDECER("Atardecer"), NOCHE("Noche"),
}

enum class PitchState(val label: String) {
    IMPECABLE("Césped impecable"), GASTADO("Cancha gastada"), BARRO("Barro"), RESECO("Pasto reseco"),
}

enum class Side { ME, MATE, RIVAL, KEEPER }

enum class Role { NONE, RUNNER, MARKER, CHASER, WALL, TAKER, KEEPER, TARGET }

data class ActorSpec(
    val side: Side,
    val name: String,
    val short: String,
    val number: Int,
    val skill: Float,
    val x: Float,
    val y: Float,
    val role: Role = Role.NONE,
    val runX: Float? = null,
    val runY: Float? = null,
    /** Color de pelo/piel de relleno para que los rivales no sean todos iguales. */
    val looks: Int = 0,
)

data class SceneEnv(
    val weather: Weather,
    val time: TimeOfDay,
    val pitch: PitchState,
    val tier: Int,
    val crowd: Float,
    val windX: Float,
    val myPrimary: Long,
    val mySecondary: Long,
    val rivalPrimary: Long,
    val rivalSecondary: Long,
    val homePrimary: Long,
    val awayPrimary: Long,
    val stadium: String,
)

/** Estadísticas efectivas del jugador en este minuto: ya incluyen forma, cansancio y ánimo. */
data class SceneStats(
    val values: Map<Attr, Float>,
    val traits: Set<Trait>,
    val look: Appearance,
    val leftFooted: Boolean,
    val skills: Set<com.goalfromme.model.Skill> = emptySet(),
) {
    operator fun get(a: Attr): Float = values[a] ?: 40f
}

data class SceneSpec(
    val type: SceneType,
    val seed: Long,
    val minute: Int,
    val score: String,
    val actors: List<ActorSpec>,
    val side: Float,
    val env: SceneEnv,
    val stats: SceneStats,
    val myName: String,
    val myNumber: Int,
    val rivalName: String,
    /** 0..1: lo que pesa la jugada. Sube el error de quien tiene poco temple. */
    val tension: Float,
    val keeperBias: Float,
    val signature: Long,
    val introTitle: String,
    val introLine: String,
    val stylePressure: Float,
)

/** Se puede guardar: es lo que se anota de cada jugada para poder retomar un partido (ver `engine/LiveMatch.kt`). */
@Serializable
data class SceneResult(
    val type: SceneType,
    val minute: Int,
    val outcome: SceneOutcome,
    val line: String,
    val keyAttr: Attr?,
    val keyValue: Int,
    val explanation: String,
    val ratingDelta: Float,
    val shots: Int = 0,
    val onTarget: Int = 0,
    val passes: Int = 0,
    val passesBad: Int = 0,
    val keyPasses: Int = 0,
    val dribblesWon: Int = 0,
    val dribblesLost: Int = 0,
    val tacklesWon: Int = 0,
    val tacklesLost: Int = 0,
    val shotSide: Int = 0,
    val followUp: SceneType? = null,
    val yellowCard: Boolean = false,
    val scorerMate: String? = null,
    val nemesis: String? = null,
    /** Habilidades especiales que salieron en la jugada. */
    val skillsUsed: List<String> = emptyList(),
    /** Cómo salió cada gesto que hizo la persona en la jugada (vacío si se jugó sola). */
    val touches: List<TouchNote> = emptyList(),
)
