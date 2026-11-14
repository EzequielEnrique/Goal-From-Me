package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Skill
import com.goalfromme.model.Skills
import com.goalfromme.model.overall

/**
 * Un logro. El [id] es estable (nunca se cambia una vez publicado el juego): es la clave con la que después se vincula
 * al logro que se cree en Google Play Games (ver `data/PlayGames.kt`).
 *
 * - [target]: cuánto hay que llegar con [progress] para conseguirlo.
 * - [incremental]: si en Play Games se crea como logro "incremental" (por pasos, como "marca 50 goles"). Los que son
 *   un umbral ("llega a media 70") o un hecho ("sé campeón") se crean como logros normales.
 * - [points]: puntos de Play Games. Cada logro vale un múltiplo de 5 (máximo 200) y el juego entero no puede pasar de 1000.
 */
class Achievement(
    val id: String,
    val name: String,
    val desc: String,
    val points: Int,
    val target: Int = 1,
    val incremental: Boolean = false,
    /** En qué historias se puede conseguir (jugador, DT o las dos). */
    val modes: Set<CareerMode> = CareerMode.entries.toSet(),
    val progress: (Career) -> Int,
)

object Achievements {
    private fun metric(key: String): (Career) -> Int = { Metrics.get(it, key) }
    private fun flag(f: (Career) -> Boolean): (Career) -> Int = { if (f(it)) 1 else 0 }
    private val P = setOf(CareerMode.JUGADOR)
    private val D = setOf(CareerMode.DT)

    /** Logros solo de la historia del DT. */
    private val DT_ONLY: List<Achievement> = listOf(
        Achievement("dt_win_1", "Primera desde el banco", "Gana tu primer partido como DT.", 5, progress = metric(Metrics.WINS), modes = D),
        Achievement("dt_signing", "Primer fichaje", "Ficha a un jugador para tu equipo.", 5, progress = metric(Metrics.SIGNINGS), modes = D),
        Achievement("dt_youth", "Cantera", "Sube un juvenil al primer equipo.", 5, progress = metric(Metrics.YOUTH), modes = D),
    )

    val ALL: List<Achievement> = listOf(
        // ---- partidos
        Achievement("debut", "Debut", "Juega tu primer partido.", 5, progress = metric(Metrics.APPS)),
        Achievement("apps_25", "Habitual", "Juega 25 partidos.", 5, 25, true, progress = metric(Metrics.APPS)),
        Achievement("apps_100", "Cien partidos", "Juega 100 partidos.", 15, 100, true, progress = metric(Metrics.APPS)),
        Achievement("apps_300", "Veterano", "Juega 300 partidos.", 25, 300, true, progress = metric(Metrics.APPS)),
        Achievement("win_1", "Primera victoria", "Gana un partido.", 5, progress = metric(Metrics.WINS)),
        Achievement("wins_25", "Ganador", "Gana 25 partidos.", 15, 25, true, progress = metric(Metrics.WINS)),
        Achievement("motm_1", "Figura del partido", "Sé la figura de un partido.", 10, progress = metric(Metrics.MOTM), modes = P),
        Achievement("motm_10", "Siempre la figura", "Sé la figura de 10 partidos.", 20, 10, true, progress = metric(Metrics.MOTM), modes = P),
        Achievement("rating_8", "Partidazo", "Termina un partido con nota 8 o más.", 10, progress = metric(Metrics.BIG_RATINGS), modes = P),
        Achievement("clean_5", "Valla invicta", "Juega 5 partidos en los que tu equipo no recibe goles.", 10, 5, true, progress = metric(Metrics.CLEAN_SHEETS)),

        // ---- goles y asistencias
        Achievement("goal_1", "Tu primer gol", "Marca tu primer gol.", 5, progress = metric(Metrics.GOALS), modes = P),
        Achievement("goals_10", "Goleador novato", "Marca 10 goles.", 10, 10, true, progress = metric(Metrics.GOALS), modes = P),
        Achievement("goals_50", "Goleador", "Marca 50 goles.", 20, 50, true, progress = metric(Metrics.GOALS), modes = P),
        Achievement("goals_100", "Máquina de goles", "Marca 100 goles.", 30, 100, true, progress = metric(Metrics.GOALS), modes = P),
        Achievement("goals_250", "Leyenda del gol", "Marca 250 goles.", 40, 250, true, progress = metric(Metrics.GOALS), modes = P),
        Achievement("hat_trick", "Hat-trick", "Marca tres goles en un mismo partido.", 15, progress = metric(Metrics.HAT_TRICKS), modes = P),
        Achievement("assist_1", "Primera asistencia", "Da tu primera asistencia.", 5, progress = metric(Metrics.ASSISTS), modes = P),
        Achievement("assists_25", "Socio del gol", "Da 25 asistencias.", 15, 25, true, progress = metric(Metrics.ASSISTS), modes = P),
        Achievement("assists_100", "Mago del pase", "Da 100 asistencias.", 25, 100, true, progress = metric(Metrics.ASSISTS), modes = P),

        // ---- entrenamiento y nivel
        Achievement("train_a", "Nota A", "Saca una A en un entrenamiento.", 5, progress = metric(Metrics.TRAIN_A), modes = P),
        Achievement("train_a_25", "Alumno modelo", "Saca 25 notas A en los entrenamientos.", 15, 25, true, progress = metric(Metrics.TRAIN_A), modes = P),
        Achievement("train_100", "Rata de gimnasio", "Completa 100 entrenamientos.", 15, 100, true, progress = metric(Metrics.TRAININGS)),
        Achievement("ovr_50", "Media 50", "Llega a una media de 50.", 10, 50, false, progress = { it.player.overall }, modes = P),
        Achievement("ovr_60", "Media 60", "Llega a una media de 60.", 10, 60, false, progress = { it.player.overall }, modes = P),
        Achievement("ovr_70", "Media 70", "Llega a una media de 70.", 20, 70, false, progress = { it.player.overall }, modes = P),
        Achievement("ovr_80", "Media 80", "Llega a una media de 80.", 30, 80, false, progress = { it.player.overall }, modes = P),
        Achievement("ovr_90", "Crack mundial", "Llega a una media de 90.", 50, 90, false, progress = { it.player.overall }, modes = P),
        Achievement("skill_1", "Nueva habilidad", "Desbloquea tu primera habilidad especial.", 10, progress = { Skills.unlocked(it.player).size }, modes = P),
        Achievement("skill_all", "Todo un artista", "Desbloquea todas las habilidades especiales.", 30, Skill.entries.size, progress = { Skills.unlocked(it.player).size }, modes = P),
        Achievement("trait_1", "Rasgo propio", "Elige tu primer rasgo.", 10, progress = { it.player.traits.size }, modes = P),

        // ---- fama, dinero y estilo
        Achievement("fame_30", "Figura de la liga", "Llega a 30 de fama.", 10, 30, false) { it.reputation.toInt() },
        Achievement("fame_50", "Estrella nacional", "Llega a 50 de fama.", 20, 50, false) { it.reputation.toInt() },
        Achievement("fame_75", "Leyenda viva", "Llega a 75 de fama.", 30, 75, false) { it.reputation.toInt() },
        Achievement("money_1k", "Primeros ahorros", "Junta US$ 1.000.", 5, 1_000, false) { it.money.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() },
        Achievement("money_100k", "Cien mil dólares", "Junta US$ 100.000.", 15, 100_000, false) { it.money.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() },
        Achievement("money_1m", "Millonario", "Junta US$ 1.000.000.", 25, 1_000_000, false) { it.money.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() },
        Achievement("shop_1", "Primera compra", "Compra algo en la tienda.", 5, progress = metric(Metrics.PURCHASES)),
        Achievement("boots_4", "Coleccionista de botines", "Ten 4 pares de botines distintos.", 10, 4, false, progress = { it.player.ownedBoots.size }, modes = P),
        Achievement("press_10", "Rueda de prensa", "Responde 10 preguntas de los periodistas.", 10, 10, true, progress = metric(Metrics.PRESS), modes = P),
        Achievement("nickname", "Ya tienes apodo", "Que el público te bautice con un apodo.", 10, progress = flag { it.player.nicknameAuto }, modes = P),

        // ---- carrera
        Achievement("captain", "Capitán", "Gánate la cinta de capitán.", 20, progress = flag { it.captainClubId >= 0 }, modes = P),
        Achievement("transfer_1", "Nuevo club", "Ficha por otro club.", 10, progress = metric(Metrics.TRANSFERS)),
        Achievement("transfer_5", "Trotamundos", "Ficha por 5 clubes distintos.", 15, 5, true, progress = metric(Metrics.TRANSFERS)),
        Achievement("promotion", "Ascenso", "Sube de división con tu club.", 15, progress = metric(Metrics.PROMOTIONS)),
        Achievement("cup_title", "Campeón de copa", "Gana una copa.", 30, progress = metric(Metrics.CUP_TITLES)),
        Achievement("league_title", "Campeón de liga", "Sé campeón de la liga con tu club.", 35, progress = metric(Metrics.LEAGUE_TITLES)),
        Achievement("season_2", "Un año de carrera", "Completa tu primera temporada.", 10, progress = { it.season - 1 }),
        Achievement("season_5", "Cinco temporadas", "Completa 5 temporadas.", 15, 5, false) { it.season - 1 },
        Achievement("season_10", "Una década", "Completa 10 temporadas.", 30, 10, false) { it.season - 1 },
        Achievement("retire", "Colgar los botines", "Llega al final de tu carrera y retírate.", 30, progress = flag { it.retired }, modes = P),

        // ---- recompensas diarias y misiones
        Achievement("daily_1", "Recompensa diaria", "Cobra tu primera recompensa diaria.", 5, progress = { it.board.claims }),
        Achievement("daily_streak_7", "Racha semanal", "Cobra la recompensa diaria 7 días seguidos.", 15, 7, false) { it.board.bestStreak },
        Achievement("daily_30", "Constante", "Cobra 30 recompensas diarias.", 20, 30, true) { it.board.claims },
        Achievement("mission_1", "Misión cumplida", "Completa tu primera misión.", 5, progress = { it.board.missionsDone }),
        Achievement("missions_50", "Misionero", "Completa 50 misiones.", 20, 50, true) { it.board.missionsDone },
    ) + DT_ONLY

    private val byId = ALL.associateBy { it.id }

    fun byId(id: String): Achievement? = byId[id]

    fun isDone(a: Achievement, c: Career) = a.progress(c) >= a.target

    /** Cuánto lleva [a] (sin pasar de la meta), para dibujar la barra. */
    fun progressOf(a: Achievement, c: Career): Int = a.progress(c).coerceIn(0, a.target)

    /** Los logros que existen en una historia (jugador o DT). */
    fun forMode(mode: CareerMode): List<Achievement> = ALL.filter { mode in it.modes }

    /** Los que se cumplieron y todavía no estaban registrados. */
    fun pending(c: Career): List<Achievement> = ALL.filter { c.mode in it.modes && it.id !in c.achievements && isDone(it, c) }

    /** Registra los logros nuevos: devuelve la carrera actualizada y cuáles se acaban de conseguir. */
    fun evaluate(c: Career): Pair<Career, List<Achievement>> {
        val fresh = pending(c)
        if (fresh.isEmpty()) return c to emptyList()
        return c.copy(achievements = c.achievements + fresh.map { it.id }) to fresh
    }

    val totalPoints get() = ALL.sumOf { it.points }
}
