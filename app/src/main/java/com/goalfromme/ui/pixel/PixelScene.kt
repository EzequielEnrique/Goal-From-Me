package com.goalfromme.ui.pixel

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.goalfromme.model.Appearance
import com.goalfromme.scene.Actor
import com.goalfromme.scene.Ball
import com.goalfromme.scene.CamShot
import com.goalfromme.scene.HoldInteraction
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.SceneSim
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Dirige la cámara cenital: planos que cambian con la jugada, con cortes y acercamientos. */
class PixelCameraRig {
    val cam = PixelCam()
    private var lastShot: CamShot? = null
    private var shotFromX = 0f
    private var shotFromY = 0f
    private var primed = false

    /** Tamaño del bitmap donde se dibuja (lo actualiza [PixelScene.render]): para encuadrar dos puntos a la vez. */
    var viewW = 180f
    var viewH = 390f

    fun update(sim: SceneSim, dt: Float) {
        val b = sim.ball
        val shot = sim.camShot
        val cut = shot != lastShot && (shot == CamShot.BEHIND_GOAL || shot == CamShot.REPLAY || shot == CamShot.CELEBRATE)
        if (shot != lastShot && (shot == CamShot.SHOT_BEHIND || shot == CamShot.BEHIND_GOAL)) {
            shotFromX = b.x
            shotFromY = b.y
        }
        lastShot = shot
        var tx = b.x * .85f
        var ty = b.y - 3f + (b.vy * .18f).coerceIn(-5f, 5f)
        var ppm = 15f
        var speed = 5.5f
        when (shot) {
            CamShot.WIDE -> {
                val t = (sim.clock / 2.3f).coerceIn(0f, 1f)
                val k = t * t * (3 - 2 * t)
                ppm = lerp(10f, 15f, k)
                ty = b.y - lerp(9f, 3f, k)
                speed = 40f
            }
            CamShot.FOLLOW, CamShot.SIDE -> {
                if (b.y < 26f) {
                    val k = (1f - b.y / 26f).coerceIn(0f, 1f)
                    ty = lerp(ty, 3f, k * .8f)
                    ppm = lerp(15f, 16.5f, k)
                }
            }
            CamShot.SHOT_BEHIND -> {
                tx = lerp(shotFromX, b.x, .5f) * .7f
                ty = max(lerp(shotFromY, b.y, .6f) - 3f, 3f)
                ppm = 16f
                speed = 6f
            }
            CamShot.BEHIND_GOAL -> {
                tx = b.x * .8f
                ty = 3.5f
                ppm = 20f
                speed = 7f
            }
            CamShot.CELEBRATE -> {
                val hero = if (sim.result?.scorerMate != null) (sim.mates.firstOrNull { it.spec.short == sim.result?.scorerMate } ?: sim.me) else sim.me
                tx = hero.x
                ty = hero.y - 1.5f
                ppm = 24f + sin(sim.camShotAge * 2.4f) * 1f
                speed = 4f
            }
            CamShot.REPLAY -> {
                ty = b.y - 3f
                ppm = 17f
                speed = 6f
            }
        }
        // Mientras se carga la fuerza de un pase, entran en cuadro la pelota y el compañero que lo va a recibir.
        val pt = sim.passTarget
        if (pt != null && sim.ask is HoldInteraction) {
            tx = (b.x + pt.x) / 2f
            ty = (b.y + pt.y) / 2f - 1f
            val fitW = viewW * .7f / max(abs(b.x - pt.x), 1f)
            val fitH = viewH * .5f / (max(abs(b.y - pt.y), 1f) * Proj.TILT)
            ppm = minOf(ppm, fitW, fitH).coerceAtLeast(6f)
            speed = 6f
        }
        val c = cam
        val k = if (cut || !primed) 1f else min(1f, dt * speed)
        primed = true
        c.x += (tx - c.x) * k
        c.y += (ty - c.y) * k
        c.ppm += (ppm - c.ppm) * min(1f, k * 1.2f)
        val sk = sim.shake * sim.shake
        c.shx = sin(sim.clock * 61f) * 2.2f * sk
        c.shy = sin(sim.clock * 47f + 1f) * 2.2f * sk
    }
}

/** Todo lo necesario para dibujar una jugada en el bitmap chico. */
class PixelScene(env: SceneEnv, look: Appearance, seed: Long) {
    val stage = PixelStage(env, seed)
    val sprites = PixelSprites(env, look)
    val rig = PixelCameraRig()
    val proj = Proj()

    fun render(c: Canvas, w: Int, h: Int, sim: SceneSim) {
        rig.viewW = w.toFloat()
        rig.viewH = h.toFloat()
        proj.set(rig.cam, w, h)
        stage.drawGround(c, proj, sim.clock, sim.crowdExcite)
        sprites.drawEntities(c, proj, sim.everyone, sim.ball, sim.clock)
        stage.drawGoalFrames(c, proj, sim.netRipple)
        for (t in sim.tags) {
            if (sim.clock < t.from || sim.clock > t.until) continue
            sprites.drawTag(c, proj, t.who, t.text, t.color, sim.clock - t.from, t.until - sim.clock)
        }
        stage.drawOverlay(c, proj, sim.clock, sim.crowdExcite, proj.sx(sim.ball.x), proj.sy(sim.ball.y))
    }

    /** Sin simulación: títulos y galerías. */
    fun renderRaw(c: Canvas, w: Int, h: Int, cam: PixelCam, actors: List<Actor>, ball: Ball?, clock: Float) {
        proj.set(cam, w, h)
        stage.drawGround(c, proj, clock, 0f)
        sprites.drawEntities(c, proj, actors, ball, clock)
        stage.drawGoalFrames(c, proj, 0f)
        stage.drawOverlay(c, proj, clock, 0f, proj.sx(cam.x), proj.sy(cam.y))
    }
}

private class Frame { var bmp: Bitmap? = null; var canvas: Canvas? = null }

/**
 * Lienzo de baja resolución: se dibuja en un bitmap de unos 190 px de ancho (escala entera) y se agranda
 * sin suavizar. Es lo que da el aspecto pixel y, de paso, lo que lo hace liviano.
 */
@Composable
fun PixelCanvas(modifier: Modifier, frame: IntState, render: (Canvas, Int, Int) -> Unit) {
    val holder = remember { Frame() }
    val paint = remember { Paint().apply { isFilterBitmap = false; isAntiAlias = false; isDither = false } }
    val src = remember { Rect() }
    val dst = remember { RectF() }
    ComposeCanvas(modifier) {
        frame.intValue
        val k = max(3, (size.width / 190f).roundToInt())
        val w = ((size.width + k - 1) / k).toInt()
        val h = ((size.height + k - 1) / k).toInt()
        var b = holder.bmp
        if (b == null || b.width != w || b.height != h) {
            b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            holder.bmp = b
            holder.canvas = Canvas(b)
        }
        render(holder.canvas!!, w, h)
        src.set(0, 0, w, h)
        dst.set(0f, 0f, w * k.toFloat(), h * k.toFloat())
        drawIntoCanvas { it.nativeCanvas.drawBitmap(b, src, dst, paint) }
    }
}
