package com.goalfromme.ui.hub

import com.goalfromme.ui.*

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.withFrameNanos
import com.goalfromme.model.Appearance
import com.goalfromme.model.Celebration
import com.goalfromme.scene.Actor
import com.goalfromme.scene.ActorSpec
import com.goalfromme.scene.PitchState
import com.goalfromme.scene.Pose
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.Side
import com.goalfromme.scene.TimeOfDay
import com.goalfromme.scene.Weather
import com.goalfromme.ui.pixel.PixelCam
import com.goalfromme.ui.pixel.PixelCanvas
import com.goalfromme.ui.pixel.PixelScene

private const val LOOP = 3.2f

/**
 * Prueba del festejo: el jugador mete un gol y lo festeja en loop, una vez de frente y otra de costado.
 * Es lo mismo que se ve en la jugada cuando anota.
 */
@Composable
fun CelebrationPreview(look: Appearance, primary: Long, secondary: Long, modifier: Modifier = Modifier) {
    val env = remember(primary, secondary) {
        SceneEnv(
            weather = Weather.SOL, time = TimeOfDay.TARDE, pitch = PitchState.IMPECABLE, tier = 3, crowd = 1f, windX = 0f,
            myPrimary = primary, mySecondary = secondary, rivalPrimary = 0xFFFFFFFF, rivalSecondary = 0xFF111111,
            homePrimary = primary, awayPrimary = 0xFFFFFFFF, stadium = "",
        )
    }
    val scene = remember(env, look) { PixelScene(env, look, 11L) }
    val frame = remember { mutableIntStateOf(0) }
    val cam = remember { PixelCam().also { it.ppm = 32f; it.x = 0f; it.y = 51.3f } }
    val me = remember {
        Actor(ActorSpec(Side.ME, "Yo", "YO", 9, 70f, 0f, 52f)).also { it.showOff = true; it.pose = Pose.CELEBRATE }
    }
    val clock = remember { floatArrayOf(0f) }
    // Al cambiar de festejo se vuelve a empezar desde el principio.
    LaunchedEffect(look.celebration) { clock[0] = 0f }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dt = ((now - last) / 1_000_000_000f).coerceAtMost(.05f)
                last = now
                clock[0] += dt
                val n = (clock[0] / LOOP).toInt()
                me.poseT = clock[0] - n * LOOP
                me.heading = if (n % 2 == 0) (Math.PI / 2).toFloat() else 0f
                me.pose = Pose.CELEBRATE
                frame.intValue++
            }
        }
    }
    PixelCanvas(
        modifier
            .fillMaxWidth()
            .height(190.dp)
            .clip(PxShape)
            .border(2.dp, C.Line, PxShape),
        frame,
    ) { c, w, h -> scene.renderRaw(c, w, h, cam, listOf(me), null, clock[0]) }
}
