package com.goalfromme.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.goalfromme.GameViewModel
import com.goalfromme.i18n.I18n
import com.goalfromme.i18n.Lang

private val GEAR = listOf(
    "....XXX....",
    ".XX.XXX.XX.",
    ".XXXXXXXXX.",
    "..XXX.XXX..",
    "XXXX...XXXX",
    "XXXX...XXXX",
    "XXXX...XXXX",
    "..XXX.XXX..",
    ".XXXXXXXXX.",
    ".XX.XXX.XX.",
    "....XXX....",
)

/** Tuerquita de ajustes en pixel art. */
@Composable
fun GearButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Box(
        modifier
            .size(48.dp)
            .clip(PxShape)
            .background(androidx.compose.ui.graphics.Color(0xCC0B1F16))
            .border(2.dp, C.Lime, PxShape)
            .clickable(onClick = onClick),
    ) {
        Canvas(Modifier.padding(11.dp).size(26.dp)) {
            val u = size.width / GEAR.size
            GEAR.forEachIndexed { y, row ->
                row.forEachIndexed { x, c ->
                    if (c == 'X') drawRect(C.Lime, Offset(x * u, y * u), Size(u + .5f, u + .5f))
                }
            }
        }
    }
}

/** Elegir el idioma del juego. Cambiarlo traduce todos los textos (con una barra de carga). */
@Composable
fun LanguageDialog(vm: GameViewModel, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = C.Surface,
        shape = PxShape,
        title = { Text("Idioma", style = T.Headline) },
        text = {
            Column {
                Text("Elige el idioma de todo el juego.", style = T.Small)
                Vspace(10.dp)
                Lang.entries.forEach { l ->
                    SelectChip(l.label, I18n.lang == l, Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        onClose()
                        vm.changeLanguage(l)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar", style = T.Title.copy(color = C.Text)) } },
    )
}
