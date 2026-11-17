package com.goalfromme.engine

import com.goalfromme.ai.MatchArc
import com.goalfromme.ai.MatchScript
import com.goalfromme.engine.CareerEngine.addDiary
import com.goalfromme.engine.CareerEngine.milestone
import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.Contract
import com.goalfromme.model.DiaryKind
import com.goalfromme.model.DtPlayer
import com.goalfromme.model.Formation
import com.goalfromme.model.ManagerState
import com.goalfromme.model.PendingEvent
import com.goalfromme.model.Philosophy
import com.goalfromme.model.ROUNDS_PER_SEASON
import com.goalfromme.model.SEASON_DAYS
import com.goalfromme.model.SeasonStats
import com.goalfromme.model.Spot
import com.goalfromme.model.SquadMember
import com.goalfromme.model.Tactics
import com.goalfromme.model.TransferOffer
import com.goalfromme.model.Trophy
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.random.Random

/** El plan de entrenamiento de un día cuando eres el DT. No hay minijuego: eliges y el día pasa. */
enum class DtPlan(val label: String, val blurb: String, val energy: Float) {
    ATAQUE("Ataque", "Definición y circulación: mejoran medios y delanteros.", -7f),
    DEFENSA("Defensa", "Líneas y coberturas: mejoran defensores y arquero.", -7f),
    FISICO("Físico", "Series y gimnasio: hoy cansa, en los partidos rinde.", -12f),
    TACTICA("Táctica", "Pizarra y video: el equipo se conoce más (cohesión).", -3f),
    REGENERATIVO("Regenerativo", "Pileta, masajes y descanso: recupera energía.", 22f),
}

/** Lo que dejó un día del DT: la carrera y una nota para la pantalla. */
data class DtDayReport(val career: Career, val note: String, val drop: BonusDrop? = null)

/** Un jugador que se puede fichar en la ventana. [price] es lo que pide su club por el pase; [country], su nacionalidad. */
data class MarketPlayer(val name: String, val short: String, val line: Int, val age: Int, val skill: Float, val fromClubId: Int, val price: Long, val country: String = "")

/** Cuerpo técnico y cursos: se compran con tu sueldo de DT, no con el presupuesto del club. [months]: precio en sueldos. */
data class StaffItem(val id: String, val name: String, val blurb: String, val months: Double)

/**
 * La historia del director técnico: el plantel, la táctica, los entrenamientos, el mercado y la dirigencia. Igual que
 * `CareerEngine`, todo son funciones puras: reciben una `Career` y devuelven otra. El partido en sí vive en
 * [DtMatchEngine]. Lo que es común a las dos historias (tablas, copas, ascensos) se reutiliza de `CareerEngine`.
 */
object DtEngine {
    const val MAX_SQUAD = 26
    const val MIN_SQUAD = 16
    const val SUBS = 5
    /** El DT arranca a los 35 años (una temporada del juego es un año). */
    const val DT_START_AGE_DAYS = 35 * 365

    val STAFF: List<StaffItem> = listOf(
        StaffItem("fisio", "Preparador físico", "Para siempre: el plantel recupera 3 de energía extra cada noche.", 6.0),
        StaffItem("analista", "Analista de video", "Para siempre: los entrenamientos tácticos rinden el doble y antes del partido ves el plan del rival.", 8.0),
        StaffItem("ojeador", "Ojeador", "Para siempre: el mercado muestra 20 jugadores más y todos un 10% más baratos.", 10.0),
        StaffItem("psicologo", "Psicólogo deportivo", "Para siempre: las charlas de vestuario rinden más y el ánimo cae menos al perder.", 7.0),
        StaffItem("curso", "Curso de táctica avanzada", "Para siempre: un cambio de táctica en pleno partido se asimila en 2 minutos en vez de 5.", 12.0),
        StaffItem("arqueros", "Entrenador de arqueros", "Para siempre: tu arquero titular rinde 2 puntos más en los partidos.", 5.0),
    )

    fun staffPrice(c: Career, item: StaffItem): Long = Economy.round10(item.months * c.contract.monthlyWage).coerceAtLeast(10L)
    fun hasStaff(c: Career, id: String) = id in c.owned

    fun buyStaff(c: Career, id: String): Pair<Career, String>? {
        val item = STAFF.firstOrNull { it.id == id } ?: return null
        val price = staffPrice(c, item)
        if (hasStaff(c, id) || c.money < price) return null
        val next = Metrics.bump(c.copy(money = c.money - price, owned = c.owned + id), Metrics.PURCHASES)
        return next to "Se suma al cuerpo técnico: ${item.name}."
    }

    // ------------------------------------------------------------ contrato, presupuesto y objetivo

    /** Sueldo mensual de un DT según el club. Un club chico paga poco; un gigante inglés, mucho. */
    fun managerWage(club: Club): Long {
        val raw = when (club.tier) {
            0 -> 400.0
            1 -> 900.0
            2 -> 2400.0
            else -> maxOf(2500.0, 6000.0 * Economy.leagueFactor(club) * Prestige.of(club).wageMul)
        }
        return Economy.round10(raw)
    }

    /** Contrato de DT: dos temporadas, sueldo según el club y una prima por partido ganado. */
    fun contractFor(club: Club, season: Int): Contract {
        val wage = managerWage(club)
        return Contract(
            clubId = club.id, monthlyWage = wage, endSeason = season + 1,
            signingBonus = 0, perAppearance = wage / 15, perGoal = 0, perAssist = 0,
            releaseClause = 0, role = "Director técnico", renewMinApps = 0, renewMinRating = 0f, renewRaise = 10,
        )
    }

    /** Presupuesto de fichajes que te da el club para la temporada (US$). Sale de lo que vale su plantel y de su liga: ver [ClubFinance]. */
    fun budgetFor(club: Club): Long = ClubFinance.budget(club)

    /** Sueldo mensual que paga [club] a un jugador de ese nivel. */
    fun wageFor(club: Club, skill: Float): Long = Economy.marketWage(club, skill.toInt(), 0f, false)

    /** Completa lo que una partida vieja no tenía: país, sueldo y contrato de cada jugador. */
    private fun withWages(c: Career): Career {
        val dt = c.dt ?: return c
        if (dt.squad.all { it.wage > 0 && it.contractEnd > 0 }) return c
        val club = c.club
        return c.copy(dt = dt.copy(squad = dt.squad.map { p ->
            p.copy(
                country = p.country.ifEmpty { Geo.nationality(p.name, club) },
                wage = if (p.wage > 0) p.wage else wageFor(club, p.skill),
                contractEnd = if (p.contractEnd > 0) p.contractEnd else c.season + 1 + (p.name.hashCode() and 1),
            )
        }))
    }

    /** Lo que te pide la dirigencia: depende de cuán bueno es tu club dentro de su liga. Devuelve el texto y el puesto máximo que lo cumple. */
    fun objectiveFor(c: Career, club: Club): Pair<String, Int> {
        val lg = c.leagues.firstOrNull { club.id in it.clubIds } ?: return "Hacer un buen papel" to 10
        val ranked = lg.clubIds.map { c.clubById(it) }.sortedByDescending { it.quality }
        val n = ranked.size
        val rank = ranked.indexOfFirst { it.id == club.id } + 1
        val relegates = club.tier > 0 && CareerEngine.promotionSlots(c, club.tier - 1) > 0
        return when {
            rank == 1 -> "Salir campeón" to 1
            rank <= maxOf(2, Math.round(n * .2f)) -> {
                val top = maxOf(2, Math.round(n * .2f))
                if (club.tier < 3) "Pelear el ascenso" to 2 else "Terminar entre los $top primeros" to top
            }
            rank <= Math.round(n * .6f) -> "Terminar en la mitad superior" to n / 2
            relegates -> "Mantener la categoría" to n - 2
            else -> "Alejarse del fondo" to n - 3
        }
    }

    // ------------------------------------------------------------ arranque

    /**
     * Arma (o rearma) todo lo del DT a partir del plantel actual del club: se llama al crear la carrera y de nuevo cuando
     * llegan los planteles reales, para que los nombres sean los de verdad. Conserva la filosofía elegida.
     */
    fun start(c0: Career, philosophy: Philosophy? = null): Career {
        val club = c0.club
        val rng = Random(c0.seed xor 0xD7L xor club.id.toLong())
        // El plantel real puede traer más jugadores de los que la liga deja inscribir: se quedan afuera los más flojos (nunca un arquero).
        val squadMax = LeagueRulesBook.forClub(c0, club).squadMax
        var squad = buildSquad(club, rng)
        while (squad.size > squadMax) squad = squad - squad.filter { it.line != 0 }.minBy { it.skill }
        val old = c0.dt
        val phil = philosophy ?: old?.philosophy ?: Philosophy.EQUILIBRADA
        val tactics = old?.tactics ?: Tactics(formation = if (phil == Philosophy.OFENSIVA) Formation.F433 else if (phil == Philosophy.DEFENSIVA) Formation.F532 else Formation.F442)
        val (objective, maxPos) = objectiveFor(c0, club)
        val dt = ManagerState(
            philosophy = phil,
            squad = squad,
            starters = autoStarters(squad, tactics),
            tactics = tactics,
            boardTrust = old?.boardTrust ?: 55f,
            fans = old?.fans ?: 50f,
            cohesion = old?.cohesion ?: 40f,
            objective = objective,
            objectiveMaxPos = maxPos,
            budget = old?.budget ?: budgetFor(club),
            clubsManaged = old?.clubsManaged?.ifEmpty { listOf(club.id) } ?: listOf(club.id),
            trophies = old?.trophies.orEmpty(),
            spentThisSeason = old?.spentThisSeason ?: 0L,
        )
        return syncClubSquad(withWages(c0.copy(mode = com.goalfromme.model.CareerMode.DT, dt = dt)))
    }

    /** Lo que hay que arreglar en una partida del DT guardada con una versión anterior (sueldos, países). */
    fun migrate(c0: Career): Career {
        // Los titulares del DT ahora viven en el diario común (`Career.news`).
        val old = c0.dt?.news.orEmpty()
        val c = if (old.isNotEmpty()) c0.copy(news = (old + c0.news).sortedBy { it.day }.takeLast(WorldNews.MAX), dt = c0.dt!!.copy(news = emptyList())) else c0
        return if (c.isManager) withWages(c) else c
    }

    /** El plantel para dirigir: el real si lo hay, y si no uno inventado del tamaño justo. */
    fun buildSquad(club: Club, rng: Random): List<DtPlayer> {
        val used = HashSet<Int>()
        fun number(line: Int): Int {
            val pref = when (line) { 0 -> listOf(1, 12, 25); 1 -> (2..6).toList() + listOf(13, 15, 16); 2 -> listOf(5, 8, 10, 14, 17, 18, 20, 21, 23); else -> listOf(7, 9, 11, 19, 22, 24, 27, 29) }
            return (pref + (30..45)).first { used.add(it) }
        }
        if (club.squad.size >= 14) {
            // El plantel real: ordenado por línea y nivel, hasta 26.
            val sorted = club.squad.sortedWith(compareBy<SquadMember> { it.line }.thenByDescending { it.skill })
            val keep = ArrayList<SquadMember>()
            for (line in 0..3) keep += sorted.filter { it.line == line }.take(if (line == 0) 3 else 8)
            return keep.take(MAX_SQUAD).map { m -> DtPlayer(m.name, m.short, m.line, m.age, m.skill, number(m.line), energy = 100f, morale = 60f, country = Geo.nationality(m.name, club), wage = wageFor(club, m.skill)) }
        }
        val base = Roster.of(club).map { n -> DtPlayer(n.name, n.short, n.line, 20 + rng.nextInt(13), n.skill, number(n.line), country = club.country, wage = wageFor(club, n.skill)) }.toMutableList()
        // Hasta 20: un arquero más y algunos jóvenes.
        val lines = listOf(0, 1, 2, 3)
        while (base.size < 20) {
            val line = lines[rng.nextInt(lines.size)]
            if (line == 0 && base.count { it.line == 0 } >= 3) continue
            base += youthPlayer(club, line, base.map { it.name }.toSet(), rng, number(line), Philosophy.EQUILIBRADA)
        }
        return base
    }

    private fun youthPlayer(club: Club, line: Int, used: Set<String>, rng: Random, number: Int, phil: Philosophy): DtPlayer {
        val firsts = Names.firstFor(club.country)
        val lasts = Names.lastFor(club.country)
        var name: String
        var tries = 0
        do {
            name = "${firsts[rng.nextInt(firsts.size)]} ${lasts[rng.nextInt(lasts.size)]}"
        } while (name in used && tries++ < 30)
        val bonus = if (phil == Philosophy.CANTERA) 3f else 0f
        val skill = (club.quality - 11f + rng.nextFloat() * 6f + bonus).coerceIn(25f, 90f)
        return DtPlayer(name, name.substringAfterLast(' '), line, 17 + rng.nextInt(3), skill, number, youth = true, country = club.country, wage = Economy.round10(wageFor(club, skill) * .5))
    }

    /** Los once mejores disponibles según la formación: arquero, defensas, medios, delanteros. */
    fun autoStarters(squad: List<DtPlayer>, t: Tactics): List<String> {
        val taken = HashSet<String>()
        fun pick(line: Int, n: Int): List<String> {
            val first = squad.filter { it.line == line && it.available && it.name !in taken }.sortedByDescending { it.skill }.take(n)
            first.forEach { taken.add(it.name) }
            if (first.size == n) return first.map { it.name }
            // Faltan de esa línea: se completa con los más parecidos de las líneas vecinas (y si no queda nadie, con un
            // arquero suplente antes que jugar con uno menos).
            val fill = squad.filter { it.available && it.name !in taken }
                .sortedWith(compareBy<DtPlayer> { it.line == 0 }.thenBy { kotlin.math.abs(it.line - line) }.thenByDescending { it.skill })
                .take(n - first.size)
            fill.forEach { taken.add(it.name) }
            return first.map { it.name } + fill.map { it.name }
        }
        return pick(0, 1) + pick(1, t.def) + pick(2, t.mid) + pick(3, t.att)
    }

    fun starters(c: Career): List<DtPlayer> {
        val dt = c.dt ?: return emptyList()
        val byName = dt.squad.associateBy { it.name }
        return dt.starters.mapNotNull { byName[it] }
    }

    fun bench(c: Career): List<DtPlayer> {
        val dt = c.dt ?: return emptyList()
        return dt.squad.filter { it.name !in dt.starters }
    }

    /** ¿Cambia cuántos jugadores van en cada línea (o dónde están)? Entonces hay que reacomodar el once. */
    private fun sameShape(a: Tactics, b: Tactics) = a.formation == b.formation && a.spots == b.spots

    fun setTactics(c: Career, t: Tactics): Career {
        val dt = c.dt ?: return c
        val starters = if (!sameShape(t, dt.tactics)) refitStarters(dt.squad, dt.starters, t) else dt.starters
        return c.copy(dt = dt.copy(tactics = t, starters = starters))
    }

    /**
     * La táctica armada en la pizarra: [layout] son los diez jugadores de campo con el lugar donde los dejaste. Cada uno
     * juega donde lo pusiste (el once no cambia, solo se ordena de atrás hacia adelante).
     */
    fun setLayout(c: Career, layout: List<Pair<String, Spot>>): Career? {
        val dt = c.dt ?: return null
        if (layout.size != 10) return null
        val gk = dt.starters.firstOrNull() ?: return null
        val names = layout.map { it.first }
        if (gk in names || names.toSet().size != 10 || names.any { n -> dt.squad.none { it.name == n } }) return null
        val sorted = sortLayout(layout)
        return c.copy(dt = dt.copy(
            tactics = dt.tactics.copy(spots = sorted.map { it.second }),
            starters = listOf(gk) + sorted.map { it.first },
        ))
    }

    /** La pizarra en orden: de atrás hacia adelante y, en cada línea, de izquierda a derecha (dentro de la cancha). */
    fun sortLayout(layout: List<Pair<String, Spot>>): List<Pair<String, Spot>> =
        layout.map { (n, s) -> n to Spot(s.x.coerceIn(.06f, .94f), s.y.coerceIn(.1f, .8f)) }
            .sortedWith(compareBy<Pair<String, Spot>> { it.second.line }.thenBy { it.second.x })

    /**
     * El once para otra formación sin desarmar el que elegiste: cada línea se llena primero con tus titulares de esa
     * línea (los mejores, si sobran) y lo que falta, con los mejores disponibles del banco; si no hay, de la línea vecina.
     */
    fun refitStarters(squad: List<DtPlayer>, current: List<String>, t: Tactics): List<String> {
        val mine = current.toSet()
        val taken = HashSet<String>()
        fun pick(line: Int, n: Int): List<String> {
            val pool = squad.filter { it.available && it.name !in taken }
            val first = pool.filter { it.line == line }
                .sortedWith(compareBy<DtPlayer> { it.name !in mine }.thenByDescending { it.skill }).take(n)
            first.forEach { taken.add(it.name) }
            if (first.size == n) return first.map { it.name }
            val fill = pool.filter { it.name !in taken }
                .sortedWith(compareBy<DtPlayer> { it.line == 0 }.thenBy { kotlin.math.abs(it.line - line) }.thenBy { it.name !in mine }.thenByDescending { it.skill })
                .take(n - first.size)
            fill.forEach { taken.add(it.name) }
            return first.map { it.name } + fill.map { it.name }
        }
        return pick(0, 1) + pick(1, t.def) + pick(2, t.mid) + pick(3, t.att)
    }

    /** Cuánto atacaría y defendería tu once con otra táctica (para mostrar el efecto antes de elegirla). */
    fun strengthWith(c: Career, t: Tactics): Strength {
        val dt = c.dt ?: return Strength(c.club.attack, c.club.defense)
        return strengthToday(c.copy(dt = dt.copy(tactics = t, starters = if (!sameShape(t, dt.tactics)) refitStarters(dt.squad, dt.starters, t) else dt.starters)))
    }

    /** Saca a [out] del once y pone a [inName] en su lugar (y en su mismo orden). */
    fun swapStarter(c: Career, out: String, inName: String): Career? {
        val dt = c.dt ?: return null
        val i = dt.starters.indexOf(out)
        if (i < 0 || inName in dt.starters) return null
        val p = dt.squad.firstOrNull { it.name == inName } ?: return null
        if (!p.available) return null
        return c.copy(dt = dt.copy(starters = dt.starters.toMutableList().also { it[i] = inName }))
    }

    /** Vuelve a armar el once con los mejores disponibles. */
    fun autoPick(c0: Career): Career {
        val c = callUpYouth(c0)
        val dt = c.dt ?: return c
        return c.copy(dt = dt.copy(starters = autoStarters(dt.squad, dt.tactics)))
    }

    /**
     * Si entre lesionados, suspendidos y ventas no quedan once disponibles, suben juveniles de urgencia (con contrato
     * hasta fin de temporada) para no salir a la cancha con uno menos. Primero un arquero, si no hay ninguno sano.
     */
    private fun callUpYouth(c: Career): Career {
        val dt = c.dt ?: return c
        val missing = minOf(11 - dt.squad.count { it.available }, MAX_SQUAD - dt.squad.size)
        if (missing <= 0) return c
        val rng = CareerEngine.dayRng(c, 0xE11L)
        val used = dt.squad.map { it.name }.toMutableSet()
        val numbers = dt.squad.map { it.number }.toMutableSet()
        val needKeeper = dt.squad.none { it.line == 0 && it.available }
        val kids = (0 until missing).map { i ->
            val line = if (needKeeper && i == 0) 0 else 1 + rng.nextInt(3)
            val number = (1..99).first { it !in numbers }.also { numbers += it }
            youthPlayer(c.club, line, used, rng, number, dt.philosophy).copy(contractEnd = c.season).also { used += it.name }
        }
        val next = c.copy(dt = dt.copy(squad = dt.squad + kids))
        return syncClubSquad(next).addDiary(
            "Urgencia en la cantera",
            "No alcanzan los sanos: suben ${kids.joinToString(", ") { it.name }} para completar el once.",
            DiaryKind.MERCADO,
        )
    }

    /**
     * Si en el once hay un lesionado o un suspendido (o faltan nombres, o hay repetidos), se rearma solo. También si en el
     * arco hay un jugador de campo habiendo un arquero sano (pasa cuando se lesionaron todos y después vuelve uno).
     */
    fun ensureEleven(c: Career): Career {
        val dt = c.dt ?: return c
        val xi = starters(c)
        val noKeeper = xi.firstOrNull()?.line != 0 && dt.squad.any { it.line == 0 && it.available }
        return if (xi.size < 11 || xi.map { it.name }.toSet().size < xi.size || xi.any { !it.available } || noKeeper) autoPick(c) else c
    }

    /**
     * El guion del partido de hoy. Se arma con el director de IA (clima, árbitro, público, clásicos) pero sin la parte
     * del jugador: los arcos "del ojeador" o "del ultimátum" no tienen sentido desde el banco, así que se reemplazan por
     * una lectura del partido para el DT.
     */
    fun scriptToday(c: Career): MatchScript {
        val s = CareerEngine.scriptToday(c)
        val base = s.copy(objectiveRating = null, starts = false, enterMinute = null, exitMinute = null, occasions = emptyList())
        if (s.cup != null) return base
        val opp = c.clubById(s.oppId)
        val table = CareerEngine.sortedTable(c.league)
        val myPos = table.indexOfFirst { it.clubId == c.clubId } + 1
        val oppPos = table.indexOfFirst { it.clubId == opp.id } + 1
        val gap = opp.quality - c.club.quality
        val read = when {
            gap >= 6f -> "Un grande enfrente: un punto sería oro."
            gap <= -6f -> "Partido para ganar sí o sí: la dirigencia no acepta otra cosa."
            else -> "Parejo: lo decide el banco."
        }
        val subtitle = "$read Están ${myPos}º; el rival, ${oppPos}º."
        return when (s.arc) {
            MatchArc.DERBY -> base
            MatchArc.TITLE_RACE, MatchArc.RELEGATION -> base.copy(subtitle = subtitle)
            else -> base.copy(arc = MatchArc.ORDINARY, headline = "Fecha ${s.round}: ${opp.name}", subtitle = subtitle)
        }
    }

    // ------------------------------------------------------------ fuerza del equipo

    data class Strength(val att: Float, val def: Float) {
        val quality get() = (att + def) / 2f
    }

    /** Factor de la filosofía sobre ataque y defensa. */
    private fun philosophyTilt(p: Philosophy): Pair<Float, Float> = when (p) {
        Philosophy.OFENSIVA -> 1.04f to .97f
        Philosophy.DEFENSIVA -> .97f to 1.04f
        else -> 1f to 1f
    }

    /**
     * Cuánto ataca y cuánto defiende un once. Cada jugador aporta según su línea (los delanteros al ataque, los defensas
     * y el arquero a la defensa, los medios a las dos cosas). [skills] son los niveles efectivos (ya con cansancio).
     */
    fun strength(lines: List<Int>, skills: List<Float>, tactics: Tactics, phil: Philosophy, cohesion: Float, gkBonus: Float = 0f, morale: Float = 50f): Strength {
        var attW = 0f; var attS = 0f; var defW = 0f; var defS = 0f
        for (i in lines.indices) {
            val s = skills[i] + if (lines[i] == 0) gkBonus else 0f
            val (wa, wd) = when (lines[i]) { 0 -> 0f to 1.6f; 1 -> .25f to 1.2f; 2 -> .85f to .75f; else -> 1.5f to .15f }
            attW += wa; attS += wa * s; defW += wd; defS += wd * s
        }
        val attBase = if (attW > 0f) attS / attW else 40f
        val defBase = if (defW > 0f) defS / defW else 40f
        // Formación: más delanteros suman ataque; más defensores, defensa (una pizarra extrema no rinde más que 6 atrás o 4 arriba).
        val nDef = tactics.def.coerceIn(2, 6)
        val nAtt = tactics.att.coerceIn(0, 4)
        val nMid = tactics.mid.coerceIn(1, 6)
        val tilt = if (tactics.custom) 0f to 0f else tactics.formation.tiltAtt to tactics.formation.tiltDef
        val fAtt = 1f + (nAtt - 2) * .03f + (nMid - 4) * .01f + tilt.first
        val fDef = 1f + (nDef - 4) * .03f + tilt.second
        val (pa, pd) = philosophyTilt(phil)
        val coh = (.92f + cohesion / 100f * .12f) * TeamMorale.factor(morale)
        val att = attBase * fAtt * tactics.mentality.att * tactics.pressing.gain * pa * coh
        val def = defBase * fDef * tactics.mentality.def * tactics.pressing.gain * pd * coh
        return Strength(att.coerceIn(20f, 99f), def.coerceIn(20f, 99f))
    }

    /** La fuerza de tu once hoy, descansado (para la previa y para la expectativa de la dirigencia). */
    fun strengthToday(c: Career): Strength {
        val dt = c.dt ?: return Strength(c.club.attack, c.club.defense)
        val xi = starters(c)
        if (xi.isEmpty()) return Strength(c.club.attack, c.club.defense)
        val skills = xi.map { it.skill * (.72f + .28f * (it.energy / 100f).coerceIn(0f, 1f)) * (.96f + it.morale / 2500f) }
        return strength(xi.map { it.line }, skills, dt.tactics, dt.philosophy, dt.cohesion, if (hasStaff(c, "arqueros")) 2f else 0f, TeamMorale.ofXi(xi))
    }

    /** Puntos que "deberías" sacar contra ese rival: 3 por la probabilidad de ganar más 1 por la de empatar. */
    fun expectedPoints(myQ: Float, oppQ: Float, home: Boolean): Float {
        val gap = myQ - oppQ + if (home) 2.5f else -1f
        val pWin = 1f / (1f + exp(-gap / 6f))
        val pDraw = .26f
        return 3f * pWin * (1f - pDraw) + pDraw
    }

    // ------------------------------------------------------------ el día a día

    private fun ageGain(age: Int, phil: Philosophy): Float {
        val base = when {
            age <= 21 -> 1.6f
            age <= 25 -> 1.2f
            age <= 29 -> .8f
            age <= 32 -> .3f
            else -> .05f
        }
        return if (phil == Philosophy.CANTERA && age <= 23) base * 1.5f else base
    }

    /** Un día de entrenamiento (o de descanso) de todo el plantel. */
    fun doPlan(c: Career, plan: DtPlan): DtDayReport {
        val dt = c.dt ?: return DtDayReport(c, "")
        val rng = CareerEngine.dayRng(c, plan.ordinal.toLong() + 300L)
        val same = dt.weekPlans[plan.name] ?: 0
        val repeat = 1f / (1f + same * .5f)
        var injured: DtPlayer? = null
        val squad = dt.squad.map { p ->
            if (p.injuryDays > 0) return@map p
            val gain = when (plan) {
                DtPlan.ATAQUE -> if (p.line >= 2) .05f else .01f
                DtPlan.DEFENSA -> if (p.line <= 1) .05f else .01f
                DtPlan.FISICO -> .025f
                DtPlan.TACTICA -> .012f
                DtPlan.REGENERATIVO -> 0f
            } * ageGain(p.age, dt.philosophy) * repeat
            val energy = (p.energy + plan.energy).coerceIn(0f, 100f)
            var next = p.copy(skill = (p.skill + gain).coerceAtMost(96f), energy = energy, morale = (p.morale + if (plan == DtPlan.REGENERATIVO) 1f else 0f).coerceAtMost(100f))
            if (plan == DtPlan.FISICO && p.energy < 25f && rng.nextFloat() < .05f && injured == null) {
                next = next.copy(injuryDays = 5 + rng.nextInt(10))
                injured = next
            }
            next
        }
        val cohesionGain = if (plan == DtPlan.TACTICA) (if (hasStaff(c, "analista")) 6f else 3f) * repeat else .3f
        var next = c.copy(dt = dt.copy(
            squad = squad,
            cohesion = (dt.cohesion + cohesionGain).coerceAtMost(100f),
            weekPlans = dt.weekPlans + (plan.name to same + 1),
        ))
        next = if (plan == DtPlan.REGENERATIVO) Metrics.bump(next, Metrics.RESTS) else Metrics.bump(next, Metrics.TRAININGS)
        if (plan == DtPlan.TACTICA) next = Metrics.bump(next, Metrics.TACTIC_SESSIONS)
        val drop = Bonus.dtPlan(c)
        if (drop != null) next = next.copy(money = next.money + drop.amount)
        injured?.let { next = ensureEleven(next.addDiary("Lesión en la práctica", "${it.name} se lesionó entrenando: ${it.injuryDays} días afuera.", DiaryKind.LESION)) }
        val note = when (plan) {
            DtPlan.ATAQUE -> "Trabajo de ataque: los de arriba se van contentos."
            DtPlan.DEFENSA -> "Trabajo defensivo: la línea se mueve junta."
            DtPlan.FISICO -> "Doble turno físico. Mañana les va a doler."
            DtPlan.TACTICA -> "Pizarra y video: el equipo se conoce un poco más."
            DtPlan.REGENERATIVO -> "Pileta y masajes. Energía recuperada."
        } + if (same > 0) " Ya es la ${same + 1}ª vez esta semana: rinde menos." else ""
        return DtDayReport(advanceDay(next), note, drop)
    }

    /**
     * La energía promedio de los jugadores sanos mañana a la mañana si hoy hacen [plan]: lo que gasta (o recupera) el
     * plan, con el tope de 0 y 100 de cada uno, más lo que recuperan a la noche.
     */
    fun energyTomorrow(c: Career, plan: DtPlan): Float {
        val healthy = c.dt?.squad?.filter { it.injuryDays == 0 }.orEmpty()
        if (healthy.isEmpty()) return 0f
        val rec = nightRecovery(c)
        return healthy.map { ((it.energy + plan.energy).coerceIn(0f, 100f) + rec).coerceAtMost(100f) }.average().toFloat()
    }

    /** Promedio de energía de los jugadores sanos (los lesionados no entrenan ni juegan). */
    fun squadEnergy(c: Career): Float = c.dt?.squad?.filter { it.injuryDays == 0 }?.map { it.energy }?.average()?.toFloat()?.takeIf { !it.isNaN() } ?: 0f

    /**
     * Cuánta energía gasta un jugador de campo en un partido entero con [t] (la presión y la mentalidad ofensiva cansan
     * más). Es la misma cuenta que hace el partido minuto a minuto.
     */
    fun matchEnergyCost(t: Tactics): Int = (DtMatchEngine.drainPerMinute(t) * 93f).roundToInt()

    /** Cuánta energía recupera cada jugador por noche (más con fisioterapeuta). */
    fun nightRecovery(c: Career): Float = 9f + if (hasStaff(c, "fisio")) 3f else 0f

    /** Una noche: energía, lesiones que curan, ánimo que vuelve al medio. */
    private fun overnight(c: Career, dt: ManagerState): ManagerState {
        val rec = nightRecovery(c)
        return TeamMorale.overnight(dt).copy(squad = dt.squad.map { p ->
            p.copy(
                energy = (p.energy + rec).coerceAtMost(100f),
                injuryDays = (p.injuryDays - 1).coerceAtLeast(0),
                morale = p.morale + (55f - p.morale) * .03f,
            )
        })
    }

    internal fun advanceDay(c0: Career): Career {
        var c = c0
        val dt0 = c.dt ?: return c
        c = c.copy(
            dt = overnight(c, dt0),
            day = c.day + 1,
            player = c.player.copy(ageDays = DT_START_AGE_DAYS + ((c.day + 1) * 365L / SEASON_DAYS).toInt()),
        )
        if (c.seasonDay % 7 == 0) c = WorldNews.weekly(c.copy(dt = c.dt!!.copy(weekPlans = emptyMap())))
        if (c.isPayday && !c.freeAgent) {
            c = Personality.monthly(c.copy(money = c.money + c.contract.monthlyWage))
            // El club paga los sueldos del plantel; si la masa salarial supera lo que permite la liga, la dirigencia se enoja.
            val bill = LeagueRulesBook.wageBill(c.dt!!.squad)
            val cap = ClubFinance.wageCap(c, c.club)
            if (bill > cap) c = c.copy(dt = c.dt!!.copy(boardTrust = (c.dt!!.boardTrust - 2f).coerceAtLeast(0f)))
                .addDiary("Masa salarial excedida", "Los sueldos del plantel (${Economy.fmt(bill)} por mes) superan el tope de la liga (${Economy.fmt(cap)}). La dirigencia pide que vendas.", DiaryKind.MERCADO)
        }
        if (c.seasonDay == CareerEngine.MID_SEASON_DAY || c.seasonDay == ROUNDS_PER_SEASON * 7) {
            // Abre otra ventana: se puede subir otro juvenil.
            c = c.copy(dt = c.dt!!.copy(youthThisWindow = 0))
            if (!c.retired && !c.dt!!.sacked) c = DtNews.windowOpen(c)
        }
        if (c.seasonDay == CareerEngine.MID_SEASON_DAY && !c.retired) c = midSeasonReview(SquadMarket.winter(c, CareerEngine.dayRng(c, 811L), keep = c.clubId))
        c = WorldNews.daily(c)
        if (c.seasonDay == ROUNDS_PER_SEASON * 7) c = SeasonReviews.draft(closeSeason(c))
        if (c.day % SEASON_DAYS == 0 && c.day > 0) c = SeasonReviews.complete(c, startNewSeason(c))
        if (!c.retired && c.pendingEvent == null && !c.hasMatchToday && c.pendingOffers.isEmpty()) {
            val rng = CareerEngine.dayRng(c, 78L)
            if (rng.nextFloat() < .06f) c = c.copy(pendingEvent = rollEvent(c, rng))
        }
        c = CareerEngine.lifeDay(c)
        return c
    }

    // ------------------------------------------------------------ pequeñas historias del banco

    private fun rollEvent(c: Career, r: Random): PendingEvent {
        val dt = c.dt!!
        val cap = dt.squad.filter { it.line != 0 }.maxByOrNull { it.age * 2f + it.skill }?.short ?: "el capitán"
        val striker = dt.squad.filter { it.line == 3 && it.name !in dt.starters }.maxByOrNull { it.skill }?.short
        val young = dt.squad.filter { it.age <= 20 }.maxByOrNull { it.skill }?.short
        val pool = buildList {
            add(PendingEvent("dt_cap", "$cap pide hablar", "\"Profe, los chicos están fundidos. ¿Mañana libre?\"", "Día libre mañana", "Se entrena igual"))
            add(PendingEvent("dt_press", "Un periodista insiste", "Te preguntan por tu futuro y por los rumores de otros clubes.", "Me quedo acá", "El fútbol es así"))
            add(PendingEvent("dt_fans", "La barra pide ataque", "Un grupo de hinchas te espera a la salida: quieren un equipo más ofensivo.", "Les doy la razón", "El equipo lo armo yo"))
            if (striker != null) add(PendingEvent("dt_striker", "$striker está enojado", "No viene jugando y lo hizo saber en el vestuario.", "Hablo con él", "Que se gane el puesto"))
            if (young != null) add(PendingEvent("dt_pres", "Llamado del presidente", "\"Quiero ver a $young en el equipo. La gente lo pide.\"", "Le hago caso", "Yo decido quién juega"))
        }
        return pool[r.nextInt(pool.size)]
    }

    fun resolveEvent(c: Career, optionA: Boolean): Pair<Career, String> {
        val e = c.pendingEvent ?: return c to ""
        if (LifeEvents.owns(e.id)) return LifeEvents.resolve(c, optionA)
        val dt = c.dt ?: return c.copy(pendingEvent = null) to ""
        var d = dt
        var next = c
        val msg: String
        fun all(f: (DtPlayer) -> DtPlayer) { d = d.copy(squad = d.squad.map(f)) }
        when (e.id) {
            "dt_cap" -> if (optionA) {
                all { it.copy(energy = (it.energy + 8f).coerceAtMost(100f), morale = (it.morale + 3f).coerceAtMost(100f)) }
                d = d.copy(cohesion = (d.cohesion - 1f).coerceAtLeast(0f))
                msg = "El plantel te lo agradece. Mañana vuelven con otra cara."
            } else {
                all { it.copy(morale = (it.morale - 3f).coerceAtLeast(0f)) }
                d = d.copy(boardTrust = (d.boardTrust + 1f).coerceAtMost(100f))
                msg = "Nadie protesta en voz alta. La dirigencia aprueba la mano dura."
            }
            "dt_press" -> if (optionA) {
                d = d.copy(fans = (d.fans + 4f).coerceAtMost(100f))
                msg = "La hinchada lo lee al otro día. Te quieren un poco más."
            } else {
                next = next.copy(reputation = (next.reputation + 1f).coerceAtMost(100f))
                d = d.copy(fans = (d.fans - 2f).coerceAtLeast(0f))
                msg = "Dejaste la puerta abierta. Los dirigentes de otros clubes toman nota."
            }
            "dt_fans" -> if (optionA) {
                d = d.copy(fans = (d.fans + 5f).coerceAtMost(100f), tactics = d.tactics.copy(mentality = com.goalfromme.model.Mentality.OFENSIVA))
                msg = "Prometiste un equipo que vaya al frente. La táctica quedó en ofensiva."
            } else {
                d = d.copy(fans = (d.fans - 3f).coerceAtLeast(0f), boardTrust = (d.boardTrust + 1f).coerceAtMost(100f))
                msg = "Fuiste claro: las decisiones son tuyas."
            }
            "dt_striker" -> if (optionA) {
                val s = d.squad.filter { it.line == 3 && it.name !in d.starters }.maxByOrNull { it.skill }
                d = d.copy(squad = d.squad.map { if (it.name == s?.name) it.copy(morale = (it.morale + 8f).coerceAtMost(100f)) else it })
                msg = "Una charla larga. Se fue más tranquilo."
            } else {
                val s = d.squad.filter { it.line == 3 && it.name !in d.starters }.maxByOrNull { it.skill }
                d = d.copy(squad = d.squad.map { if (it.name == s?.name) it.copy(morale = (it.morale - 6f).coerceAtLeast(0f)) else it }, cohesion = (d.cohesion + 1f).coerceAtMost(100f))
                msg = "El resto del vestuario entendió el mensaje."
            }
            "dt_pres" -> if (optionA) {
                d = d.copy(boardTrust = (d.boardTrust + 3f).coerceAtMost(100f))
                msg = "Prometiste darle minutos. El presidente cuelga contento."
            } else {
                d = d.copy(boardTrust = (d.boardTrust - 2f).coerceAtLeast(0f), cohesion = (d.cohesion + 2f).coerceAtMost(100f))
                msg = "Silencio del otro lado del teléfono. El vestuario, en cambio, te respalda."
            }
            else -> msg = ""
        }
        return next.copy(dt = d, pendingEvent = null) to msg
    }

    // ------------------------------------------------------------ después del partido

    fun applyMatch(c0: Career, rep: DtMatchReport): Career {
        var c = c0
        val dt0 = c.dt ?: return c
        val script = rep.script
        val rng = CareerEngine.dayRng(c, 13L)
        val cup = script.cup?.let { id -> c.cups.firstOrNull { it.id == id && !it.finished } }
        val oppClub = c.clubById(script.oppId)
        if (cup != null) {
            c = CareerEngine.resolveCup(c, cup, rep.myGoals, rep.oppGoals, rng)
            val after = c.cups.firstOrNull { it.id == cup.id }
            if (after != null && after.champion && !cup.champion) {
                c = addTrophy(c, Trophy(c.season, "COPA", cup.name, c.club.name, "Final ante ${oppClub.name}: ${rep.myGoals}-${rep.oppGoals}.", cup.continental))
            } else if (after != null && !after.alive && cup.alive) {
                c = DtNews.eliminated(c, cup.name, oppClub)
            }
        } else {
            c = CareerEngine.recordRound(c, script.round, rep.myGoals, rep.oppGoals, script.meIsHome, rng)
            val torneo = CareerEngine.torneoChampion(c, script.round)
            c = CareerEngine.torneoCheck(c, script.round)
            if (torneo != null) c = addTrophy(c, Trophy(c.season, "TORNEO", torneo, c.club.name, "Torneo $torneo de la ${c.league.name}, temporada ${c.season}."))
        }

        // La copa o el torneo pudieron tocar lo del DT (vitrina, premio, prensa): se sigue desde ahí, no desde el estado previo.
        val dtNow = c.dt ?: return c
        val won = rep.myGoals > rep.oppGoals
        val lost = rep.myGoals < rep.oppGoals
        val points = if (won) 3f else if (lost) 0f else 1f
        val soft = if (hasStaff(c, "psicologo")) .6f else 1f
        val moraleDelta = (if (won) 5f else if (lost) -4f * soft else 1f)
        val played = rep.lineup.associateBy { it.name }
        val squad = dt0.squad.map { p ->
            val l = played[p.name]
            if (l == null) {
                p.copy(energy = (p.energy + 4f).coerceAtMost(100f), suspended = false, morale = (p.morale + moraleDelta * .4f - 1f).coerceIn(0f, 100f))
            } else {
                val yellows = p.yellows + if (l.yellow && !l.red) 1 else 0
                p.copy(
                    energy = l.energy.coerceIn(0f, 100f),
                    injuryDays = maxOf(p.injuryDays, l.injuryDays),
                    yellows = if (l.red || yellows >= 5) 0 else yellows,
                    suspended = l.red || yellows >= 5,
                    morale = (p.morale + moraleDelta + l.goals * 3f).coerceIn(0f, 100f),
                    apps = p.apps + 1,
                    goals = p.goals + l.goals,
                )
            }
        }
        val myQ = rep.myQuality
        val expected = rep.expectedPoints
        var trust = dtNow.boardTrust + (points - expected) * 4f
        var fans = dtNow.fans + (points - expected) * 5f + rep.myGoals * .8f - rep.oppGoals * .5f
        var reputation = c.reputation + (if (won) .4f else if (lost) -.1f else .1f) * (1f + c.club.tier * .3f)
        // Ganarle a un club mucho más grande (una copa, por ejemplo) se nota.
        val opp = c.clubById(script.oppId)
        if (won && opp.quality - myQ >= 8f) { reputation += 1.5f; fans += 3f }
        val stats = c.stats.copy(
            apps = c.stats.apps + 1,
            goals = c.stats.goals + rep.myGoals,
            goalsAgainst = c.stats.goalsAgainst + rep.oppGoals,
            wins = c.stats.wins + if (won) 1 else 0,
            draws = c.stats.draws + if (!won && !lost) 1 else 0,
            losses = c.stats.losses + if (lost) 1 else 0,
            ratingSum = c.stats.ratingSum + rep.rating,
            motm = c.stats.motm + if (rep.rating >= 8f) 1 else 0,
        )
        val prev = c.rivalNotes[script.oppId] ?: com.goalfromme.model.RivalNote()
        c = c.copy(
            dt = TeamMorale.afterMatch(
                dtNow.copy(
                    squad = squad,
                    boardTrust = trust.coerceIn(0f, 100f),
                    fans = fans.coerceIn(0f, 100f),
                    cohesion = (dtNow.cohesion + 1.5f).coerceAtMost(100f),
                    matchesInCharge = dtNow.matchesInCharge + 1,
                ),
                rep.myGoals, rep.oppGoals, TeamMorale.of(dt0),
            ),
            reputation = reputation.coerceIn(0f, 100f),
            stats = stats,
            money = c.money + (if (won) c.contract.perAppearance else if (!lost) c.contract.perAppearance / 3 else 0L) +
                Bonus.total(Bonus.dtMatch(c0, rep.myGoals, rep.oppGoals, rep.forfeited)),
            rivalNotes = c.rivalNotes + (script.oppId to prev.copy(goalsFor = rep.myGoals, goalsAgainst = rep.oppGoals, rating = rep.rating)),
            ledger = rep.seen.toList(),
            recentRatings = (c.recentRatings + rep.rating).takeLast(5),
        )
        if (won) c = Metrics.bump(c, Metrics.WINS)
        if (rep.oppGoals == 0) c = Metrics.bump(c, Metrics.CLEAN_SHEETS)
        if (rep.rating >= 8f) c = Metrics.bump(c, Metrics.BIG_RATINGS)
        c = logMilestones(c, rep, opp)
        c = DtNews.afterMatch(c, rep, opp)
        // Si el once quedó con lesionados o suspendidos, se rearma solo para el próximo.
        c = ensureEleven(c)
        return advanceDay(c)
    }

    // ------------------------------------------------------------ títulos

    /** Un título más en la vitrina: se festeja en pantalla, el club cobra el premio y todos te quieren un poco más. */
    internal fun addTrophy(c: Career, t: Trophy): Career {
        val dt = c.dt ?: return c
        val prize = ClubFinance.prizeFor(c.club, t.continental, t.kind == "LIGA" || t.kind == "ASCENSO")
        val next = c.copy(
            dt = dt.copy(
                trophies = dt.trophies + t,
                pendingTrophy = t,
                budget = dt.budget + prize,
                fans = (dt.fans + if (t.kind == "TORNEO") 6f else 12f).coerceAtMost(100f),
                boardTrust = (dt.boardTrust + if (t.kind == "TORNEO") 5f else 10f).coerceAtMost(100f),
            ),
        ).addDiary("Premio por el título", "La dirigencia suma ${Economy.fmt(prize)} al presupuesto de fichajes por ganar ${t.name}.", DiaryKind.MERCADO)
        return DtNews.trophy(next, t)
    }

    /** Ya se festejó en pantalla. */
    fun dismissTrophy(c: Career): Career {
        val dt = c.dt ?: return c
        return if (dt.pendingTrophy == null) c else c.copy(dt = dt.copy(pendingTrophy = null))
    }

    private fun logMilestones(c0: Career, r: DtMatchReport, opp: Club): Career {
        var c = c0
        val won = r.myGoals > r.oppGoals
        c = c.milestone("dt_first", "Primer partido en el banco", "Dirigiste a ${c.club.name} ante ${opp.name}: ${r.myGoals}-${r.oppGoals}.")
        if (won) c = c.milestone("dt_win1", "Primera victoria como DT", "Le ganaste a ${opp.name}. El vestuario te mira distinto.")
        val wins = Metrics.get(c, Metrics.WINS)
        listOf(10, 25, 50, 100, 200).forEach { n -> if (wins >= n) c = c.milestone("dt_wins$n", "$n victorias como DT", "Ya son $n partidos ganados desde el banco.") }
        if (r.myGoals >= 4 || (won && opp.quality - r.myQuality >= 8f) || r.rating >= 8.5f) {
            val line = "${c.club.short} ${r.myGoals}-${r.oppGoals} ${opp.short} · nota ${String.format(java.util.Locale("es"), "%.1f", r.rating)}"
            c = c.addDiary(r.script.headline, line, DiaryKind.PARTIDO)
        }
        return c
    }

    // ------------------------------------------------------------ dirigencia, temporada y ofertas

    /** A mitad de temporada la dirigencia revisa: muy abajo y sin confianza, te echan; muy arriba, otros clubes llaman. */
    private fun midSeasonReview(c: Career): Career {
        val dt = c.dt ?: return c
        if (c.pendingOffers.isNotEmpty() || dt.sacked) return c
        val r = CareerEngine.dayRng(c, 506L)
        if (dt.boardTrust < 15f) return sack(c, r, "a mitad de temporada")
        val pos = CareerEngine.sortedTable(c.league).indexOfFirst { it.clubId == c.clubId } + 1
        if (pos <= 2 && c.reputation >= 15f && r.nextFloat() < .3f) {
            val offers = offersFor(c, r, 2, bigger = true, mid = true)
            if (offers.isNotEmpty()) return DtNews.offers(c.copy(pendingOffers = offers))
        }
        return c
    }

    private fun sack(c: Career, r: Random, when_: String): Career {
        val dt = c.dt ?: return c
        val pay = c.contract.monthlyWage * 2
        val offers = offersFor(c, r, 3, bigger = false, mid = c.seasonDay < ROUNDS_PER_SEASON * 7)
        return c.copy(
            dt = dt.copy(sacked = true, boardTrust = 50f),
            freeAgent = true,
            money = c.money + pay,
            pendingOffers = offers,
        ).addDiary("Te echaron", "${c.club.name} te despide $when_. Te pagan ${Economy.fmt(pay)} y te desean suerte. Hay clubes que ya preguntan por ti.", DiaryKind.MERCADO)
            .let { DtNews.sacked(it, c.club) }
    }

    private fun closeSeason(c0: Career): Career {
        var c = c0
        val dt = c.dt ?: return c
        val rng = CareerEngine.dayRng(c, 42L)
        val lg = c.league
        val pos = CareerEngine.sortedTable(lg).indexOfFirst { it.clubId == c.clubId } + 1
        c = c.copy(stats = c.stats.copy(finalPosition = pos))
        var trust = dt.boardTrust
        var fans = dt.fans
        var rep = c.reputation
        if (pos == 1) {
            c = Metrics.bump(c, Metrics.LEAGUE_TITLES).addDiary("¡Campeones!", "${c.club.name} gana la ${lg.name} contigo en el banco. La ciudad no duerme.", DiaryKind.HITO)
            c = addTrophy(c, Trophy(c.season, "LIGA", lg.name, c.club.name, "${c.stats.wins}G ${c.stats.draws}E ${c.stats.losses}P, ${c.stats.points} puntos."))
            trust += 6f; fans += 6f; rep += 8f
        }
        val met = pos <= dt.objectiveMaxPos
        c = c.addDiary(
            "Fin de la temporada ${c.season}",
            "${c.club.name} terminó ${pos}º (${c.stats.wins}G ${c.stats.draws}E ${c.stats.losses}P). El objetivo era: ${dt.objective.lowercase()}. " +
                if (met) "Cumplido: la dirigencia está contenta." else "No se cumplió: la dirigencia no está contenta.",
            DiaryKind.HITO,
        )
        trust += if (met) 12f else -18f
        fans += if (met) 6f else -8f
        rep += if (met) 2f else -1f
        c = c.copy(dt = c.dt!!.copy(boardTrust = trust.coerceIn(0f, 100f), fans = fans.coerceIn(0f, 100f)), reputation = rep.coerceIn(0f, 100f))
        c = DtNews.seasonEnd(c, pos, met)
        if (trust < 20f) return sack(c, rng, "al terminar la temporada")
        // Vence el contrato: renovar o irse. Y si fue una gran temporada, también llaman clubes más grandes.
        val expiring = c.contract.endSeason <= c.season
        val offers = ArrayList<TransferOffer>()
        if (expiring) {
            if (trust >= 35f) {
                val k = contractFor(c.club, c.season + 1).let { it.copy(endSeason = c.season + 2, monthlyWage = Economy.round10(it.monthlyWage * (if (met) 1.15 else 1.0))) }
                offers += TransferOffer(c.clubId, k, "Director técnico", if (met) "La dirigencia quiere que sigas, con aumento." else "Te ofrecen seguir, sin aumento.", renewal = true)
            }
            offers += offersFor(c, rng, 2, bigger = met, mid = false)
        } else if (met && pos < dt.objectiveMaxPos && rng.nextFloat() < .35f) {
            offers += offersFor(c, rng, 2, bigger = true, mid = false)
        }
        return DtNews.offers(c.copy(pendingOffers = offers))
    }

    /** Clubes que te quieren. Con [bigger] se buscan mejores que el tuyo; si no, parecidos o más chicos. */
    private fun offersFor(c: Career, r: Random, limit: Int, bigger: Boolean, mid: Boolean): List<TransferOffer> {
        val myQ = c.club.quality
        val reach = 40f + c.reputation * .5f + LifeEvents.reach(c)
        val pool = c.clubs.filter { it.id != c.clubId && it.tier in 0..3 && (c.realWorld == null || it.country.isNotEmpty() || it.tier < 3) }
        val base = if (bigger) pool.filter { it.quality > myQ + 1f && it.quality <= reach + 6f } else pool.filter { it.quality <= maxOf(reach, myQ + 2f) }
        // Si nadie encaja (un DT sin prestigio en un club muy chico), llaman los clubes más parecidos al tuyo: nunca te quedas sin banco.
        val candidates = base.ifEmpty { pool.sortedBy { kotlin.math.abs(it.quality - myQ) }.take(4) }
            .sortedByDescending { it.quality }.take(6).shuffled(r).take(limit)
        return candidates.map { club ->
            val k = contractFor(club, c.season + if (mid) 0 else 1)
            val line = when {
                mid -> "${club.name} se quedó sin DT y te quiere ya, para lo que queda de la temporada."
                club.tier > c.club.tier -> "Te quieren en ${c.tierName(club.tier)}: ${club.name}."
                club.quality > myQ -> "Un club más grande: ${club.name}."
                else -> "${club.name} te ofrece su banco."
            }
            TransferOffer(club.id, k, "Director técnico", line, midSeason = mid)
        }
    }

    fun acceptOffer(c: Career, offer: TransferOffer): Career {
        val dt = c.dt ?: return c
        val club = c.clubById(offer.clubId)
        if (offer.renewal) {
            return c.copy(contract = offer.contract, pendingOffers = emptyList(), dt = dt.copy(boardTrust = (dt.boardTrust + 5f).coerceAtMost(100f)))
                .addDiary("Renovaste", "Sigues en ${club.name} hasta la temporada ${offer.contract.endSeason}.", DiaryKind.MERCADO)
        }
        val leaving = c.club
        val pos = CareerEngine.sortedTable(c.league).indexOfFirst { it.clubId == c.clubId } + 1
        // A mitad de temporada se cierra la fila de la temporada con el club anterior (también si te echaron).
        val closed = if (offer.midSeason) c.stats.copy(finalPosition = pos) else null
        var next = c.copy(
            clubId = club.id,
            contract = offer.contract,
            freeAgent = false,
            pendingOffers = emptyList(),
            recentRatings = emptyList(),
            history = if (closed != null) c.history + closed else c.history,
            // Con la liga ya terminada, la temporada que se cierra es del club anterior: no se le cambia el nombre.
            stats = when {
                offer.midSeason -> SeasonStats(season = c.season, clubName = club.name, tier = club.tier)
                c.isOffSeason -> c.stats
                else -> c.stats.copy(clubName = club.name, tier = club.tier)
            },
            dt = dt.copy(sacked = false, boardTrust = 50f, fans = 50f, cohesion = 35f, budget = budgetFor(club), clubsManaged = dt.clubsManaged + club.id, youthThisWindow = 0, spentThisSeason = 0, talks = emptyMap()),
        )
        next = start(next)
        next = DtNews.newJob(next, club)
        next = next.copy(cups = CareerEngine.cupsAfterMove(next, club), cupNote = null)
        next = Metrics.bump(next, Metrics.TRANSFERS)
        val chapter = club.tier + 1
        if (chapter > next.chapter) next = next.copy(chapter = chapter)
        val d2 = next.dt!!
        return next.addDiary(
            "Nuevo banco: ${club.name}",
            if (dt.sacked) "Después de salir de ${leaving.name}, firmas con ${club.name} (${next.tierName(club.tier)}). Objetivo: ${d2.objective.lowercase()}. Presupuesto: ${Economy.fmt(d2.budget)}."
            else "Dejas ${leaving.name} y firmas con ${club.name} (${next.tierName(club.tier)}). Objetivo: ${d2.objective.lowercase()}. Presupuesto: ${Economy.fmt(d2.budget)}.",
            DiaryKind.MERCADO,
        )
    }

    fun declineOffers(c: Career): Career {
        val dt = c.dt ?: return c
        if (dt.sacked) return c
        var next = c
        if (c.pendingOffers.isNotEmpty()) next = next.addDiary("Te quedas", "Rechazaste las ofertas: sigues en ${c.club.name}.", DiaryKind.MERCADO)
        if (c.contract.endSeason <= c.season && c.pendingOffers.none { it.midSeason }) {
            next = next.copy(contract = c.contract.copy(endSeason = c.season + 1, role = "Prórroga"))
                .addDiary("Prórroga", "Sigues un año más en ${c.club.name} con el mismo sueldo.", DiaryKind.MERCADO)
        }
        return next.copy(pendingOffers = emptyList(), dt = dt.copy(boardTrust = (dt.boardTrust + 2f).coerceAtMost(100f)))
    }

    private fun startNewSeason(c0: Career): Career {
        val rng = CareerEngine.dayRng(c0, 98L)
        var c = CareerEngine.rolloverWorld(c0, rng)
        val dt = c.dt ?: return c
        val club = c.club
        // Los demás planteles se mueven solos; el tuyo lo llevas tú.
        c = SquadMarket.offseason(c, Random(c0.seed xor (c0.season * 104729L)), keep = c.clubId)
        var squad = dt.squad.map { p ->
            val aged = p.copy(age = p.age + 1)
            val drift = when {
                aged.age <= 21 -> 2.0f
                aged.age <= 24 -> 1.1f
                aged.age <= 28 -> .2f
                aged.age <= 31 -> -.6f
                aged.age <= 34 -> -1.6f
                else -> -2.6f
            } + (rng.nextFloat() - .5f) * 2f + if (dt.philosophy == Philosophy.CANTERA && aged.age <= 23) .8f else 0f
            aged.copy(skill = (aged.skill + drift).coerceIn(25f, 96f), energy = 100f, yellows = 0, suspended = false, injuryDays = 0, apps = 0, goals = 0, morale = 60f)
        }
        val retired = squad.filter { p -> val lim = if (p.line == 0) p.age - 2 else p.age; lim >= 34 && rng.nextFloat() < (if (lim >= 37) .7f else .3f) }
        squad = squad - retired.toSet()
        // Vencen contratos: casi todos renuevan (con el sueldo que vale hoy); el que estaba enojado se va libre.
        val leaving = squad.filter { it.contractEnd in 1..c.season && it.morale < 35f && rng.nextFloat() < .6f && squad.size > MIN_SQUAD + 2 }
        squad = (squad - leaving.toSet()).map { p ->
            if (p.contractEnd in 1..c.season) p.copy(wage = maxOf(p.wage, wageFor(club, p.skill)), contractEnd = c.season + 1 + rng.nextInt(2)) else p
        }
        val used = squad.map { it.name }.toMutableSet()
        val numbers = squad.map { it.number }.toMutableSet()
        fun freeNumber() = (1..45).first { numbers.add(it) }
        val newcomers = ArrayList<DtPlayer>()
        for (line in 0..3) {
            val min = if (line == 0) 2 else 4
            while (squad.count { it.line == line } + newcomers.count { it.line == line } < min) {
                val y = youthPlayer(club, line, used, rng, freeNumber(), dt.philosophy); used += y.name; newcomers += y
            }
        }
        while (squad.size + newcomers.size < 18) {
            val y = youthPlayer(club, 1 + rng.nextInt(3), used, rng, freeNumber(), dt.philosophy); used += y.name; newcomers += y
        }
        squad = squad + newcomers.map { it.copy(contractEnd = c.season + 3) }
        val contract = if (c.contract.endSeason < c.season + 1) c.contract.copy(endSeason = c.season + 1, role = "Prórroga") else c.contract
        val (objective, maxPos) = objectiveFor(c, club)
        val pos = c0.stats.finalPosition
        val bonus = if (pos == 1) 1.5 else if (pos <= dt.objectiveMaxPos) 1.15 else .9
        var next = c.copy(
            season = c.season + 1,
            contract = contract,
            history = c.history + c.stats,
            stats = SeasonStats(season = c.season + 1, clubName = club.name, tier = club.tier),
            pendingOffers = emptyList(),
            dt = dt.copy(
                squad = squad,
                starters = autoStarters(squad, dt.tactics),
                objective = objective,
                objectiveMaxPos = maxPos,
                budget = Economy.round10(budgetFor(club) * bonus) + dt.budget / 2,
                cohesion = (dt.cohesion * .85f + 5f).coerceIn(0f, 100f),
                youthThisWindow = 0,
                weekPlans = emptyMap(),
                spentThisSeason = 0,
                talks = emptyMap(),
            ),
        )
        next = syncClubSquad(next)
        if (retired.isNotEmpty()) {
            next = next.addDiary("Retiros", retired.joinToString(" ") { "${it.name} (${it.age}) se retira." } + " Suben ${newcomers.size} juveniles.", DiaryKind.MERCADO)
        }
        if (leaving.isNotEmpty()) {
            next = next.addDiary("Se van libres", leaving.joinToString(" ") { "${it.name} no renueva y se va." }, DiaryKind.MERCADO)
        }
        if (club.tier > c0.club.tier && club.tier <= 3 && c0.stats.clubName == club.name) {
            next = addTrophy(next, Trophy(next.season - 1, "ASCENSO", "Ascenso a ${next.tierName(club.tier)}", club.name, "${c0.stats.wins}G ${c0.stats.draws}E ${c0.stats.losses}P en ${c0.tierName(c0.club.tier)}."))
        }
        next = DtNews.windowOpen(next)
        next = next.addDiary("Temporada ${next.season}", "Objetivo de la dirigencia: ${objective.lowercase()}. Presupuesto: ${Economy.fmt(next.dt!!.budget)}.", DiaryKind.HITO)
        val rank = if (club.tier == 3 && next.realWorld != null) {
            val oldTable = CareerEngine.sortedTable(c0.leagues[3]).indexOfFirst { it.clubId == club.id }
            if (oldTable >= 0) oldTable + 1 else Competitions.rankByQuality(next)
        } else 99
        return next.copy(cups = Competitions.setup(next, rank, rng), cupNote = null)
    }

    // ------------------------------------------------------------ mercado de pases

    /** Hay ventana la primera semana, dos semanas a mitad de temporada y en la pretemporada. */
    fun windowOpen(c: Career): Boolean =
        c.seasonDay < 7 || c.isOffSeason || c.seasonDay in CareerEngine.MID_SEASON_DAY until CareerEngine.MID_SEASON_DAY + 14

    internal fun windowIndex(c: Career): Int = when {
        c.seasonDay < 7 -> 0
        c.isOffSeason -> 2
        else -> 1
    }

    /** Lo que vale un jugador en el mercado: sube mucho con el nivel y baja con la edad. */
    fun value(skill: Float, age: Int): Long {
        val ageMul = when {
            age <= 23 -> 1.25
            age <= 29 -> 1.0
            age <= 32 -> .7
            else -> .45
        }
        return Economy.round10(12_000.0 * exp((skill - 40.0) * .115) * ageMul).coerceAtLeast(3_000L)
    }

    /** Los jugadores disponibles en esta ventana (siempre los mismos para la misma ventana). */
    fun market(c: Career): List<MarketPlayer> {
        val dt = c.dt ?: return emptyList()
        if (!windowOpen(c)) return emptyList()
        val rng = Random(c.seed xor (c.season * 1009L) xor (windowIndex(c) * 77L) xor c.clubId.toLong())
        val q = c.club.quality
        val mine = dt.squad.map { it.name }.toSet()
        val all = ArrayList<MarketPlayer>()
        for (club in c.clubs) {
            if (club.id == c.clubId) continue
            if (club.squad.size >= 14) {
                for (m in club.squad) if (m.loanOf < 0 && m.name !in mine) all += MarketPlayer(m.name, m.short, m.line, m.age, m.skill, club.id, 0L, Geo.nationality(m.name, club))
            } else {
                for (n in Roster.of(club)) if (n.name !in mine) all += MarketPlayer(n.name, n.short, n.line, 19 + ((n.name.hashCode() % 14) + 14) % 14, n.skill, club.id, 0L, Geo.nationality(n.name, club))
            }
        }
        val n = if (hasStaff(c, "ojeador")) 60 else 40
        val discount = if (hasStaff(c, "ojeador")) .9 else 1.0
        return all.filter { it.skill in (q - 12f)..(q + 8f) }.shuffled(rng).take(n)
            .map { it.copy(price = Economy.round10(value(it.skill, it.age) * discount)) }
            .sortedByDescending { it.skill }
    }

    /** Lo que pide de entrada: el pase que pide su club y el sueldo que quiere el jugador, a tres años. Es la propuesta "sin negociar". */
    fun askingProposal(c: Career, m: MarketPlayer): Proposal {
        val t = Negotiation.talk(c, m)
        return Proposal(fee = t.askFee, wage = t.askWage, years = Negotiation.idealYears(m.age), bonus = 0L, role = RolePromise.ROTACION)
    }

    /** Fichar pagando lo que piden, sin negociar (si las reglas y la plata lo permiten). */
    fun buy(c: Career, m: MarketPlayer): Pair<Career, String>? {
        val p = askingProposal(c, m)
        if (Negotiation.blocker(c, m, p) != null) return null
        val next = sign(c, m, p) ?: return null
        return next to "Fichaste a ${m.name} por ${Economy.fmt(p.fee)}."
    }

    /**
     * Cierra un fichaje ya acordado: el pase y la prima salen del presupuesto, el sueldo entra en la masa salarial y el
     * jugador deja su club. Las reglas de la liga se revisan en `Negotiation.blocker`; acá solo lo imprescindible.
     */
    internal fun sign(c: Career, m: MarketPlayer, p: Proposal): Career? {
        val dt = c.dt ?: return null
        if (!windowOpen(c) || dt.budget < p.total || dt.squad.size >= MAX_SQUAD || dt.squad.any { it.name == m.name }) return null
        val numbers = dt.squad.map { it.number }.toSet()
        val number = (1..45).first { it !in numbers }
        val player = DtPlayer(
            m.name, m.short, m.line, m.age, m.skill, number, energy = 90f, morale = if (p.role == RolePromise.TITULAR) 72f else 65f,
            country = m.country, wage = p.wage, contractEnd = c.season + p.years - 1 + (if (c.isOffSeason) 1 else 0),
        )
        val clubs = c.clubs.map { club -> if (club.id == m.fromClubId && club.squad.isNotEmpty()) club.copy(squad = club.squad.filter { it.name != m.name }) else club }
        val from = c.clubs.firstOrNull { it.id == m.fromClubId }
        var next = c.copy(
            clubs = clubs,
            dt = dt.copy(
                squad = dt.squad + player,
                budget = dt.budget - p.total,
                spentThisSeason = dt.spentThisSeason + p.total,
                cohesion = (dt.cohesion - 4f).coerceAtLeast(0f),
                // Si le prometiste el puesto, entra al once en lugar del más flojo de su línea.
                starters = if (p.role == RolePromise.TITULAR) promiseStarter(dt, player) else dt.starters,
            ),
        )
        next = Metrics.bump(syncClubSquad(next), Metrics.SIGNINGS)
        val years = if (p.years == 1) "1 año" else "${p.years} años"
        next = next.addDiary(
            "Fichaje: ${m.name}",
            (if (from != null) "${m.name} (${player.lineLabel.lowercase()}, ${m.age} años) llega desde ${from.name} por ${Economy.fmt(p.fee)}." else "${m.name} (${player.lineLabel.lowercase()}, ${m.age} años) llega por ${Economy.fmt(p.fee)}.") +
                " Contrato: ${Economy.fmt(p.wage)} por mes, $years." + if (p.bonus > 0) " Prima de firma: ${Economy.fmt(p.bonus)}." else "",
            DiaryKind.MERCADO,
        )
        return DtNews.signing(next, player, from, p.fee)
    }

    private fun promiseStarter(dt: ManagerState, p: DtPlayer): List<String> {
        val byName = dt.squad.associateBy { it.name }
        val weakest = dt.starters.mapNotNull { byName[it] }.filter { it.line == p.line }.minByOrNull { it.skill } ?: return dt.starters
        return dt.starters.map { if (it == weakest.name) p.name else it }
    }

    fun sellPrice(p: DtPlayer): Long = Economy.round10(value(p.skill, p.age) * .6)

    fun sell(c: Career, name: String): Pair<Career, String>? {
        val dt = c.dt ?: return null
        val p = dt.squad.firstOrNull { it.name == name } ?: return null
        if (!windowOpen(c) || dt.squad.size <= MIN_SQUAD) return null
        // El último arquero no se vende: sin él, el plantel quedaría sin nadie para el arco.
        if (p.line == 0 && dt.squad.count { it.line == 0 } <= 1) return null
        val price = sellPrice(p)
        val squad = dt.squad - p
        var next = c.copy(dt = dt.copy(squad = squad, budget = dt.budget + price, cohesion = (dt.cohesion - 2f).coerceAtLeast(0f), starters = dt.starters.filter { it != name }))
        if (next.dt!!.starters.size < 11) next = autoPick(next)
        next = syncClubSquad(next).addDiary("Venta: ${p.name}", "${p.name} se va por ${Economy.fmt(price)}. El presupuesto sube y su sueldo (${Economy.fmt(p.wage)} por mes) deja de pesar.", DiaryKind.MERCADO)
        return DtNews.sale(next, p, price) to "Vendiste a ${p.name} por ${Economy.fmt(price)}."
    }

    /** Sube un juvenil de la cantera (gratis, uno por ventana). */
    fun promoteYouth(c: Career): Pair<Career, String>? {
        val dt = c.dt ?: return null
        if (!windowOpen(c) || dt.youthThisWindow > 0 || dt.squad.size >= LeagueRulesBook.forCareer(c).squadMax) return null
        val rng = Random(c.seed xor (c.day.toLong() * 31L) xor 0x70L)
        val numbers = dt.squad.map { it.number }.toSet()
        val y = youthPlayer(c.club, 1 + rng.nextInt(3), dt.squad.map { it.name }.toSet(), rng, (1..45).first { it !in numbers }, dt.philosophy).copy(contractEnd = c.season + 2)
        var next = c.copy(dt = dt.copy(squad = dt.squad + y, youthThisWindow = dt.youthThisWindow + 1))
        next = Metrics.bump(syncClubSquad(next), Metrics.YOUTH)
        next = next.addDiary("Juvenil: ${y.name}", "${y.name} (${y.age} años, ${y.lineLabel.lowercase()}) sube al primer equipo.", DiaryKind.MERCADO)
        return DtNews.youth(next, y) to "${y.name} sube de la cantera."
    }

    /** El club del juego refleja tu plantel: el nivel del club (para las tablas, las copas y los demás) sale de tu mejor once. */
    fun syncClubSquad(c: Career): Career {
        val dt = c.dt ?: return c
        val xi = autoStarters(dt.squad, Tactics()).mapNotNull { n -> dt.squad.firstOrNull { it.name == n } }
        val s = if (xi.size >= 11) strength(xi.map { it.line }, xi.map { it.skill }, Tactics(), Philosophy.EQUILIBRADA, 60f) else Strength(c.club.attack, c.club.defense)
        val members = dt.squad.map { SquadMember(it.name, it.short, it.line, it.age, it.skill) }
        return c.copy(clubs = c.clubs.map { if (it.id == c.clubId) it.copy(squad = members, attack = s.att, defense = s.def) else it })
    }
}
