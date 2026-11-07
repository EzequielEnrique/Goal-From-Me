package com.goalfromme.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goalfromme.GameViewModel
import com.goalfromme.model.Attr
import com.goalfromme.model.PlayStyle
import com.goalfromme.model.Skills
import com.goalfromme.model.overallExact

private class TutorialPage(val title: String, val lines: List<String>)

private val TUTORIAL = listOf(
    TutorialPage(
        "Tu objetivo",
        listOf(
            "Empiezas de abajo (o entre los suplentes de un club real) y llegas hasta donde te den las piernas. Te retiras a los 38.",
            "En las jugadas no manejas la pelota: lo que decides es cómo te preparas. Tus estadísticas deciden qué pasa en la cancha.",
            "Cada temporada dura 20 semanas: 18 fechas de liga, más copas, y después el mercado de pases.",
        ),
    ),
    TutorialPage(
        "Tu día a día",
        listOf(
            "En la pestaña HOY eliges qué haces cada día: entrenar una estadística o descansar.",
            "Entrenar gasta energía. Con la energía baja rindes menos y corres riesgo de lesionarte: descansa a tiempo.",
            "El partido de liga es el domingo, cada 7 días. Las copas caen entre semana (martes, miércoles o jueves) y aparecen en el próximo partido.",
        ),
    ),
    TutorialPage(
        "Minijuegos y notas",
        listOf(
            "Cada entrenamiento es un minijuego. Hay 3 ejercicios por actividad y cada día te toca uno distinto.",
            "Sacas una nota de A a D: la A rinde al máximo (135%) y la D casi no suma (50%).",
            "Cuanto más alta la estadística, más difícil el minijuego. Se mejora de a décimas: es cuestión de temporadas, no de días.",
            "Repetir lo mismo toda la semana rinde cada vez menos. Combina ejercicios.",
        ),
    ),
    TutorialPage(
        "Los partidos",
        listOf(
            "Ves el partido en el tablero. Cuando llega una ocasión tuya, se corta a la jugada y la juegas tú con los dedos: pegarle a tiempo, dar la fuerza justa al pase, dibujar la gambeta, tocar rápido para correr. Tus estadísticas hacen las zonas más anchas y los trazos más fáciles.",
            "No hay dos partidos iguales: el clima, el rival, el marcador y tu situación cambian lo que te toca vivir.",
            "Al final recibes una nota. Las buenas notas suben tu confianza con el DT, tu fama y tu ánimo. Después puedes dar la rueda de prensa (opcional).",
            "Hay música, efectos y un relator con voz que cuenta las jugadas y grita los goles (en el idioma del juego). Cada liga tiene el suyo, con su tono y sus muletillas, y en Ajustes eliges la voz. Puedes bajar el volumen o apagar el relator sin perder la música. En el relato de la pantalla solo se resalta lo que hace tu personaje.",
        ),
    ),
    TutorialPage(
        "Ganarte el puesto",
        listOf(
            "Que juegues de titular, entres desde el banco o te quedes afuera depende de tu media comparada con la del club, la confianza del DT y tu forma.",
            "En un club más grande el lugar cuesta más: pueden pasar temporadas hasta ganártelo. En uno más chico juegas antes.",
            "Si no juegas, tu club puede mandarte a préstamo a otro equipo para que sumes minutos.",
        ),
    ),
    TutorialPage(
        "Estadísticas, estilo y habilidades",
        listOf(
            "Tienes siete estadísticas. Las seis principales forman un hexágono: su forma define tu estilo de juego (velocista, armador, rematador…).",
            "Si tu estilo encaja con cómo juega tu club, el DT confía en ti más rápido; si choca, más lento.",
            "Al llegar a ciertos valores se desbloquean habilidades (pisar la pelota, caño, chilena…) que aparecen solas en las jugadas. Cada tanto también eliges un rasgo.",
        ),
    ),
    TutorialPage(
        "Dinero, contrato y tienda",
        listOf(
            "Todo el dinero es en dólares (US$). Cobras el sueldo una vez por mes (12 pagos por temporada), más primas por partido, gol y asistencia. Al firmar un contrato lo ves con una firma de verdad.",
            "Puedes leer tu contrato en la pestaña JUGADOR: duración, rol prometido y condiciones para renovar.",
            "En la TIENDA compras fama (fotos, publicidad, representante), mejoras de entrenamiento, salud y botines. Los precios suben a medida que ganas más.",
        ),
    ),
    TutorialPage(
        "Festejos y cinta de capitán",
        listOf(
            "En JUGADOR > Tu pinta eliges tu festejo entre 13 (baile, voltereta, deslizarte de rodillas, besar el escudo…) y lo pruebas en vivo. Lo ves en la jugada cada vez que metes un gol.",
            "La cinta de capitán no se elige: te la da el club cuando te ganas el vestuario. Piden partidos en el club, confianza del DT, edad, una media a la altura del plantel y buena nota reciente. En JUGADOR ves qué te falta.",
            "La cinta es del club que te la dio: si te vas o te prestan, se queda. Y si el DT deja de confiar en ti, te la saca.",
        ),
    ),
    TutorialPage(
        "Clubes y jugadores reales",
        listOf(
            "Al fichar por un club real, los planteles son de verdad: nombres y posiciones actuales en 14 ligas. Lo que se estima es el nivel de cada jugador. En las demás ligas los jugadores son inventados.",
            "En Argentina puedes empezar en la Liga Profesional, la Primera Nacional, la Primera B Metropolitana o el Federal A. Abajo se asciende y se desciende; a la primera se llega por pase, con ofertas.",
            "Cada vez que empiezas una carrera nueva se bajan los planteles actuales por Internet (puedes apagarlo en Ajustes; sin conexión se usan los que trae el juego). Después cambian solos: cada temporada hay pases, cesiones y retiros, y el diario cuenta lo más llamativo.",
        ),
    ),
    TutorialPage(
        "Copas y mercado",
        listOf(
            "Los clubes reales juegan su copa local y, si clasifican por su puesto, una copa continental con fase de grupos y llave. En la pestaña LIGA ves cómo vas.",
            "En Argentina, México y otros países hay dos torneos por temporada (Apertura y Clausura).",
            "Cuando termina la temporada llegan ofertas, renovaciones o cesiones. A mitad de año abre el mercado de invierno: tu club puede cederte o rescindirte, y otros clubes pueden ficharte. Lee cada contrato antes de firmar. ¡Suerte!",
        ),
    ),
)

/**
 * Lo primero que se ve al crear un jugador: una ventana con las estadísticas que te tocaron, la pregunta de si quieres
 * el tutorial y, si dices que sí, sus páginas. También se puede abrir de nuevo desde la pestaña Jugador.
 */
@Composable
fun IntroScreen(vm: GameViewModel) {
    val c = vm.career ?: return
    val step = vm.introStep
    BackHandler { if (step > 2) vm.introStep = step - 1 else if (step == 2 && vm.introFromHub) vm.finishIntro() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp)) {
        when {
            step == 0 -> StatsWindow(vm)
            step == 1 -> AskTutorial(vm)
            else -> {
                val page = TUTORIAL[(step - 2).coerceIn(0, TUTORIAL.lastIndex)]
                val last = step - 2 == TUTORIAL.lastIndex
                SectionLabel("Tutorial · ${step - 1} de ${TUTORIAL.size}")
                Vspace(4.dp)
                Text(up(page.title), style = T.Display.copy(fontSize = 40.sp, lineHeight = 42.sp, color = C.Lime))
                Vspace(14.dp)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    page.lines.forEach { line ->
                        Panel(Modifier.padding(bottom = 10.dp), padding = 12.dp) { Text(line, style = T.Body) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (step > 2) SecondaryButton("Atrás") { vm.introStep = step - 1 }
                    PrimaryButton(if (last) "¡A jugar!" else "Siguiente", Modifier.weight(1f)) {
                        if (last) vm.finishIntro() else vm.introStep = step + 1
                    }
                }
                Vspace(8.dp)
                SecondaryButton("Saltar el tutorial", Modifier.fillMaxWidth(), onClick = vm::finishIntro)
            }
        }
    }
}

@Composable
private fun ColumnScope.StatsWindow(vm: GameViewModel) {
    val c = vm.career ?: return
    val p = c.player
    val style = PlayStyle.of(p)
    val best = Attr.entries.maxBy { p.attr(it) }
    val skills = Skills.unlocked(p)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        SectionLabel("Para empezar")
        Vspace(4.dp)
        Text("TU JUGADOR", style = T.Display.copy(fontSize = 40.sp, color = C.Lime))
        Text("Estas son las estadísticas que te tocaron. Todo se mejora con el tiempo.", style = T.Small)
        Vspace(12.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(PxShape)
                .background(C.Surface)
                .border(3.dp, C.Lime, PxShape)
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlayerPortrait(
                    p.look, Color(c.club.primary), Color(c.club.secondary), p.number,
                    Modifier.size(92.dp).clip(PxShape).background(C.Surface2),
                )
                Hspace(12.dp)
                Column(Modifier.weight(1f)) {
                    Text(p.fullName, style = T.Headline, maxLines = 2)
                    Text("${p.position.label} · ${p.age} años · pie ${p.foot.label.lowercase()}", style = T.Small)
                    if (p.nickname.isNotBlank()) Text("El relator te dice: ${p.nickname}", style = T.Small.copy(color = C.Amber))
                    Vspace(4.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ClubBadge(c.club, 28.dp)
                        Hspace(8.dp)
                        Text(c.club.name, style = T.Title, maxLines = 1)
                    }
                }
            }
            Vspace(10.dp)
            Text("Media ${"%.1f".format(java.util.Locale.US, p.overallExact)}", style = T.Title.copy(color = C.Lime))
            Vspace(6.dp)
            StatHexagon(p, Modifier.fillMaxWidth().height(230.dp))
            Text(up(style.label), style = T.Headline.copy(color = C.Lime), modifier = Modifier.fillMaxWidth())
            Text(style.blurb, style = T.Small)
            Vspace(10.dp)
            Attr.entries.sortedByDescending { p.attr(it) }.forEach { a -> AttrRow(a, p.attr(a), a == best && p.attr(a) - p.attr(Attr.entries.sortedByDescending { x -> p.attr(x) }[3]) >= 8f) }
            Vspace(4.dp)
            val sorted = Attr.entries.map { p.attr(it) }.sortedDescending()
            if (sorted[0] - sorted[3] >= 8f) Text("Tu punto fuerte: ${best.label} ${p.attr(best).toInt()}.", style = T.Body.copy(color = C.Amber))
            else Text("No tienes un punto fuerte claro: eres un jugador parejo. Tú decides en qué te especializas.", style = T.Body.copy(color = C.Amber))
            if (skills.isNotEmpty()) Text("Ya sabes: ${skills.joinToString { it.label }}.", style = T.Small.copy(color = C.Lime))
            Vspace(6.dp)
            Text("Sueldo: ${moneyText(c.contract.monthlyWage)} por mes · contrato hasta la temporada ${c.contract.endSeason}.", style = T.Small)
        }
    }
    Vspace(10.dp)
    PrimaryButton("Continuar") { vm.introStep = 1 }
}

@Composable
private fun ColumnScope.AskTutorial(vm: GameViewModel) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
        SectionLabel("Antes de empezar")
        Vspace(4.dp)
        Text("¿QUIERES EL TUTORIAL?", style = T.Display.copy(fontSize = 44.sp, lineHeight = 46.sp, color = C.Lime))
        Vspace(12.dp)
        Text(
            "Son ${TUTORIAL.size} pantallas cortas con lo fundamental: cómo entrenas, cómo se juegan los partidos, " +
                "cómo ganarte el puesto, el dinero y las copas. Después lo puedes volver a ver desde la pestaña Jugador.",
            style = T.Body,
        )
    }
    PrimaryButton("Sí, ver el tutorial") { vm.introStep = 2 }
    Vspace(8.dp)
    SecondaryButton("No, ya sé jugar", Modifier.fillMaxWidth(), onClick = vm::finishIntro)
}
