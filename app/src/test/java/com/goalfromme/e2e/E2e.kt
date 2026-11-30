package com.goalfromme.e2e

import android.content.Context
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.click
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.goalfromme.GameViewModel
import com.goalfromme.Screen
import org.junit.Assert.assertNotNull
import com.goalfromme.MainActivity
import org.robolectric.Shadows.shadowOf
import java.time.Duration

/**
 * Lo que comparten los tests de punta a punta: abrir el juego, dejar pasar el tiempo, tocar botones por su texto y leer
 * el estado del [GameViewModel] para comprobar a qué pantalla se llegó.
 *
 * El juego tiene animaciones que no terminan nunca (los jugadores del título, la tribuna), así que Compose nunca queda
 * "quieto": el reloj no corre solo, lo adelanta [advance] cuadro a cuadro junto con el de Android.
 */
class E2e(val rule: ComposeTestRule) {
    lateinit var scenario: ActivityScenario<MainActivity>
    lateinit var vm: GameViewModel

    /** Cuántas ruedas de prensa respondió [answerPress] hasta volver al resumen. */
    var pressesAnswered = 0
        private set

    /** Abre el juego como si fuera la primera vez, sin Internet (los planteles salen de la foto que trae la app). */
    fun launch(): E2e {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // Cada caso empieza de cero: Robolectric puede dejar los archivos del caso anterior, y el guardado en segundo plano
        // puede tener escrituras pendientes de ese caso (delete espera a que terminen).
        for (slot in 1..2) com.goalfromme.data.SaveStore(ctx, slot).delete()
        ctx.filesDir.listFiles()?.forEach { it.deleteRecursively() }
        for (prefs in listOf("settings", "reminders", "audio", "i18n")) ctx.getSharedPreferences(prefs, Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("squadsOnline", false).commit()
        rule.mainClock.autoAdvance = false
        forgetOldApplication()
        // En el teléfono WorkManager (los avisos) arranca solo con la app; Robolectric no corre ese arranque automático.
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(ctx)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { vm = ViewModelProvider(it)[GameViewModel::class.java] }
        check(vm.getApplication<android.app.Application>() === ctx) { "El ViewModel quedó con la Application de otro caso" }
        advance(300)
        return this
    }

    /**
     * La fábrica de ViewModels de Android guarda en una variable estática la primera Application que ve. En un teléfono hay
     * una sola, pero Robolectric crea una por caso: sin esto, el GameViewModel del segundo caso guardaba y leía las
     * partidas en la carpeta del primero.
     */
    private fun forgetOldApplication() {
        val cls = ViewModelProvider.AndroidViewModelFactory::class.java
        for (f in cls.declaredFields.toList() + cls.declaredClasses.flatMap { it.declaredFields.toList() }) {
            if (java.lang.reflect.Modifier.isStatic(f.modifiers) && f.type == cls) {
                f.isAccessible = true
                f.set(null, null)
            }
        }
    }

    /** Deja pasar [ms] milisegundos: cuadros de Compose, tareas del hilo principal y trabajo en segundo plano. */
    fun advance(ms: Long) {
        var left = ms
        while (left > 0) {
            val step = minOf(16L, left)
            rule.mainClock.advanceTimeBy(step)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            left -= step
        }
        rule.waitForIdle()
    }

    /** Espera (en tiempo del juego) hasta que se cumpla [cond]; falla con [what] si no pasa en [maxMs]. */
    fun waitUntil(what: String, maxMs: Long = 20_000, cond: () -> Boolean) {
        var waited = 0L
        while (!cond()) {
            if (waited >= maxMs) throw AssertionError("No pasó: $what (pantalla ${vm.screen}). Se ve:\n${visibleTexts().joinToString(" | ")}")
            // El trabajo pesado corre en otros hilos con el reloj real: se le da un respiro.
            Thread.sleep(2)
            advance(50)
            waited += 50
        }
    }

    /** Espera a que se vaya la barra de carga. */
    fun waitLoading(maxMs: Long = 60_000) = waitUntil("terminar la carga", maxMs) { vm.loading == null }

    fun exists(text: String, substring: Boolean = false): Boolean = count(text, substring) > 0

    /** Cuántos textos en pantalla dicen [text] (sin distinguir mayúsculas). */
    fun count(text: String, substring: Boolean = false): Int =
        rule.onAllNodes(hasOwnText(text, substring), useUnmergedTree = true).fetchSemanticsNodes().size

    /** Espera a que aparezca alguno de [texts] (como botón) y devuelve cuál. */
    fun waitFor(vararg texts: String, maxMs: Long = 5000): String {
        var waited = 0L
        while (true) {
            texts.firstOrNull { existsClickable(it) }?.let { return it }
            if (waited >= maxMs) throw AssertionError("No apareció ninguno de ${texts.toList()} en ${vm.screen}. Se ve:\n${visibleTexts().joinToString(" | ")}")
            advance(100)
            waited += 100
        }
    }

    /**
     * El nodo que se puede tocar y contiene [text] (el botón entero, no solo su texto). Como Playwright, si todavía no está
     * espera hasta [waitMs] de tiempo de juego a que aparezca (una pantalla nueva tarda unos cuadros en dibujarse).
     */
    fun node(text: String, substring: Boolean = false, index: Int = 0, waitMs: Long = 3000): SemanticsNodeInteraction {
        var waited = 0L
        while (true) {
            // El botón más interno: si un panel clickeable (por ejemplo el fondo de una hoja, que la cierra) contiene al
            // botón, se toca el botón y no el panel.
            val all = rule.onAllNodes(hasClickAction() and hasTextDeep(text, substring)).fetchSemanticsNodes()
            val ids = all.map { it.id }.toSet()
            val inner = all.filter { n -> descendants(n).none { it.id in ids } }
            if (inner.size > index) {
                val id = inner[index].id
                return rule.onNode(androidx.compose.ui.test.SemanticsMatcher("nodo $id") { it.id == id })
            }
            if (waited >= waitMs) break
            advance(100)
            waited += 100
        }
        val roots = runCatching { rule.onAllNodes(isRoot()).fetchSemanticsNodes().size }.getOrDefault(-1)
        throw AssertionError("No encontré \"$text\" en la pantalla ${vm.screen} (raíces $roots). Se ve:\n${visibleTexts().joinToString(" | ")}")
    }

    /** Toca el botón con [text]; si está fuera de la pantalla, primero lleva el scroll hasta él. */
    fun tap(text: String, substring: Boolean = false, index: Int = 0, settle: Long = 450) {
        // Se usa la acción de clic de la accesibilidad: funciona aunque el botón haya quedado abajo, fuera de la pantalla
        // (desplazar con animación no termina nunca con el reloj manejado a mano).
        val n = node(text, substring, index)
        // Un dedo no puede apretar un botón deshabilitado: la acción de accesibilidad sí, así que se respeta a mano.
        if (n.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Disabled) == null) n.performSemanticsAction(SemanticsActions.OnClick)
        // Las acciones que avanzan la historia ignoran un segundo toque pegado (400 ms): se deja pasar ese tiempo.
        advance(settle)
    }

    fun tapIfPresent(text: String, substring: Boolean = false, settle: Long = 450): Boolean {
        if (!existsClickable(text, substring)) return false
        tap(text, substring, settle = settle)
        return true
    }

    fun existsClickable(text: String, substring: Boolean = false): Boolean =
        // (ver node: cuenta cualquier clickeable que lo contenga)
        rule.onAllNodes(hasClickAction() and hasTextDeep(text, substring)).fetchSemanticsNodes().isNotEmpty()

    /** Para depurar: el texto de cada cosa que se puede tocar. */
    fun clickables(): List<String> = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().map { n ->
        val dis = n.config.getOrNull(SemanticsProperties.Disabled) != null
        (if (dis) "[off]" else "") + textsOfNode(n).joinToString("/")
    }

    /** Todos los textos en pantalla (para los mensajes de error). */
    fun visibleTexts(): List<String> = runCatching {
        rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher("texto") { true }, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.Text)?.map { t -> t.text } ?: emptyList() }
            .filter { it.isNotBlank() }
            .distinct()
    }.getOrDefault(emptyList())

    /**
     * Cierra lo que se pone encima del menú (bienvenida, festejo de un título, resumen de temporada, tapas del diario),
     * tocando el botón de cada uno, hasta que no quede nada. Los avisos chicos (logros, premios) se van solos.
     */
    fun clearOverlays(max: Int = 40) {
        repeat(max) {
            advance(200)
            val c = vm.career
            val calm = vm.screen == Screen.Hub || vm.screen == Screen.PostMatch
            when {
                vm.loading != null -> waitLoading()
                vm.pendingLive != null && vm.screen == Screen.Hub -> return
                vm.showWelcome && vm.screen == Screen.Hub -> {
                    if (!tapIfPresent("Cobrar", substring = true)) tapIfPresent("Ahora no")
                    advance(400)
                    tapIfPresent("¡A jugar!")
                }
                c?.dt?.pendingTrophy != null && c.isManager && calm -> { advance(2500); tap("¡A festejar!") }
                c?.seasonReview?.ready == true && calm -> {
                    if (!tapIfPresent("¡Vamos por otra!")) tap("Cerrar")
                }
                vm.headlines.isNotEmpty() && (calm || vm.screen == Screen.PreMatch) -> {
                    // El botón aparece cuando termina de girar la tapa.
                    advance(2500)
                    if (!tapIfPresent("¡Vamos!")) tap("A la cancha")
                }
                else -> {
                    // Logros y premios sorpresa: se van solos a los pocos segundos.
                    if (vm.achievementQueue.isEmpty() && vm.bonusToast == null) return
                    advance(1000)
                }
            }
        }
        throw AssertionError("Quedó algo tapando el menú: ${visibleTexts().take(30)}")
    }

    fun career() = vm.career ?: throw AssertionError("No hay carrera abierta")

    /** Escribe en el campo de texto cuya etiqueta es [label]. */
    fun type(label: String, text: String) {
        val f = rule.onNode(androidx.compose.ui.test.hasSetTextAction() and hasText(label), useUnmergedTree = false)
        f.performTextClearance()
        f.performTextInput(text)
        advance(100)
    }

    /**
     * Crea una carrera desde la pantalla de título, pasando por los cuatro pasos de la creación. [club] es el club real
     * (null = empezar de abajo con clubes inventados). Termina en la intro.
     */
    fun createCareer(
        manager: Boolean = false,
        first: String = "Lionel",
        last: String = "Prueba",
        slot: Int = 0,
        league: String? = null,
        club: String? = null,
    ) {
        // Cada ranura vacía tiene su botón: el índice cuenta solo las vacías que hay antes.
        tap("Empezar mi historia", index = (0 until slot).count { vm.slots[it] == null && !vm.damagedSlots[it] })
        waitUntil("abrir la creación") { vm.screen == Screen.Creation }
        if (manager) tap("Director técnico")
        type("Nombre", first)
        type("Apellido", last)
        tap("Siguiente")
        tap("Siguiente")
        tap("Siguiente")
        if (club != null) {
            tap(if (manager) "Dirigir un club real" else "Fichar por un club real")
            tap(league!!, substring = true)
            tap(club)
        }
        tap("Empezar la historia")
        waitUntil("crear el mundo", 120_000) { vm.screen == Screen.Intro && vm.loading == null }
    }

    /** De la intro (ficha y pregunta del tutorial) al menú, sin ver el tutorial. */
    fun skipIntro() {
        var guard = 0
        while (waitFor("Continuar", "No, ya sé jugar") == "Continuar") {
            tap("Continuar")
            if (++guard > 4) throw AssertionError("La intro no llega a la pregunta del tutorial")
        }
        tap("No, ya sé jugar")
        waitUntil("llegar al menú") { vm.screen == Screen.Hub }
        clearOverlays()
    }

    /** Va a una pestaña del menú inferior por su nombre (HOY, JUGADOR, LIGA…). */
    fun tab(name: String) {
        tap(name)
        advance(300)
    }

    /**
     * Si hay ofertas de otros clubes, se queda en el suyo (el botón de rechazar). Sin club (DT echado o jugador libre)
     * firma la primera. Devuelve true si había ofertas.
     */
    fun handleOffers(): Boolean {
        if (career().pendingOffers.isEmpty()) return false
        val stay = listOf("Me quedo en", "No firmo", "No me interesa", "Rechazo la cesión").firstOrNull { existsClickable(it, substring = true) }
        if (stay != null) {
            tap(stay, substring = true)
        } else {
            tap(waitFor("Firmar", "Renovar", "Aceptar la cesión"))
            // Puede abrirse el contrato para confirmar, y después la escena de la firma (se cierra sola).
            listOf("Firmar", "Firmar el contrato", "Aceptar").forEach { tapIfPresent(it) }
            advance(6000)
        }
        clearOverlays()
        return true
    }

    /** Si hay un evento del día (dos opciones), elige la primera. */
    fun resolveEventIfAny(): Boolean {
        val e = vm.career?.pendingEvent ?: return false
        tap(e.optionA)
        clearOverlays()
        return true
    }

    /**
     * Juega un día de la historia del jugador desde el menú: si hay partido lo juega entero; si está lesionado va a
     * kinesiología; si no, descansa. Devuelve true si hubo partido.
     */
    fun playerDay(train: Boolean = false): Boolean {
        clearOverlays()
        if (vm.screen != Screen.Hub) throw AssertionError("Se esperaba el menú y está ${vm.screen}")
        if (vm.hubTab != 0) tab("HOY")
        if (handleOffers()) return false
        if (resolveEventIfAny()) return false
        val c = career()
        if (c.retired) return false
        val day = c.day
        if (c.hasMatchToday) {
            playPlayerMatch()
            return true
        }
        when {
            c.player.injuryDays > 0 -> tap("Kinesiología y avanzar el día")
            train && c.player.energy > 45f -> simulateTraining("Pase")
            else -> tap("Descanso")
        }
        waitUntil("avanzar el día") { (vm.career?.day ?: day) != day || vm.career?.pendingEvent != null }
        return false
    }

    /** Abre un entrenamiento y lo da por jugado con nota C (sin el minijuego). */
    fun simulateTraining(activity: String) {
        tap(activity)
        waitUntil("abrir el entrenamiento") { vm.screen == Screen.Training }
        tap("Simular la sesión (nota C)")
        waitUntil("ver la nota") { vm.trainingGrade != null }
        tap("Seguir")
        waitUntil("volver al menú") { vm.screen == Screen.Hub }
    }

    /**
     * Juega el minijuego de entrenamiento abierto como lo haría alguien apurado: toques y deslizamientos en lugares al
     * azar (con una semilla fija) hasta que el juego da la nota.
     */
    fun playMiniGame(maxMs: Long = 240_000, seed: Int = 7) {
        val rnd = kotlin.random.Random(seed)
        var waited = 0L
        while (vm.trainingGrade == null) {
            if (waited > maxMs) throw AssertionError("El minijuego no termina. Se ve: ${visibleTexts().take(20)}")
            runCatching {
                rule.onRoot().performTouchInput {
                    val x = width * (.1f + .8f * rnd.nextFloat())
                    val y = height * (.15f + .75f * rnd.nextFloat())
                    when (rnd.nextInt(4)) {
                        0 -> swipe(androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Offset(width * rnd.nextFloat(), height * .2f), 200)
                        1 -> { down(androidx.compose.ui.geometry.Offset(x, y)); advanceEventTime(350); up() }
                        else -> click(androidx.compose.ui.geometry.Offset(x, y))
                    }
                }
            }
            advance(250)
            waited += 250
        }
    }

    /**
     * Del menú a la previa del partido del día, con lo que la tape ya cerrado. Primero espera la barra de carga
     * ("Preparando el partido"): con la suite entera corriendo puede pasar los 20 segundos de espera normales.
     */
    fun goToPreMatch() {
        tap("Ir al estadio")
        waitLoading()
        waitUntil("llegar a la previa", 30_000) { vm.screen == Screen.PreMatch }
        clearOverlays()
    }

    /** Elige la velocidad x4 del partido en curso, si está a la vista. */
    fun fastForward() {
        tapIfPresent("x4", settle = 50)
    }

    /**
     * Juega el partido del día del jugador de punta a punta sin tocar las jugadas (se resuelven solas al vencer el
     * tiempo de cada gesto), con o sin rueda de prensa, y vuelve al menú.
     */
    fun playPlayerMatch(press: Boolean = false) {
        if (!com.goalfromme.engine.CareerEngine.canPlayToday(career())) {
            // Lesionado o suspendido: no se juega, se ve el resultado desde afuera y pasa el día.
            val day = career().day
            tap("Ver el resultado")
            waitUntil("pasar el día del partido sin jugar") { career().day != day }
            assertNotNull("Debería contar cómo salió el partido", vm.message)
            clearOverlays()
            return
        }
        tap("Ir al estadio")
        waitUntil("llegar a la previa o al resumen", 30_000) { vm.screen == Screen.PreMatch || vm.screen == Screen.PostMatch }
        if (vm.screen == Screen.PreMatch) {
            clearOverlays()
            tap("Empezar el partido")
            waitUntil("empezar el partido") { vm.screen == Screen.Match }
            var guard = 0
            while (vm.screen == Screen.Match) {
                fastForward()
                when {
                    existsClickable("Segundo tiempo") -> tap("Segundo tiempo")
                    existsClickable("Ver cómo jugaste") -> tap("Ver cómo jugaste")
                    else -> advance(500)
                }
                if (++guard > 3000) throw AssertionError("El partido no termina: ${vm.engine?.clock}")
            }
        }
        waitUntil("ver el resumen", 30_000) { vm.screen == Screen.PostMatch }
        clearOverlays()
        if (press && existsClickable("Rueda de prensa (opcional)")) answerPress()
        tap("Seguir con mi historia")
        waitUntil("volver al menú") { vm.screen == Screen.Hub }
        clearOverlays()
    }

    /** Responde todas las preguntas de la rueda de prensa con la primera opción. */
    fun answerPress() {
        tap("Rueda de prensa (opcional)")
        waitUntil("entrar a la sala de prensa") { vm.screen == Screen.Press }
        var guard = 0
        while (vm.screen == Screen.Press) {
            if (vm.pressAnswer == null) {
                val q = vm.pressQuestions.getOrNull(vm.pressIndex) ?: throw AssertionError("Prensa sin pregunta ${vm.pressIndex}")
                advance(1500)
                tap(q.options.first().text, substring = true)
            } else {
                advance(800)
                if (!tapIfPresent("Siguiente pregunta")) tap("Salir de la sala")
            }
            if (++guard > 20) throw AssertionError("La rueda de prensa no termina")
        }
        waitUntil("volver al resumen") { vm.screen == Screen.PostMatch }
        pressesAnswered++
    }

    /** Un día de la historia del DT: si hay partido lo dirige; si no, entrena con [plan]. Devuelve true si hubo partido. */
    fun managerDay(plan: String = "Táctica"): Boolean {
        clearOverlays()
        if (vm.screen != Screen.Hub) throw AssertionError("Se esperaba el menú y está ${vm.screen}")
        if (vm.hubTab != 0) tab("HOY")
        if (handleOffers()) return false
        if (resolveEventIfAny()) return false
        val c = career()
        if (c.dt?.sacked == true) throw AssertionError("Echaron al DT y no hay ofertas")
        val day = c.day
        if (c.hasMatchToday) {
            playManagerMatch()
            return true
        }
        tap(plan)
        waitUntil("avanzar el día") { (vm.career?.day ?: day) != day || vm.career?.pendingEvent != null }
        return false
    }

    /** Dirige el partido del día: charla del entretiempo, decisiones del banco (la primera opción) y el resumen. */
    fun playManagerMatch(press: Boolean = false, talk: String = "Motivar") {
        tap("Ir al estadio")
        waitUntil("llegar a la previa", 30_000) { vm.screen == Screen.PreMatch || vm.screen == Screen.PostMatch }
        if (vm.screen == Screen.PreMatch) {
            clearOverlays()
            tap("Empezar el partido")
            waitUntil("empezar el partido") { vm.screen == Screen.Match }
            var guard = 0
            while (vm.screen == Screen.Match) {
                fastForward()
                val e = vm.dtEngine
                val d = e?.decision
                when {
                    d != null && existsClickable(d.options.first().label) -> tap(d.options.first().label)
                    existsClickable(talk) -> tap(talk)
                    existsClickable("Segundo tiempo") -> tap("Segundo tiempo")
                    existsClickable("Ver el resumen") -> tap("Ver el resumen")
                    else -> advance(500)
                }
                if (++guard > 3000) throw AssertionError("El partido del DT no termina: ${e?.clock}")
            }
        }
        waitUntil("ver el resumen", 30_000) { vm.screen == Screen.PostMatch }
        clearOverlays()
        if (press && existsClickable("Rueda de prensa (opcional)")) answerPress()
        tap("Seguir con mi historia")
        waitUntil("volver al menú") { vm.screen == Screen.Hub }
        clearOverlays()
    }

    /** El botón atrás del teléfono. */
    fun pressBack() {
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        advance(400)
    }

    /** Del menú a la pantalla de inicio con el botón "Volver al menú" (en JUGADOR, o en EQUIPO › DT para el DT). */
    fun goToTitle() {
        clearOverlays()
        if (career().isManager) {
            tab("EQUIPO")
            tap("DT")
        } else {
            tab("JUGADOR")
            tap("Perfil")
        }
        tap("Volver al menú")
        waitUntil("volver al inicio") { vm.screen == Screen.Title }
    }

    /** Desde el inicio, sigue la partida de la ranura [slot] (pasa por la barra de carga). */
    fun continueSlot(slot: Int) {
        tap("Continuar", index = (0 until slot).count { vm.slots[it] != null })
        waitLoading()
        waitUntil("abrir la partida") { vm.screen == Screen.Hub }
    }

    /** Cierra la app (como deslizarla de recientes) y la vuelve a abrir: el ViewModel nuevo lee lo guardado. */
    fun relaunch() {
        scenario.close()
        advance(100)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { vm = ViewModelProvider(it)[GameViewModel::class.java] }
        advance(300)
    }

    companion object {
        fun hasOwnText(text: String, substring: Boolean) =
            androidx.compose.ui.test.SemanticsMatcher("dice \"$text\"") { n ->
                (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()).any { if (substring) it.contains(text, ignoreCase = true) else it.equals(text, ignoreCase = true) }
            }

        /** El texto pedido y, si el juego está en otro idioma, su traducción (los tests se escriben en español). */
        private fun variants(text: String): List<String> =
            listOf(text, com.goalfromme.i18n.I18n.tr(text)).distinct()

        fun hasTextDeep(text: String, substring: Boolean): androidx.compose.ui.test.SemanticsMatcher {
            val vs = variants(text)
            return androidx.compose.ui.test.SemanticsMatcher("contiene \"$text\"") { n ->
                textsOf(n).any { t -> vs.any { v -> if (substring) t.contains(v, ignoreCase = true) else t.equals(v, ignoreCase = true) } }
            }
        }

        private fun descendants(n: SemanticsNode): List<SemanticsNode> = n.children.flatMap { listOf(it) + descendants(it) }

        fun textsOfNode(n: SemanticsNode) = textsOf(n)

        private fun textsOf(n: SemanticsNode): List<String> =
            (n.config.getOrNull(SemanticsProperties.Text)?.map { it.text } ?: emptyList()) + n.children.flatMap { textsOf(it) }
    }
}
