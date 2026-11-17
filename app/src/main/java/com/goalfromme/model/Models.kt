package com.goalfromme.model

import kotlinx.serialization.Serializable

const val SEASON_DAYS = 140
const val ROUNDS_PER_SEASON = 18
const val START_AGE_DAYS = 16 * 365
const val RETIREMENT_AGE = 38

@Serializable
enum class Position(val label: String, val short: String, val blurb: String) {
    DELANTERO("Delantero", "DEL", "Vive del gol. Mano a mano, cabezazos y área chica."),
    EXTREMO("Extremo", "EXT", "Desborda por la banda, encara y asiste."),
    MEDIOCAMPISTA("Mediocampista", "MED", "Hace jugar al equipo: pases filtrados y remate de media distancia."),
    DEFENSOR("Defensor", "DEF", "Corta contragolpes y gana por arriba. Su partido es que no pase nada."),
}

@Serializable
enum class Attr(val label: String, val short: String) {
    PACE("Velocidad", "VEL"),
    SHOOTING("Definición", "DEF"),
    PASSING("Pase", "PAS"),
    DRIBBLING("Regate", "REG"),
    DEFENDING("Marca", "MAR"),
    PHYSICAL("Físico", "FIS"),
    COMPOSURE("Temple", "TEM"),
}

@Serializable
enum class Foot(val label: String) { DERECHO("Derecho"), ZURDO("Zurdo") }

@Serializable
enum class Celebration(val label: String) {
    BRAZOS("Brazos arriba"),
    AVION("El avioncito"),
    CIELO("Señalar al cielo"),
    PUNO("Puño cerrado"),
    SILENCIO("Silencio, por favor"),
    BEBE("Mecer al bebé"),
    CORAZON("Corazón"),
    BAILE("Baile de la victoria"),
    DESLIZE("Deslizarse de rodillas"),
    VOLTERETA("Voltereta"),
    OIDO("¿No los escucho?"),
    ESCUDO("Besar el escudo"),
    REY("Brazos cruzados"),
}

/** Rasgos: la parte de la personalización que cambia cómo juega. Se ganan muy de a poco. */
@Serializable
enum class Trait(val label: String, val blurb: String) {
    SANGRE_FRIA("Sangre fría", "Falla menos en los últimos 15 minutos de partidos parejos."),
    ROSCA("Pegada con rosca", "Mejor precisión en tiros libres."),
    CANONAZO("Cañonazo", "Remates un 8% más rápidos."),
    ULTIMO_PASE("Último pase", "Pases un 25% más precisos."),
    GAMBETA("Gambeta", "Es más difícil quitarle la pelota."),
    PULMON("Pulmón", "Los partidos gastan un 20% menos de energía."),
    OPORTUNISTA("Oportunista", "Le llegan más ocasiones por partido."),
    LIDER("Líder", "Se gana la confianza del DT más rápido."),
    MURO("Muro", "Gana más duelos defensivos y aéreos."),
}

@Serializable
data class Appearance(
    val skin: Int = 2,
    val hairStyle: Int = 1,
    val hairColor: Int = 0,
    val boots: Int = 0,
    val celebration: Celebration = Celebration.BRAZOS,
    /** 0 sin barba, 1 barba, 2 bigote, 3 perilla. */
    val facial: Int = 0,
    val headband: Boolean = false,
    /** Muñequeras: 0 ninguna, 1 izquierda, 2 derecha, 3 las dos. */
    val wrist: Int = 0,
    /** Color de vincha y muñequeras (índice de [Palette.accColors]). */
    val accColor: Int = 0,
    /** Mangas largas bajo la camiseta. */
    val sleeves: Boolean = false,
    /** Brazalete de capitán. No se elige: lo decide el club (ver `Captaincy`); se pone al armar la escena. */
    val armband: Boolean = false,
    val lowSocks: Boolean = false,
    /** Solo para el modo DT: 0 traje, 1 buzo del club, 2 campera. El jugador no lo usa. */
    val outfit: Int = 0,
)

@Serializable
data class PlayerState(
    val firstName: String,
    val lastName: String,
    val country: String,
    val position: Position,
    val foot: Foot,
    val number: Int,
    val look: Appearance,
    val attrs: Map<Attr, Float>,
    val potential: Float,
    val ageDays: Int = START_AGE_DAYS,
    val energy: Float = 90f,
    val form: Float = 50f,
    val morale: Float = 60f,
    val injuryDays: Int = 0,
    val traits: List<Trait> = emptyList(),
    val traitPoints: Int = 0,
    val nextTraitAt: Int = 50,
    val ownedBoots: List<Int> = listOf(0),
    /** Cómo te nombra el relator. Vacío: tu apellido (hasta que el público te ponga uno). */
    val nickname: String = "",
    val nicknameAuto: Boolean = false,
) {
    val fullName get() = "$firstName $lastName"
    val callName get() = nickname.ifBlank { lastName }
    val age get() = ageDays / 365
    val isInjured get() = injuryDays > 0
    fun attr(a: Attr): Float = attrs[a] ?: 40f
    fun has(t: Trait) = t in traits
}

@Serializable
enum class ClubStyle(val label: String) {
    PRESION("Presión alta"),
    CONTRA("Contragolpe"),
    POSESION("Posesión"),
    FISICO("Juego físico"),
    BLOQUE_BAJO("Bloque bajo"),
}

@Serializable
data class Club(
    val id: Int,
    val name: String,
    val short: String,
    val city: String,
    val stadium: String,
    val tier: Int,
    val attack: Float,
    val defense: Float,
    val style: ClubStyle,
    val primary: Long,
    val secondary: Long,
    val seed: Long,
    /** País del club cuando es real (vacío en los ficticios): decide los nombres del plantel. */
    val country: String = "",
    /** 0 chico, 1 mediano, 2 grande, 3 gigante dentro de su liga; -1 si no se calculó. Es interno: el jugador no lo ve. */
    val prestige: Int = -1,
    /** Plantel con nombres reales (vacío: se inventa a partir de [seed], como siempre). Cambia con el tiempo: pases, cesiones, retiros. */
    val squad: List<SquadMember> = emptyList(),
) {
    val quality get() = (attack + defense) / 2f
}

@Serializable
data class Fixture(val home: Int, val away: Int, val homeGoals: Int? = null, val awayGoals: Int? = null) {
    val played get() = homeGoals != null
}

@Serializable
data class TableRow(
    val clubId: Int,
    val played: Int = 0,
    val won: Int = 0,
    val drawn: Int = 0,
    val lost: Int = 0,
    val gf: Int = 0,
    val ga: Int = 0,
) {
    val points get() = won * 3 + drawn
    val diff get() = gf - ga
}

@Serializable
data class League(
    val tier: Int,
    val name: String,
    val clubIds: List<Int>,
    val rounds: List<List<Fixture>>,
    val table: List<TableRow>,
)

@Serializable
data class SeasonStats(
    val season: Int,
    val clubName: String,
    val tier: Int,
    val apps: Int = 0,
    val starts: Int = 0,
    val minutes: Int = 0,
    val goals: Int = 0,
    val assists: Int = 0,
    val ratingSum: Float = 0f,
    val motm: Int = 0,
    val yellows: Int = 0,
    val reds: Int = 0,
    val startOverall: Int = 0,
    val endOverall: Int = 0,
    val finalPosition: Int = 0,
    /** Modo DT: resultados del equipo con uno en el banco (en ese modo [apps] son partidos dirigidos y [goals] goles a favor). */
    val wins: Int = 0,
    val draws: Int = 0,
    val losses: Int = 0,
    val goalsAgainst: Int = 0,
) {
    val avgRating get() = if (apps == 0) 0f else ratingSum / apps
    val points get() = wins * 3 + draws
}

@Serializable
enum class DiaryKind { HITO, PARTIDO, MERCADO, VIDA, LESION }

@Serializable
data class DiaryEntry(val day: Int, val title: String, val text: String, val kind: DiaryKind)

/** Lo que el arquero rival "sabe" de ti: se alimenta de hacia dónde sueles rematar. */
@Serializable
data class Habits(
    val shotsLeft: Int = 0,
    val shotsRight: Int = 0,
) {
    val keeperBias: Float
        get() {
            val total = shotsLeft + shotsRight
            if (total < 6) return 0f
            return ((shotsRight - shotsLeft).toFloat() / total).coerceIn(-1f, 1f)
        }
}

/** Memoria del director de IA sobre cada rival: alimenta revanchas y titulares. */
@Serializable
data class RivalNote(
    val goalsFor: Int = 0,
    val goalsAgainst: Int = 0,
    val myGoals: Int = 0,
    val rating: Float = 0f,
    val nemesis: String? = null,
    val nemesisSeason: Int = 0,
)

@Serializable
data class PendingEvent(
    val id: String,
    val title: String,
    val text: String,
    val optionA: String,
    val optionB: String,
)

/** Contrato vigente: lo que se cobra, cada cuánto, hasta cuándo y qué hay que cumplir para renovar. */
@Serializable
data class Contract(
    val clubId: Int,
    /** Sueldo mensual: se cobra una vez por mes, 12 pagos por temporada (una temporada del juego es un año). */
    val monthlyWage: Long,
    /** Última temporada que cubre el contrato. */
    val endSeason: Int,
    val signingBonus: Long = 0,
    val perAppearance: Long = 0,
    val perGoal: Long = 0,
    val perAssist: Long = 0,
    /** Lo que otro club tendría que pagar para llevarte. Es informativo: se cobra cuando te vendes. */
    val releaseClause: Long = 0,
    val role: String = "Promesa",
    /** Para que te ofrezcan renovar con mejora: partidos jugados y nota media en la última temporada. */
    val renewMinApps: Int = 8,
    val renewMinRating: Float = 6.3f,
    /** Aumento de sueldo (%) que ofrece el club si cumples. */
    val renewRaise: Int = 15,
    /** Si el club puede mandarte a préstamo a otro equipo. */
    val loanClause: Boolean = false,
)

/** Estás cedido: sigue valiendo el contrato de [parentId] y vuelves al terminar [untilSeason]. */
@Serializable
data class Loan(val parentId: Int, val untilSeason: Int)

/**
 * Una copa que juega tu club esta temporada. Puede tener fase de grupos (cuatro clubes, seis fechas) y después una llave
 * de eliminación directa a un partido. Cada partido cae en un día fijo de la semana (martes, miércoles o jueves).
 */
@Serializable
data class CupRun(
    val id: String,
    val name: String,
    val continental: Boolean,
    /** Día de la semana del partido: 0 lunes … 6 domingo. */
    val dow: Int = 2,
    /** Semana (1..18) en que se juega cada fase (primero las fechas de grupo, si hay). */
    val weeks: List<Int>,
    val stages: List<String>,
    /** Rival de cada fase; -1 hasta que se sortea (la llave después de un grupo). */
    val opps: List<Int>,
    val homes: List<Boolean>,
    val stage: Int = 0,
    val alive: Boolean = true,
    val champion: Boolean = false,
    val note: String = "",
    /** Fechas de fase de grupos (0 si es llave directa). */
    val groupMatches: Int = 0,
    /** Los cuatro clubes del grupo, tu club primero. */
    val group: List<Int> = emptyList(),
    val table: List<TableRow> = emptyList(),
    /** Clubes de donde se sortea la llave después del grupo. */
    val pool: List<Int> = emptyList(),
) {
    val finished get() = !alive || stage >= weeks.size
    val stageName get() = stages.getOrElse(stage) { "" }
    val inGroup get() = alive && stage < groupMatches
    /** Día de la temporada (0..139) del partido de la fase actual. */
    val matchDay get() = (weeks[stage] - 1) * 7 + dow
}

@Serializable
data class TransferOffer(
    val clubId: Int,
    val contract: Contract,
    val role: String,
    val pitch: String,
    /** Cesión que propone tu club: vuelves al terminar la temporada. */
    val loan: Boolean = false,
    /** Renovación que propone tu club actual. */
    val renewal: Boolean = false,
    /** Propuesta del mercado de invierno (a mitad de temporada): el cambio de club es inmediato. */
    val midSeason: Boolean = false,
) {
    val weeklyWage get() = contract.monthlyWage / 4
}

/** Una misión del día: lo que hay que hacer está en `Rewards.POOL`; [baseline] es el valor de la métrica cuando se asignó. */
@Serializable
data class MissionState(val id: String, val baseline: Int, val claimed: Boolean = false)

/**
 * Recompensa diaria y misiones. Los días son los del calendario real del teléfono (días desde 1970), no los del juego:
 * es lo que da una razón para volver cada día.
 */
@Serializable
data class DailyBoard(
    /** Último día real en que se cobró la recompensa diaria (-1: nunca). */
    val lastClaimDay: Int = -1,
    /** Días seguidos cobrando; si se salta un día vuelve a 1. */
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val claims: Int = 0,
    /** Día real al que pertenecen las misiones de abajo. */
    val missionDay: Int = -1,
    val missions: List<MissionState> = emptyList(),
    val missionsDone: Int = 0,
    /** La última noticia del diario que se vio en la bienvenida ("día|título"): lo de después es lo nuevo. */
    val newsSeen: String = "",
)

@Serializable
data class Career(
    val seed: Long,
    val day: Int = 0,
    val season: Int = 1,
    val player: PlayerState,
    val clubs: List<Club>,
    val leagues: List<League>,
    val clubId: Int,
    val trust: Float = 6f,
    val reputation: Float = 0f,
    val money: Long = 0,
    val contract: Contract = Contract(clubId = 0, monthlyWage = 160, endSeason = 3),
    val loan: Loan? = null,
    val cups: List<CupRun> = emptyList(),
    val cupNote: String? = null,
    /** Tu club rescindió el contrato: no cobras ni juegas hasta firmar con otro. */
    val freeAgent: Boolean = false,
    /** Compras de la tienda (ids) y la última temporada en que se compró lo que se puede repetir. */
    val owned: Set<String> = emptySet(),
    val shopSeason: Map<String, Int> = emptyMap(),
    /** Alquileres de la tienda: id del producto → día (de la carrera) en que vence. Ver `engine/Shop.kt`. */
    val rented: Map<String, Int> = emptyMap(),
    val chapter: Int = 1,
    val stats: SeasonStats,
    val history: List<SeasonStats> = emptyList(),
    val diary: List<DiaryEntry> = emptyList(),
    /** Firmas de partidos y jugadas ya vistos: el director de IA nunca las repite. */
    val ledger: List<Long> = emptyList(),
    val habits: Habits = Habits(),
    val rivalNotes: Map<Int, RivalNote> = emptyMap(),
    val weekFocus: Map<String, Int> = emptyMap(),
    val milestones: Set<String> = emptySet(),
    val pendingEvent: PendingEvent? = null,
    val pendingOffers: List<TransferOffer> = emptyList(),
    val lastSceneType: String? = null,
    val recentRatings: List<Float> = emptyList(),
    val suspended: Boolean = false,
    val yellowAccum: Int = 0,
    val retired: Boolean = false,
    /** Clave de la liga real elegida al crear el jugador (AR, EN, ES…); null en el mundo ficticio. */
    val realWorld: String? = null,
    /** Club que te dio la cinta de capitán (-1: ninguno). */
    val captainClubId: Int = -1,
    /** Ids de los logros ya conseguidos (ver `engine/Achievements.kt`). */
    val achievements: Set<String> = emptySet(),
    /** Contadores que solo suben (victorias, sesiones con nota A, títulos…): de ahí salen logros y misiones. Ver `engine/Metrics.kt`. */
    val counters: Map<String, Int> = emptyMap(),
    /** Recompensa diaria y misiones del día (en tiempo real, no en días del juego). */
    val board: DailyBoard = DailyBoard(),
    /** Qué historia es: la de un jugador (lo de siempre) o la de un director técnico. */
    val mode: CareerMode = CareerMode.JUGADOR,
    /**
     * El diario del juego: pases, préstamos, retiros, chismes, resultados y lo que pasa contigo (las últimas
     * `WorldNews.MAX`). Lo escribe el propio juego con lo que pasa en la partida; ver `engine/WorldNews.kt`.
     */
    val news: List<NewsLine> = emptyList(),
    /** Todo lo del modo DT (plantel, táctica, dirigencia); null en la historia de jugador. Ver `engine/DtEngine.kt`. */
    val dt: ManagerState? = null,
    /** La vida fuera de la cancha: lo que dejaron las decisiones personales y todavía no se notó. Ver `engine/LifeEvents.kt`. */
    val life: LifeState = LifeState(),
    /** Cuántas respuestas de cada tono (nombre de `Tone`) se dieron en la prensa: arma la personalidad. Ver `engine/Personality.kt`. */
    val persona: Map<String, Int> = emptyMap(),
    /** El resumen de la temporada que terminó, pendiente de mostrar. Ver `engine/SeasonReviews.kt`. */
    val seasonReview: SeasonReview? = null,
) {
    val isManager get() = mode == CareerMode.DT
    fun tierName(t: Int): String = leagues.getOrNull(t)?.name ?: TIER_NAMES.getOrElse(t) { "" }
    val club get() = clubs.first { it.id == clubId }
    val league get() = leagues.first { clubId in it.clubIds }
    val seasonDay get() = day % SEASON_DAYS
    /** Fecha de hoy (1..18) si hoy se juega; null en caso contrario. */
    val matchRound: Int?
        get() {
            val d = seasonDay + 1
            return if (d % 7 == 0 && d / 7 in 1..ROUNDS_PER_SEASON) d / 7 else null
        }
    val isMatchDay get() = matchRound != null
    /** Los 12 meses del año reparten la temporada: se cobra el primer día de cada uno. */
    val isPayday: Boolean get() = seasonDay == 0 || seasonDay * 12 / SEASON_DAYS != (seasonDay - 1) * 12 / SEASON_DAYS
    val daysToPayday: Int
        get() {
            for (d in 1..SEASON_DAYS) {
                val sd = seasonDay + d
                if (sd >= SEASON_DAYS || sd * 12 / SEASON_DAYS != (sd - 1) * 12 / SEASON_DAYS) return d
            }
            return SEASON_DAYS
        }
    /** Copa que se juega hoy (miércoles), si hay. */
    val cupToday: CupRun?
        get() = cups.firstOrNull { !it.finished && it.matchDay == seasonDay }
    val hasMatchToday get() = isMatchDay || cupToday != null
    /** La copa que viene primero (hoy o más adelante) y en cuántos días. */
    val nextCup: Pair<CupRun, Int>?
        get() = cups.filter { !it.finished && it.matchDay >= seasonDay }.map { it to (it.matchDay - seasonDay) }.minByOrNull { it.second }
    val isOffSeason get() = seasonDay + 1 > ROUNDS_PER_SEASON * 7
    val nextRound: Int get() = ((seasonDay) / 7 + 1).coerceAtMost(ROUNDS_PER_SEASON)
    val daysToLeagueMatch: Int
        get() = if (isOffSeason) SEASON_DAYS - seasonDay + 6 else 6 - (seasonDay % 7)
    val daysToMatch: Int get() = minOf(daysToLeagueMatch, nextCup?.second ?: Int.MAX_VALUE)
    val weekday get() = WEEKDAYS[seasonDay % 7]
    val week get() = seasonDay / 7 + 1
    fun clubById(id: Int) = clubs.first { it.id == id }
}

val WEEKDAYS = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")

val TIER_NAMES = listOf("Liga Amateur", "Tercera División", "Segunda División", "Primera División")

val OVERALL_WEIGHTS: Map<Position, Map<Attr, Float>> = mapOf(
    Position.DELANTERO to mapOf(
        Attr.SHOOTING to .34f, Attr.PACE to .16f, Attr.COMPOSURE to .14f, Attr.DRIBBLING to .14f,
        Attr.PHYSICAL to .12f, Attr.PASSING to .08f, Attr.DEFENDING to .02f,
    ),
    Position.EXTREMO to mapOf(
        Attr.PACE to .24f, Attr.DRIBBLING to .24f, Attr.PASSING to .16f, Attr.SHOOTING to .16f,
        Attr.COMPOSURE to .08f, Attr.PHYSICAL to .08f, Attr.DEFENDING to .04f,
    ),
    Position.MEDIOCAMPISTA to mapOf(
        Attr.PASSING to .30f, Attr.COMPOSURE to .16f, Attr.DRIBBLING to .14f, Attr.DEFENDING to .14f,
        Attr.PHYSICAL to .10f, Attr.SHOOTING to .08f, Attr.PACE to .08f,
    ),
    Position.DEFENSOR to mapOf(
        Attr.DEFENDING to .36f, Attr.PHYSICAL to .20f, Attr.PACE to .14f, Attr.COMPOSURE to .12f,
        Attr.PASSING to .12f, Attr.DRIBBLING to .03f, Attr.SHOOTING to .03f,
    ),
)

val PlayerState.overallExact: Float
    get() = OVERALL_WEIGHTS.getValue(position).entries.fold(0f) { acc, (a, w) -> acc + attr(a) * w }

val PlayerState.overall: Int get() = overallExact.toInt()

/** Paletas de personalización (ARGB). */
object Palette {
    val skins = listOf(0xFFF6D7BE, 0xFFE8BC98, 0xFFD19C74, 0xFFA9744F, 0xFF7C5236, 0xFF553625)
    val hairColors = listOf(0xFF17120E, 0xFF3B2416, 0xFF6E4322, 0xFFB98A4A, 0xFFE3C988, 0xFFB5451F, 0xFFD8D8D8, 0xFF2B4DFF)
    val hairStyles = listOf("Rapado", "Corto", "Rulos", "Cresta", "Melena", "Peinado al costado", "Afro", "Trenzas", "Cola de caballo", "Rastas", "Calvo")
    val facials = listOf("Sin barba", "Barba", "Bigote", "Perilla")
    val accColors = listOf(0xFFFFFFFF, 0xFF15171A, 0xFFC6FF3D, 0xFFE63946, 0xFF2469FF, 0xFFFFD100)
    val boots = listOf(
        BootItem("Clásicos negros", 0xFF15171A, 0),
        BootItem("Blancos gastados", 0xFFE8E8E2, 40),
        BootItem("Rojo potrero", 0xFFD62B2B, 120),
        BootItem("Azul eléctrico", 0xFF2469FF, 250),
        BootItem("Lima neón", 0xFFC6FF3D, 500),
        BootItem("Naranja fuego", 0xFFFF6A13, 1000),
        BootItem("Rosa imposible", 0xFFFF3D9A, 2000),
        BootItem("Dorados de crack", 0xFFE9B949, 12000),
    )
}

data class BootItem(val name: String, val color: Long, val price: Long)

// ---------------------------------------------------------------- modo DT

@Serializable
enum class CareerMode(val label: String) { JUGADOR("Jugador"), DT("Director técnico") }

/** La idea de juego del DT: se elige al crear la historia y da un pequeño sesgo permanente. */
@Serializable
enum class Philosophy(val label: String, val blurb: String) {
    OFENSIVA("Ataque total", "Tus equipos atacan un poco mejor y defienden un poco peor. El público se enamora rápido."),
    EQUILIBRADA("Equilibrio", "Sin sesgos: todo depende del plantel y de tus decisiones."),
    DEFENSIVA("Orden y contra", "Tus equipos defienden mejor y atacan menos. Las dirigencias duermen tranquilas."),
    CANTERA("Cantera", "Los jóvenes (hasta 23 años) mejoran más rápido contigo y las promociones de juveniles salen mejores."),
}

/**
 * Un dibujo táctico. Las filas salen del nombre ("4-2-3-1": 4 defensores, 2 + 3 medios, 1 delantero): la primera es la
 * defensa, la última el ataque y las del medio son mediocampistas. [tiltAtt] y [tiltDef] son el pequeño sello de cada
 * dibujo (dos con la misma cantidad de jugadores por línea no rinden igual).
 */
@Serializable
enum class Formation(val label: String, val blurb: String, val tiltAtt: Float = 0f, val tiltDef: Float = 0f) {
    F442("4-4-2", "La clásica: dos líneas de cuatro y dos puntas. Sirve para todo."),
    F433("4-3-3", "Tres arriba: más llegada por las bandas, menos gente en el medio."),
    F4231("4-2-3-1", "Dos de contención, tres enganches y un nueve: manejas la pelota, cuesta hacer goles.", 0f, .01f),
    F352("3-5-2", "Cinco en el medio y dos puntas: ganas el medio, quedas expuesto atrás."),
    F532("5-3-2", "Cinco defensores: muy difícil de romper, ataca poco."),
    F343("3-4-3", "Todo al ataque: tres puntas y tres atrás. Riesgo alto."),
    F4141("4-1-4-1", "Un cinco solo delante de la defensa y cuatro volantes: orden y pelota.", -.01f, .02f),
    F451("4-5-1", "Cinco en el medio en una línea y un nueve solo: para aguantar.", -.01f, .01f),
    F41212("4-1-2-1-2", "El rombo: un cinco, dos interiores, un enganche y dos puntas. Todo por el centro.", .01f, -.01f),
    F4321("4-3-2-1", "El árbol de navidad: tres volantes, dos mediapuntas y un nueve.", .01f, 0f),
    F3412("3-4-1-2", "Tres atrás, carrileros, un enganche y dos puntas: mucha gente cerca del área rival.", .02f, -.02f),
    F541("5-4-1", "El colectivo en la puerta del arco: casi imposible de romper, casi no llega.", -.02f, .02f),
    F424("4-2-4", "Cuatro arriba: a todo o nada.", .02f, -.03f),
    ;

    /** Jugadores por fila, de la defensa al ataque. */
    val rows: List<Int> get() = label.split('-').map { it.toInt() }
    val def: Int get() = rows.first()
    val att: Int get() = rows.last()
    val mid: Int get() = 10 - def - att
}

/** Dónde pones a un jugador de campo en la pizarra: [x] de 0 (izquierda) a 1, [y] de 0 (arco rival) a 1 (tu arco). */
@Serializable
data class Spot(val x: Float, val y: Float) {
    /** La línea que le toca por la altura: 1 defensa, 2 medio, 3 ataque. */
    val line: Int get() = when {
        y >= Tactics.DEF_FROM -> 1
        y < Tactics.ATT_UNTIL -> 3
        else -> 2
    }
}

/** Cuánto arriesga el equipo: mueve el ataque y la defensa en sentidos opuestos. */
@Serializable
enum class Mentality(val label: String, val blurb: String, val att: Float, val def: Float) {
    DEFENSIVA("Defensiva", "Bloque bajo y pocos riesgos: cuesta que te lleguen, cuesta llegar.", .84f, 1.16f),
    EQUILIBRADA("Equilibrada", "Lo que da el plantel, sin forzar nada.", 1f, 1f),
    OFENSIVA("Ofensiva", "Todos arriba: más goles de un lado y del otro.", 1.18f, .84f),
}

/** Qué tan arriba se presiona: la presión alta recupera antes pero gasta más energía. */
@Serializable
enum class Pressing(val label: String, val blurb: String, val gain: Float, val fatigue: Float) {
    BAJA("Baja", "Esperar atrás: se recupera menos la pelota y se gasta menos.", .95f, .8f),
    MEDIA("Media", "Presionar en el medio.", 1f, 1f),
    ALTA("Alta", "Ahogar al rival en su campo: rinde más, pero es la que más energía gasta.", 1.08f, 1.35f),
}

/**
 * La táctica del DT. Si [spots] tiene posiciones, es una táctica propia armada en la pizarra (el dibujo sale de dónde
 * quedó cada uno): son diez antes del partido, y pueden ser menos en pleno partido si alguien se fue expulsado sin
 * reemplazo. Si está vacío, manda [formation].
 */
@Serializable
data class Tactics(
    val formation: Formation = Formation.F442,
    val mentality: Mentality = Mentality.EQUILIBRADA,
    val pressing: Pressing = Pressing.MEDIA,
    val spots: List<Spot> = emptyList(),
) {
    val custom: Boolean get() = spots.isNotEmpty()
    val def: Int get() = if (custom) spots.count { it.line == 1 } else formation.def
    val mid: Int get() = if (custom) spots.count { it.line == 2 } else formation.mid
    val att: Int get() = if (custom) spots.count { it.line == 3 } else formation.att
    /** "4-4-2", o "Propia 3-5-2" si la armaste en la pizarra. */
    val label: String get() = if (custom) "Propia $def-$mid-$att" else formation.label

    /** Dónde va cada titular (arquero primero, después de atrás hacia adelante y de izquierda a derecha). */
    fun slots(): List<Spot> {
        val out = ArrayList<Spot>()
        out += Spot(.5f, .9f)
        if (custom) return out + spots
        val rows = formation.rows
        // Defensa abajo, ataque arriba y las filas del medio repartidas dentro de la franja del medio.
        val middle = rows.size - 2
        rows.forEachIndexed { r, n ->
            val y = when {
                r == 0 -> .72f
                r == rows.lastIndex -> .2f
                middle == 1 -> .47f
                else -> .56f - (.56f - .38f) * (r - 1) / (middle - 1)
            }
            for (i in 0 until n) out += Spot((i + 1f) / (n + 1f), y)
        }
        return out
    }

    companion object {
        /** Desde esta altura para abajo es defensa; por encima de [ATT_UNTIL], ataque. */
        const val DEF_FROM = .6f
        const val ATT_UNTIL = .33f

        /** Ordena las posiciones como los titulares: de atrás hacia adelante y, en cada línea, de izquierda a derecha. */
        fun ordered(spots: List<Spot>): List<Spot> = spots.sortedWith(compareBy<Spot> { it.line }.thenBy { it.x })
    }
}

/**
 * Un jugador de tu plantel cuando eres el DT. [line]: 0 arquero, 1 defensa, 2 medio, 3 delantero. La energía y el ánimo
 * cambian día a día; las amarillas se acumulan hasta una suspensión.
 */
@Serializable
data class DtPlayer(
    val name: String,
    val short: String,
    val line: Int,
    val age: Int,
    val skill: Float,
    val number: Int,
    val energy: Float = 100f,
    val morale: Float = 60f,
    val injuryDays: Int = 0,
    val yellows: Int = 0,
    val suspended: Boolean = false,
    /** Lo que hizo esta temporada contigo. */
    val apps: Int = 0,
    val goals: Int = 0,
    /** Juvenil subido por ti (para contarlo en el diario y en los logros). */
    val youth: Boolean = false,
    /** País del jugador (vacío: el del club). Decide si cuenta como extranjero para las reglas de la liga. */
    val country: String = "",
    /** Sueldo mensual (US$) que le paga el club. 0 en partidas viejas: se calcula al cargar. */
    val wage: Long = 0,
    /** Última temporada de su contrato (0: no se fijó todavía). */
    val contractEnd: Int = 0,
) {
    val available get() = injuryDays <= 0 && !suspended
    val lineLabel get() = LINE_LABELS[line.coerceIn(0, 3)]

    companion object {
        val LINE_LABELS = listOf("Arquero", "Defensor", "Mediocampista", "Delantero")
        val LINE_SHORT = listOf("ARQ", "DEF", "MED", "DEL")
    }
}

/** Lo que vive solo en la historia del DT. */
@Serializable
data class ManagerState(
    val philosophy: Philosophy = Philosophy.EQUILIBRADA,
    val squad: List<DtPlayer> = emptyList(),
    /** Los once titulares, por nombre, ordenados: arquero, defensas, medios, delanteros (según la formación). */
    val starters: List<String> = emptyList(),
    val tactics: Tactics = Tactics(),
    /** Confianza de la dirigencia (0..100): por debajo de 20 te echan. */
    val boardTrust: Float = 55f,
    /** Ánimo de la hinchada (0..100). */
    val fans: Float = 50f,
    /** Cuánto se conoce el equipo (0..100): sube con los entrenamientos tácticos y los partidos, baja con los fichajes. */
    val cohesion: Float = 40f,
    /** El objetivo que te puso la dirigencia esta temporada y el puesto máximo que lo cumple. */
    val objective: String = "",
    val objectiveMaxPos: Int = 10,
    /** Presupuesto del club para fichajes (US$). Es del club: no es tu sueldo. */
    val budget: Long = 0,
    /** Qué plan de entrenamiento se hizo cada día de esta semana (clave: nombre del plan). */
    val weekPlans: Map<String, Int> = emptyMap(),
    /** Te echaron: estás sin club hasta aceptar una oferta. */
    val sacked: Boolean = false,
    /** Juveniles ya subidos en esta ventana (se puede uno por ventana). */
    val youthThisWindow: Int = 0,
    val matchesInCharge: Int = 0,
    /** Clubes dirigidos (ids), para el diario y los logros. */
    val clubsManaged: List<Int> = emptyList(),
    /** Lo gastado en fichajes (pases y primas) en esta temporada: las ligas con tope lo miran. */
    val spentThisSeason: Long = 0,
    /** La vitrina: todo lo que ganaste desde el banco. */
    val trophies: List<Trophy> = emptyList(),
    /** Un título recién ganado que todavía no se festejó en pantalla. */
    val pendingTrophy: Trophy? = null,
    /** Partidas viejas: aquí iban los titulares del DT. Ahora van en `Career.news` (se mudan al cargar). */
    val news: List<NewsLine> = emptyList(),
    /** Negociaciones abiertas en esta ventana, por nombre del jugador. Ver `engine/Negotiation.kt`. */
    val talks: Map<String, Talk> = emptyMap(),
    /** A qué ventana pertenecen [talks] ("temporada/ventana"); si cambia, se descartan. */
    val talksWindow: String = "",
    /** La moral del equipo antes del último partido (-1: todavía no se jugó), para ver si sube o baja. Ver `engine/TeamMorale.kt`. */
    val moraleLast: Float = -1f,
    /** Los últimos cinco resultados, el más nuevo al final: G, E o P. */
    val form: String = "",
)

/** Un título ganado como DT. [kind]: LIGA, COPA, TORNEO (Apertura/Clausura) o ASCENSO. */
@Serializable
data class Trophy(
    val season: Int,
    val kind: String,
    val name: String,
    val clubName: String,
    /** Una línea para la vitrina: el rival de la final, el resultado, los puntos. */
    val detail: String = "",
    val continental: Boolean = false,
)

/** Un titular del diario del juego (no de Internet): lo escriben `engine/WorldNews.kt` y `engine/DtNews.kt`. */
@Serializable
data class NewsLine(
    val day: Int,
    val outlet: String,
    val title: String,
    val text: String,
    /** RESULTADO, MERCADO, PRESTAMO, RETIRO, RUMOR, CHISME, TITULO, DIRIGENCIA, LIGA, LESION, TU (lo tuyo, como jugador). */
    val kind: String = "LIGA",
    /** El club de la nota (para pintar la ilustración con sus colores); -1 si no hay uno. */
    val clubId: Int = -1,
)

/**
 * Cómo va la charla por un jugador: cuántas propuestas hiciste, cómo quedaron el club y el jugador tras la última
 * (0 frío … 100 cerrado), lo último que te dijeron y cuánto piden ahora (sube si los haces esperar).
 */
@Serializable
data class Talk(
    val round: Int = 0,
    val playerHeat: Float = 0f,
    val clubHeat: Float = 0f,
    val reply: String = "",
    val closed: Boolean = false,
    val askWage: Long = 0,
    val askFee: Long = 0,
)

/** Una consecuencia de una decisión personal que todavía no llegó: se aplica en silencio el día [day]. */
@Serializable
data class LifeEcho(val day: Int, val key: String, val amount: Float)

/**
 * Lo que no se ve de la vida fuera de la cancha. [image] es cómo te ven los otros clubes (-30 mala fama … 30 ejemplar):
 * pesa cuando te buscan. Nunca se muestra en pantalla.
 */
@Serializable
data class LifeState(
    val image: Float = 0f,
    val echoes: List<LifeEcho> = emptyList(),
    /** Los últimos eventos de vida que salieron (para no repetirlos seguido). */
    val recent: List<String> = emptyList(),
)

/**
 * El resumen de una temporada. Se arma en dos tiempos: al cerrar la tabla (posiciones, títulos, copas, objetivo) y al
 * empezar la siguiente (ascenso o descenso, a qué copas clasificaste, dónde juegas). Se muestra cuando está [ready].
 */
@Serializable
data class SeasonReview(
    val season: Int,
    /** Una fila por club en el que estuviste esta temporada (más de una si cambiaste a mitad de año). */
    val rows: List<SeasonStats>,
    /** Los títulos ganados (lo que dice el diario: "¡Campeones!", "¡Campeón de …!"). */
    val titles: List<String> = emptyList(),
    /** Cada copa jugada y cómo terminó (nombre, resultado). */
    val cups: List<Pair<String, String>> = emptyList(),
    /** Solo DT: el objetivo de la dirigencia y si se cumplió. */
    val objective: String = "",
    val objectiveMet: Boolean? = null,
    /** El club con el que terminaste la temporada. */
    val clubId: Int,
    /** +1 ascenso, -1 descenso, 0 nada. */
    val move: Int = 0,
    /** La división a la que sube o baja ese club. */
    val moveLeague: String = "",
    /** La temporada que viene: club, liga y copas. */
    val nextClub: String = "",
    val nextLeague: String = "",
    val nextCups: List<String> = emptyList(),
    val retired: Boolean = false,
    val sacked: Boolean = false,
    val ready: Boolean = false,
)
