package com.goalfromme

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import com.goalfromme.data.NetPrefs
import com.goalfromme.data.PromiedosFeed
import com.goalfromme.data.SquadCatalog
import com.goalfromme.data.SquadSync
import com.goalfromme.data.PlayGames
import com.goalfromme.engine.Achievement
import com.goalfromme.engine.Achievements
import com.goalfromme.engine.Metrics
import com.goalfromme.world.RealSquads
import com.goalfromme.engine.Rewards
import com.goalfromme.engine.Headline
import com.goalfromme.engine.Headlines
import com.goalfromme.engine.LiveMatch
import com.goalfromme.engine.LiveMatches
import com.goalfromme.engine.Welcome
import com.goalfromme.notify.Notifier
import com.goalfromme.notify.Snapshot
import com.goalfromme.model.DiaryEntry
import com.goalfromme.model.DiaryKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.goalfromme.data.SaveStore
import com.goalfromme.engine.Activity
import com.goalfromme.engine.Captaincy
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.DayReport
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.DtMatchEngine
import com.goalfromme.engine.DtMatchReport
import com.goalfromme.engine.DtPlan
import com.goalfromme.engine.Negotiation
import com.goalfromme.engine.Proposal
import com.goalfromme.engine.TalkOutcome
import com.goalfromme.engine.MarketPlayer
import com.goalfromme.model.Tactics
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

/** Una carga en curso: título, avance (0..1) y el paso que se está haciendo. */
class LoadingState(val title: String, val progress: Float, val step: String)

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
    data object News : Screen
}

class GameViewModel(app: Application) : AndroidViewModel(app) {
    var loading by mutableStateOf<LoadingState?>(null)
        private set

    /** Última vez que una acción hizo avanzar la historia (un día, un partido): un segundo toque pegado al primero no la repite. */
    private var lastStepAt = 0L

    /** true si esta acción llega demasiado pegada a la anterior (doble toque accidental sobre el mismo botón). */
    private fun tooSoon(): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastStepAt < STEP_DEBOUNCE_MS) return true
        lastStepAt = now
        return false
    }

    /**
     * Las acciones que hacen avanzar la historia solo valen desde el menú: mientras la pantalla anterior se desvanece todavía
     * se pueden tocar sus botones, y un toque ahí (por ejemplo, descansar justo cuando se abre la previa) pasaba el día con
     * el partido de hoy ya armado.
     */
    private fun onHub(): Boolean = screen == Screen.Hub

    private companion object {
        const val STEP_DEBOUNCE_MS = 400L
    }

    /**
     * Hace un trabajo pesado en segundo plano mostrando una barra de carga (al menos [minMs] milisegundos, para que se lea
     * qué está pasando). Cuando terminan el trabajo y la barra, llama a [done] en el hilo principal.
     */
    private fun <T> withLoading(title: String, steps: List<String>, minMs: Long, work: () -> T, failed: () -> Unit = {}, done: (T) -> Unit) {
        if (loading != null) return
        loading = LoadingState(title, 0f, steps.first())
        viewModelScope.launch {
            // Si el trabajo falla (por ejemplo, un partido guardado por una versión vieja que ya no se puede rearmar), se
            // saca la barra y se avisa con [failed]; antes la excepción cerraba el juego.
            val job = async(Dispatchers.Default) { runCatching(work) }
            val t0 = System.currentTimeMillis()
            while (true) {
                val elapsed = System.currentTimeMillis() - t0
                val p = (elapsed.toFloat() / minMs).coerceIn(0f, 1f) * if (job.isCompleted) 1f else .96f
                loading = LoadingState(title, p, steps[((p * steps.size).toInt()).coerceIn(0, steps.lastIndex)])
                if (job.isCompleted && elapsed >= minMs) break
                delay(40)
            }
            val result = job.await()
            loading = LoadingState(title, 1f, steps.last())
            delay(160)
            loading = null
            result.fold(done) { failed() }
        }
    }

    /** Cambia el idioma de todo el juego (con barra de carga mientras se leen los textos). */
    fun changeLanguage(l: com.goalfromme.i18n.Lang) {
        if (l == com.goalfromme.i18n.I18n.lang) return
        val app = getApplication<Application>()
        withLoading(
            "Cambiando el idioma",
            listOf("Leyendo los textos…", "Preparando las frases…", "Traduciendo el juego…"),
            1300,
            { com.goalfromme.i18n.I18n.load(app, l) { } },
        ) { loaded -> com.goalfromme.i18n.I18n.apply(l, loaded, app) }
    }

    private val stores = listOf(SaveStore(app, 1), SaveStore(app, 2))
    private val store get() = stores[activeSlot]

    var screen by mutableStateOf<Screen>(Screen.Title)
        private set
    /** Las dos partidas guardadas (null = ranura vacía). */
    var slots by mutableStateOf(stores.map { it.load() })
        private set
    /** Ranuras cuya partida estaba dañada y no se pudo abrir (se muestran con un aviso en vez de "Vacía"). */
    var damagedSlots by mutableStateOf(stores.map { it.damaged })
        private set
    var activeSlot by mutableStateOf(0)
        private set
    var career by mutableStateOf<Career?>(null)
        private set
    var lastDay by mutableStateOf<DayReport?>(null)
        private set

    /** Un premio sorpresa del entrenamiento que se muestra arriba un momento (ver `engine/Bonus.kt`). */
    var bonusToast by mutableStateOf<com.goalfromme.engine.BonusDrop?>(null)
        private set

    fun dismissBonus() {
        bonusToast = null
    }
    var message by mutableStateOf<String?>(null)
        private set
    var engine by mutableStateOf<MatchEngine?>(null)
        private set
    var report by mutableStateOf<MatchReport?>(null)
        private set

    // ---- historia del DT: el partido en curso y su resumen
    var dtEngine by mutableStateOf<DtMatchEngine?>(null)
        private set
    var dtReport by mutableStateOf<DtMatchReport?>(null)
        private set
    /** Cómo estaban las estadísticas antes del partido: para mostrar lo que subió. */
    var hubTab by mutableStateOf(0)
    /** El DT dejó la previa para retocar el once: el menú muestra el botón para aplicar los cambios y volver. */
    var dtRetouching by mutableStateOf(false)
        private set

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

    // ---- el diario del juego (las notas están en `Career.news`)

    fun openNews() {
        screen = Screen.News
    }

    fun closeNews() {
        screen = Screen.Hub
    }

    // ---- logros, recompensa diaria y misiones

    /** Día real de hoy (días desde 1970). Es estado para que la pantalla de metas se actualice si cambia el día con el juego abierto. */
    var dayStamp by mutableStateOf(Rewards.today())
        private set

    /** Logros recién conseguidos que todavía no se mostraron en pantalla (se muestran de a uno). */
    var achievementQueue by mutableStateOf<List<Achievement>>(emptyList())
        private set

    fun dismissAchievement() {
        achievementQueue = achievementQueue.drop(1)
    }

    // ---- bienvenida, tapas del diario y partido a medias

    /** La bienvenida (premio del día y noticias) que sale al abrir la partida. */
    var showWelcome by mutableStateOf(false)
        private set

    /** Ya se vio la bienvenida: las noticias que había dejan de ser nuevas. */
    fun closeWelcome() {
        showWelcome = false
        val c = career ?: return
        val seen = Welcome.markSeen(c)
        if (seen !== c) update(seen)
    }

    /** Ya se vio el resumen de la temporada. */
    fun dismissSeasonReview() {
        val c = career ?: return
        if (c.seasonReview == null) return
        update(c.copy(seasonReview = null))
    }

    /** Tapas del diario pendientes de mostrar (títulos, clasificaciones, clásicos), de a una. */
    var headlines by mutableStateOf<List<Headline>>(emptyList())
        private set

    fun dismissHeadline() {
        headlines = headlines.drop(1)
    }

    /** Día de la carrera en que ya se mostró la previa del clásico (para no repetirla si el DT vuelve al menú y entra otra vez). */
    private var derbyShownDay = -1

    /** Un partido que quedó a medias porque se cerró el juego: se retoma o se da por perdido. */
    var pendingLive by mutableStateOf<LiveMatch?>(null)
        private set

    /** Guarda por dónde va el partido en curso (lo llaman los motores después de cada minuto y cada jugada). */
    fun checkpoint() {
        val c = career ?: return
        if (screen != Screen.Match) return
        val m = if (c.isManager) dtEngine?.let { LiveMatches.of(c, it) } else engine?.let { LiveMatches.of(c, it) }
        m?.let(store::saveLive)
    }

    private fun attachLive() {
        engine?.onChange = ::checkpoint
        dtEngine?.onChange = ::checkpoint
        checkpoint()
    }

    private fun detachLive() {
        engine?.onChange = null
        dtEngine?.onChange = null
        store.clearLive()
    }

    /** Volver al partido que quedó a medias, en el mismo minuto y con lo que estaba en pantalla. */
    fun resumeLive() {
        val c = career ?: return
        val m = pendingLive ?: return
        if (loading != null) return
        pendingLive = null
        // Si la carrera ya avanzó, ese partido no es el de hoy: rearmarlo jugaría otro partido con las jugadas de aquel.
        if (!LiveMatches.belongsTo(m, c)) {
            store.clearLive()
            return
        }
        withLoading("Volviendo al partido", listOf("Buscando dónde quedó…", "Volviendo a la cancha…"), 900, {
            if (c.isManager) LiveMatches.rebuildDt(c, m) else LiveMatches.rebuild(c, m)
        }, failed = { store.clearLive() }) { e ->
            if (e is DtMatchEngine) dtEngine = e else engine = e as MatchEngine
            screen = Screen.Match
            attachLive()
        }
    }

    /** No seguir el partido que quedó a medias: se da por perdido y se pasa al resumen. */
    fun forfeitLive() {
        val c = career ?: return
        val m = pendingLive ?: return
        if (loading != null) return
        pendingLive = null
        if (!LiveMatches.belongsTo(m, c)) {
            store.clearLive()
            return
        }
        withLoading("Cerrando el partido", listOf("Avisando a la liga…", "Firmando el acta…"), 900, {
            if (c.isManager) LiveMatches.rebuildDt(c, m).also { it.forfeit() } else LiveMatches.rebuild(c, m).also { it.forfeit() }
        }, failed = { store.clearLive() }) { e ->
            if (e is DtMatchEngine) dtEngine = e else engine = e as MatchEngine
            screen = Screen.Match
            endMatch()
        }
    }

    private fun update(c0: Career) {
        val before = career
        // Las habilidades son del jugador: el DT no desbloquea nada.
        val fresh = if (c0.isManager) emptyList() else CareerEngine.newSkills(c0)
        var c = if (fresh.isEmpty()) c0 else CareerEngine.registerSkills(c0)
        if (fresh.isNotEmpty()) newSkills = newSkills + fresh
        dayStamp = Rewards.today()
        c = Rewards.ensureMissions(c, dayStamp)
        val (withAchievements, got) = Achievements.evaluate(c)
        c = withAchievements
        if (got.isNotEmpty()) achievementQueue = achievementQueue + got
        if (before != null) Headlines.between(before, c).takeIf { it.isNotEmpty() }?.let { headlines = headlines + it }
        career = c
        store.save(c)
        slots = slots.toMutableList().also { it[activeSlot] = c }
        if (damagedSlots[activeSlot]) damagedSlots = damagedSlots.toMutableList().also { it[activeSlot] = false }
        PlayGames.sync(c)
    }

    /** Se abrió el juego (o volvió de segundo plano): si cambió el día, hay misiones nuevas y recompensa para cobrar. */
    fun refreshDay() {
        val old = dayStamp
        dayStamp = Rewards.today()
        val c = career ?: return
        if (!c.retired && c.board.missionDay != dayStamp) update(c)
        // Volvió al juego otro día con la partida abierta: también hay bienvenida.
        if (dayStamp != old && screen == Screen.Hub) showWelcome = true
    }

    fun claimDaily() {
        val c = career ?: return
        update(Rewards.claimDaily(c, dayStamp) ?: return)
    }

    fun claimMission(id: String) {
        val c = career ?: return
        update(Rewards.claimMission(c, id) ?: return)
    }

    /** Lo que sabe el juego para decidir qué avisos mandar: mira todas las partidas guardadas. */
    private fun reminderSnapshot(): Snapshot? {
        val alive = slots.filterNotNull().filter { !it.retired }
        if (alive.isEmpty()) return null
        val today = Rewards.today()
        return Snapshot(
            day = today,
            dailyPending = alive.any { !Rewards.claimedToday(it, today) },
            missionsOpen = alive.maxOf { Rewards.openMissions(it, today) },
        )
    }

    /** Programa (o cancela) los avisos según lo que el jugador activó en Ajustes. Se llama al cerrar el juego y al cambiar un interruptor. */
    fun syncReminders() {
        Notifier.sync(getApplication(), reminderSnapshot())
    }

    /** Empezar una historia nueva en la ranura [slot] (si había una, se pisa). */
    fun goCreate(slot: Int) {
        // La partida abierta es de otra ranura (o se va a pisar): se suelta. Si quedaba cargada, al volver al juego otro día
        // `refreshDay` la guardaba en la ranura nueva y las dos ranuras quedaban con la misma carrera.
        resetSession()
        activeSlot = slot
        screen = Screen.Creation
    }

    /** Se cambia de partida: nada de lo que quedaba en pantalla de la anterior (partido, avisos, entrenamiento) le corresponde. */
    private fun resetSession() {
        career = null
        lastDay = null
        message = null
        engine = null
        report = null
        dtEngine = null
        dtReport = null
        dtRetouching = false
        trainingActivity = null
        trainingGrade = null
        pressQuestions = emptyList()
        pressAnswer = null
        pressDone = false
        newSkills = emptyList()
        achievementQueue = emptyList()
        bonusToast = null
        talkOutcome = null
        headlines = emptyList()
        pendingLive = null
        showWelcome = false
        derbyShownDay = -1
        hubTab = 0
    }

    fun goBackToTitle() {
        dtRetouching = false
        screen = Screen.Title
    }

    /** Seguir con la partida guardada en la ranura [slot]. */
    fun continueSlot(slot: Int) {
        val c = slots.getOrNull(slot) ?: return
        withLoading("Cargando la partida", listOf("Leyendo tu carrera…", "Preparando el menú…"), 900, { DtEngine.migrate(c) to stores[slot].loadLive() }) { (loaded, live) ->
            // Otra partida: lo que quedaba por mostrar de la anterior no corresponde.
            resetSession()
            activeSlot = slot
            // Pasa por update: asigna las misiones de hoy y reconoce los logros que una partida vieja ya había cumplido.
            update(loaded)
            // Si se cerró el juego en pleno partido, se ofrece retomarlo (o darlo por perdido).
            pendingLive = live?.takeIf { LiveMatches.belongsTo(it, loaded) }
            if (live != null && pendingLive == null) store.clearLive()
            showWelcome = true
            screen = Screen.Hub
        }
    }

    fun deleteSlot(slot: Int) {
        stores[slot].delete()
        slots = slots.toMutableList().also { it[slot] = null }
        if (activeSlot == slot) {
            career = null
            pendingLive = null
        }
    }

    fun startCareer(input: NewPlayerInput) {
        if (loading != null) return
        val app = getApplication<Application>()
        val title = "Creando tu mundo"
        val steps = listOf("Armando las ligas…", "Generando los clubes y los planteles…", "Sorteando tus estadísticas…", "Preparando el calendario y las copas…")
        loading = LoadingState(title, 0f, steps.first())
        viewModelScope.launch {
            val t0 = System.currentTimeMillis()
            // 1) El mundo (rápido). La barra va hasta el 35%.
            val world = async(Dispatchers.Default) { WorldGen.newCareer(input, System.nanoTime()) }
            while (!world.isCompleted) {
                val p = ((System.currentTimeMillis() - t0) / 2400f).coerceIn(0f, .35f)
                loading = LoadingState(title, p, steps[(p / .35f * steps.size).toInt().coerceIn(0, steps.lastIndex)])
                delay(40)
            }
            var c = world.await()
            // 2) Los planteles reales: la foto que trae el juego, y lo último de Internet si hay conexión. Del 35% al 95%.
            if (c.clubs.any { it.country.isNotEmpty() }) {
                loading = LoadingState(title, .36f, "Buscando los planteles reales…")
                c = withContext(Dispatchers.IO) { realSquads(app, c) { done, total ->
                    val p = .36f + .59f * (if (total == 0) 1f else done.toFloat() / total)
                    loading = LoadingState(title, p, if (total == 0) "Cargando los planteles guardados…" else "Bajando planteles actuales… ($done de $total clubes)")
                } }
            }
            // El DT recibe su plantel recién ahora, con los nombres reales si los hubo.
            if (c.isManager) c = DtEngine.start(c)
            loading = LoadingState(title, 1f, steps.last())
            delay(160)
            loading = null
            resetSession()
            stores[activeSlot].clearLive()
            update(c)
            introStep = 0
            introFromHub = false
            screen = Screen.Intro
        }
    }

    /**
     * Pone los planteles reales a los clubes de la carrera: primero lo que ya hay (foto de la app y caché) y, si el jugador lo
     * permite y hay conexión, se actualiza desde Internet empezando por su club y su liga. Lo que no se logra bajar queda con
     * la foto; lo que no tiene datos, con planteles inventados como siempre.
     */
    private suspend fun realSquads(app: Application, career: Career, onProgress: (Int, Int) -> Unit): Career {
        val catalog = SquadCatalog(app)
        val snapshot = catalog.snapshot()
        var known = catalog.merged(snapshot)
        val clubs = career.clubs.filter { it.country.isNotEmpty() }
        val mine = career.club
        val order = clubs.sortedWith(compareBy({ it.id != mine.id }, { it.tier != mine.tier }, { -it.tier }))
        val wanted = order.map { RealSquads.clubKey(it.country, it.name) }
        var updated = 0
        if (NetPrefs.squadsOnline) {
            val r = SquadSync.refresh(known, wanted, { path -> PromiedosFeed.download(path) }, onProgress = onProgress)
            // Queda en caché todo lo que es más nuevo que la foto de la app (no solo lo de hoy): sin Internet, la próxima carrera usa lo último que se bajó.
            catalog.saveCache(r.squads.values.filter { it.atMillis > (snapshot[it.key]?.atMillis ?: 0L) })
            known = r.squads
            updated = r.updated
        }
        val today = java.time.LocalDate.now()
        val withSquads = career.copy(clubs = RealSquads.assign(career.clubs, known, today))
        val n = withSquads.clubs.count { it.squad.isNotEmpty() }
        if (n == 0) return withSquads
        val text = if (updated > 0) {
            "Los planteles de $n clubes son de verdad (nombres y posiciones de ${today.year}): $updated clubes se bajaron de Internet hoy y el resto de la foto que trae el juego. De acá en más cambian solos: pases, cesiones y retiros."
        } else {
            "Los planteles de $n clubes son de verdad (nombres y posiciones de ${today.year}), de la foto que trae el juego. De acá en más cambian solos: pases, cesiones y retiros."
        }
        return withSquads.copy(diary = withSquads.diary + DiaryEntry(withSquads.day, "Planteles reales", text, DiaryKind.HITO))
    }

    fun doActivity(activity: Activity, intensity: Intensity) {
        val c = career ?: return
        if (!onHub() || tooSoon()) return
        val day = CareerEngine.doActivity(c, activity, intensity)
        lastDay = day
        message = null
        update(day.career)
    }

    /** Entrenar abre el minijuego de esa actividad; descansar es directo. */
    fun startTraining(activity: Activity, intensity: Intensity) {
        if (!onHub()) return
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
        bonusToast = day.drop
        update(day.career)
    }

    fun closeTraining() {
        trainingActivity = null
        trainingGrade = null
        screen = Screen.Hub
    }

    fun startPress() {
        val c = career ?: return
        if (screen != Screen.PostMatch) return
        pressQuestions = if (c.isManager) Press.dtConference(c, dtReport ?: return) else Press.conference(c, report ?: return)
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
        update(Press.apply(c, res, q.text, option.tone))
    }

    fun nextPress() {
        // Solo después de contestar: un doble toque en "Siguiente pregunta" se salteaba la pregunta que venía sin mostrarla.
        if (pressAnswer == null || screen != Screen.Press) return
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
        if (screen != Screen.Press) return
        pressDone = true
        screen = Screen.PostMatch
    }

    fun recoverDay() {
        val c = career ?: return
        if (!onHub() || tooSoon()) return
        val day = CareerEngine.recoverDay(c)
        lastDay = day
        message = null
        update(day.career)
    }

    fun resolveEvent(optionA: Boolean) {
        val c = career ?: return
        if (c.pendingEvent == null || !onHub() || tooSoon()) return
        val (next, text) = if (c.isManager) DtEngine.resolveEvent(c, optionA) else CareerEngine.resolveEvent(c, optionA)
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
        if (!onHub()) return
        dtRetouching = false
        if (c.isManager) {
            withLoading(
                "Preparando el partido",
                listOf("Armando las alineaciones…", "Revisando el clima y el campo…", "Charla técnica…"),
                1100,
                { DtMatchEngine(DtEngine.ensureEleven(c), DtEngine.scriptToday(c)) },
            ) { e ->
                dtEngine = e
                derbyPreview(c, e.script)
                screen = Screen.PreMatch
            }
            return
        }
        if (!CareerEngine.canPlayToday(c)) {
            if (tooSoon()) return
            val (next, text) = CareerEngine.skipMatch(c)
            message = text
            lastDay = null
            update(next)
            return
        }
        withLoading(
            "Preparando el partido",
            listOf("Armando las alineaciones…", "Revisando el clima y el campo…", "Calentando motores…"),
            1100,
            { MatchEngine(c, CareerEngine.scriptToday(c)) },
        ) { e ->
            engine = e
            derbyPreview(c, e.script)
            screen = Screen.PreMatch
        }
    }

    private fun derbyPreview(c: Career, script: com.goalfromme.ai.MatchScript) {
        if (derbyShownDay == c.day) return
        val h = Headlines.derbyPreview(c, script) ?: return
        derbyShownDay = c.day
        headlines = headlines + h
    }

    fun kickOff() {
        // Solo desde la previa y con el partido armado: "Retocar el once" y "Empezar" tocados casi juntos dejaban la
        // pantalla del partido sin partido (en negro y sin salida).
        if (screen != Screen.PreMatch) return
        if ((if (career?.isManager == true) dtEngine else engine) == null) return
        screen = Screen.Match
        attachLive()
    }

    /** El DT vuelve al menú desde la previa (para retocar el once) sin que el partido se juegue. */
    fun dtBackToHub() {
        if (screen != Screen.PreMatch) return
        dtEngine = null
        hubTab = 1
        dtRetouching = true
        screen = Screen.Hub
    }

    fun endMatch() {
        // Solo una vez por partido: el botón sigue en pantalla un instante después del primer toque.
        if (screen != Screen.Match) return
        val c = career ?: return
        detachLive()
        if (c.isManager) {
            val e = dtEngine ?: return
            val rep = e.finishReport()
            dtReport = rep
            Headlines.derbyResult(c, rep.script, rep.myGoals, rep.oppGoals)?.let { headlines = headlines + it }
            update(DtEngine.applyMatch(c, rep))
            lastDay = null
            message = null
            screen = Screen.PostMatch
            return
        }
        val e = engine ?: return
        val rep = e.finishReport()
        report = rep
        Headlines.derbyResult(c, rep.script, rep.myGoals, rep.oppGoals)?.let { headlines = headlines + it }
        val next = CareerEngine.applyMatch(c, rep)
        update(next)
        lastDay = null
        message = when {
            Captaincy.isCaptain(next) && !Captaincy.isCaptain(c) -> "¡${next.club.name} te dio la cinta de capitán!"
            !Captaincy.isCaptain(next) && Captaincy.isCaptain(c) -> "El DT te sacó la cinta de capitán."
            else -> null
        }
        screen = Screen.PostMatch
    }

    fun leavePostMatch() {
        if (screen != Screen.PostMatch) return
        engine = null
        report = null
        dtEngine = null
        dtReport = null
        pressDone = false
        pressQuestions = emptyList()
        hubTab = 0
        screen = Screen.Hub
    }

    fun acceptOffer(o: TransferOffer) {
        val c = career ?: return
        if (!onHub()) return
        val club = c.clubById(o.clubId)
        withLoading(
            "Cargando ${club.name}",
            listOf("Firmando los papeles…", "Armando el vestuario…", "Actualizando la tabla y las copas…", "Cargando el calendario de ${club.name}…"),
            2200,
            { if (c.isManager) DtEngine.acceptOffer(c, o) else CareerEngine.acceptOffer(c, o) },
        ) { next ->
            update(next)
            message = "Bienvenido a ${club.name}."
        }
    }

    fun declineOffers() {
        val c = career ?: return
        if (c.pendingOffers.isEmpty() || !onHub()) return
        update(if (c.isManager) DtEngine.declineOffers(c) else CareerEngine.declineOffers(c))
    }

    // ---- historia del DT

    /** Un día de entrenamiento del plantel (sin minijuego): el día pasa. */
    fun dtPlan(plan: DtPlan) {
        val c = career ?: return
        if (!c.isManager || !onHub() || tooSoon()) return
        val r = DtEngine.doPlan(c, plan)
        lastDay = null
        message = r.note
        bonusToast = r.drop
        update(r.career)
    }

    fun dtSetTactics(t: Tactics) {
        val c = career ?: return
        if (!c.isManager) return
        update(DtEngine.setTactics(c, t))
    }

    /** La táctica propia de la pizarra: cada jugador de campo con el lugar donde lo dejaste. */
    fun dtSetLayout(layout: List<Pair<String, com.goalfromme.model.Spot>>) {
        val c = career ?: return
        if (!c.isManager) return
        update(DtEngine.setLayout(c, layout) ?: return)
    }

    /** Sale [out] del once, entra [inName]. */
    fun dtSwap(out: String, inName: String) {
        val c = career ?: return
        update(DtEngine.swapStarter(c, out, inName) ?: return)
    }

    fun dtAutoPick() {
        val c = career ?: return
        if (!c.isManager) return
        update(DtEngine.autoPick(c))
    }

    fun dtBuy(m: MarketPlayer) {
        val c = career ?: return
        val (next, text) = DtEngine.buy(c, m) ?: return
        update(next)
        message = text
    }

    /** Lo último que pasó en la mesa de negociación (lo lee el diálogo de fichaje). */
    var talkOutcome by mutableStateOf<TalkOutcome?>(null)
        private set

    /** Presentas una propuesta por [m]: el club y el jugador contestan. */
    fun dtOffer(m: MarketPlayer, p: Proposal) {
        val c = career ?: return
        if (!c.isManager) return
        val (next, outcome) = Negotiation.offer(c, m, p)
        talkOutcome = outcome
        if (next !== c) update(next)
        if (outcome is TalkOutcome.Signed) message = outcome.text
    }

    fun clearTalkOutcome() {
        talkOutcome = null
    }

    /** Ya se festejó el título en pantalla. */
    fun dtDismissTrophy() {
        val c = career ?: return
        if (c.dt?.pendingTrophy == null) return
        update(DtEngine.dismissTrophy(c))
    }

    fun dtSell(name: String) {
        val c = career ?: return
        val (next, text) = DtEngine.sell(c, name) ?: return
        update(next)
        message = text
    }

    fun dtPromoteYouth() {
        val c = career ?: return
        val (next, text) = DtEngine.promoteYouth(c) ?: return
        update(next)
        message = text
    }

    fun dtBuyStaff(id: String) {
        val c = career ?: return
        val (next, text) = DtEngine.buyStaff(c, id) ?: return
        update(next)
        message = text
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
                Metrics.bump(
                    c.copy(
                        money = c.money - item.price,
                        player = p.copy(ownedBoots = p.ownedBoots + index, look = p.look.copy(boots = index)),
                    ),
                    Metrics.PURCHASES,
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

    fun rentItem(id: String) {
        val c = career ?: return
        val (next, text) = com.goalfromme.engine.Shop.rent(c, id) ?: return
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
