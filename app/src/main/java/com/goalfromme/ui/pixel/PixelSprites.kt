package com.goalfromme.ui.pixel

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.goalfromme.model.Appearance
import com.goalfromme.model.Celebration
import com.goalfromme.model.Palette
import com.goalfromme.scene.Actor
import com.goalfromme.scene.Ball
import com.goalfromme.scene.Pose
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.Side
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Jugadores y pelota en píxeles. Cada jugador se arma con rectángulos sobre una grilla de unos 18 px de alto
 * (de frente, de espaldas o de perfil) y las poses cambian la posición de las piernas, los brazos y la cabeza.
 */
class PixelSprites(private val env: SceneEnv, private val myLook: Appearance) {
    private val fill = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }
    private val line = Paint().apply { isAntiAlias = false; style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
    private val rect = RectF()

    private class Kit(
        val shirt: Int, val shade: Int, val trim: Int, val shorts: Int, val sock: Int, val boots: Int,
        val skin: Int, val skinShade: Int, val hair: Int, val hairStyle: Int, val gloves: Int, val pattern: Int,
        // Accesorios (solo el jugador propio): barba, vincha, muñequeras, mangas largas, brazalete y medias bajas.
        val facial: Int = 0, val headband: Boolean = false, val wrist: Int = 0, val band: Int = 0,
        val sleeves: Boolean = false, val armband: Boolean = false, val lowSocks: Boolean = false,
    )

    /** El óvalo y la flecha que marcan al jugador que controlas en el partido. Los minijuegos lo apagan: ahí ya se sabe cuál eres. */
    var showMarker = true

    private val kits = HashMap<Actor, Kit>()
    private val skins = Palette.skins.map { it.toInt() or (0xFF shl 24) }
    private val hairs = Palette.hairColors.map { it.toInt() or (0xFF shl 24) }

    private fun opaque(c: Long) = c.toInt() or (0xFF shl 24)

    private fun colorDistance(a: Int, b: Int): Int {
        val dr = (a shr 16 and 255) - (b shr 16 and 255)
        val dg = (a shr 8 and 255) - (b shr 8 and 255)
        val db = (a and 255) - (b and 255)
        return kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat()).toInt()
    }

    private val tagPaint = Paint().apply { isAntiAlias = false; textAlign = Paint.Align.CENTER; textSize = 10f }
    var typeface: android.graphics.Typeface? = null
        set(v) { field = v; tagPaint.typeface = v }

    /** Cartelito sobre un jugador: caja oscura con el texto en el color de la jugada. */
    fun drawTag(c: Canvas, p: Proj, a: Actor, text0: String, color: Int, age: Float, left: Float) {
        val fadeIn = (age / .12f).coerceIn(0f, 1f)
        val fadeOut = (left / .25f).coerceIn(0f, 1f)
        if (fadeIn * fadeOut <= 0f) return
        val u = (p.ppm / 10.5f * (a.height / 1.8f)).coerceAtLeast(.7f)
        val cx = p.sx(a.x)
        val top = p.sy(a.y, a.z) - (22f * u).roundToInt() - 7 - (sin(age * 8f) * 1f).roundToInt()
        val text = com.goalfromme.i18n.I18n.tr(text0)
        val w = tagPaint.measureText(text).roundToInt() + 6
        val h = 11
        fill.color = withAlpha(0xFF05100E.toInt(), .85f * fadeOut)
        c.drawRect((cx - w / 2).toFloat(), top.toFloat(), (cx + w / 2).toFloat(), (top + h).toFloat(), fill)
        fill.color = withAlpha(color, fadeOut)
        c.drawRect((cx - w / 2).toFloat(), (top + h - 1).toFloat(), (cx + w / 2).toFloat(), (top + h).toFloat(), fill)
        // Punta hacia el jugador.
        c.drawRect((cx - 1).toFloat(), (top + h).toFloat(), (cx + 1).toFloat(), (top + h + 2).toFloat(), fill)
        tagPaint.color = withAlpha(color, fadeOut)
        c.drawText(text, cx.toFloat(), (top + h - 3).toFloat(), tagPaint)
    }

    private fun kitFor(a: Actor): Kit = kits.getOrPut(a) {
        val looks = a.spec.looks
        val me = a.side == Side.ME
        val skin = if (me) skins[myLook.skin.coerceIn(0, skins.lastIndex)] else skins[(looks * 7 + 3) % skins.size]
        val hair = if (me) hairs[myLook.hairColor.coerceIn(0, hairs.lastIndex)] else hairs[(looks * 13 + 5) % hairs.size]
        val style = if (me) myLook.hairStyle else (looks * 5 + 1) % 9
        val boots = if (me) Palette.boots[myLook.boots.coerceIn(0, Palette.boots.lastIndex)].color.toInt() or (0xFF shl 24)
        else if (looks % 3 == 0) 0xFFEDEDED.toInt() else 0xFF15171A.toInt()
        val keeper = a.side == Side.KEEPER
        val primary: Int
        val secondary: Int
        when {
            keeper -> { primary = 0xFFFF9F1A.toInt(); secondary = 0xFF1E1E1E.toInt() }
            a.side == Side.RIVAL -> {
                // Si las dos camisetas se parecen, el rival usa la alternativa: se tiene que distinguir de un vistazo.
                val mine = opaque(env.myPrimary)
                val rp = opaque(env.rivalPrimary)
                if (colorDistance(mine, rp) < 90) {
                    primary = if (colorDistance(mine, 0xFFFFFFFF.toInt()) > 150) 0xFFFFFFFF.toInt() else 0xFF15171A.toInt()
                    secondary = opaque(env.rivalSecondary)
                } else { primary = rp; secondary = opaque(env.rivalSecondary) }
            }
            else -> { primary = opaque(env.myPrimary); secondary = opaque(env.mySecondary) }
        }
        Kit(
            shirt = primary, shade = mix(primary, 0xFF000000.toInt(), .25f), trim = secondary,
            shorts = if (keeper) secondary else mix(secondary, 0xFF000000.toInt(), .1f),
            sock = if (keeper) secondary else primary, boots = boots,
            skin = skin, skinShade = mix(skin, 0xFF000000.toInt(), .2f), hair = hair, hairStyle = style,
            gloves = if (keeper) 0xFFC6FF3D.toInt() else skin,
            pattern = if (keeper) 1 else ((primary ushr 3) and 0x1F) % 3,
            facial = if (me) myLook.facial else if (looks % 5 == 2) 1 else 0,
            headband = me && myLook.headband,
            wrist = if (me) myLook.wrist else 0,
            band = opaque(Palette.accColors[myLook.accColor.coerceIn(0, Palette.accColors.lastIndex)]),
            sleeves = me && myLook.sleeves,
            armband = me && myLook.armband,
            lowSocks = me && myLook.lowSocks,
        )
    }

    // ---- estado del dibujo del jugador actual
    private lateinit var cv: Canvas
    private var fx = 0
    private var fy = 0
    private var u = 1f
    private var flip = 1
    private var yoff = 0f
    private var xoff = 0f

    private fun sx(lx: Float) = fx + flip * ((lx + xoff) * u).roundToInt()
    private fun sy(ly: Float) = fy - ((ly + yoff) * u).roundToInt()

    private fun r(x0: Float, y0: Float, x1: Float, y1: Float, col: Int) {
        val a = sx(x0)
        val b = sx(x1)
        val l = min(a, b)
        val rr = max(max(a, b), l + 1)
        val top = min(sy(y1), sy(y0))
        val bot = max(max(sy(y1), sy(y0)), top + 1)
        fill.color = col
        rect.set(l.toFloat(), top.toFloat(), rr.toFloat(), bot.toFloat())
        cv.drawRect(rect, fill)
    }

    private fun limb(x0: Float, y0: Float, x1: Float, y1: Float, thick: Float, col: Int) {
        line.color = col
        line.strokeWidth = max(1f, (thick * u).roundToInt().toFloat())
        cv.drawLine(sx(x0).toFloat(), sy(y0).toFloat(), sx(x1).toFloat(), sy(y1).toFloat(), line)
    }

    // ------------------------------------------------------------ pelota

    fun drawBall(c: Canvas, p: Proj, b: Ball) {
        val s = max(3, (p.ppm * .3f).roundToInt())
        val gx = p.sx(b.x)
        val gy = p.sy(b.y)
        val by = p.sy(b.y, b.z)
        if (gx < -8 || gx > p.w + 8 || by < -8 || by > p.h + 8) return
        val air = ((gy - by) / (p.ppm * 2f)).coerceIn(0f, 1f)
        fill.color = withAlpha(0xFF000000.toInt(), .38f - .15f * air)
        rect.set((gx - s / 2 - 1).toFloat(), (gy - 1).toFloat(), (gx + s / 2 + 2).toFloat(), (gy + 1).toFloat())
        c.drawRect(rect, fill)
        val sp = hypot(hypot(b.dx, b.dy), b.dz)
        if (sp > 9f) {
            val k = p.ppm * .022f
            for (i in 1..2) {
                fill.color = withAlpha(0xFFFFFFFF.toInt(), .5f / i)
                val tx = (gx - b.dx * k * i).roundToInt()
                val ty = (by - b.dy * k * i * Proj.TILT + b.dz * k * i).roundToInt()
                c.drawRect((tx - s / 2).toFloat(), (ty - s).toFloat(), (tx - s / 2 + s - 1).toFloat(), (ty - 1).toFloat(), fill)
            }
        }
        val x0 = gx - s / 2
        val y0 = by - s
        fill.color = 0xFF1B1B22.toInt()
        c.drawRect((x0 - 1).toFloat(), (y0).toFloat(), (x0 + s + 1).toFloat(), (y0 + s).toFloat(), fill)
        c.drawRect((x0).toFloat(), (y0 - 1).toFloat(), (x0 + s).toFloat(), (y0 + s + 1).toFloat(), fill)
        fill.color = 0xFFFFFFFF.toInt()
        c.drawRect(x0.toFloat(), y0.toFloat(), (x0 + s).toFloat(), (y0 + s).toFloat(), fill)
        // El parche oscuro gira con la pelota.
        val q = ((b.spin * 1.6f).toInt() % 4 + 4) % 4
        fill.color = 0xFF2A2A33.toInt()
        val px = x0 + if (q == 1 || q == 2) s - 2 else 0
        val py = y0 + if (q >= 2) s - 2 else 0
        c.drawRect(px.toFloat(), py.toFloat(), (px + 2).toFloat(), (py + 2).toFloat(), fill)
    }

    // ------------------------------------------------------------ sombras y orden

    private fun drawShadow(c: Canvas, p: Proj, a: Actor, u: Float) {
        val lying = a.pose == Pose.DIVE || a.pose == Pose.FALLEN || a.pose == Pose.SLIDE
        val gx = p.sx(a.x)
        val gy = p.sy(a.y)
        val hw = ((if (lying) 7.5f else 4.2f) * u * (1f - (a.z * .2f).coerceAtMost(.4f))).roundToInt()
        val hh = max(1, ((if (lying) 2.2f else 1.9f) * u).roundToInt())
        fill.color = withAlpha(0xFF000000.toInt(), .32f)
        rect.set((gx - hw).toFloat(), (gy - hh + 1).toFloat(), (gx + hw).toFloat(), (gy + hh).toFloat())
        c.drawRect(rect, fill)
        rect.set((gx - hw + 1).toFloat(), (gy - hh).toFloat(), (gx + hw - 1).toFloat(), (gy + hh + 1).toFloat())
        c.drawRect(rect, fill)
    }

    private val ents = arrayOfNulls<Any>(80)
    private val keys = FloatArray(80)

    /** Sombras, y después jugadores y pelota de atrás hacia adelante. */
    fun drawEntities(c: Canvas, p: Proj, actors: List<Actor>, ball: Ball?, clock: Float) {
        var n = 0
        for (a in actors) {
            if (n >= ents.size - 1) break
            val s = (p.ppm / 10.5f * (a.height / 1.8f)).coerceAtLeast(.7f)
            drawShadow(c, p, a, s)
            ents[n] = a; keys[n] = a.y; n++
        }
        if (ball != null) { ents[n] = ball; keys[n] = ball.y + .05f; n++ }
        for (i in 1 until n) {
            val k = keys[i]; val e = ents[i]
            var j = i - 1
            while (j >= 0 && keys[j] > k) { keys[j + 1] = keys[j]; ents[j + 1] = ents[j]; j-- }
            keys[j + 1] = k; ents[j + 1] = e
        }
        for (i in 0 until n) {
            val e = ents[i]
            if (e is Actor) drawActor(c, p, e, clock) else if (e is Ball) drawBall(c, p, e)
        }
    }

    // ------------------------------------------------------------ jugadores

    private enum class View { FRONT, BACK, SIDE }

    private fun drawActor(c: Canvas, p: Proj, a: Actor, clock: Float) {
        u = (p.ppm / 10.5f * (a.height / 1.8f)).coerceAtLeast(.7f)
        fx = p.sx(a.x)
        val ground = p.sy(a.y)
        fy = ground - (a.z * p.ppm).roundToInt()
        if (fx < -30 || fx > p.w + 30 || fy < -40 || fy > p.h + 40) return
        cv = c
        yoff = 0f
        xoff = 0f
        val kit = kitFor(a)
        val me = a.side == Side.ME
        val pose = a.pose
        val hd = if ((pose == Pose.KICK || pose == Pose.RABONA || pose == Pose.BACKHEEL || pose == Pose.HEADER || pose == Pose.FEINT) && !a.aimHeading.isNaN()) a.aimHeading else a.heading
        val ch = cos(hd)
        val sh = sin(hd)
        val view = when {
            abs(ch) > .55f -> View.SIDE
            sh > 0f -> View.FRONT
            else -> View.BACK
        }
        flip = if (view == View.SIDE && ch < 0f) -1 else 1
        val moving = a.speed > .8f
        val run = sin(2f * PI.toFloat() * a.stride)
        val seed = (a.spec.looks % 7) * .9f

        if (me && showMarker) marker(c, p, a, ground, clock)

        when (pose) {
            Pose.DIVE -> {
                flip = if (a.diveDir >= 0f) 1 else -1
                lying(kit, 0, if (a.reachZ > 1.4f) 1.6f else 0f)
            }
            Pose.FALLEN -> {
                flip = if (a.spec.looks % 2 == 0) 1 else -1
                lying(kit, 1, 0f)
            }
            Pose.BICYCLE -> {
                flip = if (ch >= 0f) 1 else -1
                lying(kit, 3, 0f)
            }
            Pose.SLIDE -> {
                flip = if (abs(ch) > .25f) (if (ch >= 0f) 1 else -1) else (if (a.spec.looks % 2 == 0) 1 else -1)
                lying(kit, 2, 0f)
                // Tierra levantada por detrás.
                fill.color = withAlpha(0xFFB89868.toInt(), .8f)
                val t = (clock * 12f).toInt() % 3
                for (i in 0..2) {
                    val dx = sx(-8f - i * 2f - t)
                    val dy = fy - ((1f + (i + t) % 3) * u).roundToInt()
                    c.drawRect(dx.toFloat(), dy.toFloat(), (dx + 2).toFloat(), (dy + 1).toFloat(), fill)
                }
            }
            else -> {
                val ck = if (pose == Pose.CELEBRATE) celebKind(a) else null
                if (ck == Celebration.VOLTERETA) {
                    // Vuelta en el aire: el cuerpo gira entero alrededor de la cintura mientras salta.
                    val pr = flipProgress(a.poseT)
                    val dir = if (view == View.SIDE && flip < 0) -1f else 1f
                    c.save()
                    c.rotate(-360f * pr * dir, fx.toFloat(), fy - (9f + flipHeight(pr)) * u)
                    standing(a, kit, view, pose, moving, run, clock, seed, hd)
                    c.restore()
                } else if (ck == Celebration.DESLIZE) {
                    // De rodillas sobre el pasto: lo que está bajo el suelo no se dibuja, y vuela tierra.
                    c.save()
                    c.clipRect(0f, 0f, p.w.toFloat(), (fy + 1).toFloat())
                    standing(a, kit, view, pose, moving, run, clock, seed, hd)
                    c.restore()
                    fill.color = withAlpha(0xFFB89868.toInt(), .8f)
                    val t = (clock * 12f).toInt() % 3
                    val back = if (view == View.SIDE) -flip else 0
                    for (i in 0..2) {
                        val dx = fx + back * ((4f + i * 2f + t) * u).roundToInt() + (i - 1) * u.roundToInt() * (1 - abs(back))
                        val dy = fy - ((.5f + (i + t) % 3) * u).roundToInt()
                        c.drawRect(dx.toFloat(), dy.toFloat(), (dx + 2).toFloat(), (dy + 1).toFloat(), fill)
                    }
                } else standing(a, kit, view, pose, moving, run, clock, seed, hd)
            }
        }
        if (me && showMarker && pose != Pose.CELEBRATE) arrow(c, a, fy, clock)
    }

    private fun marker(c: Canvas, p: Proj, a: Actor, ground: Int, clock: Float) {
        val s = (p.ppm / 10.5f).coerceAtLeast(.7f)
        val pulse = (sin(clock * 6f) * .5f + .5f)
        line.color = withAlpha(0xFF3BE8E0.toInt(), .65f + .35f * pulse)
        line.strokeWidth = 1f
        val hw = 6.2f * s + pulse
        val hh = 2.6f * s + pulse * .6f
        rect.set(p.sx(a.x) - hw, ground - hh, p.sx(a.x) + hw, ground + hh)
        c.drawOval(rect, line)
    }

    private fun arrow(c: Canvas, a: Actor, feetY: Int, clock: Float) {
        val top = feetY - (20.5f * u).roundToInt() - 3 - (sin(clock * 7f) * 1.2f).roundToInt()
        fill.color = 0xFF05100E.toInt()
        c.drawRect((fx - 3).toFloat(), top.toFloat(), (fx + 4).toFloat(), (top + 2).toFloat(), fill)
        c.drawRect((fx - 2).toFloat(), (top + 2).toFloat(), (fx + 3).toFloat(), (top + 4).toFloat(), fill)
        c.drawRect(fx.toFloat(), (top + 4).toFloat(), (fx + 1).toFloat(), (top + 5).toFloat(), fill)
        fill.color = 0xFFFFD23F.toInt()
        c.drawRect((fx - 2).toFloat(), (top + 1).toFloat(), (fx + 3).toFloat(), (top + 2).toFloat(), fill)
        c.drawRect((fx - 1).toFloat(), (top + 2).toFloat(), (fx + 2).toFloat(), (top + 3).toFloat(), fill)
    }

    // ---- de pie, en carrera, pateando, saltando, festejando…

    /** El festejo que se ve: sólo el goleador propio muestra el que eligió; los demás levantan los brazos. */
    private fun celebKind(a: Actor): Celebration = if (a.side == Side.ME && a.showOff) myLook.celebration else Celebration.BRAZOS

    /** Voltereta: un instante de impulso, el giro (0..1) y la caída. */
    private fun flipProgress(t: Float) = ((t - .25f) / .8f).coerceIn(0f, 1f)
    private fun flipping(a: Actor) = flipProgress(a.poseT).let { it > .01f && it < .99f }
    private fun flipHeight(p: Float) = sin(PI.toFloat() * p) * 8f

    private fun standing(a: Actor, k: Kit, view: View, pose: Pose, moving: Boolean, run: Float, clock: Float, seed: Float, hd: Float) {
        val ck = if (pose == Pose.CELEBRATE) celebKind(a) else null
        val running = moving && (pose == Pose.RUN || pose == Pose.IDLE || pose == Pose.CONTROL || pose == Pose.FEINT)
        // Cuerpo: sube y baja con cada paso; agachado baja todo.
        yoff = when (pose) {
            Pose.CROUCH -> -3.4f
            Pose.CELEBRATE -> when (ck) {
                Celebration.DESLIZE -> -3.8f
                Celebration.VOLTERETA -> flipHeight(flipProgress(a.poseT))
                Celebration.BAILE -> abs(sin(clock * 8f + seed)) * 1.3f
                Celebration.REY, Celebration.SILENCIO, Celebration.OIDO, Celebration.BEBE, Celebration.ESCUDO -> abs(sin(clock * 3f + seed)) * .5f
                else -> abs(sin(clock * 9f + seed)) * 2.2f
            }
            else -> if (running) abs(run) * .8f else sin(clock * 2.2f + seed) * .25f
        }
        if (ck == Celebration.BAILE) xoff = sin(clock * 5f + seed) * 1.1f
        val tuck = pose == Pose.JUMP || pose == Pose.HEADER || (ck == Celebration.VOLTERETA && flipping(a))
        var liftL = 0f
        var liftR = 0f
        var swing = 0f
        if (running) {
            liftL = max(0f, run) * 2.2f
            liftR = max(0f, -run) * 2.2f
            swing = run * 3.3f
        }
        if (tuck) { liftL = 2.6f; liftR = 3.2f; swing = 1.2f }
        if (pose == Pose.CROUCH) { liftL = 0f; liftR = 0f }
        if (pose == Pose.CONTROL) liftR = max(liftR, 1.2f + sin(a.poseT * 14f) * .5f)

        // ¿Pierna que patea? (patada, amague)
        var kx = 0f
        var ky = 0f
        var kicking = false
        if (pose == Pose.KICK || pose == Pose.FEINT || pose == Pose.RABONA || pose == Pose.BACKHEEL) {
            val c = max(.05f, a.kickContact)
            val t = a.poseT
            val sw = if (pose == Pose.FEINT) sin(t * 18f) * .7f else when {
                t < c * .55f -> -t / (c * .55f)
                t < c -> -1f + 2f * (t - c * .55f) / (c * .45f)
                t < c + .22f -> 1f - .4f * (t - c) / .22f
                else -> .6f * max(0f, 1f - (t - c - .22f) / .2f)
            }
            val ax = cos(hd)
            val ays = sin(hd) * Proj.TILT
            val power = .6f + a.kickPower * .6f
            kx = ax * 5.2f * sw * power * (if (view == View.SIDE) 1f else .4f)
            ky = -ays * 5.2f * sw * power + (if (sw > 0f) 1.4f * sw else 0f)
            val swPos = max(0f, sw)
            if (pose == Pose.BACKHEEL) {
                // El taco: el pie va hacia atrás, por debajo de la cadera.
                kx = -(if (view == View.SIDE) 1f else 0f) * 4.6f * swPos
                ky = -3.2f * swPos
            } else if (pose == Pose.RABONA) {
                // La rabona: el pie pasa por detrás de la pierna de apoyo.
                kx = if (view == View.SIDE) -4f * swPos else (if (a.kickLeft) 3.6f else -3.6f) * swPos
                ky = -2.6f * swPos
            }
            kicking = true
        }

        when (view) {
            View.SIDE -> sidePose(a, k, pose, swing, liftL, liftR, kicking, kx, ky, running, run, clock)
            else -> frontBack(a, k, view == View.BACK, pose, liftL, liftR, kicking, kx, ky, running, run, clock)
        }
    }

    private fun hair(k: Kit, view: View) {
        val h = k.hair
        val st = k.hairStyle
        if (view == View.BACK) {
            when (st) {
                0 -> r(-2.6f, 17.4f, 2.6f, 18.6f, mix(k.skin, h, .6f))
                10 -> Unit
                6 -> r(-4.2f, 15.2f, 4.2f, 21f, h)
                else -> r(-2.9f, 15.4f, 2.9f, 19f, h)
            }
            if (st == 4) r(-3f, 13.2f, 3f, 15.6f, h)
            if (st == 3) r(-.9f, 18.8f, .9f, 20.6f, h)
            if (st == 2) r(-3.4f, 17.2f, 3.4f, 19.8f, h)
            if (st == 7) { r(-3.2f, 11.6f, -2.2f, 17f, h); r(2.2f, 11.6f, 3.2f, 17f, h) }
            if (st == 8) r(-.9f, 13.2f, .9f, 18.6f, h)
            if (st == 9) for (x in listOf(-2.9f, -1.5f, -.1f, 1.3f, 2.3f)) r(x, 12.6f, x + .7f, 17.4f, h)
            return
        }
        when (st) {
            0 -> r(-2.6f, 18f, 2.6f, 18.6f, mix(k.skin, h, .6f))
            1 -> { r(-2.9f, 17.6f, 2.9f, 19f, h); r(-2.9f, 16.2f, -2.3f, 17.6f, h); r(2.3f, 16.2f, 2.9f, 17.6f, h) }
            2 -> { r(-3.5f, 17f, 3.5f, 19.6f, h); r(-3.5f, 15.6f, -2.5f, 17f, h); r(2.5f, 15.6f, 3.5f, 17f, h) }
            3 -> { r(-2.6f, 18f, 2.6f, 18.6f, mix(k.skin, h, .6f)); r(-1f, 18.4f, 1f, 20.6f, h) }
            4 -> { r(-3f, 17.4f, 3f, 19f, h); r(-3.2f, 14.4f, -2.4f, 17.6f, h); r(2.4f, 14.4f, 3.2f, 17.6f, h) }
            6 -> { r(-4.2f, 17.4f, 4.2f, 21f, h); r(-4.2f, 15.2f, -2.6f, 17.4f, h); r(2.6f, 15.2f, 4.2f, 17.4f, h) }
            7 -> { r(-2.9f, 17.6f, 2.9f, 19f, h); r(-3.4f, 12.6f, -2.5f, 17.6f, h); r(2.5f, 12.6f, 3.4f, 17.6f, h) }
            8 -> { r(-2.9f, 17.6f, 2.9f, 19f, h); r(-2.9f, 16.2f, -2.3f, 17.6f, h); r(2.3f, 16.2f, 2.9f, 17.6f, h) }
            9 -> { r(-3.1f, 17.2f, 3.1f, 19.4f, h); r(-3.5f, 14.4f, -2.7f, 17.6f, h); r(2.7f, 14.4f, 3.5f, 17.6f, h); r(-1.6f, 16.8f, -.9f, 17.6f, h); r(.9f, 16.8f, 1.6f, 17.6f, h) }
            10 -> r(-1.2f, 18.1f, 1.2f, 18.6f, mix(k.skin, 0xFFFFFFFF.toInt(), .25f))
            else -> { r(-2.9f, 17.6f, 2.9f, 19f, h); r(-2.9f, 16.4f, -1.1f, 17.6f, h) }
        }
    }

    /** Barba, bigote o perilla (sobre la cara, bajo el pelo). */
    private fun facial(k: Kit, view: View) {
        if (k.facial == 0 || view == View.BACK) return
        val h = k.hair
        if (view == View.SIDE) {
            when (k.facial) {
                1 -> { r(.2f, 14.2f, 2.8f, 15.7f, h); r(-1.2f, 15.6f, .4f, 16.4f, h) }
                2 -> r(1.2f, 15.3f, 2.9f, 15.9f, h)
                else -> r(1.1f, 14.2f, 2.7f, 15.3f, h)
            }
            return
        }
        when (k.facial) {
            1 -> { r(-2.6f, 14.2f, 2.6f, 15.5f, h); r(-2.6f, 15.5f, -2f, 16.6f, h); r(2f, 15.5f, 2.6f, 16.6f, h); r(-.9f, 15.1f, .9f, 15.5f, mix(k.skin, 0xFF7A2A25.toInt(), .5f)) }
            2 -> r(-1.7f, 15.3f, 1.7f, 15.9f, h)
            else -> r(-.9f, 14.2f, .9f, 15.4f, h)
        }
    }

    /** Vincha: una tira sobre la frente. */
    private fun headband(k: Kit, view: View) {
        if (!k.headband) return
        if (view == View.SIDE) r(-2.9f, 17.2f, 2.8f, 18.1f, k.band) else r(-2.9f, 17.2f, 2.9f, 18.1f, k.band)
    }

    /** Muñequera sobre la mano del lado [x] (<0 izquierda en pantalla, >0 derecha). */
    private fun wristBand(k: Kit, x: Float, y0: Float, y1: Float, x0: Float, x1: Float) {
        val bit = if (x < 0) 1 else 2
        if (k.wrist and bit != 0) r(x0, y0, x1, y1, k.band)
    }

    private fun torsoPattern(k: Kit, x0: Float, x1: Float, y0: Float, y1: Float) {
        when (k.pattern) {
            0 -> { var x = x0 + 1f; while (x < x1 - .4f) { r(x, y0, x + 1f, y1, k.trim); x += 2f } }
            2 -> { r(x0, y0 + 1.6f, x1, y0 + 2.8f, k.trim) }
            else -> Unit
        }
    }

    private fun armDown(k: Kit, x: Float, shift: Float) {
        val dir = if (x < 0) -1f else 1f
        val x0 = x; val x1 = x + dir * 1.5f
        val cuff = if (k.sleeves) 10.4f else 11.6f
        r(x0, cuff + shift, x1, 13.8f + shift, k.shirt)
        r(x0, 9.4f + shift, x1, cuff + shift, k.gloves)
        wristBand(k, x, cuff - .5f + shift, cuff + .3f + shift, x0, x1)
        if (k.armband && x < 0) r(x0, 12.6f + shift, x1, 13.4f + shift, 0xFFFFD100.toInt())
    }

    private fun armUp(k: Kit, x: Float) {
        val dir = if (x < 0) -1f else 1f
        val cuff = if (k.sleeves) 17f else 15.6f
        r(x, 13.6f, x + dir * 1.5f, cuff, k.shirt)
        r(x, cuff, x + dir * 1.5f, 18f, k.gloves)
        wristBand(k, x, cuff - .8f, cuff - .1f, x, x + dir * 1.5f)
        if (k.armband && x < 0) r(x, 13.8f, x + dir * 1.5f, 14.6f, 0xFFFFD100.toInt())
    }

    private fun armOut(k: Kit, x: Float) {
        val dir = if (x < 0) -1f else 1f
        val cuff = if (k.sleeves) 3.6f else 1.8f
        r(x, 12.4f, x + dir * cuff, 13.8f, k.shirt)
        r(x + dir * cuff, 12.4f, x + dir * 4.4f, 13.8f, k.gloves)
        wristBand(k, x, 12.4f, 13.8f, x + dir * (cuff - .8f), x + dir * cuff)
        if (k.armband && x < 0) r(x + dir * .4f, 12.4f, x + dir * 1.2f, 13.8f, 0xFFFFD100.toInt())
    }

    private fun frontBack(a: Actor, k: Kit, back: Boolean, pose: Pose, liftL: Float, liftR: Float, kicking: Boolean, kx: Float, ky: Float, running: Boolean, run: Float, clock: Float) {
        val crouch = pose == Pose.CROUCH
        // Piernas.
        fun leg(x: Float, lift: Float) {
            r(x, 3.2f + lift, x + 2f, 6.2f, k.skin)
            if (k.lowSocks) { r(x, 2.4f + lift, x + 2f, 3.4f + lift, k.skin); r(x, 1.2f + lift, x + 2f, 2.4f + lift, k.sock) }
            else r(x, 1.2f + lift, x + 2f, 3.4f + lift, k.sock)
            r(x - .3f, 0f + lift, x + 2.3f, 1.4f + lift, k.boots)
        }
        val kickLeft = a.kickLeft
        if (kicking) {
            val hipX = if (kickLeft) -2f else 1f
            if (kickLeft) leg(1f, 0f) else leg(-3f, 0f)
            limb(hipX + 1f, 5.6f, hipX + 1f + kx, 5.6f + ky - 3.6f, 2.2f, k.sock)
            r(hipX + kx - .2f, 5.6f + ky - 4.8f, hipX + kx + 2.4f, 5.6f + ky - 3.4f, k.boots)
        } else {
            leg(-3f, liftL)
            leg(1f, liftR)
        }
        r(-3.6f, 6f, 3.6f, 9.4f, k.shorts)
        r(-.3f, 6f, .3f, 8f, k.shade)
        // Brazos detrás del tronco cuando están abajo.
        val up = pose == Pose.CELEBRATE || pose == Pose.HEAD_HANDS || pose == Pose.CATCH
        val aS = if (running) run * 1.3f else 0f
        if (pose == Pose.CELEBRATE) celebrateArms(a, k, true, clock)
        else if (pose == Pose.HEAD_HANDS) { r(-4.6f, 13.6f, -3.4f, 17f, k.shirt); r(4.3f, 13.6f, 5.5f, 17f, k.shirt) }
        else if (pose == Pose.JUMP || pose == Pose.HEADER) { armOut(k, -4f); armOut(k, 4f) }
        else if (pose == Pose.CATCH) { armUp(k, -4.2f); armUp(k, 4.2f) }
        else if (pose == Pose.KICK && !back) { armOut(k, -4f); armOut(k, 4f) }
        else { armDown(k, -5.5f, aS); armDown(k, 4.2f, -aS) }
        // Tronco.
        r(-4f, 9f, 4f, 14.2f, k.shirt)
        torsoPattern(k, -4f, 4f, 9f, 14.2f)
        r(-4f, 9f, 4f, 10.1f, k.shade)
        if (back) r(-1.2f, 11f, 1.2f, 12.6f, k.trim) else r(-1.6f, 13.4f, 1.6f, 14.2f, k.trim)
        // Cabeza.
        r(-2.6f, 14.2f, 2.6f, 18.6f, k.skin)
        r(-2.6f, 14.2f, 2.6f, 14.9f, k.skinShade)
        if (!back) {
            r(-1.7f, 16.1f, -.8f, 17.2f, 0xFF1C1512.toInt())
            r(.8f, 16.1f, 1.7f, 17.2f, 0xFF1C1512.toInt())
            if (pose == Pose.CELEBRATE) r(-1f, 14.8f, 1f, 15.6f, 0xFF7A2A25.toInt())
        }
        facial(k, if (back) View.BACK else View.FRONT)
        hair(k, if (back) View.BACK else View.FRONT)
        headband(k, if (back) View.BACK else View.FRONT)
        if (pose == Pose.CATCH) { r(-3f, 11f, 3f, 13f, k.gloves) }
        if (pose == Pose.CELEBRATE) celebrateArms(a, k, false, clock)
        @Suppress("UNUSED_VARIABLE") val u2 = up
        @Suppress("UNUSED_VARIABLE") val c2 = crouch
    }

    /** Corazón rojo que late sobre la cabeza. */
    private fun heart(clock: Float) {
        val red = 0xFFE63946.toInt()
        val hi = 0xFFFF8A8F.toInt()
        val b = sin(clock * 9f) * .35f
        val y = 21f + b
        r(-3.4f, y + 3f, -1f, y + 4.6f, red); r(1f, y + 3f, 3.4f, y + 4.6f, red)
        r(-4f, y + 1.8f, 4f, y + 3.2f, red)
        r(-3.2f, y + .8f, 3.2f, y + 1.9f, red)
        r(-1.8f, y - .2f, 1.8f, y + .9f, red)
        r(-.6f, y - 1f, .6f, y - .1f, red)
        r(-3f, y + 3.4f, -2f, y + 4.2f, hi)
    }

    /** Festejos: brazos arriba, avioncito, cielo, puño, silencio, bebé, corazón, baile, rodillas, voltereta, oído, escudo, rey. */
    private fun celebrateArms(a: Actor, k: Kit, behind: Boolean, clock: Float) {
        if (behind) return
        when (celebKind(a)) {
            Celebration.BRAZOS -> { armUp(k, -5.4f); armUp(k, 4f) }
            Celebration.AVION -> { armOut(k, -4f); armOut(k, 4f) }
            Celebration.CIELO -> { armDown(k, -5.5f, 0f); armUp(k, 4f); r(3.4f, 18f, 5.4f, 19.2f, k.gloves) }
            Celebration.PUNO -> { armDown(k, -5.5f, 0f); r(4f, 13.6f, 5.6f, 15.6f, k.shirt); r(4f, 15.6f, 6.4f, 17.6f, k.gloves); wristBand(k, 4f, 15.2f, 15.9f, 4f, 5.6f) }
            Celebration.SILENCIO -> {
                armDown(k, -5.5f, 0f)
                r(4f, 11.6f, 5.6f, 14f, k.shirt)
                r(.4f, 13.6f, 5.6f, 14.8f, k.shirt)
                r(-.5f, 14.2f, .9f, 16.8f, k.gloves)           // el dedo sobre la boca
            }
            Celebration.BEBE -> {
                val sw = sin(clock * 5f) * .9f
                r(-2.8f + sw, 9.8f, 3.2f + sw, 12.6f, 0xFFF4EEDD.toInt())   // la mantita
                r(1.4f + sw, 11.8f, 3.2f + sw, 13.2f, k.skin)
                r(-4.4f + sw, 10.2f, 4.4f + sw, 11.6f, k.shirt)             // los brazos que lo mecen
                r(-4.8f + sw, 10f, -3.4f + sw, 11.8f, k.gloves); r(3.4f + sw, 10f, 4.8f + sw, 11.8f, k.gloves)
            }
            Celebration.CORAZON -> { armUp(k, -5.4f); armUp(k, 4f); heart(clock) }
            Celebration.BAILE -> if (sin(clock * 8f) > 0f) { armUp(k, -5.4f); armDown(k, 4.2f, 0f) } else { armDown(k, -5.5f, 0f); armUp(k, 4f) }
            Celebration.DESLIZE -> { armOut(k, -4f); armOut(k, 4f) }
            Celebration.VOLTERETA -> if (flipping(a)) { armOut(k, -4f); armOut(k, 4f) } else { armUp(k, -5.4f); armUp(k, 4f) }
            Celebration.OIDO -> {
                armDown(k, -5.5f, 0f)
                val w = sin(clock * 7f) * .6f
                r(4f, 12.2f, 5.6f, 14f, k.shirt)
                r(4f, 14f, 5.4f, 16.4f, k.shirt)
                r(2.8f + w, 15.4f, 5.4f, 17.4f, k.gloves)       // la mano en el oído
            }
            Celebration.ESCUDO -> {
                armDown(k, -5.5f, 0f)
                r(-2.8f, 11.2f, -1.2f, 12.8f, k.trim)           // el escudo en el pecho
                val kiss = (clock * 1.4f) % 1f > .5f
                if (kiss) { r(.8f, 12f, 2.4f, 14.4f, k.shirt); r(-.4f, 14.2f, 1.4f, 16f, k.gloves) }
                else { r(.6f, 11.6f, 4.6f, 12.8f, k.shirt); r(-1.2f, 11.2f, .8f, 13f, k.gloves) }
            }
            Celebration.REY -> {
                r(-4f, 10.4f, 4f, 11.8f, k.shirt)
                r(-4.6f, 11.2f, -2.4f, 12.8f, k.gloves); r(2.4f, 11.2f, 4.6f, 12.8f, k.gloves)
            }
        }
    }

    private fun sidePose(a: Actor, k: Kit, pose: Pose, swing: Float, liftL: Float, liftR: Float, kicking: Boolean, kx: Float, ky: Float, running: Boolean, run: Float, clock: Float) {
        fun leg(sw: Float, lift: Float, shade: Boolean) {
            val sk = if (shade) mix(k.skin, 0xFF000000.toInt(), .15f) else k.skin
            val so = if (shade) mix(k.sock, 0xFF000000.toInt(), .2f) else k.sock
            val bo = if (shade) mix(k.boots, 0xFF000000.toInt(), .15f) else k.boots
            r(-1f + sw * .4f, 3.4f + lift, 1f + sw * .4f, 6.2f, sk)
            if (k.lowSocks) { r(-1f + sw, 2.4f + lift, 1f + sw, 3.6f + lift, sk); r(-1f + sw, 1.2f + lift, 1f + sw, 2.4f + lift, so) }
            else r(-1f + sw, 1.2f + lift, 1f + sw, 3.6f + lift, so)
            r(-1f + sw, 0f + lift, 2.2f + sw, 1.4f + lift, bo)
        }
        val crouch = pose == Pose.CROUCH
        leg(-swing, liftR, true)
        if (kicking) {
            limb(0f, 5.8f, kx, 5.8f + ky - 3.2f, 2.2f, k.sock)
            r(kx - .6f, 5.8f + ky - 4.4f, kx + 2.4f, 5.8f + ky - 3f, k.boots)
        } else leg(swing, liftL, false)
        r(-2.9f, 6f, 2.9f, 9.4f, k.shorts)
        // Brazo de atrás.
        val aw = if (running) -run * 1.6f else 0f
        if (pose == Pose.CELEBRATE) celebrateSide(a, k, true, clock)
        else if (pose == Pose.CATCH) r(.4f, 11.2f, 4.2f, 13f, k.gloves)
        else if (pose == Pose.JUMP || pose == Pose.HEADER || pose == Pose.KICK) r(-.8f, 12.4f, -4.6f, 13.8f, k.gloves)
        else {
            r(-1f + aw, 9.6f, .6f + aw, 13.8f, mix(k.shirt, 0xFF000000.toInt(), .2f))
            if (k.wrist and 1 != 0) r(-1f + aw, 10.2f, .6f + aw, 10.9f, mix(k.band, 0xFF000000.toInt(), .25f))
        }
        r(-2.9f, 9f, 2.9f, 14.2f, k.shirt)
        torsoPattern(k, -2.9f, 2.9f, 9f, 14.2f)
        r(-2.9f, 9f, 2.9f, 10.1f, k.shade)
        r(1.4f, 13.4f, 2.9f, 14.2f, k.trim)
        // Cabeza de perfil.
        r(-2.4f, 14.2f, 2.6f, 18.6f, k.skin)
        r(2.6f, 15.4f, 3.3f, 16.4f, k.skinShade)
        r(1.1f, 16.1f, 2f, 17.2f, 0xFF1C1512.toInt())
        facial(k, View.SIDE)
        // Pelo: de atrás hacia arriba, y la cresta o los rulos.
        val h = k.hair
        when (k.hairStyle) {
            0 -> r(-2.4f, 18f, 2.4f, 18.6f, mix(k.skin, h, .6f))
            1 -> { r(-2.9f, 15.8f, 1.2f, 19f, h); r(1.2f, 18f, 2.6f, 19f, h) }
            2 -> { r(-3.2f, 15.8f, 1.6f, 19.6f, h); r(1.2f, 18.2f, 3f, 19.4f, h) }
            3 -> { r(-2.9f, 15.8f, .2f, 18.6f, h); r(-1.2f, 18.4f, 1.4f, 20.6f, h) }
            4 -> { r(-3.2f, 14f, 1f, 19f, h); r(1f, 18f, 2.6f, 19f, h) }
            6 -> { r(-4.4f, 15.2f, 2.8f, 21f, h) }
            7 -> { r(-2.9f, 15.8f, 1.2f, 19f, h); r(1.2f, 18f, 2.6f, 19f, h); r(-3.6f, 11.8f, -2.6f, 17f, h) }
            8 -> { r(-2.9f, 15.8f, 1.2f, 19f, h); r(1.2f, 18f, 2.6f, 19f, h); r(-4.6f, 14f, -2.4f, 18.2f, h) }
            9 -> { r(-3f, 15.8f, 1.4f, 19.4f, h); r(1.2f, 18f, 2.8f, 19.2f, h); r(-3.8f, 13.4f, -2.4f, 17.6f, h); r(-1.8f, 14.6f, -.9f, 16.2f, h) }
            10 -> r(-1.2f, 18.1f, 1.2f, 18.6f, mix(k.skin, 0xFFFFFFFF.toInt(), .25f))
            else -> { r(-2.9f, 15.8f, 1f, 19f, h); r(1f, 17.8f, 2.8f, 19f, h) }
        }
        headband(k, View.SIDE)
        if (pose == Pose.CELEBRATE) celebrateSide(a, k, false, clock)
        else if (pose == Pose.CATCH) r(.6f, 11.4f, 4.4f, 12.8f, k.gloves)
        else if (pose == Pose.JUMP || pose == Pose.HEADER || pose == Pose.KICK) r(.4f, 12.4f, 4.8f, 13.8f, k.gloves)
        else if (pose == Pose.HEAD_HANDS) r(.2f, 14.6f, 1.6f, 17.4f, k.shirt)
        else if (pose != Pose.CELEBRATE) {
            val cuff = if (k.sleeves) 10.2f else 11.2f
            r(-.6f - aw, 9.6f, 1f - aw, 13.8f, k.shirt)
            r(-.6f - aw, 9.4f, 1f - aw, cuff, k.gloves)
            if (k.wrist and 2 != 0) r(-.6f - aw, cuff - .7f, 1f - aw, cuff + .1f, k.band)
            if (k.armband) r(-.6f - aw, 12.6f, 1f - aw, 13.4f, 0xFFFFD100.toInt())
        }
        @Suppress("UNUSED_VARIABLE") val c2 = crouch
    }

    private fun celebrateSide(a: Actor, k: Kit, behind: Boolean, clock: Float) {
        if (behind) return
        when (celebKind(a)) {
            Celebration.BRAZOS -> { r(-.4f, 13.6f, 1.2f, 18.4f, k.shirt); r(-.4f, 16.4f, 1.2f, 18.8f, k.gloves) }
            Celebration.AVION, Celebration.DESLIZE -> { r(-5f, 12.4f, 5f, 13.8f, k.shirt) }
            Celebration.CIELO -> { r(-.4f, 13.6f, 1.2f, 18.4f, k.shirt); r(-.4f, 17f, 1.2f, 19.6f, k.gloves) }
            Celebration.PUNO -> { r(.2f, 13.6f, 1.8f, 16.6f, k.shirt); r(.2f, 16.6f, 2.6f, 18.4f, k.gloves) }
            Celebration.SILENCIO -> { r(.2f, 12f, 1.6f, 15f, k.shirt); r(1f, 14.6f, 3.8f, 16.2f, k.gloves) }
            Celebration.BEBE -> {
                val sw = sin(clock * 5f) * .8f
                r(.4f + sw, 9.8f, 5f + sw, 12.8f, 0xFFF4EEDD.toInt()); r(3.6f + sw, 12.2f, 5f + sw, 13.4f, k.skin)
                r(-.4f + sw, 10.2f, 4.2f + sw, 11.6f, k.shirt); r(3.4f + sw, 10f, 4.8f + sw, 11.8f, k.gloves)
            }
            Celebration.CORAZON -> { r(-.4f, 13.6f, 1.2f, 18.4f, k.shirt); r(-.4f, 16.4f, 1.2f, 18.8f, k.gloves); heart(clock) }
            Celebration.BAILE -> if (sin(clock * 8f) > 0f) { r(-.4f, 13.6f, 1.2f, 18.4f, k.shirt); r(-.4f, 16.4f, 1.2f, 18.8f, k.gloves) } else { r(-.6f, 9.6f, 1f, 13.8f, k.shirt); r(-.6f, 9.4f, 1f, 11.2f, k.gloves) }
            Celebration.VOLTERETA -> if (flipping(a)) r(-5f, 12.4f, 5f, 13.8f, k.shirt) else { r(-.4f, 13.6f, 1.2f, 18.4f, k.shirt); r(-.4f, 16.4f, 1.2f, 18.8f, k.gloves) }
            Celebration.OIDO -> { r(-.4f, 12.4f, 1.2f, 15.6f, k.shirt); r(-1.2f + sin(clock * 7f) * .5f, 15.2f, 1.8f, 17.2f, k.gloves) }
            Celebration.ESCUDO -> {
                if ((clock * 1.4f) % 1f > .5f) { r(.2f, 12f, 1.8f, 14.8f, k.shirt); r(.8f, 14.4f, 3.2f, 16f, k.gloves) }
                else { r(.2f, 11.2f, 2.4f, 12.6f, k.shirt); r(1.6f, 11f, 3f, 12.6f, k.gloves) }
            }
            Celebration.REY -> { r(-1.2f, 10.4f, 3f, 11.8f, k.shirt); r(2f, 10.2f, 3.4f, 12f, k.gloves) }
        }
    }

    /** Cuerpo tendido: estirada del arquero (0), caído (1) o barrida (2). */
    private fun lying(k: Kit, kind: Int, armLift: Float) {
        when (kind) {
            0 -> {
                r(-6f, .4f, -3f, 3.2f, k.shorts)
                r(-9f, .6f, -6f, 2.2f, k.sock)
                r(-10.4f, .4f, -9f, 2.4f, k.boots)
                r(-3f, .4f, 3.4f, 3.8f, k.shirt)
                r(-3f, .4f, 3.4f, 1.2f, k.shade)
                r(3.4f, 1f, 6.4f, 4.4f, k.skin)
                r(3.4f, 3.4f, 6.4f, 4.4f, k.hair)
                r(5.2f, 2.4f, 6f, 3.2f, 0xFF1C1512.toInt())
                r(6.4f, 2.2f + armLift, 9.6f, 3.6f + armLift, k.shirt)
                r(9f, 1.8f + armLift, 11.6f, 3.8f + armLift, k.gloves)
            }
            1 -> {
                r(-8f, .2f, -3f, 2.6f, k.shorts)
                r(-8f, .2f, -5.6f, 2f, k.sock)
                r(-9.4f, 0f, -8f, 2.2f, k.boots)
                r(-3f, .2f, 3.2f, 3.4f, k.shirt)
                r(-3f, .2f, 3.2f, 1f, k.shade)
                r(3.2f, .6f, 6.2f, 4f, k.skin)
                r(3.2f, 3f, 6.2f, 4f, k.hair)
                r(0f, 3.4f, 3f, 4.6f, k.shirt)
            }
            3 -> {
                // Chilena: de espaldas en el aire, una pierna arriba y la otra pateando.
                r(-3.2f, 3f, 3.2f, 6.4f, k.shirt)
                r(-3.2f, 3f, 3.2f, 3.9f, k.shade)
                r(-6.4f, 3.4f, -3.2f, 6.8f, k.skin)
                r(-6.4f, 4.4f, -5.2f, 5.4f, 0xFF1C1512.toInt())
                r(-6.4f, 3.4f, -3.2f, 4.2f, k.hair)
                r(3.2f, 2.6f, 5.8f, 5.2f, k.shorts)
                limb(5f, 4.4f, 8.6f, 9.4f, 2.2f, k.skin)
                limb(8.1f, 8.6f, 9f, 10.2f, 2.4f, k.sock)
                r(8f, 10f, 11f, 11.4f, k.boots)
                limb(4.6f, 3.2f, 8.4f, 3.6f, 2.2f, k.skin)
                r(7.6f, 2.8f, 10.6f, 4.2f, k.boots)
                r(-2f, 1f, 1.4f, 3f, k.shirt)
            }
            else -> {
                r(-3f, .2f, 3f, 3.4f, k.shirt)
                r(-3f, .2f, 3f, 1f, k.shade)
                r(-6f, 1.2f, -3f, 4.4f, k.skin)
                r(-6f, 3.4f, -3f, 4.4f, k.hair)
                r(3f, .4f, 6.4f, 2.8f, k.shorts)
                r(6.4f, .4f, 9.4f, 2.2f, k.sock)
                r(9.4f, .2f, 10.8f, 2.4f, k.boots)
                r(-6.4f, 2f, -3f, 3f, k.shirt)
            }
        }
    }
}
