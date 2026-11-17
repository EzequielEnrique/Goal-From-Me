package com.goalfromme.engine

import com.goalfromme.ai.MatchArc
import com.goalfromme.ai.MatchScript
import com.goalfromme.ai.Narrator
import com.goalfromme.model.Career
import com.goalfromme.model.DtPlayer
import com.goalfromme.model.Mentality
import com.goalfromme.model.Tactics
import kotlin.math.exp
import kotlin.random.Random

/** Un jugador tuyo durante el partido: lo que cambia minuto a minuto. */
class LivePlayer(val base: DtPlayer, var onPitch: Boolean) {
    var energy = base.energy
    var minutes = 0
    var goals = 0
    var yellow = false
    var red = false
    var injuryDays = 0
    var subbedOut = false
    var rating = 6f
    val name get() = base.name
    val short get() = base.short
    val line get() = base.line
    val started = onPitch

    /** Lo que rinde ahora: cansado y desanimado rinde menos. */
    fun effective(): Float = base.skill * (.72f + .28f * (energy / 100f).coerceIn(0f, 1f)) * (.96f + base.morale / 2500f)
}

data class DtOption(val label: String, val blurb: String)

/** Un momento del partido en que el DT tiene que decidir algo. El partido se queda quieto hasta que elige. */
data class DtDecision(val id: String, val title: String, val text: String, val options: List<DtOption>)

/** La charla del entretiempo. */
enum class TalkKind(val label: String, val blurb: String) {
    CALMA("Calma", "Bajar la ansiedad. Recupera un poco de energía."),
    MOTIVAR("Motivar", "Palabras justas: el equipo sale con más ganas."),
    SACUDIR("Sacudir el vestuario", "Un grito a tiempo. Rinde si van perdiendo y el ánimo aguanta; si no, se cierran."),
}

data class DtTick(val halftime: Boolean = false, val ended: Boolean = false, val decision: DtDecision? = null)

/** Cómo terminó cada jugador tuyo el partido. */
data class LineupLine(
    val name: String, val short: String, val line: Int, val started: Boolean, val minutes: Int, val energy: Float,
    val goals: Int, val yellow: Boolean, val red: Boolean, val injuryDays: Int, val rating: Float,
)

data class DtMatchReport(
    val script: MatchScript,
    val myGoals: Int,
    val oppGoals: Int,
    /** Tu nota como DT (3..10). */
    val rating: Float,
    val expectedPoints: Float,
    val myQuality: Float,
    val lineup: List<LineupLine>,
    /** Lo que vale la pena recordar: goles, tarjetas, cambios, decisiones. */
    val events: List<FeedItem>,
    val decisions: List<Pair<String, String>>,
    val subsUsed: Int,
    val verdict: String,
    val motm: String?,
    val seen: Set<Long>,
    val tactics: Tactics,
    /** Lo abandonaste: se da por perdido y no paga premios. */
    val forfeited: Boolean = false,
)

/**
 * El partido cuando eres el DT: once contra once, minuto a minuto. Nada de lo que pasa depende de un jugador tuyo
 * con los dedos: lo que decide es el plantel que pusiste, la táctica, los cambios y lo que eliges en los momentos
 * clave. El tablero acompaña lo que pasa acá (ver [BoardFeed]).
 */
class DtMatchEngine(override val career: Career, val script: MatchScript) : BoardFeed {
    private val rng = Random(script.seed xor 0xD7L)
    private val visual = Random(script.seed xor 0x7A11L)
    override val my = career.club
    override val opp = career.clubById(script.oppId)
    val home = career.clubById(script.fixture.home)
    val away = career.clubById(script.fixture.away)
    private val dt = career.dt ?: error("No hay DT en esta carrera")

    var tactics: Tactics = dt.tactics
        private set
    /** El once que sale, en orden: el arquero y después cada jugador de campo en la posición de la táctica con su índice. */
    private val startOrder: List<String> = run {
        // Un titular lesionado o suspendido no sale: si hace falta, el once se arma con los mejores disponibles.
        val valid = dt.starters.filter { n -> dt.squad.firstOrNull { it.name == n }?.available == true }.distinct()
        if (valid.size < 11) DtEngine.autoStarters(dt.squad, dt.tactics) else valid
    }
    val all: List<LivePlayer> = run {
        val starters = startOrder.toSet()
        dt.squad.map { LivePlayer(it, it.name in starters) }
    }
    private val byName = all.associateBy { it.name }
    val lineup: List<LivePlayer> get() = all.filter { it.onPitch }

    /** Quién está en el arco (null si el arquero se fue y no hubo cambio). */
    private var gkSlot: String? = startOrder.firstOrNull()
    /** Los jugadores de campo en orden: el de índice i juega en la posición i de la táctica (sin contar el arco). */
    private val fieldOrder: MutableList<String> = startOrder.drop(1).toMutableList()

    val keeper: LivePlayer? get() = gkSlot?.let { byName[it] }?.takeIf { it.onPitch }
    /** Los de campo en el orden de la pizarra (el mismo de las posiciones de [tactics]). */
    val outfield: List<LivePlayer> get() = fieldOrder.mapNotNull { byName[it] }.filter { it.onPitch }

    /** [inn] entra en el lugar de [out]: misma posición en la cancha. */
    private fun takePlace(out: LivePlayer, inn: LivePlayer) {
        out.onPitch = false
        out.subbedOut = true
        inn.onPitch = true
        if (gkSlot == out.name) gkSlot = inn.name
        else {
            val i = fieldOrder.indexOf(out.name)
            if (i >= 0) fieldOrder[i] = inn.name else fieldOrder += inn.name
        }
    }

    /** [p] se fue (roja o lesión) y nadie entra: su posición queda vacía y el dibujo se acomoda con uno menos. */
    private fun leaveShort(p: LivePlayer) {
        p.onPitch = false
        if (gkSlot == p.name) { gkSlot = null; return }
        val i = fieldOrder.indexOf(p.name)
        if (i < 0) return
        fieldOrder.removeAt(i)
        if (tactics.custom && i < tactics.spots.size && tactics.spots.size > 1) {
            tactics = tactics.copy(spots = tactics.spots.filterIndexed { k, _ -> k != i })
        }
    }
    val bench: List<LivePlayer> get() = all.filter { !it.onPitch && !it.subbedOut && it.base.available && it.red.not() && it.injuryDays == 0 }
    var subsLeft = DtEngine.SUBS
        private set

    var minute = 0
        private set
    var extra = 0
        private set
    var inSecondHalf = false
        private set
    var ended = false
        private set
    private val addedFirst = rng.nextInt(0, 4)
    private val addedSecond = rng.nextInt(1, 7)
    override var myGoals = 0
        private set
    override var oppGoals = 0
        private set
    override var ballY = .5f
        private set
    var ballX = .5f
        private set
    override val onPitch: Boolean get() = false

    val feed = ArrayDeque<FeedItem>()
    val events = mutableListOf<FeedItem>()
    /** Quién domina: -1 el rival, +1 tú. Solo cambia la probabilidad de las ocasiones, un poco. */
    var momentum = 0f
        private set

    var decision: DtDecision? = null
        private set

    // ---- el registro para poder retomar el partido (ver `LiveMatch.kt`)
    /** Cuántas veces se llamó a [tick]. */
    var ticks = 0
        private set
    private val steps = mutableListOf<MatchStep>()
    /** Terminó el primer tiempo y todavía no se eligió la charla. */
    var awaitingTalk = false
        private set
    /** Se llama después de cada minuto y de cada cosa que decide el DT: el juego aprovecha para guardar por dónde va. */
    var onChange: (() -> Unit)? = null

    fun journal(): List<MatchStep> = steps.toList()

    private fun record(step: MatchStep) {
        steps += step
        onChange?.invoke()
    }

    /** Rehace el partido hasta donde había quedado: [target] ticks, con lo que hizo el DT en su lugar (ver `MatchEngine.replay`). */
    fun replay(target: Int, journal: List<MatchStep>) {
        val listener = onChange
        onChange = null
        var i = 0
        while (true) {
            while (i < journal.size && journal[i].at <= ticks) {
                val st = journal[i++]
                when (st.kind) {
                    MatchStep.DECIDE -> decide(st.index)
                    MatchStep.TACTICS -> st.tactics?.let { setTactics(it, st.order.ifEmpty { null }) }
                    MatchStep.SUBS -> substituteAll(st.subs)
                    MatchStep.TALK -> st.talk?.let { halftimeTalk(it) }
                }
            }
            if (ticks >= target) break
            tick()
        }
        onChange = listener
    }

    /** Pone el relato tal como se veía antes de cerrar el juego (ver `MatchEngine.restoreText`). */
    fun restoreText(savedFeed: List<FeedItem>, savedEvents: List<FeedItem>) {
        if (savedFeed.size == feed.size) { feed.clear(); feed.addAll(savedFeed) }
        if (savedEvents.size == events.size) { events.clear(); events.addAll(savedEvents) }
    }

    var forfeited = false
        private set

    /** Abandonar el partido: se da por perdido 3-0 (o por más, si ya ibas perdiendo por más) y los goles no cuentan. */
    fun forfeit() {
        if (ended) return
        forfeited = true
        val (m, o) = LiveMatches.forfeitScore(oppGoals)
        myGoals = m
        oppGoals = o
        all.forEach { it.goals = 0 }
        decision = null
        awaitingTalk = false
        ended = true
        push(FeedItem(clock, "Abandonaste el partido: se da por perdido $m-$o.", FeedKind.WHISTLE), remember = true)
    }
    private var decisionsAsked = 0
    private var lastDecisionMinute = -99
    private val askedIds = HashSet<String>()
    private val decisionsLog = ArrayList<Pair<String, String>>()
    private var adaptUntil = -1
    private var boostAtt = 0f
    private var boostDef = 0f
    private var boostUntil = -1
    private var talkAtt = 0f
    private var talkDef = 0f
    private var oppSlow = 0f
    private var oppSlowUntil = -1
    private var halftimeDone = false
    private val oppRoster = Roster.of(opp)
    private val seen = career.ledger.toMutableSet().also { it += script.fingerprint }
    private val gkBonus = if (DtEngine.hasStaff(career, "arqueros")) 2f else 0f
    private val adaptMinutes = if (DtEngine.hasStaff(career, "curso")) 2 else 5

    /** El rival: su fuerza sale del club y de su estilo. */
    private val oppStrength: DtEngine.Strength = run {
        val tilt = when (opp.style) {
            com.goalfromme.model.ClubStyle.PRESION, com.goalfromme.model.ClubStyle.CONTRA -> 1.03f to .98f
            com.goalfromme.model.ClubStyle.BLOQUE_BAJO, com.goalfromme.model.ClubStyle.FISICO -> .97f to 1.04f
            else -> 1f to 1f
        }
        DtEngine.Strength(opp.attack * tilt.first, opp.defense * tilt.second)
    }

    /** La fuerza con la que arrancas, descansado: la referencia para saber qué se esperaba de ti. */
    val startStrength: DtEngine.Strength = strength()
    val expectedPoints: Float = DtEngine.expectedPoints(startStrength.quality, oppStrength.quality, script.meIsHome)

    val clock: String
        get() = when {
            extra > 0 && !inSecondHalf -> "45+$extra'"
            extra > 0 -> "90+$extra'"
            else -> "$minute'"
        }
    val homeGoals get() = if (script.meIsHome) myGoals else oppGoals
    val awayGoals get() = if (script.meIsHome) oppGoals else myGoals
    val arcLabel: String get() = if (script.arc == MatchArc.ORDINARY) "" else script.headline

    init {
        push(FeedItem("0'", Narrator.kickoff(rng, home.stadium, script.weather.label, script.crowd), FeedKind.WHISTLE))
        push(FeedItem("0'", "Sales con un ${tactics.label}, mentalidad ${tactics.mentality.label.lowercase()} y presión ${tactics.pressing.label.lowercase()}.", FeedKind.INFO))
    }

    private fun push(item: FeedItem, remember: Boolean = false) {
        feed.addFirst(item)
        if (feed.size > 60) feed.removeLast()
        if (remember) events += item
    }

    /** La fuerza de tu equipo ahora mismo: con el cansancio, la táctica, lo que se está asimilando y los empujones. */
    fun strength(): DtEngine.Strength {
        val xi = lineup
        if (xi.isEmpty()) return DtEngine.Strength(25f, 25f)
        val base = DtEngine.strength(xi.map { it.line }, xi.map { it.effective() }, tactics, dt.philosophy, dt.cohesion, gkBonus, TeamMorale.ofXi(xi.map { it.base }))
        val adapting = if (minute < adaptUntil) .92f else 1f
        val men = 11f / xi.size.coerceAtLeast(7)
        val short = if (xi.size < 11) 1f / men else 1f
        val ba = 1f + (if (minute < boostUntil) boostAtt else 0f) + talkAtt
        val bd = 1f + (if (minute < boostUntil) boostDef else 0f) + talkDef
        return DtEngine.Strength((base.att * adapting * short * ba).coerceIn(15f, 99f), (base.def * adapting * short * bd).coerceIn(15f, 99f))
    }

    private fun xg(att: Float, def: Float, isHome: Boolean): Float =
        (1.2f + (att - def) * .05f + if (isHome) .2f else 0f).coerceIn(.15f, 3.2f)

    // ------------------------------------------------------------ el minuto a minuto

    fun tick(): DtTick {
        val t = advance()
        ticks++
        if (t.halftime) awaitingTalk = true
        onChange?.invoke()
        return t
    }

    private fun advance(): DtTick {
        if (ended) return DtTick(ended = true)
        if (decision != null) return DtTick(decision = decision)
        val inExtraOfFirst = !inSecondHalf && minute == 45
        val inExtraOfSecond = minute == 90
        if (inExtraOfFirst && extra >= addedFirst) {
            inSecondHalf = true
            extra = 0
            halftimeDone = true
            push(FeedItem("45'", "Final del primer tiempo.", FeedKind.WHISTLE))
            return DtTick(halftime = true)
        }
        if (inExtraOfSecond && extra >= addedSecond) {
            ended = true
            push(FeedItem(clock, "¡Final del partido!", FeedKind.WHISTLE))
            return DtTick(ended = true)
        }
        if (inExtraOfFirst || inExtraOfSecond) extra++ else minute++
        val label = clock
        // Cansancio: la presión alta y la mentalidad ofensiva gastan más; el arquero casi nada.
        val drain = drainPerMinute(tactics)
        for (p in lineup) {
            p.minutes++
            val lf = when (p.line) { 0 -> .25f; 2 -> 1.1f; else -> 1f }
            p.energy = (p.energy - drain * lf).coerceAtLeast(0f)
        }
        teamEvents(label)
        if (ended) return DtTick(ended = true)
        visualDrift()
        momentum = (momentum * .97f + (visual.nextFloat() - .5f) * .06f).coerceIn(-1f, 1f)
        val d = maybeDecision()
        if (d != null) {
            decision = d
            return DtTick(decision = d)
        }
        return DtTick()
    }

    private fun scorer(): LivePlayer? {
        val xi = lineup.filter { it.line != 0 }
        if (xi.isEmpty()) return null
        val w = xi.map { when (it.line) { 3 -> 5f; 2 -> 2f; else -> .5f } * (.5f + it.effective() / 100f) }
        var t = rng.nextFloat() * w.sum()
        for (i in xi.indices) { t -= w[i]; if (t <= 0f) return xi[i] }
        return xi.last()
    }

    /** El rival también se cansa con los minutos (como tus jugadores con la energía): al final ataca y defiende un poco peor. */
    private fun oppTire(): Float = 1f - .11f * ((minute + extra).coerceAtMost(95) / 90f)

    private fun teamEvents(label: String) {
        val s = strength()
        val slow = if (minute < oppSlowUntil) 1f - oppSlow else 1f
        val tire = oppTire()
        val myRate = xg(s.att, oppStrength.def * tire, script.meIsHome) / 90f * script.tempo * (1f + momentum * .15f)
        val oppRate = xg(oppStrength.att * slow * tire, s.def, !script.meIsHome) / 90f * script.tempo * (1f - momentum * .15f)
        if (rng.nextFloat() < myRate) {
            myGoals++
            val who = scorer()
            who?.let { it.goals++; it.rating += 1f }
            push(FeedItem(label, Narrator.mateGoal(rng, who?.short ?: my.short, my.name), FeedKind.GOAL_MINE, mine = true), remember = true)
            ballX = .5f; ballY = .05f
            momentum = (momentum + .25f).coerceAtMost(1f)
            lineup.forEach { it.rating += .1f }
        } else if (rng.nextFloat() < myRate * 3f) {
            val who = scorer()
            push(FeedItem(label, Narrator.teamChance(rng, who?.short ?: my.short), FeedKind.INFO))
            ballY = .12f
            momentum = (momentum + .06f).coerceAtMost(1f)
        }
        if (rng.nextFloat() < oppRate) {
            oppGoals++
            val name = oppRoster.filter { it.line >= 2 }.random(rng).short
            push(FeedItem(label, Narrator.rivalGoal(rng, name, opp.name), FeedKind.GOAL_OPP), remember = true)
            ballX = .5f; ballY = .95f
            momentum = (momentum - .25f).coerceAtLeast(-1f)
            lineup.forEach { if (it.line <= 1) it.rating -= .25f else it.rating -= .08f }
        } else if (rng.nextFloat() < oppRate * 3f) {
            val name = oppRoster.filter { it.line >= 2 }.random(rng).short
            push(FeedItem(label, Narrator.rivalChance(rng, name), FeedKind.INFO))
            ballY = .88f
            momentum = (momentum - .06f).coerceAtLeast(-1f)
        }
        if (rng.nextFloat() < .012f) push(FeedItem(label, Narrator.filler(rng), FeedKind.INFO))
        // Tarjetas: más con un árbitro estricto y con presión alta.
        if (rng.nextFloat() < .011f * script.refStrict * tactics.pressing.fatigue) {
            val who = lineup.filter { it.line in 1..2 && !it.red }.randomOrNull(rng)
            if (who != null) card(who, label)
        }
        if (rng.nextFloat() < .009f * script.refStrict) {
            val name = oppRoster.filter { it.line in 1..2 }.random(rng).short
            push(FeedItem(label, "Amarilla para $name. ${script.referee} no perdona.", FeedKind.CARD))
        }
        // Lesiones: el cansado se rompe.
        for (p in lineup) {
            if (p.injuryDays == 0 && rng.nextFloat() < .00025f * (1.6f - p.energy / 100f) * 2f) {
                p.injuryDays = 4 + rng.nextInt(18)
                push(FeedItem(label, "${p.short} se queda tirado y pide el cambio. Parece que serán ${p.injuryDays} días.", FeedKind.MY_BAD, mine = true), remember = true)
                injuredOff(p, label)
                break
            }
        }
    }

    /** Un lesionado deja la cancha: entra el mejor del banco en su puesto si quedan cambios; si no, se juega con uno menos. */
    private fun injuredOff(p: LivePlayer, label: String) {
        val sub = if (subsLeft > 0) bench.filter { it.line == p.line }.maxByOrNull { it.effective() } ?: bench.maxByOrNull { it.effective() } else null
        if (sub != null) {
            takePlace(p, sub)
            subsLeft--
            push(FeedItem(label, "Entra ${sub.short} por ${p.short}.", FeedKind.SUB, mine = true), remember = true)
        } else {
            p.subbedOut = true
            leaveShort(p)
            push(FeedItem(label, "Sin cambios: ${my.short} sigue con ${lineup.size}.", FeedKind.INFO))
        }
    }

    private fun card(p: LivePlayer, label: String) {
        if (p.yellow) {
            p.red = true
            leaveShort(p)
            p.rating -= 1f
            push(FeedItem(label, "¡Segunda amarilla para ${p.short}! ${my.short} se queda con ${lineup.size}.", FeedKind.CARD, mine = true), remember = true)
        } else {
            p.yellow = true
            p.rating -= .3f
            push(FeedItem(label, "Amarilla para ${p.short}.", FeedKind.CARD, mine = true), remember = true)
        }
    }

    // ------------------------------------------------------------ decisiones del banco

    private fun maybeDecision(): DtDecision? {
        if (decisionsAsked >= 3 || extra > 0 || minute - lastDecisionMinute < 12 || minute >= 89) return null
        val myQ = startStrength.quality
        val tired = lineup.filter { it.energy < 32f }.maxByOrNull { it.base.skill }
        val cands = buildList<Pair<String, DtDecision>> {
            if (minute in 15..40 && momentum < -.3f) add("bandas" to DtDecision(
                "bandas", "Te están pasando por arriba",
                "El rival domina y llega por las bandas. El ayudante te mira.",
                listOf(
                    DtOption("Cerrar las bandas", "Los laterales no pasan de mitad de cancha: más defensa, menos ataque, 15 minutos."),
                    DtOption("Presionar más arriba", "Ir a buscarlos a su campo: más ataque, se cansa el equipo."),
                    DtOption("Aguantar", "El plan es el plan. Ya va a pasar."),
                ),
            ))
            if (tired != null && minute in 50..82 && subsLeft > 0) add("cansado" to DtDecision(
                "cansado", "${tired.short} pide el cambio",
                "Está al ${tired.energy.toInt()}% de energía. Si sigue, rinde menos y se puede romper.",
                listOf(
                    DtOption("Cambiarlo ahora", "Entra el mejor del banco en su puesto."),
                    DtOption("Que aguante", "Diez minutos más. Un riesgo."),
                ),
            ))
            if (minute >= 62 && myGoals < oppGoals) add("remontar" to DtDecision(
                "remontar", "Vas perdiendo ${myGoals}-${oppGoals}",
                "Queda poco. ¿Qué haces?",
                listOf(
                    DtOption("Todo al ataque", "Mentalidad ofensiva y todos arriba: más goles de un lado y del otro."),
                    DtOption("Un delantero por un defensor", "Cambio ofensivo con lo que hay en el banco."),
                    DtOption("Mantener el plan", "Confías en lo que trabajaste."),
                ),
            ))
            if (minute >= 74 && myGoals == oppGoals + 1) add("cerrar" to DtDecision(
                "cerrar", "Ganas por uno",
                "Faltan ${90 - minute} minutos. ¿Cierras el partido?",
                listOf(
                    DtOption("Cinco atrás", "Bloque bajo: cuesta mucho que te lleguen, no atacas más."),
                    DtOption("Seguir jugando", "Si entra el segundo, se termina."),
                    DtOption("Perder tiempo", "El partido se corta cada dos minutos. El árbitro puede amonestar."),
                ),
            ))
            if (minute >= 80 && myGoals == oppGoals) add("empate" to DtDecision(
                "empate", "Empate en el final",
                "Un punto en la mano o tres en juego.",
                listOf(
                    DtOption("Ir a buscarlo", "Todos arriba hasta el final."),
                    DtOption("Asegurar el punto", "Que no pase nada."),
                    DtOption("Como venimos", "Sin cambios."),
                ),
            ))
            if (script.refStrict > 1.05f && minute in 30..70 && rng.nextFloat() < .5f) add("capitan" to DtDecision(
                "capitan", "Tu capitán discute con el árbitro",
                "${script.referee} ya le avisó una vez.",
                listOf(
                    DtOption("Calmarlo", "Lo llamas al costado. Se enfría."),
                    DtOption("Dejarlo", "Que presione al árbitro. Puede ver la amarilla."),
                ),
            ))
            if (minute in 8..22 && oppStrength.quality > myQ + 3f) add("crack" to DtDecision(
                "crack", "El 10 rival está encendido",
                "Cada pelota que agarra es peligro.",
                listOf(
                    DtOption("Marca personal", "Un volante lo sigue a todos lados: menos ataque tuyo."),
                    DtOption("Que lo cuide la línea", "Sin cambios."),
                    DtOption("Patada a tiempo", "Que sepa que está en un partido. Lo frena un rato; puede costar una amarilla."),
                ),
            ))
        }.filter { it.first !in askedIds }
        if (cands.isEmpty()) return null
        // Las situaciones que dependen del marcador pesan más que las de ambiente.
        val pick = cands.firstOrNull { it.first in setOf("remontar", "cerrar", "empate", "cansado") } ?: cands[rng.nextInt(cands.size)]
        if (pick.first in setOf("bandas", "capitan", "crack") && rng.nextFloat() < .45f) return null
        askedIds += pick.first
        decisionsAsked++
        lastDecisionMinute = minute
        return pick.second
    }

    /**
     * Cómo está el equipo en el momento de decidir: de esto depende cuánto rinde cada opción. Una misma orden no da lo
     * mismo con el equipo fundido que fresco, de local con la cancha llena que de visitante, con un árbitro estricto o
     * uno que deja jugar.
     */
    data class Situation(
        /** Energía media de los que están en cancha (0..100). */
        val energy: Float,
        /** Ánimo medio de los que están en cancha (0..100). */
        val morale: Float,
        /** Cohesión del plantel (0..100). */
        val cohesion: Float,
        /** Cuánto empuja tu gente (0 si eres visitante) y cuánto presiona la del rival (0 si eres local). */
        val homeCrowd: Float,
        val awayCrowd: Float,
        val refStrict: Float,
        /** Lluvia, tormenta o barro: correr cuesta más. */
        val heavy: Boolean,
        val oppStyle: com.goalfromme.model.ClubStyle,
        /** Tu fuerza menos la del rival (calidad). */
        val gap: Float,
        val momentum: Float,
        /** Minutos que quedan. */
        val left: Int,
        /** Tus goles menos los del rival. */
        val diff: Int,
        /** El psicólogo deportivo multiplica lo que rinden las palabras. */
        val psych: Float,
    ) {
        val fresh: Float get() = (energy / 100f).coerceIn(0f, 1f)
        /** -1 por el piso, 0 normal, +1 por las nubes. */
        val mood: Float get() = ((morale - 50f) / 50f).coerceIn(-1f, 1f)
        val bond: Float get() = (cohesion / 100f).coerceIn(0f, 1f)
        /** Lo que cuesta en energía correr más: más con lluvia o barro. */
        val runCost: Float get() = if (heavy) 1.4f else 1f
    }

    /** Lo que provoca una orden del banco. Los empujones duran [mins] minutos. */
    data class Effect(
        val att: Float = 0f,
        val def: Float = 0f,
        val mins: Int = 0,
        val energy: Float = 0f,
        val momentum: Float = 0f,
        val oppSlow: Float = 0f,
        val oppSlowMins: Int = 0,
        /** Probabilidad de que alguien vea una amarilla por la orden. */
        val card: Float = 0f,
        /** Cómo reaccionó el equipo (va al relato). */
        val text: String = "",
    )

    fun situation(): Situation {
        val xi = lineup
        return Situation(
            energy = if (xi.isEmpty()) 50f else xi.map { it.energy }.average().toFloat(),
            morale = TeamMorale.ofXi(xi.map { it.base }),
            cohesion = dt.cohesion,
            homeCrowd = if (script.meIsHome) script.crowd else 0f,
            awayCrowd = if (script.meIsHome) 0f else script.crowd,
            refStrict = script.refStrict,
            heavy = script.pitch == com.goalfromme.scene.PitchState.BARRO ||
                script.weather == com.goalfromme.scene.Weather.LLUVIA || script.weather == com.goalfromme.scene.Weather.TORMENTA,
            oppStyle = opp.style,
            gap = strength().quality - oppStrength.quality,
            momentum = momentum,
            left = (90 - minute).coerceAtLeast(1),
            diff = myGoals - oppGoals,
            psych = if (DtEngine.hasStaff(career, "psicologo")) 1.5f else 1f,
        )
    }

    /** El DT eligió la opción [index] de la decisión pendiente. */
    fun decide(index: Int) {
        val d = decision ?: return
        decision = null
        record(MatchStep(ticks, MatchStep.DECIDE, index = index))
        val chosen = d.options.getOrNull(index) ?: d.options.first()
        val idx = d.options.indexOf(chosen)
        decisionsLog += d.title to chosen.label
        val label = clock
        push(FeedItem(label, "Desde el banco: ${chosen.label.lowercase()}.", FeedKind.MY_BIG, mine = true), remember = true)
        val sit = situation()
        // Las órdenes que tocan jugadores puntuales (cambios, el capitán) se resuelven acá; el resto, en [effectOf].
        val effect = when (d.id) {
            "cansado" -> tiredCall(idx, label)
            "remontar" -> if (idx == 1) {
                val out = lineup.filter { it.line == 1 }.minByOrNull { it.effective() }
                val inn = bench.filter { it.line == 3 }.maxByOrNull { it.effective() }
                if (out != null && inn != null && subsLeft > 0 && substitute(out.name, inn.name)) effectOf(d.id, idx, sit)
                else Effect(text = "No queda con qué cambiar: el equipo sigue igual.")
            } else effectOf(d.id, idx, sit)
            "capitan" -> {
                val captain = lineup.filter { it.line != 0 && !it.red }.maxByOrNull { it.base.age }
                if (idx == 0 && captain != null && captain.base.morale < 35f)
                    Effect(text = "${captain.short} no te escucha del todo, pero al menos baja el tono.")
                else effectOf(d.id, idx, sit)
            }
            else -> effectOf(d.id, idx, sit)
        }
        if (d.id == "remontar" && idx == 0) tactics = tactics.copy(mentality = Mentality.OFENSIVA)
        apply(effect, label, cardFrom = when (d.id) {
            "capitan" -> lineup.filter { it.line != 0 && !it.red }.maxByOrNull { it.base.age }?.let { listOf(it) }
            "crack" -> lineup.filter { it.line in 1..2 && !it.red }
            else -> lineup.filter { it.line != 0 && !it.red }
        })
    }

    private fun apply(e: Effect, label: String, cardFrom: List<LivePlayer>?) {
        if (e.mins > 0) { boostAtt = e.att; boostDef = e.def; boostUntil = minute + e.mins }
        if (e.energy != 0f) lineup.forEach { it.energy = (it.energy - e.energy).coerceIn(0f, 100f) }
        if (e.momentum != 0f) momentum = (momentum + e.momentum).coerceIn(-1f, 1f)
        if (e.oppSlowMins > 0) { oppSlow = e.oppSlow; oppSlowUntil = minute + e.oppSlowMins }
        if (e.text.isNotEmpty()) push(FeedItem(label, e.text, FeedKind.INFO, mine = true), remember = true)
        if (e.card > 0f && rng.nextFloat() < e.card) cardFrom?.randomOrNull(rng)?.let { card(it, label) }
    }

    /** "Cambiarlo ahora" o "que aguante" con el jugador fundido. */
    private fun tiredCall(index: Int, label: String): Effect {
        val tired = lineup.filter { it.energy < 32f }.maxByOrNull { it.base.skill } ?: return Effect()
        if (index == 0) {
            val sub = bench.filter { it.line == tired.line }.maxByOrNull { it.effective() } ?: bench.maxByOrNull { it.effective() }
            return if (sub != null && substitute(tired.name, sub.name)) Effect(text = "${sub.short} entra con todo y le da aire al equipo.", momentum = .04f)
            else Effect(text = "No hay a quién poner: ${tired.short} sigue como puede.")
        }
        tired.energy = (tired.energy - 5f).coerceAtLeast(0f)
        // Cuanto más fundido, más grande y con peor cancha, más fácil que se rompa.
        val risk = (.12f + (32f - tired.energy).coerceAtLeast(0f) / 100f + (if (situation().heavy) .06f else 0f) +
            (if (tired.base.age >= 31) .06f else 0f) - (if (DtEngine.hasStaff(career, "fisio")) .05f else 0f)).coerceIn(.05f, .6f)
        if (rng.nextFloat() < risk) {
            tired.injuryDays = 5 + rng.nextInt(12)
            push(FeedItem(label, "${tired.short} no da más: se lesiona. ${tired.injuryDays} días.", FeedKind.MY_BAD, mine = true), remember = true)
            injuredOff(tired, label)
            return Effect()
        }
        return if (tired.base.morale >= 60f) {
            tired.rating += .2f
            Effect(text = "${tired.short} aprieta los dientes y sigue: el equipo lo aplaude.", momentum = .03f)
        } else Effect(text = "${tired.short} sigue, pero arrastra la pierna.")
    }

    // ------------------------------------------------------------ lo que el DT puede tocar

    /**
     * Cambia la táctica en pleno partido: el equipo tarda unos minutos en asimilarla. Con [field] (los jugadores de campo
     * en el orden de la pizarra) cada uno pasa a la posición de [tactics] con su índice.
     */
    fun setTactics(t: Tactics, field: List<String>? = null) {
        val current = fieldOrder.filter { byName[it]?.onPitch == true }
        val newOrder = field?.takeIf { it.size == current.size && it.toSet() == current.toSet() }
        if (t == tactics && (newOrder == null || newOrder == fieldOrder)) return
        val changedShape = t.formation != tactics.formation || t.spots != tactics.spots
        when {
            newOrder != null -> { fieldOrder.clear(); fieldOrder += newOrder }
            // Una formación de las de siempre: los de campo se acomodan por su puesto (defensores atrás, delanteros arriba).
            changedShape && !t.custom -> {
                val sorted = fieldOrder.sortedBy { byName[it]?.line ?: 2 }
                fieldOrder.clear(); fieldOrder += sorted
            }
        }
        // Una pizarra con más posiciones que jugadores en cancha (por una roja) se recorta.
        val spots = if (t.custom && t.spots.size > fieldOrder.size) t.spots.take(fieldOrder.size.coerceAtLeast(1)) else t.spots
        val next = t.copy(spots = spots)
        record(MatchStep(ticks, MatchStep.TACTICS, tactics = next, order = fieldOrder.toList()))
        tactics = next
        adaptUntil = minute + adaptMinutes
        push(FeedItem(clock, "Cambio desde el banco: ${next.label}, ${next.mentality.label.lowercase()}, presión ${next.pressing.label.lowercase()}." + if (changedShape || newOrder != null) " El equipo se reacomoda." else "", FeedKind.MY_BIG, mine = true), remember = true)
    }

    /** Cuánto atacaría y defendería el equipo que está en cancha con otra táctica (sin contar el tiempo de adaptación). */
    fun previewStrength(t: Tactics): DtEngine.Strength {
        val xi = lineup
        if (xi.isEmpty()) return DtEngine.Strength(25f, 25f)
        return DtEngine.strength(xi.map { it.line }, xi.map { it.effective() }, t, dt.philosophy, dt.cohesion, gkBonus, TeamMorale.ofXi(xi.map { it.base }))
    }

    /**
     * Varios cambios en la misma parada: [pairs] son (sale, entra). Se hacen en orden mientras queden cambios; devuelve
     * cuántos se hicieron. En el relato sale una sola línea. Cada uno que entra ocupa el lugar del que sale.
     */
    fun substituteAll(pairs: List<Pair<String, String>>): Int {
        if (pairs.isNotEmpty()) record(MatchStep(ticks, MatchStep.SUBS, subs = pairs))
        if (pairs.size == 1) return if (substitute(pairs[0].first, pairs[0].second)) 1 else 0
        val done = ArrayList<Pair<LivePlayer, LivePlayer>>()
        for ((o, i) in pairs) {
            if (subsLeft <= 0 || ended) break
            val out = lineup.firstOrNull { it.name == o } ?: continue
            val inn = bench.firstOrNull { it.name == i } ?: continue
            takePlace(out, inn)
            subsLeft--
            done += out to inn
        }
        if (done.isNotEmpty()) {
            val what = done.joinToString("; ") { (o, i) -> "entra ${i.short} por ${o.short}" }
            val label = if (done.size == 2) "Doble cambio" else if (done.size == 3) "Triple cambio" else "${done.size} cambios"
            push(FeedItem(clock, "$label en ${my.short}: $what.", FeedKind.SUB, mine = true), remember = true)
        }
        return done.size
    }

    /** Sale [outName], entra [inName] (en su mismo lugar). Devuelve false si no se puede (sin cambios, jugador no disponible…). */
    fun substitute(outName: String, inName: String): Boolean {
        if (subsLeft <= 0 || ended) return false
        val out = lineup.firstOrNull { it.name == outName } ?: return false
        val inn = bench.firstOrNull { it.name == inName } ?: return false
        takePlace(out, inn)
        subsLeft--
        push(FeedItem(clock, "Cambio en ${my.short}: entra ${inn.short}, sale ${out.short}.", FeedKind.SUB, mine = true), remember = true)
        return true
    }

    /**
     * La charla del entretiempo: devuelve lo que pasó en el vestuario. Lo que rinde depende del marcador, del ánimo y la
     * cohesión del grupo, de cuánta energía les queda, de la gente y del psicólogo.
     */
    fun halftimeTalk(kind: TalkKind): String {
        awaitingTalk = false
        record(MatchStep(ticks, MatchStep.TALK, talk = kind))
        push(FeedItem("46'", "Arranca el segundo tiempo.", FeedKind.WHISTLE))
        val sit = situation()
        decisionsLog += "Entretiempo" to kind.label
        val (r, roll) = talkOf(kind, sit, rng.nextFloat())
        talkAtt = r.att; talkDef = r.def
        if (r.energy != 0f) lineup.forEach { it.energy = (it.energy + r.energy).coerceIn(0f, 100f) }
        momentum = if (kind == TalkKind.CALMA && momentum < 0f) 0f else (momentum + r.momentum).coerceIn(-1f, 1f)
        return roll
    }

    // ------------------------------------------------------------ el final

    fun finishReport(): DtMatchReport {
        val won = myGoals > oppGoals
        val lost = myGoals < oppGoals
        val points = if (won) 3f else if (lost) 0f else 1f
        var rating = 6f + (points - expectedPoints) * 1.1f + (myGoals - oppGoals) * .15f + decisionsLog.size * .05f
        rating = rating.coerceIn(3f, 10f)
        for (p in all) {
            if (p.minutes == 0) continue
            p.rating += (p.effective() - 60f) / 40f + (if (won) .3f else if (lost) -.3f else 0f)
            if (oppGoals == 0 && p.line <= 1) p.rating += .3f
            p.rating = p.rating.coerceIn(3f, 10f)
        }
        val played = all.filter { it.minutes > 0 }
        val motm = played.maxByOrNull { it.rating }
        val verdict = when {
            rating >= 8f -> "Partido redondo desde el banco."
            rating >= 6.5f -> "Un trabajo correcto."
            rating >= 5.5f -> "Faltó algo desde el banco."
            else -> "La dirigencia tomó nota."
        }
        return DtMatchReport(
            script = script,
            myGoals = myGoals,
            oppGoals = oppGoals,
            rating = rating,
            expectedPoints = expectedPoints,
            myQuality = startStrength.quality,
            lineup = played.map { LineupLine(it.name, it.short, it.line, it.started, it.minutes, it.energy, it.goals, it.yellow, it.red, it.injuryDays, it.rating) },
            events = events.toList(),
            decisions = decisionsLog.toList(),
            subsUsed = DtEngine.SUBS - subsLeft,
            verdict = verdict,
            motm = motm?.name,
            seen = seen,
            tactics = tactics,
            forfeited = forfeited,
        )
    }

    private fun visualDrift() {
        val s = strength()
        val push = if (visual.nextFloat() < .5f + (xg(s.att, oppStrength.def, script.meIsHome) - xg(oppStrength.att, s.def, !script.meIsHome)) * .08f) -1f else 1f
        ballY = (ballY + push * (visual.nextFloat() * .28f)).coerceIn(.06f, .94f)
        ballX = (ballX + (visual.nextFloat() - .5f) * .42f).coerceIn(.08f, .92f)
    }

    companion object {
        /**
         * Lo que provoca la opción [index] de la decisión [id] según cómo está el partido ([s]). Puro: no tira dados (la
         * amarilla posible va como probabilidad en [Effect.card]). Las que tocan jugadores puntuales (un cambio) se
         * resuelven en el motor y después llegan acá.
         */
        fun effectOf(id: String, index: Int, s: Situation): Effect {
            val contra = s.oppStyle == com.goalfromme.model.ClubStyle.CONTRA
            val posesion = s.oppStyle == com.goalfromme.model.ClubStyle.POSESION
            val strictness = (s.refStrict - 1f).coerceAtLeast(0f)
            return when (id) {
                "bandas" -> when (index) {
                    0 -> Effect(
                        att = -.05f, def = .05f + .07f * s.bond + (if (posesion) .02f else 0f), mins = 15,
                        text = if (s.bond >= .6f) "La línea se ordena enseguida: las bandas quedan cerradas." else "Cuesta acomodarse, pero el rival llega menos.",
                    )
                    1 -> if (s.fresh >= .55f) Effect(
                        att = .04f + .08f * s.fresh + (if (posesion) .02f else 0f), def = -.04f, mins = 15,
                        energy = 3f * s.runCost, momentum = .1f,
                        text = "Salen a morder arriba y el rival se incomoda.",
                    ) else Effect(
                        att = .02f, def = -.07f, mins = 15, energy = 4f * s.runCost,
                        text = "Les falta aire para presionar: quedan huecos atrás.",
                    )
                    else -> if (s.bond >= .55f || s.mood > .2f) Effect(momentum = -s.momentum * .6f, text = "El equipo no se desespera y la tormenta pasa.")
                    else Effect(momentum = -.05f, text = "Nadie da una indicación y el rival sigue encima.")
                }
                "remontar" -> when (index) {
                    0 -> Effect(
                        att = .08f + .08f * s.fresh + .05f * s.homeCrowd, def = -(.14f + if (contra) .06f else 0f), mins = 60,
                        momentum = .12f * s.homeCrowd,
                        text = when {
                            s.homeCrowd >= .5f -> "La tribuna empuja: el equipo se va encima."
                            s.fresh < .45f -> "Van con el corazón, pero sin piernas."
                            contra -> "Todos arriba… y el rival espera la contra."
                            else -> "Todos arriba a buscar el empate."
                        },
                    )
                    1 -> Effect(att = .05f + .04f * s.fresh, def = -.08f, mins = 60, text = "Uno más arriba: el equipo se adelanta.")
                    else -> if (s.bond >= .6f && s.mood >= 0f) Effect(att = .03f, def = .03f, mins = 20, text = "Confían en el plan y no pierden la cabeza.")
                    else Effect(momentum = -.05f, text = "El equipo espera una señal que no llega.")
                }
                "cerrar" -> when (index) {
                    0 -> Effect(
                        att = -.25f, def = (.10f + .08f * s.fresh + .03f * s.bond) * (if (s.gap < -8f) .8f else 1f), mins = 60,
                        text = if (s.fresh < .4f) "El bloque se arma, pero están fundidos: cada pelota cuesta." else "Cinco atrás y bloque bajo: el rival no encuentra espacios.",
                    )
                    1 -> Effect(
                        att = .04f + (if (s.momentum > 0f) .04f else 0f), def = if (s.fresh < .4f) -.03f else 0f, mins = 60,
                        text = if (s.momentum > 0f) "Vienen bien y van por el segundo." else "Siguen jugando, aunque el partido está cortado.",
                    )
                    else -> Effect(
                        att = -.2f, def = .05f, mins = 60,
                        oppSlow = .15f + .1f * s.homeCrowd, oppSlowMins = 60,
                        momentum = -.1f * s.awayCrowd,
                        card = (.2f + .35f * strictness).coerceAtMost(.6f),
                        text = when {
                            s.awayCrowd >= .5f -> "Cada demora enciende a la tribuna rival."
                            s.refStrict > 1.05f -> "El árbitro mira el reloj y se pone serio."
                            else -> "El partido se corta cada dos minutos."
                        },
                    )
                }
                "empate" -> when (index) {
                    0 -> Effect(
                        att = .08f + .08f * s.fresh + .04f * s.homeCrowd, def = -(.15f + (if (contra) .05f else 0f) + (if (s.gap < -6f) .03f else 0f)), mins = 60,
                        momentum = .1f * s.homeCrowd,
                        text = if (s.fresh < .45f) "Lo buscan con lo que les queda." else "Todos arriba hasta el final.",
                    )
                    1 -> Effect(att = -.2f, def = .08f + .06f * s.bond, mins = 60, text = "Se cierran atrás: el punto se cuida.")
                    else -> if (s.momentum > .3f) Effect(att = .03f, mins = 15, text = "Vienen bien: no hace falta tocar nada.") else Effect()
                }
                "capitan" -> when (index) {
                    0 -> Effect(def = .02f, mins = 10, text = "Se calma y el equipo también.")
                    else -> Effect(
                        momentum = .08f + .08f * s.homeCrowd, card = (.25f + .4f * strictness).coerceAtMost(.7f),
                        text = if (s.homeCrowd >= .5f) "La tribuna lo banca y el árbitro duda." else "Sigue protestando.",
                    )
                }
                "crack" -> when (index) {
                    // La marca rinde si el que marca está a la altura: con un equipo más flojo, el 10 se escapa igual.
                    0 -> {
                        val fit = ((s.gap + 10f) / 20f).coerceIn(0f, 1f)
                        Effect(
                            att = -.05f, def = .03f + .07f * fit, mins = 80,
                            text = if (fit >= .5f) "El 10 rival desaparece del partido." else "Lo siguen a todos lados, pero se les escapa igual.",
                        )
                    }
                    1 -> if (s.bond >= .6f) Effect(def = .02f, mins = 30, text = "La línea se cierra bien y lo controla.") else Effect()
                    else -> Effect(
                        oppSlow = .2f, oppSlowMins = 20, card = (.3f + .35f * strictness).coerceAtMost(.7f),
                        text = "Primera pelota que toca, lo bajan. Ya sabe que está en un partido.",
                    )
                }
                else -> Effect()
            }
        }

        /** La charla del entretiempo: el efecto para el segundo tiempo y lo que se ve en el vestuario. [roll] es el dado (0..1). */
        fun talkOf(kind: TalkKind, s: Situation, roll: Float): Pair<Effect, String> = when (kind) {
            TalkKind.CALMA -> {
                val rest = (4f + (if (s.heavy) 2f else 0f)) * s.psych
                val e = Effect(energy = rest, def = if (s.diff > 0) .03f else 0f, att = 0f)
                e to when {
                    s.diff > 0 -> "Bajaste el ritmo del vestuario: a cuidar la ventaja con la cabeza fría y las piernas un poco más frescas."
                    s.diff < 0 && s.momentum < 0f -> "Cortaste la mala racha: salen tranquilos y con algo más de aire."
                    else -> "Bajaste el ritmo del vestuario. Salen con las piernas un poco más frescas."
                }
            }
            TalkKind.MOTIVAR -> {
                // Rinde más con un grupo que está bien y con la cancha llena; con el ánimo por el piso, las palabras rebotan.
                var k = (.6f + .4f * (s.mood + 1f) / 2f + .2f * s.homeCrowd) * s.psych
                if (s.morale < 35f) k *= .5f
                val e = Effect(att = .05f * k, def = .03f * k, momentum = .05f * s.homeCrowd)
                e to when {
                    s.morale < 35f -> "Hablaste, pero el ánimo está por el piso: las palabras rebotan."
                    s.diff <= -2 -> "Lindo discurso, pero el marcador pesa."
                    s.homeCrowd >= .6f -> "Palabras justas, y se escucha a la gente desde el vestuario. Salen con ganas."
                    else -> "Palabras justas. Salen con ganas."
                }
            }
            TalkKind.SACUDIR -> {
                val backfire = (if (s.morale < 45f) .4f else .1f) + (if (s.cohesion < 40f) .15f else 0f)
                when {
                    s.diff > 0 -> Effect(att = -.03f, def = -.02f) to "Nadie entendió el enojo: iban ganando. Salen confundidos."
                    roll < backfire -> Effect(att = -.05f, def = -.03f, momentum = -.05f) to "Gritaste. El vestuario se cerró: salen con la cabeza gacha."
                    s.diff < 0 -> {
                        val k = (if (s.diff <= -2) 1.2f else 1f) * s.psych
                        Effect(att = .10f * k, def = .05f * k, momentum = .08f) to "Un grito a tiempo. Salen a comerse la cancha."
                    }
                    else -> Effect(att = .08f * s.psych, def = .04f * s.psych) to "Los sacudiste. Salen enchufados."
                }
            }
        }

        /** Energía que pierde por minuto un jugador de campo: la presión alta y la mentalidad ofensiva gastan más. */
        fun drainPerMinute(t: Tactics): Float = .5f * t.pressing.fatigue * (if (t.mentality == Mentality.OFENSIVA) 1.1f else 1f)

        /** Probabilidad de ganar (solo para mostrar en la previa). */
        fun winChance(myQ: Float, oppQ: Float, home: Boolean): Float {
            val gap = myQ - oppQ + if (home) 2.5f else -1f
            return 1f / (1f + exp(-gap / 6f)) * .74f
        }
    }
}
