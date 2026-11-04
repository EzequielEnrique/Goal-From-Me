package com.goalfromme.ui.scene

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import com.goalfromme.model.Appearance
import com.goalfromme.model.Celebration
import com.goalfromme.model.Palette
import com.goalfromme.scene.Actor
import com.goalfromme.scene.Ball
import com.goalfromme.scene.Pose
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.SceneSim
import com.goalfromme.scene.Side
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
 * Pinta jugadores y pelota: cada cuerpo se arma en 3D con [BodyRig] y se dibuja como cápsulas con perspectiva,
 * ordenadas por profundidad y sombreadas según la luz. Todo con el Canvas nativo, sin crear objetos por cuadro.
 */
class ActorPainter(
    private val env: SceneEnv,
    private val myLook: Appearance,
    private val myNumber: Int,
    val light: Lighting = Lighting(env),
) {
    private val rig = BodyRig()
    private val paint = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val stroke = Paint().apply { isAntiAlias = true; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val numberPaint = Paint().apply {
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val path = Path()
    private val rect = RectF()

    private val myPrimary = Col.opaque(env.myPrimary)
    private val mySecondary = Col.opaque(env.mySecondary)
    private val rivalPrimary = Col.opaque(env.rivalPrimary)
    private val rivalSecondary = Col.opaque(env.rivalSecondary)
    private val keeperShirt = 0xFFFF9F1A.toInt()
    private val keeperShorts = 0xFF1E1E1E.toInt()
    private val gloves = 0xFFC6FF3D.toInt()

    private val skins = Palette.skins.map { Col.opaque(it) }
    private val hairs = Palette.hairColors.map { Col.opaque(it) }

    // ---- partes del cuerpo a ordenar por profundidad
    private val maxParts = 40
    private val pDepth = FloatArray(maxParts)
    private val pKind = IntArray(maxParts) // 0 cápsula, 1 torso, 2 cabeza, 3 esfera (mano)
    private val pAx = FloatArray(maxParts); private val pAy = FloatArray(maxParts); private val pAz = FloatArray(maxParts)
    private val pBx = FloatArray(maxParts); private val pBy = FloatArray(maxParts); private val pBz = FloatArray(maxParts)
    private val pRa = FloatArray(maxParts); private val pRb = FloatArray(maxParts)
    private val pRaW = FloatArray(maxParts); private val pRbW = FloatArray(maxParts)
    private val pCol = IntArray(maxParts)
    private val order = IntArray(maxParts)
    private var np = 0

    // ---- ayudas de pantalla
    private var lsx = -.6f // dirección de la luz en pantalla (unitaria), y hacia abajo es positivo
    private var lsy = -.8f
    private var toCamX = 0f
    private var toCamY = 0f
    private var toCamZ = 1f

    // ---- pelota: estela y patrón
    private val trailX = FloatArray(10)
    private val trailY = FloatArray(10)
    private val trailZ = FloatArray(10)
    private var trailN = 0
    private val patch = FloatArray(12 * 5 * 3)
    private val patchCenter = FloatArray(12 * 3)

    init {
        buildBallPattern()
    }

    // ================================================================== escena
    fun drawAll(d: DrawScope, cam: Camera3D, sim: SceneSim, showTag: Boolean) {
        drawActors(d, cam, sim.everyone, sim.ball, sim.clock, showTag)
    }

    fun drawActors(d: DrawScope, cam: Camera3D, actors: List<Actor>, b: Ball, clock: Float, showTag: Boolean) = with(d) {
        val canvas = drawContext.canvas.nativeCanvas
        curCam = cam
        // La luz en pantalla: se proyecta su dirección sobre los ejes de la cámara.
        var sx = cam.dotRight(light.lx, light.ly, light.lz)
        var sy = -cam.dotUp(light.lx, light.ly, light.lz)
        val sl = hypot(sx, sy)
        if (sl < .12f) { sx = -.5f; sy = -.85f } else { sx /= sl; sy /= sl }
        lsx = sx; lsy = sy

        // Sombras primero: siempre quedan sobre el pasto, debajo de todos.
        for (a in actors) drawShadow(canvas, cam, a)
        drawBallShadow(canvas, cam, b)

        val order = actors.sortedByDescending { cam.depth(it.x, it.y, 0f) }
        val ballDepth = cam.depth(b.x, b.y, b.z)
        var ballDrawn = false
        for (a in order) {
            if (!ballDrawn && ballDepth > cam.depth(a.x, a.y, 0f)) {
                drawBall(canvas, cam, b)
                ballDrawn = true
            }
            drawActor(canvas, cam, a, clock, b, showTag)
        }
        if (!ballDrawn) drawBall(canvas, cam, b)
    }

    // ================================================================== sombras
    private fun drawShadow(canvas: android.graphics.Canvas, cam: Camera3D, a: Actor) {
        val s = a.height / 1.77f
        val alpha = (light.shadowAlpha * (1f - (a.z * .35f).coerceAtMost(.7f))).coerceIn(0f, 1f)
        if (alpha <= .01f) return
        // Cápsula en el piso, desde los pies hacia el lado opuesto a la luz.
        val len = light.shadowLen * 1.5f * s
        val ux = light.shadowDx
        val uy = light.shadowDy
        val nx = -uy
        val ny = ux
        val tx = a.x + ux * len
        val ty = a.y + uy * len
        val steps = 10
        for (layer in 0..2) {
            val k = 1f + (2 - layer) * .40f
            val rr = .27f * s * k
            val r2 = .14f * s * k
            path.reset()
            var ok = true
            // Semicírculo del lado de los pies y luego el de la punta.
            for (half in 0..1) {
                val cx = if (half == 0) a.x else tx
                val cy = if (half == 0) a.y else ty
                val rad = if (half == 0) rr else r2
                val from = if (half == 0) PI.toFloat() * .5f else -PI.toFloat() * .5f
                for (i in 0..steps) {
                    val phi = from + PI.toFloat() * i / steps
                    val cp = cos(phi)
                    val sp = sin(phi)
                    val p = cam.project(cx + (ux * cp + nx * sp) * rad, cy + (uy * cp + ny * sp) * rad, 0f)
                    if (p == null) { ok = false; break }
                    if (half == 0 && i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                if (!ok) break
            }
            if (!ok) continue
            path.close()
            paint.shader = null
            paint.color = Col.alpha(0xFF0A1208.toInt(), alpha * (if (layer == 2) .55f else if (layer == 1) .30f else .16f))
            canvas.drawPath(path, paint)
        }
    }

    private fun drawBallShadow(canvas: android.graphics.Canvas, cam: Camera3D, b: Ball) {
        val c = cam.project(b.x, b.y, 0f) ?: return
        val dd = cam.depth(b.x, b.y, 0f).coerceAtLeast(.5f)
        val f = cam.focalPx / dd
        val spread = 1f + (b.z - .11f) * .35f
        val rad = (.12f * f * spread).coerceIn(1.5f, 40f)
        val alpha = (light.shadowAlpha * 1.5f / spread).coerceIn(.05f, .5f)
        // Ejes de la elipse: achatada por la perspectiva.
        val flat = (abs(cam.dotUp(0f, 0f, 1f)) * 0f + .30f)
        rect.set(c.x - rad * 1.1f, c.y - rad * flat, c.x + rad * 1.1f, c.y + rad * flat)
        paint.shader = null
        paint.color = Col.alpha(0xFF0A1208.toInt(), alpha)
        canvas.drawOval(rect, paint)
    }

    // ================================================================== jugador
    private fun drawActor(canvas: android.graphics.Canvas, cam: Camera3D, a: Actor, clock: Float, ball: Ball, showTag: Boolean) {
        val foot = cam.project(a.x, a.y, a.z) ?: return
        val head = cam.project(a.x, a.y, a.z + a.height) ?: return
        val hpx = hypot(head.x - foot.x, head.y - foot.y)
        if (hpx < 2.5f) return
        val isMe = a.side == Side.ME && !a.extra
        val cel = if (isMe) myLook.celebration else Celebration.BRAZOS
        rig.solve(a, clock, cel, ball)

        val dxc = cam.ex - a.x
        val dyc = cam.ey - a.y
        val dzc = cam.ez - (a.z + 1.2f)
        val dl = max(sqrt(dxc * dxc + dyc * dyc + dzc * dzc), .01f)
        toCamX = dxc / dl; toCamY = dyc / dl; toCamZ = dzc / dl

        // Marca del jugador propio: anillo en el piso.
        if (isMe) {
            val rr = .62f
            path.reset()
            for (i in 0..20) {
                val ang = (2f * PI.toFloat()) * i / 20f
                val p = cam.project(a.x + cos(ang) * rr, a.y + sin(ang) * rr, 0f) ?: return
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            path.close()
            stroke.color = 0xFFC6FF3D.toInt()
            stroke.strokeWidth = max(1.5f, hpx * .024f)
            canvas.drawPath(path, stroke)
        }

        val (shirt, shorts, sock) = kit(a)
        val skin = if (isMe) skins[myLook.skin.coerceIn(0, skins.lastIndex)] else skins[a.spec.looks % skins.size]
        val hairColor = if (isMe) hairs[myLook.hairColor.coerceIn(0, hairs.lastIndex)] else hairs[(a.spec.looks / 3) % 6]
        val hairStyle = if (isMe) myLook.hairStyle else (a.spec.looks / 7) % 6
        val boots = if (isMe) Col.opaque(Palette.boots[myLook.boots.coerceIn(0, Palette.boots.lastIndex)].color) else 0xFF15171AL.toInt()
        val trim = if (a.side == Side.KEEPER) keeperShorts else mySecondaryOf(a)
        val lod = if (hpx > 125f) 0 else if (hpx > 58f) 1 else 2

        buildParts(cam, a, skin, shirt, shorts, sock, boots, trim, lod)
        // Orden de atrás hacia adelante.
        for (i in 0 until np) order[i] = i
        for (i in 1 until np) {
            val v = order[i]
            var j = i - 1
            while (j >= 0 && pDepth[order[j]] < pDepth[v]) { order[j + 1] = order[j]; j-- }
            order[j + 1] = v
        }
        for (n in 0 until np) {
            val i = order[n]
            when (pKind[i]) {
                0 -> capsule(canvas, i, lod)
                1 -> torso(canvas, cam, a, i, lod, shirt, trim, hpx)
                2 -> headDraw(canvas, cam, a, i, lod, skin, hairColor, hairStyle, isMe)
                3 -> sphere(canvas, i, lod)
                4 -> band(canvas, i)
            }
        }
        // Flecha sobre el jugador propio.
        if (isMe && showTag) {
            val hc = cam.project(rig.w[BodyRig.HEAD * 3], rig.w[BodyRig.HEAD * 3 + 1], rig.w[BodyRig.HEAD * 3 + 2] + rig.headR * 2.4f)
            if (hc != null) {
                val bob = sin(clock * 5f) * hpx * .015f
                val w = max(5f, hpx * .06f)
                path.reset()
                path.moveTo(hc.x - w, hc.y - w * 1.4f + bob)
                path.lineTo(hc.x + w, hc.y - w * 1.4f + bob)
                path.lineTo(hc.x, hc.y + bob)
                path.close()
                paint.shader = null
                paint.color = 0xFFC6FF3D.toInt()
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun mySecondaryOf(a: Actor) = if (a.side == Side.RIVAL) rivalSecondary else mySecondary

    private data class Kit(val shirt: Int, val shorts: Int, val sock: Int)

    private fun kit(a: Actor): Kit = when (a.side) {
        Side.ME, Side.MATE -> Kit(myPrimary, mySecondary, myPrimary)
        Side.RIVAL -> Kit(rivalPrimary, rivalSecondary, rivalPrimary)
        Side.KEEPER -> Kit(keeperShirt, keeperShorts, keeperShorts)
    }

    // ---- armado de partes
    private fun addCapsuleXYZ(cam: Camera3D, ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, ra: Float, rb: Float, col: Int, overlay: Boolean = false, flat: Boolean = false) {
        if (np >= maxParts) return
        val dA = cam.depth(ax, ay, az)
        val dB = cam.depth(bx, by, bz)
        if (dA < cam.near + .2f || dB < cam.near + .2f) return
        val n = np++
        pKind[n] = if (flat) 4 else 0
        pAx[n] = ax; pAy[n] = ay; pAz[n] = az
        pBx[n] = bx; pBy[n] = by; pBz[n] = bz
        pRaW[n] = ra; pRbW[n] = rb
        pCol[n] = col
        // Lo que va encima de otra pieza (short sobre el muslo, manga sobre el brazo) se pinta justo después.
        pDepth[n] = if (overlay && n > 0) pDepth[n - 1] - .004f else (dA + dB) * .5f
    }

    /** Tramo de un hueso entre las fracciones f0 y f1, con radios en metros ya escalados. */
    private fun addPart(cam: Camera3D, i1: Int, i2: Int, f0: Float, f1: Float, ra: Float, rb: Float, col: Int, overlay: Boolean = false, flat: Boolean = false) {
        val w = rig.w
        val ax = w[i1 * 3]; val ay = w[i1 * 3 + 1]; val az = w[i1 * 3 + 2]
        val ex = w[i2 * 3]; val ey = w[i2 * 3 + 1]; val ez = w[i2 * 3 + 2]
        addCapsuleXYZ(
            cam,
            ax + (ex - ax) * f0, ay + (ey - ay) * f0, az + (ez - az) * f0,
            ax + (ex - ax) * f1, ay + (ey - ay) * f1, az + (ez - az) * f1,
            ra, rb, col, overlay, flat,
        )
    }

    private fun buildParts(cam: Camera3D, a: Actor, skin: Int, shirt: Int, shorts: Int, sock: Int, boots: Int, trim: Int, lod: Int) {
        np = 0
        val s = rig.scale
        val w = rig.w
        val keeper = a.side == Side.KEEPER
        // Piernas: muslo con el short encima, pantorrilla con la media encima, y el botín.
        for (k in 0..1) {
            val hip = if (k == 0) BodyRig.HIP_L else BodyRig.HIP_R
            val knee = if (k == 0) BodyRig.KNEE_L else BodyRig.KNEE_R
            val ank = if (k == 0) BodyRig.ANKLE_L else BodyRig.ANKLE_R
            val toe = if (k == 0) BodyRig.TOE_L else BodyRig.TOE_R
            addPart(cam, hip, knee, 0f, 1f, .082f * s, .064f * s, skin)
            addPart(cam, hip, knee, 0f, .52f, .104f * s, .092f * s, shorts, true)
            addPart(cam, knee, ank, 0f, 1f, .058f * s, .043f * s, if (lod >= 2) sock else skin)
            if (lod < 2) {
                addPart(cam, knee, ank, .26f, .98f, .064f * s, .047f * s, sock, true)
                if (lod == 0) addPart(cam, knee, ank, .20f, .27f, .0615f * s, .0595f * s, trim, true, true)
            }
            addPart(cam, ank, toe, 0f, 1f, .058f * s, .050f * s, boots)
        }
        // Cintura: el short entre las piernas.
        run {
            val n = np++
            pKind[n] = 1
            pRaW[n] = -1f
            pAx[n] = w[BodyRig.PELVIS * 3]; pAy[n] = w[BodyRig.PELVIS * 3 + 1]; pAz[n] = w[BodyRig.PELVIS * 3 + 2]
            pBx[n] = pAx[n]; pBy[n] = pAy[n]; pBz[n] = pAz[n]
            pCol[n] = shorts
            pDepth[n] = cam.depth(pAx[n], pAy[n], pAz[n] - .05f * s)
        }
        // Torso.
        var torsoDepth = 0f
        run {
            val n = np++
            pKind[n] = 1
            pRaW[n] = 1f
            pAx[n] = w[BodyRig.PELVIS * 3]; pAy[n] = w[BodyRig.PELVIS * 3 + 1]; pAz[n] = w[BodyRig.PELVIS * 3 + 2]
            pBx[n] = w[BodyRig.CHEST * 3]; pBy[n] = w[BodyRig.CHEST * 3 + 1]; pBz[n] = w[BodyRig.CHEST * 3 + 2]
            pCol[n] = shirt
            pDepth[n] = cam.depth((pAx[n] + pBx[n]) / 2f, (pAy[n] + pBy[n]) / 2f, (pAz[n] + pBz[n]) / 2f)
            torsoDepth = pDepth[n]
        }
        // Brazos: manga, antebrazo y mano.
        for (k in 0..1) {
            val sh = if (k == 0) BodyRig.SH_L else BodyRig.SH_R
            val el = if (k == 0) BodyRig.EL_L else BodyRig.EL_R
            val hd = if (k == 0) BodyRig.HAND_L else BodyRig.HAND_R
            addPart(cam, sh, el, 0f, 1f, .052f * s, .046f * s, if (lod >= 2) shirt else skin)
            if (lod < 2) {
                addPart(cam, sh, el, 0f, .72f, .060f * s, .054f * s, shirt, true)
                if (lod == 0) addPart(cam, sh, el, .68f, .74f, .0545f * s, .0535f * s, trim, true, true)
            }
            addPart(cam, el, hd, 0f, 1f, .043f * s, .036f * s, skin)
            if (np < maxParts) {
                val n = np++
                pKind[n] = 3
                pAx[n] = w[hd * 3]; pAy[n] = w[hd * 3 + 1]; pAz[n] = w[hd * 3 + 2]
                pRaW[n] = (if (keeper) .062f else .046f) * s
                pCol[n] = if (keeper) gloves else skin
                pDepth[n] = cam.depth(pAx[n], pAy[n], pAz[n]) - .01f
            }
        }
        // Cuello, cuello de la camiseta y cabeza.
        addPart(cam, BodyRig.CHEST, BodyRig.HEAD, 0f, .62f, .05f * s, .045f * s, skin)
        addPart(cam, BodyRig.CHEST, BodyRig.NECK, 0f, 1f, .076f * s, .062f * s, trim)
        if (np > 0) pDepth[np - 1] = torsoDepth - .02f
        if (np < maxParts) {
            val n = np++
            pKind[n] = 2
            pAx[n] = w[BodyRig.HEAD * 3]; pAy[n] = w[BodyRig.HEAD * 3 + 1]; pAz[n] = w[BodyRig.HEAD * 3 + 2]
            pRaW[n] = rig.headR
            pCol[n] = skin
            pDepth[n] = cam.depth(pAx[n], pAy[n], pAz[n]) - rig.headR * .2f
        }
    }

    // ---- dibujo de partes
    private fun capsule(canvas: android.graphics.Canvas, i: Int, lod: Int) {
        // Se proyecta cada extremo del hueso; los radios se escalan por la profundidad de cada uno.
        val cam = curCam ?: return
        val pa = cam.project(pAx[i], pAy[i], pAz[i]) ?: return
        val pb = cam.project(pBx[i], pBy[i], pBz[i]) ?: return
        val f = cam.focalPx
        val ra = pRaW[i] * f / cam.depth(pAx[i], pAy[i], pAz[i]).coerceAtLeast(.3f)
        val rb = pRbW[i] * f / cam.depth(pBx[i], pBy[i], pBz[i]).coerceAtLeast(.3f)
        pRa[i] = ra; pRb[i] = rb
        tube(canvas, pa.x, pa.y, ra, pb.x, pb.y, rb, pCol[i], lod)
    }

    private var curCam: Camera3D? = null

    /** Franja plana (puño de la manga, borde de la media): sin tapas redondas. */
    private fun band(canvas: android.graphics.Canvas, i: Int) {
        val cam = curCam ?: return
        val pa = cam.project(pAx[i], pAy[i], pAz[i]) ?: return
        val pb = cam.project(pBx[i], pBy[i], pBz[i]) ?: return
        val f = cam.focalPx
        val ra = max(.6f, pRaW[i] * f / cam.depth(pAx[i], pAy[i], pAz[i]).coerceAtLeast(.3f))
        val rb = max(.6f, pRbW[i] * f / cam.depth(pBx[i], pBy[i], pBz[i]).coerceAtLeast(.3f))
        val dx = pb.x - pa.x
        val dy = pb.y - pa.y
        val l = hypot(dx, dy)
        if (l < .01f) return
        val nx = -dy / l
        val ny = dx / l
        path.reset()
        path.moveTo(pa.x + nx * ra, pa.y + ny * ra)
        path.lineTo(pb.x + nx * rb, pb.y + ny * rb)
        path.lineTo(pb.x - nx * rb, pb.y - ny * rb)
        path.lineTo(pa.x - nx * ra, pa.y - ny * ra)
        path.close()
        paint.shader = null
        paint.color = light.lit(pCol[i])
        canvas.drawPath(path, paint)
    }

    private fun sphere(canvas: android.graphics.Canvas, i: Int, lod: Int) {
        val cam = curCam ?: return
        val p = cam.project(pAx[i], pAy[i], pAz[i]) ?: return
        val r = pRaW[i] * cam.focalPx / cam.depth(pAx[i], pAy[i], pAz[i]).coerceAtLeast(.3f)
        paint.shader = null
        paint.color = light.shaded(pCol[i])
        canvas.drawCircle(p.x, p.y, r, paint)
        if (lod < 2) {
            paint.color = light.lit(pCol[i])
            canvas.drawCircle(p.x + lsx * r * .18f, p.y + lsy * r * .18f, r * .78f, paint)
        }
    }

    /** Cápsula afinada entre dos puntos de pantalla, con tres tonos para dar volumen. */
    private fun tube(canvas: android.graphics.Canvas, ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float, base: Int, lod: Int) {
        val dx = bx - ax
        val dy = by - ay
        val l = hypot(dx, dy)
        val ra1 = max(ra, .6f)
        val rb1 = max(rb, .6f)
        val nx: Float
        val ny: Float
        if (l < .01f) { nx = 0f; ny = 1f } else { nx = -dy / l; ny = dx / l }
        // Qué lado mira a la luz y cuánto.
        val side = nx * lsx + ny * lsy
        val sgn = if (side >= 0f) 1f else -1f
        val strength = abs(side)
        paint.shader = null
        if (lod >= 2) {
            fillTube(canvas, ax, ay, ra1, bx, by, rb1, nx, ny, 0f, 1f, light.lit(base))
            return
        }
        // 1) toda la forma en el tono de sombra, 2) el cuerpo iluminado un poco corrido hacia la luz,
        // 3) un brillo angosto.
        fillTube(canvas, ax, ay, ra1, bx, by, rb1, nx, ny, 0f, 1f, light.shaded(base))
        fillTube(canvas, ax, ay, ra1, bx, by, rb1, nx, ny, sgn * strength * .22f, .80f, light.lit(base))
        if (lod == 0 && min(ra1, rb1) > 2.2f) {
            fillTube(canvas, ax, ay, ra1, bx, by, rb1, nx, ny, sgn * strength * .46f, .30f, light.highlight(base))
        }
    }

    private fun fillTube(
        canvas: android.graphics.Canvas,
        ax: Float, ay: Float, ra: Float, bx: Float, by: Float, rb: Float,
        nx: Float, ny: Float, shift: Float, scale: Float, color: Int,
    ) {
        val ox = nx * shift
        val oy = ny * shift
        val rA = ra * scale
        val rB = rb * scale
        val cax = ax + ox * ra
        val cay = ay + oy * ra
        val cbx = bx + ox * rb
        val cby = by + oy * rb
        path.reset()
        path.moveTo(cax + nx * rA, cay + ny * rA)
        path.lineTo(cbx + nx * rB, cby + ny * rB)
        path.lineTo(cbx - nx * rB, cby - ny * rB)
        path.lineTo(cax - nx * rA, cay - ny * rA)
        path.close()
        path.addCircle(cax, cay, rA, Path.Direction.CCW)
        path.addCircle(cbx, cby, rB, Path.Direction.CCW)
        paint.color = color
        canvas.drawPath(path, paint)
    }

    private fun torso(canvas: android.graphics.Canvas, cam: Camera3D, a: Actor, i: Int, lod: Int, shirt: Int, trim: Int, hpx: Float) {
        val s = rig.scale
        val f = cam.focalPx
        val pa = cam.project(pAx[i], pAy[i], pAz[i]) ?: return
        if (pRaW[i] < 0f) {
            // Cintura: el short, un bloque ancho entre las piernas.
            val da = cam.depth(pAx[i], pAy[i], pAz[i]).coerceAtLeast(.3f)
            val vw = abs(cam.dotRight(rig.tRight[0], rig.tRight[1], rig.tRight[2]))
            val rW = (.118f + (.152f - .118f) * vw) * s * f / da
            val down = cam.project(pAx[i] - rig.tUp[0] * .11f * s, pAy[i] - rig.tUp[1] * .11f * s, pAz[i] - rig.tUp[2] * .11f * s) ?: return
            tube(canvas, pa.x, pa.y, rW, down.x, down.y, rW * .95f, pCol[i], lod)
            return
        }
        val pb = cam.project(pBx[i], pBy[i], pBz[i]) ?: return
        val da = cam.depth(pAx[i], pAy[i], pAz[i]).coerceAtLeast(.3f)
        val db = cam.depth(pBx[i], pBy[i], pBz[i]).coerceAtLeast(.3f)
        // Visto de frente o de espaldas el torso es ancho; de costado, angosto.
        val vw = abs(cam.dotRight(rig.tRight[0], rig.tRight[1], rig.tRight[2]))
        val rHip = (.112f + (.148f - .112f) * vw) * s * f / da
        val rChest = (.128f + (.205f - .128f) * vw) * s * f / db
        tube(canvas, pa.x, pa.y - 0f, rHip, pb.x, pb.y, rChest, shirt, lod)

        if (lod >= 2) return
        // ¿De frente o de espaldas?
        val facing = rig.tFwd[0] * toCamX + rig.tFwd[1] * toCamY + rig.tFwd[2] * toCamZ
        val tx = pb.x - pa.x
        val ty = pb.y - pa.y
        val tl = max(hypot(tx, ty), 1f)
        val cx = pa.x + tx * .52f
        val cy = pa.y + ty * .52f
        val ang = Math.toDegrees(atan2(tx.toDouble(), -ty.toDouble())).toFloat()
        if (facing < -.25f && hpx > 62f) {
            // Espalda: el número, achatado según cuánto se ve de frente.
            val number = if (a.side == Side.ME && !a.extra) myNumber else a.spec.number
            if (number > 0) {
                numberPaint.color = Col.mul(trim, light.gain * .95f)
                numberPaint.textSize = tl * .36f
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(ang)
                canvas.scale(max(.35f, vw), 1f)
                canvas.drawText("$number", 0f, tl * .13f, numberPaint)
                canvas.restore()
            }
        } else if (facing > .25f && lod == 0) {
            // Frente: escudo del club, un círculo con el color de detalle.
            val ex = cx + (rig.tRight[0] * 0f)
            paint.shader = null
            paint.color = light.lit(trim)
            canvas.drawCircle(cx + rChest * .38f * vw, cy - tl * .12f, max(1.2f, tl * .035f), paint)
        }
    }

    private fun headDraw(
        canvas: android.graphics.Canvas, cam: Camera3D, a: Actor, i: Int, lod: Int,
        skin: Int, hairColor: Int, hairStyle: Int, isMe: Boolean,
    ) {
        val hc = cam.project(pAx[i], pAy[i], pAz[i]) ?: return
        val dep = cam.depth(pAx[i], pAy[i], pAz[i]).coerceAtLeast(.3f)
        val f = cam.focalPx
        val r = pRaW[i] * f / dep
        paint.shader = null
        // Cabeza: sombra, cuerpo iluminado y brillo.
        paint.color = light.shaded(skin)
        canvas.drawCircle(hc.x, hc.y, r, paint)
        paint.color = light.lit(skin)
        canvas.drawCircle(hc.x + lsx * r * .16f, hc.y + lsy * r * .16f, r * .82f, paint)
        if (lod == 0) {
            paint.color = light.highlight(skin)
            canvas.drawCircle(hc.x + lsx * r * .38f, hc.y + lsy * r * .38f, r * .30f, paint)
        }
        // Dirección de la cara respecto de la cámara.
        val face = rig.headFwd[0] * toCamX + rig.headFwd[1] * toCamY + rig.headFwd[2] * toCamZ
        // "Arriba" de la cabeza en pantalla.
        val up = cam.project(pAx[i], pAy[i], pAz[i] + rig.headR) ?: return
        val upAng = Math.toDegrees(atan2((up.y - hc.y).toDouble(), (up.x - hc.x).toDouble())).toFloat() // pantalla: +y abajo
        drawHair(canvas, cam, hc.x, hc.y, r, hairColor, hairStyle, face, upAng, lod)

        // Ojos y cejas cuando miran de frente a la cámara.
        if (lod == 0 && face > .35f && r > 6f) {
            val fx = rig.headFwd[0]; val fy = rig.headFwd[1]; val fz = rig.headFwd[2]
            var rx = fy; var ry = -fx
            val rl = max(hypot(rx, ry), 1e-3f)
            rx /= rl; ry /= rl
            val hr = rig.headR
            paint.color = Col.mul(0xFF1A1410.toInt(), light.gain)
            for (sgn in intArrayOf(-1, 1)) {
                val ex = pAx[i] + fx * hr * .86f + rx * hr * .36f * sgn
                val ey = pAy[i] + fy * hr * .86f + ry * hr * .36f * sgn
                val ez = pAz[i] + fz * hr * .86f + hr * .14f
                val p = cam.project(ex, ey, ez) ?: continue
                canvas.drawCircle(p.x, p.y, max(.9f, r * .085f), paint)
            }
        }
    }

    private fun drawHair(canvas: android.graphics.Canvas, cam: Camera3D, cx: Float, cy: Float, r: Float, color: Int, style: Int, face: Float, upAng: Float, lod: Int) {
        val dark = light.shaded(color)
        val main = light.lit(color)
        // De espaldas el pelo cubre toda la cabeza; de frente, sólo la parte de arriba.
        val cover = 1f - ((face + .15f) / .75f).coerceIn(0f, 1f) // 0 de frente .. 1 de espaldas
        val sweep = 200f + 160f * cover
        val start = upAng - sweep / 2f
        fun arc(rr: Float, offUp: Float, sw: Float, col: Int) {
            val ox = cos(Math.toRadians(upAng.toDouble())).toFloat() * r * offUp
            val oy = sin(Math.toRadians(upAng.toDouble())).toFloat() * r * offUp
            rect.set(cx + ox - rr, cy + oy - rr, cx + ox + rr, cy + oy + rr)
            paint.color = col
            canvas.drawArc(rect, upAng - sw / 2f, sw, true, paint)
        }
        when (style) {
            0 -> { // rapado
                paint.color = Col.alpha(dark, .55f)
                rect.set(cx - r, cy - r, cx + r, cy + r)
                canvas.drawArc(rect, start, sweep * .9f, true, paint)
            }
            1 -> { arc(r * 1.06f, .06f, sweep, dark); arc(r * .96f, .1f, sweep * .96f, main) }
            2 -> { // rulos
                arc(r * 1.08f, .1f, sweep, dark)
                arc(r * .98f, .14f, sweep * .96f, main)
                if (lod < 2) {
                    paint.color = main
                    for (k in -3..3) {
                        val ang = Math.toRadians((upAng + k * 26.0))
                        canvas.drawCircle(cx + cos(ang).toFloat() * r * 1.0f, cy + sin(ang).toFloat() * r * 1.0f, r * .30f, paint)
                    }
                }
            }
            3 -> { // cresta
                arc(r * 1.0f, .02f, sweep * .8f, Col.alpha(dark, .5f))
                val ang = Math.toRadians(upAng.toDouble())
                val ux = cos(ang).toFloat()
                val uy = sin(ang).toFloat()
                paint.color = dark
                val w = max(1.5f, r * .26f)
                path.reset()
                path.moveTo(cx + ux * r * .6f - uy * w, cy + uy * r * .6f + ux * w)
                path.lineTo(cx + ux * r * 1.5f - uy * w * .6f, cy + uy * r * 1.5f + ux * w * .6f)
                path.lineTo(cx + ux * r * 1.5f + uy * w * .6f, cy + uy * r * 1.5f - ux * w * .6f)
                path.lineTo(cx + ux * r * .6f + uy * w, cy + uy * r * .6f - ux * w)
                path.close()
                canvas.drawPath(path, paint)
                paint.color = main
                canvas.drawCircle(cx + ux * r * 1.3f, cy + uy * r * 1.3f, w * .85f, paint)
            }
            4 -> { // melena
                arc(r * 1.1f, .1f, sweep, dark)
                arc(r * 1.0f, .14f, sweep * .96f, main)
                val ang = Math.toRadians((upAng + 180.0))
                val ux = cos(ang).toFloat()
                val uy = sin(ang).toFloat()
                if (face < .4f) {
                    // Cae por la espalda y los costados.
                    paint.color = dark
                    rect.set(cx - r * 1.05f, cy - r * .2f, cx + r * 1.05f, cy + r * 1.7f)
                    canvas.drawRoundRect(rect, r * .5f, r * .5f, paint)
                    paint.color = main
                    rect.set(cx - r * .85f, cy - r * .1f, cx + r * .85f, cy + r * 1.55f)
                    canvas.drawRoundRect(rect, r * .45f, r * .45f, paint)
                } else {
                    paint.color = dark
                    rect.set(cx - r * 1.12f, cy - r * .1f, cx - r * .72f, cy + r * 1.1f)
                    canvas.drawRoundRect(rect, r * .2f, r * .2f, paint)
                    rect.set(cx + r * .72f, cy - r * .1f, cx + r * 1.12f, cy + r * 1.1f)
                    canvas.drawRoundRect(rect, r * .2f, r * .2f, paint)
                }
            }
            else -> { // peinado al costado
                arc(r * 1.06f, .06f, sweep, dark)
                arc(r * .96f, .1f, sweep * .96f, main)
                val ang = Math.toRadians(upAng.toDouble() - 25.0)
                paint.color = main
                canvas.drawCircle(cx + cos(ang).toFloat() * r * 1.0f, cy + sin(ang).toFloat() * r * 1.0f, r * .36f, paint)
            }
        }
    }

    // ================================================================== pelota
    private fun buildBallPattern() {
        // Centros de los 12 pentágonos: vértices del icosaedro.
        val phi = ((1.0 + sqrt(5.0)) / 2.0).toFloat()
        val raw = arrayOf(
            floatArrayOf(0f, 1f, phi), floatArrayOf(0f, -1f, phi), floatArrayOf(0f, 1f, -phi), floatArrayOf(0f, -1f, -phi),
            floatArrayOf(1f, phi, 0f), floatArrayOf(-1f, phi, 0f), floatArrayOf(1f, -phi, 0f), floatArrayOf(-1f, -phi, 0f),
            floatArrayOf(phi, 0f, 1f), floatArrayOf(-phi, 0f, 1f), floatArrayOf(phi, 0f, -1f), floatArrayOf(-phi, 0f, -1f),
        )
        val alpha = .40f
        for (k in 0 until 12) {
            val v = raw[k]
            val l = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
            val nx = v[0] / l; val ny = v[1] / l; val nz = v[2] / l
            patchCenter[k * 3] = nx; patchCenter[k * 3 + 1] = ny; patchCenter[k * 3 + 2] = nz
            // Base tangente.
            var t1x = if (abs(nx) < .8f) 1f else 0f
            var t1y = if (abs(nx) < .8f) 0f else 1f
            var t1z = 0f
            val dot = t1x * nx + t1y * ny + t1z * nz
            t1x -= nx * dot; t1y -= ny * dot; t1z -= nz * dot
            val tl = sqrt(t1x * t1x + t1y * t1y + t1z * t1z)
            t1x /= tl; t1y /= tl; t1z /= tl
            val t2x = ny * t1z - nz * t1y
            val t2y = nz * t1x - nx * t1z
            val t2z = nx * t1y - ny * t1x
            for (j in 0 until 5) {
                val th = (2.0 * PI * j / 5.0).toFloat()
                val ca = cos(alpha)
                val sa = sin(alpha)
                var px = nx * ca + (t1x * cos(th) + t2x * sin(th)) * sa
                var py = ny * ca + (t1y * cos(th) + t2y * sin(th)) * sa
                var pz = nz * ca + (t1z * cos(th) + t2z * sin(th)) * sa
                val pl = sqrt(px * px + py * py + pz * pz)
                px /= pl; py /= pl; pz /= pl
                val o = (k * 5 + j) * 3
                patch[o] = px; patch[o + 1] = py; patch[o + 2] = pz
            }
        }
    }

    private val rot = FloatArray(3)

    /** Rota (x, y, z) con el cuaternión de la pelota. */
    private fun rotate(b: Ball, x: Float, y: Float, z: Float) {
        val qx = b.qx; val qy = b.qy; val qz = b.qz; val qw = b.qw
        // t = 2 * cross(q.xyz, v); v' = v + w * t + cross(q.xyz, t)
        val tx = 2f * (qy * z - qz * y)
        val ty = 2f * (qz * x - qx * z)
        val tz = 2f * (qx * y - qy * x)
        rot[0] = x + qw * tx + (qy * tz - qz * ty)
        rot[1] = y + qw * ty + (qz * tx - qx * tz)
        rot[2] = z + qw * tz + (qx * ty - qy * tx)
    }

    private fun drawBall(canvas: android.graphics.Canvas, cam: Camera3D, b: Ball) {
        val c = cam.project(b.x, b.y, b.z) ?: return
        val dd = cam.depth(b.x, b.y, b.z).coerceAtLeast(.5f)
        val f = cam.focalPx / dd
        val R = .13f // un poco más grande que la real, para que se lea en pantalla chica
        val r = (R * f).coerceIn(2.4f, 60f)

        // Estela: sólo si va rápida.
        val speed = hypot(b.dx, hypot(b.dy, b.dz))
        trailX[trailN % 10] = b.x; trailY[trailN % 10] = b.y; trailZ[trailN % 10] = b.z
        trailN++
        if (speed > 9f && trailN > 3) {
            val n = min(trailN - 1, 7)
            var prevX = c.x
            var prevY = c.y
            for (k in 1..n) {
                val idx = ((trailN - 1 - k) % 10 + 10) % 10
                val p = cam.project(trailX[idx], trailY[idx], trailZ[idx]) ?: break
                val al = (1f - k.toFloat() / (n + 1)) * .38f * ((speed - 9f) / 14f).coerceIn(0f, 1f)
                stroke.color = Col.alpha(0xFFFFFFFF.toInt(), al)
                stroke.strokeWidth = r * 2f * (1f - k.toFloat() / (n + 2)) * .85f
                canvas.drawLine(prevX, prevY, p.x, p.y, stroke)
                prevX = p.x; prevY = p.y
            }
        }

        // Base blanca con degradé para el volumen.
        val lightX = c.x + lsx * r * .35f
        val lightY = c.y + lsy * r * .35f
        val bright = light.lit(0xFFFFFFFF.toInt())
        val mid = Col.mul(0xFFE6E6E0.toInt(), light.gain * light.tr, light.gain * light.tg, light.gain * light.tb)
        val dark = light.shaded(0xFFC8C8C6.toInt())
        paint.shader = RadialGradient(lightX, lightY, r * 1.35f, intArrayOf(bright, mid, dark), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(c.x, c.y, r, paint)
        paint.shader = null

        // Pentágonos oscuros, girando con la pelota.
        if (r > 4f) {
            val rightX = cam.dotRight(1f, 0f, 0f)
            // Dirección de la pelota hacia la cámara.
            val vx = cam.ex - b.x; val vy = cam.ey - b.y; val vz = cam.ez - b.z
            val vl = max(sqrt(vx * vx + vy * vy + vz * vz), .01f)
            val cx0 = vx / vl; val cy0 = vy / vl; val cz0 = vz / vl
            paint.color = Col.mul(0xFF15181C.toInt(), light.gain * .9f + .1f)
            for (k in 0 until 12) {
                rotate(b, patchCenter[k * 3], patchCenter[k * 3 + 1], patchCenter[k * 3 + 2])
                val facing = rot[0] * cx0 + rot[1] * cy0 + rot[2] * cz0
                if (facing < .05f) continue
                path.reset()
                var ok = true
                for (j in 0 until 5) {
                    val o = (k * 5 + j) * 3
                    rotate(b, patch[o], patch[o + 1], patch[o + 2])
                    val p = cam.project(b.x + rot[0] * R, b.y + rot[1] * R, b.z + rot[2] * R)
                    if (p == null) { ok = false; break }
                    if (j == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                if (!ok) continue
                path.close()
                canvas.drawPath(path, paint)
            }
        }
        // Borde y reflejo.
        stroke.color = Col.alpha(0xFF000000.toInt(), .28f)
        stroke.strokeWidth = max(1f, r * .08f)
        canvas.drawCircle(c.x, c.y, r, stroke)
        if (r > 6f) {
            paint.color = Col.alpha(0xFFFFFFFF.toInt(), .55f)
            canvas.drawCircle(c.x + lsx * r * .42f, c.y + lsy * r * .42f, r * .13f, paint)
        }
    }

}
