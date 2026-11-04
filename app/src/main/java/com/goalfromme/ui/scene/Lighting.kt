package com.goalfromme.ui.scene

import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.TimeOfDay
import com.goalfromme.scene.Weather
import kotlin.math.hypot
import kotlin.math.sqrt

/** Manipulación de colores ARGB en enteros: sin objetos, para usar en cada cuadro. */
object Col {
    fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
    fun r(c: Int) = (c shr 16) and 255
    fun g(c: Int) = (c shr 8) and 255
    fun b(c: Int) = c and 255
    fun a(c: Int) = (c ushr 24) and 255

    fun mul(c: Int, k: Float): Int = mul(c, k, k, k)

    fun mul(c: Int, kr: Float, kg: Float, kb: Float): Int {
        val r = (r(c) * kr).toInt().coerceIn(0, 255)
        val g = (g(c) * kg).toInt().coerceIn(0, 255)
        val b = (b(c) * kb).toInt().coerceIn(0, 255)
        return (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
    }

    fun mix(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (r(c1) + (r(c2) - r(c1)) * k).toInt()
        val g = (g(c1) + (g(c2) - g(c1)) * k).toInt()
        val b = (b(c1) + (b(c2) - b(c1)) * k).toInt()
        val a = (a(c1) + (a(c2) - a(c1)) * k).toInt()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun alpha(c: Int, a: Float): Int = (c and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24)

    fun opaque(c: Long): Int = (c.toInt()) or 0xFF000000.toInt()

    /** Luminancia aproximada, 0..1. */
    fun luma(c: Int) = (r(c) * .299f + g(c) * .587f + b(c) * .114f) / 255f
}

/**
 * La luz de la jugada según la hora y el clima. Una sola fuente principal (sol o reflectores) más ambiente:
 * alcanza para que jugadores y pelota se vean con volumen sin simular nada caro.
 */
class Lighting(env: SceneEnv) {
    /** Hacia dónde está la luz (vector unitario desde la escena hacia la fuente). */
    val lx: Float
    val ly: Float
    val lz: Float
    /** Brillo de la zona iluminada y de la zona en sombra, multiplican el color base. */
    val gain: Float
    val ambient: Float
    /** Tono de la luz (se multiplica al color). */
    val tr: Float
    val tg: Float
    val tb: Float
    /** Opacidad de las sombras en el piso (el cielo cubierto las suaviza). */
    val shadowAlpha: Float
    /** Largo de la sombra respecto de la altura del objeto. */
    val shadowLen: Float
    /** Dirección de la sombra en el piso, unitaria. */
    val shadowDx: Float
    val shadowDy: Float
    val isNight = env.time == TimeOfDay.NOCHE

    init {
        var x: Float; var y: Float; var z: Float
        var g: Float; var amb: Float
        var r: Float; var gg: Float; var b: Float
        var sa: Float; var sl: Float
        when (env.time) {
            TimeOfDay.MEDIODIA -> { x = -.35f; y = .40f; z = .85f; g = 1.0f; amb = .70f; r = 1f; gg = 1f; b = .98f; sa = .30f; sl = .55f }
            TimeOfDay.TARDE -> { x = -.65f; y = .30f; z = .70f; g = .98f; amb = .66f; r = 1f; gg = .96f; b = .88f; sa = .30f; sl = 1.0f }
            TimeOfDay.ATARDECER -> { x = -.90f; y = .15f; z = .40f; g = .92f; amb = .56f; r = 1f; gg = .78f; b = .62f; sa = .26f; sl = 2.4f }
            TimeOfDay.NOCHE -> { x = -.20f; y = .20f; z = .95f; g = .95f; amb = .58f; r = .82f; gg = .88f; b = 1f; sa = .30f; sl = .45f }
        }
        when (env.weather) {
            Weather.NUBLADO, Weather.NIEBLA -> { g *= .86f; amb += .12f; sa *= .45f }
            Weather.LLUVIA -> { g *= .82f; amb += .12f; sa *= .35f }
            Weather.TORMENTA -> { g *= .74f; amb += .14f; sa *= .25f }
            else -> Unit
        }
        val l = sqrt(x * x + y * y + z * z)
        lx = x / l; ly = y / l; lz = z / l
        gain = g
        ambient = amb.coerceAtMost(.95f)
        tr = r; tg = gg; tb = b
        shadowAlpha = sa
        shadowLen = sl
        val h = hypot(lx, ly).coerceAtLeast(1e-4f)
        shadowDx = -lx / h
        shadowDy = -ly / h
    }

    /** Color ya iluminado, para la zona que mira a la luz. */
    fun lit(c: Int): Int = Col.mul(c, gain * tr, gain * tg, gain * tb)

    /** Color de la zona en sombra del mismo material. */
    fun shaded(c: Int): Int = Col.mul(c, gain * ambient * tr, gain * ambient * tg, gain * ambient * tb)

    /** Brillo suave del lado de la luz. */
    fun highlight(c: Int): Int {
        val base = lit(c)
        return Col.mix(base, if (isNight) 0xFFDDE8FF.toInt() else 0xFFFFF4E0.toInt(), .20f)
    }
}
