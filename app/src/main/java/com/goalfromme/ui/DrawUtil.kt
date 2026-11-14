package com.goalfromme.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope

/*
 * Ayudas de dibujo en coordenadas normalizadas (0..1 del ancho y del alto del lienzo). Las usan los minijuegos, los
 * efectos (Fx) y la capa de gestos (TouchLayer): por eso viven en `ui/`, no en `ui/training/`.
 */

/** Un punto en (0..1, 0..1) convertido a píxeles del lienzo. */
internal fun DrawScope.px(x: Float, y: Float) = Offset(x * size.width, y * size.height)

/** Un rectángulo en coordenadas normalizadas. */
internal fun DrawScope.rectN(c: Color, x: Float, y: Float, w: Float, h: Float) =
    drawRect(c, Offset(x * size.width, y * size.height), Size(w * size.width, h * size.height))

/** Radio en "unidades de alto" convertido a píxeles. */
internal fun DrawScope.rh(r: Float) = r * size.height

/** Colores de acierto y error compartidos por minijuegos, gestos y efectos. */
internal val Bad = Color(0xFFFF5A4F)
internal val Good = Color(0xFFC6FF3D)
