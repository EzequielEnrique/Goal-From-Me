package com.goalfromme.ui

import android.graphics.Bitmap
import android.graphics.Canvas as NCanvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import com.goalfromme.model.Appearance
import com.goalfromme.scene.Actor
import com.goalfromme.scene.ActorSpec
import com.goalfromme.scene.PitchState
import com.goalfromme.scene.Pose
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.Side
import com.goalfromme.scene.TimeOfDay
import com.goalfromme.scene.Weather
import com.goalfromme.ui.pixel.PixelCam
import com.goalfromme.ui.pixel.PixelSprites
import com.goalfromme.ui.pixel.PixelStage
import com.goalfromme.ui.pixel.Proj
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * El arte de los minijuegos de entrenamiento: el jugador que creaste (con su pelo, su piel, sus botines y la camiseta de su club),
 * compañeros y rivales con las mismas poses que en las jugadas del partido, y escenarios reales (cancha, arco con tribuna,
 * pista de atletismo, gimnasio y pizarra táctica) en vez de círculos de colores. Los jugadores y el césped salen del mismo
 * motor del partido (PixelSprites y PixelStage); los escenarios fijos se pintan una vez en un bitmap y después solo se copian.
 */

/** Hacia dónde mira un jugador, en radianes: (cos, sin) apunta a +x, +y (y crece hacia abajo en la pantalla). */
internal object Facing {
    const val DOWN = 1.5707964f
    const val UP = -1.5707964f
    const val RIGHT = 0f
    const val LEFT = 3.1415927f
}

/** Quién es el que se dibuja: define la camiseta (tuya, de un compañero, del rival o del arquero) y el aspecto. */
internal enum class Who { ME, MATE, RIVAL, KEEPER }

/** El arte que están usando los juegos ahora mismo (lo pone [TrainingGame]; los dibujos lo leen). */
internal var miniArt: MiniArt? = null

internal class MiniArt(look: Appearance, primary: Long, secondary: Long, seed: Long) {
    private val env = SceneEnv(
        weather = Weather.SOL, time = TimeOfDay.TARDE, pitch = PitchState.IMPECABLE, tier = 3, crowd = 1f, windX = 0f,
        myPrimary = primary, mySecondary = secondary, rivalPrimary = 0xFFD03030, rivalSecondary = 0xFFFFFFFF,
        homePrimary = primary, awayPrimary = 0xFFD03030, stadium = "",
    )
    private val sprites = PixelSprites(env, look).also { it.showMarker = false }
    private val stage = PixelStage(env, seed)
    private val proj = Proj()
    private val cam = PixelCam()
    private val actors = HashMap<Int, Actor>()
    private val one = ArrayList<Actor>(1)
    private val cache = HashMap<String, Bitmap>()
    private val blit = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val pen = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }

    /** Segundos de juego: anima las zancadas. */
    var clock = 0f
        private set

    fun tick(dt: Float) { clock += dt }

    // ------------------------------------------------------------------ jugadores

    /**
     * Dibuja a un jugador con los pies en [feet] y [height] píxeles de alto. [key] distingue a cada jugador (así conserva su
     * cara y su zancada de un cuadro al otro). [air] es la altura del salto en metros.
     */
    fun athlete(
        scope: DrawScope, key: Int, who: Who, feet: Offset, height: Float, heading: Float, pose: Pose, poseT: Float,
        moving: Boolean, lift: Float, looks: Int, pace: Float, diveDir: Float,
    ) {
        val side = when (who) { Who.ME -> Side.ME; Who.MATE -> Side.MATE; Who.RIVAL -> Side.RIVAL; Who.KEEPER -> Side.KEEPER }
        val a = actors.getOrPut(who.ordinal * 1000 + key) {
            Actor(ActorSpec(side, "", "", (key % 98) + 1, 70f, 0f, 0f, looks = looks))
        }
        a.x = 0f; a.y = 0f
        a.heading = heading
        a.aimHeading = Float.NaN
        a.pose = pose
        a.poseT = poseT
        a.diveDir = diveDir
        val sp = if (moving) 3.2f * pace else 0f
        a.vx = cos(heading) * sp
        a.vy = sin(heading) * sp
        a.stride = clock * 2.7f * pace + key * .37f
        // La altura de pantalla del dibujo es ~20,5 "unidades"; el motor del partido las escala con los píxeles por metro.
        val unit = height / 20.5f
        proj.ppm = unit * 10.5f * 1.8f / a.height
        a.z = lift / proj.ppm
        proj.ox = feet.x.roundToInt()
        proj.oy = feet.y.roundToInt()
        proj.w = scope.size.width.toInt()
        proj.h = scope.size.height.toInt()
        one.clear()
        one += a
        sprites.drawEntities(scope.drawContext.canvas.nativeCanvas, proj, one, null, clock)
    }

    // ------------------------------------------------------------------ escenarios

    /** El césped del partido (con sus franjas, líneas y arcos) visto desde arriba: centro [cx], [cy] en metros y [ppm] píxeles por metro. */
    fun ground(scope: DrawScope, cx: Float, cy: Float, ppm: Float) {
        cam.x = cx; cam.y = cy; cam.ppm = ppm; cam.shx = 0f; cam.shy = 0f
        proj.set(cam, scope.size.width.toInt(), scope.size.height.toInt())
        val nc = scope.drawContext.canvas.nativeCanvas
        stage.drawGround(nc, proj, clock, 0f)
    }

    /** Postes, travesaño y red del arco del partido (van por delante de los jugadores). */
    fun goalFrames(scope: DrawScope) {
        stage.drawGoalFrames(scope.drawContext.canvas.nativeCanvas, proj, 0f)
    }

    /** Pinta un escenario fijo una sola vez (por tamaño) y después solo lo copia. */
    fun cached(scope: DrawScope, key: String, paint: (NCanvas, Int, Int) -> Unit) {
        val w = scope.size.width.toInt().coerceAtLeast(1)
        val h = scope.size.height.toInt().coerceAtLeast(1)
        val k = "$key:$w:$h"
        if (cache.size > 14 && !cache.containsKey(k)) cache.clear()
        val bmp = cache.getOrPut(k) { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { paint(NCanvas(it), w, h) } }
        scope.drawContext.canvas.nativeCanvas.drawBitmap(bmp, 0f, 0f, blit)
    }

    private fun box(c: NCanvas, x0: Float, y0: Float, x1: Float, y1: Float, color: Int) {
        pen.color = color
        c.drawRect(x0, y0, x1, y1, pen)
    }

    /** Público: gente de 3 píxeles (cabeza y camiseta de colores) en filas, más oscura cuanto más lejos. */
    private fun crowd(c: NCanvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        val shirts = intArrayOf(0xFFD8453B.toInt(), 0xFFF2F2F2.toInt(), 0xFF2F6FD8.toInt(), 0xFFFFC030.toInt(), 0xFF7A4BD8.toInt(), 0xFF3BB36B.toInt(), 0xFF9AA3B2.toInt())
        val skins = intArrayOf(0xFFE3B58E.toInt(), 0xFFC98F63.toInt(), 0xFF8D5B3A.toInt(), 0xFFF2CFAE.toInt())
        val rows = max(1, ((y1 - y0) / 4f).toInt())
        var row = 0
        var y = y0
        while (y < y1 - 2f) {
            var col = 0
            var x = x0
            val dim = .55f * (1f - row.toFloat() / rows)
            while (x < x1) {
                val hsh = (col * 73856093) xor (row * 19349663) xor 0x5bd1e995
                if ((hsh ushr 4) % 9 != 0) {
                    val shirt = shirts[((hsh ushr 9) and 0xFFFF) % shirts.size]
                    val skin = skins[((hsh ushr 20) and 0xFF) % skins.size]
                    box(c, x, y, x + 3f, y + 4f, com.goalfromme.ui.pixel.mix(shirt, 0xFF0A0F1C.toInt(), dim))
                    box(c, x + 1f, y, x + 2f, y + 1f, com.goalfromme.ui.pixel.mix(skin, 0xFF0A0F1C.toInt(), dim))
                }
                x += 3f; col++
            }
            y += 4f; row++
        }
    }

    /** Vallas publicitarias de colores. */
    private fun boards(c: NCanvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        val colors = intArrayOf(0xFFD8453B.toInt(), 0xFFF2F2F2.toInt(), 0xFF2F6FD8.toInt(), 0xFFFFC030.toInt())
        var x = x0
        var i = 0
        val seg = max(14f, (x1 - x0) / 9f)
        while (x < x1) {
            box(c, x, y0, min(x + seg, x1), y1, 0xFF1D2A3A.toInt())
            box(c, x + 1f, y0 + 1f, min(x + seg, x1) - 1f, y1 - 1f, colors[i % colors.size])
            box(c, x + seg * .25f, (y0 + y1) / 2f - 1f, min(x + seg * .75f, x1), (y0 + y1) / 2f, 0x55101820)
            x += seg; i++
        }
    }

    // ---- el arco visto desde atrás del que patea

    fun goalView(scope: DrawScope, gx: Float, gy: Float, gw: Float, gh: Float) {
        cached(scope, "goal:$gx:$gy:$gw:$gh") { c, w, h -> paintGoal(c, w, h, gx, gy, gw, gh) }
    }

    private fun paintGoal(c: NCanvas, w: Int, h: Int, gx: Float, gy: Float, gw: Float, gh: Float) {
        val wf = w.toFloat(); val hf = h.toFloat()
        val lineY = (gy + gh) * hf
        val gl = gx * wf; val gr = (gx + gw) * wf; val gt = gy * hf
        box(c, 0f, 0f, wf, lineY, 0xFF0F1626.toInt())
        val boardBottom = lineY - hf * .02f
        val boardTop = boardBottom - max(4f, hf * .035f)
        crowd(c, 0f, 2f, wf, boardTop)
        boards(c, 0f, boardTop, wf, boardBottom)
        // Pasto de atrás de la línea y cancha con franjas que se abren hacia el que patea.
        box(c, 0f, boardBottom, wf, lineY, 0xFF23703A.toInt())
        val bands = 8
        for (i in 0 until bands) {
            val y0 = lineY + (hf - lineY) * (i.toFloat() / bands).pow(1.8f)
            val y1 = lineY + (hf - lineY) * ((i + 1f) / bands).pow(1.8f)
            box(c, 0f, y0, wf, y1 + 1f, if (i % 2 == 0) 0xFF38A652.toInt() else 0xFF2A8B43.toInt())
        }
        // Líneas: de gol, del área chica y del área grande, con el punto penal.
        val white = 0xE6FFFFFF.toInt()
        val lw = max(1f, wf / 150f)
        fun y(k: Float) = lineY + (hf - lineY) * k
        box(c, 0f, lineY, wf, lineY + lw, white)
        val y6 = y(.27f); val y16 = y(.83f)
        box(c, gl - gw * .5f, y6, gr + gw * .5f, y6 + lw, white)
        box(c, gl - gw * .5f, lineY, gl - gw * .5f + lw, y6, white)
        box(c, gr + gw * .5f - lw, lineY, gr + gw * .5f, y6, white)
        box(c, gl - gw * 1.15f, y16, gr + gw * 1.15f, y16 + lw, white)
        box(c, gl - gw * 1.15f, lineY, gl - gw * 1.15f + lw, y16, white)
        box(c, gr + gw * 1.15f - lw, lineY, gr + gw * 1.15f, y16, white)
        box(c, wf / 2f - lw, y(.55f) - lw, wf / 2f + lw * 2f, y(.55f) + lw, white)
        // La red: fondo oscuro cuadriculado con el travesaño y los postes por delante.
        box(c, gl, gt, gr, lineY, 0xAA07120E.toInt())
        pen.color = 0x66FFFFFF
        var x = gl
        while (x <= gr) { c.drawRect(x, gt, x + 1f, lineY, pen); x += 4f }
        var yy = gt
        while (yy <= lineY) { c.drawRect(gl, yy, gr, yy + 1f, pen); yy += 4f }
        val post = max(2f, wf * .013f)
        box(c, gl - post, gt - post, gr + post, gt + post * .4f, 0xFFFFFFFF.toInt())
        box(c, gl - post, gt - post, gl, lineY, 0xFFFFFFFF.toInt())
        box(c, gr, gt - post, gr + post, lineY, 0xFFFFFFFF.toInt())
        box(c, gl - post, gt + post * .4f, gr + post, gt + post * .8f, 0xFFB9C3C8.toInt())
    }

    // ---- pista de atletismo vista de costado (vallas, arranques)

    fun trackSide(scope: DrawScope, footY: Float) {
        cached(scope, "track:$footY") { c, w, h ->
            val wf = w.toFloat(); val hf = h.toFloat()
            val trackTop = footY * hf - hf * .05f
            val boardBottom = trackTop - hf * .09f
            val boardTop = boardBottom - max(4f, hf * .04f)
            box(c, 0f, 0f, wf, boardTop, 0xFF0F1626.toInt())
            crowd(c, 0f, 2f, wf, boardTop)
            boards(c, 0f, boardTop, wf, boardBottom)
            // Césped del centro de la pista, con franjas.
            var i = 0
            var x = 0f
            while (x < wf) { box(c, x, boardBottom, x + 22f, trackTop, if (i % 2 == 0) 0xFF38A652.toInt() else 0xFF2A8B43.toInt()); x += 22f; i++ }
            // Pista: tartán con las calles pintadas.
            box(c, 0f, trackTop, wf, hf, 0xFFB4532A.toInt())
            box(c, 0f, trackTop, wf, trackTop + 2f, 0xFFFFFFFF.toInt())
            val lanes = 3
            for (l in 1..lanes) {
                val y = trackTop + (hf - trackTop) * l / (lanes + 1f)
                box(c, 0f, y, wf, y + 1.5f, 0xCCFFFFFF.toInt())
            }
            box(c, 0f, hf - 3f, wf, hf, 0xFF8E3F1F.toInt())
        }
    }

    // ---- pista vista desde atrás (velocidad)

    fun trackBack(scope: DrawScope) {
        cached(scope, "trackBack") { c, w, h ->
            val wf = w.toFloat(); val hf = h.toFloat()
            box(c, 0f, 0f, wf, hf, 0xFF2A8B43.toInt())
            var i = 0
            var y = 0f
            while (y < hf) { box(c, 0f, y, wf, y + hf * .12f, if (i % 2 == 0) 0xFF38A652.toInt() else 0xFF2A8B43.toInt()); y += hf * .12f; i++ }
            box(c, wf * .12f, 0f, wf * .88f, hf, 0xFFB4532A.toInt())
            box(c, wf * .12f - 2f, 0f, wf * .12f, hf, 0xFFFFFFFF.toInt())
            box(c, wf * .88f, 0f, wf * .88f + 2f, hf, 0xFFFFFFFF.toInt())
            for (l in 1..3) { val x = wf * (.12f + .76f * l / 4f); box(c, x, 0f, x + 1.5f, hf, 0xCCFFFFFF.toInt()) }
        }
    }

    // ---- gimnasio

    fun gym(scope: DrawScope) {
        cached(scope, "gym") { c, w, h ->
            val wf = w.toFloat(); val hf = h.toFloat()
            val floor = hf * .58f
            box(c, 0f, 0f, wf, floor, 0xFF1C2535.toInt())
            // Ladrillos de la pared.
            var row = 0
            var y = 0f
            while (y < floor) {
                var x = if (row % 2 == 0) 0f else -8f
                while (x < wf) { box(c, x + 7f, y, x + 8f, y + 5f, 0xFF161E2C.toInt()); x += 16f }
                box(c, 0f, y + 5f, wf, y + 6f, 0xFF161E2C.toInt())
                y += 6f; row++
            }
            // Ventanal y espejo.
            box(c, wf * .06f, hf * .08f, wf * .34f, hf * .30f, 0xFF0B1220.toInt())
            box(c, wf * .06f + 2f, hf * .08f + 2f, wf * .34f - 2f, hf * .30f - 2f, 0xFF3D6EA8.toInt())
            box(c, wf * .06f + 2f, hf * .08f + 2f, wf * .34f - 2f, hf * .13f, 0xFF6FA0D6.toInt())
            box(c, wf * .20f, hf * .08f, wf * .20f + 2f, hf * .30f, 0xFF0B1220.toInt())
            box(c, wf * .60f, hf * .10f, wf * .94f, hf * .34f, 0xFF0B1220.toInt())
            box(c, wf * .60f + 2f, hf * .10f + 2f, wf * .94f - 2f, hf * .34f - 2f, 0xFF4A5A70.toInt())
            box(c, wf * .64f, hf * .12f, wf * .68f, hf * .32f, 0x44FFFFFF)
            // Piso de goma con la línea amarilla y el zócalo.
            box(c, 0f, floor, wf, hf, 0xFF2B2F36.toInt())
            box(c, 0f, floor, wf, floor + 3f, 0xFF10131A.toInt())
            var xx = 0f
            while (xx < wf) { box(c, xx, floor + 3f, xx + 1f, hf, 0xFF23272E.toInt()); xx += 14f }
            box(c, 0f, hf * .94f, wf, hf * .94f + 2f, 0xFFE9B949.toInt())
            // Rack con pesas a la izquierda y discos a la derecha.
            box(c, wf * .03f, hf * .30f, wf * .05f, floor + hf * .03f, 0xFF4A515C.toInt())
            box(c, wf * .13f, hf * .30f, wf * .15f, floor + hf * .03f, 0xFF4A515C.toInt())
            box(c, wf * .03f, hf * .30f, wf * .15f, hf * .30f + 3f, 0xFF5E6672.toInt())
            box(c, wf * .02f, hf * .43f, wf * .16f, hf * .43f + 2f, 0xFF9AA3B2.toInt())
            for (k in 0..2) { val dx = wf * (.84f + k * .035f); box(c, dx, floor - hf * (.05f + k * .01f), dx + wf * .03f, floor + hf * .06f, if (k == 1) 0xFFB5493F.toInt() else 0xFF343A44.toInt()) }
            box(c, wf * .90f, floor + hf * .07f, wf * .93f, floor + hf * .12f, 0xFF3B4250.toInt())
            box(c, wf * .905f, floor + hf * .055f, wf * .925f, floor + hf * .07f, 0xFF3B4250.toInt())
        }
    }

    // ---- pizarra táctica (video y táctica)

    fun board(scope: DrawScope) {
        cached(scope, "board") { c, w, h ->
            val wf = w.toFloat(); val hf = h.toFloat()
            box(c, 0f, 0f, wf, hf, 0xFF0C1B2B.toInt())
            // Marco de madera y el pizarrón verde.
            box(c, wf * .02f, hf * .02f, wf * .98f, hf * .98f, 0xFF6B4423.toInt())
            box(c, wf * .02f + 3f, hf * .02f + 3f, wf * .98f - 3f, hf * .98f - 3f, 0xFF123A27.toInt())
            val chalk = 0xB3E8F2E8.toInt()
            val lw = max(1f, wf / 140f)
            val x0 = wf * .06f; val x1 = wf * .94f; val y0 = hf * .06f; val y1 = hf * .94f
            box(c, x0, y0, x1, y0 + lw, chalk); box(c, x0, y1 - lw, x1, y1, chalk)
            box(c, x0, y0, x0 + lw, y1, chalk); box(c, x1 - lw, y0, x1, y1, chalk)
            box(c, x0, (y0 + y1) / 2f, x1, (y0 + y1) / 2f + lw, chalk)
            // Círculo central y áreas.
            val cx = (x0 + x1) / 2f; val cy = (y0 + y1) / 2f; val r = wf * .12f
            var a = 0
            while (a < 360) {
                val px = cx + cos(Math.toRadians(a.toDouble())).toFloat() * r
                val py = cy + sin(Math.toRadians(a.toDouble())).toFloat() * r * .8f
                box(c, px, py, px + lw, py + lw, chalk); a += 4
            }
            for (side in 0..1) {
                val yy = if (side == 0) y0 else y1
                val dir = if (side == 0) 1f else -1f
                val bw = (x1 - x0) * .5f; val bh = (y1 - y0) * .16f
                val bx = cx - bw / 2f
                box(c, bx, min(yy, yy + dir * bh), bx + lw, max(yy, yy + dir * bh), chalk)
                box(c, bx + bw - lw, min(yy, yy + dir * bh), bx + bw, max(yy, yy + dir * bh), chalk)
                box(c, bx, yy + dir * bh - (if (dir < 0) 0f else lw), bx + bw, yy + dir * bh + (if (dir < 0) lw else 0f), chalk)
            }
            // Un poco de tiza borrada.
            box(c, wf * .1f, hf * .2f, wf * .26f, hf * .205f, 0x22FFFFFF)
            box(c, wf * .7f, hf * .78f, wf * .9f, hf * .785f, 0x22FFFFFF)
        }
    }
}

// ====================================================================== dibujo desde los juegos

/** Dibuja a un jugador con los pies en [feet]. */
internal fun DrawScope.athlete(
    key: Int,
    who: Who,
    feet: Offset,
    height: Float = size.width * .15f,
    heading: Float = Facing.DOWN,
    pose: Pose = Pose.IDLE,
    poseT: Float = 0f,
    moving: Boolean = false,
    lift: Float = 0f,
    looks: Int = key,
    pace: Float = 1f,
    diveDir: Float = 0f,
    ring: Color? = null,
) {
    if (ring != null) {
        val rw = height * .42f
        drawOval(ring.copy(alpha = .30f), Offset(feet.x - rw, feet.y - rw * .34f), Size(rw * 2f, rw * .68f))
        drawOval(ring, Offset(feet.x - rw, feet.y - rw * .34f), Size(rw * 2f, rw * .68f), style = Stroke(1.5f))
    }
    miniArt?.athlete(this, key, who, feet, height, heading, pose, poseT, moving, lift, looks, pace, diveDir)
}

/** Una flechita que apunta hacia abajo (para señalar al jugador que hay que tocar). */
internal fun DrawScope.caret(x: Float, topY: Float, color: Color) {
    val px = x.roundToInt().toFloat()
    val y = topY.roundToInt().toFloat()
    drawRect(Color(0xFF05100E), Offset(px - 4f, y), Size(9f, 3f))
    drawRect(Color(0xFF05100E), Offset(px - 3f, y + 3f), Size(7f, 3f))
    drawRect(Color(0xFF05100E), Offset(px - 1f, y + 6f), Size(3f, 2f))
    drawRect(color, Offset(px - 3f, y + 1f), Size(7f, 1f))
    drawRect(color, Offset(px - 2f, y + 3f), Size(5f, 2f))
    drawRect(color, Offset(px, y + 5f), Size(1f, 2f))
}

/** La pelota de los minijuegos: la misma de las jugadas (blanca con parche oscuro y una sombrita). [r] es el medio ancho en píxeles. */
internal fun DrawScope.pixelBall(c: Offset, r: Float, spin: Float = 0f, shadow: Boolean = true) {
    val s = max(3f, (r * 2f).roundToInt().toFloat())
    val x0 = (c.x - s / 2f).roundToInt().toFloat()
    val y0 = (c.y - s / 2f).roundToInt().toFloat()
    if (shadow) drawRect(Color(0x55000000), Offset(x0, y0 + s), Size(s, max(1f, s * .25f)))
    val ink = Color(0xFF1B1B22)
    drawRect(ink, Offset(x0 - 1f, y0), Size(s + 2f, s))
    drawRect(ink, Offset(x0, y0 - 1f), Size(s, s + 2f))
    drawRect(Color.White, Offset(x0, y0), Size(s, s))
    val q = ((spin * 1.6f).toInt() % 4 + 4) % 4
    val px = x0 + if (q == 1 || q == 2) s - 2f else 0f
    val py = y0 + if (q >= 2) s - 2f else 0f
    drawRect(Color(0xFF2A2A33), Offset(px, py), Size(2f, 2f))
}

/** Un cono de entrenamiento (naranja con franja blanca) con la base en [base]. [h] es el alto en píxeles. */
internal fun DrawScope.cone(base: Offset, h: Float, fallen: Boolean = false) {
    val bx = base.x.roundToInt().toFloat()
    val by = base.y.roundToInt().toFloat()
    val body = if (fallen) Color(0xFF8F6A45) else Color(0xFFFF8A1F)
    val dark = if (fallen) Color(0xFF6B4D30) else Color(0xFFD9650E)
    val hh = max(5f, h)
    drawRect(Color(0x55000000), Offset(bx - hh * .45f, by - 1f), Size(hh * .9f, 2f))
    drawRect(dark, Offset(bx - hh * .42f, by - hh * .12f), Size(hh * .84f, hh * .12f))
    val rows = (hh * .88f).roundToInt()
    for (i in 0 until rows) {
        val k = i.toFloat() / rows
        val w = max(1f, hh * .66f * (1f - k) + 1f)
        val y = by - hh * .12f - 1f - i
        drawRect(if (i % 6 in 2..3) Color(0xFFF2F2F2) else body, Offset(bx - w / 2f, y), Size(w, 1f))
    }
}

/** Césped en franjas que se mueve hacia abajo ([offset] en píxeles): para los juegos que avanzan. */
internal fun DrawScope.grassScroll(offset: Float, bands: Float = .16f) {
    val bh = size.height * bands
    val period = bh * 2f
    var i = -2
    var y = ((offset % period) + period) % period - period
    while (y < size.height) {
        drawRect(if (i % 2 == 0) Color(0xFF38A652) else Color(0xFF2A8B43), Offset(0f, y), Size(size.width, bh + 1f))
        y += bh; i++
    }
}

/** El césped del partido visto desde arriba. */
internal fun DrawScope.pitchGround(cx: Float, cy: Float, ppm: Float) {
    val art = miniArt
    if (art == null) drawRect(Color(0xFF2A8B43)) else art.ground(this, cx, cy, ppm)
}

internal fun DrawScope.goalView(gx: Float, gy: Float, gw: Float, gh: Float) {
    val art = miniArt
    if (art == null) drawRect(Color(0xFF2A8B43)) else art.goalView(this, gx, gy, gw, gh)
}

internal fun DrawScope.trackSideView(footY: Float) {
    val art = miniArt
    if (art == null) drawRect(Color(0xFFB4532A)) else art.trackSide(this, footY)
}

internal fun DrawScope.trackBackView() {
    val art = miniArt
    if (art == null) drawRect(Color(0xFFB4532A)) else art.trackBack(this)
}

internal fun DrawScope.gymView() {
    val art = miniArt
    if (art == null) drawRect(Color(0xFF1C2535)) else art.gym(this)
}

internal fun DrawScope.boardView() {
    val art = miniArt
    if (art == null) drawRect(Color(0xFF123A27)) else art.board(this)
}
