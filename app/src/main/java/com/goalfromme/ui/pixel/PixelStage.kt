package com.goalfromme.ui.pixel

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.goalfromme.scene.PitchState
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.TimeOfDay
import com.goalfromme.scene.Weather
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Cámara cenital: centro en metros y píxeles por metro. */
class PixelCam {
    var x = 0f
    var y = 30f
    var ppm = 10f
    /** Sacudida en píxeles del cuadro de baja resolución. */
    var shx = 0f
    var shy = 0f
}

/** Proyección: la cancha vista desde arriba con una leve inclinación (los metros a lo largo valen menos). */
class Proj {
    var ox = 0
    var oy = 0
    var ppm = 10f
    var w = 0
    var h = 0

    fun set(cam: PixelCam, w: Int, h: Int) {
        this.w = w
        this.h = h
        ppm = (cam.ppm * 4f).roundToInt() / 4f
        ox = (w / 2f - cam.x * ppm + cam.shx).roundToInt()
        oy = (h * .6f - cam.y * ppm * TILT + cam.shy).roundToInt()
    }

    fun sx(x: Float) = ox + (x * ppm).roundToInt()
    fun sy(y: Float, z: Float = 0f) = oy + (y * ppm * TILT).roundToInt() - (z * ppm).roundToInt()

    companion object { const val TILT = .78f }
}

const val HALF_W = 34f
const val LEN = 105f
const val GOAL_HALF_W = 3.66f
const val GOAL_TOP = 2.44f

internal fun mix(a: Int, b: Int, t: Float): Int {
    val k = t.coerceIn(0f, 1f)
    fun ch(s: Int) = ((a shr s and 255) + ((b shr s and 255) - (a shr s and 255)) * k).toInt()
    return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

internal fun withAlpha(c: Int, a: Float) = (c and 0xFFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)

/**
 * El escenario en píxeles: césped con franjas y desgaste, líneas, arcos con red, tribuna con público,
 * clima y hora del día. Se dibuja en un bitmap chico que después se agranda sin suavizar.
 */
class PixelStage(val env: SceneEnv, seed: Long) {
    private val rnd = Random(seed)
    private val fill = Paint().apply { isAntiAlias = false; isFilterBitmap = false; style = Paint.Style.FILL }
    private val stroke = Paint().apply { isAntiAlias = false; style = Paint.Style.STROKE; color = LINE }
    private val rect = RectF()
    private val path = Path()
    private val m = Matrix()

    private val grassA: Int
    private val grassB: Int
    private val runoff: Int
    private val mud = 0xFF6B4A2B.toInt()

    private class Patch(val x: Float, val y: Float, val w: Float, val h: Float, val c: Int, val a: Float)
    private val patches = ArrayList<Patch>()

    private val crowdPaint = Paint().apply { isFilterBitmap = false }
    private val noisePaint = Paint().apply { isFilterBitmap = false }
    private val crowdShader: BitmapShader
    private val noiseShader: BitmapShader

    private val streakX = FloatArray(90) { rnd.nextFloat() }
    private val streakY = FloatArray(90) { rnd.nextFloat() }
    private val streakV = FloatArray(90) { .7f + rnd.nextFloat() * .6f }
    private val confetti = intArrayOf(0xFFFFD23F.toInt(), 0xFFFF5A4F.toInt(), 0xFF5CC8FF.toInt(), 0xFFFFFFFF.toInt(), 0xFFD9F24A.toInt())

    init {
        val base = when (env.pitch) {
            PitchState.IMPECABLE -> 0xFF38A652.toInt() to 0xFF2A8B43.toInt()
            PitchState.GASTADO -> 0xFF3E9650.toInt() to 0xFF378B49.toInt()
            PitchState.BARRO -> 0xFF3A8444.toInt() to 0xFF347B3F.toInt()
            PitchState.RESECO -> 0xFF97A53E.toInt() to 0xFF8A9937.toInt()
        }
        val dull = when (env.tier) { 0 -> .35f; 1 -> .18f; else -> 0f }
        grassA = mix(base.first, 0xFF6F8F55.toInt(), dull)
        grassB = mix(base.second, 0xFF6F8F55.toInt(), dull)
        runoff = mix(grassB, 0xFF000000.toInt(), .16f)

        val n = when (env.pitch) { PitchState.BARRO -> 34; PitchState.GASTADO -> 18; else -> if (env.tier <= 1) 10 else 3 }
        // Las zonas más pisadas: los dos arcos y el círculo central.
        for (i in 0 until n) {
            val zone = rnd.nextInt(4)
            val (cx, cy) = when (zone) {
                0 -> (rnd.nextFloat() * 14f - 7f) to (rnd.nextFloat() * 9f + 1f)
                1 -> (rnd.nextFloat() * 14f - 7f) to (LEN - 1f - rnd.nextFloat() * 9f)
                2 -> (rnd.nextFloat() * 16f - 8f) to (LEN / 2f + rnd.nextFloat() * 10f - 5f)
                else -> (rnd.nextFloat() * 56f - 28f) to (rnd.nextFloat() * (LEN - 6f) + 3f)
            }
            val wet = env.pitch == PitchState.BARRO
            patches += Patch(cx, cy, 1.2f + rnd.nextFloat() * 2.6f, .8f + rnd.nextFloat() * 1.8f, if (wet) mud else mix(grassA, mud, .45f), if (wet) .6f else .42f)
        }

        crowdShader = BitmapShader(buildCrowdTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        crowdPaint.shader = crowdShader
        noiseShader = BitmapShader(buildNoiseTile(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        noisePaint.shader = noiseShader
    }

    private fun buildCrowdTile(): Bitmap {
        val s = 64
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stand = when (env.tier) { 0 -> 0xFF3A4046; 1 -> 0xFF34353F; 2 -> 0xFF2C2A3A; else -> 0xFF241F36 }.toInt()
        c.drawColor(stand)
        val p = Paint().apply { isAntiAlias = false }
        val dens = (.35f + env.tier * .2f) * (.55f + env.crowd * .45f)
        val shirts = intArrayOf(
            env.homePrimary.toInt(), env.awayPrimary.toInt(), env.homePrimary.toInt(),
            0xFFEDEDED.toInt(), 0xFF2B2B33.toInt(), 0xFFD8453B.toInt(), 0xFFE9B949.toInt(),
        )
        val skins = intArrayOf(0xFFF6D7BE.toInt(), 0xFFD19C74.toInt(), 0xFFA9744F.toInt(), 0xFF7C5236.toInt())
        var row = 0
        var y = 0
        while (y < s) {
            val off = if (row % 2 == 0) 0 else 2
            var x = off
            while (x < s) {
                if (rnd.nextFloat() < dens) {
                    p.color = skins[rnd.nextInt(skins.size)]
                    c.drawRect(x.toFloat(), y.toFloat(), x + 2f, y + 2f, p)
                    p.color = shirts[rnd.nextInt(shirts.size)]
                    c.drawRect(x.toFloat(), y + 2f, x + 2f, y + 4f, p)
                }
                x += 4
            }
            // Escalón de la grada.
            p.color = withAlpha(0xFF000000.toInt(), .35f)
            c.drawRect(0f, y + 3f, s.toFloat(), y + 4f, p)
            y += 4
            row++
        }
        return bmp
    }

    private fun buildNoiseTile(): Bitmap {
        val s = 32
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        for (i in 0 until s * s / 7) {
            val x = rnd.nextInt(s)
            val y = rnd.nextInt(s)
            val light = rnd.nextBoolean()
            bmp.setPixel(x, y, if (light) 0x26FFFFFF else 0x30000000)
            if (rnd.nextInt(4) == 0 && x + 1 < s) bmp.setPixel(x + 1, y, if (light) 0x1AFFFFFF else 0x22000000)
        }
        return bmp
    }

    // ------------------------------------------------------------ dibujo

    private fun box(c: Canvas, x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
        fill.color = color
        rect.set(x0.toFloat(), y0.toFloat(), x1.toFloat(), y1.toFloat())
        c.drawRect(rect, fill)
    }

    private fun worldBox(c: Canvas, p: Proj, x0: Float, y0: Float, x1: Float, y1: Float, color: Int) =
        box(c, p.sx(x0), p.sy(y0), max(p.sx(x1), p.sx(x0) + 1), max(p.sy(y1), p.sy(y0) + 1), color)

    /** Césped, público, líneas y los arcos por detrás de los jugadores. */
    fun drawGround(c: Canvas, p: Proj, clock: Float, excite: Float) {
        val w = p.w
        val h = p.h
        // Tribuna: se mueve un píxel cuando el público se emociona.
        val bounce = if (excite > .35f) (sin(clock * 11f) * excite * 1.4f).roundToInt() else 0
        m.setTranslate(p.ox.toFloat(), (p.oy + bounce).toFloat())
        crowdShader.setLocalMatrix(m)
        rect.set(0f, 0f, w.toFloat(), h.toFloat())
        c.drawRect(rect, crowdPaint)
        box(c, 0, 0, w, h, withAlpha(0xFF000000.toInt(), .18f))

        // Perímetro: pasto de afuera y vallas publicitarias.
        val ro = 6f
        worldBox(c, p, -HALF_W - ro, -ro, HALF_W + ro, LEN + ro, runoff)
        val bx = HALF_W + ro
        val by = ro
        val boardTop = 0xFF1D2A3A.toInt()
        for (side in 0..3) drawBoards(c, p, side, bx, by, boardTop)

        // Césped en franjas.
        val band = 7.5f
        val top = ((-p.oy) / (p.ppm * Proj.TILT) / band).let { floor(it).toInt() } - 1
        val bottom = ((h - p.oy) / (p.ppm * Proj.TILT) / band).let { floor(it).toInt() } + 1
        for (i in max(0, top)..min((LEN / band).toInt(), bottom)) {
            val y0 = i * band
            val y1 = min(LEN, (i + 1) * band)
            worldBox(c, p, -HALF_W, y0, HALF_W, y1, if (i % 2 == 0) grassA else grassB)
        }
        // Textura de pasto, fija a la cancha.
        m.setTranslate(p.ox.toFloat(), p.oy.toFloat())
        noiseShader.setLocalMatrix(m)
        rect.set(p.sx(-HALF_W - ro).toFloat(), p.sy(-ro).toFloat(), p.sx(HALF_W + ro).toFloat(), p.sy(LEN + ro).toFloat())
        c.drawRect(rect, noisePaint)
        // Zonas gastadas o con barro.
        for (pt in patches) {
            val x0 = p.sx(pt.x - pt.w / 2f); val x1 = max(p.sx(pt.x + pt.w / 2f), x0 + 2)
            val y0 = p.sy(pt.y - pt.h / 2f); val y1 = max(p.sy(pt.y + pt.h / 2f), y0 + 2)
            if (x1 < 0 || x0 > w || y1 < 0 || y0 > h) continue
            val col = withAlpha(pt.c, pt.a)
            box(c, x0 + 1, y0, x1 - 1, y1, col)
            box(c, x0, y0 + 1, x1, y1 - 1, col)
        }
        drawLines(c, p)
        drawNet(c, p, 0f, -1f)
        drawNet(c, p, LEN, 1f)
    }

    private fun drawBoards(c: Canvas, p: Proj, side: Int, bx: Float, by: Float, base: Int) {
        val colors = intArrayOf(0xFFD8453B.toInt(), 0xFFF2F2F2.toInt(), 0xFF2F6FD8.toInt(), 0xFFFFC030.toInt())
        val thick = 1.4f
        val seg = 8f
        val n = if (side < 2) ((LEN + 2 * by) / seg).toInt() + 1 else ((2 * bx) / seg).toInt() + 1
        for (i in 0 until n) {
            val col = colors[(i + side) % colors.size]
            val x0: Float; val y0: Float; val x1: Float; val y1: Float
            when (side) {
                0 -> { x0 = -bx - thick; x1 = -bx; y0 = -by + i * seg; y1 = min(y0 + seg, LEN + by) }
                1 -> { x0 = bx; x1 = bx + thick; y0 = -by + i * seg; y1 = min(y0 + seg, LEN + by) }
                2 -> { y0 = -by - thick; y1 = -by; x0 = -bx + i * seg; x1 = min(x0 + seg, bx) }
                else -> { y0 = LEN + by; y1 = LEN + by + thick; x0 = -bx + i * seg; x1 = min(x0 + seg, bx) }
            }
            if (y1 <= y0 || x1 <= x0) continue
            worldBox(c, p, x0, y0, x1, y1, base)
            worldBox(c, p, x0 + .1f, y0 + .1f, x1 - .1f, y1 - .1f, col)
            // El "texto" del cartel.
            worldBox(c, p, (x0 + x1) / 2f - .9f, (y0 + y1) / 2f - .15f, (x0 + x1) / 2f + .9f, (y0 + y1) / 2f + .15f, withAlpha(base, .55f))
        }
    }

    private fun drawLines(c: Canvas, p: Proj) {
        val lw = max(1, (p.ppm / 9f).roundToInt())
        fun hline(y: Float, x0: Float, x1: Float) {
            val sy = p.sy(y)
            box(c, p.sx(x0), sy, p.sx(x1) + lw, sy + lw, LINE)
        }
        fun vline(x: Float, y0: Float, y1: Float) {
            val sx = p.sx(x)
            box(c, sx, p.sy(y0), sx + lw, p.sy(y1) + lw, LINE)
        }
        hline(0f, -HALF_W, HALF_W); hline(LEN, -HALF_W, HALF_W)
        vline(-HALF_W, 0f, LEN); vline(HALF_W, 0f, LEN)
        hline(LEN / 2f, -HALF_W, HALF_W)
        for (end in 0..1) {
            val s = if (end == 0) 1f else -1f
            val y0 = if (end == 0) 0f else LEN
            hline(y0 + s * 16.5f, -20.16f, 20.16f)
            vline(-20.16f, min(y0, y0 + s * 16.5f), max(y0, y0 + s * 16.5f))
            vline(20.16f, min(y0, y0 + s * 16.5f), max(y0, y0 + s * 16.5f))
            hline(y0 + s * 5.5f, -9.16f, 9.16f)
            vline(-9.16f, min(y0, y0 + s * 5.5f), max(y0, y0 + s * 5.5f))
            vline(9.16f, min(y0, y0 + s * 5.5f), max(y0, y0 + s * 5.5f))
            // Punto penal y semicírculo.
            val spotY = y0 + s * 11f
            box(c, p.sx(0f) - lw, p.sy(spotY) - lw / 2, p.sx(0f) + lw * 2, p.sy(spotY) + lw * 2 - lw / 2, LINE)
            arc(c, p, 0f, spotY, 9.15f, if (end == 0) 36.9f else 216.9f, 106.2f, lw)
        }
        arc(c, p, 0f, LEN / 2f, 9.15f, 0f, 360f, lw)
        box(c, p.sx(0f) - lw, p.sy(LEN / 2f) - lw / 2, p.sx(0f) + lw * 2, p.sy(LEN / 2f) + lw * 2 - lw / 2, LINE)
        // Banderines.
        for (cx in floatArrayOf(-HALF_W, HALF_W)) for (cy in floatArrayOf(0f, LEN)) {
            val fx = p.sx(cx); val fy = p.sy(cy)
            box(c, fx, fy - (1.5f * p.ppm * .5f).toInt(), fx + 1, fy, 0xFFFFFFFF.toInt())
            box(c, fx + 1, fy - (1.5f * p.ppm * .5f).toInt(), fx + 4, fy - (1.5f * p.ppm * .5f).toInt() + 2, 0xFFFFD23F.toInt())
        }
    }

    private fun arc(c: Canvas, p: Proj, cx: Float, cy: Float, r: Float, start: Float, sweep: Float, lw: Int) {
        stroke.strokeWidth = lw.toFloat()
        val rx = r * p.ppm
        val ry = r * p.ppm * Proj.TILT
        rect.set(p.sx(cx) - rx, p.sy(cy) - ry, p.sx(cx) + rx, p.sy(cy) + ry)
        c.drawArc(rect, start, sweep, false, stroke)
    }

    /** La red: piso cuadriculado detrás de la línea de gol. */
    private fun drawNet(c: Canvas, p: Proj, yLine: Float, dir: Float) {
        val depth = 2.2f
        val x0 = p.sx(-GOAL_HALF_W)
        val x1 = p.sx(GOAL_HALF_W)
        val ya = p.sy(yLine)
        val yb = p.sy(yLine + dir * depth)
        val t = min(ya, yb)
        val b = max(ya, yb)
        if (b < 0 || t > p.h) return
        box(c, x0, t, x1, b, withAlpha(0xFF0B1A14.toInt(), .55f))
        fill.color = withAlpha(0xFFFFFFFF.toInt(), .42f)
        var x = x0
        while (x <= x1) { c.drawRect(x.toFloat(), t.toFloat(), x + 1f, b.toFloat(), fill); x += 3 }
        var y = t
        while (y <= b) { c.drawRect(x0.toFloat(), y.toFloat(), x1.toFloat(), y + 1f, fill); y += 3 }
        box(c, x0, if (dir < 0) t else b - 1, x1, if (dir < 0) t + 1 else b, 0xFFFFFFFF.toInt())
    }

    /** Postes y travesaño: van por delante de los jugadores. */
    fun drawGoalFrames(c: Canvas, p: Proj, ripple: Float) {
        val white = 0xFFFFFFFF.toInt()
        val shade = 0xFFB9C3C8.toInt()
        for (yLine in floatArrayOf(0f, LEN)) {
            val ya = p.sy(yLine)
            val yt = p.sy(yLine, GOAL_TOP)
            if (ya < -4 || yt > p.h) continue
            val xl = p.sx(-GOAL_HALF_W)
            val xr = p.sx(GOAL_HALF_W)
            // Red de atrás, un poco más clara cuando la pelota la sacude.
            if (ripple > .02f) box(c, xl, yt, xr, ya, withAlpha(white, ripple * .25f))
            box(c, xl - 1, yt, xl + 1, ya, white)
            box(c, xr - 1, yt, xr + 1, ya, white)
            box(c, xl - 1, yt, xr + 1, yt + 2, white)
            box(c, xl + 1, yt + 2, xr - 1, yt + 3, shade)
        }
    }

    /** Hora del día, clima, confeti. Va sobre todo lo demás. */
    fun drawOverlay(c: Canvas, p: Proj, clock: Float, excite: Float, spotX: Int, spotY: Int) {
        val w = p.w
        val h = p.h
        when (env.time) {
            TimeOfDay.MEDIODIA -> Unit
            TimeOfDay.TARDE -> box(c, 0, 0, w, h, withAlpha(0xFFFFC070.toInt(), .08f))
            TimeOfDay.ATARDECER -> {
                box(c, 0, 0, w, h, withAlpha(0xFFFF7A2A.toInt(), .17f))
                box(c, 0, 0, w, h, withAlpha(0xFF3A1050.toInt(), .1f))
            }
            TimeOfDay.NOCHE -> spotlight(c, p, spotX, spotY)
        }
        when (env.weather) {
            Weather.NUBLADO -> box(c, 0, 0, w, h, withAlpha(0xFF7A8A99.toInt(), .2f))
            Weather.LLUVIA -> { box(c, 0, 0, w, h, withAlpha(0xFF55657A.toInt(), .26f)); rain(c, w, h, clock, 50, 1f) }
            Weather.TORMENTA -> {
                box(c, 0, 0, w, h, withAlpha(0xFF2A3344.toInt(), .4f))
                rain(c, w, h, clock, 90, 1.4f)
                val t = clock % 7.3f
                if (t < .14f) box(c, 0, 0, w, h, withAlpha(0xFFFFFFFF.toInt(), .5f * (1f - t / .14f)))
            }
            Weather.NIEBLA -> box(c, 0, 0, w, h, withAlpha(0xFFDDE6EA.toInt(), .38f))
            Weather.VIENTO -> wind(c, w, h, clock)
            Weather.SOL -> Unit
        }
        if (excite > .8f) {
            for (i in 0 until 46) {
                val sp = .5f + (i % 3) * .3f
                val x = ((i * 37 + sin(clock * .8f + i) * 6f) % w + w) % w
                val y = ((i * 53 + clock * 70f * sp) % (h + 8f)) - 4f
                fill.color = confetti[i % confetti.size]
                c.drawRect(x, y, x + 2f, y + 2f, fill)
            }
        }
    }

    private fun spotlight(c: Canvas, p: Proj, sx: Int, sy: Int) {
        val k = p.ppm / 10f
        val radii = floatArrayOf(110f, 84f, 62f, 44f, 28f)
        fill.color = withAlpha(0xFF050B28.toInt(), .13f)
        for (r in radii) {
            path.reset()
            path.fillType = Path.FillType.EVEN_ODD
            path.addRect(0f, 0f, p.w.toFloat(), p.h.toFloat(), Path.Direction.CW)
            path.addOval(sx - r * k, sy - r * k * Proj.TILT, sx + r * k, sy + r * k * Proj.TILT, Path.Direction.CW)
            c.drawPath(path, fill)
        }
        box(c, 0, 0, p.w, p.h, withAlpha(0xFF050B28.toInt(), .2f))
    }

    private fun rain(c: Canvas, w: Int, h: Int, t: Float, n: Int, speed: Float) {
        fill.color = withAlpha(0xFFB4D4FF.toInt(), .75f)
        for (i in 0 until min(n, streakX.size)) {
            val x = (((streakX[i] * w) - t * 14f * streakV[i] * speed) % w + w) % w
            val y = ((streakY[i] * h + t * 170f * streakV[i] * speed) % (h + 6f)) - 3f
            c.drawRect(x, y, x + 1f, y + 3f, fill)
            c.drawRect(x - 1f, y + 3f, x, y + 4f, fill)
        }
    }

    private fun wind(c: Canvas, w: Int, h: Int, t: Float) {
        fill.color = withAlpha(0xFFFFFFFF.toInt(), .45f)
        for (i in 0 until 26) {
            val x = ((streakX[i] * w + t * 120f * streakV[i]) % (w + 16f)) - 8f
            val y = streakY[i] * h
            c.drawRect(x, y, x + 6f, y + 1f, fill)
        }
    }

    companion object {
        const val LINE = 0xF2FFFFFF.toInt()
    }
}
