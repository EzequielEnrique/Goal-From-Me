package com.goalfromme.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.audio.AvSync
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import com.goalfromme.model.Career
import com.goalfromme.model.SeasonReview
import com.goalfromme.model.SeasonStats
import java.util.Locale

/**
 * La ventana de fin de temporada: dónde terminaste (en cada club, si cambiaste), lo que ganaste, cómo te fue en las copas,
 * si tu club sube o baja y qué te espera la temporada que viene.
 */
@Composable
fun SeasonReviewOverlay(vm: GameViewModel) {
    val c = vm.career ?: return
    val r = c.seasonReview?.takeIf { it.ready } ?: return
    val good = r.titles.isNotEmpty() || r.move > 0
    val fx = rememberFx(withCountdown = false, seed = r.season.toLong())
    val enter = remember(r.season) { Animatable(0f) }
    LaunchedEffect(r.season) {
        GameAudio.play(Sfx.WHISTLE_END)
        delay(AvSync.LEAD_MS)
        enter.animateTo(1f, spring(dampingRatio = .7f, stiffness = Spring.StiffnessMediumLow))
        if (good) {
            GameAudio.play(Sfx.APPLAUSE)
            fx.confetti(90)
        }
    }
    BackHandler(onBack = vm::dismissSeasonReview)
    FxHost(fx, Modifier.fillMaxSize().background(Color(0xF2040F0C)).blockTouches()) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
                .graphicsLayer {
                    alpha = enter.value.coerceIn(0f, 1f)
                    translationY = (1f - enter.value) * 160f
                },
        ) {
            SectionLabel("Fin de la temporada ${r.season}")
            Text("RESUMEN", style = T.Display.copy(fontSize = 48.sp, lineHeight = 48.sp, color = C.Lime))
            Vspace(12.dp)

            // Dónde terminaste: una fila por club.
            r.rows.forEachIndexed { i, s -> ClubRow(c, s, last = i == r.rows.lastIndex, manager = c.isManager) }

            if (r.objective.isNotBlank() && r.objectiveMet != null) {
                Block(if (r.objectiveMet) C.Lime else C.Red) {
                    SectionLabel("Objetivo de la dirigencia")
                    Text(r.objective, style = T.Title)
                    Text(if (r.objectiveMet) "Cumplido" else "No cumplido", style = T.Title.copy(color = if (r.objectiveMet) C.Lime else C.Red))
                }
            }

            Block(if (r.titles.isNotEmpty()) C.Amber else C.Line) {
                SectionLabel("Títulos")
                if (r.titles.isEmpty()) Text("Esta vez no hubo vuelta olímpica.", style = T.Body.copy(color = C.Muted))
                r.titles.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PixelIcon(NewsSprites.TROPHY, Modifier.size(22.dp))
                        Hspace(8.dp)
                        Text(t, style = T.Title.copy(color = C.Amber))
                    }
                }
            }

            if (r.cups.isNotEmpty()) {
                Block(C.Line) {
                    SectionLabel("Copas")
                    r.cups.forEach { (name, result) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(name, style = T.Body, modifier = Modifier.weight(1f))
                            Text(result, style = T.Body.copy(color = if (result == "¡Campeón!") C.Amber else C.Muted), textAlign = TextAlign.End)
                        }
                    }
                }
            }

            when {
                r.move > 0 -> Banner("¡ASCENSO!", "Sube a ${r.moveLeague}", C.Lime)
                r.move < 0 -> Banner("DESCENSO", "Baja a ${r.moveLeague}", C.Red)
            }

            Block(C.Sky) {
                SectionLabel("La temporada que viene")
                when {
                    r.retired -> Text("Colgaste los botines. Gracias por tanto.", style = T.Title)
                    r.sacked || r.nextClub.isBlank() -> Text("Sin club por ahora: espera ofertas.", style = T.Title.copy(color = C.Amber))
                    else -> {
                        val club = c.clubs.firstOrNull { it.name == r.nextClub }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            club?.let { ClubBadge(it, 34.dp); Hspace(10.dp) }
                            Column {
                                Text(r.nextClub, style = T.Title)
                                Text(r.nextLeague, style = T.Small)
                            }
                        }
                        Vspace(6.dp)
                        if (r.nextCups.isEmpty()) Text("Solo la liga.", style = T.Body.copy(color = C.Muted))
                        else r.nextCups.forEach { Text("· $it", style = T.Body.copy(color = C.Lime)) }
                    }
                }
            }
            Vspace(16.dp)
            PrimaryButton(if (r.retired) "Cerrar" else "¡Vamos por otra!", Modifier.fillMaxWidth(), onClick = vm::dismissSeasonReview)
            Vspace(8.dp)
        }
    }
}

@Composable
private fun ClubRow(c: Career, s: SeasonStats, last: Boolean, manager: Boolean) {
    val club = c.clubs.firstOrNull { it.name == s.clubName }
    Block(C.Line) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            club?.let { ClubBadge(it, 40.dp); Hspace(10.dp) }
            Column(Modifier.weight(1f)) {
                Text(s.clubName, style = T.Title)
                Text(c.tierName(s.tier), style = T.Small)
                if (!last) Text("Hasta tu salida", style = T.Small.copy(color = C.Amber))
            }
            if (s.finalPosition > 0) Text("${s.finalPosition}º", style = T.Display.copy(fontSize = 40.sp, lineHeight = 40.sp, color = if (s.finalPosition == 1) C.Amber else C.Text))
        }
        Vspace(4.dp)
        if (manager) {
            Text("${s.wins}G ${s.draws}E ${s.losses}P · ${s.goals} goles a favor, ${s.goalsAgainst} en contra", style = T.Small.copy(color = C.Text))
        } else {
            Text("${s.apps} partidos · ${s.goals} goles · ${s.assists} asistencias", style = T.Small.copy(color = C.Text))
            if (s.apps > 0) Text("Nota ${String.format(Locale("es"), "%.1f", s.avgRating)}", style = T.Small.copy(color = C.Lime))
        }
    }
}

@Composable
private fun Block(border: Color, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(PxShape)
            .background(C.Surface)
            .border(2.dp, border, PxShape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) { content() }
}

@Composable
private fun Banner(title: String, sub: String, color: Color) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(PxShape)
            .background(color)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = T.Display.copy(fontSize = 40.sp, lineHeight = 40.sp, color = C.Ink))
        Text(sub, style = T.Title.copy(color = C.Ink))
    }
}

