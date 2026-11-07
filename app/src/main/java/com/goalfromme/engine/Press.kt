package com.goalfromme.engine

import com.goalfromme.ai.MatchArc
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.DiaryEntry
import com.goalfromme.model.DiaryKind
import com.goalfromme.model.overall
import kotlin.random.Random

/** Cómo suena una respuesta. Se ve antes de elegirla; lo que cuesta o rinde no. */
enum class Tone(val label: String) {
    HUMILDE("Humilde"),
    SINCERO("Sincero"),
    DIPLOMATICO("Diplomático"),
    GRACIOSO("Gracioso"),
    POLEMICO("Polémico"),
    ARROGANTE("Arrogante"),
    EVASIVO("Evasivo"),
}

/**
 * Una respuesta posible. `fame`, `morale` y `trust` son lo que pasa si sale bien; las respuestas con
 * `risk` pueden salir mal (y el temple del jugador baja esa chance).
 */
data class PressOption(
    val text: String,
    val tone: Tone,
    val fame: Float,
    val morale: Float,
    val trust: Float,
    val reply: String,
    val risk: Float = 0f,
    val backfire: String = "",
)

data class PressQuestion(
    val journalist: String,
    val outlet: String,
    val text: String,
    val options: List<PressOption>,
)

data class PressResult(
    val fame: Float,
    val morale: Float,
    val trust: Float,
    val reply: String,
    val backfired: Boolean,
)

/** Fama: ya existía como `reputation` (0..100); acá se le pone nombre y se la mueve con la prensa. */
object Fame {
    fun title(rep: Float): String = when {
        rep < 5f -> "Desconocido"
        rep < 15f -> "Promesa del barrio"
        rep < 30f -> "Nombre en la ciudad"
        rep < 50f -> "Figura de la liga"
        rep < 75f -> "Estrella nacional"
        else -> "Leyenda viva"
    }
}

object Press {
    private val JOURNALISTS = listOf(
        "Marcela Ibáñez" to "Radio Pampa",
        "Joaquín Salvatierra" to "Diario El Gráfico Local",
        "Lucía Bermúdez" to "Canal 7 Deportes",
        "Ramiro Echeverría" to "La Cancha FM",
        "Teresa Quiroga" to "Fútbol al Día",
        "Gonzalo Paz" to "El Tablón Digital",
        "Valeria Montes" to "Mundo Pelota",
        "Nicolás Arrieta" to "Sportcast",
    )

    private const val QUESTIONS = 3

    /** Las preguntas de hoy, según lo que pasó en el partido. Misma carrera y mismo día: mismas preguntas. */
    fun conference(c: Career, r: MatchReport): List<PressQuestion> {
        val rng = Random(c.seed xor (c.day.toLong() * 104729L) xor 0x9E55L)
        val opp = c.clubById(r.script.oppId).name
        val me = c.club.name
        val played = r.minutes > 0
        val won = r.myGoals > r.oppGoals
        val lost = r.myGoals < r.oppGoals

        val first = when {
            won -> win(opp, r)
            lost -> loss(opp, r)
            else -> draw(opp, r)
        }
        val pool = ArrayList<(Int) -> Pair<String, List<PressOption>>>()
        if (!played) pool += { notPlayed() }
        if (played && r.line.goals > 0) pool += { goals(r.line.goals) }
        if (played && r.motm) pool += { motm() }
        if (played && r.rating < 5.9f) pool += { badGame() }
        if (r.nemesis != null) pool += { nemesis(r.nemesis) }
        if (r.red || r.yellow) pool += { card(r.red, r.script.referee) }
        if (c.reputation >= 12f || c.player.overall >= 62) pool += { future() }
        if (c.trust < 30f && played) pool += { trustQ() }
        if (r.script.arc == MatchArc.DERBY) pool += { derby() }
        if (c.player.age <= 19) pool += { youth() }
        pool += { fans(me) }
        pool += { tactic() }
        pool += { dressingRoom() }
        pool.shuffle(rng)

        val order = listOf(first) + pool.take(QUESTIONS - 1).map { it(0) }
        val people = JOURNALISTS.shuffled(rng)
        return order.mapIndexed { i, (text, options) ->
            PressQuestion(people[i].first, people[i].second, text, options)
        }
    }

    /** Aplica una respuesta: el temple pesa en las que son arriesgadas. */
    fun resolve(c: Career, option: PressOption, rng: Random): PressResult {
        val composure = c.player.attr(Attr.COMPOSURE)
        val chance = option.risk * (1.25f - composure / 100f).coerceIn(.35f, 1.1f)
        if (option.risk > 0f && rng.nextFloat() < chance) {
            return PressResult(
                fame = -(kotlin.math.abs(option.fame) * .8f + .4f),
                morale = -3f,
                trust = -(kotlin.math.abs(option.trust) + .8f),
                reply = option.backfire.ifEmpty { "Cayó mal. Mañana lo van a recordar." },
                backfired = true,
            )
        }
        return PressResult(scaleFame(option.fame, c.reputation), option.morale, option.trust, option.reply, false)
    }

    /** Cuanto más famoso, menos mueve la aguja una buena nota. */
    private fun scaleFame(f: Float, rep: Float) = if (f > 0f) f * (1.15f - rep / 150f).coerceIn(.5f, 1.15f) else f

    fun apply(c: Career, res: PressResult, question: String): Career {
        val p = c.player
        var next = c.copy(
            reputation = (c.reputation + res.fame).coerceIn(0f, 100f),
            trust = (c.trust + res.trust).coerceIn(0f, 100f),
            player = p.copy(morale = (p.morale + res.morale).coerceIn(0f, 100f)),
        )
        next = Metrics.bump(next, Metrics.PRESS)
        if (res.backfired || res.fame >= 1f) {
            next = next.copy(
                diary = next.diary + DiaryEntry(
                    c.day,
                    if (res.backfired) "Polémica en la prensa" else "Declaraciones que se comentan",
                    res.reply,
                    DiaryKind.VIDA,
                ),
            )
        }
        return next
    }

    // ------------------------------------------------------------ preguntas

    private fun win(opp: String, r: MatchReport): Pair<String, List<PressOption>> =
        "¡Victoria ${r.myGoals}-${r.oppGoals} ante $opp! ¿Cuál fue la clave?" to listOf(
            PressOption("Fue un trabajo de todo el grupo.", Tone.HUMILDE, .3f, 2f, .6f, "\"Un jugador humilde\", titula la radio."),
            PressOption(
                "Teníamos mejores jugadores y se notó.", Tone.ARROGANTE, 1.1f, 1f, -.6f,
                "La frase se hace viral. Algunos aplauden la personalidad.",
                risk = .4f, backfire = "Los rivales lo toman como falta de respeto y el vestuario se incomoda.",
            ),
            PressOption("No sé, pregúntenle al DT. Yo solo corrí.", Tone.GRACIOSO, .6f, 1f, -.1f, "Risas en la sala. Caes simpático.", risk = .15f, backfire = "El chiste no se entendió y parece que no te importa."),
        )

    private fun loss(opp: String, r: MatchReport): Pair<String, List<PressOption>> =
        "Derrota ${r.myGoals}-${r.oppGoals} contra $opp. ¿Qué falló?" to listOf(
            PressOption("Asumo mi parte. Hay que corregir.", Tone.SINCERO, .3f, 1f, .8f, "Madurez para perder. El DT lo valora."),
            PressOption(
                "Nos condicionó el arbitraje.", Tone.POLEMICO, 1f, 2f, -1f,
                "Los hinchas te defienden en redes.",
                risk = .5f, backfire = "La liga abre un expediente y el club te pide que bajes el tono.",
            ),
            PressOption("Prefiero no hablar de eso hoy.", Tone.EVASIVO, -.3f, -1f, -.2f, "La sala queda con ganas de más."),
        )

    private fun draw(opp: String, r: MatchReport): Pair<String, List<PressOption>> =
        "Empate ${r.myGoals}-${r.oppGoals} con $opp. ¿Es un punto ganado o dos perdidos?" to listOf(
            PressOption("Dos perdidos. Teníamos para más.", Tone.SINCERO, .5f, 0f, .4f, "Ambición. Eso se escucha bien."),
            PressOption("Un punto es un punto, seguimos sumando.", Tone.DIPLOMATICO, .1f, 1f, .3f, "Respuesta prolija, sin sobresaltos."),
            PressOption(
                "Si arbitraban distinto, ganábamos.", Tone.POLEMICO, .9f, 1f, -.8f, "Titular asegurado.",
                risk = .45f, backfire = "Te acusan de buscar excusas.",
            ),
        )

    private fun goals(n: Int): Pair<String, List<PressOption>> =
        (if (n >= 2) "¡Hiciste $n goles! " else "Marcaste hoy. ") + "¿A quién se lo dedicas?" to listOf(
            PressOption("A mi familia, que siempre estuvo.", Tone.HUMILDE, .4f, 3f, .2f, "Se emociona la sala. Gran imagen."),
            PressOption(
                "A los que dudaron de mí.", Tone.POLEMICO, 1.2f, 2f, -.4f, "La frase se repite en toda la prensa.",
                risk = .35f, backfire = "Varios compañeros se sienten aludidos.",
            ),
            PressOption("Al DT, que confió en mí.", Tone.DIPLOMATICO, .2f, 1f, 1f, "El DT lo escucha y sonríe."),
        )

    private fun motm(): Pair<String, List<PressOption>> =
        "Te eligieron figura del partido. ¿Qué se siente?" to listOf(
            PressOption("Es lindo, pero lo importante es el equipo.", Tone.HUMILDE, .3f, 2f, .6f, "Un ejemplo para los chicos."),
            PressOption("Me lo vengo ganando hace rato.", Tone.ARROGANTE, 1f, 2f, -.4f, "Personalidad de crack, dicen.", risk = .3f, backfire = "Se burlan de la frase en las redes."),
            PressOption("Que me manden la camiseta a mi casa.", Tone.GRACIOSO, .6f, 2f, 0f, "Sonríe hasta el de seguridad."),
        )

    private fun badGame(): Pair<String, List<PressOption>> =
        "Hoy te vimos algo apagado. ¿Qué pasó?" to listOf(
            PressOption("No fue mi tarde. Voy a trabajar más.", Tone.SINCERO, .2f, 1f, .7f, "Honestidad que se agradece."),
            PressOption("Nadie me ayudó, me marcaron de a tres.", Tone.POLEMICO, .7f, 1f, -1.2f, "Se arma debate en los programas.", risk = .5f, backfire = "Los compañeros se lo toman muy mal."),
            PressOption("Le pasa a cualquiera, mañana sigo.", Tone.DIPLOMATICO, 0f, 1f, 0f, "Sin sangre, sin polémica."),
        )

    private fun notPlayed(): Pair<String, List<PressOption>> =
        "Hoy no sumaste minutos. ¿Cómo lo vives?" to listOf(
            PressOption("Con paciencia. Mi momento va a llegar.", Tone.HUMILDE, .3f, 1f, .8f, "Gran actitud de suplente."),
            PressOption(
                "Creo que merezco jugar más.", Tone.POLEMICO, 1f, 2f, -1.4f, "El pedido llega hasta el vestuario.",
                risk = .45f, backfire = "El DT se enoja: \"las cosas se hablan puertas adentro\".",
            ),
            PressOption("El DT sabe lo que hace.", Tone.DIPLOMATICO, 0f, 0f, .4f, "Cero ruido."),
        )

    private fun nemesis(n: String): Pair<String, List<PressOption>> =
        "$n te marcó duro toda la tarde. ¿Cómo lo viste?" to listOf(
            PressOption("Un grande. Aprendí de él.", Tone.HUMILDE, .3f, 1f, .2f, "Gesto de respeto que se comenta."),
            PressOption("Me provocó. No tiene nivel.", Tone.POLEMICO, 1f, 1f, -.4f, "El cruce sube de tono.", risk = .5f, backfire = "$n responde en redes y el club te pide cuidado."),
            PressOption("Es parte del juego, nada más.", Tone.DIPLOMATICO, .1f, 0f, .1f, "Tranquilo y profesional."),
        )

    private fun card(red: Boolean, ref: String): Pair<String, List<PressOption>> =
        (if (red) "Te echaron. " else "Viste amarilla. ") + "¿Fue justa la decisión de $ref?" to listOf(
            PressOption("Sí, llegué tarde. Fue mi error.", Tone.SINCERO, .2f, -1f, .8f, "Reconocer el error suma."),
            PressOption("Para nada. Está todo mal ahí.", Tone.POLEMICO, .9f, 1f, -1f, "Se calienta el debate arbitral.", risk = .5f, backfire = "Te multan por criticar al árbitro."),
            PressOption("Prefiero no opinar sobre los árbitros.", Tone.EVASIVO, 0f, 0f, .1f, "Quedás a salvo."),
        )

    private fun future(): Pair<String, List<PressOption>> =
        "Se habla de clubes más grandes interesados en ti. ¿Qué respondes?" to listOf(
            PressOption("Estoy feliz acá, el resto no me desvela.", Tone.HUMILDE, .2f, 1f, 1f, "La hinchada te adora."),
            PressOption("En el fútbol nunca se sabe.", Tone.DIPLOMATICO, .9f, 0f, -.6f, "Prendés fuego la prensa.", risk = .3f, backfire = "La hinchada se siente traicionada."),
            PressOption("Hablen con mi representante.", Tone.EVASIVO, .5f, 0f, -.2f, "Misterio y especulación."),
        )

    private fun trustQ(): Pair<String, List<PressOption>> =
        "¿Sientes la confianza del cuerpo técnico?" to listOf(
            PressOption("Estoy trabajando para ganármela.", Tone.HUMILDE, .2f, 1f, .8f, "Buena imagen de laburante."),
            PressOption("Con otra chance les voy a demostrar.", Tone.SINCERO, .5f, 1f, .2f, "Se te nota la ambición."),
            PressOption("No me gusta cómo me tratan.", Tone.POLEMICO, 1f, 1f, -2f, "Estalla el vestuario.", risk = .6f, backfire = "El DT te cita para hablar a solas."),
        )

    private fun derby(): Pair<String, List<PressOption>> =
        "Un clásico siempre es especial. ¿Qué significó hoy?" to listOf(
            PressOption("Es lo más lindo que me tocó vivir.", Tone.SINCERO, .5f, 3f, .2f, "Se te cae una lágrima."),
            PressOption("Para la hinchada es todo, lo sé.", Tone.DIPLOMATICO, .4f, 1f, .4f, "La hinchada se identifica."),
            PressOption("Los de enfrente ya saben cómo es.", Tone.ARROGANTE, 1f, 2f, -.2f, "Pica en el barrio.", risk = .35f, backfire = "Los rivales se ofenden y se agita el clima."),
        )

    private fun youth(): Pair<String, List<PressOption>> =
        "Eres de los más jóvenes del plantel. ¿Qué consejo le darías a un pibe que sueña con llegar?" to listOf(
            PressOption("Que no deje de entrenar nunca.", Tone.SINCERO, .3f, 2f, .3f, "Mensaje claro y bonito."),
            PressOption("Que escuche a los grandes del club.", Tone.HUMILDE, .2f, 1f, .6f, "Los veteranos lo aprecian."),
            PressOption("Que se mande y que no tenga miedo.", Tone.GRACIOSO, .5f, 2f, 0f, "Los pibes lo comparten."),
        )

    private fun fans(club: String): Pair<String, List<PressOption>> =
        "La hinchada de $club te aplaudió. ¿Qué mensaje les das?" to listOf(
            PressOption("Que sigan alentando, los necesitamos.", Tone.HUMILDE, .4f, 2f, .3f, "Tribuna emocionada."),
            PressOption("Que vengan todos el próximo partido.", Tone.GRACIOSO, .5f, 2f, .1f, "Se agotan las entradas."),
            PressOption("Todavía no vieron lo mejor de mí.", Tone.ARROGANTE, .9f, 1f, -.3f, "Alimentás las expectativas.", risk = .3f, backfire = "Te lo van a recordar cada fecha."),
        )

    private fun tactic(): Pair<String, List<PressOption>> =
        "¿Qué te pidió el DT para hoy?" to listOf(
            PressOption("Que me sacrifique para el equipo.", Tone.HUMILDE, .2f, 1f, .7f, "El DT asiente desde la tribuna."),
            PressOption("Eso queda entre nosotros.", Tone.EVASIVO, 0f, 0f, .3f, "Prolijo y reservado."),
            PressOption("Que me divierta, y eso hago.", Tone.GRACIOSO, .5f, 2f, -.1f, "Muy buena onda."),
        )

    private fun dressingRoom(): Pair<String, List<PressOption>> =
        "¿Cómo está el vestuario?" to listOf(
            PressOption("Unido. Hay un grupo hermoso.", Tone.DIPLOMATICO, .2f, 2f, .4f, "Clima sano."),
            PressOption("Hay que mejorar la convivencia.", Tone.POLEMICO, .9f, -1f, -1f, "Se arma revuelo.", risk = .5f, backfire = "Tus compañeros te dan vuelta la cara."),
            PressOption("Lo que pasa adentro, queda adentro.", Tone.EVASIVO, 0f, 0f, .3f, "Respuesta de veterano."),
        )
}
