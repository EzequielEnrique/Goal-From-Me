package com.goalfromme.ui.scene

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.goalfromme.scene.SceneEnv
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Las tribunas. Cada tramo de gradas es un plano inclinado con una textura de asientos y público
 * pintada una sola vez y repetida a lo largo; en pantalla se proyecta en perspectiva con una matriz de cuatro
 * puntos, así cada tribuna cuesta un solo dibujo por cuadro aunque tenga miles de personas.
 *
 * Las cuatro tribunas se unen en las esquinas con cortes a 45 grados, como un estadio de verdad.
 */
class Stands(private val env: SceneEnv, private val light: Lighting, seed: Long) {

    /**
     * El borde de una tribuna: dos puntos en el piso (el frente) y cómo se corre cada extremo al alejarse de
     * la cancha. A `o` metros hacia afuera, los extremos están en F + m * o.
     */
    class Frame(
        val fx0: Float, val fy0: Float, val fx1: Float, val fy1: Float,
        val m0x: Float, val m0y: Float, val m1x: Float, val m1y: Float,
    ) {
        fun px(t: Float, o: Float): Float {
            val a = fx0 + m0x * o
            val b = fx1 + m1x * o
            return a + (b - a) * t
        }

        fun py(t: Float, o: Float): Float {
            val a = fy0 + m0y * o
            val b = fy1 + m1y * o
            return a + (b - a) * t
        }

        fun length(o: Float) = hypot((fx1 + m1x * o) - (fx0 + m0x * o), (fy1 + m1y * o) - (fy0 + m0y * o))
        val cx get() = (fx0 + fx1) / 2f
        val cy get() = (fy0 + fy1) / 2f
    }

    /** Un plano de gradas, de la fila de adelante (o0, h0) a la de atrás (o1, h1). */
    class Plane(
        val f: Frame,
        val o0: Float, val h0: Float, val o1: Float, val h1: Float,
        val rows: Int, val tile: Bitmap, val pxPerM: Float,
    ) {
        val avgLen = (f.length(o0) + f.length(o1)) / 2f
    }

    /** Volúmenes macizos (pared de fondo, fascia, techo) extruidos a lo largo de una tribuna. */
    class Block(
        val f: Frame,
        /** (o, z) de las cuatro esquinas de la sección transversal, en orden. */
        val section: FloatArray,
        val color: Int,
        /** 0: detrás de las gradas (pared de fondo); 1: delante (fascia, techo). */
        val layer: Int,
    )

    val tier = env.tier
    val planes = ArrayList<Plane>()
    val blocks = ArrayList<Block>()

    /** Distancia del borde de la cancha a la primera fila, y profundidad y altura totales. */
    val gap: Float = when (tier) { 0 -> 0f; 1 -> 7f; 2 -> 9f; else -> 11f }
    var depth = 0f
        private set
    var height = 0f
        private set
    private val rnd = Random(seed)

    // Las cuatro tribunas, para sombras, torres y figuras.
    private val frames = ArrayList<Frame>()

    /** Figuras individuales de las primeras filas: son las únicas que saltan. */
    var figX = FloatArray(0); private set
    var figY = FloatArray(0); private set
    var figZ = FloatArray(0); private set
    var figCol = IntArray(0); private set
    var figPhase = FloatArray(0); private set
    var figN = 0; private set

    private val bmpPaint = Paint().apply { isFilterBitmap = true; isAntiAlias = false }
    private val matrix = Matrix()
    private val src = FloatArray(8)
    private val dst = FloatArray(8)
    private val rect = RectF()
    private val tmp = FloatArray(2)
    private val shaders = HashMap<Bitmap, BitmapShader>()

    // Va antes del init: armar las tribunas ya necesita los colores.
    private val palette: IntArray = run {
        val home = Col.opaque(env.homePrimary)
        val away = Col.opaque(env.awayPrimary)
        intArrayOf(home, home, home, away, 0xFFE8E8E4.toInt(), 0xFF2B2F36.toInt(), 0xFFD9B03A.toInt(), 0xFFB5322B.toInt(), 0xFF2F6FB8.toInt())
    }

    init {
        if (tier >= 1) buildStands()
    }

    private fun buildStands() {
        val g = gap
        val half = 34f + g
        val rowD = .8f
        data class T(val rows: Int, val rowH: Float, val upperRows: Int, val upperH: Float)
        val t = when (tier) {
            1 -> T(8, .42f, 0, 0f)
            2 -> T(15, .46f, 0, 0f)
            else -> T(24, .50f, 13, .60f)
        }
        // Fondo cercano, fondo lejano, lateral izquierdo, lateral derecho; cada extremo se corre en diagonal.
        frames += Frame(-half, -g, half, -g, -1f, -1f, 1f, -1f)
        frames += Frame(half, 105f + g, -half, 105f + g, 1f, 1f, -1f, 1f)
        frames += Frame(-half, 105f + g, -half, -g, -1f, 1f, -1f, -1f)
        frames += Frame(half, -g, half, 105f + g, 1f, -1f, 1f, 1f)

        // Las texturas son un mosaico que se repite: una para la bandeja baja y otra para la alta.
        val lowerTile = makeTile(t.rows)
        val upperTile = if (t.upperRows > 0) makeTile(t.upperRows) else null

        var topO = 0f
        var topH = 0f
        for (f in frames) {
            var o = 0f
            var h = .5f
            val lowerO1 = o + t.rows * rowD
            val lowerH1 = h + t.rows * t.rowH
            planes += Plane(f, o, h, lowerO1, lowerH1, t.rows, lowerTile.first, lowerTile.second)
            o = lowerO1
            h = lowerH1
            if (upperTile != null) {
                // Pasillo con un frente vertical antes de la segunda bandeja.
                val fasciaTop = h + 3.2f
                blocks += Block(f, floatArrayOf(o, h, o, fasciaTop, o + 3f, fasciaTop, o + 3f, h), 0xFF2A3038.toInt(), 1)
                o += 3f
                h = fasciaTop
                val o2 = o + t.upperRows * rowD
                val h2 = h + t.upperRows * t.upperH
                planes += Plane(f, o, h, o2, h2, t.upperRows, upperTile.first, upperTile.second)
                o = o2
                h = h2
            }
            topO = o
            topH = h
            val wallTop = h + 4.5f
            blocks += Block(f, floatArrayOf(o, h, o, wallTop, o + 1.2f, wallTop, o + 1.2f, h), 0xFF343B45.toInt(), 0)
            if (tier >= 2) {
                // Techo: una losa que sale hacia la cancha.
                val over = if (tier == 2) 5f else 9f
                blocks += Block(
                    f, floatArrayOf(o + 1.2f, wallTop, o + 1.2f, wallTop + .6f, o - over, wallTop - .6f, o - over, wallTop - 1.2f),
                    0xFF1D2128.toInt(), 1,
                )
            }
        }
        depth = topO + 1.2f
        height = topH + 4.5f
        buildFigures()
    }

    /** Una baldosa de público: 28 metros de largo de gradas con asientos y gente, repetible. */
    private fun makeTile(rows: Int): Pair<Bitmap, Float> {
        val tileM = 28f
        val pxPerM = 18f
        val w = (tileM * pxPerM).toInt()
        val rowPx = 24
        val h = rows * rowPx + 2
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setHasMipMap(true)
        paintCrowd(Canvas(bmp), w, h, rows, rowPx, tileM, Random(rnd.nextLong()))
        return bmp to pxPerM
    }

    private fun paintCrowd(c: Canvas, w: Int, h: Int, rows: Int, rowPx: Int, len: Float, r: Random) {
        val p = Paint().apply { isAntiAlias = true }
        val seatBase = if (tier <= 1) 0xFF8F959C.toInt() else 0xFF3B4C6B.toInt()
        c.drawColor(seatBase)
        val fill = (.45f + .5f * env.crowd).coerceIn(.25f, .97f)
        val pxPerM = w / len
        val slot = .55f * pxPerM
        val slots = (w / slot).toInt()
        // Sectores: cada 9 metros cambia el tono dominante, como las hinchadas de verdad.
        val sectorLen = 9f * pxPerM
        val sectors = (w / sectorLen).toInt() + 2
        val sectorTheme = IntArray(sectors) { r.nextInt(4) }
        for (k in rows - 1 downTo 0) {
            val top = h - (k + 1) * rowPx - 1f
            val bottom = top + rowPx
            val shade = .84f + .16f * (k.toFloat() / rows)
            p.color = Col.mul(seatBase, shade)
            c.drawRect(0f, top, w.toFloat(), bottom, p)
            p.color = 0x33000000
            c.drawRect(0f, top, w.toFloat(), top + 3f, p)
            if (k < 3) continue // las primeras filas se dibujan una por una, con movimiento
            for (s in 0 until slots) {
                if (r.nextFloat() > fill) continue
                val cx = (s + .5f) * slot + (r.nextFloat() - .5f) * slot * .3f
                val theme = sectorTheme[(cx / sectorLen).toInt().coerceAtMost(sectors - 1)]
                val bw = slot * .8f
                // Cuerpo: hombros redondeados.
                p.color = shirtFor(theme, r)
                rect.set(cx - bw / 2f, top + rowPx * .34f, cx + bw / 2f, bottom + 2f)
                c.drawRoundRect(rect, bw * .38f, bw * .38f, p)
                // Cabeza y pelo.
                val hy = top + rowPx * .27f
                val hr = slot * .27f
                p.color = skin(r)
                c.drawCircle(cx, hy, hr, p)
                if (r.nextFloat() < .6f) {
                    p.color = hair(r)
                    c.drawArc(cx - hr * 1.05f, hy - hr * 1.05f, cx + hr * 1.05f, hy + hr * 1.05f, 180f, 180f, true, p)
                }
            }
        }
        // Una bandera grande por baldosa en las bandejas altas.
        if (tier >= 2) {
            val bw = 10f * pxPerM
            val bx = r.nextFloat() * (w - bw)
            val by = h * (.25f + r.nextFloat() * .4f)
            p.color = Col.alpha(palette[r.nextInt(3)], .92f)
            c.drawRect(bx, by, bx + bw, by + rowPx * 3.2f, p)
            p.color = 0xCCFFFFFF.toInt()
            c.drawRect(bx, by + rowPx * 1.2f, bx + bw, by + rowPx * 1.9f, p)
        }
    }

    private fun shirtFor(theme: Int, r: Random): Int {
        val home = palette[0]
        val away = palette[3]
        return when (theme) {
            0 -> if (r.nextFloat() < .78f) home else palette[4 + r.nextInt(5)]
            1 -> if (r.nextFloat() < .5f) home else if (r.nextFloat() < .5f) away else palette[4 + r.nextInt(5)]
            2 -> palette[4 + r.nextInt(5)]
            else -> if (r.nextFloat() < .6f) palette[4] else palette[r.nextInt(palette.size)]
        }
    }

    private fun skin(r: Random): Int {
        val i = r.nextInt(5)
        return intArrayOf(0xFFF3CDB0.toInt(), 0xFFE0A982.toInt(), 0xFFC68A62.toInt(), 0xFF8E5B3C.toInt(), 0xFF5E3A27.toInt())[i]
    }

    private fun hair(r: Random): Int {
        val i = r.nextInt(5)
        return intArrayOf(0xFF1B1511.toInt(), 0xFF3B2416.toInt(), 0xFF6E4322.toInt(), 0xFFB98A4A.toInt(), 0xFF2A2A2A.toInt())[i]
    }

    private fun buildFigures() {
        val xs = ArrayList<Float>()
        val ys = ArrayList<Float>()
        val zs = ArrayList<Float>()
        val cs = ArrayList<Int>()
        val fill = (.35f + .6f * env.crowd).coerceIn(.2f, .95f)
        for (pl in planes) {
            // Sólo la bandeja baja: las tres primeras filas.
            if (pl.o0 > 1f) continue
            val rowD = (pl.o1 - pl.o0) / pl.rows
            val rowH = (pl.h1 - pl.h0) / pl.rows
            for (k in 0 until min(3, pl.rows)) {
                val o = pl.o0 + (k + .5f) * rowD
                val len = pl.f.length(o)
                var m = .3f
                while (m < len - .3f) {
                    if (rnd.nextFloat() < fill) {
                        val t = m / len
                        xs += pl.f.px(t, o)
                        ys += pl.f.py(t, o)
                        zs += pl.h0 + (k + .5f) * rowH + .55f
                        cs += shirtFor(rnd.nextInt(4), rnd)
                    }
                    m += .72f + rnd.nextFloat() * .12f
                }
            }
        }
        figN = xs.size
        figX = xs.toFloatArray(); figY = ys.toFloatArray(); figZ = zs.toFloatArray()
        figCol = cs.toIntArray()
        figPhase = FloatArray(figN) { rnd.nextFloat() * 6.28f }
    }

    /** Dibuja un plano con su textura, recortándolo si parte queda detrás de la cámara. */
    fun drawPlane(canvas: Canvas, cam: Camera3D, pl: Plane, dimMul: Int, dimAdd: Int) {
        val near = cam.near + .15f
        val f = pl.f
        // Profundidad lineal a lo largo del tramo, en el borde delantero y en el trasero.
        fun depthAt(t: Float, o: Float, z: Float) = cam.depth(f.px(t, o), f.py(t, o), z)
        val f0 = depthAt(0f, pl.o0, pl.h0) - near
        val f1 = depthAt(1f, pl.o0, pl.h0) - near
        val k0 = depthAt(0f, pl.o1, pl.h1) - near
        val k1 = depthAt(1f, pl.o1, pl.h1) - near
        var t0 = 0f
        var t1 = 1f
        for ((a, b) in arrayOf(f0 to f1, k0 to k1)) {
            if (a < 0f && b < 0f) return
            if (a < 0f) t0 = max(t0, a / (a - b)) else if (b < 0f) t1 = min(t1, a / (a - b))
        }
        t1 = max(t0, t1 - .0005f)
        t0 += .0005f
        if (t1 - t0 < .002f) return
        if (!cam.projectInto(f.px(t0, pl.o1), f.py(t0, pl.o1), pl.h1, tmp, 0)) return
        dst[0] = tmp[0]; dst[1] = tmp[1]
        if (!cam.projectInto(f.px(t1, pl.o1), f.py(t1, pl.o1), pl.h1, tmp, 0)) return
        dst[2] = tmp[0]; dst[3] = tmp[1]
        if (!cam.projectInto(f.px(t1, pl.o0), f.py(t1, pl.o0), pl.h0, tmp, 0)) return
        dst[4] = tmp[0]; dst[5] = tmp[1]
        if (!cam.projectInto(f.px(t0, pl.o0), f.py(t0, pl.o0), pl.h0, tmp, 0)) return
        dst[6] = tmp[0]; dst[7] = tmp[1]
        // La baldosa se repite a lo largo: el ancho virtual es el largo real por la densidad de píxeles.
        val vw = pl.avgLen * pl.pxPerM
        val bh = pl.tile.height.toFloat()
        val sx0 = t0 * vw
        val sx1 = t1 * vw
        src[0] = sx0; src[1] = 0f; src[2] = sx1; src[3] = 0f; src[4] = sx1; src[5] = bh; src[6] = sx0; src[7] = bh
        if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return
        bmpPaint.shader = shaderFor(pl.tile)
        bmpPaint.colorFilter = LightingColorFilter(dimMul, dimAdd)
        canvas.save()
        canvas.concat(matrix)
        canvas.drawRect(sx0, 0f, sx1, bh, bmpPaint)
        canvas.restore()
        bmpPaint.shader = null
    }

    private fun shaderFor(b: Bitmap): BitmapShader = shaders.getOrPut(b) { BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP) }
}
