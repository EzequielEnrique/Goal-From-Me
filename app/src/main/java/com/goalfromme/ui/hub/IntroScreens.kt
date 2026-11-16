package com.goalfromme.ui.hub

import com.goalfromme.ui.*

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
            "Al final recibes una nota. Las buenas notas suben tu confianza con el DT, tu fama y tu ánimo. Después puedes dar la rueda de prensa (opcional): tu temple ayuda a no meter la pata con las preguntas picantes.",
            "Hay música, efectos y el ambiente del estadio durante el partido. En Ajustes puedes bajar el volumen de la música y de los efectos. En el relato de la pantalla solo se resalta lo que hace tu personaje.",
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
            "En cada estadística, el número chico es lo que ya llevas hacia el próximo punto. Las resaltadas son las que más pesan en tu media.",
        ),
    ),
    TutorialPage(
        "Dinero, contrato y tienda",
        listOf(
            "Todo el dinero es en dólares (US$). Cobras el sueldo una vez por mes (12 pagos por temporada), más primas por partido, gol y asistencia. Al firmar un contrato lo ves con una firma de verdad.",
            "Puedes leer tu contrato en la pestaña JUGADOR: duración, rol prometido y condiciones para renovar.",
            "En la TIENDA compras fama (fotos, publicidad, representante), mejoras de entrenamiento, salud y botines. Los precios suben a medida que ganas más.",
            "Lo que es para siempre cuesta muchos sueldos: ahorra, o alquílalo por unos días mientras juntas.",
            "En METAS cobras un premio cada día: crece día a día hasta el séptimo, y si te saltas uno la racha vuelve a empezar. Las misiones se renuevan cada día.",
        ),
    ),
    TutorialPage(
        "Festejos y cinta de capitán",
        listOf(
            "En JUGADOR > Tu pinta eliges tu festejo entre 13 (baile, voltereta, deslizarte de rodillas, besar el escudo…) y lo pruebas en vivo. Lo ves en la jugada cada vez que metes un gol.",
            "La cinta de capitán no se elige: te la da el club cuando te ganas el vestuario. Piden partidos en el club, confianza del DT, edad, una media a la altura del plantel y buena nota reciente. En JUGADOR ves qué te falta.",
            "La cinta es del club que te la dio: si te vas o te prestan, se queda (a préstamo o sin club no hay cinta). Y si el DT deja de confiar en ti, te la saca.",
        ),
    ),
    TutorialPage(
        "Clubes y jugadores reales",
        listOf(
            "Al fichar por un club real, los planteles son de verdad: nombres y posiciones actuales en 14 ligas. Lo que se estima es el nivel de cada jugador. En las demás ligas los jugadores son inventados.",
            "En Argentina puedes empezar en la Liga Profesional, la Primera Nacional, la Primera B Metropolitana o el Federal A. En Brasil, Inglaterra, España, Alemania, Italia y Francia, también en su segunda división. Abajo se asciende y se desciende; a la primera se llega por pase, con ofertas.",
            "Cada vez que empiezas una carrera nueva se bajan los planteles actuales por Internet (puedes apagarlo en Ajustes; sin conexión se usan los que trae el juego). Después cambian solos: cada temporada hay pases, cesiones y retiros, y el diario cuenta lo más llamativo.",
        ),
    ),
    TutorialPage(
        "Copas y mercado",
        listOf(
            "Los clubes reales juegan su copa local y, si clasifican por su puesto, una copa continental con fase de grupos y llave. En la pestaña LIGA ves cómo vas.",
            "En Argentina, México y otros países hay dos torneos por temporada (Apertura y Clausura).",
            "Las tablas tienen colores suaves: qué puestos van a cada copa, quién asciende, quién desciende y quién pasa de grupo. Abajo de cada tabla dice qué es cada color.",
            "Cuando termina la temporada llegan ofertas, renovaciones o cesiones. A mitad de año abre el mercado de invierno: tu club puede cederte o rescindirte, y otros clubes pueden ficharte. Lee cada contrato antes de firmar. ¡Suerte!",
        ),
    ),
)

private val DT_TUTORIAL = listOf(
    TutorialPage(
        "Tu objetivo",
        listOf(
            "Diriges un club. La dirigencia te pone un objetivo por temporada (salir campeón, pelear el ascenso, mantener la categoría…) y un presupuesto para fichar.",
            "La confianza de la dirigencia sube cuando ganas lo que se esperaba (y más cuando ganas lo que no) y baja cuando pierdes partidos que debías ganar. Por debajo de 20, te echan. Si te echan, otros clubes te llaman.",
            "Cada temporada dura 20 semanas: 18 fechas de liga, copas, y después el mercado de pases.",
            "Empiezas a los 35 años. No hay estadísticas tuyas: lo que cuenta es el plantel, la táctica y lo que decides.",
            "En Argentina puedes dirigir desde el Federal A hasta la Liga Profesional; en Brasil, Inglaterra, España, Alemania, Italia y Francia, también en su segunda división.",
        ),
    ),
    TutorialPage(
        "Tu día a día",
        listOf(
            "En HOY eliges el plan de entrenamiento del plantel: ataque, defensa, físico, táctica o regenerativo. No hay minijuego: el día pasa.",
            "Cada plan mejora de a poco a los jugadores de su línea (los jóvenes mejoran más) y gasta energía. Repetir el mismo plan en la semana rinde menos.",
            "La energía del plantel importa: un jugador fundido rinde menos y se lesiona. Antes de un partido conviene un día regenerativo.",
            "La energía del plantel es el promedio de los jugadores sanos. Cada plan dice cuánto gasta (o recupera) y con cuánta energía amanecen mañana, ya contando lo que recuperan a la noche.",
        ),
    ),
    TutorialPage(
        "El once y la táctica",
        listOf(
            "En EQUIPO armas el once sobre la cancha: tocas un titular y después al suplente que entra en su lugar. Con «Auto» se arma solo con los mejores disponibles.",
            "Cada jugador muestra su dorsal (el número de camiseta), su media (lo bueno que es, de 0 a 100) y su energía (la barra: verde descansado, rojo fundido).",
            "En EQUIPO > Táctica eliges entre 13 formaciones, la mentalidad y la presión, o un plan rápido. Cada opción muestra cuánto sube o baja el ataque y la defensa de tu once y cuánta energía gasta cada jugador en un partido entero.",
            "En la pizarra armas tu propia táctica: arrastra a cada jugador adonde quieras. La altura decide si juega de defensor, de medio o de delantero (las líneas punteadas marcan el límite). «Desde cero» los junta en el medio para empezar de nuevo.",
            "La cohesión es cuánto se conoce el equipo: sube con los entrenamientos tácticos y los partidos, baja con cada fichaje.",
        ),
    ),
    TutorialPage(
        "Los partidos",
        listOf(
            "Ves el partido en el tablero y el relato abajo. Desde el banco puedes cambiar la táctica en cualquier momento (el equipo tarda unos minutos en asimilarla: no la toques cada dos minutos) y hacer hasta 5 cambios, varios a la vez: tocas quién sale, quién entra y confirmas todos juntos.",
            "Antes de cada partido ves los puntos que se esperan de tu equipo: lo que saques de más suma con la dirigencia; lo que saques de menos, resta.",
            "En el entretiempo eliges la charla: calma, motivar o sacudir el vestuario. Cada una rinde distinto según cómo va el partido y el ánimo.",
            "En los momentos clave el partido se detiene y decides: cerrar las bandas, ir a buscar el empate, cambiar a un jugador fundido, perder tiempo… Lo que elijas cambia lo que pasa.",
            "Al final recibes una nota de DT según lo que se esperaba de tu equipo y lo que sacaste.",
        ),
    ),
    TutorialPage(
        "Mercado y cuerpo técnico",
        listOf(
            "El mercado abre la primera semana, dos semanas a mitad de temporada y en la pretemporada (cuando está cerrado ves en cuántos días abre). Fichas con el presupuesto del club y vendes para juntar más.",
            "En Fichar buscas por nombre, club o país, filtras por puesto, ordenas por media, precio o edad y con «Me alcanza» ves solo lo que puedes pagar.",
            "Al vender cobras el 60% de lo que vale el jugador y su sueldo deja de pesar en la masa salarial. El plantel no puede bajar de 16. Se vende desde la ficha del jugador.",
            "Una vez por ventana puedes subir un juvenil de la cantera, gratis: sale con el nivel de un pibe de tu club (un poco más con la filosofía Cantera).",
            "Con tu propio sueldo (no con el del club) contratas cuerpo técnico: preparador físico, analista, ojeador, psicólogo, cursos. Son para siempre.",
        ),
    ),
    TutorialPage(
        "Negociar y las reglas",
        listOf(
            "Fichar es sentarse a negociar: le ofreces al club un pase y al jugador un sueldo, años, una prima y un rol. Cada uno contesta con su temperatura (frío, tibio, caliente) y tienes tres intentos por ventana.",
            "De dónde vienes pesa: un jugador de otro continente que no conoce tu club pide mucho más que uno de tu país; un club grande o un DT con nombre convencen solos. Con ojeador ves qué pesa antes de ofrecer.",
            "Cada liga tiene sus reglas: cuántos jugadores se inscriben, cuántos extranjeros, la masa salarial que permite y el tope de gasto de la temporada. Están en MERCADO. Todo el dinero del juego es en dólares (US$).",
            "Si ganas una copa, la liga, un torneo corto o el ascenso, lo festejas en pantalla, el club cobra un premio para fichar y el título va a tu vitrina en HISTORIA.",
        ),
    ),
    TutorialPage(
        "Temporada, copas y ofertas",
        listOf(
            "Los clubes reales juegan su copa local y, si clasifican, una continental. En LIGA ves cómo va todo: la tabla se pinta con colores suaves según la copa, el ascenso o el descenso de cada puesto.",
            "Al terminar la temporada la dirigencia revisa el objetivo. Si tu contrato vence, te ofrecen renovar (o no). Si hiciste una gran campaña, llaman clubes más grandes.",
            "A mitad de temporada también hay revisión: muy abajo y sin confianza, te echan; muy arriba, te tientan. ¡Suerte!",
        ),
    ),
)

/**
 * Lo primero que se ve al crear un jugador: una ventana con las estadísticas que te tocaron, la pregunta de si quieres
 * el tutorial y, si dices que sí, sus páginas. También se puede abrir de nuevo desde la pestaña Jugador.
 * En la historia del DT la ficha es la del club que te toca dirigir y el tutorial es el suyo.
 */
@Composable
fun IntroScreen(vm: GameViewModel) {
    val c = vm.career ?: return
    val step = vm.introStep
    val pages = if (c.isManager) DT_TUTORIAL else TUTORIAL
    BackHandler { if (step > 2) vm.introStep = step - 1 else if (step == 2 && vm.introFromHub) vm.finishIntro() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp)) {
        when {
            step == 0 -> if (c.isManager) ManagerWindow(vm) else StatsWindow(vm)
            step == 1 -> AskTutorial(vm, pages.size)
            else -> {
                val page = pages[(step - 2).coerceIn(0, pages.lastIndex)]
                val last = step - 2 == pages.lastIndex
                SectionLabel("Tutorial · ${step - 1} de ${pages.size}")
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

/** La ficha del DT: el club que le toca, el objetivo, el presupuesto y lo mejor del plantel. */
@Composable
private fun ColumnScope.ManagerWindow(vm: GameViewModel) {
    val c = vm.career ?: return
    val dt = c.dt ?: return
    val p = c.player
    val best = dt.squad.sortedByDescending { it.skill }.take(4)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        SectionLabel("Para empezar")
        Vspace(4.dp)
        Text("TU CLUB", style = T.Display.copy(fontSize = 40.sp, color = C.Lime))
        Text("Esto es lo que te toca dirigir. El resto lo decides tú.", style = T.Small)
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
                    p.look, Color(c.club.primary), Color(c.club.secondary), 0,
                    Modifier.size(92.dp).clip(PxShape).background(C.Surface2),
                    outfit = p.look.outfit,
                )
                Hspace(12.dp)
                Column(Modifier.weight(1f)) {
                    Text(p.fullName, style = T.Headline, maxLines = 2)
                    Text("Director técnico · ${p.age} años · ${dt.philosophy.label.lowercase()}", style = T.Small)
                    Vspace(4.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ClubBadge(c.club, 28.dp)
                        Hspace(8.dp)
                        Text(c.club.name, style = T.Title, maxLines = 1)
                    }
                    Text("${c.club.city} · ${c.tierName(c.club.tier)}", style = T.Small)
                }
            }
            Vspace(10.dp)
            Text("Objetivo: ${dt.objective.lowercase()}", style = T.Title.copy(color = C.Amber))
            Text("Presupuesto para fichar: ${moneyText(dt.budget)}", style = T.Body)
            Text("Tu sueldo: ${moneyText(c.contract.monthlyWage)} por mes · contrato hasta la temporada ${c.contract.endSeason}.", style = T.Small)
            Vspace(10.dp)
            val s = com.goalfromme.engine.DtEngine.strengthToday(c)
            Text("Plantel: ${dt.squad.size} jugadores · ataque ${s.att.toInt()} · defensa ${s.def.toInt()}", style = T.Body)
            Vspace(4.dp)
            best.forEach { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(m.name, style = T.Body, maxLines = 1, modifier = Modifier.weight(1f))
                    Text("${m.lineLabel} · ${m.age} años · media ${m.skill.toInt()}", style = T.Small)
                }
            }
            Vspace(6.dp)
            Text("Formación de arranque: ${dt.tactics.label}", style = T.Small.copy(color = C.Lime))
        }
    }
    Vspace(10.dp)
    PrimaryButton("Continuar") { vm.introStep = 1 }
}

@Composable
private fun ColumnScope.AskTutorial(vm: GameViewModel, pages: Int) {
    val manager = vm.career?.isManager == true
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
        SectionLabel("Antes de empezar")
        Vspace(4.dp)
        Text("¿QUIERES EL TUTORIAL?", style = T.Display.copy(fontSize = 44.sp, lineHeight = 46.sp, color = C.Lime))
        Vspace(12.dp)
        Text(
            if (manager) {
                "Son $pages pantallas cortas con lo fundamental: la dirigencia, los entrenamientos del plantel, el once y la táctica, " +
                    "cómo se dirige un partido, el mercado y las ofertas. Después lo puedes volver a ver desde la pestaña Equipo."
            } else {
                "Son $pages pantallas cortas con lo fundamental: cómo entrenas, cómo se juegan los partidos, " +
                    "cómo ganarte el puesto, el dinero y las copas. Después lo puedes volver a ver desde la pestaña Jugador."
            },
            style = T.Body,
        )
    }
    PrimaryButton("Sí, ver el tutorial") { vm.introStep = 2 }
    Vspace(8.dp)
    SecondaryButton("No, ya sé jugar", Modifier.fillMaxWidth(), onClick = vm::finishIntro)
}
