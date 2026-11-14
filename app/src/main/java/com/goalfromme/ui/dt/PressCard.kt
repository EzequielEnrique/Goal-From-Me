package com.goalfromme.ui.dt

import com.goalfromme.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.goalfromme.model.Career
import com.goalfromme.model.NewsLine

private val Paper = Color(0xFFF4EBD2)
private val Ink = Color(0xFF1B1B1B)
private val InkSoft = Color(0xFF5A5346)

private fun kindColor(k: String) = when (k) {
    "TITULO" -> C.Amber
    "RESULTADO" -> C.Sky
    "MERCADO" -> C.Lime
    "RUMOR" -> Color(0xFFCB8BFF)
    "DIRIGENCIA" -> C.Red
    else -> C.Muted
}

/** "hace 3 días", "hoy". */
private fun ago(c: Career, day: Int): String = when (val d = c.day - day) {
    0 -> "hoy"
    1 -> "ayer"
    else -> "hace $d días"
}

/** La tapa del diario en HOY: los últimos titulares sobre tu equipo. Toca para leer todo. */
@Composable
fun PressCard(c: Career) {
    val news = c.dt?.news ?: return
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(Paper)
            .border(2.dp, Color(0xFF8C7B52), PxShape)
            .tapClickable { open = true }
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("LA PRENSA", style = T.Display.copy(fontSize = 26.sp, lineHeight = 26.sp, color = Ink), modifier = Modifier.weight(1f))
            Text("Semana ${c.week} · T${c.season}", style = T.Label.copy(color = InkSoft))
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Ink))
        Vspace(6.dp)
        if (news.isEmpty()) {
            Text("Todavía no escriben sobre ti. Dirige un partido y verás.", style = T.Body.copy(color = InkSoft))
        }
        news.asReversed().take(3).forEachIndexed { i, n ->
            Column(Modifier.padding(vertical = 3.dp)) {
                Text(n.title, style = (if (i == 0) T.Title else T.Body).copy(color = Ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (i == 0) Text(n.text, style = T.Small.copy(color = InkSoft, fontSize = 15.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${n.outlet} · ${ago(c, n.day)}", style = T.Label.copy(fontSize = 7.sp, color = InkSoft))
            }
        }
        Vspace(2.dp)
        Text("Leer todo ›", style = T.Small.copy(color = Color(0xFF8C5A1A)))
    }
    if (open) PressDialog(c, news) { open = false }
}

@Composable
private fun PressDialog(c: Career, news: List<NewsLine>, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier
                .clip(PxShape)
                .background(Paper)
                .border(3.dp, Color(0xFF8C7B52), PxShape)
                .padding(16.dp),
        ) {
            Text("LA PRENSA", style = T.Display.copy(fontSize = 34.sp, color = Ink))
            Text("Lo que escriben sobre ${c.club.name}", style = T.Small.copy(color = InkSoft))
            Box(Modifier.fillMaxWidth().height(2.dp).background(Ink).padding(bottom = 6.dp))
            Vspace(8.dp)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                news.asReversed().forEach { n ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Box(Modifier.padding(top = 8.dp).width(8.dp).height(8.dp).clip(PxShape).background(kindColor(n.kind)))
                        Hspace(10.dp)
                        Column {
                            Text(n.title, style = T.Title.copy(color = Ink))
                            Text(n.text, style = T.Small.copy(color = InkSoft))
                            Text("${n.outlet} · ${ago(c, n.day)}", style = T.Label.copy(fontSize = 7.sp, color = InkSoft))
                        }
                    }
                }
            }
            Vspace(10.dp)
            SecondaryButton("Cerrar", Modifier.fillMaxWidth(), onClick = onClose)
        }
    }
}
