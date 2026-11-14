package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.MissionState
import com.goalfromme.model.Position
import kotlin.random.Random

/** Una misión posible. [group] reparte las tres del día: 0 entrenamiento, 1 calendario, 2 partidos. [modes]: en qué historias existe. */
class MissionDef(
    val id: String,
    val group: Int,
    val text: String,
    val metric: String,
    val target: Int,
    /** Premio base en dólares: se multiplica según lo que cobras (ver [Rewards.scale]). */
    val base: Int,
    val modes: Set<CareerMode> = CareerMode.entries.toSet(),
)

private val PLAYER_ONLY = setOf(CareerMode.JUGADOR)
private val DT_ONLY = setOf(CareerMode.DT)

/**
 * Recompensa diaria y misiones del día. Todo va por el calendario real del teléfono (días desde 1970): cobrar cada día seguido
 * hace crecer el premio durante siete días. El dinero escala con tu sueldo igual que los precios de la tienda, para que
 * sirva tanto al principio como en un club grande.
 */
object Rewards {
    /** Multiplicador del premio en cada día de la racha (el séptimo es el grande). */
    val STREAK_MULT = listOf(1.0, 1.2, 1.5, 2.0, 2.5, 3.0, 5.0)
    const val DAILY_BASE = 30.0

    val POOL: List<MissionDef> = listOf(
        MissionDef("train_2", 0, "Entrena 2 veces", Metrics.TRAININGS, 2, 30),
        MissionDef("train_4", 0, "Entrena 4 veces", Metrics.TRAININGS, 4, 55),
        MissionDef("grade_ab", 0, "Saca nota A o B en un entrenamiento", Metrics.TRAIN_AB, 1, 40, PLAYER_ONLY),
        MissionDef("grade_a", 0, "Saca nota A en un entrenamiento", Metrics.TRAIN_A, 1, 60, PLAYER_ONLY),
        MissionDef("tactic_1", 0, "Haz un entrenamiento táctico", Metrics.TACTIC_SESSIONS, 1, 40, DT_ONLY),
        MissionDef("tactic_2", 0, "Haz 2 entrenamientos tácticos", Metrics.TACTIC_SESSIONS, 2, 65, DT_ONLY),
        MissionDef("days_7", 1, "Avanza 7 días de tu carrera", Metrics.DAYS, 7, 35),
        MissionDef("days_14", 1, "Avanza 14 días de tu carrera", Metrics.DAYS, 14, 55),
        MissionDef("rest_1", 1, "Descansa un día", Metrics.RESTS, 1, 20),
        MissionDef("press_3", 1, "Responde 3 preguntas en una rueda de prensa", Metrics.PRESS, 3, 40, PLAYER_ONLY),
        MissionDef("play_1", 2, "Juega un partido", Metrics.APPS, 1, 40),
        MissionDef("play_2", 2, "Juega 2 partidos", Metrics.APPS, 2, 70),
        MissionDef("win_1", 2, "Gana un partido", Metrics.WINS, 1, 60),
        MissionDef("goal_1", 2, "Marca un gol", Metrics.GOALS, 1, 70, PLAYER_ONLY),
        MissionDef("assist_1", 2, "Da una asistencia", Metrics.ASSISTS, 1, 70, PLAYER_ONLY),
        MissionDef("motm_1", 2, "Sé la figura de un partido", Metrics.MOTM, 1, 120, PLAYER_ONLY),
        MissionDef("clean_1", 2, "Gana un partido sin recibir goles", Metrics.CLEAN_SHEETS, 1, 90, DT_ONLY),
        MissionDef("dt_goals_3", 2, "Que tu equipo marque 3 goles", Metrics.GOALS, 3, 80, DT_ONLY),
    )

    private val byId = POOL.associateBy { it.id }
    fun def(id: String): MissionDef? = byId[id]

    /** Días desde 1970 en el calendario del teléfono. */
    fun today(): Int = java.time.LocalDate.now().toEpochDay().toInt()

    /** Mismo escalado que la tienda: sube con la raíz de lo que cobras por mes. */
    private fun scale(c: Career) = Economy.priceScale(c.contract.monthlyWage)

    private fun money(c: Career, base: Double): Long = Economy.round10(base * scale(c)).coerceAtLeast(10L)

    // ------------------------------------------------------------ recompensa diaria

    fun claimedToday(c: Career, today: Int) = c.board.lastClaimDay >= today

    /** La racha vigente hoy: si ayer cobraste sigue viva; si te saltaste un día, se cortó. */
    fun liveStreak(c: Career, today: Int): Int = when {
        c.board.lastClaimDay >= today -> c.board.streak
        c.board.lastClaimDay == today - 1 -> c.board.streak
        else -> 0
    }

    /** Qué día de la racha (1..7) es el próximo que se cobra, o el de hoy si ya se cobró. */
    fun dayInCycle(c: Career, today: Int): Int {
        val s = if (claimedToday(c, today)) c.board.streak else liveStreak(c, today) + 1
        return (s - 1).coerceAtLeast(0) % STREAK_MULT.size + 1
    }

    /** Premio del día [day] (1..7) de la racha. */
    fun dailyAmount(c: Career, day: Int): Long = money(c, DAILY_BASE * STREAK_MULT[(day - 1).coerceIn(0, STREAK_MULT.lastIndex)])

    /** Cobra la recompensa de hoy; null si ya se cobró. */
    fun claimDaily(c: Career, today: Int): Career? {
        if (claimedToday(c, today)) return null
        val streak = liveStreak(c, today) + 1
        val day = (streak - 1) % STREAK_MULT.size + 1
        val b = c.board
        return c.copy(
            money = c.money + dailyAmount(c, day),
            board = b.copy(lastClaimDay = today, streak = streak, bestStreak = maxOf(b.bestStreak, streak), claims = b.claims + 1),
        )
    }

    // ------------------------------------------------------------ misiones

    /** Las misiones de hoy (tres, una de cada tipo). Si pasó el día, se sortean nuevas con la métrica actual como punto de partida. */
    fun ensureMissions(c: Career, today: Int): Career {
        if (c.board.missionDay == today && c.board.missions.isNotEmpty()) return c
        if (c.retired) return c
        val rng = Random(c.seed xor (today.toLong() * 7919L))
        val picks = (0..2).map { g ->
            val options = POOL.filter { it.group == g && c.mode in it.modes && !(it.id == "goal_1" && c.player.position == Position.DEFENSOR) }
            options[rng.nextInt(options.size)]
        }
        return c.copy(board = c.board.copy(missionDay = today, missions = picks.map { MissionState(it.id, Metrics.get(c, it.metric)) }))
    }

    fun progress(c: Career, m: MissionState): Int {
        val d = def(m.id) ?: return 0
        return (Metrics.get(c, d.metric) - m.baseline).coerceIn(0, d.target)
    }

    fun isComplete(c: Career, m: MissionState): Boolean {
        val d = def(m.id) ?: return false
        return progress(c, m) >= d.target
    }

    fun reward(c: Career, m: MissionState): Long = money(c, (def(m.id)?.base ?: 0).toDouble())

    /** Cobra una misión terminada; null si no está lista o ya se cobró. */
    fun claimMission(c: Career, id: String): Career? {
        val m = c.board.missions.firstOrNull { it.id == id } ?: return null
        if (m.claimed || !isComplete(c, m)) return null
        return c.copy(
            money = c.money + reward(c, m),
            board = c.board.copy(
                missions = c.board.missions.map { if (it.id == id) it.copy(claimed = true) else it },
                missionsDone = c.board.missionsDone + 1,
            ),
        )
    }

    /** Misiones de hoy terminadas y todavía sin cobrar. */
    fun readyMissions(c: Career, today: Int): Int =
        if (c.board.missionDay != today) 0 else c.board.missions.count { !it.claimed && isComplete(c, it) }

    /** Misiones de hoy sin cobrar (terminadas o no). */
    fun openMissions(c: Career, today: Int): Int =
        if (c.board.missionDay != today) c.board.missions.size.coerceAtLeast(3) else c.board.missions.count { !it.claimed }

    /** ¿Hay algo para cobrar ahora? (el puntito de la pestaña). */
    fun hasSomethingToCollect(c: Career, today: Int) = !claimedToday(c, today) || readyMissions(c, today) > 0
}
