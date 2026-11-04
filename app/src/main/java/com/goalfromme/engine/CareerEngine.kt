package com.goalfromme.engine

import com.goalfromme.ai.AiDirector
import com.goalfromme.ai.MatchArc
import com.goalfromme.ai.MatchScript
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Club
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
import kotlin.math.exp
import kotlin.random.Random

data class DayReport(
    val career: Career,
    val gains: Map<Attr, Float>,
    val note: String,
)

object CareerEngine {
    private fun dayRng(c: Career, salt: Long = 0L) = Random(c.seed xor (c.day.toLong() * 7919L) xor salt)

    private fun Career.addDiary(title: String, text: String, kind: DiaryKind) =
        copy(diary = diary + DiaryEntry(day, title, text, kind))

    private fun Career.milestone(key: String, title: String, text: String): Career =
        if (key in milestones) this else copy(milestones = milestones + key).addDiary(title, text, DiaryKind.HITO)

    fun todaysFixture(c: Career): Fixture? {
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
        val round = c.matchRound ?: error("Hoy no hay partido")
        return AiDirector.scriptMatch(c, round, todaysFixture(c)!!)
    }

    // ------------------------------------------------------------ un día normal

    fun doActivity(c: Career, activity: Activity, intensity: Intensity, grade: Grade? = null): DayReport {
        val rng = dayRng(c, activity.ordinal.toLong())
        val same = c.weekFocus[activity.name] ?: 0
        val out = Progression.train(c.player, activity, intensity, same, c.club.tier, rng, grade)
        var next = c.copy(
            player = out.player,
            weekFocus = if (activity == Activity.REST) c.weekFocus else c.weekFocus + (activity.name to same + 1),
        )
        // Quien entrena fuerte se hace notar, de a poquito.
        if (activity != Activity.REST && intensity != Intensity.SUAVE) {
            next = next.copy(trust = (next.trust + .05f).coerceAtMost(100f))
        }
        if (out.injuryDays > 0) {
            next = next.addDiary("Lesión en la práctica", "Una mala pisada: ${out.injuryDays} días afuera.", DiaryKind.LESION)
        }
        return DayReport(advanceDay(next), out.gains, out.note)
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
            energy = (p.energy + Progression.OVERNIGHT_ENERGY).coerceAtMost(100f),
            injuryDays = (p.injuryDays - 1).coerceAtLeast(0),
        )
        p = Progression.grantTraitPoints(p)
        c = c.copy(player = p, day = c.day + 1)

        // Lunes: cobras y empieza otra semana de entrenamiento.
        if (c.seasonDay % 7 == 0) {
            c = c.copy(money = c.money + c.weeklyWage, weekFocus = emptyMap())
        }

        // Terminó la temporada: mercado y balance.
        if (c.seasonDay == ROUNDS_PER_SEASON * 7) c = closeSeason(c)
        if (c.day % SEASON_DAYS == 0 && c.day > 0) c = startNewSeason(c)

        if (!c.retired && c.pendingEvent == null && !c.isMatchDay && !c.player.isInjured) {
            val rng = dayRng(c, 77L)
            if (rng.nextFloat() < .07f) c = c.copy(pendingEvent = rollEvent(c, rng))
        }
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
            PendingEvent("sponsor", "Una marca del barrio", "Una zapatería de ${c.club.city} te ofrece unos pesos por una foto.", "Saco la foto", "No me interesa"),
            PendingEvent("homesick", "Llamada de casa", "Tu familia te llama. Hace semanas que no los ves.", "Viajo a verlos", "Les digo que pronto"),
        )
        return pool[r.nextInt(pool.size)]
    }

    fun resolveEvent(c: Career, optionA: Boolean): Pair<Career, String> {
        val e = c.pendingEvent ?: return c to ""
        var p = c.player
        var next = c
        fun bump(a: Attr, d: Float) { p = p.copy(attrs = p.attrs + (a to (p.attr(a) + d).coerceAtMost(99f))) }
        val msg: String
        when (e.id) {
            "party" -> if (optionA) {
                p = p.copy(morale = (p.morale + 8f).coerceAtMost(100f), energy = (p.energy - 12f).coerceAtLeast(0f))
                msg = "Te reíste como hacía tiempo. Mañana lo vas a sentir."
            } else {
                next = next.copy(trust = next.trust + .6f)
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
                next = next.copy(reputation = next.reputation + .8f)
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
                next = next.copy(money = next.money + 30 + 40L * c.club.tier * c.club.tier * 8)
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

        c = recordRound(c, round, rep.myGoals, rep.oppGoals, script.meIsHome, rng)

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
            trust += dT
            rep2 += ((rep.rating - 6f).coerceAtLeast(0f) * .35f + rep.line.goals * .28f + rep.line.assists * .16f) * (1f + c.club.tier * .25f)
        }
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
            money = c.money + if (played) matchBonus(c.club.tier, rep) else 0,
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
        if (rep.injuryDays > 0) c = c.addDiary("Lesión", "Te lesionaste ante ${c.clubById(script.oppId).name}: ${rep.injuryDays} días afuera.", DiaryKind.LESION)
        if (suspended) c = c.addDiary("Suspendido", "Te pierdes el próximo partido por acumulación o expulsión.", DiaryKind.PARTIDO)
        return advanceDay(c)
    }

    /** Cuando no puedes jugar, el equipo juega igual y la vida sigue. */
    fun skipMatch(c0: Career): Pair<Career, String> {
        val round = c0.matchRound ?: return c0 to ""
        val rng = dayRng(c0, 19L)
        val fx = todaysFixture(c0)!!
        val meIsHome = fx.home == c0.clubId
        val opp = c0.clubById(if (meIsHome) fx.away else fx.home)
        val (a, b) = simScore(if (meIsHome) c0.club else opp, if (meIsHome) opp else c0.club, rng)
        val my = if (meIsHome) a else b
        val their = if (meIsHome) b else a
        var c = recordRound(c0, round, my, their, meIsHome, rng)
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
        return c to "Viste desde afuera, $reason: ${c0.club.name} $my - $their ${opp.name}."
    }

    private fun matchBonus(tier: Int, r: MatchReport): Long {
        val base = when (tier) { 0 -> 10L; 1 -> 40L; 2 -> 200L; else -> 1200L }
        return base + base * r.line.goals * 2 + base * r.line.assists + if (r.myGoals > r.oppGoals) base else 0L
    }

    private fun recordRound(c0: Career, round: Int, myGoals: Int, oppGoals: Int, meIsHome: Boolean, rng: Random): Career {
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
        return c0.copy(leagues = leagues)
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
            if (r.started) c = c.milestone("start", "Primer partido de titular", "${p.lastName} salió de arranque por primera vez, ante ${opp.name}.")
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

    private fun sortedTable(lg: League) = lg.table.sortedWith(
        compareByDescending<TableRow> { it.points }.thenByDescending { it.diff }.thenByDescending { it.gf },
    )

    private fun closeSeason(c0: Career): Career {
        var c = c0
        val rng = dayRng(c, 41L)
        val lg = c.league
        val pos = sortedTable(lg).indexOfFirst { it.clubId == c.clubId } + 1
        c = c.copy(stats = c.stats.copy(endOverall = c.player.overall, finalPosition = pos))
        if (pos == 1) c = c.addDiary("¡Campeones!", "${c.club.name} gana la ${lg.name}. Lloraste en el vestuario.", DiaryKind.HITO)
        c = c.addDiary(
            "Fin de la temporada ${c.season}",
            "${c.club.name} terminó ${pos}º. Jugaste ${c.stats.apps} partidos, ${c.stats.goals} goles, ${c.stats.assists} asistencias.",
            DiaryKind.HITO,
        )
        if (c.player.age >= RETIREMENT_AGE) {
            return c.copy(retired = true).addDiary("Fin", "A los ${c.player.age} años, ${c.player.fullName} colgó los botines.", DiaryKind.HITO)
        }
        return c.copy(pendingOffers = generateOffers(c, rng))
    }

    fun wageFor(tier: Int, ovr: Int): Long = when (tier) {
        0 -> 30L + (ovr - 40).coerceAtLeast(0) * 3L
        1 -> 120L + (ovr - 45).coerceAtLeast(0) * 12L
        2 -> 700L + (ovr - 55).coerceAtLeast(0) * 70L
        else -> 4500L + (ovr - 65).coerceAtLeast(0) * 600L
    }

    private fun generateOffers(c: Career, r: Random): List<TransferOffer> {
        val ovr = c.player.overall
        val pull = ovr + c.reputation / 12f
        val avg = c.stats.avgRating
        if (c.stats.apps < 5 || avg < 6.2f) return emptyList()
        val candidates = c.clubs
            .filter { it.id != c.clubId && it.quality > c.club.quality + .5f && it.quality <= pull + 4f && it.tier <= c.club.tier + 2 }
            // Con una liga real elegida, las ofertas llegan de clubes reales de esa liga.
            .filter { c.realWorld == null || it.country.isNotEmpty() }
            .sortedByDescending { it.quality }
            .take(6)
            .shuffled(r)
            .take(if (avg >= 7f) 3 else 2)
        return candidates.map { club ->
            val gap = pull - club.quality
            val role = when {
                gap > 4f -> "Titular desde el arranque"
                gap > 0f -> "Pelearás el puesto"
                else -> "Empiezas de suplente"
            }
            val wage = wageFor(club.tier, ovr)
            val line = if (club.tier > c.club.tier) "Te quieren en ${c.tierName(club.tier)}." else "Un club más grande en tu misma liga."
            TransferOffer(club.id, wage, role, line)
        }
    }

    fun acceptOffer(c: Career, offer: TransferOffer): Career {
        val club = c.clubById(offer.clubId)
        val raisedTier = club.tier > c.club.tier
        var next = c.copy(
            clubId = club.id,
            weeklyWage = offer.weeklyWage,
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
        val note = if (c.pendingOffers.isNotEmpty()) c.addDiary("Te quedas", "Rechazaste las ofertas: te quedas en ${c.club.name}.", DiaryKind.MERCADO) else c
        return note.copy(
            pendingOffers = emptyList(),
            trust = (c.trust + 3f).coerceAtMost(100f),
            weeklyWage = maxOf(c.weeklyWage, wageFor(c.club.tier, c.player.overall)),
        )
    }

    private fun startNewSeason(c0: Career): Career {
        val rng = dayRng(c0, 97L)
        val clubs = c0.clubs.toMutableList()

        // Ascensos y descensos, y un poco de cambio natural en cada club.
        val swaps = mutableListOf<Pair<Int, Int>>()
        // Con una liga real elegida, la primera no cambia de clubes: nadie sube ni baja de ella.
        for (tier in 0..(if (c0.realWorld != null) 1 else 2)) {
            val low = c0.leagues[tier]
            val high = c0.leagues[tier + 1]
            swaps += sortedTable(low).first().clubId to tier + 1
            swaps += sortedTable(high).last().clubId to tier
        }
        var c = c0
        for ((id, newTier) in swaps) {
            val i = clubs.indexOfFirst { it.id == id }
            val old = clubs[i]
            clubs[i] = old.copy(tier = newTier)
            if (id == c0.clubId) {
                c = if (newTier > old.tier) {
                    c.addDiary("¡Ascenso!", "${old.name} sube a ${c0.tierName(newTier)}.", DiaryKind.HITO)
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
        val club = drifted.first { it.id == c.clubId }
        var next = c.copy(
            clubs = drifted,
            leagues = leagues,
            season = c.season + 1,
            weeklyWage = maxOf(c.weeklyWage, wageFor(club.tier, c.player.overall)),
            history = c.history + c.stats,
            stats = SeasonStats(season = c.season + 1, clubName = club.name, tier = club.tier, startOverall = c.player.overall),
            player = c.player.copy(energy = 100f, form = 45f),
            weekFocus = emptyMap(),
            pendingOffers = emptyList(),
            yellowAccum = 0,
            suspended = false,
        )
        if (club.tier + 1 > next.chapter) {
            val chapter = club.tier + 1
            next = next.copy(chapter = chapter).addDiary(
                "Capítulo $chapter: ${next.tierName(club.tier)}",
                CHAPTER_LINES.getOrElse(club.tier) { "Otro nivel." },
                DiaryKind.HITO,
            )
        }
        return next
    }

    private val CHAPTER_LINES = listOf(
        "Canchas de tierra y vestuarios sin agua caliente. Acá empieza todo.",
        "Ya hay tribunas de verdad. Y cámaras, a veces.",
        "Esto ya es trabajo: viajes, concentraciones, gente que te para por la calle.",
        "Primera División. Hace unos años mirabas estos partidos por la tele.",
    )
}
