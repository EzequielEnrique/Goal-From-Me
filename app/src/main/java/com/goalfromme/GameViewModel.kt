package com.goalfromme

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.goalfromme.data.SaveStore
import com.goalfromme.engine.Activity
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.DayReport
import com.goalfromme.engine.Grade
import com.goalfromme.engine.Press
import com.goalfromme.engine.PressOption
import com.goalfromme.engine.PressQuestion
import com.goalfromme.engine.PressResult
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.MatchReport
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.Palette
import com.goalfromme.model.Trait
import com.goalfromme.model.TransferOffer
import kotlin.random.Random

sealed interface Screen {
    data object Title : Screen
    data object Creation : Screen
    data object Intro : Screen
    data object Hub : Screen
    data object PreMatch : Screen
    data object Match : Screen
    data object PostMatch : Screen
    data object Training : Screen
    data object Press : Screen
}

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val stores = listOf(SaveStore(app, 1), SaveStore(app, 2))
    private val store get() = stores[activeSlot]

    var screen by mutableStateOf<Screen>(Screen.Title)
        private set
    /** Las dos partidas guardadas (null = ranura vacía). */
    var slots by mutableStateOf(stores.map { it.load() })
        private set
    var activeSlot by mutableStateOf(0)
        private set
    var career by mutableStateOf<Career?>(null)
        private set
    var lastDay by mutableStateOf<DayReport?>(null)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var engine by mutableStateOf<MatchEngine?>(null)
        private set
    var report by mutableStateOf<MatchReport?>(null)
        private set
    /** Cómo estaban las estadísticas antes del partido: para mostrar lo que subió. */
    var hubTab by mutableStateOf(0)

    // ---- minijuego de entrenamiento
    var trainingActivity by mutableStateOf<Activity?>(null)
        private set
    var trainingIntensity by mutableStateOf(Intensity.NORMAL)
        private set
    /** Cuando ya se jugó: la nota y lo que dejó la sesión. */
    var trainingGrade by mutableStateOf<Grade?>(null)
        private set
    var trainingScore by mutableStateOf(0f)
        private set

    // ---- rueda de prensa (opcional, después del partido)
    var pressQuestions by mutableStateOf<List<PressQuestion>>(emptyList())
        private set
    var pressIndex by mutableStateOf(0)
        private set
    /** La respuesta ya dada a la pregunta actual (se muestra la reacción antes de pasar a la siguiente). */
    var pressAnswer by mutableStateOf<Pair<PressOption, PressResult>?>(null)
        private set
    var pressTotals by mutableStateOf(Triple(0f, 0f, 0f))
        private set
    var pressDone by mutableStateOf(false)
        private set


    /** Paso de la introducción: 0 ficha del jugador, 1 pregunta del tutorial, 2.. páginas del tutorial. */
    var introStep by mutableStateOf(0)
    var introFromHub by mutableStateOf(false)

    fun finishIntro() {
        introFromHub = false
        hubTab = 0
        screen = Screen.Hub
    }

    /** Volver a ver el tutorial desde el menú. */
    fun openTutorial() {
        introFromHub = true
        introStep = 2
        screen = Screen.Intro
    }

    /** Habilidades recién desbloqueadas, pendientes de mostrar. */
    var newSkills by mutableStateOf<List<com.goalfromme.model.Skill>>(emptyList())
        private set

    fun dismissSkills() {
        newSkills = emptyList()
    }

    private fun update(c0: Career) {
        val fresh = CareerEngine.newSkills(c0)
        val c = if (fresh.isEmpty()) c0 else CareerEngine.registerSkills(c0)
        if (fresh.isNotEmpty()) newSkills = newSkills + fresh
        career = c
        store.save(c)
        slots = slots.toMutableList().also { it[activeSlot] = c }
    }

    /** Empezar una historia nueva en la ranura [slot] (si había una, se pisa). */
    fun goCreate(slot: Int) {
        activeSlot = slot
        screen = Screen.Creation
    }

    fun goBackToTitle() {
        screen = Screen.Title
    }

    /** Seguir con la partida guardada en la ranura [slot]. */
    fun continueSlot(slot: Int) {
        val c = slots.getOrNull(slot) ?: return
        activeSlot = slot
        career = c
        lastDay = null
        message = null
        hubTab = 0
        screen = Screen.Hub
    }

    fun deleteSlot(slot: Int) {
        stores[slot].delete()
        slots = slots.toMutableList().also { it[slot] = null }
        if (activeSlot == slot) career = null
    }

    fun startCareer(input: NewPlayerInput) {
        lastDay = null
        message = null
        hubTab = 0
        update(WorldGen.newCareer(input, System.nanoTime()))
        introStep = 0
        introFromHub = false
        screen = Screen.Intro
    }

    fun doActivity(activity: Activity, intensity: Intensity) {
        val c = career ?: return
        val day = CareerEngine.doActivity(c, activity, intensity)
        lastDay = day
        message = null
        update(day.career)
    }

    /** Entrenar abre el minijuego de esa actividad; descansar es directo. */
    fun startTraining(activity: Activity, intensity: Intensity) {
        if (activity == Activity.REST) {
            doActivity(activity, intensity)
            return
        }
        trainingActivity = activity
        trainingIntensity = intensity
        trainingGrade = null
        trainingScore = 0f
        screen = Screen.Training
    }

    /** El minijuego terminó con `score` (0..1): la nota decide cuánto rinde la sesión. */
    fun finishTraining(score: Float) {
        val a = trainingActivity ?: return
        if (trainingGrade != null) return
        val grade = Grade.of(score)
        trainingScore = score
        trainingGrade = grade
        val c = career ?: return
        val day = CareerEngine.doActivity(c, a, trainingIntensity, grade)
        lastDay = day
        message = null
        update(day.career)
    }

    fun closeTraining() {
        trainingActivity = null
        trainingGrade = null
        screen = Screen.Hub
    }

    fun startPress() {
        val c = career ?: return
        val r = report ?: return
        pressQuestions = Press.conference(c, r)
        pressIndex = 0
        pressAnswer = null
        pressTotals = Triple(0f, 0f, 0f)
        screen = Screen.Press
    }

    fun answerPress(option: PressOption) {
        val c = career ?: return
        val q = pressQuestions.getOrNull(pressIndex) ?: return
        if (pressAnswer != null) return
        val res = Press.resolve(c, option, Random(c.seed xor (c.day.toLong() shl 8) xor pressIndex.toLong()))
        pressAnswer = option to res
        val (f, m, t) = pressTotals
        pressTotals = Triple(f + res.fame, m + res.morale, t + res.trust)
        update(Press.apply(c, res, q.text))
    }

    fun nextPress() {
        if (pressIndex + 1 >= pressQuestions.size) {
            pressDone = true
            screen = Screen.PostMatch
        } else {
            pressIndex++
            pressAnswer = null
        }
    }

    /** Salir sin contestar todo: lo ya respondido queda aplicado. */
    fun skipPress() {
        pressDone = true
        screen = Screen.PostMatch
    }

    fun recoverDay() {
        val c = career ?: return
        val day = CareerEngine.recoverDay(c)
        lastDay = day
        message = null
        update(day.career)
    }

    fun resolveEvent(optionA: Boolean) {
        val c = career ?: return
        val (next, text) = CareerEngine.resolveEvent(c, optionA)
        message = text
        lastDay = null
        update(next)
    }

    /** Solo para la pantalla de depuración: abre un partido directo con esa carrera. */
    fun debugMatch(c: Career) {
        career = c
        engine = MatchEngine(c, CareerEngine.scriptToday(c))
        screen = Screen.Match
    }

    /** Solo para la pantalla de depuración: abre el menú principal en una pestaña. */
    fun debugHub(c: Career, tab: Int) {
        career = c
        hubTab = tab
        screen = Screen.Hub
    }

    fun debugIntro(step: Int) {
        introStep = step
        screen = Screen.Intro
    }

    fun goToMatch() {
        val c = career ?: return
        if (!CareerEngine.canPlayToday(c)) {
            val (next, text) = CareerEngine.skipMatch(c)
            message = text
            lastDay = null
            update(next)
            return
        }
        engine = MatchEngine(c, CareerEngine.scriptToday(c))
        screen = Screen.PreMatch
    }

    fun kickOff() {
        screen = Screen.Match
    }

    fun endMatch() {
        val c = career ?: return
        val e = engine ?: return
        val rep = e.finishReport()
        report = rep
        update(CareerEngine.applyMatch(c, rep))
        lastDay = null
        message = null
        screen = Screen.PostMatch
    }

    fun leavePostMatch() {
        engine = null
        report = null
        pressDone = false
        pressQuestions = emptyList()
        hubTab = 0
        screen = Screen.Hub
    }

    fun acceptOffer(o: TransferOffer) {
        val c = career ?: return
        update(CareerEngine.acceptOffer(c, o))
        message = "Bienvenido a ${c.clubById(o.clubId).name}."
    }

    fun declineOffers() {
        val c = career ?: return
        update(CareerEngine.declineOffers(c))
    }

    fun setLook(look: Appearance) {
        val c = career ?: return
        update(c.copy(player = c.player.copy(look = look)))
    }

    fun setNumber(n: Int) {
        val c = career ?: return
        update(c.copy(player = c.player.copy(number = n.coerceIn(1, 99))))
    }

    fun buyOrEquipBoots(index: Int) {
        val c = career ?: return
        val p = c.player
        val item = Palette.boots[index]
        when {
            index in p.ownedBoots -> update(c.copy(player = p.copy(look = p.look.copy(boots = index))))
            c.money >= item.price -> update(
                c.copy(
                    money = c.money - item.price,
                    player = p.copy(ownedBoots = p.ownedBoots + index, look = p.look.copy(boots = index)),
                ),
            )
        }
    }

    fun buyItem(id: String) {
        val c = career ?: return
        val (next, text) = com.goalfromme.engine.Shop.buy(c, id) ?: return
        update(next)
        message = text
    }

    fun pickTrait(t: Trait) {
        val c = career ?: return
        val p = c.player
        if (p.traitPoints <= 0 || t in p.traits) return
        update(c.copy(player = p.copy(traits = p.traits + t, traitPoints = p.traitPoints - 1)))
    }
}
