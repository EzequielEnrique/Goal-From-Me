package com.goalfromme.engine

import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.LifeEcho
import com.goalfromme.model.PendingEvent
import kotlin.random.Random

/**
 * La vida fuera de la cancha: decisiones personales (familia, amigos, plata, redes, salud) cuyas consecuencias no se
 * cuentan. Después de elegir solo se lee una frase neutra; lo que cambia llega días más tarde y en silencio (el ánimo, la
 * confianza del DT, la hinchada, el vestuario) o cuando otros clubes deciden si te llaman ([pull], [reach]).
 *
 * Cada efecto tiene una clave (ver [apply]), cuánto mueve y con qué probabilidad pasa. Todo sale de la semilla de la
 * carrera y del día, como el resto del juego.
 */
object LifeEvents {
    /** Probabilidad, cada día sin otro evento, de que aparezca uno de estos. */
    const val DAILY_CHANCE = .05f
    const val PREFIX = "life_"

    /** Un efecto oculto. [chance] < 1: puede pasar o no (se sortea al elegir). */
    class Fx(val key: String, val amount: Float, val chance: Float = 1f)

    class Choice(val label: String, val effects: List<Fx>)

    class Def(
        val id: String,
        val mode: CareerMode,
        val title: (Career) -> String,
        val text: (Career) -> String,
        val a: Choice,
        val b: Choice,
    )

    // Claves de los efectos. Las del jugador y las del DT se aplican distinto (ver [apply]).
    const val MORALE = "MORALE"
    const val ENERGY = "ENERGY"
    const val FORM = "FORM"
    const val TRUST = "TRUST"
    const val REP = "REP"
    /** En sueldos mensuales: -0,5 es medio sueldo menos. */
    const val MONEY = "MONEY"
    const val IMAGE = "IMAGE"
    const val INJURY = "INJURY"
    const val FANS = "FANS"
    const val BOARD = "BOARD"
    const val COHESION = "COHESION"

    private fun fx(key: String, amount: Float, chance: Float = 1f) = Fx(key, amount, chance)
    private fun pick(label: String, vararg e: Fx) = Choice(label, e.toList())

    private val P = CareerMode.JUGADOR
    private val D = CareerMode.DT

    val ALL: List<Def> = listOf(
        // ------------------------------------------------ la vida del jugador
        Def("${PREFIX}ex", P, { "Te escribe tu ex" }, { "Quiere verte para hablar. Justo en la semana del partido." },
            pick("Nos vemos", fx(MORALE, 9f, .5f), fx(MORALE, -10f, .5f), fx(FORM, -4f)),
            pick("Mejor no", fx(MORALE, -3f), fx(FORM, 3f))),
        Def("${PREFIX}night", P, { "Amigos de la infancia" }, { "Están de paso por la ciudad y quieren salir hasta tarde." },
            pick("Salgo con ellos", fx(MORALE, 7f), fx(ENERGY, -15f), fx(IMAGE, -4f), fx(TRUST, -2f, .3f)),
            pick("Me quedo en casa", fx(MORALE, -2f), fx(IMAGE, 1f))),
        Def("${PREFIX}cousin", P, { "Tu primo pide plata" }, { "Quiere abrir un kiosco en el barrio y te pide un préstamo." },
            pick("Le presto", fx(MONEY, -.5f), fx(MONEY, .8f, .4f), fx(MORALE, 3f)),
            pick("No puedo", fx(MORALE, -3f))),
        Def("${PREFIX}charity", P, { "Una fundación te llama" }, { "Te piden ser la cara de una campaña para un hospital de niños." },
            pick("Acepto", fx(IMAGE, 5f), fx(REP, 1f), fx(ENERGY, -5f)),
            pick("No tengo tiempo", fx(IMAGE, -1f))),
        Def("${PREFIX}social", P, { "Pelea en las redes" }, { "Un hincha rival te insulta en las redes. Todos esperan tu respuesta." },
            pick("Le contesto", fx(REP, 1.5f), fx(IMAGE, -5f), fx(TRUST, -3f, .3f)),
            pick("Lo ignoro", fx(IMAGE, 2f), fx(MORALE, -1f))),
        Def("${PREFIX}school", P, { "Terminar los estudios" }, { "Te ofrecen clases de noche para terminar el secundario." },
            pick("Me anoto", fx(Attr.COMPOSURE.name, .3f), fx(ENERGY, -8f), fx(IMAGE, 3f)),
            pick("Ahora no", fx(MORALE, 1f))),
        Def("${PREFIX}flat", P, { "Un departamento nuevo" }, { "Encontraste uno precioso, pero queda lejos del club." },
            pick("Me mudo", fx(MORALE, 5f), fx(ENERGY, -6f), fx(MONEY, -.3f)),
            pick("Me quedo donde estoy", fx(FORM, 2f))),
        Def("${PREFIX}agent", P, { "Un representante te busca" }, { "Promete llevarte a un club grande. A cambio pide exclusividad." },
            pick("Firmo con él", fx(IMAGE, 5f, .5f), fx(REP, 2f, .5f), fx(IMAGE, -4f, .5f), fx(MONEY, -.3f, .5f)),
            pick("Sigo solo", fx(TRUST, .5f))),
        Def("${PREFIX}dog", P, { "Un perro en la puerta" }, { "Un perro callejero te sigue hasta tu casa y no se quiere ir." },
            pick("Lo adopto", fx(MORALE, 6f), fx(ENERGY, -3f)),
            pick("Lo llevo a un refugio", fx(MORALE, -1f), fx(IMAGE, 1f))),
        Def("${PREFIX}tattoo", P, { "Un tatuaje" }, { c -> "Tienes ganas de tatuarte el escudo de ${c.club.name}." },
            pick("Me lo hago", fx(TRUST, 1.5f), fx(IMAGE, -2f), fx(INJURY, 3f, .15f)),
            pick("Mejor no", fx(IMAGE, .5f))),
        Def("${PREFIX}mother", P, { "El cumpleaños de tu mamá" }, { "Es el sábado y queda lejos. El club pidió que nadie viaje." },
            pick("Viajo igual", fx(MORALE, 10f), fx(TRUST, -2f), fx(ENERGY, -10f)),
            pick("Le mando un regalo", fx(MORALE, -4f), fx(TRUST, 1f))),
        Def("${PREFIX}bet", P, { "Una apuesta entre amigos" }, { "Te proponen apostar plata a partidos de otra liga. \"Es un juego\", dicen." },
            pick("Apuesto", fx(MONEY, .4f, .5f), fx(MONEY, -.5f, .5f), fx(IMAGE, -6f)),
            pick("Paso", fx(IMAGE, 1f))),
        Def("${PREFIX}tv", P, { "Un programa de televisión" }, { "Te invitan a bailar en un programa de los sábados a la noche." },
            pick("Voy", fx(REP, 2f), fx(IMAGE, -2f), fx(ENERGY, -10f), fx(TRUST, -1f)),
            pick("No es lo mío", fx(TRUST, .5f))),
        Def("${PREFIX}food", P, { "Una nutricionista" }, { "Un compañero te recomienda su nutricionista. No es barata." },
            pick("La contrato", fx(MONEY, -.4f), fx(Attr.PHYSICAL.name, .3f), fx(FORM, 3f), fx(ENERGY, 5f)),
            pick("Como como siempre", fx(MORALE, 1f))),
        Def("${PREFIX}couple", P, { "Tu pareja consiguió trabajo" }, { "Es en otra ciudad. Te pregunta qué opinas." },
            pick("Que lo acepte", fx(MORALE, -6f), fx(IMAGE, 2f), fx(MORALE, 6f, .5f)),
            pick("Le pido que se quede", fx(MORALE, 3f), fx(FORM, -3f, .5f))),

        // ------------------------------------------------ la vida del DT
        Def("${PREFIX}dt_family", D, { "Tu familia te extraña" }, { "Hace semanas que no pasas un domingo en casa." },
            pick("Me tomo el fin de semana", fx(BOARD, -2f), fx(COHESION, -1f), fx(MORALE, 3f)),
            pick("El club primero", fx(BOARD, 2f), fx(MORALE, -2f))),
        Def("${PREFIX}dt_book", D, { "Te ofrecen escribir un libro" }, { "Una editorial quiere tus memorias del fútbol." },
            pick("Lo escribo", fx(REP, 2f), fx(IMAGE, 2f), fx(COHESION, -2f)),
            pick("Todavía no", fx(BOARD, .5f))),
        Def("${PREFIX}dt_dinner", D, { "Cena con un dirigente rival" }, { "Te invita a cenar \"para charlar de fútbol\". Seguro alguien les saca una foto." },
            pick("Voy", fx(IMAGE, 5f), fx(BOARD, -4f), fx(FANS, -3f, .5f)),
            pick("Le digo que no", fx(BOARD, 1.5f))),
        Def("${PREFIX}dt_course", D, { "Un curso en Europa" }, { "Una semana en un club grande de Europa, viendo entrenamientos. Lo pagas tú." },
            pick("Me anoto", fx(MONEY, -.6f), fx(COHESION, 4f), fx(REP, 1f)),
            pick("Me quedo", fx(BOARD, 1f))),
        Def("${PREFIX}dt_tv", D, { "Panelista de televisión" }, { "Te ofrecen opinar de fútbol en un programa los lunes." },
            pick("Acepto", fx(REP, 2f), fx(MONEY, .3f), fx(FANS, -2f), fx(BOARD, -1.5f)),
            pick("No me interesa", fx(BOARD, 1f))),
        Def("${PREFIX}dt_doctor", D, { "El médico te pide calma" }, { "Duermes poco y la presión se nota. Te sugiere bajar un cambio." },
            pick("Bajo un cambio", fx(COHESION, -2f), fx(MORALE, 4f)),
            pick("Sigo a fondo", fx(BOARD, 1f), fx(COHESION, -5f, .3f), fx(IMAGE, -2f, .3f))),
        Def("${PREFIX}dt_photo", D, { "Una foto que da que hablar" }, { "Te sacaron una foto en un recital con la camiseta de otro club." },
            pick("Pido disculpas", fx(FANS, 1f), fx(IMAGE, -1f)),
            pick("No tengo nada que explicar", fx(FANS, -4f), fx(REP, 1f), fx(IMAGE, 2f))),
        Def("${PREFIX}dt_charity", D, { "Un partido benéfico" }, { "Te piden llevar al plantel a un partido a beneficio el día libre." },
            pick("Vamos todos", fx(FANS, 3f), fx(IMAGE, 3f), fx(ENERGY, -5f), fx(COHESION, 2f)),
            pick("Necesitan descansar", fx(FANS, -1f))),
        Def("${PREFIX}dt_son", D, { "Tu hijo juega en el rival" }, { "Lo ficharon en las inferiores del clásico rival. Este sábado juega." },
            pick("Voy a verlo", fx(FANS, -3f), fx(MORALE, 3f)),
            pick("Lo veo por video", fx(FANS, 1f), fx(MORALE, -1f))),
        Def("${PREFIX}dt_old_club", D, { "Te llama tu viejo club" }, { "Quieren que vuelvas \"algún día\". Te piden una respuesta, aunque sea de palabra." },
            pick("Algún día vuelvo", fx(IMAGE, 3f), fx(BOARD, -3f, .5f)),
            pick("Acá estoy bien", fx(BOARD, 2f), fx(IMAGE, -1f))),
    )

    private val byId = ALL.associateBy { it.id }

    fun owns(id: String) = id.startsWith(PREFIX)

    /** Las frases que se leen después de elegir: nunca cuentan qué va a pasar. */
    private val AFTER = listOf(
        "Hecho. Ya se verá.",
        "La decisión está tomada.",
        "Sigues con lo tuyo.",
        "Nadie sabe cómo termina esto. Tú tampoco.",
        "El tiempo dirá.",
        "Lo pensaste bien. O eso crees.",
    )

    /** Un evento de vida para hoy, sin repetir los últimos. */
    fun roll(c: Career, r: Random): PendingEvent? {
        val pool = ALL.filter { it.mode == c.mode && it.id !in c.life.recent }
        if (pool.isEmpty()) return null
        val d = pool[r.nextInt(pool.size)]
        return PendingEvent(d.id, d.title(c), d.text(c), d.a.label, d.b.label)
    }

    /**
     * Se eligió una opción: los efectos se sortean ahora y quedan anotados para dentro de unos días (la imagen ante otros
     * clubes cambia ya, pero no se ve). Devuelve una frase que no dice nada de lo que va a pasar.
     */
    fun resolve(c: Career, optionA: Boolean): Pair<Career, String> {
        val e = c.pendingEvent ?: return c to ""
        val d = byId[e.id] ?: return c.copy(pendingEvent = null) to ""
        val r = CareerEngine.dayRng(c, 0x11FEL xor e.id.hashCode().toLong())
        // La frase se sortea antes que nada: sale la misma elijas lo que elijas.
        val said = AFTER[r.nextInt(AFTER.size)]
        val choice = if (optionA) d.a else d.b
        var image = c.life.image
        val echoes = c.life.echoes.toMutableList()
        for (f in choice.effects) {
            if (f.chance < 1f && r.nextFloat() >= f.chance) continue
            if (f.key == IMAGE) image += f.amount
            else echoes += LifeEcho(c.day + 2 + r.nextInt(16), f.key, f.amount)
        }
        val life = c.life.copy(
            image = image.coerceIn(-30f, 30f),
            echoes = echoes,
            recent = (c.life.recent + d.id).takeLast(8),
        )
        return c.copy(life = life, pendingEvent = null) to said
    }

    /** Llega el día de lo que estaba anotado: se aplica sin avisar. */
    fun tick(c: Career): Career {
        if (c.life.echoes.none { it.day <= c.day }) return c
        val (due, later) = c.life.echoes.partition { it.day <= c.day }
        var next = c.copy(life = c.life.copy(echoes = later))
        for (e in due) next = apply(next, e.key, e.amount)
        return next
    }

    internal fun apply(c: Career, key: String, v: Float): Career {
        val dt = c.dt
        val wage = c.contract.monthlyWage
        return when (key) {
            REP -> c.copy(reputation = (c.reputation + v).coerceIn(0f, 100f))
            MONEY -> c.copy(money = (c.money + (wage * v).toLong()).coerceAtLeast(0L))
            IMAGE -> c.copy(life = c.life.copy(image = (c.life.image + v).coerceIn(-30f, 30f)))
            else -> if (dt != null) when (key) {
                FANS -> c.copy(dt = dt.copy(fans = (dt.fans + v).coerceIn(0f, 100f)))
                BOARD, TRUST -> c.copy(dt = dt.copy(boardTrust = (dt.boardTrust + v).coerceIn(0f, 100f)))
                COHESION -> c.copy(dt = dt.copy(cohesion = (dt.cohesion + v).coerceIn(0f, 100f)))
                MORALE -> c.copy(dt = dt.copy(squad = dt.squad.map { it.copy(morale = (it.morale + v * .6f).coerceIn(0f, 100f)) }))
                ENERGY -> c.copy(dt = dt.copy(squad = dt.squad.map { it.copy(energy = (it.energy + v).coerceIn(0f, 100f)) }))
                else -> c
            } else {
                val p = c.player
                when (key) {
                    MORALE -> c.copy(player = p.copy(morale = (p.morale + v).coerceIn(0f, 100f)))
                    ENERGY -> c.copy(player = p.copy(energy = (p.energy + v).coerceIn(0f, 100f)))
                    FORM -> c.copy(player = p.copy(form = (p.form + v).coerceIn(10f, 100f)))
                    TRUST -> c.copy(trust = (c.trust + v).coerceIn(0f, 100f))
                    INJURY -> c.copy(player = p.copy(injuryDays = maxOf(p.injuryDays, v.toInt())))
                    else -> Attr.entries.firstOrNull { it.name == key }
                        ?.let { a -> c.copy(player = p.copy(attrs = p.attrs + (a to (p.attr(a) + v).coerceIn(1f, 99f)))) } ?: c
                }
            }
        }
    }

    /** Cuánto suma (o resta) tu fama fuera de la cancha cuando otros clubes deciden si te ofrecen algo (en puntos de media). */
    fun pull(c: Career): Float = c.life.image / 6f

    /** Lo mismo para el DT: cuánto más arriba (o abajo) llegan los clubes que te llaman. */
    fun reach(c: Career): Float = c.life.image * .6f
}
