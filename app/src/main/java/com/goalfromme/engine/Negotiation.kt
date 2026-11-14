package com.goalfromme.engine

import com.goalfromme.model.Career
import com.goalfromme.model.Club
import com.goalfromme.model.Talk
import kotlin.math.abs
import kotlin.random.Random

/** Lo que le prometes al jugador sobre su lugar en el equipo. */
enum class RolePromise(val label: String, val blurb: String) {
    TITULAR("Titular", "Le aseguras un lugar en el once."),
    ROTACION("Rotación", "Va a jugar seguido, pero se lo tiene que ganar."),
    SUPLENTE("Suplente", "Entra desde el banco. Pocos aceptan sin más plata."),
}

/** Una propuesta: lo que le pagas al club ([fee]), lo que le pagas al jugador por mes ([wage]), años, prima de firma y rol. */
data class Proposal(val fee: Long, val wage: Long, val years: Int, val bonus: Long, val role: RolePromise) {
    val total get() = fee + bonus
}

/** Algo que empuja la charla para un lado: se muestra tal cual al DT que tiene ojeador. */
data class Factor(val label: String, val value: Float)

sealed class TalkOutcome {
    data class Signed(val text: String) : TalkOutcome()
    data class Rejected(val text: String, val hint: String) : TalkOutcome()
    data class WalkedAway(val text: String) : TalkOutcome()
    data class Blocked(val reason: String) : TalkOutcome()
}

/**
 * Negociar un fichaje: dos mesas a la vez. El club dueño del pase mira cuánto le ofreces por el jugador; el jugador (y su
 * representante) miran el sueldo, los años, la prima y el rol, y además de dónde vienes: un club que no conoce, de otro
 * continente, lo tienta mucho menos que uno grande de su país. Tienes [MAX_ROUNDS] propuestas por ventana; después se
 * cansan. Todo es determinista: la misma propuesta en el mismo día da la misma respuesta.
 */
object Negotiation {
    const val MAX_ROUNDS = 3
    /** A partir de acá el jugador (o el club) dice que sí. */
    const val YES = 100f

    internal fun windowKey(c: Career) = "${c.season}/${DtEngine.windowIndex(c)}"

    /** Las charlas de esta ventana (las de otra ventana ya no valen). */
    fun talks(c: Career): Map<String, Talk> {
        val dt = c.dt ?: return emptyMap()
        return if (dt.talksWindow == windowKey(c)) dt.talks else emptyMap()
    }

    /** La charla abierta por [m], o una nueva con lo que piden de entrada. */
    fun talk(c: Career, m: MarketPlayer): Talk = talks(c)[m.name] ?: Talk(askWage = askWage(c, m), askFee = m.price)

    // ------------------------------------------------------------ lo que piden

    /** Sueldo que pide para venir: no menos de lo que cobra hoy (más un 10 %), ni menos de lo que paga tu club a alguien así. */
    fun askWage(c: Career, m: MarketPlayer): Long {
        val from = c.clubs.firstOrNull { it.id == m.fromClubId }
        val current = if (from != null) Economy.marketWage(from, m.skill.toInt(), 0f, false) else Economy.marketWage(c.club, m.skill.toInt(), 0f, false)
        val here = Economy.marketWage(c.club, m.skill.toInt(), 0f, false)
        val stars = PlayerCards.stars(m.skill)
        val starMul = 1.0 + (stars - 3f).coerceAtLeast(0f) * .12
        return Economy.round10(maxOf(current * 1.1, here.toDouble()) * starMul)
    }

    /** Años de contrato que le gustan: los jóvenes quieren quedarse, los veteranos van año a año. */
    fun idealYears(age: Int): Int = when {
        age <= 24 -> 4
        age <= 29 -> 3
        age <= 32 -> 2
        else -> 1
    }

    // ------------------------------------------------------------ lo que no se puede ni hablar

    /** Reglas de la liga y plata del club: si algo de esto falla, no hay charla posible. */
    fun blocker(c: Career, m: MarketPlayer, p: Proposal? = null): String? {
        val dt = c.dt ?: return "Sin club."
        if (!DtEngine.windowOpen(c)) return "La ventana está cerrada."
        val rules = LeagueRulesBook.forCareer(c)
        if (dt.squad.size >= rules.squadMax) return "Plantel completo: la liga permite ${rules.squadMax} inscriptos."
        if (dt.squad.any { it.name == m.name }) return "Ya es tuyo."
        if (LeagueRulesBook.isForeign(rules, c.club, m.country) && LeagueRulesBook.foreignCount(c) >= rules.maxForeign) {
            return "Cupo de extranjeros lleno: la liga permite ${rules.maxForeign}."
        }
        if (p != null) {
            if (p.total > dt.budget) return "No alcanza el presupuesto: tienes ${Economy.fmt(dt.budget)}."
            val cap = ClubFinance.spendCap(c, c.club)
            if (dt.spentThisSeason + p.total > cap) return "Superas el tope de gasto de la temporada (${Economy.fmt(cap)})."
            val wageCap = ClubFinance.wageCap(c, c.club)
            if (LeagueRulesBook.wageBill(dt.squad) + p.wage > wageCap) return "Con ese sueldo te pasas de la masa salarial (${Economy.fmt(wageCap)} por mes)."
        }
        return null
    }

    // ------------------------------------------------------------ cuánto le interesa venir

    /** Lo que ya trae el jugador antes de ver tu propuesta: de dónde viene, quién eres, cómo está tu club. */
    fun playerFactors(c: Career, m: MarketPlayer): List<Factor> {
        val dt = c.dt ?: return emptyList()
        val my = c.club
        val from = c.clubs.firstOrNull { it.id == m.fromClubId }
        val out = ArrayList<Factor>()
        val gap = my.quality - (from?.quality ?: m.skill)
        when {
            gap >= 6f -> out += Factor("Tu club es mucho más grande que el suyo", 18f)
            gap >= 2f -> out += Factor("Tu club es un paso adelante", 9f)
            gap <= -6f -> out += Factor("Sería bajar mucho de nivel", -18f)
            gap <= -2f -> out += Factor("Su club es más grande que el tuyo", -8f)
        }
        val myCont = Geo.continentOf(my.country)
        val hisCont = Geo.continentOf(m.country)
        val big = Prestige.of(my) >= Prestige.GRANDE
        when {
            m.country.isNotEmpty() && m.country == my.country && from != null && from.country != my.country -> out += Factor("Vuelve a su país", 12f)
            m.country.isNotEmpty() && m.country == my.country -> out += Factor("Juega en su país", 4f)
            myCont.isNotEmpty() && hisCont.isNotEmpty() && myCont != hisCont && !big -> out += Factor("No conoce tu club: otro continente", -24f)
            myCont.isNotEmpty() && hisCont.isNotEmpty() && myCont != hisCont -> out += Factor("Cambiar de continente", -8f)
        }
        if (from != null) {
            val lf = Economy.leagueFactor(my) - Economy.leagueFactor(from)
            if (lf >= .3) out += Factor("Tu liga paga mucho mejor", 10f)
            else if (lf <= -.3) out += Factor("Su liga es más fuerte que la tuya", -12f)
        }
        if (c.reputation >= 40f) out += Factor("Tu nombre pesa", 10f)
        else if (c.reputation >= 15f) out += Factor("Te conocen como DT", 5f)
        else out += Factor("Nadie sabe quién eres todavía", -4f)
        val table = CareerEngine.sortedTable(c.league)
        val pos = table.indexOfFirst { it.clubId == c.clubId } + 1
        if (c.seasonDay >= 21) {
            if (pos <= 3) out += Factor("Están arriba en la tabla", 6f)
            else if (pos >= table.size - 2) out += Factor("Están en el fondo", -6f)
        }
        if (dt.fans >= 70f) out += Factor("La hinchada enamora", 4f)
        if (m.age >= 31 && myCont != hisCont && hisCont.isNotEmpty()) out += Factor("A su edad no quiere irse lejos", -6f)
        val played = c.cups.any { it.continental && !it.finished }
        if (played) out += Factor("Juegan una copa internacional", 6f)
        return out
    }

    /** Lo que suma o resta tu propuesta para el jugador. */
    fun proposalFactors(c: Career, m: MarketPlayer, t: Talk, p: Proposal): List<Factor> {
        val out = ArrayList<Factor>()
        val r = p.wage.toDouble() / t.askWage.coerceAtLeast(1L)
        val wageScore = ((r - 1.0) * 80.0).coerceIn(-45.0, 25.0).toFloat()
        out += Factor(
            when {
                r >= 1.15 -> "Un sueldo que no puede rechazar"
                r >= 1.0 -> "El sueldo que pide"
                r >= .9 -> "Un poco menos de lo que pide"
                else -> "Mucho menos de lo que pide"
            },
            wageScore,
        )
        if (p.bonus > 0) out += Factor("Prima de firma", (p.bonus.toDouble() / t.askFee.coerceAtLeast(1L) / .1 * 8.0).coerceIn(0.0, 10.0).toFloat())
        val ideal = idealYears(m.age)
        val d = abs(p.years - ideal)
        if (d > 0) out += Factor(if (p.years < ideal) "Quiere más años de contrato" else "Son demasiados años para él", -4f * d)
        val weakest = DtEngine.starters(c).filter { it.line == m.line }.minOfOrNull { it.skill }
        when (p.role) {
            RolePromise.TITULAR -> if (weakest == null || m.skill >= weakest - 1f) out += Factor("Le prometes el puesto", 12f) else out += Factor("Le prometes el puesto, pero no te cree", 3f)
            RolePromise.ROTACION -> out += Factor("Rotación: lo acepta", 4f)
            RolePromise.SUPLENTE -> out += Factor("Nadie viene para ser suplente", -10f)
        }
        return out
    }

    /** Lo que mira el club que vende: cuánto ofreces respecto de lo que pide, y si le conviene soltarlo. */
    fun clubMinRatio(c: Career, m: MarketPlayer): Double {
        val from = c.clubs.firstOrNull { it.id == m.fromClubId }
        var min = when (from?.let { Prestige.of(it) }) {
            Prestige.GIGANTE -> .97
            Prestige.GRANDE -> .93
            Prestige.MEDIANO -> .88
            else -> .84
        }
        if (m.age >= 31) min -= .08
        if (m.age <= 22) min += .04
        if (from != null && m.skill >= from.quality + 3f) min += .05
        return min.coerceIn(.7, 1.0)
    }

    private fun heat(score: Float, yes: Float): Float = ((score - yes + 40f) / 40f * YES).coerceIn(0f, YES)

    /** La temperatura en palabras. */
    fun heatLabel(h: Float): String = when {
        h >= YES -> "Acepta"
        h >= 70f -> "Caliente"
        h >= 40f -> "Tibio"
        else -> "Frío"
    }

    // ------------------------------------------------------------ la propuesta

    /** Presentas [p]. Devuelve la carrera (con la charla actualizada o el fichaje hecho) y lo que pasó. */
    fun offer(c: Career, m: MarketPlayer, p: Proposal): Pair<Career, TalkOutcome> {
        val dt = c.dt ?: return c to TalkOutcome.Blocked("Sin club.")
        blocker(c, m, p)?.let { return c to TalkOutcome.Blocked(it) }
        val t0 = talk(c, m)
        if (t0.closed) return c to TalkOutcome.WalkedAway("Ya no te atienden el teléfono en esta ventana.")
        val round = t0.round + 1
        val rng = Random(c.seed xor (c.day.toLong() * 31L) xor m.name.hashCode().toLong() xor (round * 977L))
        val from = c.clubs.firstOrNull { it.id == m.fromClubId }

        // Mesa 1: el club.
        val ratio = p.fee.toDouble() / t0.askFee.coerceAtLeast(1L)
        val minRatio = clubMinRatio(c, m) + (rng.nextDouble() - .5) * .04
        val clubScore = ((ratio - minRatio) / .3 * 40.0 + 60.0).toFloat()
        val clubYes = ratio >= minRatio
        // Mesa 2: el jugador.
        val base = 50f + playerFactors(c, m).sumOf { it.value.toDouble() }.toFloat()
        val prop = proposalFactors(c, m, t0, p)
        val total = base + prop.sumOf { it.value.toDouble() }.toFloat() + (rng.nextFloat() - .5f) * 10f
        val playerYes = total >= 62f
        val playerHeat = if (playerYes) YES else heat(total, 62f)
        val clubHeat = if (clubYes) YES else heat(clubScore, 60f)

        if (clubYes && playerYes) {
            val signed = DtEngine.sign(c, m, p) ?: return c to TalkOutcome.Blocked("No se pudo cerrar.")
            val cleared = signed.copy(dt = signed.dt!!.copy(talks = talks(signed) - m.name, talksWindow = windowKey(signed)))
            return cleared to TalkOutcome.Signed(signedText(m, from, p, rng))
        }
        // Rechazo: quién dijo que no y por qué; a veces suben la pretensión.
        val worst = prop.minByOrNull { it.value }
        val reply: String
        val hint: String
        var askWage = t0.askWage
        var askFee = t0.askFee
        if (!clubYes) {
            reply = clubReply(from, ratio, minRatio, rng)
            hint = "El club quiere más por el pase."
            if (ratio < .8 && rng.nextFloat() < .5f) askFee = Economy.round10(askFee * 1.05)
        } else {
            reply = playerReply(m, total, worst, rng)
            hint = when {
                worst != null && worst.value <= -10f -> worst.label + "."
                base < 40f -> playerFactors(c, m).minByOrNull { it.value }?.label?.plus(": solo la plata lo convence.") ?: "Hay que mejorar la oferta."
                else -> "Está cerca: un poco más de sueldo o una prima lo cierran."
            }
            if (rng.nextFloat() < .35f) askWage = Economy.round10(askWage * 1.06)
        }
        val closed = round >= MAX_ROUNDS
        val talk = Talk(round = round, playerHeat = playerHeat, clubHeat = clubHeat, reply = reply, closed = closed, askWage = askWage, askFee = askFee)
        val next = c.copy(dt = dt.copy(talks = talks(c) + (m.name to talk), talksWindow = windowKey(c)))
        if (closed) {
            val who = if (!clubYes) (from?.name ?: "El club") else m.short
            val text = "$who cortó la negociación: hasta la próxima ventana no hay nada que hablar."
            return DtNews.walkedAway(next, m, from) to TalkOutcome.WalkedAway(text)
        }
        return next to TalkOutcome.Rejected(reply, hint)
    }

    private fun clubReply(from: Club?, ratio: Double, min: Double, rng: Random): String {
        val name = from?.name ?: "El club"
        return when {
            ratio < min - .15 -> listOf("$name ni contesta: la oferta les pareció una falta de respeto.", "\"¿Eso es por el pase o por las medias?\", preguntan desde $name.").random(rng)
            ratio < min - .05 -> listOf("$name dice que está lejos. Quieren más.", "En $name se ríen: con eso no se mueve nadie.").random(rng)
            else -> listOf("$name pide un poco más y cierra.", "Casi: $name quiere ver unos dólares más sobre la mesa.").random(rng)
        }
    }

    private fun playerReply(m: MarketPlayer, total: Float, worst: Factor?, rng: Random): String {
        val agent = "El representante de ${m.short}"
        return when {
            total < 35f -> listOf("$agent corta rápido: \"Mi jugador no se mueve por eso.\"", "$agent: \"Con todo respeto, ¿dónde queda su club?\"").random(rng)
            total < 50f -> listOf("$agent escucha, anota y dice que lo van a pensar. Es un no.", "\"${m.short} tiene otras ofertas\", dicen. Falta bastante.").random(rng)
            else -> when (worst?.label) {
                "Nadie viene para ser suplente" -> "\"Suplente no\", fue lo primero que dijeron. Lo demás, casi."
                "Quiere más años de contrato" -> "Le gusta la idea, pero quiere más años de contrato."
                "Son demasiados años para él" -> "Le gusta la idea, pero no quiere atarse tanto tiempo."
                else -> listOf("Está cerca. \"Mejoren un poco el sueldo y hablamos\", dice $agent.", "${m.short} quiere venir, pero los números todavía no cierran.").random(rng)
            }
        }
    }

    private fun signedText(m: MarketPlayer, from: Club?, p: Proposal, rng: Random): String {
        val where = from?.let { " desde ${it.name}" } ?: ""
        return listOf(
            "¡Hecho! ${m.name} llega$where por ${Economy.fmt(p.fee)}: ${Economy.fmt(p.wage)} por mes y ${p.years} ${if (p.years == 1) "año" else "años"} de contrato.",
            "${m.name} dijo que sí. Pase de ${Economy.fmt(p.fee)}$where, ${p.years} ${if (p.years == 1) "temporada" else "temporadas"} y ${Economy.fmt(p.wage)} por mes.",
        ).random(rng)
    }
}
