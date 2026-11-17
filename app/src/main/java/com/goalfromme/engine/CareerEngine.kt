package com.goalfromme.engine

import com.goalfromme.ai.AiDirector
import com.goalfromme.ai.MatchArc
import com.goalfromme.ai.MatchScript
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.Contract
import com.goalfromme.model.CupRun
import com.goalfromme.model.Loan
import com.goalfromme.model.PlayStyle
import com.goalfromme.model.DiaryEntry
import com.goalfromme.model.DiaryKind
import com.goalfromme.model.Fixture
import com.goalfromme.model.League
import com.goalfromme.model.PendingEvent
import com.goalfromme.model.RETIREMENT_AGE
import com.goalfromme.model.ROUNDS_PER_SEASON
import com.goalfromme.model.RivalNote
import com.goalfromme.model.SEASON_DAYS
import com.goalfromme.model.START_AGE_DAYS
import com.goalfromme.model.SeasonStats
import com.goalfromme.model.TIER_NAMES
import com.goalfromme.model.TableRow
import com.goalfromme.model.Trait
import com.goalfromme.model.TransferOffer
import com.goalfromme.model.overall
import com.goalfromme.world.RealWorld
import kotlin.math.exp
import kotlin.random.Random

data class DayReport(
    val career: Career,
    val gains: Map<Attr, Float>,
    val note: String,
    /** El premio sorpresa del día, si cayó uno (ver [Bonus]). */
    val drop: BonusDrop? = null,
)

object CareerEngine {
    /** Día de la temporada en que abre el mercado de invierno (justo después de la fecha 9). */
    const val MID_SEASON_DAY = 63

    internal fun dayRng(c: Career, salt: Long = 0L) = Random(c.seed xor (c.day.toLong() * 7919L) xor salt)

    internal fun Career.addDiary(title: String, text: String, kind: DiaryKind) =
        copy(diary = diary + DiaryEntry(day, title, text, kind))

    internal fun Career.milestone(key: String, title: String, text: String): Career =
        if (key in milestones) this else copy(milestones = milestones + key).addDiary(title, text, DiaryKind.HITO)

    fun todaysFixture(c: Career): Fixture? {
        c.cupToday?.let { run ->
            val opp = run.opps[run.stage]
            return if (run.homes[run.stage]) Fixture(c.clubId, opp) else Fixture(opp, c.clubId)
        }
        val round = c.matchRound ?: return null
        return c.league.rounds[round - 1].first { it.home == c.clubId || it.away == c.clubId }
    }

    fun canPlayToday(c: Career) = !c.player.isInjured && !c.suspended

    /** Habilidades que la estadística ya permite y todavía no se registraron en la historia. */
    fun newSkills(c: Career): List<com.goalfromme.model.Skill> =
        com.goalfromme.model.Skills.unlocked(c.player).filter { "skill_${it.name}" !in c.milestones }

    fun registerSkills(c0: Career): Career {
        var c = c0
        for (sk in newSkills(c0)) {
            c = c.milestone("skill_${sk.name}", "Nueva habilidad: ${sk.label}", "${sk.attr.label} ${sk.need}: ${sk.blurb}")
        }
        return c
    }


    fun scriptToday(c: Career): MatchScript {
        val cup = c.cupToday
        if (cup != null) {
            val base = AiDirector.scriptMatch(c, 100 + c.cups.indexOf(cup) * 10 + cup.stage, todaysFixture(c)!!)
            return base.copy(
                cup = cup.id,
                competition = "${cup.name} · ${cup.stageName}",
                arc = MatchArc.ORDINARY,
                objectiveRating = null,
                headline = "${cup.name}: ${cup.stageName}",
                subtitle = if (cup.stage == cup.weeks.lastIndex) "Una final se juega una sola vez." else "Se gana o se vuelve a casa.",
            )
        }
        val round = c.matchRound ?: error("Hoy no hay partido")
        return AiDirector.scriptMatch(c, round, todaysFixture(c)!!)
    }

    // ------------------------------------------------------------ un día normal

    fun doActivity(c: Career, activity: Activity, intensity: Intensity, grade: Grade? = null): DayReport {
        val rng = dayRng(c, activity.ordinal.toLong())
        val same = c.weekFocus[activity.name] ?: 0
        val out = Progression.train(c.player, activity, intensity, same, c.club.tier, rng, grade, Shop.trainMult(c))
        var next = c.copy(
            player = out.player,
            weekFocus = if (activity == Activity.REST) c.weekFocus else c.weekFocus + (activity.name to same + 1),
        )
        // Quien entrena fuerte se hace notar, de a poquito.
        if (activity != Activity.REST && intensity != Intensity.SUAVE) {
            next = next.copy(trust = (next.trust + .05f).coerceAtMost(100f))
        }
        next = if (activity == Activity.REST) Metrics.bump(next, Metrics.RESTS) else {
            var t = Metrics.bump(next, Metrics.TRAININGS)
            if (grade == Grade.A || grade == Grade.B) t = Metrics.bump(t, Metrics.TRAIN_AB)
            if (grade == Grade.A) t = Metrics.bump(t, Metrics.TRAIN_A)
            t
        }
        // Entrenar de verdad (con el minijuego) a veces deja un premio sorpresa.
        val drop = if (activity != Activity.REST && grade != null) Bonus.training(c) else null
        if (drop != null) next = next.copy(money = next.money + drop.amount)
        if (out.injuryDays > 0) {
            next = next.addDiary("Lesión en la práctica", "Una mala pisada: ${out.injuryDays} días afuera.", DiaryKind.LESION)
        }
        return DayReport(advanceDay(next), out.gains, out.note, drop)
    }

    /** Un día de recuperación obligatoria cuando estás lesionado. */
    fun recoverDay(c: Career): DayReport {
        val p = c.player
        val next = c.copy(
            player = p.copy(
                form = (p.form - .7f).coerceAtLeast(10f),
                energy = (p.energy + 10f).coerceAtMost(100f),
            ),
        )
        return DayReport(advanceDay(next), emptyMap(), "Kinesiología y hielo. Un día menos.")
    }

    private fun advanceDay(c0: Career): Career {
        var c = c0
        var p = Progression.dailyAging(c.player)
        p = p.copy(
            // Una temporada equivale a un año de vida del jugador.
            ageDays = START_AGE_DAYS + ((c.day + 1) * 365L / SEASON_DAYS).toInt(),
            energy = (p.energy + Progression.OVERNIGHT_ENERGY + Shop.extraEnergy(c)).coerceAtMost(100f),
            injuryDays = (p.injuryDays - 1 - if (p.injuryDays > 0) Shop.extraHealing(c) else 0).coerceAtLeast(0),
        )
        p = Progression.grantTraitPoints(p)
        c = c.copy(player = p, day = c.day + 1)

        // Lunes: empieza otra semana de entrenamiento. El sueldo se cobra una vez por mes (12 veces por temporada).
        if (c.seasonDay % 7 == 0) c = c.copy(weekFocus = emptyMap())
        if (c.isPayday && !c.freeAgent) c = Personality.monthly(c.copy(money = c.money + c.contract.monthlyWage))

        // A mitad de temporada abre el mercado de invierno: rescisiones, cesiones y ofertas (y los demás clubes también se mueven).
        if (c.seasonDay == MID_SEASON_DAY && !c.retired) c = midSeasonMarket(SquadMarket.winter(c, dayRng(c, 811L), keep = c.clubId))

        // El diario: el resumen de los lunes y, algunos días, chismes y rumores.
        if (c.seasonDay % 7 == 0) c = WorldNews.weekly(c)
        c = WorldNews.daily(c)

        // Terminó la temporada: mercado y balance.
        if (c.seasonDay == ROUNDS_PER_SEASON * 7) c = SeasonReviews.draft(closeSeason(c))
        if (c.day % SEASON_DAYS == 0 && c.day > 0) c = SeasonReviews.complete(c, Captaincy.review(startNewSeason(c)))

        if (!c.retired && c.pendingEvent == null && !c.hasMatchToday && !c.player.isInjured) {
            val rng = dayRng(c, 77L)
            if (rng.nextFloat() < .07f) c = c.copy(pendingEvent = rollEvent(c, rng))
        }
        c = lifeDay(c)
        return c
    }

    // ------------------------------------------------------------ pequeñas historias del día a día

    private fun rollEvent(c: Career, r: Random): PendingEvent {
        val veteran = Roster.of(c.club).filter { it.line in 1..3 }.random(r).short
        val pool = listOf(
            PendingEvent("party", "Cumpleaños de $veteran", "Te invitan al cumpleaños. Hay que madrugar mañana.", "Voy un rato", "Mejor descanso"),
            PendingEvent("extra", "El preparador se queda", "El preparador físico se ofrece a darte un trabajo extra después de hora.", "Acepto", "Hoy no puedo"),
            PendingEvent("advice", "Consejo de $veteran", "$veteran te para en el vestuario: \"Pibe, te voy a decir algo que nadie me dijo a mí\".", "Lo escucho", "Sigo de largo"),
            PendingEvent("press", "Una radio local", "Una radio de ${c.club.city} quiere hablar contigo.", "Doy la nota", "Sin declaraciones"),
            PendingEvent("kids", "Los chicos del barrio", "Un grupo de chicos te pide que vayas a jugar con ellos el sábado.", "Voy encantado", "No me da el tiempo"),
            PendingEvent("video", "Videos del rival", "El ayudante del DT te deja un pendrive con jugadas del próximo rival.", "Los miro esta noche", "Los dejo para después"),
            PendingEvent("sponsor", "Una marca del barrio", "Una zapatería de ${c.club.city} te ofrece unos dólares por una foto.", "Saco la foto", "No me interesa"),
            PendingEvent("homesick", "Llamada de casa", "Tu familia te llama. Hace semanas que no los ves.", "Viajo a verlos", "Les digo que pronto"),
        )
        return pool[r.nextInt(pool.size)]
    }

    /**
     * Lo de la vida personal, común a las dos historias: llegan en silencio las consecuencias de decisiones viejas y, algunos
     * días tranquilos, aparece una decisión nueva (ver [LifeEvents]).
     */
    internal fun lifeDay(c0: Career): Career {
        var c = LifeEvents.tick(c0)
        if (!c.retired && c.pendingEvent == null && !c.hasMatchToday && c.pendingOffers.isEmpty()) {
            val rng = dayRng(c, 79L)
            if (rng.nextFloat() < LifeEvents.DAILY_CHANCE) LifeEvents.roll(c, rng)?.let { c = c.copy(pendingEvent = it) }
        }
        return c
    }

    fun resolveEvent(c: Career, optionA: Boolean): Pair<Career, String> {
        val e = c.pendingEvent ?: return c to ""
        if (LifeEvents.owns(e.id)) return LifeEvents.resolve(c, optionA)
        var p = c.player
        var next = c
        fun bump(a: Attr, d: Float) { p = p.copy(attrs = p.attrs + (a to (p.attr(a) + d).coerceAtMost(99f))) }
        val msg: String
        when (e.id) {
            "party" -> if (optionA) {
                p = p.copy(morale = (p.morale + 8f).coerceAtMost(100f), energy = (p.energy - 12f).coerceAtLeast(0f))
                msg = "Te reíste como hacía tiempo. Mañana lo vas a sentir."
            } else {
                next = next.copy(trust = (next.trust + .6f).coerceAtMost(100f))
                msg = "Te acuestas temprano. Alguien lo nota."
            }
            "extra" -> if (optionA) {
                bump(Attr.PHYSICAL, .1f)
                p = p.copy(energy = (p.energy - 10f).coerceAtLeast(0f))
                msg = "Terminas destruido, pero terminas."
            } else msg = "Otra vez será."
            "advice" -> if (optionA) {
                bump(Attr.COMPOSURE, .15f)
                msg = "Te lo guardas. Tenía razón en todo."
            } else {
                p = p.copy(morale = (p.morale - 2f).coerceAtLeast(0f))
                msg = "Sigues de largo. Te mira raro al pasar."
            }
            "press" -> if (optionA) {
                next = next.copy(reputation = (next.reputation + .8f).coerceAtMost(100f))
                msg = "Saliste tranquilo al aire. Tu vieja lo grabó."
            } else msg = "Mejor callado por ahora."
            "kids" -> if (optionA) {
                p = p.copy(morale = (p.morale + 6f).coerceAtMost(100f))
                msg = "Te gambetearon todos. Te hacía falta."
            } else msg = "Quedará para otro sábado."
            "video" -> if (optionA) {
                bump(Attr.COMPOSURE, .08f)
                bump(Attr.PASSING, .05f)
                msg = "Vas a saber algo que el resto no."
            } else msg = "El pendrive se queda en la mochila."
            "sponsor" -> if (optionA) {
                next = next.copy(money = next.money + (c.contract.monthlyWage * .2).toLong().coerceAtLeast(30L))
                msg = "Un poco de plata de más nunca viene mal."
            } else msg = "Te quedas con la tuya."
            "homesick" -> if (optionA) {
                p = p.copy(morale = (p.morale + 10f).coerceAtMost(100f), form = (p.form - 3f).coerceAtLeast(10f))
                msg = "Volviste con la cabeza limpia."
            } else {
                p = p.copy(morale = (p.morale - 3f).coerceAtLeast(0f))
                msg = "Prometiste ir pronto. Ya veremos."
            }
            else -> msg = ""
        }
        return next.copy(player = p, pendingEvent = null) to msg
    }

    // ------------------------------------------------------------ después del partido

    fun applyMatch(c0: Career, rep: MatchReport): Career {
        var c = c0
        val script = rep.script
        val round = script.round
        val rng = dayRng(c, 13L)

        val cup = script.cup?.let { id -> c.cups.firstOrNull { it.id == id && !it.finished } }
        c = if (cup != null) resolveCup(c, cup, rep.myGoals, rep.oppGoals, rng)
        else torneoCheck(recordRound(c, round, rep.myGoals, rep.oppGoals, script.meIsHome, rng), round)

        // Jugador.
        var p = c.player
        val played = rep.minutes > 0
        val pulmon = if (Trait.PULMON in p.traits) .8f else 1f
        val moraleDelta = when {
            !played -> -1.5f
            rep.rating >= 7.5f -> 6f
            rep.rating >= 6.5f -> 2f
            rep.rating >= 5.5f -> -1.5f
            else -> -5f
        } + when {
            rep.myGoals > rep.oppGoals -> 2.5f
            rep.myGoals < rep.oppGoals -> -2f
            else -> 0f
        }
        p = p.copy(
            energy = (p.energy - rep.minutes * .38f * pulmon).coerceAtLeast(5f),
            form = (p.form + if (played) (rep.rating - 6f) * 4f + rep.minutes * .02f else -2f).coerceIn(10f, 100f),
            morale = (p.morale + moraleDelta).coerceIn(0f, 100f),
            injuryDays = rep.injuryDays,
        )
        p = Progression.matchExperience(p, rep.minutes, c.club.tier)

        // Confianza del DT y reputación se ganan muy de a poco.
        var trust = c.trust
        var rep2 = c.reputation
        if (played) {
            var dT = (rep.rating - 6.1f) * 3.2f * (rep.minutes / 90f).coerceAtLeast(.35f)
            if (Trait.LIDER in p.traits) dT *= 1.25f
            // Un club grande confía más despacio; un estilo que no encaja con el club también cuesta.
            if (dT > 0f) dT *= Prestige.of(c.club).trustMul * (1f + PlayStyle.of(p).fit(c.club.style) * .12f)
            trust += dT
            rep2 += ((rep.rating - 6f).coerceAtLeast(0f) * .35f + rep.line.goals * .28f + rep.line.assists * .16f) *
                (1f + c.club.tier * .25f) * Prestige.of(c.club).fameMul * Shop.fameMul(c)
        }
        // Ganarle a un club mucho más grande (por ejemplo, de otra liga en una copa) se nota en la fama.
        if (cup != null && played && rep.myGoals > rep.oppGoals && c.clubById(script.oppId).quality - c.club.quality >= 8f) rep2 += 1.5f
        var objectiveNote: String? = null
        if (rep.objectiveMet != null) {
            when (script.arc) {
                MatchArc.SCOUT -> if (rep.objectiveMet) { rep2 += 2.5f; objectiveNote = "El ojeador anotó tu nombre." } else objectiveNote = "El ojeador se fue antes del final."
                MatchArc.ULTIMATUM -> if (rep.objectiveMet) { trust += 6f; objectiveNote = "El DT te dio otra oportunidad." } else { trust -= 4f; objectiveNote = "El DT te mandó de vuelta al fondo." }
                MatchArc.FAMILY -> if (rep.objectiveMet) { p = p.copy(morale = (p.morale + 6f).coerceAtMost(100f)); objectiveNote = "Tu familia se fue feliz." }
                MatchArc.DERBY -> if (rep.objectiveMet) { rep2 += 1.5f; trust += 2f; objectiveNote = "Ya te reconocen en la calle." }
                MatchArc.REVENGE -> if (rep.objectiveMet) { p = p.copy(morale = (p.morale + 4f).coerceAtMost(100f)); objectiveNote = "Cuenta saldada." }
                else -> if (rep.objectiveMet) trust += 1.5f
            }
        }
        val yellows = c.yellowAccum + if (rep.yellow) 1 else 0
        val suspended = rep.red || yellows >= 5

        val stats = c.stats.copy(
            apps = c.stats.apps + if (played) 1 else 0,
            starts = c.stats.starts + if (rep.started && played) 1 else 0,
            minutes = c.stats.minutes + rep.minutes,
            goals = c.stats.goals + rep.line.goals,
            assists = c.stats.assists + rep.line.assists,
            ratingSum = c.stats.ratingSum + if (played) rep.rating else 0f,
            motm = c.stats.motm + if (rep.motm) 1 else 0,
            yellows = c.stats.yellows + if (rep.yellow) 1 else 0,
            reds = c.stats.reds + if (rep.red) 1 else 0,
        )

        val prevNote = c.rivalNotes[script.oppId] ?: RivalNote()
        val note = prevNote.copy(
            goalsFor = rep.myGoals,
            goalsAgainst = rep.oppGoals,
            myGoals = rep.line.goals,
            rating = rep.rating,
            nemesis = rep.nemesis ?: prevNote.nemesis,
            nemesisSeason = if (rep.nemesis != null) c.season else prevNote.nemesisSeason,
        )

        c = c.copy(
            player = p,
            trust = trust.coerceIn(0f, 100f),
            reputation = rep2.coerceIn(0f, 100f),
            stats = stats,
            money = c.money + (if (played) matchBonus(c.contract, rep) else 0) + Bonus.total(Bonus.playerMatch(c0, rep)),
            habits = c.habits.copy(
                shotsLeft = c.habits.shotsLeft + rep.shotsLeft,
                shotsRight = c.habits.shotsRight + rep.shotsRight,
            ),
            rivalNotes = c.rivalNotes + (script.oppId to note),
            ledger = rep.seen.toList(),
            lastSceneType = rep.lastScene?.name ?: c.lastSceneType,
            recentRatings = if (played) (c.recentRatings + rep.rating).takeLast(5) else c.recentRatings,
            suspended = suspended,
            yellowAccum = if (yellows >= 5) 0 else yellows,
        )

        c = logMatchMilestones(c, rep, objectiveNote)
        c = WorldNews.playerMatch(c, c.clubById(script.oppId), rep.myGoals, rep.oppGoals, rep.line.goals, rep.line.assists, rep.rating, rep.minutes, rep.red)
        if (played) {
            if (rep.myGoals > rep.oppGoals) c = Metrics.bump(c, Metrics.WINS)
            if (rep.oppGoals == 0) c = Metrics.bump(c, Metrics.CLEAN_SHEETS)
            if (rep.line.goals >= 3) c = Metrics.bump(c, Metrics.HAT_TRICKS)
            if (rep.rating >= 8f) c = Metrics.bump(c, Metrics.BIG_RATINGS)
        }
        c = Captaincy.review(c)
        if (rep.injuryDays > 0) c = c.addDiary("Lesión", "Te lesionaste ante ${c.clubById(script.oppId).name}: ${rep.injuryDays} días afuera.", DiaryKind.LESION)
        if (suspended) c = c.addDiary("Suspendido", "Te pierdes el próximo partido por acumulación o expulsión.", DiaryKind.PARTIDO)
        return advanceDay(c)
    }

    /** Cuando no puedes jugar, el equipo juega igual y la vida sigue. */
    fun skipMatch(c0: Career): Pair<Career, String> {
        val cup = c0.cupToday
        val round = c0.matchRound
        if (cup == null && round == null) return c0 to ""
        val rng = dayRng(c0, 19L)
        val fx = todaysFixture(c0)!!
        val meIsHome = fx.home == c0.clubId
        val opp = c0.clubById(if (meIsHome) fx.away else fx.home)
        val (a, b) = simScore(if (meIsHome) c0.club else opp, if (meIsHome) opp else c0.club, rng)
        val my = if (meIsHome) a else b
        val their = if (meIsHome) b else a
        var c = if (cup != null) resolveCup(c0, cup, my, their, rng) else torneoCheck(recordRound(c0, round!!, my, their, meIsHome, rng), round)
        val reason = if (c0.player.isInjured) "lesionado" else "suspendido"
        c = c.copy(
            suspended = false,
            player = c.player.copy(
                injuryDays = c.player.injuryDays,
                form = (c.player.form - 2f).coerceAtLeast(10f),
                energy = (c.player.energy + 15f).coerceAtMost(100f),
            ),
        )
        c = advanceDay(c)
        val extra = if (cup != null) " ${c.cupNote.orEmpty()}" else ""
        return c to "Viste desde afuera, $reason: ${c0.club.name} $my - $their ${opp.name}.$extra"
    }

    // ------------------------------------------------------------ copas

    /** Cierra una fase de copa: pasa de ronda, queda eliminado (empate = penales) o sale campeón. */
    internal fun resolveCup(c0: Career, run: CupRun, my: Int, their: Int, rng: Random): Career {
        var c = c0
        val opp = c.clubById(run.opps[run.stage])
        if (run.inGroup) return resolveGroup(c, run, opp, my, their, rng)
        val note: String
        val win: Boolean
        if (my == their) {
            val p = (.5f + (c.club.quality - opp.quality) * .008f + (c.player.attr(Attr.COMPOSURE) - 50f) * .001f).coerceIn(.3f, .7f)
            win = rng.nextFloat() < p
            note = "Empate $my-$their: ${if (win) "ganas" else "pierdes"} por penales."
        } else {
            win = my > their
            note = if (win) "Pasas de ronda." else "Quedas eliminado."
        }
        val last = run.stage == run.weeks.lastIndex
        val updated = when {
            win && last -> run.copy(stage = run.stage + 1, champion = true, note = "Campeón")
            win -> run.copy(stage = run.stage + 1, note = "Pasó ${run.stageName.lowercase()}")
            else -> run.copy(alive = false, note = "Eliminado en ${run.stageName.lowercase()}")
        }
        c = c.copy(cups = c.cups.map { if (it.id == run.id) updated else it }, cupNote = "${run.name}: $note")
        c = when {
            win && last -> {
                val boost = if (run.continental) 10f else 6f
                Metrics.bump(c.copy(reputation = (c.reputation + boost).coerceAtMost(100f), money = c.money + c.contract.monthlyWage), Metrics.CUP_TITLES)
                    .addDiary("¡Campeón de ${run.name}!", "${c.club.name} gana la ${run.name} ante ${opp.name}. Una noche para guardar toda la vida.", DiaryKind.HITO)
            }
            win -> c.addDiary("${run.name}: ${run.stageName}", "${c.club.name} deja atrás a ${opp.name} ($my-$their). $note", DiaryKind.PARTIDO)
            else -> c.addDiary("Eliminados de ${run.name}", "${opp.name} te saca en ${run.stageName.lowercase()} ($my-$their). $note", DiaryKind.PARTIDO)
        }
        return c
    }

    /** Ligas con dos torneos cortos por temporada (Apertura y Clausura). */
    val TORNEO_LEAGUES = setOf("AR", "MX", "CO", "PY", "PE")

    /** Un partido de fase de grupos: se actualiza la tabla del grupo (con el otro partido simulado) y se ve si clasificas. */
    private fun resolveGroup(c: Career, run: CupRun, opp: Club, my: Int, their: Int, rng: Random): Career {
        val md = run.stage
        val meHome = run.homes[md]
        val mine = if (meHome) Fixture(c.clubId, opp.id, my, their) else Fixture(opp.id, c.clubId, their, my)
        val others = run.group.filter { it != c.clubId && it != opp.id }
        val (h, a) = if (md % 2 == 0) others[0] to others[1] else others[1] to others[0]
        val (hg, ag) = simScore(c.clubById(h), c.clubById(a), rng)
        val rows = updateTable(run.table, listOf(mine, Fixture(h, a, hg, ag)))
        val last = md == run.groupMatches - 1
        val result = when { my > their -> "Ganaste"; my < their -> "Perdiste"; else -> "Empataste" }
        if (!last) {
            val next = run.copy(table = rows, stage = md + 1, note = "Fecha ${md + 1}: $result $my-$their")
            return c.copy(cups = c.cups.map { if (it.id == run.id) next else it }, cupNote = "${run.name}: $result $my-$their (${md + 1}/${run.groupMatches}).")
        }
        val pos = sortedRows(rows).indexOfFirst { it.clubId == c.clubId } + 1
        return if (pos <= 2) {
            val ko = Competitions.drawKnockout(c, run.copy(table = rows), rng)
            val next = run.copy(table = rows, stage = md + 1, opps = run.opps.take(run.groupMatches) + ko, note = "Clasificado ${pos}º del grupo")
            c.copy(cups = c.cups.map { if (it.id == run.id) next else it }, cupNote = "${run.name}: ¡terminas ${pos}º y pasas a octavos!")
                .addDiary("${run.name}: pasas de grupo", "${c.club.name} termina ${pos}º en su grupo y avanza a octavos de final.", DiaryKind.PARTIDO)
        } else {
            val next = run.copy(table = rows, alive = false, note = "Eliminado en la fase de grupos (${pos}º)")
            c.copy(cups = c.cups.map { if (it.id == run.id) next else it }, cupNote = "${run.name}: terminas ${pos}º y quedas afuera.")
                .addDiary("${run.name}: eliminados", "${c.club.name} termina ${pos}º en el grupo y no pasa de fase.", DiaryKind.PARTIDO)
        }
    }

    /** Tabla de un torneo corto (Apertura o Clausura) a partir de las fechas jugadas en ese tramo. */
    fun torneoTable(lg: League, firstRound: Int, lastRound: Int): List<TableRow> {
        var rows = lg.clubIds.map { TableRow(it) }
        for (r in firstRound..lastRound) rows = updateTable(rows, lg.rounds[r - 1])
        return rows
    }

    /** En Argentina y México la temporada tiene dos torneos: Apertura (fechas 1–9) y Clausura (10–18). */
    internal fun torneoCheck(c: Career, round: Int): Career {
        if (c.realWorld !in TORNEO_LEAGUES || c.club.tier != 3) return c
        val (from, name) = when (round) { 9 -> 1 to "Apertura"; 18 -> 10 to "Clausura"; else -> return c }
        val pos = sortedRows(torneoTable(c.league, from, round)).indexOfFirst { it.clubId == c.clubId } + 1
        return if (pos == 1) {
            c.copy(reputation = (c.reputation + 4f).coerceAtMost(100f))
                .addDiary("¡Campeón del $name!", "${c.club.name} gana el torneo $name de la ${c.league.name}.", DiaryKind.HITO)
        } else {
            c.addDiary("Torneo $name", "${c.club.name} termina ${pos}º en el $name.", DiaryKind.PARTIDO)
        }
    }

    /** "Apertura" o "Clausura" si tu club acaba de ganar ese torneo corto en la fecha [round]; null si no. */
    internal fun torneoChampion(c: Career, round: Int): String? {
        if (c.realWorld !in TORNEO_LEAGUES || c.club.tier != 3) return null
        val (from, name) = when (round) { 9 -> 1 to "Apertura"; 18 -> 10 to "Clausura"; else -> return null }
        val pos = sortedRows(torneoTable(c.league, from, round)).indexOfFirst { it.clubId == c.clubId } + 1
        return if (pos == 1) name else null
    }

    private fun sortedRows(rows: List<TableRow>) = rows.sortedWith(
        compareByDescending<TableRow> { it.points }.thenByDescending { it.diff }.thenByDescending { it.gf },
    )

    /** Las primas del contrato: por partido jugado, por gol y por asistencia. */
    private fun matchBonus(k: Contract, r: MatchReport): Long =
        k.perAppearance + k.perGoal * r.line.goals + k.perAssist * r.line.assists

    internal fun recordRound(c0: Career, round: Int, myGoals: Int, oppGoals: Int, meIsHome: Boolean, rng: Random): Career {
        val clubs = c0.clubs.associateBy { it.id }
        val leagues = c0.leagues.map { lg ->
            val fixtures = lg.rounds[round - 1]
            val played = fixtures.map { fx ->
                if (fx.home == c0.clubId || fx.away == c0.clubId) {
                    fx.copy(
                        homeGoals = if (meIsHome) myGoals else oppGoals,
                        awayGoals = if (meIsHome) oppGoals else myGoals,
                    )
                } else {
                    val (h, a) = simScore(clubs.getValue(fx.home), clubs.getValue(fx.away), rng)
                    fx.copy(homeGoals = h, awayGoals = a)
                }
            }
            val rounds = lg.rounds.toMutableList().also { it[round - 1] = played }
            lg.copy(rounds = rounds, table = updateTable(lg.table, played))
        }
        return WorldNews.round(c0.copy(leagues = leagues), round)
    }

    private fun updateTable(table: List<TableRow>, fixtures: List<Fixture>): List<TableRow> {
        val rows = table.associateBy { it.clubId }.toMutableMap()
        for (f in fixtures) {
            val h = f.homeGoals ?: continue
            val a = f.awayGoals ?: continue
            rows[f.home] = rows.getValue(f.home).applyResult(h, a)
            rows[f.away] = rows.getValue(f.away).applyResult(a, h)
        }
        return rows.values.toList()
    }

    private fun TableRow.applyResult(gfNow: Int, gaNow: Int) = copy(
        played = played + 1,
        won = won + if (gfNow > gaNow) 1 else 0,
        drawn = drawn + if (gfNow == gaNow) 1 else 0,
        lost = lost + if (gfNow < gaNow) 1 else 0,
        gf = gf + gfNow,
        ga = ga + gaNow,
    )

    fun simScore(home: Club, away: Club, r: Random): Pair<Int, Int> {
        val h = (1.25f + (home.attack - away.defense) * .05f + .25f).coerceIn(.2f, 3.4f)
        val a = (1.25f + (away.attack - home.defense) * .05f).coerceIn(.2f, 3.4f)
        return poisson(h, r) to poisson(a, r)
    }

    private fun poisson(lambda: Float, r: Random): Int {
        val limit = exp(-lambda)
        var k = 0
        var p = 1f
        do {
            k++
            p *= r.nextFloat()
        } while (p > limit && k < 9)
        return k - 1
    }

    private fun logMatchMilestones(c0: Career, r: MatchReport, objective: String?): Career {
        var c = c0
        val p = c.player
        val opp = c.clubById(r.script.oppId)
        if (r.minutes > 0) {
            c = c.milestone("debut", "Debut", "Debutaste con ${c.club.name} ante ${opp.name}, con ${r.minutes} minutos en cancha.")
            if (r.started) c = c.milestone("start", "Primer partido de titular", "${p.callName} salió de arranque por primera vez, ante ${opp.name}.")
        }
        if (r.line.goals > 0) c = c.milestone("goal1", "Tu primer gol", "Lo gritaste con el alma ante ${opp.name}. Nunca te lo vas a olvidar.")
        if (r.line.assists > 0) c = c.milestone("assist1", "Primera asistencia", "Le diste un gol a un compañero ante ${opp.name}.")
        if (r.line.goals >= 3) c = c.milestone("hat", "Primer hat-trick", "Tres goles a ${opp.name}. Te llevas la pelota a casa.")
        if (r.motm) c = c.milestone("motm", "Figura del partido", "Por primera vez, el premio al mejor de la cancha es tuyo.")
        val line = buildString {
            append("${c.club.short} ${r.myGoals}-${r.oppGoals} ${opp.short} · nota ")
            append(if (r.minutes > 0) String.format(java.util.Locale("es"), "%.1f", r.rating) else "sin minutos")
            if (r.line.goals > 0) append(" · ${r.line.goals} gol${if (r.line.goals > 1) "es" else ""}")
            if (objective != null) append(" · $objective")
        }
        if (r.line.goals >= 2 || r.motm || objective != null) {
            c = c.addDiary(r.script.headline, line, DiaryKind.PARTIDO)
        }
        val total = c.history.sumOf { it.goals } + c.stats.goals
        listOf(10, 25, 50, 100, 150, 200, 300).forEach { n ->
            if (total >= n) c = c.milestone("goals$n", "$n goles en tu carrera", "Ya son $n. Y pensar que empezaste en el fondo del banco.")
        }
        return c
    }

    // ------------------------------------------------------------ cierre de temporada y mercado

    internal fun sortedTable(lg: League) = lg.table.sortedWith(
        compareByDescending<TableRow> { it.points }.thenByDescending { it.diff }.thenByDescending { it.gf },
    )

    private fun closeSeason(c0: Career): Career {
        var c = c0
        val rng = dayRng(c, 41L)
        val lg = c.league
        val pos = sortedTable(lg).indexOfFirst { it.clubId == c.clubId } + 1
        c = c.copy(stats = c.stats.copy(endOverall = c.player.overall, finalPosition = pos))
        if (pos == 1) c = Metrics.bump(c, Metrics.LEAGUE_TITLES).addDiary("¡Campeones!", "${c.club.name} gana la ${lg.name}. Lloraste en el vestuario.", DiaryKind.HITO)
        c = c.addDiary(
            "Fin de la temporada ${c.season}",
            "${c.club.name} terminó ${pos}º. Jugaste ${c.stats.apps} partidos, ${c.stats.goals} goles, ${c.stats.assists} asistencias.",
            DiaryKind.HITO,
        )
        if (c.player.age >= RETIREMENT_AGE) {
            return c.copy(retired = true).addDiary("Fin", "A los ${c.player.age} años, ${c.player.fullName} colgó los botines.", DiaryKind.HITO)
        }
        return c.copy(pendingOffers = generateOffers(c, rng, c.contract.endSeason <= c.season))
    }

    private fun generateOffers(c: Career, r: Random, expiring: Boolean): List<TransferOffer> {
        val out = mutableListOf<TransferOffer>()
        val ovr = c.player.overall
        val pull = ovr + c.reputation / 12f + LifeEvents.pull(c)
        val avg = c.stats.avgRating
        val agent = Shop.has(c, "agent")

        // 1. Tu club te propone renovar cuando vence el contrato.
        if (expiring && c.loan == null) {
            val met = Contracts.metRenewal(c)
            val role = when {
                !met -> "Empiezas de suplente"
                AiDirector.selectionScore(c) >= 1.5f -> "Titular"
                else -> "Pelearás el puesto"
            }
            var k = Contracts.build(c, c.club, role, r, renewalOf = c.contract)
            if (!met) k = k.copy(monthlyWage = c.contract.monthlyWage, endSeason = c.season + 1, signingBonus = 0)
            out += TransferOffer(
                c.club.id, k, role,
                if (met) "Cumpliste lo pactado: ${c.club.name} quiere que sigas." else "No llegaste a lo pactado: solo te ofrecen una prórroga corta, sin aumento.",
                renewal = true,
            )
        }

        // 2. Tu club te quiere ceder si es demasiado grande para ti y no juegas.
        val gapToClub = c.club.quality - ovr
        if (!expiring && c.loan == null && c.contract.loanClause && c.contract.endSeason > c.season + 1 &&
            gapToClub >= 10f && c.stats.minutes < 600 && r.nextFloat() < .85f
        ) {
            val pool = c.clubs.filter { it.id != c.clubId && it.tier in 0..3 && it.quality < c.club.quality - 6f }
            val fitting = pool.filter { it.quality <= ovr + 9f }.sortedByDescending { it.quality }.take(4)
            val chosen = (fitting.ifEmpty { pool.sortedBy { it.quality }.take(2) }).shuffled(r).take(2)
            for (club in chosen) {
                out += TransferOffer(
                    club.id, c.contract, "Titular a prueba",
                    "${c.club.name} no tiene lugar para ti y te cede un año a ${club.name} (${c.tierName(club.tier)}). Sigues cobrando tu sueldo y vuelves después.",
                    loan = true,
                )
            }
        }

        // 3. Otros clubes. Con la temporada floja no llama nadie.
        if (c.stats.apps < 5 || avg < 6.2f || c.loan != null) return out
        out += transferOffers(c, r, expiring, mid = false, limit = (if (avg >= 7f) 3 else 2) + if (agent) 1 else 0)
        return out
    }

    /** Ofertas de otros clubes. En invierno (`mid`) el contrato ya cuenta la temporada en curso y el cambio es inmediato. */
    private fun transferOffers(c: Career, r: Random, expiring: Boolean, mid: Boolean, limit: Int): List<TransferOffer> {
        val ovr = c.player.overall
        val pull = ovr + c.reputation / 12f + LifeEvents.pull(c)
        val candidates = c.clubs
            .filter { it.id != c.clubId && it.tier in 0..3 && it.quality > c.club.quality + .5f && it.quality <= pull + 4f && it.tier <= c.club.tier + 2 }
            // Con una liga real elegida, las ofertas llegan de clubes reales de esa liga.
            .filter { c.realWorld == null || it.country.isNotEmpty() }
            .sortedByDescending { it.quality }
            .take(6)
            .shuffled(r)
            .take(limit)
        return candidates.map { club ->
            val gap = pull - club.quality
            val role = when {
                gap > 4f -> "Titular desde el arranque"
                gap > 0f -> "Pelearás el puesto"
                else -> "Empiezas de suplente"
            }
            var k = Contracts.build(c, club, role, r, midSeason = mid)
            // Si tu contrato venció eres agente libre: el club ahorra el traspaso y paga más por firmar.
            if (expiring && !mid) k = k.copy(signingBonus = k.signingBonus * 2)
            val line = when {
                mid -> "Mercado de invierno: ${club.name} te quiere ya, para jugar lo que queda de la temporada."
                club.tier > c.club.tier -> "Te quieren en ${c.tierName(club.tier)}."
                else -> "Un club más grande en tu misma liga."
            }
            TransferOffer(club.id, k, role, line, midSeason = mid)
        }
    }

    // ------------------------------------------------------------ mercado de invierno

    /**
     * A mitad de temporada el club puede rescindirte el contrato (si rindes muy mal y no tienes la confianza del DT),
     * cederte a préstamo (si no juegas) o llegan ofertas por ti (si estás yendo muy bien).
     */
    private fun midSeasonMarket(c0: Career): Career {
        val c = c0
        if (c.pendingOffers.isNotEmpty() || c.freeAgent) return c
        val r = dayRng(c, 505L)
        val ovr = c.player.overall
        val pull = ovr + c.reputation / 12f + LifeEvents.pull(c)
        val big = Prestige.of(c.club) >= Prestige.GRANDE

        // 1. Rescisión.
        val flop = c.stats.apps >= 3 && c.stats.avgRating < 5.7f && c.trust < 15f
        val frozenOut = big && c.stats.minutes < 90 && c.trust < 12f && r.nextFloat() < .35f
        if (c.loan == null && (flop || frozenOut)) {
            val pay = c.contract.monthlyWage * 3
            val pool = c.clubs.filter { it.id != c.clubId && it.tier in 0..3 && (c.realWorld == null || it.country.isNotEmpty() || it.tier < 3) }
            val fits = pool.filter { it.quality <= ovr + 10f }.sortedByDescending { it.quality }.take(4).shuffled(r).take(3)
                .ifEmpty { pool.sortedBy { it.quality }.take(2) }
            val offers = fits.map { club ->
                val gap = pull - club.quality
                val role = if (gap > 4f) "Titular desde el arranque" else if (gap > 0f) "Pelearás el puesto" else "Empiezas de suplente"
                TransferOffer(
                    club.id, Contracts.build(c, club, role, r, midSeason = true), role,
                    "${club.name} te da una oportunidad para lo que queda de la temporada.", midSeason = true,
                )
            }
            return c.copy(pendingOffers = offers, freeAgent = true, money = c.money + pay)
                .addDiary("Te rescindieron el contrato", "${c.club.name} rescinde tu contrato a mitad de temporada y te paga ${Economy.fmt(pay)} de indemnización. Tienes que buscar club.", DiaryKind.MERCADO)
        }

        // 2. Cesión a mitad de temporada si no juegas.
        if (c.loan == null && c.contract.loanClause && c.contract.endSeason > c.season &&
            c.club.quality - ovr >= 10f && c.stats.minutes < 330 && r.nextFloat() < .7f
        ) {
            val pool = c.clubs.filter { it.id != c.clubId && it.tier in 0..3 && it.quality < c.club.quality - 6f }
            val fitting = pool.filter { it.quality <= ovr + 9f }.sortedByDescending { it.quality }.take(4)
            val chosen = fitting.ifEmpty { pool.sortedBy { it.quality }.take(2) }.shuffled(r).take(2)
            if (chosen.isNotEmpty()) {
                return c.copy(
                    pendingOffers = chosen.map { club ->
                        TransferOffer(
                            club.id, c.contract, "Titular a prueba",
                            "${c.club.name} no te da minutos y te cede lo que queda de la temporada a ${club.name} (${c.tierName(club.tier)}). Sigues cobrando tu sueldo y vuelves en la próxima.",
                            loan = true, midSeason = true,
                        )
                    },
                )
            }
        }

        // 3. Ofertas por buen rendimiento.
        if (c.loan == null && c.stats.apps >= 5 && c.stats.avgRating >= 7.2f && r.nextFloat() < .3f) {
            val offers = transferOffers(c, r, expiring = false, mid = true, limit = 2)
            if (offers.isNotEmpty()) return c.copy(pendingOffers = offers)
        }
        return c
    }

    /** Cómo está un club hoy: su puesto en su liga y sus copas (para decidir una oferta de invierno). */
    data class ClubSnapshot(val position: Int, val clubs: Int, val points: Int, val leagueName: String, val cups: List<CupRun>)

    fun snapshot(c: Career, clubId: Int): ClubSnapshot {
        val club = c.clubById(clubId)
        val lg = c.leagues.firstOrNull { clubId in it.clubIds }
        val sorted = lg?.let { sortedTable(it) }.orEmpty()
        val i = sorted.indexOfFirst { it.clubId == clubId }
        val cups = cupsAfterMove(c.copy(clubId = clubId, loan = null), club)
        return ClubSnapshot(i + 1, sorted.size, sorted.getOrNull(i)?.points ?: 0, lg?.name ?: "", cups)
    }

    /** Las copas que juega un club a esta altura de la temporada: se simulan las fases que ya pasaron. */
    internal fun cupsAfterMove(c: Career, club: Club): List<CupRun> {
        if (c.realWorld == null) return emptyList()
        val rng = Random(c.seed xor (c.day.toLong() * 131L) xor club.id.toLong())
        var cur = c.copy(cups = Competitions.setup(c, Competitions.rankByQuality(c), rng), cupNote = null)
        for (run in cur.cups) {
            var r = run
            var guard = 0
            while (!r.finished && r.matchDay < cur.seasonDay && guard++ < 20) {
                val opp = cur.clubById(r.opps[r.stage])
                val home = if (r.homes[r.stage]) cur.club else opp
                val away = if (r.homes[r.stage]) opp else cur.club
                val (h, a) = simScore(home, away, rng)
                val (my, their) = if (r.homes[r.stage]) h to a else a to h
                // Se resuelve igual que un partido de verdad, pero nos quedamos solo con el estado de la copa.
                cur = cur.copy(cups = resolveCup(cur, r, my, their, rng).cups)
                r = cur.cups.first { it.id == run.id }
            }
        }
        return cur.cups
    }

    /** Cambio de club en pleno torneo: se cierra la fila de estadísticas del anterior y se empieza otra con el nuevo. */
    private fun moveMidSeason(c: Career, offer: TransferOffer): Career {
        val club = c.clubById(offer.clubId)
        val ovr = c.player.overall
        val oldPos = sortedTable(c.league).indexOfFirst { it.clubId == c.clubId } + 1
        val closed = c.stats.copy(endOverall = ovr, finalPosition = oldPos)
        val loan = if (offer.loan) Loan(parentId = c.contract.clubId, untilSeason = c.season) else null
        var next = c.copy(
            clubId = club.id,
            history = c.history + closed,
            stats = SeasonStats(season = c.season, clubName = club.name, tier = club.tier, startOverall = ovr),
            contract = if (offer.loan) c.contract else offer.contract,
            money = c.money + if (offer.loan) 0L else offer.contract.signingBonus,
            loan = loan,
            freeAgent = false,
            trust = if (offer.loan) 45f else (c.trust * .35f).coerceAtMost(25f),
            pendingOffers = emptyList(),
            recentRatings = emptyList(),
            suspended = false,
            yellowAccum = 0,
        )
        next = next.copy(cups = cupsAfterMove(next, club), cupNote = null)
        val pos = sortedTable(next.league).indexOfFirst { it.clubId == club.id } + 1
        val alive = next.cups.filter { !it.finished }.joinToString { "${it.name} (${it.stageName.lowercase()})" }
        val where = "${club.name} es ${pos}º en la ${next.league.name}" + if (alive.isNotEmpty()) " y sigue en: $alive." else "."
        return if (offer.loan) {
            next.addDiary("Cedido a préstamo", "${c.clubById(c.contract.clubId).name} te cede a ${club.name} hasta el final de la temporada. $where", DiaryKind.MERCADO)
        } else {
            next.addDiary("Fichaje de invierno", "Firmas con ${club.name} a mitad de temporada. $where", DiaryKind.MERCADO)
        }
    }

    /** Firmas una oferta (pase, cesión o renovación). El diario lo cuenta. */
    fun acceptOffer(c: Career, offer: TransferOffer): Career =
        WorldNews.playerMove(signOffer(c, offer), c.clubById(offer.clubId), loan = offer.loan, renewal = offer.renewal)

    private fun signOffer(c: Career, offer: TransferOffer): Career {
        if (offer.midSeason) return moveMidSeason(c, offer).let { if (offer.loan) it else Metrics.bump(it, Metrics.TRANSFERS) }
        val club = c.clubById(offer.clubId)
        if (offer.renewal) {
            return c.copy(
                contract = offer.contract,
                money = c.money + offer.contract.signingBonus,
                trust = (c.trust + 4f).coerceAtMost(100f),
                pendingOffers = emptyList(),
            ).addDiary("Renovaste", "Firmas con ${club.name} hasta la temporada ${offer.contract.endSeason}.", DiaryKind.MERCADO)
        }
        if (offer.loan) {
            return c.copy(
                clubId = club.id,
                loan = Loan(parentId = c.contract.clubId, untilSeason = c.season + 1),
                trust = 45f,
                pendingOffers = emptyList(),
                recentRatings = emptyList(),
            ).addDiary(
                "Cedido a préstamo",
                "${c.clubById(c.contract.clubId).name} te cede por una temporada a ${club.name}. Allá vas a jugar; después, se verá.",
                DiaryKind.MERCADO,
            )
        }
        val raisedTier = club.tier > c.club.tier
        var next = Metrics.bump(c, Metrics.TRANSFERS).copy(
            clubId = club.id,
            contract = offer.contract,
            money = c.money + offer.contract.signingBonus,
            loan = null,
            freeAgent = false,
            // En un club nuevo se empieza de cero con el DT.
            trust = (c.trust * .35f).coerceAtMost(25f),
            pendingOffers = emptyList(),
            recentRatings = emptyList(),
            stats = c.stats,
        ).addDiary(
            "Fichaje",
            "Firmaste con ${club.name}. Nuevo vestuario, nueva ciudad: ${club.city}.",
            DiaryKind.MERCADO,
        )
        if (raisedTier && club.tier + 1 > next.chapter) {
            val chapter = club.tier + 1
            next = next.copy(chapter = chapter).addDiary(
                "Capítulo $chapter: ${next.tierName(club.tier)}",
                CHAPTER_LINES.getOrElse(club.tier) { "Otro nivel." },
                DiaryKind.HITO,
            )
        }
        return next
    }

    fun declineOffers(c: Career): Career {
        var next = c
        val loanOffer = c.pendingOffers.firstOrNull { it.loan }
        if (loanOffer != null) {
            next = next.copy(
                trust = (c.trust - 10f).coerceAtLeast(0f),
                player = c.player.copy(morale = (c.player.morale - 6f).coerceAtLeast(0f)),
            ).addDiary("Rechazaste la cesión", "${c.club.name} no estaba contento: querían que jugaras en otro lado.", DiaryKind.MERCADO)
        } else if (c.pendingOffers.isNotEmpty()) {
            next = next.addDiary("Te quedas", "Rechazaste las ofertas: te quedas en ${c.club.name}.", DiaryKind.MERCADO)
        }
        // Venció el contrato y no firmaste nada: queda una prórroga de una temporada con el mismo sueldo.
        if (c.contract.endSeason <= c.season && c.pendingOffers.none { it.midSeason }) {
            next = next.copy(contract = c.contract.copy(endSeason = c.season + 1, signingBonus = 0, role = "Prórroga"))
                .addDiary("Prórroga", "Sigues un año más en ${c.club.name} con el mismo sueldo.", DiaryKind.MERCADO)
        }
        return next.copy(pendingOffers = emptyList(), trust = (next.trust + if (loanOffer == null) 3f else 0f).coerceAtMost(100f))
    }

    /** Descensos de la primera de cada liga real que tiene su segunda división real (como en la vida real, simplificado). */
    private val TOP_FLIGHT_MOVES = mapOf("AR" to 2, "BR" to 4, "EN" to 3, "ES" to 3, "DE" to 2, "IT" to 3, "FR" to 2)

    /**
     * Cuántos clubes suben de la división [lowTier] a la de arriba (y cuántos bajan de esa a [lowTier]) al terminar la
     * temporada; 0 si entre esas dos no hay ascensos ni descensos. En el mundo inventado es uno solo. Con una liga
     * real, la primera solo tiene descensos si debajo está su segunda división real (no se sube un club inventado a la
     * Premier); entre dos divisiones reales de abajo (Argentina) son dos, y donde hay una inventada, uno.
     */
    fun promotionSlots(c: Career, lowTier: Int): Int {
        if (lowTier !in 0..2 || lowTier + 1 >= c.leagues.size) return 0
        val key = c.realWorld ?: return 1
        val real = RealWorld.LEAGUES.firstOrNull { it.key == key } ?: return 0
        val lowReal = real.division(lowTier) != null
        val n = when {
            lowTier == 2 -> if (lowReal) TOP_FLIGHT_MOVES[key] ?: 2 else 0
            lowReal && real.division(lowTier + 1) != null -> 2
            else -> 1
        }
        // Nunca más de un tercio de la división más chica: sigue habiendo una liga reconocible.
        val smallest = minOf(c.leagues[lowTier].clubIds.size, c.leagues[lowTier + 1].clubIds.size)
        return n.coerceAtMost(smallest / 3)
    }

    /**
     * Lo que le pasa al mundo entre temporadas, sea quien sea el protagonista (jugador o DT): ascensos y descensos, un
     * poco de cambio natural en el nivel de cada club y calendarios nuevos. Anota en el diario si tu club subió o bajó.
     */
    internal fun rolloverWorld(c0: Career, rng: Random): Career {
        val clubs = c0.clubs.toMutableList()
        val swaps = mutableListOf<Pair<Int, Int>>()
        for (tier in 0..2) {
            val n = promotionSlots(c0, tier)
            if (n == 0) continue
            swaps += sortedTable(c0.leagues[tier]).take(n).map { it.clubId to tier + 1 }
            swaps += sortedTable(c0.leagues[tier + 1]).takeLast(n).map { it.clubId to tier }
        }
        var c = c0
        for ((id, newTier) in swaps) {
            val i = clubs.indexOfFirst { it.id == id }
            val old = clubs[i]
            clubs[i] = old.copy(tier = newTier)
            if (id == c0.clubId) {
                c = if (newTier > old.tier) {
                    Metrics.bump(c, Metrics.PROMOTIONS).addDiary("¡Ascenso!", "${old.name} sube a ${c0.tierName(newTier)}.", DiaryKind.HITO)
                } else {
                    c.addDiary("Descenso", "${old.name} baja a ${c0.tierName(newTier)}. Duele.", DiaryKind.HITO)
                }
            }
        }
        val drifted = clubs.map { club ->
            val d = rng.nextFloat() * 3f - 1.5f
            club.copy(attack = club.attack + d + rng.nextFloat() - .5f, defense = club.defense + d + rng.nextFloat() - .5f)
        }
        val leagues = (0..3).map { tier ->
            WorldGen.makeLeague(tier, drifted.filter { it.tier == tier }.map { it.id }, rng, c0.leagues[tier].name)
        }
        return c.copy(clubs = drifted, leagues = leagues)
    }

    private fun startNewSeason(c0: Career): Career {
        val rng = dayRng(c0, 97L)
        var c = rolloverWorld(c0, rng)
        val drifted = c.clubs
        // Termina la cesión: vuelves a tu club con la confianza a medias.
        val back = c.loan?.takeIf { c0.season >= it.untilSeason }
        if (back != null) {
            c = c.copy(clubId = back.parentId, loan = null, trust = 30f)
                .addDiary("Vuelves de la cesión", "Terminó el préstamo: regresas a ${drifted.first { it.id == back.parentId }.name}.", DiaryKind.MERCADO)
        }
        val club = drifted.first { it.id == c.clubId }
        // Si el contrato venció sin firmar nada, queda una prórroga de un año.
        val contract = if (c.contract.endSeason < c.season + 1) {
            c.contract.copy(endSeason = c.season + 1, signingBonus = 0, role = "Prórroga")
        } else c.contract
        var next = c.copy(
            season = c.season + 1,
            contract = contract,
            history = c.history + c.stats,
            stats = SeasonStats(season = c.season + 1, clubName = club.name, tier = club.tier, startOverall = c.player.overall),
            player = c.player.copy(energy = 100f, form = 45f),
            weekFocus = emptyMap(),
            pendingOffers = emptyList(),
            yellowAccum = 0,
            suspended = false,
        )
        // Los demás planteles también se mueven: pases, cesiones, retiros y canteras.
        next = SquadMarket.offseason(next, Random(c0.seed xor (c0.season * 104729L)))
        if (club.tier + 1 > next.chapter) {
            val chapter = club.tier + 1
            next = next.copy(chapter = chapter).addDiary(
                "Capítulo $chapter: ${next.tierName(club.tier)}",
                CHAPTER_LINES.getOrElse(club.tier) { "Otro nivel." },
                DiaryKind.HITO,
            )
        }
        // Después de unas temporadas sin apodo propio, la gente te bautiza según cómo juegas.
        if (next.player.nickname.isBlank() && !next.player.nicknameAuto && next.season >= 4) {
            val nick = PlayStyle.of(next.player).nicknames.random(Random(next.seed xor next.season.toLong()))
            next = next.copy(player = next.player.copy(nickname = nick, nicknameAuto = true))
                .addDiary("Ya tienes apodo", "En la tribuna y en la radio ya no dicen ${next.player.lastName}: dicen \"$nick\".", DiaryKind.HITO)
        }
        // Copas de la temporada: las continentales según cómo terminó tu club la liga pasada.
        val rank = if (club.tier == 3 && next.realWorld != null) {
            val oldTable = sortedTable(c0.leagues[3]).indexOfFirst { it.clubId == club.id }
            if (oldTable >= 0) oldTable + 1 else Competitions.rankByQuality(next)
        } else 99
        return next.copy(cups = Competitions.setup(next, rank, rng), cupNote = null)
    }

    private val CHAPTER_LINES = listOf(
        "Canchas de tierra y vestuarios sin agua caliente. Acá empieza todo.",
        "Ya hay tribunas de verdad. Y cámaras, a veces.",
        "Esto ya es trabajo: viajes, concentraciones, gente que te para por la calle.",
        "Primera División. Hace unos años mirabas estos partidos por la tele.",
    )
}
