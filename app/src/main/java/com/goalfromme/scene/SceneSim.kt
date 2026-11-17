package com.goalfromme.scene

import com.goalfromme.ai.Narrator
import com.goalfromme.audio.AvSync
import com.goalfromme.model.Attr
import com.goalfromme.model.Skill
import com.goalfromme.model.Trait
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

const val GOAL_HALF = 3.66f
const val GOAL_H = 2.44f

/** Probabilidad de que un remate tuyo que se iba lejos termine en el palo o rozándolo (ver `nearMiss`). */
const val NEAR_MISS = .4f

/** Paso fijo de la física de la jugada. */
private const val STEP = 1f / 120f

/** Colores (ARGB) de los cartelitos. */
const val TAG_MATE = 0xFF5CE0E8.toInt()
const val TAG_BAD = 0xFFFF5A4F.toInt()
const val TAG_GOOD = 0xFFD9F24A.toInt()

enum class Pose {
    IDLE, RUN, KICK, JUMP, DIVE, FALLEN, SLIDE, CELEBRATE, HEAD_HANDS, CROUCH,
    /** Cabezazo: salto con el cuello hacia adelante. */
    HEADER,
    /** Control orientado: amortigua la pelota que le llega. */
    CONTROL,
    /** Amague: pasa el pie por encima de la pelota. */
    FEINT,
    /** El arquero atrapa la pelota y la sostiene. */
    CATCH,
    /** Chilena: en el aire, de espaldas, pateando por arriba de la cabeza. */
    BICYCLE,
    /** Rabona: patea con la pierna cruzada por detrás de la de apoyo. */
    RABONA,
    /** Taco: patea hacia atrás con el talón. */
    BACKHEEL,
}

val Actor.isKicking get() = pose == Pose.KICK || pose == Pose.RABONA || pose == Pose.BACKHEEL

enum class CamShot { WIDE, FOLLOW, SHOT_BEHIND, BEHIND_GOAL, SIDE, CELEBRATE, REPLAY }

/** Diferencia angular más corta de `a` a `b`, en (-PI, PI]. */
fun angDiff(b: Float, a: Float): Float {
    var d = (b - a) % (2f * PI.toFloat())
    if (d > PI.toFloat()) d -= 2f * PI.toFloat()
    if (d < -PI.toFloat()) d += 2f * PI.toFloat()
    return d
}

class Actor(val spec: ActorSpec, /** Figurante: se ve en la cancha pero no interviene en la jugada. */ val extra: Boolean = false) {
    val side get() = spec.side
    var x = spec.x
    var y = spec.y
    var z = 0f
    var vx = 0f
    var vy = 0f
    var zv = 0f
    var tx = spec.x
    var ty = spec.y
    var maxSpeed = 6f
    var pose = Pose.IDLE
    var poseT = 0f
    /** Festeja un gol propio: ahí se ve el festejo elegido (en una asistencia, no). */
    var showOff = false
    var anim = 0f
    var stun = 0f
    var cooldown = 0f
    var diveDir = 0f
    var hasRun = false
    var rolled = false
    val isKeeper get() = side == Side.KEEPER
    val speed get() = hypot(vx, vy)

    /** Hacia dónde mira el cuerpo, en radianes: (cos, sin) apunta a +x, +y. */
    var heading = 0f
    /** Giro actual (rad/s, suavizado): el cuerpo se inclina hacia adentro de la curva. */
    var turnRate = 0f
    /** Fase de la zancada, en ciclos completos (dos pasos por ciclo). */
    var stride = 0f
    /** Aceleración hacia adelante, suavizada: el tronco se tira hacia adelante al arrancar. */
    var lean = 0f
    /** Si no es NaN, el cuerpo gira hacia ese rumbo sin importar hacia dónde corre (patadas, cabezazos). */
    var aimHeading = Float.NaN
    /** Trayecto guionado de la armada previa: x0, y0, x1, y1. Mientras exista, el jugador va por ahí. */
    var path: FloatArray? = null
    /** Pierna que patea en la animación actual. */
    var kickLeft = false
    /** Segundos desde el inicio de la patada hasta el contacto con la pelota. */
    var kickContact = .17f
    /** Fuerza del golpe, 0..1: abre o cierra la pierna de atrás. */
    var kickPower = .6f
    /** Punto al que mira la cabeza (la pelota casi siempre). */
    var lookX = 0f
    var lookY = 0f
    var lookZ = .6f
    /** Hacia dónde estira las manos el arquero en la estirada. */
    var reachX = 0f
    var reachZ = 1f
    /** Altura del cuerpo en metros: no todos miden lo mismo. */
    val height: Float = 1.70f + ((spec.looks * 53) % 97) / 97f * .2f + if (spec.side == Side.KEEPER) .05f else 0f
}

/** Cartelito sobre un jugador para entender la jugada: quién recibe, quién corta, quién define. */
class Tag(val who: Actor, val text: String, val color: Int, val from: Float, val until: Float)

class Ball {
    var x = 0f
    var y = 0f
    var z = 0.11f
    var vx = 0f
    var vy = 0f
    var vz = 0f
    var spin = 0f
    var inNet = false

    /** Velocidad aparente (m/s) calculada del desplazamiento, sirve para girar y estirar la pelota. */
    var dx = 0f
    var dy = 0f
    var dz = 0f

    /** Orientación de la pelota (cuaternión) y velocidad angular (rad/s). */
    var qw = 1f
    var qx = 0f
    var qy = 0f
    var qz = 0f
    var wx = 0f
    var wy = 0f
    var wz = 0f

    /** Gira la pelota según su velocidad angular. */
    fun rotate(dt: Float) {
        val w = sqrt(wx * wx + wy * wy + wz * wz)
        if (w < 1e-3f || dt <= 0f) return
        val half = w * dt * .5f
        val s = kotlin.math.sin(half) / w
        val dw = cos(half)
        val dxq = wx * s
        val dyq = wy * s
        val dzq = wz * s
        val nw = dw * qw - dxq * qx - dyq * qy - dzq * qz
        val nx = dw * qx + dxq * qw + dyq * qz - dzq * qy
        val ny = dw * qy - dxq * qz + dyq * qw + dzq * qx
        val nz = dw * qz + dxq * qy - dyq * qx + dzq * qw
        val l = sqrt(nw * nw + nx * nx + ny * ny + nz * nz)
        qw = nw / l; qx = nx / l; qy = ny / l; qz = nz / l
    }
}

private enum class FlightKind { PASS, SHOT, CROSS, CLEARANCE }

private class Flight(
    val kind: FlightKind,
    var fx: Float, var fy: Float, var fz: Float,
    val cx: Float, val cy: Float,
    val tx: Float, val ty: Float, val tz: Float,
    val apex: Float,
    val dur: Float,
    val from: Actor?,
    val to: Actor?,
) {
    var u = 0f
    var keeperChecked = false
    var wallChecked = false
    var blockers = mutableSetOf<Actor>()
    var speed = 0f
    var isHeader = false
    var missDetail = ""
    var spinSet = false
    /** Pérdida de velocidad a lo largo del recorrido (0 = constante). Un pase rasante pierde mucha; un remate casi nada. */
    var decel = 0f
    /** Pase de la armada previa: nadie lo corta, siempre llega. */
    var scripted = false
    /** Habilidad especial con la que se patea o se pasa. */
    var skill: Skill? = null
    /** Vaselina: pasa por arriba de las manos del arquero. */
    var chip = false
    /** Pase con gesto: el punto justo de la carrera. El receptor va ahí; si la fuerza no fue la justa, la pelota no llega o se pasa. */
    var leadX = Float.NaN
    var leadY = Float.NaN
    /** Segundos que la pelota lleva quieta al final del recorrido esperando al receptor. */
    var overT = 0f
    /** Un "casi" (va al palo o rozándolo): el arquero la ve pasar. */
    var nearMiss = false
}

/** Una jugada autónoma. Nadie la controla: el jugador decide y ejecuta según sus estadísticas. */
class SceneSim(val spec: SceneSpec) {
    enum class Phase { INTRO, PLAY, OUTCOME, REPLAY, DONE }

    val rng = Random(spec.seed)
    /** Azar sólo para lo que se ve (efecto de la pelota, gestos): no altera el resultado de la jugada. */
    private val vrng = Random(spec.seed xor 0x5EED5L)
    /** Sorteo aparte para el "casi" (palo o roce): no altera el resto de la jugada. */
    private val nearRng = Random(spec.seed xor 0x90575L)
    val actors: List<Actor> = spec.actors.map { Actor(it) }
    val me: Actor = actors.first { it.side == Side.ME }
    val keeper: Actor = actors.first { it.isKeeper }
    val mates: List<Actor> = actors.filter { it.side == Side.MATE }
    val rivals: List<Actor> = actors.filter { it.side == Side.RIVAL }
    /** Figurantes que dan vida a la cancha: se mueven y miran la jugada, pero no intervienen en ella. */
    val extras = mutableListOf<Actor>()
    /** Todos los que se dibujan: los de la jugada y los figurantes. */
    val everyone = ArrayList<Actor>(actors)
    /** Cartelitos activos (el dibujo mira `clock` para saber cuáles mostrar). */
    val tags = ArrayList<Tag>()
    private fun tag(who: Actor, text: String, color: Int, secs: Float = 1.5f) {
        tags.removeAll { it.who === who || it.until < clock - 1f }
        tags += Tag(who, text, color, clock, clock + secs)
    }
    val ball = Ball()
    val defensive = spec.type.defensive

    var phase = Phase.INTRO
        private set
    var clock = 0f
        private set
    var camShot = CamShot.WIDE
        private set
    var camShotAge = 0f
        private set
    var caption = ""
        private set
    /** Golpes a la pelota que todavía no sonaron (la pantalla los va vaciando): sirve para poner el sonido del pase o del remate. */
    val sounds = ArrayDeque<SceneSound>()
    var captionAge = 0f
        private set
    var result: SceneResult? = null
        private set
    var netRipple = 0f
        private set
    var flash = 0f
        private set
    var timeScale = 1f
        private set
    var replayT = 0f
        private set
    var goalSideCam = if (rng.nextBoolean()) 1f else -1f
        private set
    /** 0..1: cuánto grita la gente. Sube con el remate y explota con el gol. */
    var crowdExcite = .15f
        private set
    /** 0..1: sacudón de cámara (gol, palo, golpe). */
    var shake = 0f
        private set
    /** Variante de cámara: parte de que ninguna jugada se vea igual a otra. */
    val camVariant = rng.nextInt(3)

    private var introDur = 2.6f
    private var introT = introDur
    /** Tiempo y duración de la armada previa (la presentación de la jugada es una jugada viva). */
    private var buildT = 0f
    private var buildDur = 2.6f
    /** 0 normal; 1 festeja mi equipo; 2 festeja el rival. */
    private var extraMode = 0
    private var ball0x = 0f
    private var ball0y = 0f
    private var outcomeT = 0f
    /** Segundos desde que se decidió cómo termina la jugada. */
    var outcomeAge = 0f
        private set
    private var holder: Actor? = null
    private var holderSince = 0f
    private var flight: Flight? = null
    private var thinkT = 0f
    private var playT = 0f
    private var tasks = mutableListOf<Pair<Float, () -> Unit>>()

    /**
     * Golpes visuales que esperan su turno: destello, sacudida y red que se mueve arrancan [AvSync.LEAD_S] después del
     * sonido que los acompaña (cada uno: segundos que faltan, destello, sacudida, red). Son solo imagen: no deciden nada.
     */
    private val impulses = ArrayList<FloatArray>()

    private fun impact(flash: Float = 0f, shake: Float = 0f, ripple: Float = 0f) {
        if (impulses.size < 12) impulses += floatArrayOf(AvSync.LEAD_S, flash, shake, ripple)
    }

    private fun tickImpulses(realDt: Float) {
        if (impulses.isEmpty()) return
        val it = impulses.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p[0] -= realDt
            if (p[0] <= 0f) {
                flash = max(flash, p[1])
                shake = max(shake, p[2])
                netRipple = max(netRipple, p[3])
                it.remove()
            }
        }
    }
    private var carryAim: Pair<Float, Float>? = null
    private var carrySince = 0f
    private var mePassedLast = false
    private var returnPending = false
    private var keeperReact = 0f
    private var keeperTargetX = 0f
    private var keeperGuessing = false
    private var slowUntil = 0f
    private val s = spec.stats
    private val tension = spec.tension
    private val rain = spec.env.weather == Weather.LLUVIA || spec.env.weather == Weather.TORMENTA
    private val mud = spec.env.pitch == PitchState.BARRO
    private val pitchPassFactor = when (spec.env.pitch) {
        PitchState.BARRO -> .82f
        PitchState.RESECO -> 1.04f
        PitchState.GASTADO -> .94f
        PitchState.IMPECABLE -> 1f
    }

    // Lo que acaba en el informe del partido.
    private var shots = 0
    private var onTarget = 0
    private var passes = 0
    private var passesBad = 0
    private var keyPasses = 0
    private var dribblesWon = 0
    private var dribblesLost = 0
    private var tacklesWon = 0
    private var tacklesLost = 0
    private var shotSide = 0
    private var nemesis: String? = null

    /** Cuadro de la repetición: por jugador x, y, z, rumbo, zancada, tiempo de pose, vx, vy; y la pelota. */
    private class Snap(val st: FloatArray, val poses: Array<Pose>, val ball: FloatArray)
    private val snaps = ArrayDeque<Snap>()
    private var stepAcc = 0f
    private var snapTimer = 0f
    private var replayIdx = 0f

    init {
        for (a in actors) {
            a.maxSpeed = when (a.side) {
                Side.ME -> sprintSpeed()
                Side.MATE -> 5.4f + a.spec.skill * .025f
                Side.RIVAL -> 5.0f + a.spec.skill * .028f
                Side.KEEPER -> 4.2f
            }
        }
        setup()
        placeKeeper(1f)
        keeper.x = keeper.tx
        keeper.y = keeper.ty
        for (a in actors) a.heading = faceAngle(a)
        ball0x = ball.x
        ball0y = ball.y
        prepareBuildUp()
        for (a in everyone) if (a.heading == 0f) a.heading = faceAngle(a)
        ballFollow(snap = true)
    }

    private fun sprintSpeed() = 5.2f + s[Attr.PACE] * .036f

    private fun setup() {
        val taker = actors.firstOrNull { it.spec.role == Role.TAKER }
        when (spec.type) {
            SceneType.EDGE_SHOT, SceneType.TAP_IN -> giveBall(mates.first())
            SceneType.FREE_KICK, SceneType.PENALTY -> {
                ball.x = me.x
                ball.y = me.y
                me.x += sign(me.x + .01f) * 1.3f
                me.y += 2.2f
                me.tx = me.x
                me.ty = me.y
            }
            SceneType.CORNER_HEADER, SceneType.AERIAL_DEFENSE -> {
                val t = taker ?: mates.first()
                ball.x = t.x - sign(t.x) * .7f
                ball.y = t.y + .6f
            }
            SceneType.CORNER_KICK -> {
                ball.x = me.x - sign(me.x) * .7f
                ball.y = me.y + .6f
            }
            SceneType.RECOVERY, SceneType.VOLLEY -> giveBall(rivals.first { it.spec.role == Role.TARGET })
            else -> giveBall(me)
        }
        ballFollow(snap = true)
    }

    private fun giveBall(a: Actor) {
        holder = a
        flight = null
        holderSince = clock
    }

    /**
     * Avanza la jugada. La física corre en pasos fijos de 1/120 s: así la jugada sale igual
     * si se mira en pantalla o si se salta, y la pelota no atraviesa nada a baja velocidad de cuadros.
     */
    fun update(realDt: Float) {
        if (phase == Phase.DONE) return
        lastTouchAge += realDt
        tickAsks(realDt)
        stepAcc += realDt
        var guard = 0
        while (stepAcc >= STEP && phase != Phase.DONE && guard++ < 12) {
            // Un gesto que pide la jugada quieta la deja congelada: el tiempo que pasa mientras tanto no se acumula.
            if (ask?.freezes == true) {
                stepAcc = 0f
                break
            }
            step(STEP)
            stepAcc -= STEP
        }
        if (guard >= 12) stepAcc = 0f
    }

    // ---------------------------------------------------------------- gestos (lo que hace la persona)

    /**
     * Si es true, en los momentos clave la jugada se detiene y pide un gesto (ver [Interaction]). Apagado, el jugador
     * resuelve todo solo con sus estadísticas, igual que siempre: es lo que usan "Saltar" y los tests.
     */
    var interactive = false

    /** El gesto que tiene la jugada congelada ahora mismo, o null. */
    var ask: Interaction? = null
        private set

    /** La carrera (tocar rápido): no frena la jugada, corre a la par. */
    var runAsk: MashInteraction? = null
        private set
    private var askThen: ((Interaction?) -> Unit)? = null

    /** El último gesto resuelto y hace cuánto (segundos de pantalla), para mostrar cómo salió. */
    var lastTouch: Interaction? = null
        private set
    var lastTouchAge = 99f
        private set
    private val touchNotes = ArrayList<TouchNote>()
    private var dribbleAsks = 0
    private var tackleAsks = 0
    private var jumpAsked = false

    /** La nota del salto en el córner: también afina el cabezazo que viene después. */
    private var jumpQuality: Float? = null

    /** Pide un gesto. Si no se puede (jugada no interactiva, ya hay otro), sigue de inmediato sin nota. */
    private fun askFor(i: Interaction, then: (Interaction?) -> Unit) {
        if (!interactive || phase != Phase.PLAY || ask != null) {
            then(null)
            return
        }
        val wasRunning = runAsk != null || (lastTouch?.kind == TouchKind.MASH && lastTouchAge < .6f)
        runAsk?.let {
            it.cutShort()
            // Se anota sin destello ni veredicto: si no, el "SIN PIQUE" de la carrera tapaba el gesto que acaba de aparecer.
            touchNotes += it.note()
            runAsk = null
        }
        if (wasRunning) i.armDelay = .55f
        ask = i
        askThen = then
    }

    private fun logTouch(i: Interaction) {
        if (i.kind == TouchKind.AIM) return
        lastTouch = i
        lastTouchAge = 0f
        touchNotes += i.note()
        // Lo que se siente en la cancha (solo visual: el destello, la sacudida y la hinchada no deciden nada).
        when (i.grade) {
            Grade.PERFECT -> { impact(flash = .55f, shake = .7f); crowdExcite = max(crowdExcite, .7f) }
            Grade.GOOD -> { impact(shake = .3f); crowdExcite = max(crowdExcite, .4f) }
            Grade.OK -> impact(shake = .15f)
            Grade.POOR, Grade.FAIL -> { impact(shake = .55f); crowdExcite = max(crowdExcite, .3f) }
        }
    }

    private fun tickAsks(dt: Float) {
        runAsk?.let { r ->
            r.tick(dt)
            if (r.done) {
                logTouch(r)
                runAsk = null
            }
        }
        val a = ask ?: return
        a.tick(dt)
        if (a.done) {
            ask = null
            logTouch(a)
            val cb = askThen
            askThen = null
            cb?.invoke(a)
        }
    }

    /** Suelta todos los gestos y deja que el jugador resuelva solo lo que quede de la jugada. */
    fun endInteractions() {
        interactive = false
        runAsk = null
        val had = ask
        val cb = askThen
        ask = null
        askThen = null
        if (had != null) cb?.invoke(null)
    }

    /** Arranca la carrera de tocar rápido (si la jugada es interactiva). */
    private fun startRun(secs: Float) {
        if (!interactive) return
        runAsk = Touches.run(s, secs)
    }

    /** Qué tan apretada está la jugada: sube el tiempo exigido a los gestos. */
    private fun touchDifficulty(): Float {
        val nearest = rivals.filter { it.stun <= 0f }.minOfOrNull { hypot(it.x - me.x, it.y - me.y) } ?: 99f
        return Touches.difficulty(s, tension, nearest < 2.6f)
    }

    private fun step(realDt: Float) {
        timeScale = if (clock < slowUntil) .42f else 1f
        val dt = realDt * timeScale
        clock += dt
        captionAge += realDt
        camShotAge += realDt
        flash = max(0f, flash - realDt * 1.6f)
        netRipple = max(0f, netRipple - realDt * .7f)
        shake = max(0f, shake - realDt * 2.4f)
        tickImpulses(realDt)
        crowdExcite += (.15f - crowdExcite) * min(1f, realDt * .5f)
        when (phase) {
            Phase.INTRO -> {
                introT -= realDt
                buildT += dt
                runTasks(dt)
                moveActors(dt)
                stepBall(dt)
                if (introT <= 0f) {
                    // Termina la armada: cada uno sigue por su cuenta con la velocidad que traía.
                    for (a in everyone) a.path = null
                    phase = Phase.PLAY
                    setCam(CamShot.FOLLOW)
                    begin()
                }
            }
            Phase.PLAY -> {
                playT += dt
                runTasks(dt)
                moveActors(dt)
                stepBall(dt)
                if (phase == Phase.PLAY) brain(dt)
                recordSnap(realDt)
            }
            Phase.OUTCOME -> {
                moveActors(dt)
                stepBall(dt)
                if (outcomeAge < .8f) recordSnap(realDt)
                outcomeAge += realDt
                outcomeT -= realDt
                if (outcomeT <= 0f) {
                    val big = result?.outcome == SceneOutcome.GOAL || result?.outcome == SceneOutcome.ASSIST
                    if (big && snaps.size > 30) startReplay() else phase = Phase.DONE
                }
            }
            Phase.REPLAY -> stepReplay(realDt)
            Phase.DONE -> Unit
        }
    }

    /** Corre la jugada hasta el final sin animar: lo usa "Saltar" y los tests de balance. */
    fun runToEnd(maxSeconds: Float = 60f) {
        // Saltar la jugada deja lo que falte en manos de las estadísticas.
        endInteractions()
        var t = 0f
        while (phase != Phase.DONE && t < maxSeconds) {
            update(1f / 30f)
            t += 1f / 30f
        }
        if (result == null) {
            finish(SceneOutcome.LOST_DUEL, Attr.COMPOSURE, "La jugada se diluyó sin consecuencias.", 0f)
            phase = Phase.DONE
        }
    }

    fun skipCinematicEnding() {
        if (phase == Phase.OUTCOME || phase == Phase.REPLAY) phase = Phase.DONE
    }

    /** Salta la presentación: corre la armada previa de golpe para que todos queden donde la jugada empieza. */
    fun skipIntro() {
        var guard = 0
        while (phase == Phase.INTRO && guard++ < 4000) step(STEP)
    }

    // ---------------------------------------------------------------- apertura de la jugada

    private fun begin() {
        when (spec.type) {
            SceneType.BREAKAWAY -> {
                think(.7f)
                carryAim = spec.side * .5f to 7f
                say(Narrator.running(rng, spec.myName))
                startRun(2.6f)
            }
            SceneType.EDGE_SHOT, SceneType.TAP_IN -> {
                after(.75f) { launchPass(mates.first(), me, forced = true) }
                say(Narrator.mateFeeds(rng, mates.first().spec.short, spec.myName))
            }
            SceneType.ONE_TWO -> {
                val m = mates.first()
                after(.7f) {
                    launchPass(me, m, forced = false)
                    returnPending = true
                    me.tx = m.spec.runX ?: (me.x * .5f)
                    me.ty = m.spec.runY ?: 14f
                    me.hasRun = true
                }
                say(Narrator.oneTwoStart(rng, spec.myName, m.spec.short))
            }
            SceneType.THROUGH_BALL -> {
                think(.9f)
                say(Narrator.liftsHead(rng, spec.myName))
            }
            SceneType.CUTBACK -> {
                think(.9f)
                carryAim = sign(me.x) * 13f to 6f
                say(Narrator.onTheWing(rng, spec.myName))
                startRun(2.4f)
            }
            SceneType.DRIBBLE_DUEL -> {
                think(1.3f)
                val d = rivals.first()
                carryAim = (d.x + spec.side * 4f) to (d.y - 5f)
                nemesis = d.spec.short
                say(Narrator.faceUp(rng, spec.myName, d.spec.short))
            }
            SceneType.FREE_KICK, SceneType.PENALTY -> {
                say(if (spec.type == SceneType.PENALTY) Narrator.penaltySetup(rng, spec.myName, keeper.spec.short) else Narrator.freeKickSetup(rng, spec.myName))
                me.pose = Pose.IDLE
                after(1.6f) {
                    // Se para detrás de la pelota, en la dirección del arco, con el pie de patada alineado.
                    val gx = -ball.x
                    val gy = -ball.y
                    val gl = max(hypot(gx, gy), .1f)
                    val dx = gx / gl
                    val dy = gy / gl
                    val side = if (s.leftFooted) 1f else -1f
                    me.tx = ball.x - dx * .60f + (-dy) * .115f * side
                    me.ty = ball.y - dy * .60f + dx * .115f * side
                    me.maxSpeed = 4.6f
                    me.pose = Pose.RUN
                    me.hasRun = true
                }
                // La patada empieza antes: el contacto cae a los 2,45 s.
                after(2.17f) { strikeDeadBall() }
            }
            SceneType.CORNER_HEADER -> {
                val t = actors.first { it.spec.role == Role.TAKER }
                say(Narrator.cornerUp(rng, spec.myName))
                after(1.1f) { launchCross(t, me) }
            }
            SceneType.CORNER_KICK -> {
                val tgt = mates.firstOrNull { it.spec.role == Role.TARGET } ?: mates.first()
                say(Narrator.cornerTaker(rng, spec.myName, tgt.spec.short))
                me.pose = Pose.IDLE
                // Pegarle a tiempo afina el centro: la pelota cae más cerca de la cabeza del compañero.
                after(1.3f) {
                    askFor(Touches.shot(s, touchDifficulty(), askSeed(), "¡CENTRO!", "Córner")) { t ->
                        val pass = s[Attr.PASSING]
                        var sigma = .35f + (1f - pass / 100f) * 1.9f
                        if (t != null) sigma *= TouchTuning.sigmaMul(t.quality)
                        mePassedLast = true
                        launchCross(me, tgt, sigma = sigma)
                    }
                }
            }
            SceneType.VOLLEY -> {
                val c = holder!!
                say(Narrator.volleySetup(rng, spec.myName, c.spec.short))
                // El despeje sale mordido y cae justo en la puerta del área, a media altura.
                after(.9f) { launchCross(c, me, endZ = .75f) }
            }
            SceneType.AERIAL_DEFENSE -> {
                val t = actors.first { it.spec.role == Role.TAKER }
                val tgt = rivals.first { it.spec.role == Role.TARGET }
                nemesis = tgt.spec.short
                say(Narrator.cornerAgainst(rng, spec.myName, tgt.spec.short))
                after(1.1f) { launchCross(t, tgt) }
            }
            SceneType.RECOVERY -> {
                val c = holder!!
                nemesis = c.spec.short
                say(Narrator.counterAgainst(rng, c.spec.short, spec.myName))
                startRun(3f)
            }
        }
    }

    private var kickBusy = false

    // ---- habilidades especiales
    private var skillBonus = 0f
    private val usedSkills = LinkedHashSet<Skill>()
    private var shotSkill: Skill? = null

    private fun useSkill(sk: Skill, bonus: Float) {
        usedSkills += sk
        skillBonus += bonus
    }

    /**
     * Patada con gesto: el cuerpo se arma, golpea y recién entonces sale la pelota. Si en el medio lo
     * desposeen, la acción no ocurre (la jugada termina antes).
     */
    private fun kick(a: Actor, aimX: Float, aimY: Float, contact: Float, power: Float, pose: Pose = Pose.KICK, action: () -> Unit) {
        kickBusy = true
        a.pose = pose
        a.poseT = 0f
        a.kickLeft = if (a === me) s.leftFooted else (a.spec.looks % 5 == 0)
        a.kickContact = contact
        a.kickPower = power.coerceIn(.2f, 1f)
        a.aimHeading = atan2(aimY - a.y, aimX - a.x)
        after(contact) {
            kickBusy = false
            action()
        }
    }

    /** Arma la patada y, en el contacto, suelta la pelota en vuelo desde donde esté en ese instante. */
    private fun release(from: Actor, f: Flight, contact: Float, aimX: Float, aimY: Float, power: Float, pose: Pose = Pose.KICK, shot: Boolean = false, then: () -> Unit = {}) {
        // El golpe suena un instante antes de que la pelota salga (ver AvSync); en cámara lenta el instante se estira igual.
        after((contact - AvSync.LEAD_S * timeScale).coerceAtLeast(0f)) {
            if (sounds.size < 16) sounds.addLast(if (shot) SceneSound.SHOT else SceneSound.PASS)
        }
        kick(from, aimX, aimY, contact, power, pose) {
            f.fx = ball.x
            f.fy = ball.y
            f.fz = ball.z
            flight = f
            holder = null
            then()
        }
    }

    private fun after(delay: Float, block: () -> Unit) {
        tasks.add(delay to block)
    }

    private fun runTasks(dt: Float) {
        if (tasks.isEmpty()) return
        val current = tasks
        tasks = mutableListOf()
        for ((t, block) in current) {
            val remaining = t - dt
            if (remaining <= 0f) block() else tasks.add(remaining to block)
            if (phase != Phase.PLAY && phase != Phase.INTRO) return
        }
    }

    private fun think(delay: Float) {
        thinkT = delay
    }

    // ---------------------------------------------------------------- movimiento

    private fun moveActors(dt: Float) {
        if (dt <= 0f) return
        for (a in everyone) {
            a.poseT += dt
            a.cooldown = max(0f, a.cooldown - dt)
            if (a.stun > 0f) {
                a.stun -= dt
                damp(a, dt)
                if (a.stun <= 0f && (a.pose == Pose.FALLEN || a.pose == Pose.SLIDE)) {
                    a.pose = Pose.IDLE
                    a.poseT = 0f
                }
                continue
            }
            if (a.path != null) {
                scriptedMove(a, dt)
                continue
            }
            if (a.extra) extraAi(a) else if (phase == Phase.PLAY) aiTarget(a, dt)
            val dx = a.tx - a.x
            val dy = a.ty - a.y
            val d = hypot(dx, dy)
            var limit = a.maxSpeed
            if (mud && a === holder) limit *= .88f
            // Al patear apoya el pie y frena; al barrer, se desliza hasta frenar.
            if (a.isKicking && a.poseT < a.kickContact + .1f) limit *= .4f
            if (a === me && Skill.ARRANQUE in s.skills && a.pose == Pose.RUN) limit *= 1.05f
            // Si la persona está tocando para que corra, el ritmo de sus dedos es la velocidad (sin tocar, un poco menos).
            if (a === me) runAsk?.let { limit *= it.speedFactor }
            if ((a.pose == Pose.CONTROL || a.pose == Pose.CATCH)) limit *= .45f
            // Mientras el delantero arma la patada, la defensa todavía no reacciona del todo.
            if (kickBusy && a.side == Side.RIVAL) limit *= .45f
            if (a.pose == Pose.SLIDE) {
                if (a.poseT <= dt * 1.5f && a.speed > 1f) a.heading = atan2(a.vy, a.vx)
                limit = 0f
                if (a.poseT > .8f) {
                    a.pose = Pose.IDLE
                    a.poseT = 0f
                }
            }
            // Un cuerpo no cambia de rumbo de golpe: para girar tiene que aflojar.
            val tgtAng = if (d > .3f) atan2(dy, dx) else a.heading
            if (a.speed > 1.5f && !a.isKeeper && a.pose == Pose.RUN) {
                limit *= .62f + .38f * max(0f, cos(angDiff(tgtAng, a.heading)))
            }
            val desired = min(limit, d * 3.2f)
            val nx = if (d > .001f) dx / d else 0f
            val ny = if (d > .001f) dy / d else 0f
            val accel = min(1f, (if (a.isKeeper) 11f else if (a.pose == Pose.SLIDE) 1.7f else 5f) * dt)
            val ovx = a.vx
            val ovy = a.vy
            a.vx += (nx * desired - a.vx) * accel
            a.vy += (ny * desired - a.vy) * accel
            a.x += a.vx * dt
            a.y += a.vy * dt
            updateBody(a, dt, ovx, ovy)
            tickPose(a)
        }
        if (holder != null) ballFollow()
    }

    /** Rumbo, giro, zancada e inclinación a partir del movimiento de este paso. */
    private fun updateBody(a: Actor, dt: Float, ovx: Float, ovy: Float) {
        val want = wantedHeading(a)
        val err = angDiff(want, a.heading)
        val maxTurn = if (!a.aimHeading.isNaN()) 13f else max(3.2f, 10f - a.speed)
        val turn = err.coerceIn(-maxTurn * dt, maxTurn * dt)
        a.heading += turn
        a.turnRate += (turn / dt - a.turnRate) * min(1f, dt * 8f)
        val sp = a.speed
        if (sp > .2f) a.stride += sp * dt / (1.1f + .36f * sp)
        val fwdAcc = ((a.vx - ovx) * cos(a.heading) + (a.vy - ovy) * sin(a.heading)) / dt
        a.lean += (fwdAcc - a.lean) * min(1f, dt * 6f)
        a.anim += sp * dt * 1.6f
        if (a.z > 0f || a.zv != 0f) {
            a.z += a.zv * dt
            a.zv -= 9.8f * dt
            if (a.z <= 0f) {
                a.z = 0f
                a.zv = 0f
                if (a.pose == Pose.JUMP || a.pose == Pose.HEADER) a.pose = Pose.IDLE
                // Chilena y palomita terminan en el piso.
                if (a.pose == Pose.BICYCLE || (a.pose == Pose.DIVE && !a.isKeeper)) {
                    a.pose = Pose.FALLEN
                    a.poseT = 0f
                    a.stun = .9f
                }
            }
        }
    }

    /** Cambios de pose automáticos: de parado a corriendo, fin de una patada, de un control, etc. */
    private fun tickPose(a: Actor) {
        val sp = a.speed
        if (a.pose == Pose.IDLE && sp > .8f) a.pose = Pose.RUN
        if (a.pose == Pose.RUN && sp < .3f) a.pose = Pose.IDLE
        if (a.isKicking && a.poseT > a.kickContact + .34f) {
            a.pose = Pose.RUN
            a.aimHeading = Float.NaN
        }
        if ((a.pose == Pose.CONTROL || a.pose == Pose.FEINT) && a.poseT > .38f) a.pose = Pose.RUN
    }

    /** Un jugador que sigue un trayecto fijo (la armada previa de la jugada) a velocidad constante. */
    private fun scriptedMove(a: Actor, dt: Float) {
        val p = a.path ?: return
        val k = (buildT / max(buildDur, .01f)).coerceIn(0f, 1f)
        val ovx = a.vx
        val ovy = a.vy
        a.x = p[0] + (p[2] - p[0]) * k
        a.y = p[1] + (p[3] - p[1]) * k
        if (k < 1f) {
            a.vx = (p[2] - p[0]) / buildDur
            a.vy = (p[3] - p[1]) / buildDur
        }
        updateBody(a, dt, ovx, ovy)
        tickPose(a)
        if (a.pose == Pose.IDLE && a.speed > .5f) a.pose = Pose.RUN
    }

    /** Rumbo al que quiere mirar: hacia donde corre, o hacia la jugada si está parado. */
    private fun wantedHeading(a: Actor): Float {
        if (!a.aimHeading.isNaN()) return a.aimHeading
        return when {
            a.pose == Pose.SLIDE || a.pose == Pose.FALLEN || a.pose == Pose.DIVE ||
                a.pose == Pose.JUMP || a.pose == Pose.HEADER || a.isKicking || a.pose == Pose.BICYCLE -> a.heading
            a.isKeeper -> faceAngle(a)
            a.speed > .9f -> atan2(a.vy, a.vx)
            else -> faceAngle(a)
        }
    }

    /** Quien está parado mira la pelota si la jugada está cerca; si no, hacia el arco. */
    private fun faceAngle(a: Actor): Float {
        val d = hypot(ball.x - a.x, ball.y - a.y)
        return if (d > 1.2f && d < 45f) atan2(ball.y - a.y, ball.x - a.x) else atan2(-a.y, -a.x)
    }

    private fun damp(a: Actor, dt: Float) {
        a.vx *= max(0f, 1f - 4f * dt)
        a.vy *= max(0f, 1f - 4f * dt)
        a.x += a.vx * dt
        a.y += a.vy * dt
        a.stride += a.speed * dt / (1.1f + .36f * a.speed)
    }

    /** Los figurantes se acomodan según la pelota: la línea sube y baja con la jugada, y festejan el gol. */
    private fun extraAi(a: Actor) {
        if (extraMode != 0) {
            val mine = a.side == Side.MATE
            if ((extraMode == 1 && mine) || (extraMode == 2 && !mine)) {
                if (a.pose != Pose.CELEBRATE && hypot(a.tx - a.x, a.ty - a.y) < 1.4f) {
                    a.pose = Pose.CELEBRATE
                    a.poseT = 0f
                }
                return
            }
            a.tx = a.x
            a.ty = a.y
            if (a.speed < .6f && a.pose == Pose.IDLE) {
                a.pose = Pose.HEAD_HANDS
                a.poseT = 0f
            }
            return
        }
        a.maxSpeed = if (a.side == Side.RIVAL) 4.3f else 4.8f
        var gx = a.spec.x + (ball.x - ball0x) * .25f
        var gy = a.spec.y + (ball.y - ball0y) * .45f
        // No se meten encima de los que juegan.
        for (m in actors) {
            val d = hypot(a.x - m.x, a.y - m.y)
            if (d < 4.5f && d > .01f) {
                gx += (a.x - m.x) / d * (4.5f - d) * 1.5f
                gy += (a.y - m.y) / d * (4.5f - d) * 1.5f
            }
        }
        a.tx = gx.coerceIn(-31f, 31f)
        a.ty = gy.coerceIn(2f, 100f)
    }

    private fun newExtra(side: Side, x: Float, y: Float, r: Random): Actor {
        val sp = ActorSpec(side, "", "", 2 + r.nextInt(20), 55f, x, y, Role.NONE, null, null, r.nextInt(100))
        val e = Actor(sp, extra = true)
        e.maxSpeed = if (side == Side.RIVAL) 4.3f else 4.8f
        e.heading = atan2(-y, -x)
        extras += e
        everyone += e
        return e
    }

    /** Pone un jugador en un punto de partida y le da el trayecto hasta donde empieza de verdad la jugada. */
    private fun script(a: Actor, sx: Float, sy: Float) {
        val x0 = sx.coerceIn(-32f, 32f)
        val y0 = sy.coerceIn(1f, 98f)
        a.path = floatArrayOf(x0, y0, a.x, a.y)
        a.x = x0
        a.y = y0
        a.heading = atan2(a.path!![3] - y0, a.path!![2] - x0)
        a.vx = (a.path!![2] - x0) / 3f
        a.vy = (a.path!![3] - y0) / 3f
    }

    /**
     * La presentación de la jugada es la jugada viva: los jugadores llegan corriendo a sus puestos y
     * la ocasión nace de un pase real de un compañero. Al terminar, todo está donde la jugada empezaba.
     */
    private fun prepareBuildUp() {
        val vr = Random(spec.seed xor 0xB017D0L)
        fun r(a: Float, b: Float) = a + vr.nextFloat() * (b - a)
        val type = spec.type
        val dynamic = when (type) {
            SceneType.BREAKAWAY, SceneType.THROUGH_BALL, SceneType.CUTBACK, SceneType.DRIBBLE_DUEL, SceneType.ONE_TWO,
            SceneType.EDGE_SHOT, SceneType.TAP_IN, SceneType.RECOVERY -> true
            else -> false
        }
        buildDur = if (dynamic) 3.2f else 2.6f
        introDur = buildDur
        introT = buildDur
        val taken = actors.map { it.x to it.y }
        val keeperX = keeper.x

        if (dynamic) {
            val feeder: Actor?
            when (type) {
                SceneType.EDGE_SHOT, SceneType.TAP_IN -> {
                    // El compañero que tiene la pelota la trae hasta su puesto mientras tu jugador se ofrece.
                    val m = mates.first()
                    script(m, m.x + r(-3f, 3f), m.y + r(9f, 13f))
                    script(me, me.x - sign(me.x + .01f) * r(1f, 4f), me.y + r(8f, 12f))
                    feeder = null
                }
                SceneType.RECOVERY -> {
                    val c = holder!!
                    script(c, c.x + r(-3f, 3f), c.y + r(10f, 14f))
                    script(me, me.x + r(-2f, 2f), me.y + r(10f, 15f))
                    feeder = null
                }
                else -> {
                    val dy = when (type) { SceneType.BREAKAWAY -> 13f; SceneType.CUTBACK -> 15f; SceneType.THROUGH_BALL -> 10f; else -> 11f }
                    val dx = if (type == SceneType.CUTBACK) 0f else -sign(me.x + .01f) * r(2f, 5f)
                    script(me, me.x + dx, me.y + dy)
                    // Un compañero (figurante) le da el pase que lo deja en carrera.
                    val fx = me.path!![0] - sign(me.path!![2] + .01f) * r(8f, 12f)
                    val fy = me.path!![1] + r(2f, 6f)
                    val f = newExtra(Side.MATE, fx.coerceIn(-30f, 30f), fy, vr)
                    f.path = floatArrayOf(f.x, f.y, f.x + r(-1.5f, 1.5f), f.y - r(3f, 4.5f))
                    f.vx = (f.path!![2] - f.x) / buildDur
                    f.vy = (f.path!![3] - f.y) / buildDur
                    f.heading = atan2(f.vy, f.vx)
                    holder = f
                    holderSince = clock
                    feeder = f
                }
            }
            for (a in actors) {
                if (a.path != null || a.isKeeper || a === me) continue
                when (a.side) {
                    Side.RIVAL -> if (a.spec.role != Role.WALL && a.spec.role != Role.TAKER) script(a, a.x + r(-3f, 3f), a.y + r(6f, 10f))
                    Side.MATE -> if (a.spec.role != Role.TAKER) script(a, a.x + r(-2f, 2f), a.y + r(8f, 13f))
                    else -> Unit
                }
            }
            if (feeder != null) {
                // El pase: sale a los 0,35 s (más el armado) y llega justo a donde tu jugador va a estar.
                val tRel = .35f
                val tArr = 1.55f
                val p = me.path!!
                val k = tArr / buildDur
                val tx = p[0] + (p[2] - p[0]) * k
                val ty = p[1] + (p[3] - p[1]) * k
                val contact = .22f
                after(tRel) {
                    val dist = hypot(tx - ball.x, ty - ball.y)
                    val dur = max(.5f, tArr - tRel - contact)
                    val side = if (vr.nextBoolean()) 1f else -1f
                    val fl = Flight(
                        FlightKind.PASS, ball.x, ball.y, .11f,
                        (ball.x + tx) / 2f + side * dist * .03f, (ball.y + ty) / 2f,
                        tx, ty, .11f, .05f, dur, feeder, me,
                    )
                    fl.decel = .1f
                    fl.scripted = true
                    release(feeder, fl, contact, tx, ty, .6f)
                }
            }
        } else {
            // Jugadas de pelota parada: los de adentro se acomodan, se empujan, buscan su marca.
            for (a in actors) {
                if (a.isKeeper) continue
                if (a.spec.role == Role.WALL || a.spec.role == Role.TAKER) continue
                if ((type == SceneType.FREE_KICK || type == SceneType.PENALTY || type == SceneType.CORNER_KICK) && a === me) continue
                script(a, a.x + r(-2.5f, 2.5f), a.y + r(-2.5f, 2.5f))
            }
        }
        spawnExtras(vr, taken, keeperX)
        if (holder != null) ballFollow()
    }

    private fun spawnExtras(vr: Random, taken0: List<Pair<Float, Float>>, keeperX: Float) {
        val taken = taken0.toMutableList()
        fun r(a: Float, b: Float) = a + vr.nextFloat() * (b - a)
        fun place(side: Side, x0: Float, x1: Float, y0: Float, y1: Float, minD: Float) {
            repeat(40) {
                val x = r(x0, x1)
                val y = r(y0, y1)
                if (taken.all { hypot(it.first - x, it.second - y) > minD }) {
                    taken += x to y
                    val e = newExtra(side, x, y, vr)
                    // Llegan a su puesto como todos.
                    e.path = floatArrayOf(x, y + (if (buildDur > 3f) r(5f, 9f) else r(-2f, 2f)), x, y)
                    val p = e.path!!
                    e.x = p[0]; e.y = p[1]
                    e.vx = (p[2] - p[0]) / buildDur; e.vy = (p[3] - p[1]) / buildDur
                    e.heading = atan2(e.vy, e.vx)
                    return
                }
            }
        }
        val defensive = spec.type.defensive
        val setPiece = spec.type == SceneType.FREE_KICK || spec.type == SceneType.PENALTY ||
            spec.type == SceneType.CORNER_HEADER || spec.type == SceneType.AERIAL_DEFENSE || spec.type == SceneType.CORNER_KICK
        val baseY = if (setPiece) 22f else max(16f, min(60f, me.y + 6f))
        val foes = if (defensive) Side.MATE else Side.RIVAL
        val friends = if (defensive) Side.RIVAL else Side.MATE
        // Los que defienden, en línea atrás; los que acompañan, detrás de la jugada.
        place(foes, -26f, -12f, baseY - 8f, baseY + 6f, 6f)
        place(foes, 12f, 28f, baseY - 8f, baseY + 6f, 6f)
        place(foes, -24f, 24f, baseY + 8f, baseY + 20f, 6f)
        place(friends, -26f, -8f, baseY + 4f, baseY + 18f, 6f)
        place(friends, 8f, 26f, baseY + 4f, baseY + 18f, 6f)
        place(friends, -20f, 20f, baseY + 18f, baseY + 32f, 6f)
        if (!setPiece) place(foes, -28f, 28f, baseY + 20f, baseY + 34f, 6f)
        @Suppress("UNUSED_VARIABLE") val unused = keeperX
    }

    private fun aiTarget(a: Actor, dt: Float) {
        val h = holder
        when (a.side) {
            Side.KEEPER -> keeperAi(a, dt)
            Side.ME -> {
                if (defensive) meDefend(a)
                else if (h === me) carryTarget(a)
                else if (flight?.to === me) {
                    val f = flight!!
                    a.tx = if (f.leadX.isNaN()) f.tx else f.leadX
                    a.ty = if (f.leadY.isNaN()) f.ty else f.leadY
                }
            }
            Side.MATE -> {
                if (defensive) {
                    a.tx = a.spec.runX ?: (a.x * .8f)
                    a.ty = a.spec.runY ?: 16f
                } else if (h === a) {
                    a.tx = a.x * .7f
                    a.ty = max(10f, a.y - 8f)
                } else if (flight?.to === a) {
                    val f = flight!!
                    a.tx = if (f.leadX.isNaN()) f.tx else f.leadX
                    a.ty = if (f.leadY.isNaN()) f.ty else f.leadY
                } else if (a.spec.role == Role.RUNNER) {
                    a.tx = a.spec.runX ?: a.x
                    a.ty = a.spec.runY ?: a.y
                }
            }
            Side.RIVAL -> rivalAi(a)
        }
    }

    private fun rivalAi(a: Actor) {
        val f = flight
        if (f != null && f.to === a && f.from?.side == Side.RIVAL && f.kind == FlightKind.PASS) {
            a.tx = f.tx
            a.ty = f.ty
            return
        }
        when (a.spec.role) {
            Role.WALL, Role.TAKER -> return
            Role.TARGET -> {
                if (holder === a) {
                    a.tx = a.x * .55f
                    a.ty = max(9f, a.y - 10f)
                    a.maxSpeed = 5.6f + a.spec.skill * .022f
                } else if (flight?.to === a) {
                    a.tx = flight!!.tx
                    a.ty = flight!!.ty
                }
            }
            Role.RUNNER -> {
                a.tx = a.spec.runX ?: a.x
                a.ty = a.spec.runY ?: 14f
            }
            Role.CHASER -> {
                val t = holder ?: return
                a.tx = t.x + t.vx * .35f
                a.ty = t.y + t.vy * .35f
            }
            Role.MARKER -> {
                // Se ubica entre su marca y el arco.
                val t = if (defensive) me else (holder ?: me)
                val mark = mates.minByOrNull { hypot(it.x - a.x, it.y - a.y) } ?: t
                val focus = if (hypot(t.x - a.x, t.y - a.y) < 6f && t === holder) t else mark
                a.tx = focus.x * .92f
                a.ty = max(1f, focus.y - 1.4f)
            }
            else -> Unit
        }
    }

    private fun meDefend(a: Actor) {
        val target = holder?.takeIf { it.side == Side.RIVAL } ?: flight?.to ?: return
        val lead = min(.9f, hypot(target.x - a.x, target.y - a.y) / max(a.maxSpeed, 1f))
        a.tx = target.x + target.vx * lead
        a.ty = target.y + target.vy * lead
    }

    private fun carryTarget(a: Actor) {
        val aim = carryAim
        var gx: Float
        var gy: Float
        if (aim != null && hypot(aim.first - a.x, aim.second - a.y) > 2.5f) {
            gx = aim.first
            gy = aim.second
        } else {
            carryAim = null
            gx = a.x * .55f
            gy = max(5f, a.y - 9f)
        }
        // Esquiva al rival más cercano que tenga adelante.
        val nearest = rivals.filter { it.stun <= 0f && it.spec.role != Role.WALL }
            .minByOrNull { hypot(it.x - a.x, it.y - a.y) }
        if (nearest != null) {
            val d = hypot(nearest.x - a.x, nearest.y - a.y)
            if (d < 5f && nearest.y < a.y + 1f) {
                val away = if (nearest.x > a.x) -1f else 1f
                gx += away * (5f - d) * 1.4f
            }
        }
        a.tx = gx.coerceIn(-31f, 31f)
        a.ty = gy.coerceAtLeast(1.5f)
    }

    private fun placeKeeper(strength: Float) {
        val by = ball.y.coerceAtLeast(.5f)
        val out = min(if (spec.type == SceneType.PENALTY) .1f else 5.5f, by * .2f)
        val ky = max(.2f, out * strength)
        keeper.ty = ky
        keeper.tx = (ball.x * (ky / by)).coerceIn(-GOAL_HALF, GOAL_HALF) + spec.keeperBias * .25f
    }

    private fun keeperAi(a: Actor, dt: Float) {
        val f = flight
        if (f != null && f.kind == FlightKind.SHOT) {
            if (keeperReact > 0f) {
                keeperReact -= dt
                return
            }
            a.maxSpeed = 3.8f + a.spec.skill * .03f
            a.tx = keeperTargetX
            if (a.pose != Pose.DIVE && abs(keeperTargetX - a.x) > 1.0f) {
                // Estirada: sale con un impulso hacia el costado y sube según la altura de la pelota.
                a.pose = Pose.DIVE
                a.poseT = 0f
                a.diveDir = sign(keeperTargetX - a.x)
                a.reachX = keeperTargetX
                val u = (1f - a.y / max(f.fy, .1f)).coerceIn(0f, 1f)
                a.reachZ = f.fz + (f.tz - f.fz) * u + f.apex * 4f * u * (1f - u)
                a.zv = 2.0f + max(0f, a.reachZ - 1f) * 1.5f
                a.z = .01f
                a.vx += a.diveDir * (1.2f + a.spec.skill * .01f)
                a.maxSpeed = 5.2f + a.spec.skill * .02f
            }
            return
        }
        if (a.pose == Pose.DIVE && a.poseT > 1.5f && a.z <= 0f) {
            // Se levanta después de la estirada.
            a.pose = Pose.IDLE
            a.poseT = 0f
        }
        if (a.pose != Pose.DIVE && a.pose != Pose.CATCH) {
            a.maxSpeed = 4.2f
            placeKeeper(1f)
        }
    }

    // ---------------------------------------------------------------- pelota

    /**
     * La pelota que lleva un jugador no va pegada: la empuja en cada paso, rueda un poco más rápido que él
     * y la alcanza para el siguiente toque.
     */
    private fun ballFollow(snap: Boolean = false) {
        val h = holder ?: return
        if (kickBusy) return // durante el armado de la patada la pelota se queda donde está
        val ch = cos(h.heading)
        val sh = sin(h.heading)
        if (h.isKeeper && h.pose == Pose.CATCH) {
            ball.x = h.x + ch * .26f
            ball.y = h.y + sh * .26f
            ball.z = h.z + 1.15f
            return
        }
        val sp = h.speed
        val nx: Float
        val ny: Float
        val nz: Float
        if (sp < .8f) {
            // Parado: la pelota junto al pie.
            nx = h.x + ch * .5f - sh * .10f
            ny = h.y + sh * .5f + ch * .10f
            nz = .11f
        } else {
            val st = h.stride * 2f
            val ph = st - floor(st)
            val amp = (.2f + .05f * sp).coerceAtMost(.5f)
            val d = .38f + amp * sin(PI.toFloat() * ph.pow(.6f))
            val step = floor(st).toInt()
            val lat = (if (step % 2 == 0) .1f else -.1f) * sin(PI.toFloat() * ph)
            nx = h.x + ch * d - sh * lat
            ny = h.y + sh * d + ch * lat
            nz = .11f + .03f * sin(PI.toFloat() * ph)
        }
        // Recién recibida, la pelota llega al pie en un instante en vez de aparecer de golpe ahí.
        val k = if (!snap && clock - holderSince < .18f) min(1f, STEP * 18f) else 1f
        ball.x += (nx - ball.x) * k
        ball.y += (ny - ball.y) * k
        ball.z += (nz - ball.z) * k
        ball.spin += sp * .05f
    }

    private fun bez(a: Float, c: Float, b: Float, u: Float): Float {
        val v = 1f - u
        return v * v * a + 2 * v * u * c + u * u * b
    }

    private fun stepBall(dt: Float) {
        val ox = ball.x
        val oy = ball.y
        val oz = ball.z
        stepBallCore(dt)
        trackBall(ox, oy, oz, dt)
    }

    /** Velocidad aparente y giro de la pelota: rueda cuando está en el piso y conserva el efecto en el aire. */
    private fun trackBall(ox: Float, oy: Float, oz: Float, dt: Float) {
        if (dt <= 0f) return
        val b = ball
        val k = min(1f, dt * 30f)
        b.dx += ((b.x - ox) / dt - b.dx) * k
        b.dy += ((b.y - oy) / dt - b.dy) * k
        b.dz += ((b.z - oz) / dt - b.dz) * k
        if (b.z < .135f) {
            val r = .11f
            val k2 = min(1f, dt * 25f)
            b.wx += (-b.dy / r - b.wx) * k2
            b.wy += (b.dx / r - b.wy) * k2
            b.wz *= 1f - min(1f, dt * 3f)
        } else {
            val dec = 1f - .2f * dt
            b.wx *= dec
            b.wy *= dec
            b.wz *= dec
        }
        b.rotate(dt)
    }

    /** Efecto de la pelota en vuelo: hacia atrás o adelante según el golpe, y de costado si lleva comba. */
    private fun setFlightSpin(f: Flight) {
        val dx = f.tx - f.fx
        val dy = f.ty - f.fy
        val l = max(hypot(dx, dy), .01f)
        val v = max(f.speed, l / max(f.dur, .05f))
        val k = when (f.kind) {
            FlightKind.SHOT -> -.15f - vrng.nextFloat() * .5f
            FlightKind.PASS -> if (f.apex > 1f) -.5f else .8f
            else -> -.5f
        }
        val r = .11f
        ball.wx = -(dy / l) * v / r * k
        ball.wy = (dx / l) * v / r * k
        val midx = (f.fx + f.tx) / 2f
        val midy = (f.fy + f.ty) / 2f
        val curl = (-(dy / l)) * (f.cx - midx) + (dx / l) * (f.cy - midy)
        ball.wz = (curl.coerceIn(-2f, 2f)) * 5f
    }

    /** Avance (0..1) del recorrido en función del tiempo (0..1), con la pérdida de velocidad de la pelota. */
    private fun progress(u: Float, c: Float): Float = if (c <= 0f) u else (u - c * u * u) / (1f - c)

    private fun progressRate(u: Float, c: Float): Float = if (c <= 0f) 1f else (1f - 2f * c * u) / (1f - c)

    private fun stepBallCore(dt: Float) {
        val f = flight
        if (f != null) {
            if (!f.spinSet) {
                f.spinSet = true
                setFlightSpin(f)
            }
            f.u = min(1f, f.u + dt / f.dur)
            val u = f.u
            val p = progress(u, f.decel)
            ball.x = bez(f.fx, f.cx, f.tx, p)
            ball.y = bez(f.fy, f.cy, f.ty, p)
            ball.z = (f.fz + (f.tz - f.fz) * u + f.apex * 4f * u * (1f - u)).coerceAtLeast(.11f)
            ball.spin += dt * 12f
            when (f.kind) {
                FlightKind.PASS -> stepPass(f)
                FlightKind.SHOT -> stepShot(f)
                FlightKind.CROSS -> if (u >= 1f) crossArrives(f)
                FlightKind.CLEARANCE -> if (u >= 1f) endClearance()
            }
        } else if (holder == null) {
            stepLoose(dt)
        }
    }

    /** Un despeje que termina en el piso sigue como pelota suelta, con la velocidad que traía. */
    private fun endClearance() {
        flight?.let { looseFrom(it, 1f) }
    }

    /** Pelota suelta: gravedad, rebote que pierde energía, fricción del pasto y la red del arco. */
    private fun stepLoose(dt: Float) {
        val b = ball
        val air = 1f - .05f * dt
        b.vx *= air
        b.vy *= air
        b.x += b.vx * dt
        b.y += b.vy * dt
        b.z += b.vz * dt
        b.vz -= 9.8f * dt
        if (b.z <= .11f) {
            b.z = .11f
            if (b.vz < -1.1f) {
                // Rebote: pierde algo de altura y de velocidad horizontal.
                b.vz = -b.vz * .62f
                b.vx *= .88f
                b.vy *= .88f
            } else {
                b.vz = 0f
            }
            if (b.vz == 0f) {
                val sp = hypot(b.vx, b.vy)
                if (sp > 0f) {
                    val base = when (spec.env.pitch) {
                        PitchState.IMPECABLE -> 1.7f
                        PitchState.GASTADO -> 2.1f
                        PitchState.BARRO -> 3.2f
                        PitchState.RESECO -> 1.4f
                    } * (if (rain) 1.2f else 1f)
                    val ns = max(0f, sp - (base + .25f * sp) * dt)
                    b.vx *= ns / sp
                    b.vy *= ns / sp
                }
            }
        }
        if (b.inNet) {
            // La red cede y devuelve poco: la pelota muere adentro del arco.
            val side = GOAL_HALF - .12f
            if (b.y < -1.85f) { b.y = -1.85f; b.vy = -b.vy * .12f; b.vx *= .45f; b.vz *= .5f }
            if (abs(b.x) > side) { b.x = sign(b.x) * side; b.vx = -b.vx * .1f }
            if (b.z > GOAL_H - .1f) { b.z = GOAL_H - .1f; b.vz = -abs(b.vz) * .2f }
        } else if (b.y < -7.5f) {
            // Contra los carteles de publicidad.
            b.y = -7.5f; b.vy *= -.25f; b.vx *= .5f
        }
    }

    /** Velocidad de la pelota (m/s) en este instante del vuelo. */
    private fun flightVel(f: Flight, out: FloatArray) {
        val u = f.u
        val p = progress(u, f.decel)
        val pr = progressRate(u, f.decel)
        val dxdp = 2f * (1f - p) * (f.cx - f.fx) + 2f * p * (f.tx - f.cx)
        val dydp = 2f * (1f - p) * (f.cy - f.fy) + 2f * p * (f.ty - f.cy)
        out[0] = dxdp * pr / f.dur
        out[1] = dydp * pr / f.dur
        out[2] = ((f.tz - f.fz) + f.apex * 4f * (1f - 2f * u)) / f.dur
    }

    private val tmpVel = FloatArray(3)

    private fun looseFrom(f: Flight, scale: Float = 1f) {
        flightVel(f, tmpVel)
        ball.vx = tmpVel[0] * scale
        ball.vy = tmpVel[1] * scale
        ball.vz = tmpVel[2] * scale
        flight = null
    }

    // ---------------------------------------------------------------- pases

    private fun passSigma(from: Actor, dist: Float, forced: Boolean): Float {
        if (forced) return .35f
        val skill = if (from === me) s[Attr.PASSING] else from.spec.skill
        var sigma = (.22f + 2.3f * (1f - skill / 100f).pow(1.3f)) * (dist / 20f).coerceAtLeast(.4f)
        if (from === me) {
            if (Trait.ULTIMO_PASE in s.traits) sigma *= .75f
            sigma *= pressureFactor()
        }
        if (rain) sigma *= 1.1f
        return sigma
    }

    private fun launchPass(from: Actor, to: Actor, forced: Boolean) {
        // Un pase largo o filtrado mío se carga con el dedo: la fuerza justa llega al compañero, de más o de menos no.
        if (from === me && !forced && !defensive && interactive) {
            val dist = hypot(to.x - from.x, to.y - from.y)
            val type = spec.type
            if (dist >= 14f || type == SceneType.THROUGH_BALL || type == SceneType.CUTBACK) {
                val title = when {
                    type == SceneType.THROUGH_BALL -> "¡PASE FILTRADO!"
                    type == SceneType.CUTBACK -> "¡CENTRO ATRÁS!"
                    dist >= 26f -> "¡PASE LARGO!"
                    else -> "¡PASE!"
                }
                // Se marca a quién va el pase mientras se carga la fuerza (la jugada está quieta, el cartel queda fijo).
                passTarget = to
                tag(to, if (to === me) "TÚ" else to.spec.short.uppercase(), TAG_MATE, 99f)
                askFor(Touches.pass(s, dist, title)) { t -> deliverPass(from, to, forced, t) }
                return
            }
        }
        deliverPass(from, to, forced, null)
    }

    /** El gesto del último pase mío, para explicar si se quedó corto o se pasó. */
    private var passTouch: Interaction? = null

    /** A quién va el pase que se está cargando (la cámara lo encuadra junto con la pelota). */
    var passTarget: Actor? = null
        private set

    /** [touch] es el gesto de la persona (null si el pase sale solo). */
    private fun deliverPass(from: Actor, to: Actor, forced: Boolean, touch: Interaction?) {
        val dist0 = hypot(to.x - from.x, to.y - from.y)
        val isMe = from === me
        passTarget = null
        if (isMe) passTouch = touch
        val power = if (isMe) 13f + s[Attr.PASSING] * .1f else 13f + from.spec.skill * .09f
        val contact = if (forced) .24f else .21f
        // Busca el punto de la carrera del compañero al que él y la pelota llegan a la vez
        // (contando lo que tarda en armar la patada).
        var leadX = to.x
        var leadY = to.y
        val runs = to.hasRun || to.spec.role == Role.RUNNER
        val rdx = if (runs) to.tx - to.x else to.vx
        val rdy = if (runs) to.ty - to.y else to.vy
        val rlen = max(hypot(rdx, rdy), .01f)
        val runSpeed = if (runs) to.maxSpeed else min(to.speed, to.maxSpeed)
        var eta = dist0 / (power * pitchPassFactor) + contact
        repeat(4) {
            val travel = min(runSpeed * eta, if (runs) rlen else runSpeed * eta)
            leadX = to.x + rdx / rlen * travel
            leadY = to.y + rdy / rlen * travel
            eta = hypot(leadX - from.x, leadY - from.y) / (power * pitchPassFactor) + contact
        }
        // Habilidades de pase (solo las mías, y solo en pases libres).
        var sigmaMul = 1f
        var passPose = Pose.KICK
        var passSkill: Skill? = null
        if (isMe && !forced && !defensive) {
            if (Skill.PASE_QUIRURGICO in s.skills) sigmaMul *= .8f
            if (dist0 < 14f && Skill.TACO in s.skills && rng.nextFloat() < .35f) {
                passSkill = Skill.TACO; passPose = Pose.BACKHEEL; sigmaMul *= .95f
            } else if (dist0 in 14f..34f && Skill.RABONA in s.skills && rng.nextFloat() < .3f) {
                passSkill = Skill.RABONA; passPose = Pose.RABONA; sigmaMul *= 1.2f
            }
        }
        if (touch != null) sigmaMul *= TouchTuning.sigmaMul(touch.quality)
        val sigma = passSigma(from, dist0, forced) * sigmaMul
        var tx = leadX + gauss() * sigma
        var ty = leadY + gauss() * sigma
        if (touch != null) {
            // La fuerza que se le dio: de menos, la pelota muere antes del compañero; de más, se le va por detrás.
            val ldx = leadX - from.x
            val ldy = leadY - from.y
            val ll = max(hypot(ldx, ldy), .1f)
            tx += ldx / ll * touch.signed * dist0 * .55f
            ty += ldy / ll * touch.signed * dist0 * .55f
        }
        val dist = hypot(tx - from.x, ty - from.y)
        val lofted = dist > 26f || (!forced && dist > 15f && laneFactor(from.x, from.y, tx, ty) < .5f)
        // Con gesto, la fuerza también cambia la velocidad: de más, la pelota llega antes que el compañero y se le pasa.
        val force = if (touch != null) (1f + .4f * touch.signed).coerceIn(.65f, 1.4f) else 1f
        val speed = (if (lofted) power * .78f else power * pitchPassFactor) * force
        val apex = if (lofted) (dist * .13f).coerceIn(2.6f, 6f) else .05f
        val px = -(ty - from.y) / max(dist, .1f)
        val py = (tx - from.x) / max(dist, .1f)
        val bend = gauss() * .7f
        val fl = Flight(
            FlightKind.PASS, ball.x, ball.y, .11f,
            (from.x + tx) / 2 + px * bend, (from.y + ty) / 2 + py * bend,
            tx, ty, .11f, apex, dist / speed, from, to,
        )
        // Un pase rasante va perdiendo velocidad por el pasto; uno elevado casi no.
        fl.decel = if (lofted) .05f else (.10f / pitchPassFactor).coerceIn(.07f, .17f)
        fl.skill = passSkill
        if (touch != null) { fl.leadX = leadX; fl.leadY = leadY }
        release(from, fl, contact, tx, ty, ((speed - 10f) / 14f), passPose) {
            mePassedLast = isMe
            passSkill?.let { tag(from, it.label.uppercase(), TAG_GOOD, 1.6f) }
            // El receptor queda marcado mientras viaja la pelota: se ve a quién va el pase.
            tag(to, (if (to === me) "TÚ" else to.spec.short.uppercase()), TAG_MATE, fl.dur + .35f)
        }
    }

    private fun stepPass(f: Flight) {
        if (f.scripted) {
            // Pase de la armada previa: nadie lo corta, y el que recibe lo controla.
            if (f.u >= 1f) {
                val to = f.to
                flight = null
                if (to != null) {
                    giveBall(to)
                    to.pose = Pose.CONTROL
                    to.poseT = 0f
                }
            }
            return
        }
        if (f.from?.side == Side.RIVAL) {
            val to = f.to
            if (to == null) return
            if (f.u >= 1f) f.overT += STEP
            // Lo recibe cuando llega a la pelota (antes la pelota saltaba hasta él desde varios metros).
            if ((f.u > .55f && hypot(to.x - ball.x, to.y - ball.y) < 1.3f) || f.overT > 2.5f) giveBall(to)
            return
        }
        // Pases rasantes: un rival que llega puede cortarlos.
        if (ball.z < 1.9f) {
            for (r in rivals) {
                if (r in f.blockers || r.spec.role == Role.WALL) continue
                if (hypot(r.x - ball.x, r.y - ball.y) < 1.25f) {
                    f.blockers += r
                    val passSkill = if (f.from === me) s[Attr.PASSING] else (f.from?.spec?.skill ?: 50f)
                    var chance = (.42f + (r.spec.skill - passSkill) * .012f).coerceIn(.12f, .78f)
                    if (f.to === me) chance *= .45f
                    if (rng.nextFloat() < chance) {
                        r.pose = Pose.SLIDE
                        r.poseT = 0f
                        nemesis = r.spec.short
                        loseByPass(r, f)
                        return
                    }
                }
            }
        }
        val to = f.to
        if (to != null && f.u > .55f && hypot(to.x - ball.x, to.y - ball.y) < 1.3f && ball.z < 2.1f) {
            completePass(f)
            receive(to)
            return
        }
        if (f.u >= 1f) {
            if (to != null && hypot(to.x - ball.x, to.y - ball.y) < 3f) {
                completePass(f)
                receive(to)
                return
            }
            // No llegó a quien iba: si hay un rival cerca, la agarra él; si no, se fue larga.
            val thief = rivals.filter { it.stun <= 0f && it.spec.role != Role.WALL }.minByOrNull { hypot(it.x - ball.x, it.y - ball.y) }
            if (thief != null && hypot(thief.x - ball.x, thief.y - ball.y) < 5f) {
                nemesis = thief.spec.short
                loseByPass(thief, f)
            } else {
                badPass(f)
            }
        }
    }

    /** Un pase mío cuenta como bueno recién cuando llega a su compañero. */
    private fun completePass(f: Flight) {
        if (f.from === me) passes++
        f.skill?.let { if (f.from === me) useSkill(it, if (it == Skill.RABONA) .08f else .05f) }
    }

    private fun badPass(f: Flight) {
        flight = null
        holder = null
        looseFrom(f, .45f)
        if (f.from === me) {
            passesBad++
            f.to?.let { tag(it, "SIN PASE", TAG_BAD, 1.4f) }
            val why = if ((passTouch?.signed ?: 0f) > .3f) "Lo soltaste con demasiada fuerza: la pelota se fue más allá de ${f.to?.spec?.short ?: "tu compañero"}."
            else "Pase ${s[Attr.PASSING].toInt()}: le faltó medida y se fue larga."
            finish(SceneOutcome.BAD_PASS, Attr.PASSING, why, -.12f)
        } else {
            finish(SceneOutcome.MATE_MISSED, Attr.COMPOSURE, "El pase le llegó largo a ${f.to?.spec?.short ?: "tu compañero"}.", -.02f)
        }
    }

    private fun loseByPass(r: Actor, f: Flight) {
        holder = r.takeIf { it.side == Side.RIVAL }
        flight = null
        if (r.side == Side.RIVAL) tag(r, "¡CORTA!", TAG_BAD, 1.6f)
        if (f.from === me) {
            passesBad++
            val short = (passTouch?.signed ?: 0f) < -.3f
            finish(
                SceneOutcome.INTERCEPTED, Attr.PASSING,
                if (short) "Lo soltaste sin fuerza: la pelota se quedó corta y ${r.spec.short} se la llevó."
                else Narrator.explainPassCut(rng, s[Attr.PASSING].toInt(), r.spec.short),
                -.18f,
            )
        } else {
            finish(
                SceneOutcome.MATE_MISSED, Attr.COMPOSURE,
                "Te llegó mal o tarde: ${r.spec.short} anticipó la jugada.", -.02f,
            )
        }
    }

    private fun receive(a: Actor) {
        giveBall(a)
        a.pose = Pose.CONTROL
        a.poseT = 0f
        val firstTouch = rng.nextFloat() * .15f
        if (defensive) return
        if (a === me) {
            mePassedLast = false
            if (spec.type == SceneType.ONE_TWO) {
                after(.12f + firstTouch) { if (holder === me) launchShot(me, false) }
                return
            }
            think(if (spec.type == SceneType.TAP_IN || spec.type == SceneType.EDGE_SHOT) .05f + firstTouch else .25f + firstTouch)
            return
        }
        if (returnPending) {
            returnPending = false
            after(.4f + firstTouch) { launchPass(a, me, forced = false) }
            return
        }
        // Un compañero recibió mi pase: define según su calidad.
        val dist = hypot(a.x, a.y)
        val wait = if (dist > 26f) 1.5f else .3f + firstTouch
        after(wait) { if (holder === a) launchShot(a, false) }
    }

    private fun launchCross(from: Actor, to: Actor, sigma: Float = .4f + (1f - from.spec.skill / 100f) * 1.8f, endZ: Float = 2.25f) {
        val tx = to.x + gauss() * sigma
        val ty = to.y + gauss() * sigma
        // El que ejecuta se acomoda detrás de la pelota, mirando hacia donde va el centro.
        val ux0 = tx - ball.x
        val uy0 = ty - ball.y
        val ul = max(hypot(ux0, uy0), .1f)
        from.x = ball.x - ux0 / ul * .62f
        from.y = ball.y - uy0 / ul * .62f
        val dist = hypot(tx - ball.x, ty - ball.y)
        val contact = .26f
        val fl = Flight(
            FlightKind.CROSS, ball.x, ball.y, .11f,
            (ball.x + tx) / 2, (ball.y + ty) / 2 + sign(from.x) * 1.5f,
            tx, ty, endZ, (dist * .22f).coerceIn(3.4f, 6f), dist / 15f, from, to,
        )
        fl.decel = .05f
        to.tx = tx
        to.ty = ty
        release(from, fl, contact, tx, ty, .9f) { setCam(CamShot.FOLLOW) }
        after(max(.1f, contact + dist / 15f - .42f)) {
            // La volea se pega desde el piso: nadie salta.
            if (spec.type == SceneType.VOLLEY) return@after
            val duelists = actors.filter { !it.isKeeper && it.side != Side.MATE || it === me || it === to }
                .filter { hypot(it.x - to.x, it.y - to.y) < 2.2f }
            for (d in duelists) {
                d.zv = 3.8f
                d.z = .01f
                d.pose = if (d === me || d === to) Pose.HEADER else Pose.JUMP
                d.poseT = 0f
            }
        }
    }

    private fun crossArrives(f: Flight) {
        flight = null
        when (spec.type) {
            SceneType.CORNER_KICK -> { cornerArrives(f); return }
            SceneType.VOLLEY -> { volleyArrives(f); return }
            else -> Unit
        }
        // Con la pelota en el aire y todos saltando, la persona elige el momento del salto.
        if (interactive && !jumpAsked && ask == null) {
            jumpAsked = true
            val title = if (spec.type == SceneType.CORNER_HEADER) "¡SALTA!" else "¡DESPEJA!"
            askFor(Touches.jump(s, touchDifficulty(), askSeed(), title)) { t -> resolveCross(f, t) }
            return
        }
        resolveCross(f, null)
    }

    /** La disputa de la pelota aérea. [jump] es el salto de la persona: a tiempo suma chances, tarde las resta. */
    private fun resolveCross(f: Flight, jump: Interaction?) {
        val swing = jump?.let { TouchTuning.swing(it.quality, .5f) } ?: 0f
        if (spec.type == SceneType.CORNER_HEADER) {
            val marker = rivals.filter { it.spec.role == Role.MARKER }.minByOrNull { hypot(it.x - me.x, it.y - me.y) }
            val skill = marker?.spec?.skill ?: 50f
            val mine = s[Attr.PHYSICAL] * .65f + s[Attr.COMPOSURE] * .15f + s[Attr.SHOOTING] * .2f
            var chance = .52f + (mine - skill) * .012f
            if (hypot(me.x - ball.x, me.y - ball.y) > 2.3f) chance -= .25f
            chance += swing
            jumpQuality = jump?.quality
            if (rng.nextFloat() < chance.coerceIn(.1f, .9f)) {
                aerialFinish()
            } else {
                marker?.let { nemesis = it.spec.short }
                clearBall(marker ?: keeper)
                finish(
                    SceneOutcome.LOST_DUEL, Attr.PHYSICAL,
                    Narrator.explainDuel(rng, s[Attr.PHYSICAL].toInt(), marker?.spec?.short ?: "la defensa"), -.12f,
                )
            }
        } else {
            val tgt = f.to!!
            val mine = s[Attr.DEFENDING] * .55f + s[Attr.PHYSICAL] * .45f
            var chance = .5f + (mine - tgt.spec.skill) * .013f
            if (Trait.MURO in s.traits) chance += .1f
            chance += swing
            if (rng.nextFloat() < chance.coerceIn(.12f, .92f)) {
                tacklesWon++
                clearBall(me)
                finish(
                    SceneOutcome.CLEARED, Attr.DEFENDING,
                    Narrator.explainClear(rng, s[Attr.PHYSICAL].toInt(), tgt.spec.short), .42f,
                )
            } else {
                tacklesLost++
                launchShot(tgt, true)
            }
        }
    }

    /** Mi córner llega al área: el compañero pelea el cabezazo contra su marca. Lo bien que cayó el centro pesa mucho. */
    private fun cornerArrives(f: Flight) {
        val tgt = f.to ?: mates.first()
        val marker = rivals.filter { it.spec.role == Role.MARKER }.minByOrNull { hypot(it.x - tgt.x, it.y - tgt.y) }
        val off = hypot(ball.x - tgt.x, ball.y - tgt.y)
        var chance = .5f + (tgt.spec.skill - (marker?.spec?.skill ?: 50f)) * .01f + (s[Attr.PASSING] - 50f) * .005f
        chance -= (off - .8f).coerceAtLeast(0f) * .16f
        if (rng.nextFloat() < chance.coerceIn(.1f, .88f)) {
            tgt.pose = Pose.HEADER
            tgt.poseT = 0f
            launchShot(tgt, true)
        } else {
            marker?.let { nemesis = it.spec.short }
            clearBall(marker ?: keeper)
            finish(
                SceneOutcome.INTERCEPTED, Attr.PASSING,
                Narrator.explainCornerCleared(rng, s[Attr.PASSING].toInt(), marker?.spec?.short ?: keeper.spec.short), -.05f,
            )
        }
    }

    /** La pelota cae a la puerta del área: si llegaste, le pegas de volea (con gesto); si no, se pierde. */
    private fun volleyArrives(f: Flight) {
        if (hypot(me.x - ball.x, me.y - ball.y) > 2.6f) {
            looseFrom(f, .5f)
            finish(SceneOutcome.LOST_DUEL, Attr.PACE, Narrator.explainVolleyLate(rng, s[Attr.PACE].toInt()), -.05f)
            return
        }
        askFor(Touches.shot(s, touchDifficulty() + .08f, askSeed(), "¡DE VOLEA!", "Volea")) { t ->
            jumpQuality = t?.quality
            me.z = .01f; me.zv = 1.4f; me.pose = Pose.KICK; me.poseT = 0f; me.kickContact = .15f
            launchShot(me, true, Skill.VOLEA)
        }
    }

    /** Gané el salto: ¿cabezazo normal o algo especial? */
    private fun aerialFinish() {
        val opts = ArrayList<Skill>()
        if (Skill.CHILENA in s.skills && me.y < 18f) opts += Skill.CHILENA
        if (Skill.VOLEA in s.skills) opts += Skill.VOLEA
        if (Skill.PALOMITA in s.skills) opts += Skill.PALOMITA
        // Un salto clavado (nota alta) deja lucir la jugada especial; si no, sale con el sorteo de siempre.
        val showOff = (jumpQuality ?: 0f) >= .85f
        val sk = if (opts.isNotEmpty() && (rng.nextFloat() < .55f || showOff)) opts[rng.nextInt(opts.size)] else null
        when (sk) {
            Skill.CHILENA -> { me.z = .01f; me.zv = 4.6f; me.pose = Pose.BICYCLE; me.poseT = 0f }
            Skill.VOLEA -> { me.z = .01f; me.zv = 2.4f; me.pose = Pose.KICK; me.poseT = 0f; me.kickContact = .2f }
            Skill.PALOMITA -> {
                me.z = .01f; me.zv = 3.0f; me.pose = Pose.DIVE; me.poseT = 0f
                me.diveDir = if (ball.x >= me.x) 1f else -1f
                me.reachZ = 1.2f
            }
            else -> Unit
        }
        launchShot(me, true, sk)
    }

    private fun clearBall(by: Actor) {
        holder = null
        val awayX = if (ball.x >= 0f) 22f else -22f
        flight = Flight(
            FlightKind.CLEARANCE, ball.x, ball.y, ball.z,
            ball.x + awayX * .4f, ball.y + 8f,
            ball.x + awayX, ball.y + 20f, .11f, 7f, 1.3f, by, null,
        ).also { it.decel = .08f }
    }

    // ---------------------------------------------------------------- decisiones de mi jugador

    private fun xgFrom(x: Float, y: Float, skill: Float): Float {
        if (y <= .3f) return .02f
        val denom = x * x + y * y - GOAL_HALF * GOAL_HALF
        var ang = atan(7.32f * y / if (abs(denom) < .01f) .01f else denom)
        if (ang < 0) ang += PI.toFloat()
        return (ang / 1.57f).coerceIn(0f, 1f) * (.45f + skill / 100f)
    }

    private fun laneFactor(ax: Float, ay: Float, bx: Float, by: Float): Float {
        var f = 1f
        val dx = bx - ax
        val dy = by - ay
        val l2 = max(dx * dx + dy * dy, .01f)
        for (r in rivals) {
            if (r.stun > 0f) continue
            val t = (((r.x - ax) * dx + (r.y - ay) * dy) / l2).coerceIn(0f, 1f)
            val d = hypot(r.x - (ax + dx * t), r.y - (ay + dy * t))
            if (d < 1.1f) f *= .4f else if (d < 2.2f) f *= .78f
        }
        return f
    }

    private fun brain(dt: Float) {
        val h = holder ?: return
        checkTackles(h)
        if (phase != Phase.PLAY) return
        if (spec.type == SceneType.RECOVERY) {
            recoveryLogic(h)
            return
        }
        if (kickBusy) return
        if (h !== me) return
        thinkT -= dt
        carrySince += dt
        if (thinkT > 0f) return
        thinkT = .3f
        decide()
    }

    private fun decide() {
        val shooting = s[Attr.SHOOTING]
        val noiseScale = .025f + .22f * (1f - s[Attr.COMPOSURE] / 100f) * (.7f + tension * .6f)
        fun noise() = gauss() * noiseScale

        val here = xgFrom(me.x, me.y, shooting) * laneFactor(me.x, me.y, 0f, 0f)
        var best = here + noise()
        var action = 0 // 0 tirar, 1 pasar, 2 conducir
        var target: Actor? = null

        for (m in mates) {
            val value = xgFrom(m.x, m.y, m.spec.skill) * laneFactor(me.x, me.y, m.x, m.y) *
                (.5f + s[Attr.PASSING] * .007f) * .92f + noise() +
                if (spec.type == SceneType.THROUGH_BALL || spec.type == SceneType.CUTBACK) .05f else 0f
            if (value > best) {
                best = value
                action = 1
                target = m
            }
        }

        val nearest = rivals.filter { it.stun <= 0f }.minOfOrNull { hypot(it.x - me.x, it.y - me.y) } ?: 99f
        val aheadY = max(5f, me.y - 5f)
        val aheadX = me.x * .8f
        val risk = if (nearest < 3f) .4f + s[Attr.DRIBBLING] * .006f else 1f
        val carry = xgFrom(aheadX, aheadY, shooting) * risk * laneFactor(me.x, me.y, aheadX, aheadY) * .95f + noise()
        val canCarry = me.y > 8f && playT < 6f && spec.type != SceneType.TAP_IN
        if (canCarry && carry > best) {
            best = carry
            action = 2
        }
        if (carryAim != null && playT < 3.2f && nearest > 1.6f) action = 2
        if (me.y <= 7f && action == 2) action = 0
        if (playT > 7f && action == 2) action = 0

        when (action) {
            0 -> launchShot(me, false)
            1 -> launchPass(me, target!!, forced = false)
            else -> Unit
        }
    }

    private fun pressureFactor(): Float {
        var f = 1f
        val comp = s[Attr.COMPOSURE] / 100f
        f += tension * .55f * (1f - comp)
        val nearest = rivals.filter { it.stun <= 0f }.minOfOrNull { hypot(it.x - me.x, it.y - me.y) } ?: 99f
        if (nearest < 2.2f) f += .22f * (1f - comp * .6f)
        if (Trait.SANGRE_FRIA in s.traits && spec.minute >= 75 && tension > .55f) f *= .8f
        return f * (1f + spec.stylePressure * .1f)
    }

    /** ¿Intenta una habilidad al verse con el marcador encima? Da un plus de chances. */
    private fun pickDribbleSkill(): Pair<Skill, Float>? {
        val opts = listOfNotNull(
            if (Skill.ELASTICO in s.skills) Skill.ELASTICO to .16f else null,
            if (Skill.CANO in s.skills) Skill.CANO to .11f else null,
            if (Skill.PISADA in s.skills) Skill.PISADA to .08f else null,
        )
        if (opts.isEmpty() || rng.nextFloat() > .75f) return null
        return opts[rng.nextInt(opts.size)]
    }

    private fun skillDribble(sk: Skill, r: Actor) {
        me.pose = Pose.FEINT
        me.poseT = 0f
        useSkill(sk, when (sk) { Skill.ELASTICO -> .12f; Skill.CANO -> .1f; else -> .06f })
        tag(me, sk.label.uppercase(), TAG_GOOD, 1.8f)
        say(
            when (sk) {
                Skill.PISADA -> "${spec.myName} pisa la pelota y deja pagando a ${r.spec.short}."
                Skill.CANO -> "¡Caño de ${spec.myName} a ${r.spec.short}!"
                else -> "¡Elástico! ${r.spec.short} se quedó sin saber qué hacer."
            },
        )
    }

    private fun checkTackles(h: Actor) {
        if (defensive || (h !== me && h.side != Side.MATE)) return
        if (kickBusy) return // en pleno armado de la patada nadie puede quitarle la pelota
        if (h !== me && clock - holderSince < .9f) return
        for (r in rivals) {
            if (r.stun > 0f || r.cooldown > 0f || r.spec.role == Role.WALL) continue
            if (hypot(r.x - h.x, r.y - h.y) > 1.4f) continue
            r.cooldown = .8f
            // Con la pelota y un rival encima, la gambeta la hace la persona con el dedo (hasta dos veces por jugada).
            if (h === me && interactive && ask == null && dribbleAsks < 2) {
                dribbleAsks++
                val moves = listOf(Skill.ELASTICO, Skill.CANO, Skill.PISADA).filter { it in s.skills }
                val asked = if (moves.isEmpty()) null else moves[rng.nextInt(moves.size)]
                askFor(Touches.dribble(s, asked, rng.nextBoolean())) { t -> resolveDribble(r, h, t, asked) }
                return
            }
            if (resolveDribble(r, h, null, null)) return
        }
    }

    /**
     * El duelo de la gambeta. [touch] es el trazo de la persona y [asked] la habilidad que se le pidió (null = una pasada
     * simple); sin gesto, la habilidad sale sola a veces, según el sorteo de siempre. Devuelve true si terminó la jugada.
     */
    private fun resolveDribble(r: Actor, h: Actor, touch: Interaction?, asked: Skill?): Boolean {
        val dribble = if (h === me) s[Attr.DRIBBLING] else h.spec.skill
        var chance = .3f + (r.spec.skill - dribble) * .011f
        if (h === me && Trait.GAMBETA in s.traits) chance -= .1f
        var move = if (h === me && touch == null) pickDribbleSkill() else null
        if (touch != null) {
            val q = touch.quality
            if (asked != null) {
                val bonus = when (asked) { Skill.ELASTICO -> .16f; Skill.CANO -> .11f; else -> .08f }
                when {
                    // Le salió: la habilidad se ve y casi seguro pasa.
                    q >= TouchTuning.TRACE_OK -> {
                        chance -= bonus + .1f + .16f * q
                        move = asked to bonus
                    }
                    // A medias: no llega a ser la jugada y queda la pelota larga.
                    q >= TouchTuning.TRACE_FAIL -> chance += .06f
                    // Mal hecha: el marcador la lee y se la lleva casi siempre, aunque seas buen gambeteador.
                    else -> chance += .32f
                }
            } else {
                chance -= TouchTuning.swing(q, .4f)
            }
        } else if (move != null) {
            chance -= move.second
        }
        chance = chance.coerceIn(.07f, .78f)
        if (rng.nextFloat() < chance) {
            r.pose = Pose.SLIDE
            r.poseT = 0f
            if (h === me) {
                dribblesLost++
                nemesis = r.spec.short
                h.pose = Pose.FALLEN
                h.poseT = 0f
                h.stun = 1.2f
                val foulChance = .2f
                if (rng.nextFloat() < foulChance) {
                    val inBox = abs(h.x) < 20f && h.y < 16.5f
                    finish(
                        SceneOutcome.FOUL_WON, Attr.DRIBBLING,
                        if (inBox) "${r.spec.short} llega tarde y te derriba en el área." else "${r.spec.short} no te alcanza de otra forma: falta.",
                        .22f,
                        followUp = if (inBox) SceneType.PENALTY else if (h.y < 32f) SceneType.FREE_KICK else null,
                    )
                } else {
                    holder = r
                    finish(
                        SceneOutcome.TACKLED, Attr.DRIBBLING,
                        Narrator.explainTackled(rng, s[Attr.DRIBBLING].toInt(), r.spec.short), -.16f,
                    )
                }
            } else {
                holder = r
                finish(SceneOutcome.MATE_MISSED, Attr.PASSING, "${r.spec.short} le quitó la pelota a ${h.spec.short} justo después de tu pase.", .03f)
            }
            return true
        }
        r.stun = .95f
        r.pose = Pose.FALLEN
        r.poseT = 0f
        if (h === me) {
            dribblesWon++
            val m = move
            if (m != null) skillDribble(m.first, r) else say(Narrator.beatsMan(rng, spec.myName, r.spec.short))
        }
        return false
    }

    // ---------------------------------------------------------------- remates

    private fun launchShot(shooter: Actor, header: Boolean, style: Skill? = null) {
        // Mi remate con el pie lo pega la persona: tocar cuando el cursor está en lo verde. (El cabezazo ya se jugó con el salto.)
        if (shooter === me && !header && interactive) {
            askFor(Touches.shot(s, touchDifficulty(), askSeed(), "¡PÉGALE!")) { t -> fireShot(shooter, header, style, t) }
            return
        }
        fireShot(shooter, header, style, null)
    }

    /** Semilla de cada gesto: la misma jugada pide siempre lo mismo (dónde está la zona verde, por ejemplo). */
    private fun askSeed(): Long = spec.seed * 31L + touchNotes.size * 7L + dribbleAsks * 3L + tackleAsks

    /** [touch] es el gesto de la persona (null si el remate sale solo). */
    private fun fireShot(shooter: Actor, header: Boolean, style: Skill?, touch: Interaction?) {
        val isMe = shooter === me
        val skill = if (isMe) s[Attr.SHOOTING] else shooter.spec.skill
        val power = if (isMe) s[Attr.PHYSICAL] else shooter.spec.skill
        val dist = hypot(ball.x, ball.y)
        val distF = (dist / 16f).pow(.9f).coerceAtLeast(.68f)

        // A qué palo: lejos del arquero, con una mano natural según el pie.
        val awayFromKeeper = if (keeper.x > .15f) -1f else if (keeper.x < -.15f) 1f else 0f
        val footSide = if (s.leftFooted) 1f else -1f
        val raw = awayFromKeeper * 1.1f + (if (isMe) footSide * .45f else 0f) + gauss() * .8f
        val aimSide = if (raw >= 0f) 1f else -1f
        val margin = lerp(1.35f, .32f, skill / 100f)
        val aimX = if (style == null && Skill.VASELINA in s.skills && isMe && !header) aimSide * (GOAL_HALF - margin) else aimSide * (GOAL_HALF - margin)
        val high = rng.nextFloat() < .25f + skill * .003f
        val aimZ = if (header) (.4f + rng.nextFloat() * 1.3f) else if (high) 1.45f + rng.nextFloat() * .6f else .25f + rng.nextFloat() * .35f

        // Vaselina: si el arquero sale a achicar, la pica por arriba.
        val chip = isMe && !header && style == null && Skill.VASELINA in s.skills &&
            spec.type != SceneType.PENALTY && spec.type != SceneType.FREE_KICK &&
            dist < 24f && keeper.y > 1.2f && hypot(keeper.x - ball.x, keeper.y - ball.y) < 9f && rng.nextFloat() < .4f
        val aerialKick = style == Skill.CHILENA || style == Skill.VOLEA
        shotSkill = if (chip) Skill.VASELINA else style
        var sigma = (.2f + 2.5f * (1f - skill / 100f).pow(1.35f)) * distF
        when (style) {
            Skill.CHILENA -> sigma *= 1.35f
            Skill.VOLEA -> sigma *= 1.15f
            else -> Unit
        }
        if (chip) sigma *= 1.05f
        if (isMe) {
            sigma *= pressureFactor()
            if (spec.type == SceneType.FREE_KICK && Trait.ROSCA in s.traits) sigma *= .75f
        }
        if (header && !aerialKick) sigma *= 1.3f
        if (rain) sigma *= 1.08f
        if (spec.env.weather == Weather.TORMENTA) sigma *= 1.12f
        // El toque de la persona: a tiempo achica el error; fuera de tiempo lo agranda. El cabezazo usa la nota del salto.
        if (touch != null) sigma *= TouchTuning.sigmaMul(touch.quality)
        else if (isMe && header) jumpQuality?.let { sigma *= TouchTuning.sigmaMul(it) }

        var speed = if (header && !aerialKick) 10f + skill * .08f else 16.5f + skill * .115f + power * .05f
        if (isMe && Trait.CANONAZO in s.traits) speed *= 1.08f
        if (touch != null) speed *= .95f + .11f * touch.quality
        when (style) {
            Skill.CHILENA -> speed *= 1.16f
            Skill.VOLEA -> speed *= 1.12f
            Skill.PALOMITA -> speed *= 1.1f
            else -> Unit
        }
        if (chip) speed = 12.5f + skill * .04f

        val errX = gauss() * sigma
        val errZ = gauss() * sigma * .55f
        val dur = dist / speed
        val wind = spec.env.windX * dur * .45f
        var tx = aimX + errX + wind
        var tz = if (chip) (.75f + errZ * .3f).coerceIn(.2f, 1.6f) else (aimZ + errZ).coerceAtLeast(.05f)
        var near = false
        if (isMe) nearMiss(tx, tz)?.let { (nx, nz) -> tx = nx; tz = nz; near = true }

        val dx = tx - ball.x
        val dy = -ball.y
        val len = max(hypot(dx, dy), .1f)
        val curl = (if (s.leftFooted == isMe) 1f else -1f) * (.5f + rng.nextFloat() * 1.6f) * if (rng.nextBoolean()) 1f else -1f
        val cx = (ball.x + tx) / 2f + (-dy / len) * curl
        val cy = (ball.y + 0f) / 2f + (dx / len) * curl

        val f = Flight(
            FlightKind.SHOT, ball.x, ball.y, ball.z, cx, cy, tx, 0f, tz,
            if (chip) 3.3f else if (header && !aerialKick) .15f else if (tz > 1.2f) .55f else .28f,
            dur, shooter, null,
        ).also {
            it.speed = speed
            it.isHeader = header && !aerialKick
            it.decel = .03f
            it.chip = chip
            it.skill = shotSkill
            it.nearMiss = near
        }
        if (header) {
            // El cabezazo sale de golpe: el salto ya empezó antes, durante el centro.
            flight = f
            holder = null
            beginShot(f, shooter, isMe, aimSide)
        } else {
            release(shooter, f, .25f, tx, 0f, (speed - 16f) / 14f, shot = true) { beginShot(f, shooter, isMe, aimSide) }
        }
    }

    /**
     * El "casi": un remate tuyo que se iba claramente afuera, a veces se acerca al arco y pega en el palo o pasa rozándolo.
     * No cambia cuántos goles hay (afuera sigue siendo afuera); cambia lo que se vive. Usa su propio sorteo para no tocar
     * el del resto de la jugada.
     */
    private fun nearMiss(tx: Float, tz: Float): Pair<Float, Float>? {
        val wide = abs(tx) - (GOAL_HALF + .17f)
        val over = tz - (GOAL_H + .16f)
        if (wide <= 0f && over <= 0f) return null
        if (nearRng.nextFloat() >= NEAR_MISS) return null
        val frame = nearRng.nextFloat() < .6f
        return if (wide >= over) {
            val x = sign(tx) * if (frame) GOAL_HALF + .02f + nearRng.nextFloat() * .08f else GOAL_HALF + .25f + nearRng.nextFloat() * .3f
            x to if (frame) tz.coerceIn(.2f, GOAL_H - .3f) else tz.coerceAtMost(GOAL_H - .1f)
        } else {
            val z = if (frame) GOAL_H + .02f + nearRng.nextFloat() * .08f else GOAL_H + .2f + nearRng.nextFloat() * .25f
            tx.coerceIn(-GOAL_HALF + .4f, GOAL_HALF - .4f) to z
        }
    }

    private fun strikeDeadBall() {
        if (!interactive) {
            fireDeadBall(null, null)
            return
        }
        // Penal: primero se elige el ángulo con un toque en el arco y después se pega a tiempo. Tiro libre: solo pegar a tiempo.
        val isPen = spec.type == SceneType.PENALTY
        val strike = { aim: AimInteraction? ->
            val title = if (isPen) "¡PENAL!" else "¡TIRO LIBRE!"
            askFor(Touches.shot(s, touchDifficulty(), askSeed(), title, if (isPen) "Penal" else "Tiro libre")) { t -> fireDeadBall(aim, t) }
        }
        if (isPen) askFor(Touches.penaltyAim()) { a -> strike(a as? AimInteraction) } else strike(null)
    }

    /** [aim] es el ángulo elegido en el penal y [touch] el remate a tiempo; null si salen solos. */
    private fun fireDeadBall(aim: AimInteraction?, touch: Interaction?) {
        val skill = s[Attr.SHOOTING]
        val comp = s[Attr.COMPOSURE]
        val isPen = spec.type == SceneType.PENALTY
        val dist = hypot(ball.x, ball.y)
        val tm = touch?.let { TouchTuning.sigmaMul(it.quality) } ?: 1f
        val speed = ((if (isPen) 19f else 18f) + skill * .1f + s[Attr.PHYSICAL] * .04f) * (touch?.let { .95f + .11f * it.quality } ?: 1f)

        val footSide = if (s.leftFooted) 1f else -1f
        val aimSide: Float
        val aimZ: Float
        var apex: Float
        var sigma: Float
        var curl = 0f
        if (isPen) {
            if (aim != null) {
                aimSide = if (abs(aim.aimX) < .1f) 0f else sign(aim.aimX)
                aimZ = lerp(.25f, 2.05f, aim.aimY)
            } else {
                aimSide = if (rng.nextFloat() < .62f) footSide else -footSide
                aimZ = if (rng.nextFloat() < .3f + skill * .003f) 1.5f + rng.nextFloat() * .55f else .25f + rng.nextFloat() * .4f
            }
            apex = .25f
            sigma = (.12f + .8f * (1f - skill / 100f).pow(1.4f)) * (1f + tension * .9f * (1f - comp / 100f)) * tm
        } else {
            val wall = rivals.filter { it.spec.role == Role.WALL }
            val wallX = wall.map { it.x }.average().toFloat()
            aimSide = if (wallX >= ball.x * .6f) -1f else 1f
            aimZ = 1.55f + rng.nextFloat() * .55f
            val u = (9.15f / dist).coerceIn(.1f, .9f)
            apex = (2.55f - aimZ * u) / (4f * u * (1f - u))
            apex += gauss() * (.1f + (1f - skill / 100f) * .55f) * (1f + tension * .4f) * tm
            sigma = (.3f + 2.7f * (1f - skill / 100f).pow(1.3f)) * (dist / 22f).pow(.9f) * pressureFactor() * tm
            if (Trait.ROSCA in s.traits) sigma *= .75f
            curl = aimSide * (1.2f + rng.nextFloat() * 1.8f)
        }
        val margin = lerp(1.1f, .35f, skill / 100f)
        // En el penal, el ángulo elegido con el dedo manda; si no, lo decide el jugador.
        val aimX = if (aim != null) aim.aimX * (GOAL_HALF - margin) else aimSide * (GOAL_HALF - margin)
        val dur = dist / speed
        val tx = aimX + gauss() * sigma + spec.env.windX * dur * .55f
        val tz = (aimZ + gauss() * sigma * .55f).coerceAtLeast(.08f)
        val dx = tx - ball.x
        val dy = -ball.y
        val len = max(hypot(dx, dy), .1f)
        val f = Flight(
            FlightKind.SHOT, ball.x, ball.y, .11f,
            (ball.x + tx) / 2f + (-dy / len) * curl, ball.y / 2f + (dx / len) * curl,
            tx, 0f, tz, apex, dur, me, null,
        ).also {
            it.speed = speed
            it.decel = .03f
        }

        if (isPen) {
            // El arquero se juega a un lado antes de ver la pelota: ahí pesan los hábitos.
            val r = rng.nextFloat()
            val pRight = .5f + spec.keeperBias * .28f
            val guess = if (r < .08f) 0f else if (rng.nextFloat() < pRight) 1f else -1f
            keeperGuessing = true
            keeperTargetX = guess * 2.7f
            keeperReact = .02f
        }
        release(me, f, .28f, tx, 0f, (speed - 18f) / 12f, shot = true) { beginShot(f, me, true, aimSide) }
    }

    private fun beginShot(f: Flight, shooter: Actor, isMe: Boolean, aimSide: Float) {
        tag(shooter, f.skill?.label?.uppercase() ?: "TIRO", if (shooter.side == Side.RIVAL) TAG_BAD else TAG_GOOD, f.dur + .3f)
        if (isMe) {
            shots++
            shotSide = aimSide.toInt()
            say(Narrator.shoots(rng, spec.myName))
        } else if (shooter.side == Side.RIVAL) {
            say(Narrator.rivalShoots(rng, shooter.spec.short))
        } else {
            say(Narrator.mateShoots(rng, shooter.spec.short))
        }
        for (w in rivals) {
            if (w.spec.role == Role.WALL) {
                w.zv = 3.3f
                w.z = .01f
                w.pose = Pose.JUMP
                w.poseT = 0f
            }
        }
        // Reacción del arquero.
        if (!keeperGuessing) {
            keeperReact = .26f - keeper.spec.skill * .0012f
            if (spec.keeperBias != 0f && sign(spec.keeperBias) == sign(f.tx)) keeperReact -= .05f
            val kplane = keeper.y
            val u = (1f - kplane / max(f.fy, .1f)).coerceIn(0f, 1f)
            keeperTargetX = bez(f.fx, f.cx, f.tx, u)
        }
        slowUntil = clock + f.dur * .72f
        crowdExcite = max(crowdExcite, .55f)
        val big = f.dur > .25f
        if (big) setCam(if (spec.type == SceneType.PENALTY || camVariant == 0 || f.fy > 24f) CamShot.SHOT_BEHIND else CamShot.BEHIND_GOAL)
    }

    private fun stepShot(f: Flight) {
        // Bloqueos en el camino.
        if (!f.wallChecked && ball.y < f.fy - 1f) {
            for (r in rivals) {
                if (r in f.blockers) continue
                val jumpH = if (r.spec.role == Role.WALL) 2.0f + r.z else 1.75f
                val dist = hypot(r.x - ball.x, r.y - ball.y)
                val hitBox = if (r.spec.role == Role.WALL) .62f else .8f
                if (dist < hitBox && ball.z < jumpH) {
                    f.blockers += r
                    val p = if (r.spec.role == Role.WALL) .95f else .5f + r.spec.skill * .004f
                    if (rng.nextFloat() < p) {
                        looseFrom(f, -.35f)
                        ball.vx += gauss() * 5f
                        ball.vz = 3f
                        nemesis = r.spec.short
                        endShot(f, SceneOutcome.BLOCKED, "${r.spec.short} se tiró al piso y la frenó.")
                        return
                    }
                }
            }
        }
        val k = keeper
        if (!f.keeperChecked && ball.y <= k.y + .15f) {
            f.keeperChecked = true
            val dx = abs(ball.x - k.x)
            val closeUp = ((10f - hypot(f.fx - k.x, f.fy - k.y)) / 10f).coerceIn(0f, 1f)
            var reach = 1.2f + k.spec.skill * .004f + closeUp * 1.25f + if (k.pose == Pose.DIVE) .35f else 0f
            if (ball.z > 1.7f) reach -= .22f
            if (ball.z > (if (f.chip) 1.8f else 2.5f)) reach = 0f
            if (dx < reach && !f.nearMiss) {
                val closeness = 1f - dx / reach
                var save = lerp(.45f, .98f, closeness)
                save += (k.spec.skill - 50f) * .005f
                save -= (f.speed - 23f) * .012f
                if (rain) save -= .07f
                if (rng.nextFloat() < save.coerceIn(.05f, .98f)) {
                    looseFrom(f, -.28f)
                    ball.vx = sign(ball.x + .01f) * (3f + rng.nextFloat() * 5f)
                    ball.vz = 2.4f
                    nemesis = k.spec.short
                    // Un remate sencillo (al medio, sin mucha violencia) lo contiene contra el pecho; el resto lo rebota.
                    if (dx < .8f && f.speed < 24f && ball.z < 1.6f && vrng.nextFloat() < .6f) {
                        ball.vx = 0f; ball.vy = 0f; ball.vz = 0f
                        holder = k
                        k.pose = Pose.CATCH
                        k.poseT = 0f
                        k.tx = k.x
                        k.ty = k.y
                    } else {
                        k.reachX = ball.x
                        k.reachZ = ball.z
                    }
                    endShot(f, SceneOutcome.SAVED, "")
                    return
                }
            }
        }
        if (f.u >= 1f) resolveLine(f)
    }

    private fun resolveLine(f: Flight) {
        val x = abs(ball.x)
        val z = ball.z
        val inside = x < GOAL_HALF - .1f && z < GOAL_H - .08f
        val post = (x in (GOAL_HALF - .1f)..(GOAL_HALF + .17f) && z < GOAL_H + .05f) ||
            (z in (GOAL_H - .08f)..(GOAL_H + .16f) && x < GOAL_HALF)
        when {
            inside -> {
                looseFrom(f, .55f)
                ball.inNet = true
                impact(flash = 1f, ripple = 1f)
                endShot(f, SceneOutcome.GOAL, "")
            }
            post -> {
                looseFrom(f, -.5f)
                ball.vx += gauss() * 4f
                ball.vz = 2f
                endShot(f, SceneOutcome.POST, "")
            }
            else -> {
                val over = z - GOAL_H
                val wide = x - GOAL_HALF
                f.missDetail = when {
                    wide > over && wide > 0f -> "${oneDecimal(wide)} m del palo"
                    over > 0f -> "${oneDecimal(over)} m por encima del travesaño"
                    else -> ""
                }
                looseFrom(f, .7f)
                // Pasó rozando: la tribuna se agarra la cabeza.
                if (f.from === me && (wide in 0f..0.6f || over in 0f..0.45f)) {
                    crowdExcite = max(crowdExcite, .9f)
                    impact(shake = .55f)
                    say(Narrator.nearMiss(rng))
                }
                endShot(f, SceneOutcome.MISSED, "")
            }
        }
    }

    private fun endShot(f: Flight, raw: SceneOutcome, detail: String) {
        val shooter = f.from
        val myValue = s[Attr.SHOOTING].toInt()
        val onGoal = raw == SceneOutcome.GOAL || raw == SceneOutcome.SAVED
        if (shooter === me) {
            if (onGoal) onTarget++
            when (raw) {
                SceneOutcome.GOAL -> {
                    f.skill?.takeIf { it in s.skills }?.let { sk ->
                        useSkill(sk, when (sk) { Skill.CHILENA -> .3f; Skill.VASELINA -> .15f; Skill.PALOMITA -> .15f; else -> .12f })
                    }
                    finish(raw, Attr.SHOOTING, Narrator.explainGoal(rng, myValue, spec.type, keeper.spec.short), .9f)
                }
                SceneOutcome.SAVED -> finish(raw, Attr.SHOOTING, Narrator.explainSaved(rng, myValue, keeper.spec.short, keeper.spec.skill.toInt()), .08f)
                SceneOutcome.MISSED -> finish(raw, Attr.SHOOTING, Narrator.explainMiss(rng, myValue, f.missDetail, s[Attr.COMPOSURE].toInt(), tension), -.15f)
                SceneOutcome.POST -> finish(raw, Attr.SHOOTING, Narrator.explainPost(rng, myValue), .02f)
                SceneOutcome.BLOCKED -> finish(raw, Attr.COMPOSURE, detail.ifEmpty { "La defensa cerró a tiempo." }, -.04f)
                else -> finish(raw, Attr.SHOOTING, detail, 0f)
            }
        } else if (shooter?.side == Side.MATE) {
            when (raw) {
                SceneOutcome.GOAL -> {
                    if (mePassedLast) keyPasses++
                    finish(SceneOutcome.ASSIST, Attr.PASSING, Narrator.explainAssist(rng, s[Attr.PASSING].toInt(), shooter.spec.short), .65f, mateScorer = shooter.spec.short)
                }
                else -> {
                    if (mePassedLast) keyPasses++
                    finish(SceneOutcome.MATE_MISSED, Attr.PASSING, Narrator.explainMateMiss(rng, s[Attr.PASSING].toInt(), shooter.spec.short), .2f)
                }
            }
        } else {
            // Remate del rival en una jugada defensiva.
            when (raw) {
                SceneOutcome.GOAL -> finish(SceneOutcome.CONCEDED, lastDefAttr, Narrator.explainConceded(rng, s[lastDefAttr].toInt(), lastDefAttr, shooter?.spec?.short ?: "el rival"), -.42f)
                SceneOutcome.SAVED -> finish(SceneOutcome.KEEPER_RESCUE, lastDefAttr, "Tu arquero salvó lo que tú no llegaste a cortar.", -.1f)
                else -> finish(SceneOutcome.RIVAL_MISSED, lastDefAttr, "Te pasó, pero ${shooter?.spec?.short ?: "el rival"} no acertó. Respiras.", -.04f)
            }
        }
    }

    private var lastDefAttr = Attr.DEFENDING

    // ---------------------------------------------------------------- jugada defensiva

    private fun recoveryLogic(c: Actor) {
        if (c.side != Side.RIVAL) return
        val d = hypot(me.x - c.x, me.y - c.y)
        lastDefAttr = if (d > 4f) Attr.PACE else Attr.DEFENDING
        if (me.stun <= 0f && me.cooldown <= 0f && d < 1.55f) {
            me.cooldown = 1.1f
            // Llegar al que se escapa: la persona elige el momento de la barrida (hasta dos veces).
            if (interactive && ask == null && tackleAsks < 2) {
                tackleAsks++
                askFor(Touches.tackle(s, touchDifficulty(), askSeed())) { t -> resolveSlide(c, t) }
                return
            }
            if (resolveSlide(c, null)) return
        }
        // ¿El rival suelta el pase?
        val runner = rivals.firstOrNull { it.spec.role == Role.RUNNER }
        if (kickBusy) return
        if (runner != null && c.spec.role == Role.TARGET && !c.hasRun && d < 5.5f && c.y < 34f) {
            c.hasRun = true
            if (rng.nextFloat() < .4f) {
                launchRivalPass(c, runner)
                return
            }
        }
        if (hypot(c.x, c.y) < 16f + rng.nextFloat() * 2f) launchShot(c, false)
    }

    /** La barrida sobre el que lleva la pelota. [touch] es el toque de la persona. Devuelve true si terminó la jugada. */
    private fun resolveSlide(c: Actor, touch: Interaction?): Boolean {
        val q = touch?.quality
        val mine = s[Attr.DEFENDING] * .8f + s[Attr.PHYSICAL] * .2f
        var chance = .33f + (mine - c.spec.skill) * .013f
        if (Trait.MURO in s.traits) chance += .1f
        val clean = Skill.BARRIDA in s.skills
        if (clean) chance += .12f
        if (q != null) chance += TouchTuning.swing(q, .6f)
        me.pose = Pose.SLIDE
        me.poseT = 0f
        if (rng.nextFloat() < chance.coerceIn(.1f, .9f)) {
            tacklesWon++
            if (clean) { useSkill(Skill.BARRIDA, .1f); tag(me, "BARRIDA", TAG_GOOD, 1.8f) }
            c.pose = Pose.FALLEN
            c.poseT = 0f
            c.stun = 2f
            clearBall(me)
            finish(SceneOutcome.WON_BALL, Attr.DEFENDING, Narrator.explainTackleWon(rng, s[Attr.DEFENDING].toInt(), c.spec.short), .55f)
            return true
        }
        tacklesLost++
        me.stun = .9f
        // Llegar tarde se paga: la barrida mal medida termina más seguido en falta.
        val foul = rng.nextFloat() < .2f + (1f - s[Attr.COMPOSURE] / 100f) * .15f + (if (q != null) (1f - q) * .12f else 0f)
        if (foul) {
            c.pose = Pose.FALLEN
            c.poseT = 0f
            c.stun = 2f
            val card = rng.nextFloat() < .55f
            finish(
                SceneOutcome.FOUL_COMMITTED, Attr.COMPOSURE,
                "Llegaste tarde sobre ${c.spec.short} y el árbitro cobró falta" + if (card) ", con amarilla." else ".",
                -.2f, yellow = card,
            )
            return true
        }
        say(Narrator.beatenDefender(rng, c.spec.short, spec.myName))
        return false
    }

    private fun launchRivalPass(from: Actor, to: Actor) {
        // Si estoy en la línea del pase puedo anticipar: lo decide la marca y el temple.
        val lane = run {
            val dx = to.x - from.x
            val dy = to.y - from.y
            val l2 = max(dx * dx + dy * dy, .01f)
            val t = (((me.x - from.x) * dx + (me.y - from.y) * dy) / l2).coerceIn(0f, 1f)
            hypot(me.x - (from.x + dx * t), me.y - (from.y + dy * t))
        }
        if (lane < 2.4f && rng.nextFloat() < .3f + s[Attr.DEFENDING] * .004f + s[Attr.COMPOSURE] * .002f) {
            tacklesWon++
            me.pose = Pose.SLIDE
            me.poseT = 0f
            clearBall(me)
            finish(SceneOutcome.WON_BALL, Attr.DEFENDING, "Leíste el pase de ${from.spec.short} antes de que saliera. Marca ${s[Attr.DEFENDING].toInt()}.", .6f)
            return
        }
        val tx = to.x + to.vx * .5f
        val ty = to.y + to.vy * .5f
        val dist = hypot(tx - from.x, ty - from.y)
        val fl = Flight(
            FlightKind.PASS, ball.x, ball.y, .11f, (from.x + tx) / 2, (from.y + ty) / 2,
            tx, ty, .11f, .05f, dist / 17f, from, to,
        )
        fl.decel = .1f
        release(from, fl, .21f, tx, ty, .6f)
    }

    // ---------------------------------------------------------------- final de jugada

    private fun finish(
        outcome: SceneOutcome,
        key: Attr?,
        explanation: String,
        rating: Float,
        followUp: SceneType? = null,
        yellow: Boolean = false,
        mateScorer: String? = null,
    ) {
        if (phase == Phase.OUTCOME || phase == Phase.DONE || phase == Phase.REPLAY) return
        tasks.clear()
        kickBusy = false
        phase = Phase.OUTCOME
        slowUntil = 0f
        // Si la jugada termina, no queda ningún gesto pendiente.
        runAsk?.let { it.cutShort(); logTouch(it) }
        runAsk = null
        ask = null
        askThen = null
        val line = Narrator.outcomeLine(rng, outcome, spec.myName, keeper.spec.short, mateScorer, spec.rivalName)
        say(line)
        var finalRating = rating + skillBonus * (if (outcome.good) 1f else .35f)
        // Hacerlo perfecto y que igual salga mal puede pasar (el arquero, la suerte), pero no resta: la nota queda en cero.
        val protectedByPerfect = finalRating < 0f && TouchNote.flawless(touchNotes)
        if (protectedByPerfect) finalRating = 0f
        var finalExplanation = if (usedSkills.isEmpty()) explanation else "$explanation ✦ ${usedSkills.joinToString(" · ") { it.label }}."
        if (protectedByPerfect) finalExplanation += " Lo hiciste perfecto: esta jugada no te resta nota."
        result = SceneResult(
            type = spec.type,
            minute = spec.minute,
            outcome = outcome,
            line = line,
            keyAttr = key,
            keyValue = key?.let { s[it].toInt() } ?: 0,
            explanation = finalExplanation,
            ratingDelta = finalRating,
            shots = shots,
            onTarget = onTarget,
            passes = passes,
            passesBad = passesBad,
            keyPasses = keyPasses,
            dribblesWon = dribblesWon,
            dribblesLost = dribblesLost,
            tacklesWon = tacklesWon,
            tacklesLost = tacklesLost,
            shotSide = shotSide,
            followUp = followUp,
            yellowCard = yellow,
            scorerMate = mateScorer,
            nemesis = if (!outcome.good) nemesis else null,
            skillsUsed = usedSkills.map { it.label },
            touches = touchNotes.toList(),
        )
        when (outcome) {
            SceneOutcome.GOAL, SceneOutcome.ASSIST -> { crowdExcite = 1f; impact(shake = 1f) }
            SceneOutcome.CONCEDED -> { crowdExcite = .7f; impact(shake = .5f) }
            SceneOutcome.POST -> { crowdExcite = max(crowdExcite, .85f); impact(shake = .8f) }
            SceneOutcome.SAVED, SceneOutcome.BLOCKED, SceneOutcome.MISSED -> { crowdExcite = max(crowdExcite, .65f); impact(shake = .3f) }
            SceneOutcome.TACKLED, SceneOutcome.WON_BALL, SceneOutcome.FOUL_WON, SceneOutcome.FOUL_COMMITTED -> impact(shake = .35f)
            else -> Unit
        }
        outcomeT = when (outcome) {
            SceneOutcome.GOAL -> 4.6f      // tiempo para lucir el festejo
            SceneOutcome.ASSIST -> 3.2f
            SceneOutcome.CONCEDED -> 2.6f
            else -> 2.1f
        }
        when (outcome) {
            SceneOutcome.GOAL -> {
                tag(me, "¡GOL!", TAG_GOOD, 3f)
                me.showOff = true
                celebrate(me)
                mates.forEach { runTo(it, me.x + rng.nextFloat() * 2f - 1f, me.y + rng.nextFloat() * 2f - 1f) }
                setCam(CamShot.CELEBRATE)
                celebrateWithExtras(me)
            }
            SceneOutcome.ASSIST -> {
                val scorer = mates.firstOrNull { it.spec.short == mateScorer }
                scorer?.let { celebrate(it); tag(it, "¡GOL!", TAG_GOOD, 3f) }
                tag(me, "ASISTENCIA", TAG_MATE, 3f)
                celebrate(me)
                if (scorer != null) runTo(me, scorer.x, scorer.y + 1f)
                setCam(CamShot.CELEBRATE)
                celebrateWithExtras(scorer ?: me)
            }
            SceneOutcome.MISSED, SceneOutcome.SAVED, SceneOutcome.POST, SceneOutcome.BLOCKED, SceneOutcome.INTERCEPTED, SceneOutcome.BAD_PASS -> {
                me.pose = Pose.HEAD_HANDS
                me.poseT = 0f
                me.tx = me.x
                me.ty = me.y
            }
            SceneOutcome.CONCEDED -> {
                me.pose = Pose.HEAD_HANDS
                me.poseT = 0f
                me.tx = me.x
                me.ty = me.y
                rivals.firstOrNull { it.spec.role == Role.TARGET }?.let { celebrate(it); celebrateWithExtras(it) }
            }
            SceneOutcome.WON_BALL, SceneOutcome.CLEARED -> {
                me.tx = me.x
                me.ty = me.y
            }
            else -> Unit
        }
        rivals.forEach {
            if (outcome != SceneOutcome.CONCEDED && it.spec.role != Role.WALL) {
                it.tx = it.x
                it.ty = it.y
            }
        }
    }

    /** Los figurantes de ese equipo corren a abrazar al goleador; los del otro se agarran la cabeza. */
    private fun celebrateWithExtras(hero: Actor) {
        extraMode = if (hero.side == Side.RIVAL) 2 else 1
        for (e in extras) {
            val celebrates = (extraMode == 1 && e.side == Side.MATE) || (extraMode == 2 && e.side == Side.RIVAL)
            if (celebrates) {
                e.tx = hero.x + vrng.nextFloat() * 4f - 2f
                e.ty = hero.y + vrng.nextFloat() * 4f - 2f
                e.maxSpeed = 6.8f
            }
        }
    }

    private fun celebrate(a: Actor) {
        a.pose = Pose.CELEBRATE
        a.poseT = 0f
        a.tx = a.x * .9f + sign(a.x + .01f) * 2.5f
        a.ty = a.y + 2f
    }

    private fun runTo(a: Actor, x: Float, y: Float) {
        a.tx = x
        a.ty = y
    }

    private fun setCam(shot: CamShot) {
        camShot = shot
        camShotAge = 0f
    }

    private fun say(text: String) {
        caption = text
        captionAge = 0f
    }

    // ---------------------------------------------------------------- repetición

    private fun recordSnap(realDt: Float) {
        snapTimer += realDt
        if (snapTimer < 1f / 30f) return
        snapTimer = 0f
        val st = FloatArray(everyone.size * 8)
        val poses = Array(everyone.size) { Pose.IDLE }
        everyone.forEachIndexed { i, a ->
            val o = i * 8
            st[o] = a.x
            st[o + 1] = a.y
            st[o + 2] = a.z
            st[o + 3] = a.heading
            st[o + 4] = a.stride
            st[o + 5] = a.poseT
            st[o + 6] = a.vx
            st[o + 7] = a.vy
            poses[i] = a.pose
        }
        val b = ball
        snaps.addLast(Snap(st, poses, floatArrayOf(b.x, b.y, b.z, b.qw, b.qx, b.qy, b.qz)))
        if (snaps.size > 150) snaps.removeFirst()
    }

    private fun startReplay() {
        phase = Phase.REPLAY
        replayIdx = 0f
        replayT = 0f
        // Sólo el tramo del remate y un instante del festejo.
        val keep = 78
        while (snaps.size > keep) snaps.removeFirst()
        setCam(CamShot.REPLAY)
    }

    private fun stepReplay(realDt: Float) {
        replayT += realDt
        replayIdx += realDt * 30f * .55f
        val i = replayIdx.toInt()
        if (i >= snaps.size - 1) {
            phase = Phase.DONE
            return
        }
        val f = replayIdx - i
        val a = snaps[i]
        val c = snaps[i + 1]
        everyone.forEachIndexed { n, act ->
            val o = n * 8
            act.x = lerp(a.st[o], c.st[o], f)
            act.y = lerp(a.st[o + 1], c.st[o + 1], f)
            act.z = lerp(a.st[o + 2], c.st[o + 2], f)
            act.heading = a.st[o + 3] + angDiff(c.st[o + 3], a.st[o + 3]) * f
            act.stride = lerp(a.st[o + 4], c.st[o + 4], f)
            act.poseT = lerp(a.st[o + 5], c.st[o + 5], f)
            act.vx = lerp(a.st[o + 6], c.st[o + 6], f)
            act.vy = lerp(a.st[o + 7], c.st[o + 7], f)
            act.pose = a.poses[n]
        }
        val b = ball
        b.x = lerp(a.ball[0], c.ball[0], f)
        b.y = lerp(a.ball[1], c.ball[1], f)
        b.z = lerp(a.ball[2], c.ball[2], f)
        // Interpolación esférica sencilla del giro: alcanza con mezclar y normalizar.
        var qw = lerp(a.ball[3], c.ball[3], f)
        var qx = lerp(a.ball[4], c.ball[4], f)
        var qy = lerp(a.ball[5], c.ball[5], f)
        var qz = lerp(a.ball[6], c.ball[6], f)
        val dot = a.ball[3] * c.ball[3] + a.ball[4] * c.ball[4] + a.ball[5] * c.ball[5] + a.ball[6] * c.ball[6]
        if (dot < 0f) {
            qw = lerp(a.ball[3], -c.ball[3], f); qx = lerp(a.ball[4], -c.ball[4], f)
            qy = lerp(a.ball[5], -c.ball[5], f); qz = lerp(a.ball[6], -c.ball[6], f)
        }
        val l = max(sqrt(qw * qw + qx * qx + qy * qy + qz * qz), 1e-4f)
        b.qw = qw / l; b.qx = qx / l; b.qy = qy / l; b.qz = qz / l
    }

    val isReplay get() = phase == Phase.REPLAY

    // ---------------------------------------------------------------- utilidades

    private fun gauss(): Float {
        // Box-Muller con el RNG de la jugada.
        val u1 = max(rng.nextFloat(), 1e-4f)
        val u2 = rng.nextFloat()
        return sqrt(-2f * ln(u1)) * cos((2f * PI.toFloat() * u2))
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)
    private fun oneDecimal(v: Float) = String.format(java.util.Locale("es"), "%.1f", v)
}
