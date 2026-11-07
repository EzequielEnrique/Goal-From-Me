package com.goalfromme.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.TextButton
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.goalfromme.GameViewModel
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Relator
import com.goalfromme.data.NetPrefs
import com.goalfromme.i18n.I18n
import com.goalfromme.i18n.Lang
import com.goalfromme.notify.Kind
import com.goalfromme.notify.Notifier
import com.goalfromme.notify.NotifyPrefs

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
            .tapClickable(onClick = onClick),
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

/** Ajustes: idioma (cambiarlo traduce todos los textos, con una barra de carga) y sonido (música, efectos y relator). */
@Composable
fun SettingsDialog(vm: GameViewModel, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = C.Surface,
        shape = PxShape,
        title = { Text("Ajustes", style = T.Headline) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SectionLabel("Idioma")
                Vspace(4.dp)
                Text("Elige el idioma de todo el juego. También cambia el idioma del relator.", style = T.Small)
                Vspace(8.dp)
                Lang.entries.forEach { l ->
                    SelectChip(l.label, I18n.lang == l, Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        onClose()
                        vm.changeLanguage(l)
                    }
                }
                Vspace(10.dp)
                SectionLabel("Sonido")
                Vspace(4.dp)
                VolumeRow("Música", GameAudio.musicVol, GameAudio::changeMusic)
                VolumeRow("Efectos", GameAudio.sfxVol) {
                    GameAudio.changeSfx(it)
                }
                Vspace(6.dp)
                SelectChip(
                    if (GameAudio.narratorOn) "Relator: activado" else "Relator: apagado",
                    GameAudio.narratorOn,
                    Modifier.fillMaxWidth(),
                ) { GameAudio.changeNarrator(!GameAudio.narratorOn) }
                if (GameAudio.narratorOn) {
                    VolumeRow("Voz del relator", GameAudio.narratorVol, GameAudio::changeNarratorVol)
                    Vspace(6.dp)
                    Text("Relator de tu liga: ${Relator.profile.name}", style = T.Body)
                    Text("Cada liga tiene el suyo, con su tono y sus muletillas. Elige la voz que más te guste (el teléfono no dice cuáles son de hombre):", style = T.Small)
                    Vspace(6.dp)
                    val choices = remember(I18n.lang) { Relator.voiceChoices() }
                    SelectChip("Voz: automática", Relator.voiceName.isEmpty(), Modifier.fillMaxWidth().padding(bottom = 6.dp)) { Relator.changeVoice("") }
                    choices.take(10).forEach { v ->
                        SelectChip(v.label, Relator.voiceName == v.name, Modifier.fillMaxWidth().padding(bottom = 6.dp)) { Relator.changeVoice(v.name) }
                    }
                    Vspace(6.dp)
                    SelectChip(
                        if (Relator.cloudOn) "Voz neuronal (Google Cloud): sí" else "Voz neuronal (Google Cloud): no",
                        Relator.cloudOn,
                        Modifier.fillMaxWidth(),
                    ) { Relator.changeCloudOn(!Relator.cloudOn) }
                    if (Relator.cloudOn) {
                        Vspace(6.dp)
                        androidx.compose.material3.OutlinedTextField(
                            value = Relator.cloudKey,
                            onValueChange = Relator::changeCloudKey,
                            label = { Text("Clave de API de Google Cloud") },
                            singleLine = true,
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = PxShape,
                        )
                        Text(
                            "Una voz de hombre mucho más natural, distinta en cada liga. Hace falta tu propia clave de Google Cloud Text-to-Speech (tiene cuota gratis mensual); queda guardada solo en tu teléfono. Cada frase que baja se guarda: la segunda vez no usa Internet. Si falla, vuelve a la voz del teléfono.",
                            style = T.Small,
                        )
                    }
                }
                Vspace(6.dp)
                Text("Sin la voz neuronal, el relator usa la voz del sistema de tu teléfono: cuenta las jugadas con pausas y entonación, y grita los goles.", style = T.Small)
                Vspace(10.dp)
                val ctx = androidx.compose.ui.platform.LocalContext.current
                SectionLabel("Planteles reales")
                Vspace(4.dp)
                SelectChip(
                    if (NetPrefs.squadsOnline) "Actualizar por Internet: sí" else "Actualizar por Internet: no",
                    NetPrefs.squadsOnline,
                    Modifier.fillMaxWidth(),
                ) { NetPrefs.changeSquadsOnline(ctx, !NetPrefs.squadsOnline) }
                Text("Al empezar una carrera nueva se bajan los planteles actuales de los clubes. Sin Internet (o con esto en no) se usan los que trae el juego.", style = T.Small)
                Vspace(10.dp)
                SectionLabel("Noticias")
                Vspace(4.dp)
                SelectChip(
                    if (NetPrefs.newsOnline) "Actualizar por Internet: sí" else "Actualizar por Internet: no",
                    NetPrefs.newsOnline,
                    Modifier.fillMaxWidth(),
                ) { NetPrefs.changeNewsOnline(ctx, !NetPrefs.newsOnline) }
                Text("Las noticias de fútbol (fichajes y vida de los futbolistas) se bajan de sitios de noticias. Con esto en no solo se ven las últimas que se guardaron.", style = T.Small)
                Vspace(10.dp)
                NotificationSettings(vm)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar", style = T.Title.copy(color = C.Text)) } },
    )
}

/**
 * Avisos opcionales para volver al juego: la recompensa diaria y las misiones. Vienen apagados. En Android 13 o más nuevo el
 * permiso del sistema se pide recién cuando el jugador enciende uno.
 */
@Composable
private fun NotificationSettings(vm: GameViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var wanted by remember { mutableStateOf<Kind?>(null) }
    var blocked by remember { mutableStateOf(false) }

    fun apply(k: Kind, on: Boolean) {
        NotifyPrefs.set(ctx, k, on)
        vm.syncReminders()
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val k = wanted
        wanted = null
        if (granted && k != null) {
            blocked = false
            apply(k, true)
        } else {
            blocked = true
        }
    }

    fun toggle(k: Kind) {
        when {
            NotifyPrefs.isOn(k) -> apply(k, false)
            Notifier.needsPermission(ctx) -> {
                wanted = k
                askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            else -> {
                blocked = false
                apply(k, true)
            }
        }
    }

    SectionLabel("Notificaciones")
    Vspace(4.dp)
    Text("Avisos para que no te pierdas tus premios. Vienen apagados: actívalos solo si quieres.", style = T.Small)
    Vspace(8.dp)
    SelectChip(
        if (NotifyPrefs.daily) "Recompensa diaria: sí" else "Recompensa diaria: no",
        NotifyPrefs.daily,
        Modifier.fillMaxWidth(),
    ) { toggle(Kind.DAILY) }
    Text("Te avisa cuando tienes dólares para cobrar.", style = T.Small)
    Vspace(8.dp)
    SelectChip(
        if (NotifyPrefs.missions) "Misiones: sí" else "Misiones: no",
        NotifyPrefs.missions,
        Modifier.fillMaxWidth(),
    ) { toggle(Kind.MISSIONS) }
    Text("Te avisa de las misiones del día y de las que te quedan por cobrar.", style = T.Small)
    if (blocked || ((NotifyPrefs.daily || NotifyPrefs.missions) && !Notifier.canPost(ctx))) {
        Vspace(6.dp)
        Text(
            "Las notificaciones de este juego están bloqueadas en tu teléfono. Para recibirlas, permítelas desde los ajustes del teléfono (Aplicaciones > Goal From Me > Notificaciones).",
            style = T.Small.copy(color = C.Amber),
        )
    }
}

@Composable
private fun VolumeRow(label: String, value: Float, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = T.Body)
            Text("${(value * 100).roundToInt()}%", style = T.Body.copy(color = C.Muted))
        }
        Slider(
            value = value,
            onValueChange = onChange,
            colors = SliderDefaults.colors(
                thumbColor = C.Lime,
                activeTrackColor = C.Lime,
                inactiveTrackColor = C.Surface2,
            ),
        )
    }
}
