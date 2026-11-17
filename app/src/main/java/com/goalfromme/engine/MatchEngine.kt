package com.goalfromme.engine

import com.goalfromme.ai.AiDirector
import com.goalfromme.ai.MatchArc
import com.goalfromme.ai.MatchScript
import com.goalfromme.ai.Narrator
import com.goalfromme.ai.SceneContext
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Position
import com.goalfromme.scene.SceneOutcome
import com.goalfromme.scene.SceneResult
import com.goalfromme.scene.SceneSpec
import com.goalfromme.scene.SceneType
import kotlin.math.exp
import kotlinx.serialization.Serializable
import kotlin.random.Random

enum class FeedKind { INFO, WHISTLE, GOAL_MINE, GOAL_OPP, MY_GOOD, MY_BAD, MY_BIG, CARD, SUB }

/** [mine]: lo hizo tu personaje (tu gol, tu asistencia, tu cambio, tu tarjeta). Es lo único que se resalta en el relato. */
@Serializable
data class FeedItem(val label: String, val text: String, val kind: FeedKind, val delta: Float? = null, val mine: Boolean = false) {
    val highlight get() = mine || kind == FeedKind.MY_GOOD || kind == FeedKind.MY_BAD || kind == FeedKind.MY_BIG
}

/** Cada cosa que hizo tu jugador en el partido: lo que se revisa al final. */
@Serializable
data class MyPlay(
    val label: String,
    val text: String,
    val delta: Float,
    val attr: Attr?,
    val big: Boolean,
    val why: String? = null,
)

data class MatchLine(
    var shots: Int = 0,
    var onTarget: Int = 0,
    var goals: Int = 0,
    var assists: Int = 0,
    var keyPasses: Int = 0,
    var passesOk: Int = 0,
    var passesBad: Int = 0,
    var dribblesWon: Int = 0,
    var dribblesLost: Int = 0,
    var tacklesWon: Int = 0,
    var tacklesLost: Int = 0,
    var duelsWon: Int = 0,
    var duelsLost: Int = 0,
)

data class MatchReport(
    val script: MatchScript,
    val myGoals: Int,
    val oppGoals: Int,
    val rating: Float,
    val minutes: Int,
    val started: Boolean,
    val line: MatchLine,
    val plays: List<MyPlay>,
    val motm: Boolean,
    val objectiveMet: Boolean?,
    val yellow: Boolean,
    val red: Boolean,
    val injuryDays: Int,
    val nemesis: String?,
    val shotsLeft: Int,
    val shotsRight: Int,
    val seen: Set<Long>,
    val verdict: String,
    val lastScene: SceneType?,
    /** Tus goles (true) y asistencias (false) en el orden en que pasaron: cada uno paga su premio (ver `Bonus`). */
    val contributions: List<Boolean> = emptyList(),
    /** Lo abandonaste: se da por perdido y no paga premios. */
    val forfeited: Boolean = false,
)

data class Tick(
    val occasion: SceneSpec? = null,
    val halftime: Boolean = false,
    val ended: Boolean = false,
)

private enum class PlayKind(val key: String, val attr: Attr) {
    PASS("PASS", Attr.PASSING),
    DRIBBLE("DRIBBLE", Attr.DRIBBLING),
    RUN("RUN", Attr.PACE),
    DUEL("DUEL", Attr.PHYSICAL),
    TACKLE("TACKLE", Attr.DEFENDING),
    SHOT("SHOT", Attr.SHOOTING),
}

/**
 * El partido, minuto a minuto. Tu jugador juega solo: cada jugada se resuelve con sus estadísticas
 * contra el nivel del rival. Lo único que se pide del lado del jugador es mirar.
 */
class MatchEngine(override val career: Career, val script: MatchScript) : BoardFeed {
    private val rng = Random(script.seed xor 0x5EEDL)
    private val visual = Random(script.seed xor 0x7A11L)
    override val my = career.club
    override val opp = career.clubById(script.oppId)
    val home = career.clubById(script.fixture.home)
    val away = career.clubById(script.fixture.away)
    private val myRoster = Roster.of(my)
    private val oppRoster = Roster.of(opp)
    private val player = career.player

    var minute = 0
        private set
    override var myGoals = 0
        private set
    override var oppGoals = 0
        private set
    override var onPitch = script.starts
        private set
    var rating = 6f
        private set
    var ended = false
        private set
    var inSecondHalf = false
        private set
    private val addedFirst = rng.nextInt(0, 4)
    private val addedSecond = rng.nextInt(1, 7)
    var extra = 0
        private set

    val feed = ArrayDeque<FeedItem>()
    val plays = mutableListOf<MyPlay>()
    val line = MatchLine()
    private var minutesPlayed = 0
    private var yellow = false
    private var red = false
    private var injuryDays = 0
    private var everPlayed = script.starts
    private var nemesis: String? = null
    private var shotsLeft = 0
    private var shotsRight = 0
    private val usedTypes = mutableListOf<SceneType>()
    private val seen = career.ledger.toMutableSet().also { it += script.fingerprint }
    private var saltCounter = 0
    private var queuedScene: SceneType? = null
    private val remainingOccasions = script.occasions.toMutableList()
    private var halftimeShown = false

    // ---- el registro para poder retomar el partido (ver `LiveMatch.kt`)
    /** Cuántas veces se llamó a [tick]. */
    var ticks = 0
        private set
    private val steps = mutableListOf<MatchStep>()
    /** La jugada que se ofreció y todavía no se jugó (si se cierra el juego en plena jugada, se vuelve a ella). */
    var pendingOccasion: SceneSpec? = null
        private set
    /** La charla del entretiempo mientras se está en el vestuario. */
    var halftimeNote: String? = null
        private set
    /** Se llama después de cada minuto y de cada jugada: el juego aprovecha para guardar por dónde va. */
    var onChange: (() -> Unit)? = null

    fun journal(): List<MatchStep> = steps.toList()

    // Estado visual del minipartido.
    var ballX = .5f
        private set
    override var ballY = .5f
        private set
    var mySpotlight = 0f
        private set

    private val myXg = xg(my.attack, opp.defense, script.meIsHome)
    private val oppXg = xg(opp.attack, my.defense, !script.meIsHome)

    val clock: String
        get() = when {
            extra > 0 && !inSecondHalf -> "45+$extra'"
            extra > 0 -> "90+$extra'"
            else -> "$minute'"
        }

    val homeGoals get() = if (script.meIsHome) myGoals else oppGoals
    val awayGoals get() = if (script.meIsHome) oppGoals else myGoals

    init {
        push(FeedItem("0'", Narrator.kickoff(rng, home.stadium, script.weather.label, script.crowd), FeedKind.WHISTLE))
        if (!script.starts) push(FeedItem("0'", "Arrancas en el banco de suplentes.", FeedKind.INFO))
    }

    private fun xg(att: Float, def: Float, isHome: Boolean): Float =
        (1.2f + (att - def) * .05f + if (isHome) .2f else 0f).coerceIn(.2f, 3.2f)

    private fun push(item: FeedItem) {
        feed.addFirst(item)
        if (feed.size > 60) feed.removeLast()
    }

    /** Avanza un minuto de partido. */
    fun tick(): Tick {
        val t = advance()
        ticks++
        pendingOccasion = t.occasion
        if (!t.halftime) halftimeNote = null
        onChange?.invoke()
        return t
    }

    /**
     * Rehace el partido hasta donde había quedado: [target] ticks, con las jugadas de [journal] en su lugar. Como todo sale de
     * la misma semilla, queda igual que antes de cerrar el juego. Devuelve lo que estaba en pantalla en ese momento.
     */
    fun replay(target: Int, journal: List<MatchStep>): MatchResume {
        val listener = onChange
        onChange = null
        var i = 0
        while (true) {
            while (i < journal.size && journal[i].at <= ticks) {
                journal[i].scene?.let { applyScene(it) }
                i++
            }
            if (ticks >= target) break
            if (tick().halftime) halftimeTalk()
        }
        onChange = listener
        return MatchResume(pendingOccasion, halftimeNote)
    }

    /**
     * Pone el relato tal como se veía antes de cerrar el juego. Rehacer el partido da los mismos hechos, pero el narrador
     * evita repetir frases con una memoria de todo el juego, así que la redacción puede cambiar.
     */
    fun restoreText(savedFeed: List<FeedItem>, savedPlays: List<MyPlay>, savedHalftime: String? = null) {
        if (halftimeNote != null && savedHalftime != null) halftimeNote = savedHalftime
        if (savedFeed.size == feed.size) { feed.clear(); feed.addAll(savedFeed) }
        if (savedPlays.size == plays.size) { plays.clear(); plays.addAll(savedPlays) }
    }

    var forfeited = false
        private set

    /**
     * Abandonar el partido: se da por perdido 3-0 (o por más, si ya ibas perdiendo por más). Tus goles y asistencias no
     * cuentan y la nota no pasa de 5.
     */
    fun forfeit() {
        if (ended) return
        val (m, o) = LiveMatches.forfeitScore(oppGoals)
        forfeited = true
        myGoals = m
        oppGoals = o
        line.goals = 0
        line.assists = 0
        contributions.clear()
        rating = rating.coerceAtMost(5f)
        ended = true
        pendingOccasion = null
        push(FeedItem(clock, "Abandonaste el partido: se da por perdido $m-$o.", FeedKind.WHISTLE))
    }

    private fun advance(): Tick {
        if (ended) return Tick(ended = true)

        // Descuentos y final de cada tiempo.
        val inExtraOfFirst = !inSecondHalf && minute == 45
        val inExtraOfSecond = minute == 90
        if (inExtraOfFirst && extra >= addedFirst) {
            inSecondHalf = true
            extra = 0
            halftimeShown = true
            push(FeedItem("45'", "Final del primer tiempo.", FeedKind.WHISTLE))
            return Tick(halftime = true)
        }
        if (inExtraOfSecond && extra >= addedSecond) {
            ended = true
            push(FeedItem(clock, "¡Final del partido!", FeedKind.WHISTLE))
            return Tick(ended = true)
        }
        if (inExtraOfFirst || inExtraOfSecond) extra++ else minute++
        if (minute == 45 || minute == 90) visualDrift()

        val label = clock
        rosterChanges(label)
        if (red || injuryDays > 0) onPitch = false
        if (onPitch) minutesPlayed++
        teamEvents(label)
        if (ended) return Tick(ended = true)
        if (onPitch) passivePlay(label)
        else if (!everPlayed && rng.nextFloat() < .05f) push(FeedItem(label, Narrator.bench(rng), FeedKind.INFO))
        visualDrift()

        queuedScene?.let { forced ->
            queuedScene = null
            if (onPitch) return Tick(occasion = makeScene(forced))
        }
        if (onPitch && extra == 0 && minute in remainingOccasions) {
            remainingOccasions.remove(minute)
            return Tick(occasion = makeScene(null))
        }
        // Descuento desesperado: el director puede regalar una última.
        if (onPitch && inExtraOfSecond && myGoals <= oppGoals && myGoals + 1 >= oppGoals && rng.nextFloat() < .12f) {
            return Tick(occasion = makeScene(null))
        }
        return Tick()
    }

    private fun makeScene(forced: SceneType?): SceneSpec {
        val spec = AiDirector.buildScene(
            SceneContext(
                career = career.copy(player = player),
                script = script,
                my = my,
                opp = opp,
                minute = minute + extra,
                myGoals = myGoals,
                oppGoals = oppGoals,
                minutesPlayed = minutesPlayed,
                usedTypes = usedTypes.toList(),
                seen = seen,
                forced = forced,
                salt = saltCounter++,
            ),
        )
        usedTypes += spec.type
        return spec
    }

    private fun rosterChanges(label: String) {
        val enter = script.enterMinute
        if (!onPitch && !everPlayed && enter != null && minute >= enter && !player.isInjured) {
            onPitch = true
            everPlayed = true
            val out = myRoster.filter { it.line != 0 }.random(rng).short
            push(FeedItem(label, Narrator.subIn(rng, player.callName, out), FeedKind.SUB, mine = true))
        }
        val exit = script.exitMinute
        if (onPitch && exit != null && minute >= exit && !(extra > 0)) {
            onPitch = false
            val inName = myRoster.drop(11).random(rng).short
            push(FeedItem(label, Narrator.subOut(rng, player.callName, inName), FeedKind.SUB, mine = true))
        }
    }

    private fun teamEvents(label: String) {
        val tempo = script.tempo
        val myRate = myXg * (if (onPitch) .62f else .82f) / 90f * tempo
        val oppRate = oppXg * (if (onPitch && player.position == Position.DEFENSOR) .72f else .9f) / 90f * tempo
        if (rng.nextFloat() < myRate) {
            myGoals++
            val name = myRoster.filter { it.line >= 2 }.random(rng).short
            push(FeedItem(label, Narrator.mateGoal(rng, name, my.name), FeedKind.GOAL_MINE))
            ballX = .5f
            ballY = .05f
            if (onPitch) rating += .08f
        } else if (rng.nextFloat() < myRate * 3.2f) {
            val name = myRoster.filter { it.line >= 2 }.random(rng).short
            push(FeedItem(label, Narrator.teamChance(rng, name), FeedKind.INFO))
            ballY = .12f
        }
        if (rng.nextFloat() < oppRate) {
            oppGoals++
            val name = oppRoster.filter { it.line >= 2 }.random(rng).short
            push(FeedItem(label, Narrator.rivalGoal(rng, name, opp.name), FeedKind.GOAL_OPP))
            ballX = .5f
            ballY = .95f
            if (onPitch) rating -= if (player.position == Position.DEFENSOR) .22f else .07f
        } else if (rng.nextFloat() < oppRate * 3.2f) {
            val name = oppRoster.filter { it.line >= 2 }.random(rng).short
            push(FeedItem(label, Narrator.rivalChance(rng, name), FeedKind.INFO))
            ballY = .88f
        }
        if (rng.nextFloat() < .012f) {
            push(FeedItem(label, Narrator.filler(rng), FeedKind.INFO))
        }
        if (rng.nextFloat() < .012f * script.refStrict) {
            val name = oppRoster.filter { it.line in 1..2 }.random(rng).short
            push(FeedItem(label, "Amarilla para $name. ${script.referee} no perdona.", FeedKind.CARD))
        }
        if (onPitch && rng.nextFloat() < .0009f * ((100f - player.attr(Attr.PHYSICAL)) / 50f) * (1.4f - player.energy / 100f)) {
            injuryDays = rng.nextInt(5, 22)
            push(FeedItem(label, "Te duele el muslo y pides el cambio. Parece que estarás $injuryDays días afuera.", FeedKind.MY_BAD))
            plays += MyPlay(label, "Te lesionas y sales del partido", -.1f, Attr.PHYSICAL, false, "Físico ${player.attr(Attr.PHYSICAL).toInt()} y energía ${player.energy.toInt()}: el cuerpo dijo basta.")
        }
    }

    private fun passivePlay(label: String) {
        val stats = AiDirector.effectiveStats(player, minutesPlayed)
        if (rng.nextFloat() > .1f + script.tempo * .05f) return
        val kind = pickPlay()
        val attr = stats[kind.attr]
        val against = when (kind) {
            PlayKind.PASS -> opp.defense - 5f
            PlayKind.DRIBBLE -> opp.defense
            PlayKind.RUN -> opp.defense - 3f
            PlayKind.DUEL -> opp.quality - 3f
            PlayKind.TACKLE -> opp.attack - 2f
            PlayKind.SHOT -> opp.defense + 2f
        }
        val success = rng.nextFloat() < 1f / (1f + exp(-(attr - against) / 7f))
        val text = Narrator.playText(rng, kind.key, success)
        val size = when (kind) {
            PlayKind.PASS -> .08f
            PlayKind.DRIBBLE -> .11f
            PlayKind.RUN -> .07f
            PlayKind.DUEL -> .07f
            PlayKind.TACKLE -> .13f
            PlayKind.SHOT -> .1f
        }
        val delta = if (success) size * .75f else -size
        rating += delta
        when (kind) {
            PlayKind.PASS -> if (success) line.passesOk++ else line.passesBad++
            PlayKind.DRIBBLE -> if (success) line.dribblesWon++ else line.dribblesLost++
            PlayKind.DUEL, PlayKind.RUN -> if (success) line.duelsWon++ else line.duelsLost++
            PlayKind.TACKLE -> if (success) line.tacklesWon++ else line.tacklesLost++
            PlayKind.SHOT -> {
                line.shots++
                if (success) line.onTarget++
            }
        }
        if (kind == PlayKind.TACKLE && !success && rng.nextFloat() < .1f * script.refStrict) {
            giveYellow(label)
        }
        val why = "${kind.attr.label} ${attr.toInt()}"
        plays += MyPlay(label, text, delta, kind.attr, false, why)
        push(FeedItem(label, text, if (success) FeedKind.MY_GOOD else FeedKind.MY_BAD, delta))
        mySpotlight = 1f
    }

    private fun giveYellow(label: String) {
        if (yellow) {
            red = true
            onPitch = false
            rating -= .9f
            push(FeedItem(label, "¡Segunda amarilla! Te vas a las duchas.", FeedKind.CARD, mine = true))
            plays += MyPlay(label, "Te expulsan por doble amarilla", -.9f, Attr.COMPOSURE, true, "Temple ${player.attr(Attr.COMPOSURE).toInt()}")
        } else {
            yellow = true
            rating -= .15f
            push(FeedItem(label, "Amarilla para ti. ${script.referee} te tiene en la mira.", FeedKind.CARD, mine = true))
            plays += MyPlay(label, "Te muestran amarilla", -.15f, Attr.COMPOSURE, false, "Temple ${player.attr(Attr.COMPOSURE).toInt()}")
        }
    }

    private fun pickPlay(): PlayKind {
        val w: List<Pair<PlayKind, Float>> = when (player.position) {
            Position.DELANTERO -> listOf(PlayKind.RUN to 26f, PlayKind.DUEL to 20f, PlayKind.PASS to 18f, PlayKind.DRIBBLE to 16f, PlayKind.SHOT to 18f, PlayKind.TACKLE to 2f)
            Position.EXTREMO -> listOf(PlayKind.DRIBBLE to 30f, PlayKind.RUN to 24f, PlayKind.PASS to 24f, PlayKind.SHOT to 10f, PlayKind.DUEL to 8f, PlayKind.TACKLE to 4f)
            Position.MEDIOCAMPISTA -> listOf(PlayKind.PASS to 44f, PlayKind.TACKLE to 18f, PlayKind.DRIBBLE to 12f, PlayKind.DUEL to 14f, PlayKind.SHOT to 8f, PlayKind.RUN to 4f)
            Position.DEFENSOR -> listOf(PlayKind.TACKLE to 40f, PlayKind.DUEL to 26f, PlayKind.PASS to 22f, PlayKind.RUN to 10f, PlayKind.DRIBBLE to 2f)
        }
        var x = rng.nextFloat() * w.fold(0f) { a, b -> a + b.second }
        for ((k, v) in w) {
            x -= v
            if (x <= 0f) return k
        }
        return w.first().first
    }

    /** Tus goles (true) y asistencias (false) de este partido, en orden. */
    val contributions = ArrayList<Boolean>()

    /** Vuelve de una cinemática y sus consecuencias entran al partido. */
    fun applyScene(result: SceneResult) {
        steps += MatchStep(ticks, MatchStep.SCENE, scene = result)
        pendingOccasion = null
        val label = clock
        rating += result.ratingDelta
        line.shots += result.shots
        line.onTarget += result.onTarget
        line.keyPasses += result.keyPasses
        line.passesOk += result.passes
        line.passesBad += result.passesBad
        line.dribblesWon += result.dribblesWon
        line.dribblesLost += result.dribblesLost
        line.tacklesWon += result.tacklesWon
        line.tacklesLost += result.tacklesLost
        if (result.shotSide < 0) shotsLeft++
        if (result.shotSide > 0) shotsRight++
        result.nemesis?.let { nemesis = it }
        when (result.outcome) {
            SceneOutcome.GOAL -> {
                myGoals++
                line.goals++
                contributions += true
                push(FeedItem(label, result.line, FeedKind.GOAL_MINE, result.ratingDelta, mine = true))
                ballY = .02f
                ballX = .5f
            }
            SceneOutcome.ASSIST -> {
                myGoals++
                line.assists++
                contributions += false
                push(FeedItem(label, result.line, FeedKind.GOAL_MINE, result.ratingDelta, mine = true))
                ballY = .02f
                ballX = .5f
            }
            SceneOutcome.CONCEDED -> {
                oppGoals++
                push(FeedItem(label, result.line, FeedKind.GOAL_OPP, result.ratingDelta))
                ballY = .98f
                ballX = .5f
            }
            else -> {
                push(FeedItem(label, result.line, if (result.ratingDelta >= 0f) FeedKind.MY_BIG else FeedKind.MY_BAD, result.ratingDelta))
            }
        }
        if (result.skillsUsed.isNotEmpty()) push(FeedItem(label, "✦ ${result.skillsUsed.joinToString(" · ")}", FeedKind.MY_BIG))
        plays += MyPlay(label, "${result.type.label}: ${result.line}", result.ratingDelta, result.keyAttr, true, result.explanation)
        if (result.yellowCard) giveYellow(label)
        result.followUp?.let { queuedScene = it }
        mySpotlight = 1f
        onChange?.invoke()
    }

    fun halftimeTalk(): String {
        push(FeedItem("46'", "Arranca el segundo tiempo.", FeedKind.WHISTLE))
        val trailing = myGoals < oppGoals
        val leading = myGoals > oppGoals
        return Narrator.halftime(rng, trailing, leading, player.callName, rating, onPitch).also { halftimeNote = it }
    }

    fun finishReport(): MatchReport {
        var finalRating = if (everPlayed) rating else 0f
        if (everPlayed) {
            finalRating += when {
                myGoals > oppGoals -> .25f
                myGoals < oppGoals -> -.2f
                else -> 0f
            }
            finalRating = finalRating.coerceIn(3f, 10f)
        }
        val motm = everPlayed && minutesPlayed >= 25 && finalRating >= 8f && myGoals >= oppGoals
        val objective = script.objectiveRating?.let { if (everPlayed) finalRating >= it else null }
        return MatchReport(
            script = script,
            myGoals = myGoals,
            oppGoals = oppGoals,
            rating = finalRating,
            minutes = minutesPlayed,
            started = script.starts,
            line = line,
            plays = plays.toList(),
            motm = motm,
            objectiveMet = objective,
            yellow = yellow,
            red = red,
            injuryDays = injuryDays,
            nemesis = nemesis,
            shotsLeft = shotsLeft,
            shotsRight = shotsRight,
            seen = seen,
            verdict = Narrator.coachVerdict(rng, finalRating, minutesPlayed),
            lastScene = usedTypes.lastOrNull(),
            contributions = contributions.toList(),
            forfeited = forfeited,
        )
    }

    /** Mueve la pelota del minipartido: sólo es visual, no decide nada. */
    private fun visualDrift() {
        val push = if (visual.nextFloat() < .5f + (myXg - oppXg) * .08f) -1f else 1f
        ballY = (ballY + push * (visual.nextFloat() * .28f)).coerceIn(.06f, .94f)
        ballX = (ballX + (visual.nextFloat() - .5f) * .42f).coerceIn(.08f, .92f)
        mySpotlight = (mySpotlight - .34f).coerceAtLeast(0f)
    }

    val arcLabel: String
        get() = if (script.arc == MatchArc.ORDINARY) "" else script.headline
}
