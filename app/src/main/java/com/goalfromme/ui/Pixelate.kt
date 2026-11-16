package com.goalfromme.ui

import android.graphics.Bitmap
import coil3.size.Size
import coil3.transform.Transformation
import kotlin.math.roundToInt

/**
 * Pasa una foto a pixel art: la achica a [cols] píxeles de ancho (promediando colores) y reduce cada canal a [levels]
 * tonos, como una consola vieja. Devuelve la imagen chica; quien la dibuja la agranda sin suavizar
 * (`FilterQuality.None`) para que los píxeles queden cuadrados.
 */
class Pixelate(private val cols: Int, private val levels: Int = 6) : Transformation() {
    override val cacheKey: String = "pixelate-$cols-$levels"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val src = if (input.config == Bitmap.Config.HARDWARE) input.copy(Bitmap.Config.ARGB_8888, false) else input
        val w = cols.coerceIn(1, src.width)
        val h = (src.height * w / src.width.toFloat()).roundToInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(src, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val step = 255f / (levels - 1)
        fun q(v: Int) = ((v / step).roundToInt() * step).roundToInt().coerceIn(0, 255)
        for (i in px.indices) {
            val c = px[i]
            px[i] = (0xFF shl 24) or (q(c shr 16 and 0xFF) shl 16) or (q(c shr 8 and 0xFF) shl 8) or q(c and 0xFF)
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}
