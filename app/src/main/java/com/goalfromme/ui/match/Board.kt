package com.goalfromme.ui.match

import com.goalfromme.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.audio.Sfx
import com.goalfromme.engine.BoardFeed
import com.goalfromme.model.Palette
import com.goalfromme.model.Position
import com.goalfromme.scene.Actor
import com.goalfromme.scene.SceneOutcome
import com.goalfromme.scene.SceneSim
import com.goalfromme.scene.SceneSpec
import com.goalfromme.scene.Side
import com.goalfromme.ui.pixel.PixelDraw
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Un jugador del tablero, en metros sobre una cancha de 105 x 68 (el equipo 0 ataca hacia la derecha). */
class BPlayer(val team: Int, val slot: Int, val baseU: Float, val baseV: Float, val look: Int) {
    val gk get() = slot == 0
    var x = 0f
    var y = 0f
    var vx = 0f
    var vy = 0f
    var tx = 0f
    var ty = 0f
    var maxSpeed = 6.6f
    var heading = 0f
    var stride = 0f
    var cooldown = 0f
    val phase = (slot * 1.7f + team * 0.9f)
    val line get() = when { gk -> 0; baseU < .3f -> 1; baseU < .5f -> 2; else -> 3 }
}

/** El árbitro: se mueve cerca de la jugada y, al final, corre al lugar y pita con el brazo en alto. */
class BRef {
    var x = 52f
    var y = 30f
    var vx = 0f
    var vy = 0f
    var tx = 52f
    var ty = 30f
    var heading = 0f
    var stride = 0f
    /** 0 brazo abajo, 1 brazo en alto (pitando). */
    var arm = 0f
    /** Segundos desde que empezó a pitar (negativo: todavía no pitó). */
    var whistling = -1f
}

/**
 * El tablero del partido: 22 jugadores que se mueven como en un partido (líneas que suben y bajan, quien tiene
 * la pelota la conduce, pasa o remata; el resto presiona, apoya o se ofrece) y una pelota que viaja de verdad.
 * Lo que decide el partido sigue estando en el motor ([BoardFeed]): el tablero acompaña su territorio y sus goles, y cuando
 * llega una ocasión pone a todos donde la jugada empieza, para que el corte a la cinemática sea continuo.
 */
class BoardSim(private val e: BoardFeed, seed: Long = 7L) {
    companion object {
        const val L = 105f
        const val W = 68f
        private val SLOTS = listOf(
            .04f to .5f,
            .2f to .16f, .19f to .38f, .19f to .62f, .2f to .84f,
            .4f to .24f, .37f to .5f, .4f to .76f,
            .62f to .18f, .66f to .5f, .62f to .82f,
        )
    }

    private enum class Mode { PLAY, PASS, SHOT, LOOSE, GOAL_RUN, CELEBRATE, KICKOFF, HOLD, STAGING, STAGED, FULLTIME }

    private val rnd = Random(seed)
    val players: List<BPlayer> = (0..1).flatMap { team ->
        SLOTS.mapIndexed { i, (u, v) ->
            BPlayer(team, i, u, if (team == 0) v else 1f - v, (team * 11 + i) * 7 + 3)
        }
    }

    val ref = BRef()

    /** true cuando terminó el partido y el árbitro ya pitó: el tablero queda quieto y deja de simularse. */
    var frozen = false
        private set
    private var endPending = false
    private var endWait = 0f

    /** Sonidos del tablero (pase, remate, atajada, gol). La pantalla decide cuáles suenan. */
    var onSound: (Sfx) -> Unit = {}

    var bx = L / 2f
        private set
    var by = W / 2f
        private set
    var bz = 0f
        private set
    private var bvx = 0f
    private var bvy = 0f
    var holder: BPlayer? = null
        private set
    private var poss = 0
    private var mode = Mode.KICKOFF
    private var modeT = 0f
    private var decideT = 1f
    var clock = 0f
        private set

    // pase / remate en curso
    private var passFrom: BPlayer? = null
    private var passTo: BPlayer? = null
    private var passX0 = 0f
    private var passY0 = 0f
    private var passTX = 0f
    private var passTY = 0f
    private var passDur = 1f
    private var passFree = false
    private var shotTeam = 0
    private var shotOutcome = 0 // 0 atajada, 1 afuera, 2 bloqueado, 3 gol
    private var scorer: BPlayer? = null
    private var kickoffTeam = 0

    private var seenMy = e.myGoals
    private var seenOpp = e.oppGoals

    /** true cuando la puesta en escena de una ocasión terminó y se puede pasar a la cinemática. */
    var ready = false
        private set
    var banner by mutableStateOf<String?>(null)
        private set

    // Colores: si las dos camisetas se parecen, el rival usa blanco o negro.
    val mineColor: Long = e.my.primary
    val mineSecond: Long = e.my.secondary
    val theirColor: Long
    val theirSecond: Long
    private var goalScript = false
    private var goalT = 0f

    private fun colorDist(a: Long, b: Long): Float {
        val dr = ((a shr 16) and 255) - ((b shr 16) and 255)
        val dg = ((a shr 8) and 255) - ((b shr 8) and 255)
        val db = (a and 255) - (b and 255)
        return kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat())
    }

    init {
        if (colorDist(e.my.primary, e.opp.primary) < 90f) {
            theirColor = if (colorDist(e.my.primary, 0xFFFFFFFF) > 150f) 0xFFFFFFFF else 0xFF15171A
            theirSecond = e.opp.secondary
        } else {
            theirColor = e.opp.primary
            theirSecond = e.opp.secondary
        }
    }

    private val staged = HashMap<BPlayer, FloatArray>()
    private var stageBall = floatArrayOf(L / 2f, W / 2f)
    private var stageHolder: BPlayer? = null

    init { resetFormation(kickoffFor = 0, snap = true) }

    // ------------------------------------------------------------ jugador propio

    private val mySlot = when (e.career.player.position) {
        Position.DELANTERO -> 9
        Position.EXTREMO -> 8
        Position.MEDIOCAMPISTA -> 5
        Position.DEFENSOR -> 2
    }
    val me: BPlayer? get() = if (e.onPitch) players[mySlot] else null

    // ------------------------------------------------------------ utilidades

    private fun dir(team: Int) = if (team == 0) 1f else -1f
    private fun goalX(team: Int) = if (team == 0) L else 0f
    private fun progress(p: BPlayer) = if (p.team == 0) p.x / L else 1f - p.x / L
    private fun teamPlayers(team: Int) = players.subList(team * 11, team * 11 + 11)
    private fun dist(a: BPlayer, x: Float, y: Float) = hypot(a.x - x, a.y - y)

    private fun baseXY(p: BPlayer): Pair<Float, Float> =
        (if (p.team == 0) p.baseU * L else (1f - p.baseU) * L) to p.baseV * W

    private fun resetFormation(kickoffFor: Int, snap: Boolean) {
        for (p in players) {
            val (x, y) = baseXY(p)
            // En el saque, cada uno en su mitad.
            val xx = if (p.team == 0) min(x, L / 2f - 1f) else max(x, L / 2f + 1f)
            p.tx = xx; p.ty = y
            if (snap) { p.x = xx; p.y = y; p.vx = 0f; p.vy = 0f; p.heading = if (p.team == 0) 0f else PI.toFloat() }
        }
        bx = L / 2f; by = W / 2f; bz = 0f; bvx = 0f; bvy = 0f
        holder = null
        kickoffTeam = kickoffFor
        poss = kickoffFor
        mode = Mode.KICKOFF
        modeT = 0f
    }

    // ------------------------------------------------------------ eventos del motor

    /** Los goles que el motor ya contó (los de la cinemática ya se vieron). */
    private fun syncScore() {
        if (mode == Mode.STAGING || mode == Mode.STAGED || mode == Mode.FULLTIME || endPending) return
        if (e.myGoals > seenMy) { seenMy = e.myGoals; startGoal(0) }
        else if (e.oppGoals > seenOpp) { seenOpp = e.oppGoals; startGoal(1) }
    }

    private fun startGoal(team: Int) {
        val mates = teamPlayers(team).filter { !it.gk }
        val gx = goalX(team)
        val h = holder
        val s = if (h != null && h.team == team && abs(h.x - gx) < 48f && !h.gk) h
        else mates.filter { it.line == 3 }.minByOrNull { abs(it.x - gx) } ?: mates.first()
        scorer = s
        val spotX = gx - dir(team) * (13f + rnd.nextFloat() * 5f)
        val spotY = W / 2f + (rnd.nextFloat() - .5f) * 14f
        s.tx = spotX; s.ty = spotY; s.maxSpeed = 8.8f
        // Un pase fuerte lo deja en posición.
        if (holder !== s) {
            val from = holder ?: nearest(team, bx, by)
            launchPass(from, s, spotX, spotY, free = true, speed = 24f)
        }
        poss = team
        goalScript = true
        goalT = 0f
        if (holder === s) { mode = Mode.GOAL_RUN; modeT = 0f }
    }

    private fun nearest(team: Int, x: Float, y: Float): BPlayer =
        teamPlayers(team).filter { !it.gk }.minBy { dist(it, x, y) }

    // ------------------------------------------------------------ pases y remates

    private fun launchPass(from: BPlayer, to: BPlayer, tx: Float, ty: Float, free: Boolean = false, speed: Float = 0f) {
        passFrom = from
        passTo = to
        passX0 = bx; passY0 = by
        passTX = tx; passTY = ty
        val d = hypot(tx - bx, ty - by)
        val spd = if (speed > 0f) speed else (12f + d * .22f).coerceAtMost(23f)
        passDur = max(.3f, d / spd)
        passFree = free
        holder = null
        onSound(Sfx.PASS)
        mode = Mode.PASS
        modeT = 0f
        to.tx = tx; to.ty = ty
        to.maxSpeed = 8.4f
    }

    private var arrivalHeard = false

    private fun launchShot(from: BPlayer, scripted: Boolean) {
        shotTeam = from.team
        val gx = goalX(from.team)
        val ty = W / 2f + (rnd.nextFloat() * 2f - 1f) * 3.2f
        passX0 = bx; passY0 = by
        passTX = gx + dir(from.team) * (if (scripted) 1.2f else 0f); passTY = ty
        val d = hypot(passTX - bx, passTY - by)
        passDur = max(.25f, d / (21f + rnd.nextFloat() * 5f))
        onSound(Sfx.SHOT)
        arrivalHeard = false
        shotOutcome = if (scripted) 3 else when (rnd.nextFloat()) { in 0f..0.5f -> 0; in 0.5f..0.85f -> 1; else -> 2 }
        holder = null
        passFrom = from
        mode = Mode.SHOT
        modeT = 0f
        // El arquero se tira hacia donde va la pelota (o para el otro lado si es gol).
        val gk = teamPlayers(1 - from.team)[0]
        gk.ty = if (shotOutcome == 3) (W - ty).coerceIn(W / 2f - 5f, W / 2f + 5f) else ty.coerceIn(W / 2f - 5f, W / 2f + 5f)
        gk.tx = goalX(from.team) - dir(from.team) * 1.5f
        gk.maxSpeed = 7f
    }

    private fun giveBall(p: BPlayer) {
        holder = p
        poss = p.team
        mode = if (goalScript && p === scorer) Mode.GOAL_RUN else Mode.PLAY
        modeT = 0f
        decideT = .5f + rnd.nextFloat() * .5f
        p.cooldown = .6f
    }

    // ------------------------------------------------------------ puesta en escena de una ocasión

    /**
     * Pone a todos donde la jugada empieza. Se usa un [SceneSim] de prueba (misma semilla, mismos puestos) para saber
     * dónde arranca cada jugador y la pelota en la cinemática.
     */
    fun stage(spec: SceneSpec) {
        val probe = SceneSim(spec)
        val defensive = spec.type.defensive
        fun mapX(sy: Float) = if (defensive) sy else L - sy
        fun mapY(sx: Float) = W / 2f + sx
        staged.clear()
        val free0 = teamPlayers(0).filter { !it.gk }.toMutableList()
        val free1 = teamPlayers(1).filter { !it.gk }.toMutableList()
        fun assign(a: Actor) {
            val x = mapX(a.y)
            val y = mapY(a.x)
            val vx = if (defensive) a.vy else -a.vy
            val vy = a.vx
            val p: BPlayer = when {
                a.side == Side.ME -> me ?: players[mySlot]
                a.side == Side.KEEPER -> teamPlayers(if (defensive) 0 else 1)[0]
                else -> {
                    val pool = if (a.side == Side.RIVAL) free1 else free0
                    pool.minByOrNull { dist(it, x, y) } ?: return
                }
            }
            free0.remove(p); free1.remove(p)
            staged[p] = floatArrayOf(x, y, vx, vy)
        }
        probe.actors.sortedBy { if (it.side == Side.ME) 0 else 1 }.forEach { assign(it) }
        probe.extras.forEach { assign(it) }
        stageBall = floatArrayOf(mapX(probe.ball.y), mapY(probe.ball.x))
        // El que tiene la pelota al empezar es el actor más cercano a ella.
        goalScript = false
        stageHolder = probe.everyone.minByOrNull { hypot(it.x - probe.ball.x, it.y - probe.ball.y) }?.let { a ->
            staged.entries.firstOrNull { (_, v) -> abs(v[0] - mapX(a.y)) < .01f && abs(v[1] - mapY(a.x)) < .01f }?.key
        }
        holder = null
        mode = Mode.STAGING
        modeT = 0f
        ready = false
        banner = "¡OCASIÓN! ${spec.minute}'"
        for ((p, v) in staged) { p.tx = v[0]; p.ty = v[1]; p.maxSpeed = 9.2f }
        // La pelota se acerca a quien la va a tener.
        passFree = true
    }

    /** Terminó la cinemática: el partido sigue desde donde quedó la jugada. */
    fun afterScene(outcome: SceneOutcome?, defensive: Boolean) {
        staged.clear()
        banner = null
        ready = false
        seenMy = e.myGoals
        seenOpp = e.oppGoals
        for (p in players) p.maxSpeed = if (p.gk) 5f else 6.6f
        when (outcome) {
            SceneOutcome.GOAL, SceneOutcome.ASSIST -> resetFormation(1, snap = false)
            SceneOutcome.CONCEDED -> resetFormation(0, snap = false)
            SceneOutcome.WON_BALL, SceneOutcome.CLEARED, SceneOutcome.RIVAL_MISSED, SceneOutcome.KEEPER_RESCUE, SceneOutcome.FOUL_WON, SceneOutcome.MATE_MISSED -> {
                val h = if (defensive) teamPlayers(0)[0] else (me ?: nearest(0, bx, by))
                bx = h.x + dir(0) * .6f; by = h.y
                giveBall(if (defensive) h else nearest(0, bx, by))
            }
            else -> {
                // Se la quedó el otro: el arquero rival si fue un remate; si no, el defensor más cerca.
                val team = if (defensive) 1 else 1
                val h = if (!defensive && (outcome == SceneOutcome.SAVED || outcome == SceneOutcome.MISSED || outcome == SceneOutcome.POST)) teamPlayers(team)[0] else nearest(team, bx, by)
                bx = h.x; by = h.y
                giveBall(h)
            }
        }
    }

    // ------------------------------------------------------------ final del partido

    /**
     * Terminó el partido: se deja terminar la jugada que esté en curso (un gol, un pase) y después todos frenan,
     * el árbitro corre hasta la pelota y pita con el brazo en alto. Ahí el tablero queda quieto ([frozen]).
     */
    fun fullTime() {
        if (endPending || mode == Mode.FULLTIME) return
        endPending = true
        endWait = 0f
    }

    private fun beginFullTime() {
        endPending = false
        goalScript = false
        mode = Mode.FULLTIME
        modeT = 0f
        holder = null
        bvx = 0f; bvy = 0f; bz = 0f
        for (p in players) { p.tx = p.x; p.ty = p.y; p.maxSpeed = 3f }
        ref.whistling = -1f
    }

    private fun fullTimeStep(dt: Float) {
        val r = ref
        // El árbitro se para cerca de la pelota, del lado del centro de la cancha.
        val spotX = (bx - 3.5f).coerceIn(4f, L - 4f)
        val spotY = (by + if (by < W / 2f) 4f else -4f).coerceIn(4f, W - 4f)
        r.tx = spotX; r.ty = spotY
        if (r.whistling < 0f) {
            if (hypot(r.x - spotX, r.y - spotY) < .9f || modeT > 4f) {
                r.whistling = 0f
                banner = "¡Final del partido!"
                onSound(Sfx.WHISTLE_END)
            }
        } else {
            r.whistling += dt
            r.arm = min(1f, r.arm + dt * 6f)
            if (r.whistling > 4.2f) frozen = true
        }
    }

    private fun moveRef(dt: Float) {
        val r = ref
        if (mode != Mode.FULLTIME) {
            r.tx = (bx * .8f + L / 2f * .2f - 5f).coerceIn(3f, L - 3f)
            r.ty = (if (by < W / 2f) by + 9f else by - 9f).coerceIn(3f, W - 3f)
        }
        val dx = r.tx - r.x
        val dy = r.ty - r.y
        val d = hypot(dx, dy)
        val sp = min(if (mode == Mode.FULLTIME) 5.6f else 5.2f, d * 1.6f)
        val a = min(1f, 4.5f * dt)
        r.vx += ((if (d > .05f) dx / d * sp else 0f) - r.vx) * a
        r.vy += ((if (d > .05f) dy / d * sp else 0f) - r.vy) * a
        r.x += r.vx * dt
        r.y += r.vy * dt
        val s = hypot(r.vx, r.vy)
        val want = if (s > .6f) atan2(r.vy, r.vx) else atan2(by - r.y, bx - r.x)
        var diff = want - r.heading
        while (diff > PI) diff -= 2f * PI.toFloat()
        while (diff < -PI) diff += 2f * PI.toFloat()
        r.heading += diff * min(1f, dt * 7f)
        if (s > .6f) r.stride += s * dt / (1.1f + .36f * s)
        if (mode != Mode.FULLTIME) r.arm = 0f
    }

    // ------------------------------------------------------------ paso de simulación

    fun update(dt0: Float) {
        if (frozen) return
        val dt = dt0.coerceAtMost(.08f)
        clock += dt
        modeT += dt
        if (endPending) {
            endWait += dt
            // Se espera a que termine el gol o el pase que está en el aire (como mucho unos segundos).
            val busy = goalScript || mode == Mode.GOAL_RUN || mode == Mode.SHOT || mode == Mode.CELEBRATE || mode == Mode.PASS
            if (!busy || endWait > 6f) beginFullTime()
        }
        syncScore()
        for (p in players) p.cooldown = max(0f, p.cooldown - dt)
        when (mode) {
            Mode.KICKOFF -> {
                setFormationTargets()
                if (modeT > 2.4f) {
                    val k = teamPlayers(kickoffTeam).filter { !it.gk }.maxBy { it.baseU }
                    bx = L / 2f; by = W / 2f
                    k.x = L / 2f - dir(kickoffTeam) * .8f; k.y = W / 2f
                    giveBall(k)
                }
            }
            Mode.PLAY -> {
                val h = holder
                if (h == null) { mode = Mode.LOOSE; modeT = 0f } else {
                    decideT -= dt
                    if (decideT <= 0f) decide(h)
                    checkTackle(h, dt)
                }
                setFormationTargets()
            }
            Mode.PASS -> {
                val u = (modeT / passDur).coerceIn(0f, 1f)
                bx = passX0 + (passTX - passX0) * u
                by = passY0 + (passTY - passY0) * u
                bz = sin(PI.toFloat() * u) * hypot(passTX - passX0, passTY - passY0) * .025f
                bvx = (passTX - passX0) / passDur; bvy = (passTY - passY0) / passDur
                if (!passFree && u in .12f..(.92f)) {
                    val team = 1 - (passFrom?.team ?: 0)
                    val thief = teamPlayers(team).firstOrNull { !it.gk && dist(it, bx, by) < 1.5f && it.cooldown <= 0f }
                    if (thief != null && rnd.nextFloat() < 1f - exp(-dt * 3.2f)) {
                        giveBall(thief); thief.cooldown = .8f
                    }
                }
                if (mode == Mode.PASS && u >= 1f) {
                    val r = passTo
                    if (r != null && (passFree || dist(r, bx, by) < 3.2f)) { r.x = bx; r.y = by; giveBall(r) }
                    else {
                        mode = Mode.LOOSE; modeT = 0f
                    }
                }
                setFormationTargets()
            }
            Mode.SHOT -> {
                val u = (modeT / passDur).coerceIn(0f, 1f)
                bx = passX0 + (passTX - passX0) * u
                by = passY0 + (passTY - passY0) * u
                bz = sin(PI.toFloat() * u) * .6f
                // El gol o la atajada suenan un instante antes de que la pelota llegue (ver AvSync).
                if (!arrivalHeard && passDur - modeT <= com.goalfromme.audio.AvSync.LEAD_S) {
                    arrivalHeard = true
                    when (shotOutcome) { 3 -> onSound(Sfx.GOAL); 0 -> onSound(Sfx.SAVE) }
                }
                if (u >= 1f) {
                    val gk = teamPlayers(1 - shotTeam)[0]
                    when (shotOutcome) {
                        3 -> {
                            // Gol: la pelota se queda en la red y todos lo festejan.
                            bvx = 0f; bvy = 0f; mode = Mode.CELEBRATE; modeT = 0f
                            val s = scorer ?: passFrom
                            val mates = teamPlayers(shotTeam).filter { !it.gk && it !== s }.sortedBy { dist(it, s?.x ?: bx, s?.y ?: by) }
                            for ((i, m) in mates.take(4).withIndex()) {
                                val ang = i * PI.toFloat() / 2f + .6f
                                m.tx = (s?.x ?: bx) + cos(ang) * 2.2f; m.ty = (s?.y ?: by) + sin(ang) * 2.2f; m.maxSpeed = 8.4f
                            }
                        }
                        0 -> { bvx = 0f; bvy = 0f; gk.x = bx; gk.y = by; giveBall(gk) }
                        1 -> { // Se va afuera: saque del arquero.
                            bvx = 0f; bvy = 0f
                            gk.x = goalX(shotTeam) - dir(shotTeam) * 5f; gk.y = W / 2f
                            bx = gk.x; by = gk.y; giveBall(gk)
                        }
                        else -> { bvx = -dir(shotTeam) * 5f; bvy = (rnd.nextFloat() - .5f) * 8f; mode = Mode.LOOSE; modeT = 0f }
                    }
                }
                setFormationTargets()
            }
            Mode.LOOSE -> {
                bx += bvx * dt; by += bvy * dt
                val f = exp(-dt * 2.4f)
                bvx *= f; bvy *= f; bz = 0f
                bx = bx.coerceIn(1f, L - 1f); by = by.coerceIn(1f, W - 1f)
                setFormationTargets()
                if (modeT > .35f) {
                    val c = players.filter { !it.gk || dist(it, bx, by) < 6f }.minByOrNull { dist(it, bx, by) }
                    if (c != null && dist(c, bx, by) < 1.3f) giveBall(c)
                }
                if (modeT > 4f) { val c = nearest(poss, bx, by); c.x = bx; c.y = by; giveBall(c) }
            }
            Mode.GOAL_RUN -> {
                goalT += dt
                setFormationTargets()
                val sc = scorer
                if (sc != null && holder === sc && (dist(sc, sc.tx, sc.ty) < 1.5f || goalT > 4f)) {
                    goalScript = false
                    launchShot(sc, scripted = true)
                }
            }
            Mode.CELEBRATE -> {
                scorer?.let { it.tx = it.x; it.ty = it.y }
                setFormationTargets(keepCelebrating = true)
                if (modeT > 3.2f) resetFormation(1 - shotTeam, snap = false)
            }
            Mode.STAGING -> stagingStep(dt)
            Mode.FULLTIME -> fullTimeStep(dt)
            Mode.STAGED, Mode.HOLD -> Unit
        }
        if (mode != Mode.STAGED) { movePlayers(dt); moveRef(dt) }
        // La pelota acompaña a quien la conduce.
        val h = holder
        if (h != null && (mode == Mode.PLAY || mode == Mode.STAGING || mode == Mode.GOAL_RUN)) {
            val hx = cos(h.heading); val hy = sin(h.heading)
            val tx = h.x + hx * .7f; val ty = h.y + hy * .7f
            bx += (tx - bx) * min(1f, dt * 14f); by += (ty - by) * min(1f, dt * 14f); bz = 0f
        }
    }

    private fun stagingStep(dt: Float) {
        // La pelota va con quien la tendrá; el resto corre a su puesto.
        val sh = stageHolder
        if (sh != null) {
            holder = sh
            poss = sh.team
        }
        var allThere = true
        for ((p, v) in staged) if (hypot(p.x - v[0], p.y - v[1]) > .8f) allThere = false
        if (allThere || modeT > 4.6f) {
            for ((p, v) in staged) { p.x = v[0]; p.y = v[1]; p.vx = v[2]; p.vy = v[3]; p.tx = v[0]; p.ty = v[1]
                if (hypot(v[2], v[3]) > .3f) p.heading = atan2(v[3], v[2]) }
            bx = stageBall[0]; by = stageBall[1]; bz = 0f; bvx = 0f; bvy = 0f
            mode = Mode.STAGED
            ready = true
        }
        // Los que no entran en la jugada se mantienen lejos del lugar donde pasa.
        setFormationTargets(stagingBall = stageBall)
    }

    // ------------------------------------------------------------ inteligencia

    private fun checkTackle(h: BPlayer, dt: Float) {
        val team = 1 - h.team
        val t = teamPlayers(team).firstOrNull { !it.gk && it.cooldown <= 0f && dist(it, h.x, h.y) < 1.6f } ?: return
        if (h.cooldown > 0f) return
        if (rnd.nextFloat() < 1f - exp(-dt * .55f)) {
            t.cooldown = 1.2f; h.cooldown = 1.2f
            if (rnd.nextFloat() < .5f) {
                giveBall(t)
            } else {
                // La pelota queda suelta.
                bvx = dir(h.team) * (2f + rnd.nextFloat() * 4f); bvy = (rnd.nextFloat() - .5f) * 6f
                holder = null; mode = Mode.LOOSE; modeT = 0f
            }
        }
    }

    private fun decide(h: BPlayer) {
        decideT = .75f + rnd.nextFloat() * .85f
        val d = dir(h.team)
        val gx = goalX(h.team)
        val dGoal = hypot(gx - h.x, W / 2f - h.y)
        // El motor dice por dónde anda el juego: el tablero lo acompaña.
        val terrMine = 1f - e.ballY
        val wanted = if (h.team == 0) terrMine else 1f - terrMine
        val bias = (wanted - progress(h)).coerceIn(-.5f, .5f)

        if (h.gk) {
            val t = teamPlayers(h.team).filter { it.line in 1..2 }.random(rnd)
            launchPass(h, t, t.x, t.y)
            return
        }
        if (dGoal < 25f && rnd.nextFloat() < .34f) { launchShot(h, scripted = false); return }

        var best: BPlayer? = null
        var bestScore = .15f
        val foes = teamPlayers(1 - h.team)
        for (m in teamPlayers(h.team)) {
            if (m === h || m.gk) continue
            val dd = hypot(m.x - h.x, m.y - h.y)
            if (dd < 6f || dd > 38f) continue
            val fwd = progress(m) - progress(h)
            val open = min(12f, foes.minOf { dist(it, m.x, m.y) }) / 12f
            val lane = min(8f, foes.minOf { segDist(it.x, it.y, h.x, h.y, m.x, m.y) })
            if (lane < 1.8f) continue
            val score = fwd * (1.3f + bias * 2.4f) + open * .6f + lane / 8f * .5f + rnd.nextFloat() * .25f - (if (dd > 30f) .3f else 0f)
            if (score > bestScore) { bestScore = score; best = m }
        }
        if (best != null && rnd.nextFloat() < .62f) {
            val lead = best
            launchPass(h, lead, lead.x + lead.vx * .6f + d * 1.5f, lead.y + lead.vy * .6f)
            return
        }
        // Conducir: hacia el arco, esquivando al rival más cercano.
        val near = foes.filter { !it.gk }.minByOrNull { dist(it, h.x, h.y) }
        var ty = h.y + (W / 2f - h.y) * .15f
        if (near != null && dist(near, h.x, h.y) < 8f) ty += if (near.y > h.y) -6f else 6f
        h.tx = (h.x + d * 8f).coerceIn(2f, L - 2f); h.ty = ty.coerceIn(3f, W - 3f); h.maxSpeed = 7.6f
    }

    private fun segDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay
        val l2 = max(dx * dx + dy * dy, .01f)
        val t = (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
        return hypot(px - (ax + dx * t), py - (ay + dy * t))
    }

    /** Dónde debe estar cada uno: la línea sube y baja con la pelota, el más cercano presiona, los demás se ofrecen. */
    private fun setFormationTargets(keepCelebrating: Boolean = false, stagingBall: FloatArray? = null) {
        val refX = stagingBall?.get(0) ?: bx
        val refY = stagingBall?.get(1) ?: by
        val h = holder
        for (team in 0..1) {
            val ps = teamPlayers(team)
            val hasBall = (mode == Mode.PLAY || mode == Mode.PASS || mode == Mode.GOAL_RUN) && poss == team
            val prog = if (team == 0) refX / L else 1f - refX / L
            val field = ps.filter { !it.gk }
            val presser = if (!hasBall && mode != Mode.KICKOFF) field.minByOrNull { dist(it, refX, refY) } else null
            val second = if (!hasBall && mode != Mode.KICKOFF) field.filter { it !== presser }.minByOrNull { dist(it, refX, refY) } else null
            for (p in ps) {
                if (staged.containsKey(p)) continue
                if (mode == Mode.GOAL_RUN && (p === scorer)) continue
                if (mode == Mode.CELEBRATE && p.maxSpeed > 8f) continue
                if (p === h && (mode == Mode.PLAY || mode == Mode.GOAL_RUN)) continue
                val k = when (p.line) { 0 -> .05f; 1 -> .32f; 2 -> .5f; else -> .56f }
                var u = p.baseU + (prog - .5f) * k + (if (hasBall) p.line * .028f else -.03f)
                if (p.gk) u = p.baseU + (prog - .5f) * .05f
                var v = p.baseV + (refY / W - .5f) * (if (p.gk) .06f else .3f)
                u += sin(clock * .5f + p.phase) * .012f
                v += sin(clock * .4f + p.phase * 1.7f) * .02f
                var x = if (team == 0) u * L else (1f - u) * L
                var y = v * W
                p.maxSpeed = if (p.gk) 5f else 6.6f
                when {
                    p === presser -> { x = refX; y = refY; p.maxSpeed = 8.4f }
                    p === second -> { x = (refX + (if (team == 0) 0f else L)) / 2f * .35f + refX * .65f - dir(team) * 4f; y = refY + (if (p.y > refY) 5f else -5f); p.maxSpeed = 7.6f }
                    hasBall && h != null && p !== h && !p.gk && dist(p, h.x, h.y) < 22f && p.line >= 2 -> {
                        // Los que están cerca se ofrecen: un poco más adelante y abiertos.
                        x = max(2f, min(L - 2f, x + dir(team) * 2f)); y = y + sin(clock * .6f + p.phase) * 2f
                        if (p.line == 3 && rnd.nextFloat() < .002f) p.maxSpeed = 8.4f
                    }
                }
                // Si hay una puesta en escena, nadie se mete en la zona de la jugada sin ser parte de ella.
                if (stagingBall != null) {
                    val dd = hypot(x - stagingBall[0], y - stagingBall[1])
                    if (dd < 20f) { x = stagingBall[0] + (x - stagingBall[0]) / max(dd, .1f) * 20f; y = stagingBall[1] + (y - stagingBall[1]) / max(dd, .1f) * 20f }
                }
                if (mode == Mode.KICKOFF) x = if (team == 0) min(x, L / 2f - 1.5f) else max(x, L / 2f + 1.5f)
                p.tx = x.coerceIn(1f, L - 1f); p.ty = y.coerceIn(1f, W - 1f)
            }
        }
    }

    private fun movePlayers(dt: Float) {
        for (p in players) {
            val dx = p.tx - p.x
            val dy = p.ty - p.y
            val d = hypot(dx, dy)
            val sp = min(p.maxSpeed, d * 2.4f)
            val dvx = if (d > .05f) dx / d * sp else 0f
            val dvy = if (d > .05f) dy / d * sp else 0f
            val a = min(1f, 5.5f * dt)
            p.vx += (dvx - p.vx) * a
            p.vy += (dvy - p.vy) * a
            p.x += p.vx * dt
            p.y += p.vy * dt
            val s = hypot(p.vx, p.vy)
            if (s > .6f) {
                val want = atan2(p.vy, p.vx)
                var diff = want - p.heading
                while (diff > PI) diff -= 2f * PI.toFloat()
                while (diff < -PI) diff += 2f * PI.toFloat()
                p.heading += diff * min(1f, dt * 9f)
                p.stride += s * dt / (1.1f + .36f * s)
            } else {
                val want = atan2(by - p.y, bx - p.x)
                var diff = want - p.heading
                while (diff > PI) diff -= 2f * PI.toFloat()
                while (diff < -PI) diff += 2f * PI.toFloat()
                p.heading += diff * min(1f, dt * 4f)
            }
        }
    }
}

// ---------------------------------------------------------------- dibujo

private fun px(v: Float) = v.roundToInt().toFloat()

private fun DrawScope.r(x: Float, y: Float, w: Float, h: Float, c: Color) = drawRect(c, Offset(px(x), px(y)), Size(w, h))

/** Dibuja el tablero completo en píxeles gordos (se usa dentro de un PixelDraw). */
private fun DrawScope.drawBoard(b: BoardSim, mineColor: Color, theirColor: Color, mineSecond: Color, theirSecond: Color) {
    val w = size.width
    val h = size.height
    val ps = min(w / (BoardSim.L + 10f), h / (BoardSim.W + 8f))
    val ox = (w - BoardSim.L * ps) / 2f
    val oy = (h - BoardSim.W * ps) / 2f
    drawRect(Color(0xFF0E2A1C), Offset.Zero, size)
    // Césped en franjas verticales.
    val bands = 14
    for (i in 0 until bands) {
        drawRect(
            if (i % 2 == 0) Color(0xFF2E9448) else Color(0xFF29873F),
            Offset(px(ox + BoardSim.L * ps * i / bands), px(oy)), Size(BoardSim.L * ps / bands + 1f, BoardSim.W * ps),
        )
    }
    val line = Color(0xCCFFFFFF)
    val lw = 1f
    fun hl(y: Float, x0: Float, x1: Float) = r(ox + x0 * ps, oy + y * ps, (x1 - x0) * ps, lw, line)
    fun vl(x: Float, y0: Float, y1: Float) = r(ox + x * ps, oy + y0 * ps, lw, (y1 - y0) * ps, line)
    hl(0f, 0f, BoardSim.L); hl(BoardSim.W, 0f, BoardSim.L); vl(0f, 0f, BoardSim.W); vl(BoardSim.L, 0f, BoardSim.W)
    vl(BoardSim.L / 2f, 0f, BoardSim.W)
    for (end in 0..1) {
        val x0 = if (end == 0) 0f else BoardSim.L - 16.5f
        val x1 = if (end == 0) 16.5f else BoardSim.L
        hl(13.84f, x0, x1); hl(BoardSim.W - 13.84f, x0, x1)
        vl(if (end == 0) 16.5f else BoardSim.L - 16.5f, 13.84f, BoardSim.W - 13.84f)
        val s0 = if (end == 0) 0f else BoardSim.L - 5.5f
        val s1 = if (end == 0) 5.5f else BoardSim.L
        hl(24.84f, s0, s1); hl(BoardSim.W - 24.84f, s0, s1)
        vl(if (end == 0) 5.5f else BoardSim.L - 5.5f, 24.84f, BoardSim.W - 24.84f)
        // Arco.
        val gx = if (end == 0) -2f else BoardSim.L
        r(ox + gx * ps, oy + (BoardSim.W / 2f - 3.66f) * ps, 2f * ps, 7.32f * ps, Color(0x66FFFFFF))
    }
    drawCircle(line, 9.15f * ps, Offset(px(ox + BoardSim.L / 2f * ps), px(oy + BoardSim.W / 2f * ps)), style = Stroke(1f))

    // Sombras, jugadores y pelota, de arriba hacia abajo.
    val meP = b.me
    // El árbitro se dibuja entre los jugadores según su altura, como uno más.
    val refDrawn = booleanArrayOf(false)
    fun drawRef() {
        val rf = b.ref
        val x = ox + rf.x * ps
        val y = oy + rf.y * ps
        val step = if (hypot(rf.vx, rf.vy) > .8f) (if ((rf.stride * 2f).toInt() % 2 == 0) 1f else 0f) else 0f
        val black = Color(0xFF15171A)
        val yellow = Color(0xFFF2D03B)
        r(x - 2f, y + 1.5f, 4f, 1f, Color(0x55000000))
        r(x - 1.5f, y + .5f, 1f, 2f + step, black)
        r(x + .5f, y + .5f, 1f, 2f + (1f - step), black)
        r(x - 1.5f, y - 2f, 3f, 2.5f, black)
        r(x - 1.5f, y - 1f, 3f, 1f, yellow)
        r(x - 1f, y - 3.5f, 2f, 1.5f, Color(0xFFE7B58F))
        if (rf.arm > 0f) {
            // Brazo en alto con el silbato, y las rayitas del pitazo.
            r(x + 1.5f, y - 2f - 3f * rf.arm, 1f, 3f * rf.arm + 1f, Color(0xFFE7B58F))
            if (rf.arm >= 1f) {
                r(x + 1f, y - 6f, 1f, 1f, Color.White)
                if (rf.whistling in 0f..3.4f && ((rf.whistling * 6f).toInt() % 2 == 0)) {
                    val burst = yellow
                    r(x + 3.5f, y - 7f, 1f, 1f, burst)
                    r(x + 4.5f, y - 5.5f, 1f, 1f, burst)
                    r(x - 3.5f, y - 7f, 1f, 1f, burst)
                    r(x - 4.5f, y - 5.5f, 1f, 1f, burst)
                }
            }
        }
    }
    val sorted = b.players.sortedBy { it.y }
    for (p in sorted) {
        if (!refDrawn[0] && b.ref.y <= p.y) { drawRef(); refDrawn[0] = true }
        val x = ox + p.x * ps
        val y = oy + p.y * ps
        val body = if (p.team == 0) mineColor else theirColor
        val second = if (p.team == 0) mineSecond else theirSecond
        val skin = Color(Palette.skins[p.look % Palette.skins.size])
        val gk = p.gk
        val shirt = if (gk) Color(0xFFFF9F1A) else body
        val step = if (hypot(p.vx, p.vy) > .8f) (if ((p.stride * 2f).toInt() % 2 == 0) 1f else 0f) else 0f
        r(x - 2f, y + 1.5f, 4f, 1f, Color(0x55000000))
        // Piernas, tronco, cabeza.
        r(x - 1.5f, y + .5f, 1f, 2f + step, second.copy(alpha = 1f))
        r(x + .5f, y + .5f, 1f, 2f + (1f - step), second.copy(alpha = 1f))
        r(x - 1.5f, y - 2f, 3f, 2.5f, shirt)
        r(x - 1f, y - 3.5f, 2f, 1.5f, skin)
        if (p === meP) {
            drawCircle(Color(0xFF3BE8E0), 4.6f, Offset(px(x), px(y + 1f)), style = Stroke(1f))
            r(x - 1f, y - 8f + (if ((b.clock * 4f).toInt() % 2 == 0) 0f else 1f), 3f, 1f, Color(0xFFFFD23F))
            r(x, y - 7f + (if ((b.clock * 4f).toInt() % 2 == 0) 0f else 1f), 1f, 1f, Color(0xFFFFD23F))
        }
    }
    if (!refDrawn[0]) drawRef()
    val bxp = ox + b.bx * ps
    val byp = oy + b.by * ps - b.bz * ps * .5f
    r(bxp - 1f, oy + b.by * ps + .5f, 2f, 1f, Color(0x66000000))
    r(bxp - 1f, byp - 1.5f, 2f, 2f, Color.White)
    r(bxp, byp - .5f, 1f, 1f, Color(0xFF222222))
}

/** El tablero en pantalla: arriba va el aviso de ocasión mientras todos corren a sus puestos. */
@Composable
fun LiveBoard(board: BoardSim, speed: Int, modifier: Modifier = Modifier) {
    val frame = remember { mutableIntStateOf(0) }
    // El bucle arranca una sola vez por partido: lee la velocidad actual, no la que había al empezar.
    val speedNow by rememberUpdatedState(speed)
    LaunchedEffect(board) {
        var last = withFrameNanos { it }
        // Cuando el árbitro pita el final, el tablero queda quieto: no hace falta seguir dibujando.
        while (!board.frozen) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceAtMost(.05f)
                last = now
                board.update(dt * (1.4f + .35f * speedNow))
                frame.intValue++
            }
        }
    }
    val mine = Color(board.mineColor)
    val theirs = Color(board.theirColor)
    Box(modifier.clip(PxShape)) {
        PixelDraw(Modifier.fillMaxSize(), frame, escala = 6) {
            drawBoard(board, mine, theirs, Color(board.mineSecond), Color(board.theirSecond))
        }
        board.banner?.let { text ->
            Text(
                text,
                style = T.Title.copy(color = C.Ink),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
                    .clip(PxShape)
                    .background(C.Lime)
                    .padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
    }
}
