package com.goalfromme.ui.hub

import com.goalfromme.ui.*

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Sfx
import kotlinx.coroutines.delay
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

/** Un consejo del tutorial: un dibujito, una frase en grande y una corta abajo. */
private class Tip(val icon: List<String>, val head: String, val text: String)

/** La pregunta rápida del final de cada pantalla: [right] es el índice de la respuesta correcta. */
private class Quiz(val question: String, val options: List<String>, val right: Int)

/** Una pantalla del tutorial: [art] es el tipo de dibujo del diario que va arriba (ver `NewsArt`). */
private class TutorialPage(val title: String, val art: String, val tips: List<Tip>, val quiz: Quiz)

private val TUTORIAL = listOf(
    TutorialPage(
        "Tu objetivo", "TU",
        listOf(
            Tip(NewsSprites.STAR, "De abajo a la cima", "Empiezas como promesa y llegas hasta donde te den las piernas. Te retiras a los 38."),
            Tip(NewsSprites.BALL, "Tus números juegan", "Tus estadísticas deciden qué pasa en la cancha. Tú decides cómo te preparas."),
            Tip(NewsSprites.PAPER, "Temporadas de 20 semanas", "18 fechas de liga, copas y después el mercado de pases."),
        ),
        Quiz("¿A qué edad te retiras?", listOf("A los 32", "A los 38", "Nunca"), 1),
    ),
    TutorialPage(
        "Tu día a día", "RESULTADO",
        listOf(
            Tip(NewsSprites.BOOT, "Entrena o descansa", "En HOY eliges qué haces cada día."),
            Tip(NewsSprites.CROSS, "Cuida la energía", "Entrenar cansado rinde menos y puede lesionarte. Descansa a tiempo."),
            Tip(NewsSprites.BALL, "Domingo de fútbol", "La liga se juega cada 7 días; las copas, entre semana."),
            Tip(NewsSprites.BUBBLE, "Tu vida afuera", "A veces la vida te pide decidir. Nadie te dice qué cambia: se nota con el tiempo."),
        ),
        Quiz("Tienes la energía por el piso. ¿Qué haces?", listOf("Entreno a fondo", "Descanso"), 1),
    ),
    TutorialPage(
        "Minijuegos y notas", "TU",
        listOf(
            Tip(NewsSprites.STAR, "Cada entrenamiento es un minijuego", "Hay 3 por actividad y cada día toca uno distinto."),
            Tip(NewsSprites.TROPHY, "Notas de A a D", "La A rinde al máximo (135%); la D, apenas la mitad."),
            Tip(NewsSprites.ARROW, "Combina ejercicios", "Repetir lo mismo toda la semana rinde cada vez menos. Se mejora de a décimas."),
        ),
        Quiz("¿Qué nota rinde más?", listOf("La A", "La D"), 0),
    ),
    TutorialPage(
        "Los partidos", "RESULTADO",
        listOf(
            Tip(NewsSprites.BALL, "Tu jugada, tus dedos", "Cuando llega tu ocasión la juegas tú: pegarle a tiempo, dar la fuerza justa, dibujar la gambeta."),
            Tip(NewsSprites.STAR, "De todo un poco", "Mano a mano, tiros libres, córners que pateas tú, voleas en la puerta del área… y algún palo que duele."),
            Tip(NewsSprites.STAR, "La nota final", "Una buena nota sube la confianza del DT, tu fama y tu ánimo."),
            Tip(NewsSprites.BUBBLE, "Rueda de prensa", "Es opcional. Tu temple te salva de las preguntas picantes."),
            Tip(NewsSprites.GLASS, "Tu personalidad", "Cada tono que usas con la prensa arma tu personalidad (en JUGADOR). Cada una tiene su premio."),
            Tip(NewsSprites.PAPER, "Nada se pierde", "Si sales del juego en pleno partido queda guardado: al volver lo sigues o lo das por perdido."),
        ),
        Quiz("Cierras el juego en el minuto 60. ¿Qué pasa?", listOf("Se pierde todo", "Queda guardado"), 1),
    ),
    TutorialPage(
        "Ganarte el puesto", "PRESTAMO",
        listOf(
            Tip(NewsSprites.JERSEY, "Titular, suplente o afuera", "Depende de tu media frente al plantel, la confianza del DT y tu forma."),
            Tip(NewsSprites.CASE, "Grande o chico", "En un club grande el lugar cuesta más; en uno chico juegas antes."),
            Tip(NewsSprites.ARROW, "Préstamos", "Si no juegas, tu club puede prestarte para que sumes minutos."),
        ),
        Quiz("¿Dónde te toca jugar antes?", listOf("En un club grande", "En un club chico"), 1),
    ),
    TutorialPage(
        "Estilo y habilidades", "TU",
        listOf(
            Tip(NewsSprites.STAR, "Tu hexágono", "Seis estadísticas forman un hexágono: su forma es tu estilo (velocista, armador, rematador…)."),
            Tip(NewsSprites.JERSEY, "Encajar suma", "Si tu estilo encaja con el de tu club, el DT confía antes en ti."),
            Tip(NewsSprites.BOOT, "Habilidades", "Al llegar a ciertos valores se desbloquean el caño, la chilena y más. Cada tanto eliges un rasgo."),
        ),
        Quiz("¿Qué define tu estilo de juego?", listOf("La forma del hexágono", "El color de los botines"), 0),
    ),
    TutorialPage(
        "Dinero y premios", "MERCADO",
        listOf(
            Tip(NewsSprites.CASE, "Sueldo y primas", "Cobras una vez por mes, más primas por partido, gol y asistencia. Todo en dólares."),
            Tip(NewsSprites.PAPER, "Tu contrato", "En JUGADOR ves cuánto dura, tu rol y qué te piden para renovar."),
            Tip(NewsSprites.BOOT, "La tienda", "Fama, mejoras, salud y botines. Lo más caro también se alquila."),
            Tip(NewsSprites.COIN, "Premio diario", "Al abrir tu partida cobras el premio del día: siete días seguidos y llega el gordo. Si faltas uno, la racha vuelve a empezar."),
            Tip(NewsSprites.STAR, "Misiones", "En METAS hay tres misiones nuevas cada día."),
            Tip(NewsSprites.COIN, "Premios sorpresa", "Cada gol y cada asistencia dejan monedas al momento. Ganar o entrenar a veces también… y muy de vez en cuando cae el premio gordo."),
        ),
        Quiz("¿Qué día de la racha paga más?", listOf("El primero", "El séptimo"), 1),
    ),
    TutorialPage(
        "Festejos y capitanía", "CHISME",
        listOf(
            Tip(NewsSprites.STAR, "Tu festejo", "En JUGADOR > Tu pinta eliges entre 13 festejos. Lo ves cada vez que metes un gol."),
            Tip(NewsSprites.JERSEY, "La cinta de capitán", "No se elige: te la da el club cuando te ganas el vestuario. En JUGADOR ves qué te falta."),
            Tip(NewsSprites.CROSS, "Se puede perder", "Si te vas, te prestan o el DT deja de confiar en ti, la cinta se queda en el club."),
        ),
        Quiz("¿Cómo consigues la cinta?", listOf("Comprándola en la tienda", "Ganándote el vestuario"), 1),
    ),
    TutorialPage(
        "Clubes reales", "RUMOR",
        listOf(
            Tip(NewsSprites.JERSEY, "Planteles de verdad", "En 14 ligas los nombres y las posiciones son reales; el nivel de cada uno se estima."),
            Tip(NewsSprites.ARROW, "Desde abajo", "En Argentina, del Federal A a la Liga Profesional. En Brasil, Inglaterra, España, Alemania, Italia y Francia, también su segunda."),
            Tip(NewsSprites.GLASS, "Siempre al día", "Al crear la carrera se bajan los planteles actuales (se apaga en Ajustes). Después cambian solos."),
        ),
        Quiz("Los jugadores de un club real son…", listOf("Inventados", "De verdad"), 1),
    ),
    TutorialPage(
        "Copas y mercado", "TITULO",
        listOf(
            Tip(NewsSprites.TROPHY, "Copas", "La copa local y, si clasificas, una internacional. En LIGA ves cómo vas y qué es cada color de la tabla."),
            Tip(NewsSprites.BALL, "Dos torneos", "En Argentina, México y otros países hay Apertura y Clausura."),
            Tip(NewsSprites.STAR, "Noches grandes", "Un título, una clasificación o un clásico salen en la tapa del diario."),
            Tip(NewsSprites.PAPER, "Ofertas", "Al final de la temporada llegan ofertas; a mitad de año abre el mercado de invierno. Lee antes de firmar."),
            Tip(NewsSprites.CASE, "El balance", "Al terminar cada temporada ves el resumen: posición, títulos, copas, ascensos y lo que viene."),
        ),
        Quiz("¿Cuándo llegan las ofertas?", listOf("Al terminar la temporada", "Nunca"), 0),
    ),
)

private val DT_TUTORIAL = listOf(
    TutorialPage(
        "Tu objetivo", "DIRIGENCIA",
        listOf(
            Tip(NewsSprites.CASE, "La dirigencia manda", "Te pone un objetivo por temporada y un presupuesto para fichar."),
            Tip(NewsSprites.CROSS, "La confianza", "Sube si cumples y baja si pierdes lo que debías ganar. Por debajo de 20 te echan (y te llaman otros clubes)."),
            Tip(NewsSprites.PAPER, "Tu carrera", "Empiezas a los 35. No hay estadísticas tuyas: cuentan el plantel, la táctica y tus decisiones."),
            Tip(NewsSprites.ARROW, "Desde abajo", "En Argentina, del Federal A a la Liga Profesional. En Brasil, Inglaterra, España, Alemania, Italia y Francia, también su segunda."),
        ),
        Quiz("La confianza de la dirigencia cae a 15. ¿Qué pasa?", listOf("Te echan", "Nada"), 0),
    ),
    TutorialPage(
        "Tu día a día", "TU",
        listOf(
            Tip(NewsSprites.BOOT, "El plan del día", "En HOY eliges: ataque, defensa, físico, táctica o regenerativo. El día pasa solo."),
            Tip(NewsSprites.ARROW, "Mejoran de a poco", "Cada plan sube a su línea (a los jóvenes, más). Repetirlo en la semana rinde menos."),
            Tip(NewsSprites.CROSS, "La energía", "Un jugador fundido rinde menos y se lesiona. Cada plan muestra cuánto gasta: antes del partido, regenerativo."),
            Tip(NewsSprites.COIN, "Premio diario", "Al abrir tu partida cobras el premio del día: siete días seguidos y llega el gordo. En METAS hay misiones cada día."),
            Tip(NewsSprites.COIN, "Premios sorpresa", "Los goles de tu equipo, las victorias y los entrenamientos a veces dejan monedas al momento… y muy de vez en cuando, el premio gordo."),
            Tip(NewsSprites.BUBBLE, "Tu vida afuera", "A veces la vida te pide decidir. Nadie te dice qué cambia: se nota con el tiempo."),
        ),
        Quiz("Mañana hay partido y el plantel está fundido.", listOf("Físico a fondo", "Regenerativo"), 1),
    ),
    TutorialPage(
        "El once y la táctica", "RESULTADO",
        listOf(
            Tip(NewsSprites.JERSEY, "Arma el once", "En EQUIPO tocas un titular y después al suplente que entra. «Auto» elige a los mejores."),
            Tip(NewsSprites.STAR, "Cada ficha", "Dorsal, media (de 0 a 100) y energía (verde descansado, rojo fundido)."),
            Tip(NewsSprites.PAPER, "La pizarra", "13 formaciones, mentalidad y presión. Arrastra a cada jugador: la altura decide si es defensor, medio o delantero."),
            Tip(NewsSprites.ARROW, "Cohesión", "Sube con los entrenamientos tácticos y los partidos; baja con cada fichaje."),
            Tip(NewsSprites.UP, "La moral", "El ánimo de todo el plantel. Alta, el equipo rinde más; por el piso, rinde menos y el grupo se parte. Ganar, golear, la charla y la prensa la mueven."),
        ),
        Quiz("Cada fichaje nuevo… la cohesión.", listOf("sube", "baja"), 1),
    ),
    TutorialPage(
        "Los partidos", "RESULTADO",
        listOf(
            Tip(NewsSprites.BALL, "Desde el banco", "Cambia la táctica cuando quieras (tarda unos minutos en asimilarse) y haz hasta 5 cambios, varios a la vez."),
            Tip(NewsSprites.BUBBLE, "El entretiempo", "Calma, motivar o sacudir: cada charla rinde distinto según el partido."),
            Tip(NewsSprites.STAR, "Momentos clave", "El partido se frena y decides: cerrar las bandas, ir a buscarlo, perder tiempo…"),
            Tip(NewsSprites.TROPHY, "Tu nota", "Se compara lo que sacaste con los puntos que se esperaban de tu equipo."),
            Tip(NewsSprites.GLASS, "Rueda de prensa", "Después del partido puedes hablar con la prensa. Tu tono arma tu personalidad (en HISTORIA) y cada una tiene su premio."),
            Tip(NewsSprites.PAPER, "Nada se pierde", "Si sales del juego en pleno partido queda guardado: al volver lo sigues o lo das por perdido."),
        ),
        Quiz("¿Cuántos cambios puedes hacer?", listOf("3", "5"), 1),
    ),
    TutorialPage(
        "Mercado y cuerpo técnico", "MERCADO",
        listOf(
            Tip(NewsSprites.CASE, "Las ventanas", "El mercado abre la primera semana, a mitad de temporada y en la pretemporada."),
            Tip(NewsSprites.GLASS, "Buscar", "Por nombre, club o país. Filtra por puesto y con «Me alcanza» ves lo que puedes pagar."),
            Tip(NewsSprites.ARROW, "Vender", "Cobras el 60% de lo que vale y su sueldo deja de pesar. El plantel no baja de 16."),
            Tip(NewsSprites.STAR, "Cantera y cuerpo técnico", "Un juvenil gratis por ventana. Con tu sueldo contratas cuerpo técnico, para siempre."),
        ),
        Quiz("Vendes a un jugador que vale US$ 1.000.000. ¿Cuánto cobras?", listOf("US$ 600.000", "US$ 1.000.000"), 0),
    ),
    TutorialPage(
        "Negociar", "CHISME",
        listOf(
            Tip(NewsSprites.BUBBLE, "A la mesa", "Al club le ofreces un pase; al jugador, sueldo, años, prima y rol. Tres intentos por ventana."),
            Tip(NewsSprites.GLASS, "Lo que pesa", "Alguien de otro continente pide más; un club grande convence solo. El ojeador te lo anticipa."),
            Tip(NewsSprites.PAPER, "Las reglas de cada liga", "Inscriptos, extranjeros, masa salarial y tope de gasto: están en MERCADO."),
        ),
        Quiz("¿Cuántas propuestas puedes hacer por un jugador en una ventana?", listOf("Tres", "Las que quieras"), 0),
    ),
    TutorialPage(
        "Títulos y ofertas", "TITULO",
        listOf(
            Tip(NewsSprites.TROPHY, "A la vitrina", "Copa, liga, torneo corto o ascenso: lo festejas, el club cobra un premio y va a tu vitrina en HISTORIA."),
            Tip(NewsSprites.STAR, "Noches grandes", "Una clasificación o un clásico salen en la tapa del diario."),
            Tip(NewsSprites.PAPER, "Fin de temporada", "La dirigencia revisa el objetivo y tu contrato. Una gran campaña atrae a clubes más grandes."),
            Tip(NewsSprites.CROSS, "A mitad de año", "También hay revisión: muy abajo te echan; muy arriba te tientan."),
            Tip(NewsSprites.CASE, "El balance", "Al terminar cada temporada ves el resumen: posición, títulos, copas, ascensos y lo que viene."),
        ),
        Quiz("Ganaste una copa. ¿Adónde va?", listOf("A tu vitrina", "Al depósito"), 0),
    ),
)

/** Lo que se dice al acertar la pregunta rápida (una al azar). */
private val PRAISE = listOf("¡Golazo!", "¡Bien ahí!", "¡Exacto!", "¡De primera!")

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
    if (step >= 2) {
        Tutorial(vm, pages, step)
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(18.dp)) {
        if (step == 0) {
            if (c.isManager) ManagerWindow(vm) else StatsWindow(vm)
        } else {
            AskTutorial(vm, pages.size)
        }
    }
}

/**
 * Las páginas del tutorial: un dibujo arriba, consejos cortos que entran de a uno y una pregunta rápida para jugar. Se
 * pasa con los botones o deslizando.
 */
@Composable
private fun Tutorial(vm: GameViewModel, pages: List<TutorialPage>, step: Int) {
    val c = vm.career ?: return
    val index = (step - 2).coerceIn(0, pages.lastIndex)
    val last = index == pages.lastIndex
    val fx = rememberFx(withCountdown = false, seed = 11L)
    var forward by remember { mutableStateOf(true) }
    fun go(to: Int) {
        if (to < 0) return
        if (to > pages.lastIndex) {
            vm.finishIntro()
            return
        }
        forward = to > index
        GameAudio.play(Sfx.WHOOSH)
        vm.introStep = to + 2
    }
    FxHost(fx, Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp)
                .pointerInput(index) {
                    var drag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { drag = 0f },
                        onDragEnd = { if (drag < -90f) go(index + 1) else if (drag > 90f) go(index - 1) },
                    ) { _, dx -> drag += dx }
                },
        ) {
            // Barra de avance: un tramo por página.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    pages.indices.forEach { i ->
                        Box(Modifier.weight(1f).height(6.dp).clip(PxShape).background(if (i <= index) C.Lime else C.Surface2))
                    }
                }
                Hspace(12.dp)
                Text("Saltar ›", style = T.Body.copy(color = C.Muted), modifier = Modifier.tapClickable(onClick = vm::finishIntro).padding(4.dp))
            }
            Vspace(10.dp)
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally(tween(280)) { w -> w * dir } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(280)) { w -> -w * dir } + fadeOut(tween(180)))
                },
                modifier = Modifier.weight(1f),
                label = "tutorial",
            ) { i -> TutorialPageView(c, pages[i], i, pages.size, fx) }
            Vspace(10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (index > 0) SecondaryButton("‹") { go(index - 1) }
                PrimaryButton(if (last) "¡A jugar!" else "Siguiente ›", Modifier.weight(1f)) { go(index + 1) }
            }
        }
    }
}

@Composable
private fun TutorialPageView(c: com.goalfromme.model.Career, page: TutorialPage, index: Int, total: Int, fx: Fx) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth()) {
            NewsArt(page.art, Color(c.club.primary), Color(c.club.secondary), index * 977 + 13, Modifier.fillMaxWidth().clip(PxShape))
            Box(Modifier.align(Alignment.TopStart).padding(8.dp).clip(PxShape).background(C.Amber).padding(horizontal = 8.dp, vertical = 4.dp)) {
                Text("${index + 1} / $total", style = T.Label.copy(fontSize = 8.sp, color = C.Ink))
            }
        }
        Vspace(8.dp)
        Text(up(page.title), style = T.Display.copy(fontSize = 40.sp, lineHeight = 42.sp, color = C.Lime))
        Vspace(8.dp)
        page.tips.forEachIndexed { i, tip -> TipRow(tip, i) }
        Vspace(6.dp)
        QuizCard(page.quiz, fx)
    }
}

/** Un consejo que entra deslizándose, un poco después del anterior. */
@Composable
private fun TipRow(tip: Tip, order: Int) {
    val show = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(120L + order * 170L)
        show.animateTo(1f, spring(dampingRatio = .65f, stiffness = Spring.StiffnessMediumLow))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .graphicsLayer {
                alpha = show.value.coerceIn(0f, 1f)
                translationX = (1f - show.value) * 160f
            }
            .clip(PxShape)
            .background(C.Surface)
            .border(2.dp, C.Line, PxShape)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(PxShape).background(C.Bg).padding(6.dp), contentAlignment = Alignment.Center) {
            PixelIcon(tip.icon, Modifier.fillMaxWidth())
        }
        Hspace(12.dp)
        Column(Modifier.weight(1f)) {
            Text(tip.head, style = T.Title.copy(fontSize = 22.sp, lineHeight = 24.sp, color = C.Lime))
            Text(tip.text, style = T.Small.copy(color = C.Text))
        }
    }
}

/** La pregunta rápida: se toca una respuesta y el juego festeja (o muestra cuál era). No hace falta contestarla para seguir. */
@Composable
private fun QuizCard(q: Quiz, fx: Fx) {
    var picked by remember { mutableStateOf<Int?>(null) }
    val praise = remember { PRAISE.random() }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(PxShape)
            .background(C.Surface)
            .border(3.dp, C.Amber, PxShape)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PixelIcon(NewsSprites.BUBBLE, Modifier.size(24.dp))
            Hspace(8.dp)
            SectionLabel("Pregunta rápida")
        }
        Vspace(6.dp)
        Text(q.question, style = T.Title.copy(fontSize = 22.sp, lineHeight = 24.sp))
        Vspace(8.dp)
        q.options.forEachIndexed { i, o ->
            val p = picked
            val right = i == q.right
            val bg = when {
                p == null -> C.Bg
                right -> C.Lime
                i == p -> C.Red
                else -> C.Bg
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(PxShape)
                    .background(bg)
                    .border(2.dp, if (p == null) C.Line else bg, PxShape)
                    .tapClickable(enabled = p == null) {
                        picked = i
                        if (right) {
                            GameAudio.play(Sfx.PERFECT)
                            fx.confetti(45)
                        } else {
                            GameAudio.play(Sfx.BAD)
                            fx.shake(.5f)
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                Text(o, style = T.Body.copy(color = if (p != null && (right || i == p)) C.Ink else C.Text))
            }
        }
        picked?.let { p ->
            Text(
                if (p == q.right) praise else "Casi. Era: ${q.options[q.right]}",
                style = T.Title.copy(color = if (p == q.right) C.Lime else C.Amber),
            )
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
                "Son $pages pantallas cortas, con dibujos y una pregunta rápida en cada una: la dirigencia, el plantel, la táctica, " +
                    "los partidos y el mercado. Después lo puedes volver a ver desde la pestaña Equipo."
            } else {
                "Son $pages pantallas cortas, con dibujos y una pregunta rápida en cada una: cómo entrenas, cómo se juegan los " +
                    "partidos, cómo ganarte el puesto, el dinero y las copas. Después lo puedes volver a ver desde la pestaña Jugador."
            },
            style = T.Body,
        )
    }
    PrimaryButton("Sí, ver el tutorial") { vm.introStep = 2 }
    Vspace(8.dp)
    SecondaryButton("No, ya sé jugar", Modifier.fillMaxWidth(), onClick = vm::finishIntro)
}
