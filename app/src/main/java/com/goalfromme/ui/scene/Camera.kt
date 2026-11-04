package com.goalfromme.ui.scene

import androidx.compose.ui.geometry.Offset
import com.goalfromme.scene.CamShot
import com.goalfromme.scene.SceneSim
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Cámara en perspectiva: x a lo ancho, y alejándose del arco, z hacia arriba. */
class Camera3D {
    var ex = 0f; var ey = 30f; var ez = 8f
    var tx = 0f; var ty = 0f; var tz = 0f
    var fov = 54f
    /** Sacudida de la cámara (metros sobre el punto al que mira), para golpes y goles. */
    var shx = 0f; var shy = 0f; var shz = 0f
    private var rx = 1f; private var ry = 0f; private var rz = 0f
    private var ux = 0f; private var uy = 0f; private var uz = 1f
    private var fx = 0f; private var fy = -1f; private var fz = 0f
    private var focal = 1000f
    /** Distancia focal en píxeles: un objeto de tamaño `m` a profundidad `d` mide m * focalPx / d. */
    val focalPx get() = focal
    fun dotRight(x: Float, y: Float, z: Float) = x * rx + y * ry + z * rz
    fun dotUp(x: Float, y: Float, z: Float) = x * ux + y * uy + z * uz
    private var cx = 0f
    private var cy = 0f
    val near = .4f

    fun prepare(w: Float, h: Float) {
        var dx = tx + shx - ex; var dy = ty + shy - ey; var dz = tz + shz - ez
        val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(.001f)
        dx /= l; dy /= l; dz /= l
        fx = dx; fy = dy; fz = dz
        // right = up x forward, con up = (0,0,1)
        var rrx = -dy; var rry = dx
        val rl = hypot(rrx, rry).coerceAtLeast(.001f)
        rrx /= rl; rry /= rl
        rx = rrx; ry = rry; rz = 0f
        // up = forward x right
        ux = fy * rz - fz * ry
        uy = fz * rx - fx * rz
        uz = fx * ry - fy * rx
        focal = (h / 2f) / tan(fov * PI.toFloat() / 360f)
        cx = w / 2f
        cy = h / 2f
    }

    fun depth(x: Float, y: Float, z: Float) = (x - ex) * fx + (y - ey) * fy + (z - ez) * fz

    fun project(x: Float, y: Float, z: Float): Offset? {
        val vx = x - ex; val vy = y - ey; val vz = z - ez
        val zc = vx * fx + vy * fy + vz * fz
        if (zc < near) return null
        val xc = vx * rx + vy * ry + vz * rz
        val yc = vx * ux + vy * uy + vz * uz
        return Offset(cx + xc / zc * focal, cy - yc / zc * focal)
    }

    /** Proyección sin recorte para rellenar arrays de puntos sin crear objetos. */
    fun projectInto(x: Float, y: Float, z: Float, out: FloatArray, i: Int): Boolean {
        val vx = x - ex; val vy = y - ey; val vz = z - ez
        val zc = vx * fx + vy * fy + vz * fz
        if (zc < near) return false
        out[i] = cx + (vx * rx + vy * ry + vz * rz) / zc * focal
        out[i + 1] = cy - (vx * ux + vy * uy + vz * uz) / zc * focal
        return true
    }
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/** Dirige la cámara: planos que cambian con la jugada, con cortes y barridos. */
class CameraRig {
    val cam = Camera3D()
    private var lastShot: CamShot? = null
    private var shotFromX = 0f
    private var shotFromY = 0f

    fun update(sim: SceneSim, dt: Float) {
        val b = sim.ball
        val shot = sim.camShot
        val cut = shot != lastShot && (shot == CamShot.BEHIND_GOAL || shot == CamShot.REPLAY || shot == CamShot.CELEBRATE)
        if (shot != lastShot && (shot == CamShot.SHOT_BEHIND || shot == CamShot.BEHIND_GOAL)) {
            shotFromX = b.x
            shotFromY = b.y
        }
        lastShot = shot
        var ex: Float; var ey: Float; var ez: Float
        var tx: Float; var ty: Float; var tz: Float
        var fov = 54f
        var speed = 2.6f
        val followEx = b.x * .72f
        val followEy = b.y + 15f
        val followEz = 7.4f
        when (shot) {
            CamShot.WIDE -> {
                val t = (sim.clock / 2.3f).coerceIn(0f, 1f)
                val k = t * t * (3 - 2 * t)
                val sweep = when (sim.camVariant) { 0 -> 1f; 1 -> -1f; else -> sim.spec.side }
                ex = lerp(sweep * 34f, followEx, k * .85f)
                ey = lerp(b.y + 26f, followEy, k * .85f)
                ez = lerp(20f, followEz, k * .85f)
                tx = lerp(b.x, b.x * .5f, k)
                ty = lerp(b.y, b.y - 9f, k)
                tz = .6f
                speed = 40f
            }
            CamShot.FOLLOW -> {
                ex = followEx; ey = followEy; ez = followEz
                tx = b.x * .5f; ty = b.y - 9f; tz = .6f
                if (b.y < 26f) {
                    // Cerca del área baja la cámara para que entre el arco.
                    val k = (1f - b.y / 26f).coerceIn(0f, 1f)
                    ez -= k * 2.2f
                    ty = lerp(ty, 2f, k)
                    tz = lerp(tz, 1.0f, k)
                }
            }
            CamShot.SHOT_BEHIND -> {
                ex = shotFromX * .86f
                ey = shotFromY + 8f - (shotFromY - b.y) * .22f
                ez = 2.9f
                tx = lerp(shotFromX * .4f, b.x, .4f); ty = lerp(shotFromY - 8f, 0f, .7f); tz = 1.2f
                fov = 48f
                speed = 3.6f
            }
            CamShot.BEHIND_GOAL -> {
                ex = sim.goalSideCam * 2.6f; ey = -7.8f; ez = 1.85f
                tx = b.x * .75f; ty = max(b.y * .6f, 1f); tz = 1.05f + b.z * .35f
                fov = 46f
                speed = 7f
            }
            CamShot.SIDE -> {
                ex = sim.spec.side * 22f; ey = b.y + 2f; ez = 3f
                tx = b.x; ty = b.y; tz = 1f
            }
            CamShot.CELEBRATE -> {
                val hero = if (sim.result?.scorerMate != null) (sim.mates.firstOrNull { it.spec.short == sim.result?.scorerMate } ?: sim.me) else sim.me
                val base = PI.toFloat() / 2f + (sim.camVariant - 1) * .55f
                val orbit = base + sin(sim.camShotAge * .34f) * .4f
                ex = hero.x + cos(orbit) * 6.4f
                ey = hero.y + sin(orbit) * 6.4f
                ez = 1.7f
                tx = hero.x; ty = hero.y; tz = 1.05f
                fov = 44f
                speed = 4f
            }
            CamShot.REPLAY -> {
                when (sim.camVariant) {
                    0 -> { ex = b.x * .3f - 3f; ey = -6.5f; ez = 2.4f; fov = 44f }
                    1 -> { ex = 16f; ey = (b.y * .5f).coerceAtLeast(4f); ez = 2.2f; fov = 44f }
                    else -> { ex = -14f; ey = b.y + 7f; ez = 3.4f; fov = 46f }
                }
                tx = b.x; ty = b.y; tz = .4f + b.z * .7f
                speed = 6f
            }
        }
        val c = cam
        val k = if (cut || c.fov == 0f) 1f else min(1f, dt * speed)
        c.ex += (ex - c.ex) * k
        c.ey += (ey - c.ey) * k
        c.ez += (ez - c.ez) * k
        c.tx += (tx - c.tx) * k
        c.ty += (ty - c.ty) * k
        c.tz += (tz - c.tz) * k
        c.fov += (fov - c.fov) * k
        // Sacudón: se nota en el borde del cuadro, no en el centro.
        val sk = sim.shake * sim.shake
        c.shx = sin(sim.clock * 61f) * .55f * sk
        c.shy = sin(sim.clock * 47f + 1f) * .55f * sk
        c.shz = sin(sim.clock * 73f + 2f) * .28f * sk
    }
}

