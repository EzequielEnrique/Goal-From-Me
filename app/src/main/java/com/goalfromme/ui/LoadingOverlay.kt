package com.goalfromme.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.LoadingState

/** Pantalla de carga con una barra segmentada: da aviso de lo que está pasando mientras se preparan datos. */
@Composable
fun LoadingOverlay(state: LoadingState) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xEE030A06))
            // Se come los toques: mientras carga no se puede apretar nada de lo de abajo.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(28.dp)
                .fillMaxWidth()
                .clip(PxShape)
                .background(C.Surface)
                .border(3.dp, C.Lime, PxShape)
                .padding(20.dp),
        ) {
            Text(up(state.title), style = T.Display.copy(fontSize = 30.sp, lineHeight = 32.sp, color = C.Lime))
            Vspace(14.dp)
            val segments = 20
            val filled = (state.progress.coerceIn(0f, 1f) * segments).toInt()
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp), modifier = Modifier.fillMaxWidth()) {
                repeat(segments) { i ->
                    Box(Modifier.weight(1f).height(18.dp).background(if (i < filled) C.Lime else C.Surface2))
                }
            }
            Vspace(10.dp)
            Row(Modifier.fillMaxWidth()) {
                Text(state.step, style = T.Body, modifier = Modifier.weight(1f))
                Text("${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%", style = T.Title.copy(color = C.Lime), modifier = Modifier.width(56.dp))
            }
        }
    }
}
