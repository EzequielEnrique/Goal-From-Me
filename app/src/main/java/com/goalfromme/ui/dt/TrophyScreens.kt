package com.goalfromme.ui.dt

import com.goalfromme.ui.*

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.audio.AvSync
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import com.goalfromme.model.Trophy
import kotlinx.coroutines.delay

private val Gold = Color(0xFFFFD84A)
private val GoldDark = Color(0xFFB8891A)

/** Una copa grande en píxeles (13 de ancho). */
private val CUP = listOf(
    "XXXXXXXXXXXXX",
    "X.XXXXXXXXX.X",
    "X.XXXXXXXXX.X",
    "X.XXXXXXXXX.X",
    ".X.XXXXXXX.X.",
    "..XXXXXXXXX..",
    "...XXXXXXX...",
    "....XXXXX....",
    ".....XXX.....",
    "......X......",
    "......X......",
    "....XXXXX....",
    "...XXXXXXX...",
    "..XXXXXXXXX..",
)

@Composable
fun BigTrophy(modifier: Modifier = Modifier, color: Color = Gold) {
    Canvas(modifier) {
        val u = size.width / CUP[0].length
        CUP.forEachIndexed { y, row ->
            row.forEachIndexed { x, ch ->
                if (ch == 'X') {
                    // Sombra a la derecha para que parezca metal.
                    val c = if (x >= CUP[0].length - 3 - (y / 5)) GoldDark else color
                    drawRect(c, Offset(x * u, y * u), Size(u + .5f, u + .5f))
                }
            }
        }
    }
}

/**
 * El festejo de un título: papelitos, la copa que entra rebotando, el nombre del torneo y una línea para la vitrina.
 * Se muestra encima de todo cuando `ManagerState.pendingTrophy` tiene algo, y se cierra con el botón.
 */
@Composable
fun TrophyCelebration(vm: GameViewModel) {
    val c = vm.career ?: return
    val t = c.dt?.pendingTrophy ?: return
    val fx = rememberFx(withCountdown = false, seed = c.day.toLong())
    val drop = remember { Animatable(0f) }
    LaunchedEffect(t) {
        GameAudio.play(Sfx.WHISTLE_END)
        delay(200)
        GameAudio.play(Sfx.GOAL)
        GameAudio.play(Sfx.APPLAUSE, .7f)
        delay(AvSync.LEAD_MS)
        drop.animateTo(1f, spring(dampingRatio = .45f, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(t) {
        while (true) {
            fx.confetti(45)
            delay(650)
        }
    }
    val title = when (t.kind) {
        "ASCENSO" -> "¡ASCENSO!"
        "TORNEO" -> "¡CAMPEONES!"
        else -> "¡CAMPEONES!"
    }
    val sub = when (t.kind) {
        "LIGA" -> "${t.clubName} gana la ${t.name}"
        "ASCENSO" -> "${t.clubName}: ${t.name}"
        "TORNEO" -> "${t.clubName} gana el ${t.name}"
        else -> "${t.clubName} gana la ${t.name}"
    }
    FxHost(fx, Modifier.fillMaxSize().background(Color(0xF2040F0C)).blockTouches()) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Vspace(24.dp)
            SectionLabel("Temporada ${t.season} · ${if (t.continental) "copa internacional" else "título"}")
            Vspace(10.dp)
            Text(title, style = T.Display.copy(fontSize = 56.sp, lineHeight = 58.sp, color = Gold), textAlign = TextAlign.Center)
            Vspace(18.dp)
            Box(
                Modifier.graphicsLayer {
                    translationY = (1f - drop.value) * -600f
                    val s = .6f + .4f * drop.value
                    scaleX = s; scaleY = s
                },
            ) {
                BigTrophy(Modifier.size(150.dp))
            }
            Vspace(18.dp)
            Text(sub, style = T.Headline.copy(color = C.Text), textAlign = TextAlign.Center)
            Vspace(8.dp)
            if (t.detail.isNotEmpty()) Text(t.detail, style = T.Body.copy(color = C.Muted), textAlign = TextAlign.Center)
            Vspace(16.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ClubBadge(c.club, 54.dp)
                Hspace(14.dp)
                PlayerPortrait(
                    c.player.look, Color(c.club.primary), Color(c.club.secondary), 0,
                    Modifier.size(64.dp).clip(PxShape).background(C.Surface2),
                    outfit = c.player.look.outfit,
                )
            }
            Vspace(10.dp)
            Text(
                when (t.kind) {
                    "ASCENSO" -> "${c.player.fullName} lleva a ${t.clubName} a una categoría más arriba. El pueblo sale a la calle."
                    "TORNEO" -> "Primer trofeo del año para ${c.player.lastName}. La hinchada ya canta su nombre."
                    "LIGA" -> "La vuelta olímpica es de ${c.player.lastName}. Un año para enmarcar."
                    else -> "${c.player.lastName} levanta la copa en ${c.club.city}. Noche de fiesta."
                },
                style = T.Body, textAlign = TextAlign.Center,
            )
            Vspace(8.dp)
            Text("Van ${c.dt?.trophies?.size ?: 1} en tu vitrina.", style = T.Small.copy(color = Gold))
            Vspace(26.dp)
            PrimaryButton("¡A festejar!", onClick = vm::dtDismissTrophy)
            Vspace(16.dp)
        }
    }
}

/** La vitrina: los títulos ganados como DT, del más nuevo al más viejo. */
@Composable
fun TrophyCabinet(trophies: List<Trophy>) {
    SectionLabel("Vitrina (${trophies.size})")
    Vspace(6.dp)
    if (trophies.isEmpty()) {
        Text("Todavía vacía.", style = T.Small)
        return
    }
    trophies.asReversed().forEach { t ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
                .clip(PxShape)
                .background(C.Surface)
                .border(1.dp, if (t.continental) Gold else C.Line, PxShape)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BigTrophy(Modifier.size(30.dp), color = if (t.kind == "TORNEO") Color(0xFFC9C9C9) else Gold)
            Column(Modifier.weight(1f)) {
                Text(t.name, style = T.Title)
                Text("T${t.season} · ${t.clubName}" + if (t.detail.isNotEmpty()) " · ${t.detail}" else "", style = T.Small.copy(fontSize = 15.sp))
            }
        }
    }
}
