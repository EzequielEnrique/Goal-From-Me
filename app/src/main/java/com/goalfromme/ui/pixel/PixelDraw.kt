package com.goalfromme.ui.pixel

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as GCanvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.max

private class Layer { var bmp: ImageBitmap? = null; var canvas: GCanvas? = null }

/**
 * Corre un bloque de dibujo normal de Compose sobre una imagen chica (`escala` veces más chica) y la
 * agranda sin suavizar: los círculos y las líneas quedan hechos de píxeles gordos.
 */
@Composable
fun PixelDraw(modifier: Modifier, frame: IntState, escala: Int = 5, block: DrawScope.() -> Unit) {
    val layer = remember { Layer() }
    val scope = remember { CanvasDrawScope() }
    Canvas(modifier) {
        frame.intValue
        val w = max(1, (size.width / escala).toInt())
        val h = max(1, (size.height / escala).toInt())
        var bmp = layer.bmp
        if (bmp == null || bmp.width != w || bmp.height != h) {
            bmp = ImageBitmap(w, h)
            layer.bmp = bmp
            layer.canvas = GCanvas(bmp)
        }
        val canvas = layer.canvas!!
        scope.draw(this, layoutDirection, canvas, Size(w.toFloat(), h.toFloat())) {
            drawRect(androidx.compose.ui.graphics.Color.Transparent, size = size, blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
            block()
        }
        drawImage(
            bmp, IntOffset.Zero.let { androidx.compose.ui.unit.IntOffset(0, 0) }, IntSize(w, h),
            androidx.compose.ui.unit.IntOffset(0, 0), IntSize(size.width.toInt(), size.height.toInt()),
            filterQuality = FilterQuality.None,
        )
    }
}
