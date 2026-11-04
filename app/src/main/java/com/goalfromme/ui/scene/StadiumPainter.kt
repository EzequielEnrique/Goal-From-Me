package com.goalfromme.ui.scene

import android.graphics.LightingColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import com.goalfromme.scene.Ball
import com.goalfromme.scene.GOAL_H
import com.goalfromme.scene.GOAL_HALF
import com.goalfromme.scene.PitchState
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.TimeOfDay
import com.goalfromme.scene.Weather
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pinta el estadio. Crece con tu carrera: de una cancha de barrio con alambrado y árboles
 * a una caldera con dos bandejas, techo y reflectores.
 */
class StadiumPainter(val env: SceneEnv, seed: Long) {
    /** 0..1: cuánto grita la gente. Lo sube la jugada (remate, gol). */
    var excite = 0f

    /** Reloj de la jugada, en segundos: mueve la gente, las banderas y la lluvia. */
    var time = 0f

    private val light = Lighting(env)
    private val stands = Stands(env, light, seed xor 0x5A5A5AL)
    private val r = Random(seed)

    private val isNight = env.time == TimeOfDay.NOCHE
    private val isDusk = env.time == TimeOfDay.ATARDECER
    private val rainy = env.weather == Weather.LLUVIA || env.weather == Weather.TORMENTA
    private val overcast = rainy || env.weather == Weather.NUBLADO || env.weather == Weather.NIEBLA

    private val fill = Paint().apply { isAntiAlias = true; style = Paint.Style.FILL }
    private val line = Paint().apply { isAntiAlias = true; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val rect = RectF()

    // ---- polígonos en el mundo, recortados contra el plano cercano
    private val pw = FloatArray(3 * 16)
    private var pn = 0
    private val clipOut = FloatArray(3 * 40)
    private val scr = FloatArray(2)

    // ---- colores del pasto
    private val grassA: Int
    private val grassB: Int
    private val outerGrass: Int
    private val lineColor: Int
    private val horizonColor: Int
    private val skyTop: Int
    private val skyMid: Int

    // ---- escenografía fija
    private class Tree(val x: Float, val y: Float, val h: Float, val tone: Float)
    private class Building(val ang: Float, val hw: Float, val h: Float, val tone: Float, val windows: FloatArray)
    private class Cloud(val x: Float, val y: Float, val z: Float, val s: Float, val a: Float)

    private val trees = List(if (env.tier == 0) 22 else 0) {
        Tree(-70f + r.nextFloat() * 140f, -12f - r.nextFloat() * 28f, 4f + r.nextFloat() * 5f, r.nextFloat())
    }
    private val buildings = List(if (env.tier == 0) 0 else 70) {
        Building(
            (it / 70f) * (2f * PI.toFloat()) + r.nextFloat() * .05f, 8f + r.nextFloat() * 18f, 14f + r.nextFloat() * 48f, r.nextFloat(),
            FloatArray(18) { _ -> r.nextFloat() },
        )
    }
    private val hills = FloatArray(40) { 10f + r.nextFloat() * 30f }
    private val clouds = List(
        when (env.weather) { Weather.SOL -> 7; Weather.VIENTO -> 9; Weather.NUBLADO -> 16; Weather.NIEBLA -> 0; else -> 20 },
    ) { Cloud(-420f + r.nextFloat() * 840f, -380f + r.nextFloat() * 880f, 90f + r.nextFloat() * 110f, 12f + r.nextFloat() * 20f, .5f + r.nextFloat() * .4f) }
    private val stars = FloatArray(90 * 3) { r.nextFloat() }
    private val wear = List(if (env.pitch == PitchState.IMPECABLE) 4 else 14) {
        floatArrayOf(-26f + r.nextFloat() * 52f, 1f + r.nextFloat() * 60f, 1.0f + r.nextFloat() * 1.9f, r.nextFloat() * 6.28f)
    }
    private val tufts = FloatArray(if (env.pitch == PitchState.IMPECABLE) 0 else 500 * 2) { r.nextFloat() }
    private val rainDrops = FloatArray(260) { r.nextFloat() }
    private val rainPts = FloatArray(260 * 4)
    private val segTone = FloatArray(40 * 8) { (r.nextFloat() - .5f) * .05f }

    // ---- degradés que dependen del tamaño de la pantalla (se rehacen sólo si cambia)
    private var cacheW = 0f
    private var cacheH = 0f
    private var vignette: RadialGradient? = null
    private var haze: LinearGradient? = null

    init {
        val (a, b) = when (env.pitch) {
            PitchState.IMPECABLE -> 0xFF2F9444.toInt() to 0xFF27803A.toInt()
            PitchState.GASTADO -> 0xFF4F8236.toInt() to 0xFF477633.toInt()
            PitchState.BARRO -> 0xFF4A6B33.toInt() to 0xFF42602E.toInt()
            PitchState.RESECO -> 0xFF8B8C42.toInt() to 0xFF7F803C.toInt()
        }
        val k = if (isNight) 1.0f else 1f
        grassA = grade(a, k)
        grassB = grade(b, k)
        outerGrass = Col.mul(grade(b, 1f), .82f)
        // Opacas (mezcladas con el pasto): con transparencia, donde se pisan los tramos se ven puntos más claros.
        lineColor = Col.mix(grassA, 0xFFFFFFFF.toInt(), when (env.pitch) { PitchState.IMPECABLE -> .94f; PitchState.GASTADO -> .8f; else -> .62f })
        val gray = overcast && !isNight
        val sky = when {
            isNight -> intArrayOf(0xFF03060F.toInt(), 0xFF0E1A36.toInt(), 0xFF22305A.toInt())
            isDusk -> intArrayOf(0xFF23245A.toInt(), 0xFFC2556A.toInt(), 0xFFF9A65A.toInt())
            env.time == TimeOfDay.MEDIODIA -> intArrayOf(0xFF2F7FDA.toInt(), 0xFF6FB5EE.toInt(), 0xFFCDE8F8.toInt())
            else -> intArrayOf(0xFF3F84CC.toInt(), 0xFF93BEE0.toInt(), 0xFFEFDDBA.toInt())
        }
        val fin = if (gray) {
            if (env.weather == Weather.TORMENTA) intArrayOf(0xFF262B33.toInt(), 0xFF424955.toInt(), 0xFF626A76.toInt())
            else intArrayOf(0xFF6A7581.toInt(), 0xFF949EA8.toInt(), 0xFFBBC2C8.toInt())
        } else sky
        skyTop = fin[0]
        skyMid = fin[1]
        horizonColor = fin[2]
    }

    /** Ajusta un color del pasto a la hora del día. */
    private fun grade(c: Int, k: Float): Int {
        val m = if (isNight) floatArrayOf(.80f, .90f, .96f) else if (isDusk) floatArrayOf(.92f, .78f, .66f) else if (env.time == TimeOfDay.TARDE) floatArrayOf(1f, .96f, .86f) else floatArrayOf(1f, 1f, .98f)
        val dim = if (overcast) .88f else 1f
        return Col.mul(c, m[0] * k * dim, m[1] * k * dim, m[2] * k * dim)
    }

    // ================================================================== polígonos
    private fun begin() { pn = 0 }

    private fun add(x: Float, y: Float, z: Float) {
        pw[pn * 3] = x; pw[pn * 3 + 1] = y; pw[pn * 3 + 2] = z; pn++
    }

    /** Rellena el polígono armado con begin/add, recortado contra el plano cercano de la cámara. */
    private fun fillPoly(canvas: android.graphics.Canvas, cam: Camera3D, color: Int) {
        val near = cam.near + .03f
        var m = 0
        val n = pn
        for (i in 0 until n) {
            val a = i * 3
            val b = ((i + 1) % n) * 3
            val da = cam.depth(pw[a], pw[a + 1], pw[a + 2]) - near
            val db = cam.depth(pw[b], pw[b + 1], pw[b + 2]) - near
            if (da >= 0f) {
                clipOut[m * 3] = pw[a]; clipOut[m * 3 + 1] = pw[a + 1]; clipOut[m * 3 + 2] = pw[a + 2]; m++
            }
            if ((da >= 0f) != (db >= 0f)) {
                val t = da / (da - db)
                clipOut[m * 3] = pw[a] + (pw[b] - pw[a]) * t
                clipOut[m * 3 + 1] = pw[a + 1] + (pw[b + 1] - pw[a + 1]) * t
                clipOut[m * 3 + 2] = pw[a + 2] + (pw[b + 2] - pw[a + 2]) * t
                m++
            }
        }
        if (m < 3) return
        path.reset()
        var count = 0
        for (i in 0 until m) {
            if (!cam.projectInto(clipOut[i * 3], clipOut[i * 3 + 1], clipOut[i * 3 + 2], scr, 0)) continue
            if (count == 0) path.moveTo(scr[0], scr[1]) else path.lineTo(scr[0], scr[1])
            count++
        }
        if (count < 3) return
        path.close()
        fill.shader = null
        fill.color = color
        canvas.drawPath(path, fill)
    }

    private fun quad(
        canvas: android.graphics.Canvas, cam: Camera3D, color: Int,
        x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float,
    ) {
        begin(); add(x0, y0, z0); add(x1, y1, z1); add(x2, y2, z2); add(x3, y3, z3)
        fillPoly(canvas, cam, color)
    }

    private fun groundRect(canvas: android.graphics.Canvas, cam: Camera3D, color: Int, x0: Float, y0: Float, x1: Float, y1: Float) =
        quad(canvas, cam, color, x0, y0, 0f, x1, y0, 0f, x1, y1, 0f, x0, y1, 0f)

    private fun horizonY(cam: Camera3D, h: Float): Float {
        var dx = cam.tx - cam.ex
        var dy = cam.ty - cam.ey
        val l = hypot(dx, dy).coerceAtLeast(1e-3f)
        dx /= l; dy /= l
        return if (cam.projectInto(cam.ex + dx * 3000f, cam.ey + dy * 3000f, 0f, scr, 0)) scr[1] else h * .3f
    }

    // ================================================================== fondo
    fun drawBackdrop(d: DrawScope, cam: Camera3D) = with(d) {
        val canvas = drawContext.canvas.nativeCanvas
        val w = size.width
        val h = size.height
        ensureCache(w, h)
        val horizon = horizonY(cam, h)
        drawSky(canvas, cam, w, h, horizon)
        drawFarScenery(canvas, cam, w, h, horizon)
    }

    private fun ensureCache(w: Float, h: Float) {
        if (w == cacheW && h == cacheH) return
        cacheW = w; cacheH = h
        vignette = RadialGradient(
            w / 2f, h * .5f, h * .78f,
            intArrayOf(0x00000000, 0x00000000, if (isNight) 0x88000008.toInt() else 0x55000000), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP,
        )
        haze = null
    }

    private fun drawSky(canvas: android.graphics.Canvas, cam: Camera3D, w: Float, h: Float, horizon: Float) {
        val hy = horizon.coerceIn(h * .02f, h * .98f)
        fill.shader = LinearGradient(0f, 0f, 0f, hy, intArrayOf(skyTop, skyMid, horizonColor), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, hy + 2f, fill)
        fill.shader = null
        // Estrellas.
        if (isNight && !overcast) {
            fill.color = 0xFFFFFFFF.toInt()
            for (i in 0 until 90) {
                val ang = stars[i * 3] * 2f * PI.toFloat()
                val el = 20f + stars[i * 3 + 1] * 60f
                val px = cam.ex + cos(ang) * 1500f
                val py = cam.ey + sin(ang) * 1500f
                if (!cam.projectInto(px, py, el * 14f, scr, 0)) continue
                if (scr[0] < 0 || scr[0] > w || scr[1] < 0 || scr[1] > hy) continue
                fill.alpha = (120 + stars[i * 3 + 2] * 120).toInt()
                canvas.drawCircle(scr[0], scr[1], 1.2f + stars[i * 3 + 2] * 1.4f, fill)
            }
            fill.alpha = 255
        }
        // Nubes: grupos de círculos translúcidos.
        val cloudCol = when {
            isNight -> 0xFF2A3350.toInt()
            env.weather == Weather.TORMENTA -> 0xFF3C4350.toInt()
            overcast && isDusk -> 0xFF8A7F86.toInt()
            overcast -> 0xFFB2BAC2.toInt()
            isDusk -> 0xFFFFB68A.toInt()
            else -> 0xFFFFFFFF.toInt()
        }
        val drift = time * 1.5f
        for (c in clouds) {
            val cx = c.x + drift
            if (!cam.projectInto(cx, c.y, c.z, scr, 0)) continue
            val dep = cam.depth(cx, c.y, c.z)
            val f = cam.focalPx / dep
            val rad = c.s * f
            if (scr[0] < -rad * 2 || scr[0] > w + rad * 2 || scr[1] < -rad || scr[1] > hy + rad) continue
            fill.color = Col.alpha(cloudCol, c.a * (if (overcast) .75f else .55f))
            for (k in 0..4) {
                val ox = (k - 2) * rad * .55f
                val oy = (if (k % 2 == 0) 0f else -rad * .22f)
                canvas.drawCircle(scr[0] + ox, scr[1] + oy, rad * (.55f + (k % 3) * .12f), fill)
            }
        }
    }

    /** Horizonte lejano: cerros para la cancha de barrio, edificios para el estadio grande. */
    private fun drawFarScenery(canvas: android.graphics.Canvas, cam: Camera3D, w: Float, h: Float, horizon: Float) {
        val haze = Col.mix(horizonColor, if (isNight) 0xFF1B2342.toInt() else 0xFF9FB4C6.toInt(), .35f)
        if (env.tier == 0) {
            // Cerros en un anillo lejano.
            val n = hills.size
            for (i in 0 until n) {
                val a0 = i.toFloat() / n * 2f * PI.toFloat()
                val a1 = (i + 1).toFloat() / n * 2f * PI.toFloat()
                val rr = 420f
                begin()
                add(52f * 0f + cos(a0) * rr, 52f + sin(a0) * rr, 0f)
                add(cos(a1) * rr, 52f + sin(a1) * rr, 0f)
                add(cos(a1) * rr, 52f + sin(a1) * rr, hills[(i + 1) % n] * 2.2f)
                add(cos(a0) * rr, 52f + sin(a0) * rr, hills[i] * 2.2f)
                fillPoly(canvas, cam, Col.mix(if (isNight) 0xFF0F1A20.toInt() else 0xFF5E7C57.toInt(), haze, .45f))
            }
            return
        }
        val ring = 300f
        for (b in buildings) {
            val cx = cos(b.ang) * ring
            val cy = 52f + sin(b.ang) * ring
            // El plano del edificio es perpendicular al radio, mirando al centro.
            val tx = -sin(b.ang)
            val ty = cos(b.ang)
            val x0 = cx - tx * b.hw; val y0 = cy - ty * b.hw
            val x1 = cx + tx * b.hw; val y1 = cy + ty * b.hw
            val tone = .55f + b.tone * .35f
            val base = if (isNight) Col.mul(0xFF1B2440.toInt(), tone + .2f) else Col.mul(0xFF8C98A6.toInt(), tone)
            quad(canvas, cam, Col.mix(base, haze, .35f), x0, y0, 0f, x1, y1, 0f, x1, y1, b.h, x0, y0, b.h)
            if (isNight && b.windows.size >= 18) {
                fill.color = 0xFFFFD98A.toInt()
                for (k in 0 until 9) {
                    val u = b.windows[k * 2]
                    val v = b.windows[k * 2 + 1]
                    if (v < .45f) continue
                    val px = x0 + (x1 - x0) * u
                    val py = y0 + (y1 - y0) * u
                    if (!cam.projectInto(px, py, b.h * (.1f + v * .85f), scr, 0)) continue
                    val f = cam.focalPx / cam.depth(px, py, 10f).coerceAtLeast(5f)
                    canvas.drawRect(scr[0] - f * .7f, scr[1] - f * .5f, scr[0] + f * .7f, scr[1] + f * .5f, fill)
                }
            }
        }
    }

    /** La cancha de barrio: árboles, casas bajas y alambrado. */
    private fun drawNeighborhood(canvas: android.graphics.Canvas, cam: Camera3D) {
        val dim = if (isNight) .55f else if (isDusk) .8f else 1f
        for (t in trees) {
            if (!cam.projectInto(t.x, t.y, 0f, scr, 0)) continue
            val bx = scr[0]; val by = scr[1]
            if (!cam.projectInto(t.x, t.y, t.h, scr, 0)) continue
            val tx = scr[0]; val ty = scr[1]
            val rad = abs(ty - by) * .36f
            line.color = Col.mul(0xFF5A4630.toInt(), dim)
            line.strokeWidth = max(2f, rad * .35f)
            canvas.drawLine(bx, by, tx, ty + rad * .5f, line)
            val tone = .85f + t.tone * .3f
            fill.color = Col.mul(0xFF2F5A34.toInt(), dim * tone)
            canvas.drawCircle(tx, ty + rad * .15f, rad, fill)
            fill.color = Col.mul(0xFF3F7440.toInt(), dim * tone)
            canvas.drawCircle(tx - rad * .3f, ty - rad * .1f, rad * .66f, fill)
            fill.color = Col.mul(0xFF54904F.toInt(), dim * tone)
            canvas.drawCircle(tx - rad * .4f, ty - rad * .3f, rad * .32f, fill)
        }
        // Casas bajas atrás del arco: pared, techo a dos aguas, ventanas y puerta.
        val walls = intArrayOf(0xFFD9CDB4.toInt(), 0xFFC98F78.toInt(), 0xFFE6E0D2.toInt(), 0xFFA9B6C2.toInt(), 0xFFD6BC8C.toInt())
        val roofs = intArrayOf(0xFF9A4A38.toInt(), 0xFF6F5A4A.toInt(), 0xFF8E3F33.toInt())
        for (i in 0 until 8) {
            val x = -84f + i * 22f + (i % 3) * 3f
            val y = -64f - (i % 3) * 9f
            val wd = 8f + (i % 3) * 2f
            val dd = 6.5f
            val hh = 4.6f + (i % 4) * 1.5f
            val wc = Col.mul(walls[i % walls.size], dim)
            // Frente, y una cara lateral más oscura para que tenga volumen.
            quad(canvas, cam, wc, x, y, 0f, x + wd, y, 0f, x + wd, y, hh, x, y, hh)
            quad(canvas, cam, Col.mul(wc, .82f), x + wd, y, 0f, x + wd, y - dd, 0f, x + wd, y - dd, hh, x + wd, y, hh)
            // Techo: la pendiente que mira a la cámara.
            val rc = Col.mul(roofs[i % roofs.size], dim)
            quad(canvas, cam, rc, x - .7f, y + .9f, hh - .2f, x + wd + .7f, y + .9f, hh - .2f, x + wd + .7f, y - dd / 2f, hh + 2.1f, x - .7f, y - dd / 2f, hh + 2.1f)
            quad(canvas, cam, Col.mul(rc, .78f), x + wd + .7f, y + .9f, hh - .2f, x + wd + .7f, y - dd - .9f, hh - .2f, x + wd + .7f, y - dd / 2f, hh + 2.1f, x + wd + .7f, y - dd / 2f, hh + 2.1f)
            // Ventanas y puerta.
            val win = if (isNight) 0xFFFFD98A.toInt() else Col.mul(0xFF6E8AA0.toInt(), dim)
            val nWin = if (wd > 9f) 3 else 2
            for (k in 0 until nWin) {
                val wx = x + wd * (k + .75f) / (nWin + .5f)
                quad(canvas, cam, win, wx, y, hh * .46f, wx + 1.1f, y, hh * .46f, wx + 1.1f, y, hh * .8f, wx, y, hh * .8f)
            }
            quad(canvas, cam, Col.mul(0xFF5A3F2E.toInt(), dim), x + wd * .12f, y, 0f, x + wd * .12f + 1.1f, y, 0f, x + wd * .12f + 1.1f, y, hh * .6f, x + wd * .12f, y, hh * .6f)
        }
    }

    // ================================================================== estadio grande
    private fun drawBowl(canvas: android.graphics.Canvas, cam: Camera3D, w: Float, h: Float) {
        // Luz que le llega a las gradas: de día entera, de noche la de los reflectores.
        val g = if (isNight) .78f else light.gain
        val mul = Col.argb(0, (255 * min(1f, g * light.tr)).toInt(), (255 * min(1f, g * light.tg)).toInt(), (255 * min(1f, g * light.tb)).toInt())
        // De atrás hacia adelante: primero lo más lejano.
        val order = stands.planes.indices.sortedByDescending { i ->
            val p = stands.planes[i]
            cam.depth(p.f.cx, p.f.cy, 0f)
        }
        val blockOrder = stands.blocks.indices.sortedByDescending { i ->
            val b = stands.blocks[i]
            cam.depth(b.f.cx, b.f.cy, 0f)
        }
        for (i in blockOrder) if (stands.blocks[i].layer == 0) drawBlock(canvas, cam, stands.blocks[i])
        for (i in order) stands.drawPlane(canvas, cam, stands.planes[i], mul, 0)
        for (i in blockOrder) if (stands.blocks[i].layer == 1) drawBlock(canvas, cam, stands.blocks[i])
        drawTowers(canvas, cam)
    }

    private fun drawBlock(canvas: android.graphics.Canvas, cam: Camera3D, b: Stands.Block) {
        val s = b.section
        val f = b.f
        if (f.length(s[0]) < 1f) return
        val c = Col.mul(b.color, light.gain * (if (isNight) 1.2f else 1f), light.gain, light.gain)
        // Cuatro esquinas (o, z): se pintan la cara de adelante, la de arriba y la de atrás.
        val steps = 6
        for (i in 0 until steps) {
            val t0 = i.toFloat() / steps
            val t1 = (i + 1).toFloat() / steps
            for (face in 0..2) {
                val ia = face
                val ib = face + 1
                if (ib > 3) break
                val oa = s[ia * 2]; val za = s[ia * 2 + 1]
                val ob = s[ib * 2]; val zb = s[ib * 2 + 1]
                val shade = when (face) { 0 -> .92f; 1 -> 1.12f; else -> .7f }
                quad(
                    canvas, cam, Col.mul(c, shade),
                    f.px(t0, oa), f.py(t0, oa), za, f.px(t1, oa), f.py(t1, oa), za,
                    f.px(t1, ob), f.py(t1, ob), zb, f.px(t0, ob), f.py(t0, ob), zb,
                )
            }
        }
    }

    private fun drawTowers(canvas: android.graphics.Canvas, cam: Camera3D) {
        if (stands.tier < 2) return
        val gx = 34f + stands.gap + stands.depth + 6f
        val gy = stands.gap + 6f
        val top = stands.height + 16f
        val pts = arrayOf(floatArrayOf(-gx, -gy), floatArrayOf(gx, -gy), floatArrayOf(-gx, 105f + gy), floatArrayOf(gx, 105f + gy))
        for (p in pts) {
            if (!cam.projectInto(p[0], p[1], 0f, scr, 0)) continue
            val bx = scr[0]; val by = scr[1]
            if (!cam.projectInto(p[0], p[1], top, scr, 0)) continue
            val tx = scr[0]; val ty = scr[1]
            line.color = Col.mul(0xFF1C2028.toInt(), if (isNight) 1.4f else 1f)
            val f = cam.focalPx / cam.depth(p[0], p[1], top).coerceAtLeast(5f)
            line.strokeWidth = max(2f, 1.0f * f)
            canvas.drawLine(bx, by, tx, ty, line)
            // Panel de lámparas.
            val pw = 5.5f * f
            val ph = 3.2f * f
            fill.color = 0xFF14171D.toInt()
            canvas.drawRect(tx - pw, ty - ph, tx + pw, ty + ph, fill)
            val lampsOn = isNight || isDusk || env.weather == Weather.TORMENTA
            fill.color = if (lampsOn) 0xFFFFF8DC.toInt() else 0xFFC9CED6.toInt()
            for (iy in 0..2) for (ix in 0..3) {
                canvas.drawCircle(tx - pw * .72f + ix * pw * .48f, ty - ph * .6f + iy * ph * .6f, max(1.2f, pw * .1f), fill)
            }
            if (lampsOn) {
                val rad = pw * (if (isNight) 7f else 4f)
                fill.shader = RadialGradient(tx, ty, rad, intArrayOf(0xCCFFF6D8.toInt(), 0x44FFEFC0, 0x00FFEFC0), floatArrayOf(0f, .25f, 1f), Shader.TileMode.CLAMP)
                fill.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                canvas.drawCircle(tx, ty, rad, fill)
                fill.xfermode = null
                fill.shader = null
            }
        }
    }

    // ================================================================== suelo
    fun drawGround(d: DrawScope, cam: Camera3D, ripple: Float, ball: Ball?) = with(d) {
        val canvas = drawContext.canvas.nativeCanvas
        val hy = horizonY(cam, size.height)
        // Zona exterior y franjas de corte (se extienden hasta los carteles).
        groundRect(canvas, cam, outerGrass, -330f, -80f, 330f, 340f)
        // Tribunas, árboles y público están parados sobre el piso: van después del pasto exterior
        // y antes de lo que está en primer plano (franjas, carteles, líneas).
        if (stands.tier >= 1) drawBowl(canvas, cam, size.width, size.height) else drawNeighborhood(canvas, cam)
        drawFigures(canvas, cam, time)
        val edge = 38f
        var y = -4.5f
        var i = 0
        val stripe = 5.5f
        val segW = (edge * 2f) / 6f
        while (y < 109.5f) {
            val base = if (i % 2 == 0) grassA else grassB
            for (s in 0 until 6) {
                val tone = segTone[(i * 6 + s) % segTone.size]
                val c = Col.mul(base, 1f + tone * (if (env.pitch == PitchState.IMPECABLE) .5f else 1.3f))
                groundRect(canvas, cam, c, -edge + s * segW - .02f, y, -edge + (s + 1) * segW + .02f, min(y + stripe, 109.5f))
            }
            y += stripe
            i++
        }
        // Parches gastados: manchas chicas y blandas (tres capas casi transparentes), no globos.
        for (wp in wear) {
            val tone = if (env.pitch == PitchState.BARRO) 0x513A23 else if (env.pitch == PitchState.IMPECABLE) 0x8A7A4A else 0x7A6A3A
            val a0 = if (env.pitch == PitchState.BARRO) .30f else if (env.pitch == PitchState.IMPECABLE) .10f else .20f
            for (layer in 0..2) {
                val k = 1f - layer * .28f
                begin()
                for (j in 0 until 16) {
                    val ang = j / 16f * 2f * PI.toFloat()
                    val rr = wp[2] * k * (1f + .22f * sin(ang * 3f + wp[3]) + .12f * cos(ang * 5f + wp[3] * 2f))
                    add(wp[0] + cos(ang) * rr * 1.6f, wp[1] + sin(ang) * rr, 0f)
                }
                fillPoly(canvas, cam, Col.alpha(0xFF000000.toInt() or tone, a0))
            }
        }
        // Matas de pasto alto en canchas descuidadas.
        if (tufts.isNotEmpty()) {
            line.strokeWidth = 1.5f
            line.color = Col.alpha(Col.mul(grassB, .62f), .8f)
            var k = 0
            while (k < tufts.size) {
                val tx = -36f + tufts[k] * 72f
                val ty = tufts[k + 1] * 105f
                if (cam.projectInto(tx, ty, 0f, scr, 0)) {
                    val x0 = scr[0]; val y0 = scr[1]
                    if (cam.projectInto(tx + .05f, ty, .18f, scr, 0)) canvas.drawLine(x0, y0, scr[0], scr[1], line)
                }
                k += 2
            }
        }
        drawPitchLines(canvas, cam)
        drawBoards(canvas, cam)
        drawCornerFlags(canvas, cam)
        drawGoal(canvas, cam, 0f, -1f, ripple, ball)
        drawGoal(canvas, cam, 105f, 1f, 0f, null)
        // Bruma en la distancia.
        val hz = Col.alpha(horizonColor, if (env.weather == Weather.NIEBLA) .85f else if (overcast) .38f else .25f)
        fill.shader = LinearGradient(0f, hy - size.height * .02f, 0f, hy + size.height * (if (env.weather == Weather.NIEBLA) .5f else .16f), intArrayOf(hz, Col.alpha(hz, 0f)), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, hy - size.height * .02f, size.width, hy + size.height * .55f, fill)
        fill.shader = null
    }

    private fun lineQuad(canvas: android.graphics.Canvas, cam: Camera3D, x1: Float, y1: Float, x2: Float, y2: Float, w: Float) {
        val dx = x2 - x1
        val dy = y2 - y1
        val l = hypot(dx, dy)
        if (l < 1e-3f) return
        val nx = -dy / l * w / 2f
        val ny = dx / l * w / 2f
        val ex = dx / l * w * .08f
        val ey = dy / l * w * .08f
        quad(canvas, cam, lineColor, x1 - ex + nx, y1 - ey + ny, 0f, x2 + ex + nx, y2 + ey + ny, 0f, x2 + ex - nx, y2 + ey - ny, 0f, x1 - ex - nx, y1 - ey - ny, 0f)
    }

    private fun arcLine(canvas: android.graphics.Canvas, cam: Camera3D, cx: Float, cy: Float, rad: Float, a0: Float, a1: Float) {
        val n = 28
        var lx = cx + cos(a0) * rad
        var ly = cy + sin(a0) * rad
        for (i in 1..n) {
            val a = a0 + (a1 - a0) * i / n
            val x = cx + cos(a) * rad
            val y = cy + sin(a) * rad
            lineQuad(canvas, cam, lx, ly, x, y, .13f)
            lx = x; ly = y
        }
    }

    private fun drawPitchLines(canvas: android.graphics.Canvas, cam: Camera3D) {
        val L = 105f
        val W = 34f
        val lw = .13f
        lineQuad(canvas, cam, -W, 0f, W, 0f, lw)
        lineQuad(canvas, cam, -W, L, W, L, lw)
        lineQuad(canvas, cam, -W, 0f, -W, L, lw)
        lineQuad(canvas, cam, W, 0f, W, L, lw)
        lineQuad(canvas, cam, -W, L / 2f, W, L / 2f, lw)
        for (end in 0..1) {
            val s = if (end == 0) 1f else -1f
            val y0 = if (end == 0) 0f else L
            lineQuad(canvas, cam, -20.16f, y0, -20.16f, y0 + s * 16.5f, lw)
            lineQuad(canvas, cam, 20.16f, y0, 20.16f, y0 + s * 16.5f, lw)
            lineQuad(canvas, cam, -20.16f, y0 + s * 16.5f, 20.16f, y0 + s * 16.5f, lw)
            lineQuad(canvas, cam, -9.16f, y0, -9.16f, y0 + s * 5.5f, lw)
            lineQuad(canvas, cam, 9.16f, y0, 9.16f, y0 + s * 5.5f, lw)
            lineQuad(canvas, cam, -9.16f, y0 + s * 5.5f, 9.16f, y0 + s * 5.5f, lw)
            // Medialuna del área.
            val ang = .645f
            if (end == 0) arcLine(canvas, cam, 0f, 11f, 9.15f, ang, PI.toFloat() - ang)
            else arcLine(canvas, cam, 0f, L - 11f, 9.15f, PI.toFloat() + ang, 2f * PI.toFloat() - ang)
            // Punto penal.
            begin()
            val py = y0 + s * 11f
            for (k in 0 until 10) {
                val a = k / 10f * 2f * PI.toFloat()
                add(cos(a) * .17f, py + sin(a) * .17f, 0f)
            }
            fillPoly(canvas, cam, lineColor)
        }
        arcLine(canvas, cam, 0f, L / 2f, 9.15f, 0f, 2f * PI.toFloat())
        // Esquineros.
        arcLine(canvas, cam, -W, 0f, 1f, 0f, PI.toFloat() / 2f)
        arcLine(canvas, cam, W, 0f, 1f, PI.toFloat() / 2f, PI.toFloat())
        arcLine(canvas, cam, -W, L, 1f, -PI.toFloat() / 2f, 0f)
        arcLine(canvas, cam, W, L, 1f, PI.toFloat(), PI.toFloat() * 1.5f)
    }

    private fun drawBoards(canvas: android.graphics.Canvas, cam: Camera3D) {
        if (env.tier == 0) { drawFence(canvas, cam); return }
        val home = Col.opaque(env.homePrimary)
        val away = Col.opaque(env.awayPrimary)
        val dim = if (isNight) 1.15f else light.gain
        val off = 38f
        val hh = 1.05f
        fun panel(x0: Float, y0: Float, x1: Float, y1: Float, i: Int) {
            val c = when (i % 3) { 0 -> home; 1 -> 0xFFEDEDED.toInt(); else -> away }
            quad(canvas, cam, Col.mul(c, dim), x0, y0, 0f, x1, y1, 0f, x1, y1, hh, x0, y0, hh)
            // Franja oscura arriba y abajo para darle cuerpo.
            quad(canvas, cam, Col.mul(0xFF14171C.toInt(), dim), x0, y0, hh - .12f, x1, y1, hh - .12f, x1, y1, hh, x0, y0, hh)
            if (isNight) quad(canvas, cam, Col.alpha(0xFFFFFFFF.toInt(), .18f), x0, y0, .15f, x1, y1, .15f, x1, y1, hh - .15f, x0, y0, hh - .15f)
        }
        var i = 0
        var x = -off
        while (x < off - .1f) { panel(x, -4.5f, x + 6f, -4.5f, i); panel(x, 109.5f, x + 6f, 109.5f, i + 1); x += 6f; i++ }
        var y = -4.5f
        while (y < 109.5f) { panel(-off, y, -off, y + 6f, i); panel(off, y, off, y + 6f, i + 2); y += 6f; i++ }
    }

    private fun drawFence(canvas: android.graphics.Canvas, cam: Camera3D) {
        // Alambrado de cancha de barrio: postes y rombos tenues.
        val wire = Col.alpha(0xFFC8C8C8.toInt(), .38f)
        line.strokeWidth = 1.4f
        line.color = wire
        var x = -42f
        while (x <= 42f) {
            if (cam.projectInto(x, -4f, 0f, scr, 0)) {
                val x0 = scr[0]; val y0 = scr[1]
                if (cam.projectInto(x, -4f, 2.6f, scr, 0)) canvas.drawLine(x0, y0, scr[0], scr[1], line)
            }
            x += 3.5f
        }
        for (zz in floatArrayOf(.6f, 1.4f, 2.2f, 2.6f)) {
            if (!cam.projectInto(-42f, -4f, zz, scr, 0)) continue
            val x0 = scr[0]; val y0 = scr[1]
            if (cam.projectInto(42f, -4f, zz, scr, 0)) canvas.drawLine(x0, y0, scr[0], scr[1], line)
        }
    }

    private fun drawCornerFlags(canvas: android.graphics.Canvas, cam: Camera3D) {
        val wave = sin(time * (3f + abs(env.windX) * .6f)) * .12f
        for (c in arrayOf(floatArrayOf(-34f, 0f), floatArrayOf(34f, 0f), floatArrayOf(-34f, 105f), floatArrayOf(34f, 105f))) {
            if (!cam.projectInto(c[0], c[1], 0f, scr, 0)) continue
            val bx = scr[0]; val by = scr[1]
            if (!cam.projectInto(c[0], c[1], 1.55f, scr, 0)) continue
            val tx = scr[0]; val ty = scr[1]
            val f = cam.focalPx / cam.depth(c[0], c[1], 1.5f).coerceAtLeast(2f)
            line.color = 0xFFF2F2EC.toInt()
            line.strokeWidth = max(1.5f, .05f * f)
            canvas.drawLine(bx, by, tx, ty, line)
            val dir = if (env.windX >= 0f) 1f else -1f
            path.reset()
            path.moveTo(tx, ty)
            path.lineTo(tx + dir * .42f * f, ty + (.12f + wave) * f)
            path.lineTo(tx, ty + .3f * f)
            path.close()
            fill.shader = null
            fill.color = 0xFFE8B21C.toInt()
            canvas.drawPath(path, fill)
        }
    }

    // ================================================================== arco
    private fun drawGoal(canvas: android.graphics.Canvas, cam: Camera3D, y0: Float, dir: Float, ripple: Float, ball: Ball?) {
        val w = GOAL_HALF
        val h = GOAL_H
        val back = 2.0f * dir // hacia afuera de la cancha
        val bx = ball?.x ?: 0f
        val bz = ball?.z ?: 1f
        val netCol = Col.alpha(0xFFFFFFFF.toInt(), if (isNight) .5f else .42f)
        // El fondo de la red cede cuando entra la pelota.
        fun netY(x: Float, z: Float): Float {
            if (ripple <= 0f) return y0 + back
            val dd = hypot(x - bx, (z - bz) * 1.2f)
            return y0 + back + dir * ripple * 1.1f * exp(-dd * dd * .45f)
        }
        val step = .4f
        line.strokeWidth = 1f
        line.color = netCol
        // Malla del fondo: hilos verticales y horizontales.
        var x = -w
        while (x <= w + .01f) {
            var z = 0f
            while (z < h - .01f) {
                if (cam.projectInto(x, netY(x, z), z, scr, 0)) {
                    val sx = scr[0]; val sy = scr[1]
                    if (cam.projectInto(x, netY(x, z + step), min(z + step, h), scr, 0)) canvas.drawLine(sx, sy, scr[0], scr[1], line)
                }
                z += step
            }
            x += step
        }
        var z = 0f
        while (z <= h + .01f) {
            x = -w
            while (x < w - .01f) {
                if (cam.projectInto(x, netY(x, z), z, scr, 0)) {
                    val sx = scr[0]; val sy = scr[1]
                    if (cam.projectInto(x + step, netY(x + step, z), z, scr, 0)) canvas.drawLine(sx, sy, scr[0], scr[1], line)
                }
                z += 0f
                x += step
            }
            z += step
        }
        // Techo y costados de la red.
        var t = 0f
        while (t <= 1.01f) {
            val yy = y0 + back * t
            seg3(canvas, cam, -w, yy, h, w, yy, h)
            seg3(canvas, cam, -w, yy, 0f, -w, yy, h)
            seg3(canvas, cam, w, yy, 0f, w, yy, h)
            t += .25f
        }
        x = -w
        while (x <= w + .01f) {
            seg3(canvas, cam, x, y0, h, x, y0 + back, h)
            x += step
        }
        // Parantes traseros.
        line.color = Col.alpha(0xFFB8BEC6.toInt(), .8f)
        line.strokeWidth = 2f
        seg3(canvas, cam, -w, y0 + back, 0f, -w, y0 + back, h)
        seg3(canvas, cam, w, y0 + back, 0f, w, y0 + back, h)
        // Palos y travesaño: tubos con brillo.
        tube(canvas, cam, -w, y0, 0f, -w, y0, h)
        tube(canvas, cam, w, y0, 0f, w, y0, h)
        tube(canvas, cam, -w, y0, h, w, y0, h)
    }

    private fun seg3(canvas: android.graphics.Canvas, cam: Camera3D, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float) {
        if (!cam.projectInto(x1, y1, z1, scr, 0)) return
        val sx = scr[0]; val sy = scr[1]
        if (!cam.projectInto(x2, y2, z2, scr, 0)) return
        line.color = Col.alpha(0xFFFFFFFF.toInt(), if (isNight) .5f else .42f)
        line.strokeWidth = 1f
        canvas.drawLine(sx, sy, scr[0], scr[1], line)
    }

    private fun tube(canvas: android.graphics.Canvas, cam: Camera3D, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float) {
        if (!cam.projectInto(x1, y1, z1, scr, 0)) return
        val sx = scr[0]; val sy = scr[1]
        if (!cam.projectInto(x2, y2, z2, scr, 0)) return
        val ex = scr[0]; val ey = scr[1]
        val dd = cam.depth((x1 + x2) / 2, (y1 + y2) / 2, (z1 + z2) / 2).coerceAtLeast(.5f)
        val wpx = (.12f * cam.focalPx / dd).coerceIn(2f, 26f)
        line.strokeCap = Paint.Cap.ROUND
        line.color = Col.mul(0xFFCFD3D8.toInt(), light.gain * .9f)
        line.strokeWidth = wpx
        canvas.drawLine(sx, sy, ex, ey, line)
        line.color = Col.mul(0xFFFFFFFF.toInt(), light.gain)
        line.strokeWidth = wpx * .55f
        canvas.drawLine(sx - wpx * .12f, sy - wpx * .12f, ex - wpx * .12f, ey - wpx * .12f, line)
    }

    // ================================================================== clima y ambiente
    fun drawWeather(d: DrawScope, cam: Camera3D, timeSec: Float) = with(d) {
        time = timeSec
        val canvas = drawContext.canvas.nativeCanvas
        val w = size.width
        val h = size.height
        ensureCache(w, h)
        when (env.weather) {
            Weather.LLUVIA, Weather.TORMENTA -> {
                val strong = env.weather == Weather.TORMENTA
                val n = if (strong) 260 else 150
                val slant = env.windX * .004f + .012f
                var k = 0
                for (i in 0 until n) {
                    val x0 = rainDrops[(i * 2) % rainDrops.size]
                    val speed = 1.2f + rainDrops[(i * 2 + 1) % rainDrops.size] * 1.2f
                    val yy = (rainDrops[(i * 2 + 1) % rainDrops.size] + timeSec * speed) % 1f
                    val near = .4f + rainDrops[(i * 3) % rainDrops.size] * .8f
                    val len = (if (strong) .06f else .042f) * near
                    val sx = ((x0 + yy * slant) % 1f) * w
                    val sy = yy * h
                    rainPts[k++] = sx; rainPts[k++] = sy
                    rainPts[k++] = sx + slant * w * len; rainPts[k++] = sy + h * len
                }
                line.color = Col.alpha(0xFFDDEBF8.toInt(), .42f)
                line.strokeWidth = 1.7f
                line.strokeCap = Paint.Cap.ROUND
                canvas.drawLines(rainPts, 0, k, line)
                if (strong && ((timeSec * .37f) % 1f) < .018f) {
                    fill.shader = null
                    fill.color = 0x55FFFFFF
                    canvas.drawRect(0f, 0f, w, h, fill)
                }
            }
            Weather.NIEBLA -> {
                fill.shader = LinearGradient(0f, 0f, 0f, h * .85f, intArrayOf(0xC0D5DADF.toInt(), 0x80D5DADF.toInt(), 0x28D5DADF), null, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, h, fill)
                fill.shader = null
            }
            else -> Unit
        }
        if (isDusk) {
            fill.shader = null
            fill.color = 0x1EFF8A3A
            canvas.drawRect(0f, 0f, w, h, fill)
        }
        if (isNight) {
            fill.shader = null
            fill.color = 0x16001A55
            canvas.drawRect(0f, 0f, w, h, fill)
        }
        // Viñeta: cierra el cuadro y dirige la mirada al centro.
        vignette?.let {
            fill.shader = it
            canvas.drawRect(0f, 0f, w, h, fill)
            fill.shader = null
        }
        // Destellos de cámaras en las tribunas cuando hay emoción.
        if (stands.tier >= 2 && excite > .45f) {
            fill.color = 0xFFFFFFFF.toInt()
            val n = (excite * 18).toInt()
            for (i in 0 until n) {
                val seedF = (timeSec * 7f).toInt() * 31 + i * 17
                val rx = ((seedF * 9301 + 49297) % 233280) / 233280f
                val ry = ((seedF * 1103 + 7351) % 233280) / 233280f
                if (((seedF / 3) % 4) != 0) continue
                canvas.drawCircle(rx * w, h * (.1f + ry * .4f), 2.5f + (i % 3), fill)
            }
        }
    }

    private fun drawFigures(canvas: android.graphics.Canvas, cam: Camera3D, t: Float) {
        val n = stands.figN
        if (n == 0) return
        val w = cacheW
        val hgt = cacheH
        val freq = 4.5f + excite * 5f
        val amp = .05f + excite * .42f
        val lit = if (isNight) .8f else light.gain
        for (i in 0 until n) {
            val phase = stands.figPhase[i]
            val jump = max(0f, sin(t * freq + phase)) * amp
            val gx = stands.figX[i]
            val gy = stands.figY[i]
            val gz = stands.figZ[i] + jump
            if (!cam.projectInto(gx, gy, gz, scr, 0)) continue
            val sx = scr[0]
            val sy = scr[1]
            if (sx < -20f || sx > w + 20f || sy < -20f || sy > hgt + 20f) continue
            val f = cam.focalPx / cam.depth(gx, gy, gz).coerceAtLeast(1f)
            val rb = .27f * f
            if (rb < .7f) continue
            fill.color = Col.mul(stands.figCol[i], lit * .92f)
            canvas.drawCircle(sx, sy + rb * .2f, rb, fill)
            fill.color = Col.mul(0xFFE0A982.toInt(), lit)
            canvas.drawCircle(sx, sy - rb * 1.0f, rb * .5f, fill)
        }
    }
}
