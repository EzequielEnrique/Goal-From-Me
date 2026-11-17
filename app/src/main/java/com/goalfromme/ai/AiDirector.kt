package com.goalfromme.ai

import com.goalfromme.engine.Captaincy
import com.goalfromme.engine.NpcPlayer
import com.goalfromme.engine.Roster
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.ClubStyle
import com.goalfromme.model.Fixture
import com.goalfromme.model.PlayerState
import com.goalfromme.model.Position
import com.goalfromme.model.Trait
import com.goalfromme.model.overall
import com.goalfromme.scene.ActorSpec
import com.goalfromme.scene.PitchState
import com.goalfromme.scene.Role
import com.goalfromme.scene.SceneEnv
import com.goalfromme.scene.SceneSpec
import com.goalfromme.scene.SceneStats
import com.goalfromme.scene.SceneType
import com.goalfromme.scene.Side
import com.goalfromme.scene.TimeOfDay
import com.goalfromme.scene.Weather
import kotlin.math.abs
import kotlin.random.Random

/**
 * ¿Es un clásico? Entre clubes reales, solo si es un clásico de verdad (la tabla de [com.goalfromme.world.Derbies]):
 * Boca–River sí, Boca–Newell's no, y un club puede no tener ninguno. Entre clubes inventados (sin país), los de la
 * misma ciudad. Los invitados de copa nunca.
 */
fun isDerby(a: com.goalfromme.model.Club, b: com.goalfromme.model.Club): Boolean {
    if (a.id == b.id || a.tier == com.goalfromme.engine.Competitions.GUEST_TIER || b.tier == com.goalfromme.engine.Competitions.GUEST_TIER) return false
    if (a.country.isEmpty() && b.country.isEmpty()) return a.city.isNotEmpty() && a.city == b.city
    return a.country == b.country && com.goalfromme.world.Derbies.are(a.country, a.name, a.city, b.name, b.city)
}

enum class MatchArc {
    DEBUT, DERBY, SCOUT, REVENGE, RELEGATION, TITLE_RACE, ULTIMATUM, FAMILY, COMEBACK, ORDINARY
}

data class MatchScript(
    val seed: Long,
    val round: Int,
    val fixture: Fixture,
    val meIsHome: Boolean,
    val oppId: Int,
    val weather: Weather,
    val time: TimeOfDay,
    val pitch: PitchState,
    val crowd: Float,
    val referee: String,
    val refStrict: Float,
    val windX: Float,
    val arc: MatchArc,
    val headline: String,
    val subtitle: String,
    val objectiveRating: Float?,
    val role: String,
    val starts: Boolean,
    val enterMinute: Int?,
    val exitMinute: Int?,
    val occasions: List<Int>,
    val tempo: Float,
    val fingerprint: Long,
    /** Id de la copa si no es un partido de liga, y el rótulo a mostrar ("Copa Argentina · Cuartos de final"). */
    val cup: String? = null,
    val competition: String = "",
)

/** Lo que pasa en el partido cuando el director necesita armar una jugada. */
data class SceneContext(
    val career: Career,
    val script: MatchScript,
    val my: Club,
    val opp: Club,
    val minute: Int,
    val myGoals: Int,
    val oppGoals: Int,
    val minutesPlayed: Int,
    val usedTypes: List<SceneType>,
    val seen: MutableSet<Long>,
    val forced: SceneType?,
    val salt: Int,
)

/**
 * El director de IA. No improvisa con un modelo de lenguaje: razona con reglas y memoria, en el teléfono.
 * Mira el contexto (rival, marcador, minuto, clima, tu posición, tus estadísticas y lo que ya pasó)
 * para decidir qué ocurre, y lleva un registro de todo lo visto para no repetir nunca un escenario.
 */
object AiDirector {

    fun roleLabel(score: Float) = when {
        score >= 4f -> "Titular indiscutido"
        score >= 1.5f -> "Titular"
        score >= -1f -> "Rotación"
        else -> "Suplente"
    }

    fun selectionScore(c: Career): Float =
        (c.player.overall - c.club.quality) + c.trust / 12f + (c.player.form - 50f) / 25f -
            (if (c.player.age < 18) 1f else 0f) -
            // En un gigante hay una estrella en cada puesto: el lugar cuesta más.
            when (com.goalfromme.engine.Prestige.of(c.club)) {
                com.goalfromme.engine.Prestige.GIGANTE -> 1.5f
                com.goalfromme.engine.Prestige.GRANDE -> .7f
                else -> 0f
            }

    fun scriptMatch(c: Career, round: Int, fixture: Fixture): MatchScript {
        val seen = c.ledger.toSet()
        var attempt = 0
        while (true) {
            val s = attemptScript(c, round, fixture, attempt)
            if (s.fingerprint !in seen || attempt > 200) return s
            attempt++
        }
    }

    private fun attemptScript(c: Career, round: Int, fx: Fixture, attempt: Int): MatchScript {
        val seed = mix(c.seed, c.season.toLong(), round.toLong(), attempt.toLong())
        val r = Random(seed)
        val meIsHome = fx.home == c.clubId
        val oppId = if (meIsHome) fx.away else fx.home
        val opp = c.clubById(oppId)
        val home = c.clubById(fx.home)
        val tier = c.club.tier

        val weather = weighted(
            r,
            listOf(Weather.SOL to 34f, Weather.NUBLADO to 26f, Weather.LLUVIA to 16f, Weather.TORMENTA to 5f, Weather.VIENTO to 13f, Weather.NIEBLA to 6f),
        )
        val time = weighted(
            r,
            if (tier == 0) listOf(TimeOfDay.MEDIODIA to 40f, TimeOfDay.TARDE to 50f, TimeOfDay.ATARDECER to 10f)
            else listOf(TimeOfDay.MEDIODIA to 10f, TimeOfDay.TARDE to 30f, TimeOfDay.ATARDECER to 25f, TimeOfDay.NOCHE to 35f),
        )
        val pitch = when {
            weather == Weather.TORMENTA || (weather == Weather.LLUVIA && tier <= 1 && r.nextFloat() < .6f) -> PitchState.BARRO
            tier == 3 -> if (r.nextFloat() < .85f) PitchState.IMPECABLE else PitchState.GASTADO
            tier == 2 -> if (r.nextFloat() < .55f) PitchState.IMPECABLE else PitchState.GASTADO
            weather == Weather.SOL && r.nextFloat() < .35f -> PitchState.RESECO
            else -> PitchState.GASTADO
        }
        val windX = when (weather) {
            Weather.VIENTO -> (r.nextFloat() * 2f - 1f) * 6f
            Weather.TORMENTA -> (r.nextFloat() * 2f - 1f) * 4f
            else -> (r.nextFloat() * 2f - 1f) * .8f
        }

        // Arco narrativo: lo elige según tu situación real, no al azar puro.
        val table = c.league.table.sortedWith(compareByDescending<com.goalfromme.model.TableRow> { it.points }.thenByDescending { it.diff })
        val myPos = table.indexOfFirst { it.clubId == c.clubId } + 1
        val oppPos = table.indexOfFirst { it.clubId == oppId } + 1
        val note = c.rivalNotes[oppId]
        val score = selectionScore(c)
        val candidates = buildList<Pair<MatchArc, Float>> {
            add(MatchArc.ORDINARY to 22f)
            if (c.stats.apps == 0 && c.history.isEmpty()) add(MatchArc.DEBUT to 60f)
            if (isDerby(c.club, opp)) add(MatchArc.DERBY to 24f)
            add(MatchArc.SCOUT to 8f + c.reputation * .15f)
            if (note != null && note.goalsAgainst > note.goalsFor) add(MatchArc.REVENGE to 24f)
            if (round > 8 && c.club.tier > 0 && myPos >= c.league.clubIds.size - 1 - com.goalfromme.engine.CareerEngine.promotionSlots(c, c.club.tier - 1)) add(MatchArc.RELEGATION to 26f)
            if (round > 8 && myPos <= 2 && oppPos <= 4) add(MatchArc.TITLE_RACE to 34f)
            if (c.recentRatings.size >= 3 && c.recentRatings.takeLast(3).average() < 6.1) add(MatchArc.ULTIMATUM to 34f)
            add(MatchArc.FAMILY to 6f)
            if (c.player.energy > 60f && c.stats.apps > 0 && c.recentRatings.isEmpty()) add(MatchArc.COMEBACK to 12f)
        }
        val arc = weighted(r, candidates)
        val derbyBoost = if (arc == MatchArc.DERBY) .25f else 0f
        val crowdBase = listOf(.22f, .42f, .66f, .9f)[tier]
        val crowd = (crowdBase + derbyBoost + (r.nextFloat() * .24f - .12f)).coerceIn(.08f, 1f)

        val refFirst = Roster.of(home).first().name.substringBefore(' ')
        val referee = "$refFirst ${com.goalfromme.engine.Names.LAST[r.nextInt(com.goalfromme.engine.Names.LAST.size)]}"
        val refStrict = .3f + r.nextFloat() * .7f

        val (headline, subtitle, objective) = arcText(r, arc, c, opp, myPos, note?.nemesis)

        // ¿Juegas? Lo decide lo que te ganaste, no un botón.
        val role = roleLabel(score)
        val pStart = when {
            score >= 4f -> .97f
            score >= 1.5f -> .82f
            score >= -1f -> .4f
            else -> .08f
        }
        val starts = r.nextFloat() < pStart && !c.player.isInjured
        val enter = if (starts) null else {
            val pEnter = if (score >= -1f) .88f else .68f
            if (r.nextFloat() < pEnter) r.nextInt(52, 85) else null
        }
        val exit = if (!starts) null else when {
            c.player.energy < 40f && r.nextFloat() < .75f -> r.nextInt(58, 76)
            score < 1.5f && r.nextFloat() < .5f -> r.nextInt(62, 84)
            r.nextFloat() < .12f -> r.nextInt(74, 87)
            else -> null
        }

        val from = (if (starts) 1 else enter) ?: 200
        val to = exit ?: 90
        val minutes = (to - from + 1).coerceAtLeast(0)
        val tempo = .7f + r.nextFloat() * .6f + if (arc == MatchArc.DERBY) .15f else 0f
        var count = when (c.player.position) {
            Position.DELANTERO -> 4f
            Position.EXTREMO -> 4f
            Position.MEDIOCAMPISTA -> 3.4f
            Position.DEFENSOR -> 3f
        } * (minutes / 90f) * (.75f + r.nextFloat() * .55f) * tempo.coerceIn(.8f, 1.2f)
        if (Trait.OPORTUNISTA in c.player.traits) count += .9f
        if (minutes in 1..30 && count < 1f) count = 1f
        val occasions = planOccasions(r, from, to, count.toInt().coerceAtMost(7), minutes)

        val fingerprint = mix(
            oppId.toLong() * 31 + weather.ordinal * 7L + time.ordinal * 3L,
            (pitch.ordinal * 11L) + (arc.ordinal * 13L),
            (windX * 2f).toInt().toLong() + ((crowd * 10f).toInt() * 17L),
            occasions.fold(0L) { acc, m -> acc * 97 + m } + (if (meIsHome) 1L else 0L),
        )
        return MatchScript(
            seed = seed,
            round = round,
            fixture = fx,
            meIsHome = meIsHome,
            oppId = oppId,
            weather = weather,
            time = time,
            pitch = pitch,
            crowd = crowd,
            referee = referee,
            refStrict = refStrict,
            windX = windX,
            arc = arc,
            headline = headline,
            subtitle = subtitle,
            objectiveRating = objective,
            role = role,
            starts = starts,
            enterMinute = enter,
            exitMinute = exit,
            occasions = occasions,
            tempo = tempo,
            fingerprint = fingerprint,
        )
    }

    private fun planOccasions(r: Random, from: Int, to: Int, count: Int, minutes: Int): List<Int> {
        if (count <= 0 || minutes <= 0) return emptyList()
        val out = sortedSetOf<Int>()
        var tries = 0
        while (out.size < count && tries < 120) {
            tries++
            val m = (from + 2 + r.nextInt((to - from - 1).coerceAtLeast(1))).coerceAtMost(to)
            if (out.none { abs(it - m) < 7 }) out += m
        }
        return out.toList()
    }

    private fun arcText(
        r: Random,
        arc: MatchArc,
        c: Career,
        opp: Club,
        myPos: Int,
        nemesis: String?,
    ): Triple<String, String, Float?> {
        val me = c.player.callName
        fun Random.of(vararg o: String) = o[nextInt(o.size)]
        return when (arc) {
            MatchArc.DEBUT -> Triple(
                r.of("Tu primer partido", "Hoy se empieza de verdad"),
                r.of("Te dieron la camiseta. Quizás hoy te toque.", "Nadie te conoce todavía. Eso puede cambiar hoy."),
                null,
            )
            MatchArc.DERBY -> Triple(
                r.of("Clásico contra ${opp.name}", "Se juega más que tres puntos"),
                r.of("En ${c.club.city} no se habla de otra cosa.", "Hay pintadas en la esquina del club. La gente exige."),
                7f,
            )
            MatchArc.SCOUT -> Triple(
                r.of("Hay un ojeador en la tribuna", "Te vienen a ver"),
                r.of("Saca 7,2 o más y tu nombre empezará a circular.", "Un señor con libreta pregunta por ti. Nota 7,2 para impresionarlo."),
                7.2f,
            )
            MatchArc.REVENGE -> Triple(
                r.of("Hay cuentas pendientes", "Revancha contra ${opp.name}"),
                (if (nemesis != null) "La última vez, $nemesis te hizo la vida imposible. " else "La última vez salió mal. ") +
                    r.of("Hoy se puede arreglar.", "No lo olvidaste."),
                7f,
            )
            MatchArc.RELEGATION -> Triple(
                r.of("La tabla aprieta", "Partido de seis puntos"),
                "Están ${myPos}º. Perder hoy duele el doble.",
                6.8f,
            )
            MatchArc.TITLE_RACE -> Triple(
                r.of("Se pelea el campeonato", "Duelo de punteros"),
                "Vas ${myPos}º y ${opp.name} viene pisando los talones.",
                7f,
            )
            MatchArc.ULTIMATUM -> Triple(
                r.of("El DT te avisó", "Última oportunidad"),
                "\"$me, o mejoras o vuelves al fondo\". Necesitas al menos un 6,8.",
                6.8f,
            )
            MatchArc.FAMILY -> Triple(
                r.of("Tu familia viene a verte", "Hoy juegas para alguien"),
                r.of("Vinieron de lejos, con bandera y todo.", "Tu vieja te llevó hasta el colectivo y hoy está en la tribuna."),
                7f,
            )
            MatchArc.COMEBACK -> Triple(
                r.of("Vuelves a una cancha", "El regreso"),
                "Te extrañaba la pelota. Y el DT quiere ver cómo estás.",
                null,
            )
            MatchArc.ORDINARY -> Triple(
                r.of("Fecha de liga", "Otro domingo de fútbol", "Sin épica: tres puntos", "Un partido más. O no."),
                r.of("${opp.name} te espera. Su sello: ${opp.style.label.lowercase()}.", "Enfrente, ${opp.name} y su ${opp.style.label.lowercase()}.", "El rival: ${opp.name}. Atentos a su ${opp.style.label.lowercase()}."),
                null,
            )
        }
    }

    // ---------------------------------------------------------------- jugadas

    fun effectiveStats(p: PlayerState, minutesPlayed: Int): SceneStats {
        val formF = .93f + .14f * (p.form / 100f)
        val moraleF = .98f + .04f * (p.morale / 100f)
        val spent = minutesPlayed * (if (Trait.PULMON in p.traits) .2f else .25f)
        val energyNow = (p.energy - spent).coerceAtLeast(0f)
        val tiredLegs = if (energyNow < 35f) .88f + energyNow / 35f * .12f else 1f
        val values = Attr.entries.associateWith { a ->
            val base = p.attr(a) * formF * moraleF
            if (a == Attr.PACE || a == Attr.PHYSICAL) base * tiredLegs else base
        }
        return SceneStats(values, p.traits.toSet(), p.look, p.foot == com.goalfromme.model.Foot.ZURDO, com.goalfromme.model.Skills.unlocked(p).toSet())
    }

    fun buildScene(ctx: SceneContext): SceneSpec {
        var attempt = 0
        while (true) {
            val spec = attemptScene(ctx, attempt)
            if (spec.signature !in ctx.seen || attempt > 400) {
                ctx.seen += spec.signature
                return spec
            }
            attempt++
        }
    }

    private fun pickType(r: Random, ctx: SceneContext): SceneType {
        val p = ctx.career.player
        val base: MutableMap<SceneType, Float> = when (p.position) {
            Position.DELANTERO -> mutableMapOf(
                SceneType.BREAKAWAY to 16f, SceneType.EDGE_SHOT to 11f, SceneType.ONE_TWO to 12f, SceneType.CORNER_HEADER to 10f,
                SceneType.DRIBBLE_DUEL to 8f, SceneType.TAP_IN to 12f, SceneType.FREE_KICK to 3f, SceneType.VOLLEY to 7f,
                SceneType.CORNER_KICK to 2f,
            )
            Position.EXTREMO -> mutableMapOf(
                SceneType.DRIBBLE_DUEL to 16f, SceneType.CUTBACK to 18f, SceneType.EDGE_SHOT to 10f, SceneType.BREAKAWAY to 8f,
                SceneType.ONE_TWO to 10f, SceneType.TAP_IN to 6f, SceneType.FREE_KICK to 4f, SceneType.CORNER_KICK to 9f,
                SceneType.VOLLEY to 5f,
            )
            Position.MEDIOCAMPISTA -> mutableMapOf(
                SceneType.THROUGH_BALL to 18f, SceneType.EDGE_SHOT to 12f, SceneType.ONE_TWO to 10f, SceneType.FREE_KICK to 8f,
                SceneType.RECOVERY to 8f, SceneType.CUTBACK to 4f, SceneType.DRIBBLE_DUEL to 5f, SceneType.CORNER_KICK to 9f,
                SceneType.VOLLEY to 7f,
            )
            Position.DEFENSOR -> mutableMapOf(
                SceneType.RECOVERY to 22f, SceneType.AERIAL_DEFENSE to 14f, SceneType.CORNER_HEADER to 10f,
                SceneType.THROUGH_BALL to 6f, SceneType.EDGE_SHOT to 3f, SceneType.FREE_KICK to 1f, SceneType.VOLLEY to 2f,
            )
        }
        // Se adapta al rival: cómo juega decide qué tipo de jugadas aparecen.
        fun bump(t: SceneType, f: Float) { base[t]?.let { base[t] = it * f } }
        when (ctx.opp.style) {
            ClubStyle.PRESION -> { bump(SceneType.BREAKAWAY, 1.6f); bump(SceneType.THROUGH_BALL, 1.3f) }
            ClubStyle.CONTRA -> bump(SceneType.RECOVERY, 1.7f)
            ClubStyle.POSESION -> { bump(SceneType.RECOVERY, 1.3f); bump(SceneType.ONE_TWO, .8f) }
            ClubStyle.FISICO -> { bump(SceneType.CORNER_HEADER, 1.4f); bump(SceneType.AERIAL_DEFENSE, 1.6f); bump(SceneType.FREE_KICK, 1.3f) }
            ClubStyle.BLOQUE_BAJO -> { bump(SceneType.VOLLEY, 1.5f); bump(SceneType.CORNER_KICK, 1.3f); bump(SceneType.EDGE_SHOT, 1.6f); bump(SceneType.FREE_KICK, 1.4f); bump(SceneType.BREAKAWAY, .6f) }
        }
        val trailing = ctx.myGoals < ctx.oppGoals
        if (ctx.minute >= 78 && trailing) { bump(SceneType.CORNER_KICK, 1.5f); bump(SceneType.CORNER_HEADER, 1.6f); bump(SceneType.EDGE_SHOT, 1.3f) }
        if (ctx.myGoals > ctx.oppGoals && ctx.minute >= 70) { bump(SceneType.BREAKAWAY, 1.5f); bump(SceneType.RECOVERY, 1.4f) }
        if (ctx.script.weather == Weather.VIENTO) bump(SceneType.CORNER_HEADER, .7f)

        // Nunca dos veces seguidas lo mismo en el partido, ni lo último que viste en el anterior.
        for ((i, t) in ctx.usedTypes.asReversed().withIndex()) bump(t, if (i == 0) .1f else .45f)
        ctx.career.lastSceneType?.let { n -> SceneType.entries.firstOrNull { it.name == n }?.let { if (ctx.usedTypes.isEmpty()) bump(it, .3f) } }

        // Al que tiene más confianza se le dan los penales, y a veces hay uno.
        if (ctx.career.trust > 35f && r.nextFloat() < .045f && SceneType.PENALTY !in ctx.usedTypes) return SceneType.PENALTY
        return weighted(r, base.entries.map { it.key to it.value })
    }

    private fun attemptScene(ctx: SceneContext, attempt: Int): SceneSpec {
        val seed = mix(ctx.script.seed, ctx.minute.toLong(), ctx.salt.toLong(), attempt.toLong())
        val r = Random(seed)
        val type = ctx.forced ?: pickType(r, ctx)
        val side = if (r.nextBoolean()) 1f else -1f
        val c = ctx.career
        val note = c.rivalNotes[ctx.opp.id]
        val nemesis = note?.nemesis?.takeIf { type != SceneType.PENALTY && type != SceneType.FREE_KICK }

        val cast = Cast(r, ctx.my, ctx.opp, nemesis, c.player)
        val actors = layout(type, r, side, cast, c.player, ctx)

        val tension = run {
            val diff = abs(ctx.myGoals - ctx.oppGoals)
            var t = .25f
            if (ctx.minute >= 75) t += .3f
            if (diff <= 1) t += .2f
            if (type == SceneType.PENALTY) t += .25f
            if (ctx.script.arc == MatchArc.DERBY || ctx.script.arc == MatchArc.TITLE_RACE || ctx.script.arc == MatchArc.ULTIMATUM) t += .12f
            t += (c.club.tier * .03f)
            t.coerceIn(0f, 1f)
        }

        val home = c.clubById(ctx.script.fixture.home)
        val away = c.clubById(ctx.script.fixture.away)
        val myKit = kitsFor(ctx.my, ctx.opp)
        val env = SceneEnv(
            weather = ctx.script.weather,
            time = ctx.script.time,
            pitch = ctx.script.pitch,
            tier = home.tier.coerceAtMost(3),
            crowd = ctx.script.crowd,
            windX = ctx.script.windX,
            myPrimary = myKit.first,
            mySecondary = myKit.second,
            rivalPrimary = myKit.third.first,
            rivalSecondary = myKit.third.second,
            homePrimary = home.primary,
            awayPrimary = away.primary,
            stadium = home.stadium,
        )
        val stats = effectiveStats(c.player, ctx.minutesPlayed).let { it.copy(look = it.look.copy(armband = Captaincy.isCaptain(c))) }
        val sig = signature(type, actors, ctx.script.weather, side)

        val late = ctx.minute >= 78
        val intro = Narrator.sceneIntro(r, type, c.player.callName, ctx.script.weather.label, ctx.myGoals < ctx.oppGoals, late, nemesis)
        return SceneSpec(
            type = type,
            seed = seed,
            minute = ctx.minute,
            score = "${ctx.myGoals} - ${ctx.oppGoals}",
            actors = actors,
            side = side,
            env = env,
            stats = stats,
            myName = c.player.callName,
            myNumber = c.player.number,
            rivalName = ctx.opp.name,
            tension = tension,
            keeperBias = if (type.defensive) 0f else c.habits.keeperBias * (.4f + ctx.opp.quality / 100f),
            signature = sig,
            introTitle = "${ctx.minute}' · ${type.label}",
            introLine = intro,
            stylePressure = if (ctx.opp.style == ClubStyle.PRESION) 1f else 0f,
        )
    }

    /** Colores que se distinguen: si las camisetas se parecen, el rival sale con la alternativa. */
    private fun kitsFor(my: Club, opp: Club): Triple<Long, Long, Pair<Long, Long>> {
        val close = colorDistance(my.primary, opp.primary) < 90
        val rival = if (close) (opp.secondary to opp.primary) else (opp.primary to opp.secondary)
        val stillClose = colorDistance(my.primary, rival.first) < 90
        return Triple(my.primary, my.secondary, if (stillClose) (0xFF20242AL to 0xFFFFFFFFL) else rival)
    }

    private fun colorDistance(a: Long, b: Long): Int {
        val dr = abs(((a shr 16) and 255) - ((b shr 16) and 255))
        val dg = abs(((a shr 8) and 255) - ((b shr 8) and 255))
        val db = abs((a and 255) - (b and 255))
        return (dr + dg + db).toInt()
    }

    /**
     * Firma "perceptual": dos jugadas que se verían parecidas dan la misma firma aunque
     * los números sean distintos. Así la unicidad es real y no un truco de decimales.
     */
    fun signature(type: SceneType, actors: List<ActorSpec>, weather: Weather, side: Float): Long {
        var h = type.ordinal.toLong() * 131 + weather.ordinal * 17L + (if (side > 0) 1L else 0L)
        val cell = 4f
        val parts = actors.filter { it.side != Side.KEEPER }
            .map { a ->
                val cx = ((a.x * side) / cell).toInt()
                val cy = (a.y / cell).toInt()
                a.side.ordinal.toLong() * 10_000 + (cx + 50) * 100L + cy
            }
            .sorted()
        for (p in parts) h = h * 1_000_003L + p
        return h
    }

    private class Cast(val r: Random, my: Club, opp: Club, val nemesis: String?, val me: PlayerState) {
        val myRoster = Roster.of(my).filter { it.line != 0 }.shuffled(r).toMutableList()
        val rivRoster = Roster.of(opp).filter { it.line != 0 }.shuffled(r).sortedBy { if (it.short == nemesis) 0 else 1 }.toMutableList()
        val myKeeper = Roster.keeper(my)
        val rivKeeper = Roster.keeper(opp)

        fun mate(x: Float, y: Float, role: Role = Role.NONE, runX: Float? = null, runY: Float? = null): ActorSpec {
            val n = myRoster.removeAt(0)
            return ActorSpec(Side.MATE, n.name, n.short, n.number, n.skill, x, y, role, runX, runY, r.nextInt(100))
        }

        fun rival(x: Float, y: Float, role: Role = Role.CHASER, runX: Float? = null, runY: Float? = null): ActorSpec {
            val n: NpcPlayer = rivRoster.removeAt(0)
            return ActorSpec(Side.RIVAL, n.name, n.short, n.number, n.skill, x, y, role, runX, runY, r.nextInt(100))
        }

        fun meAt(x: Float, y: Float, role: Role = Role.NONE) =
            ActorSpec(Side.ME, me.fullName, me.lastName, me.number, 0f, x, y, role)

        fun keeperOf(n: NpcPlayer) = ActorSpec(Side.KEEPER, n.name, n.short, 1, n.skill, 0f, 1.5f, Role.KEEPER, null, null, r.nextInt(100))
    }

    private fun layout(type: SceneType, r: Random, s: Float, c: Cast, p: PlayerState, ctx: SceneContext): List<ActorSpec> {
        fun f(a: Float, b: Float) = a + r.nextFloat() * (b - a)
        val out = mutableListOf<ActorSpec>()
        val pressing = ctx.opp.style == ClubStyle.PRESION
        val massive = ctx.opp.style == ClubStyle.BLOQUE_BAJO
        when (type) {
            SceneType.BREAKAWAY -> {
                val x = s * f(1f, 15f)
                val y = f(23f, 36f)
                out += c.meAt(x, y)
                out += c.rival(x + f(-4f, 4f), y + f(1.8f, 5f))
                if (r.nextFloat() < .65f) out += c.rival(x - s * f(6f, 13f), y + f(-5f, 3f))
                if (r.nextFloat() < .55f) out += c.mate(x - s * f(9f, 16f), y + f(-1f, 4f), Role.RUNNER, -s * f(3f, 9f), f(8f, 14f))
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.EDGE_SHOT -> {
                val x = s * f(1f, 12f)
                val y = f(20f, 27f)
                out += c.meAt(x, y)
                val mx = x + s * f(5f, 12f)
                out += c.mate(mx, y + f(3f, 9f), Role.NONE)
                repeat(if (massive) 4 else r.nextInt(2, 4)) {
                    out += c.rival(x + f(-7f, 7f), y - f(1.5f, 8f), if (it == 0) Role.CHASER else Role.MARKER)
                }
                if (r.nextFloat() < .7f) out += c.mate(x - s * f(6f, 11f), y - f(5f, 10f), Role.RUNNER, -s * f(1f, 7f), f(8f, 13f))
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.ONE_TWO -> {
                val x = s * f(3f, 15f)
                val y = f(26f, 36f)
                out += c.meAt(x, y)
                val rx = s * f(1f, 8f)
                val ry = f(11f, 17f)
                out += c.mate(x - s * f(3f, 8f), y - f(6f, 11f), Role.NONE, rx, ry)
                out += c.rival(x + f(-3f, 3f), y - f(2.5f, 5f))
                out += c.rival(x - s * f(1f, 7f), y - f(10f, 15f), Role.MARKER)
                if (massive || r.nextFloat() < .5f) out += c.rival(x + s * f(1f, 7f), y - f(12f, 17f), Role.MARKER)
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.THROUGH_BALL -> {
                val x = s * f(0f, 11f)
                val y = f(36f, 50f)
                out += c.meAt(x, y)
                val y1 = y - f(11f, 18f)
                out += c.mate(s * f(6f, 18f), y1, Role.RUNNER, s * f(3f, 11f), f(9f, 15f))
                out += c.mate(-s * f(2f, 14f), y1 - f(-2f, 3f), Role.RUNNER, -s * f(1f, 8f), f(10f, 16f))
                out += c.rival(x + f(-4f, 4f), y - f(3f, 6f))
                val lineY = f(20f, 28f)
                repeat(if (massive) 4 else 3) { i ->
                    out += c.rival(-14f + i * 9f + f(-2f, 2f), lineY + f(-2f, 2f), Role.MARKER)
                }
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.CUTBACK -> {
                val x = s * f(17f, 27f)
                val y = f(13f, 24f)
                out += c.meAt(x, y)
                out += c.rival(x - s * f(0f, 3f), y - f(3f, 5.5f))
                out += c.mate(s * f(-2f, 4f), f(8f, 13f), Role.RUNNER, s * f(-3f, 3f), f(6.5f, 11f))
                out += c.mate(s * f(-8f, -2f), f(11f, 17f), Role.RUNNER, s * f(-5f, 0f), f(10f, 15f))
                out += c.rival(s * f(-2f, 5f), f(5f, 9f), Role.MARKER)
                repeat(if (massive) 2 else 1) { out += c.rival(s * f(-8f, 2f), f(7f, 13f), Role.MARKER) }
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.TAP_IN -> {
                val x = s * f(-5f, 5f)
                val y = f(7f, 14f)
                out += c.meAt(x, y)
                out += c.mate(s * f(15f, 26f), f(3f, 14f), Role.NONE)
                out += c.rival(x + f(-2.2f, 2.2f), y - f(.8f, 2.6f), Role.MARKER)
                out += c.rival(s * f(-9f, 12f), f(3f, 9f), Role.MARKER)
                if (massive || r.nextFloat() < .4f) out += c.rival(s * f(8f, 16f), f(5f, 10f), Role.CHASER)
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.DRIBBLE_DUEL -> {
                val x = s * f(9f, 23f)
                val y = f(19f, 31f)
                out += c.meAt(x, y)
                out += c.rival(x - s * f(0f, 3f), y - f(3.8f, 6f))
                if (r.nextFloat() < .7f || massive) out += c.rival(x - s * f(6f, 11f), y - f(7f, 12f), Role.MARKER)
                out += c.mate(x - s * f(9f, 16f), y - f(6f, 13f), Role.RUNNER, s * f(-6f, 6f), f(8f, 14f))
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.FREE_KICK -> {
                val x = s * f(0f, 17f)
                val y = f(19f, 31f)
                out += c.meAt(x, y)
                val toGoal = kotlin.math.hypot(x, y)
                val wx = x - x / toGoal * 9.15f
                val wy = y - y / toGoal * 9.15f
                val n = r.nextInt(3, 6)
                repeat(n) { i ->
                    out += c.rival(wx + (i - n / 2f) * .62f + .3f * s, wy, Role.WALL)
                }
                out += c.mate(s * f(-7f, 7f), f(8f, 14f), Role.NONE)
                out += c.rival(s * f(-7f, 7f), f(7f, 13f), Role.MARKER)
                if (r.nextFloat() < .6f) out += c.mate(x + s * f(5f, 10f), y + f(-2f, 3f), Role.NONE)
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.PENALTY -> {
                out += c.meAt(0f, 11f)
                repeat(3) { i -> out += c.mate(-15f + i * 13f + f(-2f, 2f), f(18.5f, 24f), Role.NONE) }
                repeat(3) { i -> out += c.rival(-11f + i * 11f + f(-2f, 2f), f(18.5f, 25f), Role.WALL) }
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.CORNER_HEADER -> {
                out += c.meAt(s * f(-4f, 4f), f(5.5f, 10f))
                out += c.mate(s * 33.5f, .8f, Role.TAKER)
                out += c.rival(s * f(-4f, 4f), f(5f, 9f), Role.MARKER)
                out += c.rival(s * f(-7f, 7f), f(4f, 11f), Role.MARKER)
                repeat(r.nextInt(1, 3)) { out += c.mate(s * f(-8f, 8f), f(7f, 13f), Role.NONE) }
                if (massive || r.nextFloat() < .5f) out += c.rival(s * f(-5f, 8f), f(3f, 7f), Role.MARKER)
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.CORNER_KICK -> {
                out += c.meAt(s * 33.5f, .8f)
                out += c.mate(s * f(-5f, 3f), f(5.5f, 9.5f), Role.TARGET)
                out += c.rival(s * f(-5f, 3f), f(5f, 9f), Role.MARKER)
                out += c.rival(s * f(-7f, 7f), f(4f, 11f), Role.MARKER)
                repeat(r.nextInt(1, 3)) { out += c.mate(s * f(-8f, 8f), f(7f, 13f), Role.NONE) }
                if (massive || r.nextFloat() < .5f) out += c.rival(s * f(-5f, 8f), f(3f, 7f), Role.MARKER)
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.VOLLEY -> {
                out += c.meAt(s * f(-7f, 7f), f(17.5f, 21f))
                out += c.rival(s * f(-4f, 4f), f(5f, 8f), Role.TARGET)
                out += c.rival(s * f(-9f, 9f), f(9f, 13f), Role.MARKER)
                if (massive || r.nextFloat() < .6f) out += c.rival(s * f(-6f, 6f), f(12f, 15f), Role.MARKER)
                repeat(2) { out += c.mate(s * f(-9f, 9f), f(4f, 11f), Role.NONE) }
                out += c.keeperOf(c.rivKeeper)
            }
            SceneType.RECOVERY -> {
                val cx = s * f(3f, 17f)
                val cy = f(30f, 44f)
                val mx = cx - s * f(-6f, 9f)
                val my = cy - f(if (p.position == Position.DEFENSOR) 5f else 1f, if (p.position == Position.DEFENSOR) 13f else 7f)
                out += c.meAt(mx, my)
                out += c.rival(cx, cy, Role.TARGET)
                if (r.nextFloat() < .7f) out += c.rival(-s * f(4f, 15f), cy - f(0f, 6f), Role.RUNNER, -s * f(1f, 6f), f(9f, 14f))
                out += c.mate(-s * f(2f, 14f), my - f(3f, 11f), Role.NONE, -s * f(1f, 5f), f(11f, 16f))
                out += c.keeperOf(c.myKeeper)
            }
            SceneType.AERIAL_DEFENSE -> {
                val x = s * f(-3f, 4f)
                val y = f(5f, 9f)
                out += c.meAt(x + f(-.8f, .8f), y + f(.3f, 1.2f))
                out += c.rival(s * 33.5f, .8f, Role.TAKER)
                out += c.rival(x, y, Role.TARGET)
                out += c.rival(s * f(-7f, 7f), f(5f, 11f), Role.RUNNER, s * f(-4f, 4f), f(4f, 8f))
                repeat(2) { out += c.mate(s * f(-8f, 8f), f(3f, 10f), Role.NONE) }
                out += c.keeperOf(c.myKeeper)
            }
        }
        return out
    }

    private fun <T> weighted(r: Random, options: List<Pair<T, Float>>): T {
        val total = options.fold(0f) { acc, o -> acc + o.second }
        var x = r.nextFloat() * total
        for ((v, w) in options) {
            x -= w
            if (x <= 0f) return v
        }
        return options.last().first
    }

    private fun mix(a: Long, b: Long, c: Long, d: Long): Long {
        var h = a
        for (v in longArrayOf(b, c, d)) {
            h = (h xor v) * -0x61c8864680b583ebL
            h = h xor (h ushr 29)
        }
        return h
    }
}
