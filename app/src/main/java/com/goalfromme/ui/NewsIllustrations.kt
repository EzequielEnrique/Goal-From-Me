package com.goalfromme.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.goalfromme.engine.WorldNews
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Las ilustraciones del diario en pixel art: escenas de 96×40 píxeles (estadio, oficina, sala de prensa, vestuario…)
 * con jugadores vestidos con los colores del club. Cada tipo de nota tiene varias escenas y la que toca sale de la nota,
 * así dos noticias del mismo tipo no suelen verse iguales.
 *
 * Se pintan una sola vez sobre un arreglo de píxeles y quedan guardadas como imagen: la pantalla solo copia la imagen
 * (antes cada nota eran cientos de rectángulos que se volvían a dibujar en cada cuadro de cualquier animación).
 */
internal object NewsIllustrations {
    const val W = 96
    const val H = 40
    private val cache = LruCache<String, ImageBitmap>(64)

    fun image(kind: String, primary: Int, secondary: Int, seed: Int, rival: Pair<Int, Int>?): ImageBitmap {
        val key = "$kind|$primary|$secondary|$seed|${rival?.first}|${rival?.second}"
        cache.get(key)?.let { return it }
        val bmp = Bitmap.createBitmap(newsPixels(kind, primary, secondary, seed, rival), W, H, Bitmap.Config.ARGB_8888).asImageBitmap()
        cache.put(key, bmp)
        return bmp
    }
}

/** Los píxeles (ARGB) de la escena, sin nada de Android: así también se pueden revisar desde los tests. */
internal fun newsPixels(kind: String, primary: Int, secondary: Int, seed: Int, rival: Pair<Int, Int>? = null): IntArray {
    val px = PixelCanvas(NewsIllustrations.W, NewsIllustrations.H)
    Scenes(px, primary, secondary, seed, rival).paint(kind)
    return px.p
}

// ---------------------------------------------------------------- el lienzo

private fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
private fun ch(c: Int, s: Int) = (c ushr s) and 0xFF

/** Mezcla [a] con [b] ([t] = 0 es todo [a]). */
private fun mix(a: Int, b: Int, t: Float): Int {
    val u = t.coerceIn(0f, 1f)
    fun m(s: Int) = (ch(a, s) + (ch(b, s) - ch(a, s)) * u).roundToInt()
    return argb(255, m(16), m(8), m(0))
}

private fun shade(c: Int, f: Float) = if (f < 0f) mix(c, INK, -f) else mix(c, 0xFFFFFFFF.toInt(), f)
private fun luma(c: Int) = (.3f * ch(c, 16) + .59f * ch(c, 8) + .11f * ch(c, 0)) / 255f

private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

internal class PixelCanvas(val w: Int, val h: Int) {
    val p = IntArray(w * h)

    fun get(x: Int, y: Int) = if (x in 0 until w && y in 0 until h) p[y * w + x] else 0
    fun set(x: Int, y: Int, c: Int) { if (x in 0 until w && y in 0 until h) p[y * w + x] = c }
    fun blend(x: Int, y: Int, c: Int, a: Float) {
        if (x !in 0 until w || y !in 0 until h) return
        val old = p[y * w + x]
        p[y * w + x] = if (old ushr 24 == 0) c else mix(old, c, a)
    }

    fun rect(x: Int, y: Int, rw: Int, rh: Int, c: Int) { for (j in y until y + rh) for (i in x until x + rw) set(i, j, c) }
    fun hline(x0: Int, x1: Int, y: Int, c: Int) { for (i in x0..x1) set(i, y, c) }
    fun vline(x: Int, y0: Int, y1: Int, c: Int) { for (j in y0..y1) set(x, j, c) }

    fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, c: Int) {
        for (y in (cy - ry).toInt() - 1..(cy + ry).toInt() + 1) for (x in (cx - rx).toInt() - 1..(cx + rx).toInt() + 1) {
            val dx = (x + .5f - cx) / rx
            val dy = (y + .5f - cy) / ry
            if (dx * dx + dy * dy <= 1f) set(x, y, c)
        }
    }

    fun ring(cx: Float, cy: Float, rx: Float, ry: Float, c: Int) {
        for (y in (cy - ry).toInt() - 1..(cy + ry).toInt() + 1) for (x in (cx - rx).toInt() - 1..(cx + rx).toInt() + 1) {
            val dx = (x + .5f - cx) / rx
            val dy = (y + .5f - cy) / ry
            val d = dx * dx + dy * dy
            if (d <= 1f && d >= .62f) set(x, y, c)
        }
    }

    /** Un resplandor: aclara alrededor de (cx, cy) hasta el radio [r]. */
    fun glow(cx: Float, cy: Float, r: Float, c: Int, strength: Float) {
        for (y in (cy - r).toInt()..(cy + r).toInt()) for (x in (cx - r).toInt()..(cx + r).toInt()) {
            val d = sqrt((x + .5f - cx) * (x + .5f - cx) + (y + .5f - cy) * (y + .5f - cy)) / r
            if (d < 1f) blend(x, y, c, (1f - d) * (1f - d) * strength)
        }
    }

    fun line(x0: Int, y0: Int, x1: Int, y1: Int, c: Int) {
        var x = x0; var y = y0
        val dx = abs(x1 - x0); val dy = -abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1; val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        while (true) {
            set(x, y, c)
            if (x == x1 && y == y1) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; x += sx }
            if (e2 <= dx) { err += dx; y += sy }
        }
    }

    /** Degradé vertical tramado (como en los juegos de antes): de [top] en y0 a [bottom] en y1. */
    fun gradient(x0: Int, y0: Int, rw: Int, y1: Int, top: Int, bottom: Int, steps: Int = 5) {
        val span = (y1 - y0).coerceAtLeast(1)
        for (y in y0..y1) {
            val t = (y - y0).toFloat() / span * steps
            val lo = t.toInt().coerceAtMost(steps)
            val frac = t - lo
            val a = mix(top, bottom, lo.toFloat() / steps)
            val b = mix(top, bottom, (lo + 1).coerceAtMost(steps).toFloat() / steps)
            for (x in x0 until x0 + rw) set(x, y, if (frac * 16f > BAYER[(y and 3) * 4 + (x and 3)]) b else a)
        }
    }

    /** Copia [src] encima, con su contorno en tinta y opcionalmente agrandado [scale] veces. */
    fun stamp(src: PixelCanvas, ox: Int, oy: Int, outline: Boolean = true, scale: Int = 1) {
        if (outline) for (y in -1..src.h) for (x in -1..src.w) {
            if (src.get(x, y) ushr 24 != 0) continue
            val near = src.get(x - 1, y) ushr 24 != 0 || src.get(x + 1, y) ushr 24 != 0 || src.get(x, y - 1) ushr 24 != 0 || src.get(x, y + 1) ushr 24 != 0
            if (near) rect(ox + x * scale, oy + y * scale, scale, scale, INK)
        }
        for (y in 0 until src.h) for (x in 0 until src.w) {
            val c = src.get(x, y)
            if (c ushr 24 != 0) rect(ox + x * scale, oy + y * scale, scale, scale, c)
        }
    }

    fun sprite(rows: List<String>, x0: Int, y0: Int, pal: (Char) -> Int?) {
        for ((y, row) in rows.withIndex()) for ((x, chr) in row.withIndex()) pal(chr)?.let { set(x0 + x, y0 + y, it) }
    }
}

// ---------------------------------------------------------------- la paleta

private val INK = 0xFF0B0618.toInt()
private val WHITE = 0xFFF6F2E2.toInt()
private val GOLD = 0xFFFFD35A.toInt()
private val GOLD_D = 0xFFC98A1E.toInt()
private val GOLD_L = 0xFFFFF3B0.toInt()
private val SILVER = 0xFFD8DCE6.toInt()
private val SILVER_D = 0xFF8C93A6.toInt()
private val RED = 0xFFD8342C.toInt()
private val GREY = 0xFFA3A8BA.toInt()
private val DARK = 0xFF23202E.toInt()
private val WOOD = 0xFF8C5A2A.toInt()
private val WOOD_D = 0xFF5E3A1A.toInt()
private val GRASS = 0xFF1E7A3A.toInt()
private val GRASS_D = 0xFF176330.toInt()
private val GRASS_L = 0xFF35A04E.toInt()
private val SKINS = intArrayOf(0xFFF1C27D.toInt(), 0xFFE0A370.toInt(), 0xFFC68642.toInt(), 0xFF8D5524.toInt(), 0xFF5C3A1E.toInt())
private val HAIRS = intArrayOf(0xFF1A1110.toInt(), 0xFF4A2A12.toInt(), 0xFF8A5A2A.toInt(), 0xFFE0C068.toInt(), 0xFF2A1A10.toInt())

/** Una camiseta: color, segundo color y el diseño (lisa, a bastones, mangas de otro color o a franjas). */
private data class Kit(val shirt: Int, val second: Int, val shorts: Int, val socks: Int, val pattern: Int) {
    companion object {
        fun of(p: Int, s: Int): Kit {
            // Un club con camiseta casi negra se aclara un poco para que no se pierda contra el contorno.
            val shirt = if (luma(p) < .1f) 0xFF2E2C3A.toInt() else p
            val second = if (abs(luma(s) - luma(shirt)) < .08f) (if (luma(shirt) > .5f) INK else WHITE) else s
            val pattern = ((p xor (s * 31)) ushr 3 and 0x7FFFFFFF) % 4
            return Kit(shirt, second, if (luma(second) > .6f) second else (if (luma(shirt) > .6f) INK else WHITE), second, pattern)
        }

        val KEEPER = Kit(0xFF2EA84A.toInt(), INK, INK, 0xFF2EA84A.toInt(), 0)
        val SUIT = Kit(0xFF2E3440.toInt(), WHITE, 0xFF2E3440.toInt(), 0xFF2E3440.toInt(), 0)
        val MEDIC = Kit(WHITE, RED, WHITE, WHITE, 0)
        val SHADOW = Kit(0xFF3A3550.toInt(), 0xFF3A3550.toInt(), 0xFF3A3550.toInt(), 0xFF3A3550.toInt(), 0)
    }
}

private enum class Pose { STAND, ARMS_UP, LIFT, WAVE, KICK, HOLD, SUIT }

// ---------------------------------------------------------------- las escenas

private class Scenes(val px: PixelCanvas, val p: Int, val s: Int, seed: Int, rival: Pair<Int, Int>?) {
    val r = Random(seed)
    val variant = (seed ushr 1) and 0x7FFFFFFF
    val kit = Kit.of(p, s)
    val rivalKit = rival?.let { Kit.of(it.first, it.second) } ?: Kit.of(
        listOf(0xFFE8E8E8.toInt(), 0xFF2050C0.toInt(), 0xFFC02020.toInt(), 0xFF207A3A.toInt(), 0xFFE0B020.toInt())[r.nextInt(5)],
        listOf(INK, WHITE, 0xFF203060.toInt())[r.nextInt(3)],
    )
    fun skin() = SKINS[r.nextInt(SKINS.size)]
    fun hair() = HAIRS[r.nextInt(HAIRS.size)]
    fun pick(n: Int) = variant % n

    fun paint(kind: String) {
        when (kind) {
            WorldNews.RESULTADO -> when (pick(3)) { 0 -> celebration(); 1 -> shotAtGoal(); else -> scoreboard() }
            WorldNews.LIGA -> when (pick(3)) { 0 -> standings(); 1 -> flagsPanorama(); else -> scoreboard() }
            WorldNews.MERCADO -> when (pick(3)) { 0 -> presentation(); 1 -> signing(); else -> handshake() }
            WorldNews.PRESTAMO -> when (pick(3)) { 0 -> plane(); 1 -> jerseySwap(); else -> traveller() }
            WorldNews.RETIRO -> when (pick(2)) { 0 -> bootsOnNail(); else -> farewell() }
            WorldNews.RUMOR -> when (pick(2)) { 0 -> magnifier(); else -> phone(question = true) }
            WorldNews.CHISME -> when (pick(2)) { 0 -> phone(question = false); else -> paparazzi() }
            WorldNews.TITULO -> when (pick(2)) { 0 -> liftTrophy(); else -> trophyPedestal(GOLD) }
            WorldNews.DIRIGENCIA -> when (pick(2)) { 0 -> office(); else -> boardroom() }
            WorldNews.TU -> when (pick(2)) { 0 -> spotlight(); else -> portrait() }
            "LESION" -> when (pick(2)) { 0 -> stretcher(); else -> xray() }
            "CLASICO" -> derby()
            "CLASICO_GANADO" -> derbyWon()
            "ASCENSO" -> promotion()
            "CLASIFICA" -> trophyPedestal(SILVER)
            else -> when (pick(2)) { 0 -> celebration(); else -> shotAtGoal() }
        }
    }

    // ------------------------------------------------------------ fondos

    fun nightSky(bottom: Int) {
        px.gradient(0, 0, px.w, bottom, 0xFF07061A.toInt(), 0xFF2A1A5A.toInt())
        repeat(14) { px.set(r.nextInt(px.w), r.nextInt((bottom - 3).coerceAtLeast(1)), if (r.nextInt(4) == 0) GOLD_L else 0xFFE9DEFF.toInt()) }
    }

    fun daySky(bottom: Int) {
        px.gradient(0, 0, px.w, bottom, 0xFF2F6BC8.toInt(), 0xFFA6D8F2.toInt())
        repeat(3) {
            val cx = r.nextInt(px.w).toFloat()
            val cy = 3f + r.nextInt((bottom / 2).coerceAtLeast(2))
            px.ellipse(cx, cy, 7f, 2.2f, WHITE)
            px.ellipse(cx + 4f, cy - 1.5f, 4f, 2f, WHITE)
        }
    }

    fun sunsetSky(bottom: Int) {
        px.gradient(0, 0, px.w, bottom, 0xFF2A1A4A.toInt(), 0xFFF08A3A.toInt(), 6)
        px.ellipse(70f, bottom - 2f, 6f, 6f, 0xFFFFD27A.toInt())
        px.glow(70f, bottom - 2f, 16f, 0xFFFFE0A0.toInt(), .5f)
    }

    /** Las tribunas llenas: cada hincha es una cabeza y una remera de los colores de [palette]. */
    fun stands(top: Int, bottom: Int, palette: IntArray, split: Int? = null, other: IntArray? = null) {
        px.rect(0, top, px.w, bottom - top, 0xFF1A1426.toInt())
        var row = 0
        var y = top + 1
        while (y < bottom - 1) {
            var x = (row and 1)
            while (x < px.w) {
                if (r.nextFloat() < .85f) {
                    val pal = if (split != null && other != null && x >= split) other else palette
                    px.set(x, y, SKINS[r.nextInt(SKINS.size)])
                    px.set(x, y + 1, pal[r.nextInt(pal.size)])
                }
                x += 2
            }
            y += 3
            row++
        }
        // El techo de la tribuna, oscuro arriba.
        px.hline(0, px.w - 1, top, INK)
    }

    /** La valla de publicidad: carteles de los colores del club. */
    fun adBoards(y: Int) {
        var x = 0
        var k = 0
        while (x < px.w) {
            val c = if (k % 2 == 0) kit.shirt else shade(kit.second, -.1f)
            px.rect(x, y, 16, 3, c)
            // "Letras" del cartel.
            for (i in 2 until 14 step 2) if (r.nextInt(3) != 0) px.set(x + i, y + 1, if (luma(c) > .55f) INK else WHITE)
            x += 16; k++
        }
        px.hline(0, px.w - 1, y + 3, INK)
    }

    fun pitch(top: Int) {
        var y = top
        var band = 0
        var size = 1
        while (y < px.h) {
            px.rect(0, y, px.w, size, if (band % 2 == 0) GRASS else GRASS_D)
            y += size; band++; size++
        }
        px.hline(0, px.w - 1, top, GRASS_L)
        px.hline(0, px.w - 1, top + 1, WHITE)
    }

    fun floodlight(x: Int, top: Int, bottom: Int) {
        px.vline(x, top + 3, bottom, GREY)
        px.rect(x - 3, top, 7, 3, DARK)
        for (i in -2..2 step 2) px.set(x + i, top + 1, GOLD_L)
        px.glow(x + .5f, top + 1.5f, 12f, GOLD_L, .45f)
    }

    /** Un estadio entero: cielo, tribunas, publicidad y césped. */
    fun stadium(night: Boolean = true, crowd: IntArray = intArrayOf(kit.shirt, kit.second, WHITE, kit.shirt)) {
        if (night) nightSky(14) else daySky(14)
        stands(12, 27, crowd)
        adBoards(27)
        pitch(31)
        if (night) { floodlight(5, 1, 12); floodlight(90, 1, 12) }
    }

    fun goal(x: Int, y: Int, gw: Int, gh: Int) {
        for (j in y + 1 until y + gh) for (i in x + 1 until x + gw) if ((i + j) % 2 == 0) px.blend(i, j, WHITE, .35f)
        px.hline(x, x + gw, y, WHITE)
        px.vline(x, y, y + gh, WHITE)
        px.vline(x + gw, y, y + gh, WHITE)
    }

    fun confetti(n: Int, colors: IntArray = intArrayOf(kit.shirt, kit.second, GOLD, WHITE)) {
        repeat(n) {
            val x = r.nextInt(px.w)
            val y = r.nextInt(30)
            val c = colors[r.nextInt(colors.size)]
            px.set(x, y, c)
            if (r.nextBoolean()) px.set(x + 1, y + 1, c)
        }
    }

    fun firework(cx: Int, cy: Int, c: Int) {
        for (k in 0 until 10) {
            val a = k * Math.PI * 2 / 10
            for (d in 2..6) {
                val x = (cx + cos(a) * d).roundToInt()
                val y = (cy + sin(a) * d * .8).roundToInt()
                if (d == 6) px.set(x, y, WHITE) else if (d % 2 == 0) px.set(x, y, c)
            }
        }
        px.glow(cx + .5f, cy + .5f, 7f, c, .35f)
    }

    fun flash(cx: Int, cy: Int) {
        px.glow(cx + .5f, cy + .5f, 6f, WHITE, .8f)
        px.hline(cx - 3, cx + 3, cy, WHITE)
        px.vline(cx, cy - 3, cy + 3, WHITE)
        px.set(cx, cy, 0xFFFFFFFF.toInt())
    }

    // ------------------------------------------------------------ personas y cosas

    /** Un jugador de 20×32 (con los pies abajo de todo), sin contorno: [put] le agrega el contorno al pegarlo. */
    fun figure(k: Kit, pose: Pose, skin: Int = skin(), hair: Int = hair(), glasses: Boolean = false): PixelCanvas {
        val f = PixelCanvas(20, 32)
        val cx = 10
        val by = 31
        val suit = pose == Pose.SUIT
        val boot = 0xFF2B2B2B.toInt()
        // Piernas.
        if (pose == Pose.KICK) {
            f.rect(cx - 3, by - 8, 2, 4, if (suit) k.shorts else skin)
            f.rect(cx - 3, by - 4, 2, 4, k.socks)
            f.rect(cx - 4, by, 3, 1, boot)
            // La pierna que patea, estirada hacia adelante.
            for (i in 0..5) f.rect(cx + 1 + i, by - 8 + i / 2, 2, 2, if (i < 2) skin else k.socks)
            f.rect(cx + 7, by - 5, 3, 2, boot)
        } else {
            for (lx in intArrayOf(cx - 3, cx + 1)) {
                if (suit) f.rect(lx, by - 8, 2, 8, k.shorts) else {
                    f.rect(lx, by - 8, 2, 3, skin)
                    f.rect(lx, by - 5, 2, 5, k.socks)
                }
                f.rect(lx - (if (lx < cx) 1 else 0), by, 3, 1, if (suit) INK else boot)
            }
        }
        // Pantalón y torso.
        f.rect(cx - 4, by - 10, 8, if (suit) 2 else 3, k.shorts)
        f.rect(cx - 4, by - 18, 8, 8, k.shirt)
        if (suit) {
            f.rect(cx - 1, by - 18, 2, 5, WHITE)
            f.rect(cx - 1, by - 17, 1, 4, p)
        } else when (k.pattern) {
            1 -> for (i in intArrayOf(cx - 3, cx - 1, cx + 1)) f.rect(i, by - 18, 1, 8, k.second)
            3 -> { f.rect(cx - 4, by - 16, 8, 1, k.second); f.rect(cx - 4, by - 13, 8, 1, k.second) }
            else -> f.rect(cx - 1, by - 18, 2, 1, k.second)
        }
        f.rect(cx - 1, by - 19, 2, 1, skin)
        // Cabeza: cara, pelo, ojos.
        f.rect(cx - 3, by - 25, 6, 6, skin)
        f.rect(cx - 3, by - 26, 6, 2, hair)
        f.set(cx - 3, by - 24, hair); f.set(cx + 2, by - 24, hair)
        if (glasses) f.rect(cx - 2, by - 23, 4, 1, INK) else { f.set(cx - 2, by - 22, INK); f.set(cx + 1, by - 22, INK) }
        if (pose == Pose.ARMS_UP || pose == Pose.LIFT) { f.set(cx - 1, by - 20, 0xFF7A1A1A.toInt()); f.set(cx, by - 20, 0xFF7A1A1A.toInt()) }
        // Brazos.
        val sleeve = if (k.pattern == 2) k.second else k.shirt
        fun armDown(x: Int) { f.rect(x, by - 18, 2, 3, sleeve); f.rect(x, by - 15, 2, 4, skin) }
        fun armUp(x: Int, out: Int) { f.rect(x, by - 20, 2, 3, sleeve); f.rect(x + out, by - 26, 2, 6, skin) }
        when (pose) {
            Pose.STAND, Pose.SUIT, Pose.HOLD -> { armDown(cx - 6); armDown(cx + 4) }
            Pose.ARMS_UP -> { armUp(cx - 6, -1); armUp(cx + 4, 1) }
            Pose.LIFT -> { f.rect(cx - 6, by - 20, 2, 3, sleeve); f.rect(cx - 5, by - 29, 2, 9, skin); f.rect(cx + 4, by - 20, 2, 3, sleeve); f.rect(cx + 3, by - 29, 2, 9, skin) }
            Pose.WAVE -> { armDown(cx - 6); armUp(cx + 4, 1) }
            Pose.KICK -> { f.rect(cx - 8, by - 17, 4, 2, sleeve); f.rect(cx - 10, by - 18, 2, 2, skin); f.rect(cx + 4, by - 18, 2, 3, sleeve); f.rect(cx + 5, by - 22, 2, 4, skin) }
        }
        return f
    }

    /** Pega a [f] con los pies en (cx, feet). */
    fun put(f: PixelCanvas, cx: Int, feet: Int, scale: Int = 1) = px.stamp(f, cx - 10 * scale, feet - 31 * scale, scale = scale)

    fun ball(cx: Int, cy: Int) {
        val b = PixelCanvas(7, 7)
        b.ellipse(3.5f, 3.5f, 3.5f, 3.5f, WHITE)
        b.rect(3, 2, 1, 3, INK); b.rect(2, 3, 3, 1, INK)
        b.set(1, 1, INK); b.set(5, 5, INK); b.set(5, 1, INK); b.set(1, 5, INK)
        px.stamp(b, cx - 3, cy - 3)
    }

    /** Copa grande: [metal] dorado o plateado. Los pies de la copa en (cx, bottom). */
    fun trophy(cx: Int, bottom: Int, metal: Int = GOLD) {
        val t = PixelCanvas(19, 22)
        val dark = if (metal == GOLD) GOLD_D else SILVER_D
        val light = if (metal == GOLD) GOLD_L else WHITE
        t.ellipse(9.5f, 4f, 7f, 7f, metal)
        t.rect(0, 0, 19, 4, 0)
        for (y in 0 until 4) for (x in 0 until 19) t.set(x, y, 0)
        t.rect(3, 3, 13, 2, metal)
        t.rect(3, 3, 13, 1, light)
        t.ring(3f, 7f, 3f, 3.5f, metal); t.ring(16f, 7f, 3f, 3.5f, metal)
        t.rect(8, 11, 3, 4, dark)
        t.rect(6, 15, 7, 2, metal)
        t.rect(4, 17, 11, 5, kit.shirt)
        t.rect(4, 17, 11, 1, dark)
        t.rect(6, 19, 7, 1, light)
        for (y in 4..9) t.set(6, y, light)
        t.set(12, 6, light)
        px.stamp(t, cx - 9, bottom - 21)
    }

    /** Una camiseta suelta (para mostrarla o cambiarla), de 14×12 con escala [scale]. */
    fun jersey(k: Kit, x: Int, y: Int, scale: Int = 1) {
        val j = PixelCanvas(14, 12)
        j.rect(3, 0, 8, 12, k.shirt)
        j.rect(0, 1, 3, 4, if (k.pattern == 2) k.second else k.shirt)
        j.rect(11, 1, 3, 4, if (k.pattern == 2) k.second else k.shirt)
        when (k.pattern) {
            1 -> for (i in intArrayOf(4, 6, 8)) j.rect(i, 1, 1, 11, k.second)
            3 -> { j.rect(3, 4, 8, 1, k.second); j.rect(3, 7, 8, 1, k.second) }
        }
        j.rect(5, 0, 4, 1, 0)
        j.set(6, 1, k.second); j.set(7, 1, k.second)
        // El número.
        val n = if (luma(k.shirt) > .55f) INK else WHITE
        j.rect(6, 4, 1, 4, n); j.rect(5, 5, 1, 1, n); j.rect(5, 8, 3, 1, n)
        px.stamp(j, x, y, scale = scale)
    }

    private val DIGITS = listOf("111101101101111", "010110010010111", "111001111100111", "111001111001111", "101101111001001", "111100111001111", "111100111101111", "111001010010010", "111101111101111", "111101111001111")

    fun digit(d: Int, x: Int, y: Int, c: Int) {
        val g = DIGITS[d.coerceIn(0, 9)]
        for (i in 0 until 15) if (g[i] == '1') px.set(x + i % 3, y + i / 3, c)
    }

    // ------------------------------------------------------------ resultados y liga

    fun celebration() {
        stadium(night = r.nextBoolean())
        goal(66, 18, 24, 14)
        ball(80, 29)
        put(figure(kit, Pose.ARMS_UP), 34, 38)
        put(figure(kit, Pose.WAVE), 52, 37)
        confetti(18)
    }

    fun shotAtGoal() {
        stadium(night = r.nextBoolean())
        goal(60, 17, 30, 15)
        put(figure(Kit.KEEPER, Pose.ARMS_UP), 76, 33)
        put(figure(kit, Pose.KICK), 24, 38)
        // La pelota volando con su estela.
        for (i in 0..8) px.blend(36 + i * 2, 33 - i, WHITE, .2f + i * .06f)
        ball(56, 25)
    }

    fun scoreboard() {
        stadium(night = true)
        px.rect(26, 1, 44, 21, DARK)
        px.rect(27, 2, 42, 19, 0xFF110E1C.toInt())
        px.hline(26, 69, 1, GREY); px.hline(26, 69, 21, GREY)
        px.vline(36, 22, 26, GREY); px.vline(59, 22, 26, GREY)
        // Los dos equipos, sus colores y el reloj del partido.
        px.rect(30, 4, 14, 3, kit.shirt); px.rect(30, 7, 14, 1, kit.second)
        px.rect(52, 4, 14, 3, rivalKit.shirt); px.rect(52, 7, 14, 1, rivalKit.second)
        val amber = 0xFFFFB02A.toInt()
        digit(9, 39, 12, amber); digit(0, 43, 12, amber)
        px.set(47, 13, amber); px.set(47, 15, amber)
        digit(0, 49, 12, amber); digit(0, 53, 12, amber)
        px.glow(48f, 12f, 22f, amber, .12f)
        put(figure(kit, Pose.STAND), 20, 38)
        put(figure(rivalKit, Pose.STAND), 76, 38)
        ball(48, 35)
    }

    fun standings() {
        px.gradient(0, 0, px.w, px.h - 1, 0xFF0E1A3A.toInt(), 0xFF1E3A7A.toInt())
        px.rect(18, 2, 60, 36, DARK)
        px.rect(19, 3, 58, 34, 0xFF14112A.toInt())
        val me = 1 + r.nextInt(3)
        for (i in 0 until 5) {
            val y = 6 + i * 6
            val mine = i == me
            if (mine) px.rect(19, y - 1, 58, 5, shade(kit.shirt, -.35f))
            digit(i + 1, 22, y, if (mine) GOLD else WHITE)
            val c = if (mine) kit.shirt else listOf(0xFFC02020.toInt(), 0xFF2050C0.toInt(), 0xFFE8E8E8.toInt(), 0xFFE0B020.toInt(), 0xFF207A3A.toInt(), 0xFF7A2AA0.toInt())[(i + variant) % 6]
            px.rect(28, y, 4, 3, c)
            px.rect(28, y + 2, 4, 1, if (mine) kit.second else shade(c, -.3f))
            px.rect(34, y + 1, 24 - i * 2, 1, if (mine) WHITE else GREY)
            digit((9 - i) % 10, 66, y, if (mine) GOLD else WHITE)
            digit((7 + i * 3) % 10, 70, y, if (mine) GOLD else WHITE)
        }
        trophy(9, 37, SILVER)
        ball(87, 34)
    }

    fun flagsPanorama() {
        if (r.nextBoolean()) sunsetSky(13) else daySky(13)
        stands(11, 27, intArrayOf(kit.shirt, kit.second, kit.shirt, WHITE))
        adBoards(27)
        pitch(31)
        // Banderas que flamean en la tribuna.
        for (x in intArrayOf(12, 34, 58, 80)) {
            val fy = 5 + r.nextInt(4)
            px.vline(x, fy, fy + 10, GREY)
            for (i in 0 until 9) {
                val wave = if ((i / 2) % 2 == 0) 0 else 1
                px.rect(x + 1 + i, fy + wave, 1, 3, kit.shirt)
                px.rect(x + 1 + i, fy + 3 + wave, 1, 2, kit.second)
            }
        }
        ball(48, 35)
    }

    // ------------------------------------------------------------ mercado

    fun pressWall() {
        px.rect(0, 0, px.w, 31, 0xFFEDE6D4.toInt())
        for (y in 0 until 31 step 8) for (x in 0 until px.w step 12) {
            val off = if ((y / 8) % 2 == 0) 0 else 6
            px.rect(x + off + 2, y + 2, 7, 4, if ((x / 12 + y / 8) % 2 == 0) kit.shirt else shade(kit.second, -.05f))
            px.rect(x + off + 4, y + 3, 3, 2, if ((x / 12 + y / 8) % 2 == 0) kit.second else kit.shirt)
        }
        px.rect(0, 31, px.w, 9, 0xFF3A2A3A.toInt())
        px.hline(0, px.w - 1, 31, INK)
    }

    fun presentation() {
        pressWall()
        put(figure(kit, Pose.HOLD), 48, 38)
        jersey(kit, 41, 18)
        px.rect(39, 22, 2, 2, SKINS[1]); px.rect(55, 22, 2, 2, SKINS[1])
        put(figure(Kit.SUIT, Pose.SUIT), 24, 38)
        repeat(3) { flash(6 + r.nextInt(14), 4 + r.nextInt(14)) }
        flash(84, 8)
    }

    fun officeWall() {
        px.gradient(0, 0, px.w, 30, 0xFF4A2E1E.toInt(), 0xFF7A4A2A.toInt())
        // La ventana con la ciudad.
        px.rect(6, 4, 26, 18, INK)
        px.gradient(7, 5, 24, 20, 0xFF1A2A5A.toInt(), 0xFF6A8AD0.toInt())
        for (b in 0 until 6) {
            val bh = 4 + r.nextInt(9)
            val bx = 7 + b * 4
            px.rect(bx, 21 - bh, 3, bh, 0xFF22223A.toInt())
            for (yy in 22 - bh until 21 step 2) if (r.nextBoolean()) px.set(bx + 1, yy, GOLD_L)
        }
        px.vline(19, 5, 20, INK)
    }

    fun signing() {
        officeWall()
        // El escudo del club en la pared.
        px.rect(64, 4, 16, 18, INK)
        px.rect(65, 5, 14, 14, kit.shirt)
        px.rect(65, 9, 14, 3, kit.second)
        px.ellipse(72f, 18f, 7f, 4f, kit.shirt)
        // El escritorio con el contrato y la lapicera.
        px.rect(0, 28, px.w, 12, WOOD)
        px.hline(0, px.w - 1, 28, shade(WOOD, .2f))
        px.rect(0, 37, px.w, 3, WOOD_D)
        px.rect(30, 26, 26, 11, WHITE)
        for (y in 28..33 step 2) px.hline(33, 52 - (y % 3) * 3, y, GREY)
        px.line(38, 35, 42, 33, 0xFF203080.toInt()); px.line(42, 33, 45, 35, 0xFF203080.toInt()); px.line(45, 35, 49, 33, 0xFF203080.toInt())
        px.line(56, 34, 66, 25, GOLD); px.line(57, 34, 67, 25, GOLD_D); px.set(55, 35, INK)
        // Las manos que firman.
        px.rect(50, 32, 4, 3, SKINS[1]); px.rect(46, 34, 4, 2, kit.shirt)
    }

    fun handshake() {
        pressWall()
        put(figure(Kit.SUIT, Pose.SUIT), 36, 38)
        put(figure(kit, Pose.STAND), 58, 38)
        // Las dos manos que se dan.
        px.rect(41, 23, 6, 2, Kit.SUIT.shirt); px.rect(47, 23, 3, 2, SKINS[0])
        px.rect(50, 23, 3, 2, SKINS[2]); px.rect(53, 23, 2, 2, kit.shirt)
        flash(14, 8); flash(82, 12)
    }

    // ------------------------------------------------------------ préstamos

    fun plane() {
        daySky(39)
        // Estela punteada.
        for (x in 2 until 30 step 3) px.set(x, 27 - x / 6, WHITE)
        val pl = PixelCanvas(44, 16)
        pl.ellipse(22f, 9f, 20f, 3.6f, WHITE)
        pl.rect(36, 1, 5, 8, kit.shirt)
        pl.rect(37, 3, 3, 2, kit.second)
        pl.ellipse(20f, 12f, 6f, 2f, 0xFFC8CCD8.toInt())
        for (x in 8 until 34 step 3) pl.set(x, 8, 0xFF3A5A9A.toInt())
        pl.rect(2, 7, 3, 2, 0xFF3A5A9A.toInt())
        pl.rect(4, 11, 34, 1, kit.shirt)
        px.stamp(pl, 30, 10)
        jersey(kit, 78, 28)
    }

    fun jerseySwap() {
        stadium(night = true)
        jersey(kit, 6, 12, scale = 2)
        jersey(rivalKit, 62, 12, scale = 2)
        val a = PixelCanvas(20, 9)
        a.rect(0, 3, 13, 3, GOLD)
        for (i in 0..4) a.rect(13 + i, i, 1, 9 - i * 2, GOLD)
        a.rect(0, 3, 13, 1, GOLD_L)
        px.stamp(a, 38, 18)
    }

    fun traveller() {
        sunsetSky(30)
        px.rect(0, 30, px.w, 10, 0xFF4A4A5A.toInt())
        for (x in 0 until px.w step 10) px.rect(x, 34, 6, 1, WHITE)
        put(figure(kit, Pose.STAND), 40, 38)
        // La valija.
        px.rect(48, 28, 9, 9, INK); px.rect(49, 29, 7, 7, kit.shirt); px.rect(49, 32, 7, 1, kit.second)
        px.rect(51, 26, 3, 2, INK)
        // Un avión chiquito que se va.
        px.ellipse(78f, 8f, 6f, 1.5f, WHITE); px.rect(82, 5, 2, 3, kit.shirt)
    }

    // ------------------------------------------------------------ retiro

    fun bootsOnNail() {
        px.gradient(0, 0, px.w, px.h - 1, 0xFF3A2416.toInt(), 0xFF22140C.toInt())
        for (x in 0 until px.w step 12) px.vline(x, 0, px.h - 1, 0xFF1A0E08.toInt())
        // Un foco que ilumina los botines colgados.
        for (y in 0 until px.h) {
            val half = 4 + y / 2
            for (x in 48 - half..48 + half) px.blend(x, y, GOLD_L, .12f)
        }
        px.rect(47, 4, 3, 2, GREY)
        px.line(48, 5, 40, 16, WHITE); px.line(48, 5, 56, 16, WHITE)
        for (bx in intArrayOf(32, 52)) {
            val b = PixelCanvas(14, 12)
            b.rect(3, 0, 6, 7, kit.shirt)
            b.rect(3, 6, 11, 4, kit.shirt)
            b.rect(3, 9, 11, 1, kit.second)
            b.rect(4, 1, 1, 5, kit.second)
            for (i in 0..2) b.set(5 + i * 2, 11, GREY)
            px.stamp(b, bx, 16)
        }
    }

    fun farewell() {
        sunsetSky(14)
        stands(12, 27, intArrayOf(kit.shirt, kit.second, WHITE))
        adBoards(27)
        pitch(31)
        put(figure(kit, Pose.WAVE), 48, 38)
        confetti(10, intArrayOf(WHITE, GOLD))
    }

    // ------------------------------------------------------------ rumores y chismes

    fun magnifier() {
        px.gradient(0, 0, px.w, px.h - 1, 0xFF1A0A3A.toInt(), 0xFF4A2A7C.toInt())
        put(figure(Kit.SHADOW, Pose.STAND, skin = 0xFF3A3550.toInt(), hair = 0xFF2A2540.toInt()), 34, 38)
        // La lupa que descubre de qué club es.
        px.ellipse(56f, 18f, 10f, 10f, shade(kit.shirt, -.2f))
        jersey(kit, 49, 12)
        px.ring(56f, 18f, 11f, 11f, GREY)
        px.ring(56f, 18f, 10f, 10f, WHITE)
        px.line(64, 26, 72, 34, WOOD); px.line(65, 26, 73, 34, WOOD_D); px.line(64, 27, 72, 35, WOOD)
        // Signos de pregunta.
        for ((qx, qy) in listOf(80 to 6, 14 to 8)) {
            px.sprite(listOf(".YYY.", "Y...Y", "...Y.", "..Y..", ".....", "..Y.."), qx, qy) { if (it == 'Y') GOLD else null }
        }
    }

    fun phone(question: Boolean) {
        px.gradient(0, 0, px.w, px.h - 1, if (question) 0xFF2A1158.toInt() else 0xFF5A1473.toInt(), if (question) 0xFF5A3A9C.toInt() else 0xFFC0306A.toInt())
        // El teléfono.
        px.rect(34, 2, 28, 37, INK)
        px.rect(36, 5, 24, 30, 0xFFEDEAF5.toInt())
        px.rect(44, 3, 8, 1, DARK)
        // Burbujas de chat.
        px.rect(38, 7, 14, 5, kit.shirt); px.set(38, 12, kit.shirt)
        for (x in 40 until 50 step 2) px.set(x, 9, if (luma(kit.shirt) > .55f) INK else WHITE)
        px.rect(44, 14, 14, 5, 0xFFC8C4D8.toInt()); px.set(57, 19, 0xFFC8C4D8.toInt())
        for (x in 46 until 56 step 2) px.set(x, 16, DARK)
        if (question) {
            px.rect(38, 21, 10, 9, kit.shirt)
            val q = if (luma(kit.shirt) > .55f) INK else WHITE
            px.sprite(listOf(".WWW.", "W...W", "...W.", "..W..", ".....", "..W.."), 40, 22) { if (it == 'W') q else null }
        } else {
            jersey(kit, 38, 21)
            for ((hx, hy) in listOf(70 to 8, 78 to 18, 18 to 12, 24 to 26)) {
                px.sprite(listOf(".R.R.", "RRRRR", "RRRRR", ".RRR.", "..R.."), hx, hy) { if (it == 'R') 0xFFFF5A8A.toInt() else null }
            }
        }
        px.rect(44, 36, 8, 2, DARK)
    }

    fun paparazzi() {
        nightSky(30)
        px.rect(0, 26, px.w, 14, 0xFF24202E.toInt())
        px.hline(0, px.w - 1, 26, GREY)
        // Un auto de lujo atrás.
        px.rect(56, 22, 34, 8, kit.shirt); px.rect(62, 17, 20, 6, kit.shirt); px.rect(64, 18, 16, 4, 0xFF6A8AD0.toInt())
        px.ellipse(62f, 30f, 3f, 3f, INK); px.ellipse(84f, 30f, 3f, 3f, INK)
        put(figure(kit, Pose.STAND, glasses = true), 44, 38)
        for ((cx, cy) in listOf(8 to 20, 20 to 12, 86 to 10)) {
            px.rect(cx - 3, cy, 7, 5, INK); px.rect(cx - 1, cy + 1, 3, 3, GREY)
            flash(cx, cy - 3)
        }
    }

    // ------------------------------------------------------------ títulos

    fun liftTrophy() {
        stadium(night = true)
        put(figure(kit, Pose.LIFT), 48, 40)
        px.sprite(NewsSprites.TROPHY, 41, -1) { c ->
            when (c) { 'K' -> INK; 'Y' -> GOLD; 'W' -> GOLD_L; 'P' -> kit.shirt; else -> null }
        }
        firework(16, 6, kit.shirt)
        firework(80, 5, GOLD)
        confetti(30)
    }

    fun trophyPedestal(metal: Int) {
        nightSky(39)
        // Haz de luz desde arriba.
        for (y in 0 until px.h) {
            val half = 6 + y / 3
            for (x in 48 - half..48 + half) px.blend(x, y, GOLD_L, .10f)
        }
        px.rect(34, 32, 28, 8, DARK)
        px.rect(34, 32, 28, 1, GREY)
        px.rect(38, 35, 20, 2, kit.shirt)
        trophy(48, 32, metal)
        if (metal == SILVER) {
            // Las estrellas de la copa continental.
            for ((sx, sy) in listOf(20 to 8, 28 to 4, 68 to 4, 76 to 8, 24 to 16, 72 to 16)) {
                px.sprite(listOf("..Y..", ".YYY.", "YYYYY", ".Y.Y."), sx - 2, sy) { if (it == 'Y') GOLD else null }
            }
        } else {
            firework(18, 8, kit.shirt)
            firework(78, 9, kit.second)
            confetti(16)
        }
    }

    // ------------------------------------------------------------ dirigencia

    fun office() {
        officeWall()
        // El gráfico de las cuentas en la pared.
        px.rect(56, 3, 34, 20, WHITE)
        px.rect(56, 3, 34, 1, GREY)
        val down = r.nextBoolean()
        var y = if (down) 7 else 19
        var x = 59
        while (x < 86) {
            val ny = (y + (if (down) 1 else -1) * r.nextInt(0, 4)).coerceIn(6, 20)
            px.line(x, y, x + 4, ny, if (down) RED else 0xFF2E9A4A.toInt())
            x += 4; y = ny
        }
        put(figure(Kit.SUIT, Pose.SUIT, hair = GREY), 42, 38)
        px.rect(0, 30, px.w, 10, WOOD)
        px.hline(0, px.w - 1, 30, shade(WOOD, .2f))
        // El maletín sobre la mesa.
        px.rect(66, 25, 14, 6, INK); px.rect(67, 26, 12, 4, WOOD_D); px.rect(71, 23, 4, 2, INK); px.set(73, 27, GOLD)
    }

    fun boardroom() {
        px.gradient(0, 0, px.w, 28, 0xFF3A1010.toInt(), 0xFF7A2222.toInt())
        // Un cuadro con el escudo.
        px.rect(40, 2, 16, 14, GOLD_D); px.rect(42, 4, 12, 10, kit.shirt); px.rect(42, 8, 12, 2, kit.second)
        for (x in intArrayOf(20, 48, 76)) put(figure(Kit.SUIT, Pose.SUIT, hair = if (x == 48) GREY else hair()), x, 38)
        // La mesa larga, por delante.
        px.rect(0, 28, px.w, 12, WOOD_D)
        px.rect(0, 28, px.w, 2, WOOD)
        px.rect(30, 25, 9, 4, WHITE); px.rect(58, 25, 9, 4, WHITE)
        px.rect(62, 31, 1, 1, GOLD)
    }

    // ------------------------------------------------------------ lo tuyo

    fun spotlight() {
        px.rect(0, 0, px.w, px.h, 0xFF0A0812.toInt())
        for (y in 0 until px.h) {
            val half = 4 + y / 2
            for (x in 48 - half..48 + half) px.blend(x, y, GOLD_L, .16f)
        }
        px.ellipse(48f, 37f, 16f, 3f, 0xFF3A3420.toInt())
        put(figure(kit, Pose.ARMS_UP), 48, 38)
        repeat(4) { flash(6 + r.nextInt(22), 6 + r.nextInt(26)) }
        repeat(3) { flash(70 + r.nextInt(22), 6 + r.nextInt(26)) }
    }

    fun portrait() {
        stadium(night = r.nextBoolean())
        // El jugador de cerca (agrandado), con la tribuna atrás.
        val f = figure(kit, Pose.STAND)
        px.stamp(f, 48 - 20, -6, scale = 2)
        repeat(2) { flash(10 + r.nextInt(10), 6 + r.nextInt(10)) }
    }

    // ------------------------------------------------------------ lesiones

    fun stretcher() {
        stadium(night = false)
        // La camilla con el jugador acostado.
        px.rect(30, 30, 36, 3, WHITE); px.rect(30, 33, 36, 1, GREY)
        px.vline(33, 33, 37, GREY); px.vline(62, 33, 37, GREY)
        px.rect(26, 31, 4, 1, GREY); px.rect(66, 31, 4, 1, GREY)
        val lyingSkin = skin()
        px.rect(34, 26, 6, 5, lyingSkin); px.rect(34, 25, 6, 2, hair())
        px.rect(40, 26, 12, 5, kit.shirt); px.rect(52, 27, 4, 4, kit.shorts); px.rect(56, 27, 4, 3, lyingSkin); px.rect(60, 27, 4, 3, kit.socks)
        put(figure(Kit.MEDIC, Pose.STAND), 20, 38)
        put(figure(Kit.MEDIC, Pose.STAND), 76, 38)
        // La cruz roja.
        px.rect(44, 16, 9, 9, WHITE); px.rect(47, 17, 3, 7, RED); px.rect(45, 19, 7, 3, RED)
    }

    fun xray() {
        px.rect(0, 0, px.w, px.h, 0xFF06142A.toInt())
        // La placa: los huesos de la rodilla.
        px.rect(22, 2, 52, 36, 0xFF0C2448.toInt())
        px.rect(22, 2, 52, 1, GREY); px.rect(22, 37, 52, 1, GREY)
        val bone = 0xFFD8E8F8.toInt()
        px.rect(44, 3, 7, 14, bone); px.ellipse(47.5f, 17f, 7f, 3.5f, bone)
        px.ellipse(47.5f, 23f, 6.5f, 3f, bone); px.rect(45, 23, 6, 14, bone)
        px.rect(53, 25, 2, 12, bone)
        px.ellipse(56f, 20f, 2.2f, 2.2f, bone)
        // La marca roja de la lesión.
        px.ring(48f, 20f, 9f, 6f, RED)
        px.glow(48f, 20f, 9f, RED, .2f)
        px.rect(78, 6, 12, 12, WHITE); px.rect(82, 7, 4, 10, RED); px.rect(79, 10, 10, 4, RED)
        jersey(kit, 4, 24)
    }

    // ------------------------------------------------------------ clásicos y ascensos

    fun derby() {
        nightSky(14)
        stands(12, 27, intArrayOf(kit.shirt, kit.second, kit.shirt), split = 48, other = intArrayOf(rivalKit.shirt, rivalKit.second, rivalKit.shirt))
        adBoards(27)
        pitch(31)
        floodlight(5, 1, 12); floodlight(90, 1, 12)
        put(figure(kit, Pose.STAND), 34, 38)
        put(figure(rivalKit, Pose.STAND), 62, 38)
        // El rayo en el medio.
        val bolt = listOf("....YYY", "...YYY.", "..YYY..", ".YYYYYY", "...YYY.", "..YYY..", ".YY....", "YY.....")
        px.sprite(bolt, 45, 12) { if (it == 'Y') GOLD else null }
        px.glow(48f, 16f, 10f, GOLD_L, .3f)
    }

    fun derbyWon() {
        stadium(night = true)
        put(figure(kit, Pose.ARMS_UP), 30, 38)
        put(figure(kit, Pose.ARMS_UP), 56, 38)
        firework(14, 6, kit.shirt); firework(82, 5, kit.second); firework(48, 3, GOLD)
        confetti(26)
    }

    fun promotion() {
        daySky(30)
        pitch(31)
        val a = PixelCanvas(22, 28)
        for (i in 0 until 11) a.rect(10 - i, i, 2 + i * 2, 1, kit.shirt)
        a.rect(6, 11, 10, 17, kit.shirt)
        a.rect(10, 1, 2, 26, shade(kit.shirt, .3f))
        a.rect(6, 18, 10, 2, kit.second)
        px.stamp(a, 60, 4)
        put(figure(kit, Pose.ARMS_UP), 32, 38)
        firework(14, 8, GOLD); firework(88, 6, kit.second)
        confetti(14)
    }
}
