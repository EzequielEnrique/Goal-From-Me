package com.goalfromme.debug

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.goalfromme.model.Appearance
import com.goalfromme.scene.Actor
import com.goalfromme.scene.ActorSpec
import com.goalfromme.scene.Ball
import com.goalfromme.scene.PitchState
import com.goalfromme.scene.Pose
import com.goalfromme.scene.Role
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.Side
import com.goalfromme.scene.TimeOfDay
import com.goalfromme.scene.Weather
import com.goalfromme.ui.scene.ActorPainter
import com.goalfromme.ui.scene.Camera3D
import com.goalfromme.ui.scene.StadiumPainter
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Galería de una pose (solo debug): tres filas (de frente, de costado, de espaldas) y `cols` instantes
 * de la animación de izquierda a derecha. Sirve para revisar el esqueleto sin armar una jugada.
 */
@Composable
fun PoseGallery(pose: Pose, speed: Float, cols: Int, time: TimeOfDay, keeper: Boolean, left: Boolean) {
    val env = remember(time) {
        SceneEnv(
            weather = Weather.SOL, time = time, pitch = PitchState.IMPECABLE, tier = 2, crowd = .8f, windX = 0f,
            myPrimary = 0xFF4FA8E8, mySecondary = 0xFF0B1B3A, rivalPrimary = 0xFFF26B1D, rivalSecondary = 0xFF111111,
            homePrimary = 0xFF4FA8E8, awayPrimary = 0xFFF26B1D, stadium = "",
        )
    }
    val painter = remember(env) { ActorPainter(env, Appearance(), 9) }
    val stadium = remember(env) { StadiumPainter(env, 3L) }
    val cam = remember { Camera3D() }
    val ball = remember { Ball().also { it.x = 0f; it.y = 120f; it.z = .11f } }
    val actors = remember(pose, speed, cols, keeper, left) { buildActors(pose, speed, cols, keeper, left) }
    Canvas(Modifier.fillMaxSize()) {
        val aspect = size.width / size.height
        val fov = 30f
        val half = cols * 1.0f + .7f
        val dist = half / (tan(Math.toRadians(fov / 2.0)).toFloat() * aspect)
        // Cámara elevada unos 22 grados: las tres filas se ven una encima de otra sin taparse.
        val elev = Math.toRadians(22.0)
        cam.ex = 0f; cam.ey = 13f + dist * cos(elev).toFloat(); cam.ez = 1.2f + dist * sin(elev).toFloat()
        cam.tx = 0f; cam.ty = 13f; cam.tz = 1.2f
        cam.fov = fov
        cam.prepare(size.width, size.height)
        stadium.drawBackdrop(this, cam)
        stadium.drawGround(this, cam, 0f, null)
        painter.drawActors(this, cam, actors, ball, 1f, false)
        @Suppress("UNUSED_VARIABLE") val unused = atan(1f)
    }
}

private fun buildActors(pose: Pose, speed: Float, cols: Int, keeper: Boolean, left: Boolean): List<Actor> {
    val duration = when (pose) {
        Pose.KICK -> .62f
        Pose.CONTROL, Pose.FEINT -> .38f
        Pose.DIVE -> .5f
        Pose.FALLEN -> .9f
        Pose.SLIDE -> .6f
        Pose.CELEBRATE -> 1.4f
        Pose.HEADER -> .42f
        else -> 1f
    }
    val headings = floatArrayOf(PI.toFloat() / 2f, 0f, -PI.toFloat() / 2f)
    val out = ArrayList<Actor>()
    for (row in 0..2) {
        for (col in 0 until cols) {
            val phase = if (cols == 1) 0f else col.toFloat() / (cols - 1)
            val spec = ActorSpec(
                if (keeper) Side.KEEPER else Side.MATE, "Test", "Test", 10 + row * 3 + col, 60f,
                (col - (cols - 1) / 2f) * 2f, 4f + row * 9f, Role.NONE, null, null, 11 + col * 17 + row * 5,
            )
            val a = Actor(spec)
            a.heading = headings[row]
            a.pose = pose
            a.kickLeft = left
            a.kickPower = .8f
            a.poseT = duration * phase
            a.stride = phase * 1.0f
            if (pose == Pose.RUN) {
                a.vx = speed * cos(a.heading)
                a.vy = speed * sin(a.heading)
            }
            when (pose) {
                Pose.JUMP, Pose.HEADER -> a.z = 0.55f * sin(PI.toFloat() * phase)
                Pose.DIVE -> {
                    a.diveDir = if (row == 1) 1f else -1f
                    a.z = .7f * sin(PI.toFloat() * phase * .9f)
                    a.reachZ = 1.5f
                }
                Pose.FALLEN -> a.stun = if (phase > .66f) 1f - phase else 1f
                else -> Unit
            }
            out += a
        }
    }
    return out
}
