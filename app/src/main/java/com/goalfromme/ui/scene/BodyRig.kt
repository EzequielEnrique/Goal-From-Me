package com.goalfromme.ui.scene

import com.goalfromme.model.Celebration
import com.goalfromme.scene.Actor
import com.goalfromme.scene.Ball
import com.goalfromme.scene.Pose
import com.goalfromme.scene.angDiff
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Esqueleto de un jugador, resuelto en 3D a partir de lo que dice la simulación (pose, velocidad, rumbo,
 * fase de la zancada). Las piernas se resuelven con cinemática inversa de dos huesos, así el pie que
 * apoya no patina y la rodilla siempre dobla hacia adelante.
 *
 * Coordenadas locales: x = derecha del jugador, y = adelante, z = arriba, con el origen en el piso, bajo la pelvis.
 * Salida en `w`: coordenadas de mundo de cada articulación.
 */
class BodyRig {
    companion object {
        const val PELVIS = 0
        const val CHEST = 1
        const val NECK = 2
        const val HEAD = 3
        const val SH_L = 4
        const val SH_R = 5
        const val EL_L = 6
        const val EL_R = 7
        const val HAND_L = 8
        const val HAND_R = 9
        const val HIP_L = 10
        const val HIP_R = 11
        const val KNEE_L = 12
        const val KNEE_R = 13
        const val ANKLE_L = 14
        const val ANKLE_R = 15
        const val TOE_L = 16
        const val TOE_R = 17
        const val N = 18

        private const val TAU = (2.0 * PI).toFloat()
    }

    private val loc = FloatArray(N * 3)

    /** Articulaciones en el mundo. */
    val w = FloatArray(N * 3)

    /** Base del torso en el mundo: arriba, derecha y adelante. */
    val tUp = FloatArray(3)
    val tRight = FloatArray(3)
    val tFwd = FloatArray(3)

    /** Hacia dónde mira la cara, y hacia dónde es arriba para la cabeza. */
    val headFwd = FloatArray(3)

    /** Escala del cuerpo respecto de 1,77 m. */
    var scale = 1f
        private set

    // Medidas del cuerpo (ya escaladas).
    var thigh = 0f; private set
    var shin = 0f; private set
    var ankleH = 0f; private set
    var torsoLen = 0f; private set
    var neckLen = 0f; private set
    var headR = 0f; private set
    var hipHalf = 0f; private set
    var shHalf = 0f; private set
    var upperArm = 0f; private set
    var foreArm = 0f; private set
    var footLen = 0f; private set

    // Objetivos de la pose, en locales.
    private val foot = FloatArray(8) // por pie: x, y, z, cabeceo
    private val hand = FloatArray(6)
    private var useHandTargets = false
    private val tb = FloatArray(9) // base del torso local: arriba(3), derecha(3), adelante(3)

    private fun smooth(e0: Float, e1: Float, x: Float): Float {
        val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun frac(x: Float) = x - kotlin.math.floor(x)

    private fun set(i: Int, x: Float, y: Float, z: Float) {
        loc[i * 3] = x; loc[i * 3 + 1] = y; loc[i * 3 + 2] = z
    }

    /**
     * Resuelve el esqueleto. `clock` mueve los gestos de reposo; `cel` es el festejo de este jugador.
     */
    fun solve(a: Actor, clock: Float, cel: Celebration, ball: Ball?) {
        val s = a.height / 1.77f
        scale = s
        thigh = .43f * s; shin = .43f * s; ankleH = .09f * s
        torsoLen = .50f * s; neckLen = .075f * s; headR = .105f * s
        hipHalf = .095f * s; shHalf = .20f * s
        upperArm = .29f * s; foreArm = .27f * s; footLen = .18f * s

        val pose = a.pose
        val v = a.speed
        val ch = cos(a.heading)
        val sh = sin(a.heading)
        // Velocidad en el cuerpo: adelante y de costado.
        val vf = a.vx * ch + a.vy * sh
        val vn = (v / 8f).coerceIn(0f, 1f)
        val walk = smooth(.25f, 1.5f, v)
        val run = smooth(2.2f, 5.0f, v)
        val strideLen = 1.1f + .36f * v
        val leg = thigh + shin

        // Valores de partida: de pie, relajado.
        var hipZ = Float.NaN
        var tPitch = 0f
        var tRoll = 0f
        var tTwist = 0f
        var bodyPitch = 0f // inclinación de todo el cuerpo (caídas, estiradas)
        var bodyRoll = 0f
        var lowerTo = Float.NaN // si no es NaN, el cuerpo se apoya y se levanta hasta no atravesar el piso
        var armSwing = 1f
        useHandTargets = false
        val idleT = clock * 1.3f + a.spec.looks * .37f

        // ------------------------------------------------------------------ carrera / reposo
        val duty = lerp(.62f, .38f, run)
        val amp = min(duty * strideLen * .5f, .40f * s) * walk
        val lift = lerp(.05f, .30f, run) * s
        val bias = (.03f + .05f * run) * walk * s
        var yL = 0f; var yR = 0f
        for (k in 0..1) {
            val ph = frac(a.stride + k * .5f)
            val y: Float; val z: Float; val pitch: Float
            if (ph < duty) {
                val u = ph / duty
                y = bias + amp * (1f - 2f * u)
                // El pie apoya plano y al final del apoyo levanta el talón.
                pitch = lerp(.30f, -.85f, u * u)
                z = footLen * sin(max(0f, -pitch)) * .8f
            } else {
                val u = (ph - duty) / (1f - duty)
                y = bias - amp + 2f * amp * (u - sin(TAU * u) / TAU)
                val e = u * u * (3f - 2f * u)
                pitch = lerp(-.85f, .30f, e)
                z = lift * sin(PI.toFloat() * u) + footLen * sin(max(0f, -pitch)) * .8f
            }
            val sideSign = if (k == 0) -1f else 1f
            val o = k * 4
            foot[o] = sideSign * (hipHalf + (.02f - run * .035f) * s)
            foot[o + 1] = y * walk
            foot[o + 2] = ankleH + z
            foot[o + 3] = pitch * walk
            if (k == 0) yL = y else yR = y
        }
        // Reposo: el peso pasa de un pie al otro.
        val standShift = (1f - walk) * .012f * sin(idleT)
        tRoll = standShift * 2f
        tPitch = .03f * walk + .17f * run + (a.lean * .02f).coerceIn(-.12f, .20f)
        tRoll += (-a.turnRate * v * .008f).coerceIn(-.28f, .28f)
        tTwist = sin(TAU * a.stride) * (.05f * walk + .17f * run)
        val swingScale = 1f
        val armAmp = (.12f * walk + .78f * run)
        val elbowBend = lerp(.30f, 1.50f, run)

        // Lado del pie de patada: el sano es el dominante del que patea.
        val kickSide = if (a.kickLeft) 0 else 1
        val plantSide = 1 - kickSide

        when (pose) {
            Pose.KICK -> {
                // Línea de tiempo: armado (0..tb), golpe (tb..tc) con el contacto en tc, y continuación.
                val tc = a.kickContact
                val tb = max(.05f, tc - .09f)
                val power = a.kickPower
                val t = a.poseT
                val ko = kickSide * 4
                val po = plantSide * 4
                val sgn = if (kickSide == 0) -1f else 1f
                val backY = -(.35f + .35f * power) * s
                val backZ = (.22f + .22f * power) * s
                // El punto de contacto es donde está la pelota (si está cerca); si no, un punto por defecto.
                var contactX = sgn * (hipHalf + .02f * s)
                var contactY = .60f * s
                if (ball != null) {
                    val dxw = ball.x - a.x
                    val dyw = ball.y - a.y
                    val lx = -dxw * sh + dyw * ch
                    val ly = dxw * ch + dyw * sh
                    if (hypot(lx, ly) < 1.25f * s && ball.z < .5f) {
                        contactX = lx.coerceIn(-.38f, .38f)
                        contactY = ly.coerceIn(.28f * s, .85f * s)
                    }
                }
                val u1 = (t / tb).coerceIn(0f, 1f)
                val e1 = u1 * u1 * (3f - 2f * u1)
                val u2 = ((t - tb) / (tc - tb)).coerceIn(0f, 1f)
                val u3 = ((t - tc) / .26f).coerceIn(0f, 1f)
                val u4 = ((t - tc - .24f) / .22f).coerceIn(0f, 1f)
                val baseX = sgn * (hipHalf + .02f * s)
                val fx: Float; val fy: Float; val fz: Float; val fp: Float
                if (t < tb) {
                    fx = baseX; fy = lerp(0f, backY, e1); fz = lerp(0f, backZ, e1) + ankleH; fp = lerp(0f, -.6f, e1)
                } else if (t < tc) {
                    val e2 = u2 * u2
                    fx = lerp(baseX, contactX, e2); fy = lerp(backY, contactY, e2); fz = lerp(backZ, .02f * s, e2) + ankleH; fp = lerp(-.6f, .25f, e2)
                } else {
                    val e3 = u3 * (2f - u3)
                    fx = lerp(contactX, baseX, e3); fy = lerp(contactY, .95f * s, e3); fz = lerp(.02f * s, .55f * s, e3) + ankleH; fp = lerp(.25f, .1f, e3)
                }
                val rec = u4 * u4 * (3f - 2f * u4)
                foot[ko] = lerp(fx, baseX, rec)
                foot[ko + 1] = lerp(fy, 0f, rec)
                foot[ko + 2] = lerp(fz, ankleH, rec)
                foot[ko + 3] = lerp(fp, 0f, rec)
                // Pie de apoyo: al lado de la pelota.
                foot[po] = -sgn * (hipHalf + .05f * s)
                foot[po + 1] = max(.12f * s, contactY - .26f * s) * (1f - rec * .7f)
                foot[po + 2] = ankleH
                foot[po + 3] = 0f
                // El tronco se echa atrás en el armado y se tira adelante en el golpe.
                val swingK = ((t - tc) / .12f).coerceIn(0f, 1f)
                tPitch = (if (t < tc) -.14f * e1 + .20f * (if (t > tb) u2 * u2 else 0f) else lerp(.06f, .22f, swingK)) * (1f - rec)
                val twistK = ((t - tc) / .15f).coerceIn(0f, 1f)
                tTwist = sgn * (if (t < tc) lerp(.35f * e1, -.10f, if (t > tb) u2 else 0f) else lerp(-.10f, -.25f, twistK)) * (1f - rec)
                hipZ = (leg * .985f + ankleH) - .05f * s * (if (t >= tb) 1f - rec else 0f)
                useHandTargets = true
                val a1 = sgn
                hand[0] = -a1 * .55f * s; hand[1] = (.25f + .15f * e1) * s; hand[2] = 1.05f * s
                hand[3] = a1 * .50f * s; hand[4] = (-.20f - .1f * e1) * s; hand[5] = .98f * s
            }
            Pose.CONTROL -> {
                val u = (a.poseT / .38f).coerceIn(0f, 1f)
                val bump = sin(PI.toFloat() * u)
                val ko = kickSide * 4
                val sgn = if (kickSide == 0) -1f else 1f
                foot[ko + 1] = (.50f * s) * bump
                foot[ko + 2] = ankleH + .20f * s * bump
                foot[ko + 3] = .5f * bump
                tPitch = .08f + .12f * bump
                hipZ = (leg * .975f + ankleH)
                useHandTargets = true
                hand[0] = -.55f * s; hand[1] = .15f * s; hand[2] = 1.0f * s
                hand[3] = .55f * s; hand[4] = .05f * s; hand[5] = 1.0f * s
            }
            Pose.FEINT -> {
                val u = (a.poseT / .38f).coerceIn(0f, 1f)
                val ko = kickSide * 4
                val sgn = if (kickSide == 0) -1f else 1f
                // El pie pasa por encima de la pelota, de adentro hacia afuera.
                foot[ko] = sgn * (hipHalf + .02f * s) - sgn * .30f * s * sin(PI.toFloat() * u)
                foot[ko + 1] = .50f * s
                foot[ko + 2] = ankleH + .24f * s * sin(PI.toFloat() * u)
                foot[ko + 3] = .2f
                tRoll = sgn * .22f * sin(TAU * u)
                tPitch = .14f
                hipZ = (leg * .96f + ankleH)
            }
            Pose.JUMP, Pose.HEADER -> {
                // En el aire: rodillas al pecho, brazos para equilibrar.
                val up = 1f
                foot[0] = -(hipHalf + .03f * s); foot[1] = -.08f * s; foot[2] = ankleH + .30f * s; foot[3] = -.4f
                foot[4] = (hipHalf + .03f * s); foot[5] = .06f * s; foot[6] = ankleH + .40f * s; foot[7] = -.2f
                hipZ = (leg * .92f + ankleH)
                if (pose == Pose.HEADER) {
                    val t = a.poseT
                    // Se arquea hacia atrás y el cuello va a buscar la pelota.
                    tPitch = if (t < .28f) lerp(0f, -.38f, t / .28f) else lerp(-.38f, .45f, ((t - .28f) / .14f).coerceIn(0f, 1f))
                    useHandTargets = true
                    hand[0] = -.50f * s; hand[1] = -.05f * s; hand[2] = 1.15f * s
                    hand[3] = .50f * s; hand[4] = -.05f * s; hand[5] = 1.15f * s
                } else {
                    tPitch = -.08f
                    useHandTargets = true
                    hand[0] = -.28f * s; hand[1] = .05f * s; hand[2] = 1.75f * s * up
                    hand[3] = .28f * s; hand[4] = .05f * s; hand[5] = 1.75f * s * up
                }
            }
            Pose.DIVE -> {
                val t = a.poseT
                val k = (t / .30f).coerceIn(0f, 1f)
                val e = k * (2f - k)
                val dirW = a.diveDir
                // `diveDir` está en el eje x del mundo; el costado local es la derecha del jugador.
                val rightX = -sin(a.heading)
                val sgnLocal = if (dirW * rightX >= 0f) 1f else -1f
                bodyRoll = sgnLocal * 1.30f * e
                bodyPitch = .12f * e
                hipZ = (leg * .95f + ankleH)
                foot[0] = -(hipHalf + .06f * s); foot[1] = -.25f * s; foot[2] = ankleH + .10f * s * e; foot[3] = -.3f
                foot[4] = (hipHalf + .06f * s); foot[5] = -.40f * s; foot[6] = ankleH + .22f * s * e; foot[7] = -.5f
                useHandTargets = true
                // Los brazos van estirados "hacia arriba" del cuerpo, que ya está inclinado: así apuntan a la pelota.
                val armUp = lerp(1.0f, 1.92f, e) * s
                hand[0] = -.12f * s; hand[1] = .30f * s; hand[2] = armUp
                hand[3] = .12f * s; hand[4] = .30f * s; hand[5] = armUp
                lowerTo = 0f
                tPitch = .05f
                armSwing = 0f
            }
            Pose.FALLEN -> {
                val t = a.poseT
                val down = (t / .32f).coerceIn(0f, 1f)
                val e = down * (2f - down)
                val rise = (a.stun / .5f).coerceIn(0f, 1f) // se levanta en el último medio segundo
                val k = e * if (a.stun > 0f) rise else 1f
                val kind = a.spec.looks % 3
                when (kind) {
                    0 -> bodyPitch = 1.35f * k // de cara
                    1 -> bodyPitch = -1.35f * k // de espaldas
                    else -> bodyRoll = (if (a.spec.looks % 2 == 0) 1f else -1f) * 1.35f * k
                }
                hipZ = (leg * .9f + ankleH) * (1f - .45f * k)
                foot[0] = -(hipHalf + .05f * s); foot[1] = -.1f * s * k; foot[2] = ankleH + .12f * s * k; foot[3] = 0f
                foot[4] = (hipHalf + .05f * s); foot[5] = .15f * s * k; foot[6] = ankleH + .20f * s * k; foot[7] = 0f
                useHandTargets = true
                val flail = sin(t * 9f) * .08f * s * (1f - k * .5f)
                hand[0] = -.50f * s; hand[1] = .10f * s + flail; hand[2] = 1.2f * s
                hand[3] = .50f * s; hand[4] = .10f * s - flail; hand[5] = 1.15f * s
                lowerTo = 0f
            }
            Pose.SLIDE -> {
                val k = (a.poseT / .12f).coerceIn(0f, 1f)
                hipZ = lerp(leg * .97f + ankleH, .30f * s, k)
                tPitch = lerp(0f, -.95f, k)
                val sgn = if (a.spec.looks % 2 == 0) 1f else -1f
                foot[0] = -sgn * (hipHalf + .02f * s); foot[1] = lerp(0f, .95f * s, k); foot[2] = lerp(ankleH, ankleH + .02f, k); foot[3] = .3f * k
                foot[4] = sgn * (hipHalf + .10f * s); foot[5] = lerp(0f, -.15f * s, k); foot[6] = lerp(ankleH, .20f * s, k); foot[7] = -.5f * k
                // Una pierna estirada hacia la pelota y la otra doblada debajo.
                if (sgn < 0) {
                    foot[0] = (hipHalf + .02f * s); foot[4] = -(hipHalf + .10f * s)
                }
                useHandTargets = true
                hand[0] = -.50f * s; hand[1] = -.15f * s; hand[2] = lerp(1.0f * s, .55f * s, k)
                hand[3] = .50f * s; hand[4] = -.30f * s; hand[5] = lerp(1.0f * s, .50f * s, k)
            }
            Pose.CELEBRATE -> {
                val t = a.poseT
                val bounce = if (walk < .6f) abs(sin(t * 6.2f)) * .13f * s else abs(sin(t * 5f)) * .05f * s
                hipZ = (leg * .985f + ankleH) + bounce
                if (walk < .6f) {
                    foot[0] = -(hipHalf + .06f * s); foot[1] = 0f; foot[2] = ankleH + bounce * .5f; foot[3] = 0f
                    foot[4] = (hipHalf + .06f * s); foot[5] = .05f * s; foot[6] = ankleH + bounce * .6f; foot[7] = 0f
                }
                val wave = sin(t * 7f) * .05f * s
                useHandTargets = true
                when (cel) {
                    Celebration.BRAZOS -> {
                        hand[0] = -.28f * s; hand[1] = .05f * s; hand[2] = 1.95f * s + wave
                        hand[3] = .28f * s; hand[4] = .05f * s; hand[5] = 1.95f * s - wave
                        tPitch = -.08f
                    }
                    Celebration.AVION -> {
                        hand[0] = -.85f * s; hand[1] = -.12f * s; hand[2] = 1.42f * s + wave
                        hand[3] = .85f * s; hand[4] = -.12f * s; hand[5] = 1.42f * s - wave
                        tRoll = sin(t * 3f) * .35f
                        tPitch = .16f
                    }
                    Celebration.CIELO -> {
                        hand[0] = -.18f * s; hand[1] = .12f * s; hand[2] = .80f * s
                        hand[3] = .16f * s; hand[4] = .05f * s; hand[5] = 2.0f * s + wave
                        tPitch = -.12f
                    }
                    Celebration.PUNO -> {
                        hand[0] = -.24f * s; hand[1] = .20f * s; hand[2] = 1.15f * s
                        hand[3] = .26f * s; hand[4] = .22f * s; hand[5] = 1.72f * s + wave
                        tPitch = .12f
                        hipZ -= .06f * s
                    }
                }
            }
            Pose.HEAD_HANDS -> {
                tPitch = .22f
                hipZ = (leg * .985f + ankleH)
                useHandTargets = true
                hand[0] = -.13f * s; hand[1] = .10f * s; hand[2] = 1.52f * s
                hand[3] = .13f * s; hand[4] = .10f * s; hand[5] = 1.52f * s
                foot[0] = -(hipHalf + .05f * s); foot[1] = 0f; foot[2] = ankleH; foot[3] = 0f
                foot[4] = (hipHalf + .05f * s); foot[5] = .05f * s; foot[6] = ankleH; foot[7] = 0f
            }
            Pose.CROUCH -> {
                tPitch = .38f
                hipZ = (leg * .80f + ankleH)
                foot[0] = -(hipHalf + .14f * s); foot[1] = .05f * s; foot[2] = ankleH; foot[3] = 0f
                foot[4] = (hipHalf + .14f * s); foot[5] = .05f * s; foot[6] = ankleH; foot[7] = 0f
                useHandTargets = true
                hand[0] = -.45f * s; hand[1] = .30f * s; hand[2] = .95f * s
                hand[3] = .45f * s; hand[4] = .30f * s; hand[5] = .95f * s
            }
            Pose.CATCH -> {
                tPitch = .22f
                hipZ = (leg * .96f + ankleH)
                useHandTargets = true
                hand[0] = -.14f * s; hand[1] = .30f * s; hand[2] = 1.18f * s
                hand[3] = .14f * s; hand[4] = .30f * s; hand[5] = 1.18f * s
            }
            else -> Unit
        }

        // El arquero siempre está un poco agachado y con las manos abiertas.
        if (a.isKeeper && (pose == Pose.IDLE || pose == Pose.RUN)) {
            tPitch += .14f
            hipZ = (leg * (.93f - .04f * run) + ankleH)
            useHandTargets = true
            val sway = sin(idleT) * .03f * s
            hand[0] = -.46f * s + sway; hand[1] = .28f * s; hand[2] = 1.0f * s
            hand[3] = .46f * s + sway; hand[4] = .28f * s; hand[5] = 1.0f * s
            if (walk > .1f) {
                // Corre de costado: pasos cruzados.
                val ph = a.stride * TAU
                val side = a.vx * -sin(a.heading) + a.vy * cos(a.heading)
                val dirS = if (side >= 0f) 1f else -1f
                val sc = smooth(.3f, 1.5f, abs(side))
                foot[0] = -(hipHalf + .10f * s) + dirS * sin(ph) * .22f * s * sc
                foot[1] = 0f
                foot[2] = ankleH + max(0f, sin(ph + 1.6f)) * .06f * s * sc
                foot[3] = 0f
                foot[4] = (hipHalf + .10f * s) + dirS * sin(ph + PI.toFloat()) * .22f * s * sc
                foot[5] = 0f
                foot[6] = ankleH + max(0f, sin(ph + 1.6f + PI.toFloat())) * .06f * s * sc
                foot[7] = 0f
            }
        }

        // ------------------------------------------------------------------ altura de la pelvis
        if (hipZ.isNaN()) {
            // La más baja que deja alcanzar ambos pies: así se ve el rebote natural de la carrera.
            val reachFrac = lerp(.995f, .975f, run)
            var best = 9f
            for (k in 0..1) {
                val o = k * 4
                val hx = (if (k == 0) -hipHalf else hipHalf)
                val dxz = hypot(foot[o + 1], foot[o] - hx)
                val r = leg * reachFrac
                val zz = foot[o + 2] + sqrt(max(.0004f, r * r - dxz * dxz))
                best = min(best, zz)
            }
            hipZ = best
            // En vuelo, durante la carrera, el cuerpo sube un poco.
            hipZ += run * .03f * s * (.5f + .5f * cos(2f * TAU * a.stride))
        }

        // ------------------------------------------------------------------ torso
        // Base del torso: primero se inclina hacia adelante (pitch), luego hacia un costado (roll)
        // y por último se tuercen los hombros alrededor del eje del torso.
        val cp = cos(tPitch)
        val sp = sin(tPitch)
        val cr = cos(tRoll)
        val sr = sin(tRoll)
        val ctw = cos(tTwist)
        val stw = sin(tTwist)
        val tx = sr
        val ty = sp * cr
        val tz = cp * cr
        val r2x = cr; val r2y = -sp * sr; val r2z = -cp * sr
        val f2x0 = 0f; val f2y0 = cp; val f2z0 = -sp
        val rxT = r2x * ctw + f2x0 * stw
        val ryT = r2y * ctw + f2y0 * stw
        val rzT = r2z * ctw + f2z0 * stw
        val f2x = f2x0 * ctw - r2x * stw
        val f2y = f2y0 * ctw - r2y * stw
        val f2z = f2z0 * ctw - r2z * stw
        tb[0] = tx; tb[1] = ty; tb[2] = tz
        tb[3] = rxT; tb[4] = ryT; tb[5] = rzT
        tb[6] = f2x; tb[7] = f2y; tb[8] = f2z

        val px = 0f
        val py = 0f
        set(PELVIS, px, py, hipZ)
        val chestX = px + tx * torsoLen
        val chestY = py + ty * torsoLen
        val chestZ = hipZ + tz * torsoLen
        set(CHEST, chestX, chestY, chestZ)
        set(NECK, chestX + tx * neckLen, chestY + ty * neckLen, chestZ + tz * neckLen)
        val hd = neckLen + headR * 1.05f
        set(HEAD, chestX + tx * hd + f2x * headR * .12f, chestY + ty * hd + f2y * headR * .12f, chestZ + tz * hd + f2z * headR * .12f)
        val shY = shHalf
        set(SH_L, chestX - rxT * shY - tx * .04f * s, chestY - ryT * shY - ty * .04f * s, chestZ - rzT * shY - tz * .04f * s)
        set(SH_R, chestX + rxT * shY - tx * .04f * s, chestY + ryT * shY - ty * .04f * s, chestZ + rzT * shY - tz * .04f * s)

        // ------------------------------------------------------------------ piernas
        set(HIP_L, -hipHalf, 0f, hipZ)
        set(HIP_R, hipHalf, 0f, hipZ)
        for (k in 0..1) {
            val o = k * 4
            val hipI = if (k == 0) HIP_L else HIP_R
            val kneeI = if (k == 0) KNEE_L else KNEE_R
            val ankI = if (k == 0) ANKLE_L else ANKLE_R
            val toeI = if (k == 0) TOE_L else TOE_R
            val sideS = if (k == 0) -1f else 1f
            ik2(
                loc[hipI * 3], loc[hipI * 3 + 1], loc[hipI * 3 + 2],
                foot[o], foot[o + 1], foot[o + 2],
                thigh, shin, sideS * .18f, 1f, 0f, kneeI, ankI,
            )
            // Pie: del tobillo a la punta, con su cabeceo.
            val fp = foot[o + 3]
            val fy0 = footLen
            val fz0 = -ankleH
            val cpf = cos(fp)
            val spf = sin(fp)
            val ay = loc[ankI * 3 + 1]
            val az = loc[ankI * 3 + 2]
            set(toeI, loc[ankI * 3] + sideS * .005f, ay + fy0 * cpf - fz0 * spf, az + fy0 * spf + fz0 * cpf)
        }

        // ------------------------------------------------------------------ brazos
        for (k in 0..1) {
            val sideS = if (k == 0) -1f else 1f
            val shI = if (k == 0) SH_L else SH_R
            val elI = if (k == 0) EL_L else EL_R
            val hI = if (k == 0) HAND_L else HAND_R
            if (useHandTargets) {
                val o = k * 3
                // Los objetivos de mano vienen en locales del cuerpo; se alcanza con IK.
                ik2(
                    loc[shI * 3], loc[shI * 3 + 1], loc[shI * 3 + 2],
                    hand[o], hand[o + 1], hand[o + 2],
                    upperArm, foreArm, sideS * .55f, -.55f, -.45f, elI, hI,
                )
            } else {
                // Péndulo de brazos en oposición a la pierna del mismo lado.
                val yy = if (k == 0) yL else yR
                val r = ((yy - bias) / (amp + .001f)).coerceIn(-1f, 1f)
                val thU = -r * armAmp * armSwing * swingScale + (1f - walk) * .02f * sin(idleT + k)
                val thE = elbowBend + max(0f, thU) * .35f
                val ux = tb[6] * sin(thU) - tb[0] * cos(thU)
                val uy = tb[7] * sin(thU) - tb[1] * cos(thU)
                val uz = tb[8] * sin(thU) - tb[2] * cos(thU)
                val out = sideS * .10f
                val ex = loc[shI * 3] + (ux * upperArm) + tb[3] * out * upperArm * .5f
                val ey = loc[shI * 3 + 1] + (uy * upperArm) + tb[4] * out * upperArm * .5f
                val ez = loc[shI * 3 + 2] + (uz * upperArm) + tb[5] * out * upperArm * .5f
                set(elI, ex, ey, ez)
                val thF = thU + thE
                val fxx = tb[6] * sin(thF) - tb[0] * cos(thF)
                val fyy = tb[7] * sin(thF) - tb[1] * cos(thF)
                val fzz = tb[8] * sin(thF) - tb[2] * cos(thF)
                set(hI, ex + fxx * foreArm - tb[3] * out * foreArm * .4f, ey + fyy * foreArm - tb[4] * out * foreArm * .4f, ez + fzz * foreArm - tb[5] * out * foreArm * .4f)
            }
        }

        // ------------------------------------------------------------------ inclinación global (caídas, estiradas)
        if (bodyPitch != 0f || bodyRoll != 0f) {
            val pz = hipZ
            val cR = cos(bodyRoll)
            val sR = sin(bodyRoll)
            val cP = cos(-bodyPitch)
            val sP = sin(-bodyPitch)
            for (i in 0 until N) {
                var x = loc[i * 3]
                var y = loc[i * 3 + 1]
                var z = loc[i * 3 + 2] - pz
                // Roll alrededor del eje de avance.
                val x1 = x * cR + z * sR
                val z1 = -x * sR + z * cR
                x = x1; z = z1
                // Pitch alrededor del eje lateral.
                val y1 = y * cP - z * sP
                val z2 = y * sP + z * cP
                loc[i * 3] = x; loc[i * 3 + 1] = y1; loc[i * 3 + 2] = z2 + pz
            }
            rotateBasis(cR, sR, cP, sP)
        }
        if (!lowerTo.isNaN()) {
            // Apoya el cuerpo en el piso: lo baja hasta que nada lo atraviesa.
            var minZ = 9f
            for (i in 0 until N) minZ = min(minZ, loc[i * 3 + 2] - (if (i == HEAD) headR else 0f))
            val target = lowerTo + .05f * s
            val dz = target - minZ
            if (dz != 0f) for (i in 0 until N) loc[i * 3 + 2] += dz
        }

        // ------------------------------------------------------------------ al mundo
        val rx = -sh
        val ry = ch
        for (i in 0 until N) {
            val lx = loc[i * 3]
            val ly = loc[i * 3 + 1]
            val lz = loc[i * 3 + 2]
            w[i * 3] = a.x + rx * lx + ch * ly
            w[i * 3 + 1] = a.y + ry * lx + sh * ly
            w[i * 3 + 2] = a.z + lz
        }
        toWorld(tUp, tb[0], tb[1], tb[2], rx, ry, ch, sh)
        toWorld(tRight, tb[3], tb[4], tb[5], rx, ry, ch, sh)
        toWorld(tFwd, tb[6], tb[7], tb[8], rx, ry, ch, sh)

        // ------------------------------------------------------------------ cabeza: mira la pelota
        var yaw = 0f
        var pitchHead = 0f
        if (ball != null && pose != Pose.FALLEN && pose != Pose.SLIDE) {
            val hxw = ball.x - a.x
            val hyw = ball.y - a.y
            val d = hypot(hxw, hyw)
            if (d > 1f) {
                val want = angDiff(atan2(hyw, hxw), a.heading)
                yaw = want.coerceIn(-1.2f, 1.2f)
                pitchHead = atan2(ball.z - 1.55f * s, d).coerceIn(-.5f, .35f)
            }
        }
        if (pose == Pose.CELEBRATE && cel == Celebration.CIELO) pitchHead = .6f
        if (pose == Pose.HEAD_HANDS) pitchHead = -.45f
        val hyaw = a.heading + yaw + tTwist * .3f
        val cph = cos(pitchHead)
        headFwd[0] = cos(hyaw) * cph
        headFwd[1] = sin(hyaw) * cph
        headFwd[2] = sin(pitchHead)
        if (bodyPitch != 0f || bodyRoll != 0f) {
            // Cabeza que cae con el cuerpo: sigue el frente del torso.
            headFwd[0] = tFwd[0]; headFwd[1] = tFwd[1]; headFwd[2] = tFwd[2]
        }
    }

    private fun toWorld(out: FloatArray, lx: Float, ly: Float, lz: Float, rx: Float, ry: Float, ch: Float, sh: Float) {
        out[0] = rx * lx + ch * ly
        out[1] = ry * lx + sh * ly
        out[2] = lz
    }

    private fun rotateBasis(cR: Float, sR: Float, cP: Float, sP: Float) {
        for (b in 0..2) {
            val o = b * 3
            var x = tb[o]
            var y = tb[o + 1]
            var z = tb[o + 2]
            val x1 = x * cR + z * sR
            val z1 = -x * sR + z * cR
            x = x1; z = z1
            val y1 = y * cP - z * sP
            val z2 = y * sP + z * cP
            tb[o] = x; tb[o + 1] = y1; tb[o + 2] = z2
        }
    }

    /** IK de dos huesos. Escribe rodilla/codo y la extremidad (limitada al alcance real). */
    private fun ik2(
        hx: Float, hy: Float, hz: Float,
        tx: Float, ty: Float, tz: Float,
        l1: Float, l2: Float,
        px: Float, py: Float, pz: Float,
        midI: Int, endI: Int,
    ) {
        var dx = tx - hx
        var dy = ty - hy
        var dz = tz - hz
        var d = sqrt(dx * dx + dy * dy + dz * dz)
        if (d < 1e-4f) {
            dx = 0f; dy = 0f; dz = -1f; d = 1f
        }
        val ax = dx / d
        val ay = dy / d
        val az = dz / d
        val maxD = (l1 + l2) * .999f
        val minD = abs(l1 - l2) * 1.001f + .02f
        val dd = d.coerceIn(minD, maxD)
        val along = (l1 * l1 - l2 * l2 + dd * dd) / (2f * dd)
        val hh = sqrt(max(0f, l1 * l1 - along * along))
        val pd = px * ax + py * ay + pz * az
        var qx = px - ax * pd
        var qy = py - ay * pd
        var qz = pz - az * pd
        var ql = sqrt(qx * qx + qy * qy + qz * qz)
        if (ql < 1e-4f) {
            // Polo paralelo al eje: cualquier perpendicular sirve.
            qx = -ay; qy = ax; qz = 0f
            ql = sqrt(qx * qx + qy * qy).coerceAtLeast(1e-4f)
        }
        qx /= ql; qy /= ql; qz /= ql
        set(midI, hx + ax * along + qx * hh, hy + ay * along + qy * hh, hz + az * along + qz * hh)
        set(endI, hx + ax * dd, hy + ay * dd, hz + az * dd)
    }
}
