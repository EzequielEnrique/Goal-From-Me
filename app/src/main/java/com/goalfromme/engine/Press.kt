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
        val chance = option.risk * (1.25f - composure / 100f).coerceIn(.35f, 1.1f) * Personality.backfireMult(c)
        val trustLoss = Personality.trustLossMult(c)
        if (option.risk > 0f && rng.nextFloat() < chance) {
            return PressResult(
                fame = -(kotlin.math.abs(option.fame) * .8f + .4f),
                morale = -3f,
                trust = -(kotlin.math.abs(option.trust) + .8f) * trustLoss,
                reply = option.backfire.ifEmpty { "Cayó mal. Mañana lo van a recordar." },
                backfired = true,
            )
        }
        val fame = scaleFame(option.fame, c.reputation).let { if (it > 0f) it * Personality.fameMult(c) else it }
        val trust = if (option.trust < 0f) option.trust * trustLoss else option.trust
        return PressResult(fame, option.morale, trust, option.reply, false)
    }

    /** Cuanto más famoso, menos mueve la aguja una buena nota. */
    private fun scaleFame(f: Float, rep: Float) = if (f > 0f) f * (1.15f - rep / 150f).coerceIn(.5f, 1.15f) else f

    fun apply(c: Career, res: PressResult, question: String, tone: Tone? = null): Career {
        val p = c.player
        val dt = c.dt
        val base = if (tone != null) Personality.record(c, tone) else c
        // En la historia del DT, la confianza es la de la dirigencia y el ánimo es el del vestuario.
        var next = if (c.isManager && dt != null) base.copy(
            reputation = (c.reputation + res.fame).coerceIn(0f, 100f),
            dt = dt.copy(
                boardTrust = (dt.boardTrust + res.trust).coerceIn(0f, 100f),
                squad = dt.squad.map { it.copy(morale = (it.morale + res.morale).coerceIn(0f, 100f)) },
            ),
        ) else base.copy(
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

    // ------------------------------------------------------------ la rueda de prensa del DT

    /** Las preguntas al DT después de su partido. Misma carrera y mismo día: mismas preguntas. */
    fun dtConference(c: Career, r: DtMatchReport): List<PressQuestion> {
        val rng = Random(c.seed xor (c.day.toLong() * 104729L) xor 0xD7E55L)
        val opp = c.clubById(r.script.oppId)
        val won = r.myGoals > r.oppGoals
        val lost = r.myGoals < r.oppGoals
        val first = when {
            won -> dtWin(opp.name, r)
            lost -> dtLoss(opp.name, r)
            else -> dtDraw(opp.name, r)
        }
        val pool = ArrayList<() -> Pair<String, List<PressOption>>>()
        pool += { dtTactics(r.tactics.label) }
        if (r.subsUsed > 0) pool += { dtSubs() }
        r.motm?.let { m -> pool += { dtMotm(m.substringAfterLast(' ')) } }
        if ((c.dt?.boardTrust ?: 50f) < 40f) pool += { dtBoard() }
        if (c.reputation >= 15f) pool += { dtFuture() }
        pool += { dtFans() }
        pool += { dtMarket() }
        pool += { dtReferee() }
        pool.shuffle(rng)
        val order = listOf(first) + pool.take(QUESTIONS - 1).map { it() }
        val people = JOURNALISTS.shuffled(rng)
        return order.mapIndexed { i, (text, options) -> PressQuestion(people[i].first, people[i].second, text, options) }
    }

    private fun dtWin(opp: String, r: DtMatchReport) = "¡Victoria ${r.myGoals}-${r.oppGoals} ante $opp! ¿Qué le dijo al grupo?" to listOf(
        PressOption("El mérito es de los jugadores. Yo solo acompaño.", Tone.HUMILDE, .3f, 2.5f, .6f, "\"Un DT que no se la cree\", destaca la radio."),
        PressOption("Jugamos bien, pero todavía hay errores que corregir.", Tone.SINCERO, .2f, .5f, 1f, "La dirigencia valora la autocrítica."),
        PressOption("Que vayan a festejar… pero mañana se entrena a las ocho.", Tone.GRACIOSO, .6f, 2f, .2f, "Risas en la sala. El momento se comparte en las redes."),
        PressOption("Con este equipo vamos a pelear todo. Que se preparen los demás.", Tone.ARROGANTE, 1.2f, 1f, -.5f, "Título de tapa: \"El DT va por todo\".", .3f, "Los rivales pegan el recorte en su vestuario."),
    )

    private fun dtLoss(opp: String, r: DtMatchReport) = "Derrota ${r.myGoals}-${r.oppGoals} ante $opp. ¿Qué falló?" to listOf(
        PressOption("La responsabilidad es mía. Me equivoqué en el planteo.", Tone.SINCERO, .3f, 2f, .4f, "Se valora que dé la cara."),
        PressOption("El árbitro nos perjudicó en las jugadas clave.", Tone.POLEMICO, .8f, 1f, -1.2f, "La frase recorre todos los programas.", .45f, "La liga abre un expediente. La dirigencia no está contenta."),
        PressOption("Hay jugadores que no estuvieron a la altura.", Tone.ARROGANTE, .5f, -4f, .3f, "El vestuario lee la nota con cara larga.", .3f, "Un jugador te contesta por las redes. Escándalo."),
        PressOption("Prefiero no hablar en caliente. Lo vamos a analizar.", Tone.EVASIVO, 0f, .5f, .2f, "Respuesta corta. Nadie titula nada."),
    )

    private fun dtDraw(opp: String, r: DtMatchReport) = "Empate ${r.myGoals}-${r.oppGoals} con $opp. ¿Sabe a poco?" to listOf(
        PressOption("Es un punto que vale. El rival también juega.", Tone.DIPLOMATICO, .2f, 1f, .5f, "\"Mesura en el banco\", escribe el diario."),
        PressOption("Merecimos ganar. Nos faltó contundencia.", Tone.SINCERO, .3f, 1.5f, .3f, "Los hinchas coinciden."),
        PressOption("Si nos daban el penal que no cobraron, hablábamos de otra cosa.", Tone.POLEMICO, .7f, 1f, -.8f, "El penal no cobrado es el tema de la semana.", .4f, "El árbitro te responde en un comunicado."),
        PressOption("Un empate es como bailar con tu hermana. Pero bueno, sumamos.", Tone.GRACIOSO, .6f, 1.5f, 0f, "La frase se vuelve viral.", .15f, "A tu hermana no le causó gracia. A la dirigencia tampoco."),
    )

    private fun dtTactics(label: String) = "Hoy salió con $label. ¿Por qué ese planteo?" to listOf(
        PressOption("Estudiamos al rival toda la semana: era lo que pedía el partido.", Tone.DIPLOMATICO, .3f, .5f, .8f, "\"Un DT que estudia\", destacan."),
        PressOption("Porque es el mejor sistema del mundo. Punto.", Tone.ARROGANTE, .8f, 0f, -.6f, "Los analistas discuten tu frase toda la semana.", .3f, "Te recuerdan cada partido que perdiste con ese sistema."),
        PressOption("Eso queda entre el cuerpo técnico y yo.", Tone.EVASIVO, .1f, .5f, .2f, "Nadie sacó nada en limpio."),
        PressOption("Lo dibujé en una servilleta en el desayuno y salió así.", Tone.GRACIOSO, .6f, 1.5f, -.2f, "La servilleta ya es un clásico de las redes."),
    )

    private fun dtSubs() = "¿Por qué hizo los cambios en ese momento?" to listOf(
        PressOption("Veía al equipo cansado y había que refrescarlo.", Tone.SINCERO, .2f, 1f, .5f, "Explicación clara, sin vueltas."),
        PressOption("Los que entraron se lo ganaron en la semana.", Tone.HUMILDE, .2f, 2.5f, .3f, "El banco de suplentes sonríe."),
        PressOption("Si les explico todo, el próximo rival se entera.", Tone.EVASIVO, .2f, 0f, .3f, "Los periodistas se miran entre ellos."),
    )

    private fun dtMotm(name: String) = "$name fue la figura. ¿Qué tiene de especial?" to listOf(
        PressOption("Es un ejemplo de trabajo. Se lo merece.", Tone.HUMILDE, .3f, 3f, .3f, "$name agradece en las redes."),
        PressOption("Lo descubrí yo, que conste en actas.", Tone.ARROGANTE, .7f, -1f, -.2f, "El titular es tuyo, no de $name.", .2f, "En el vestuario no cayó bien que te quedaras con el mérito."),
        PressOption("Que no se la crea: mañana entrena como todos.", Tone.GRACIOSO, .4f, 1f, .4f, "Risas. $name también se ríe."),
    )

    private fun dtBoard() = "Se dice que la dirigencia está impaciente. ¿Se siente respaldado?" to listOf(
        PressOption("Hablo todos los días con el presidente. Estamos en sintonía.", Tone.DIPLOMATICO, .2f, .5f, 1.5f, "El presidente asiente desde el palco."),
        PressOption("Mientras gane, me van a sostener. Así es el fútbol.", Tone.SINCERO, .3f, 1f, 0f, "Una verdad que nadie discute."),
        PressOption("Los dirigentes no saben de fútbol.", Tone.POLEMICO, 1.2f, 1f, -3f, "La frase abre todos los noticieros.", .5f, "El presidente lo leyó. Silencio en el club."),
        PressOption("Sobre eso no voy a contestar.", Tone.EVASIVO, 0f, 0f, .2f, "Pasan a otra pregunta."),
    )

    private fun dtFuture() = "Dicen que otros clubes preguntan por usted. ¿Se queda?" to listOf(
        PressOption("Estoy feliz acá. No pienso en otra cosa.", Tone.HUMILDE, .2f, 1.5f, 1.2f, "La hinchada lo agradece."),
        PressOption("Uno nunca sabe en el fútbol.", Tone.EVASIVO, .4f, -.5f, -.8f, "La respuesta alimenta los rumores.", .2f, "La dirigencia empieza a buscar reemplazante, por las dudas."),
        PressOption("Si llaman los grandes, habrá que escuchar.", Tone.ARROGANTE, 1f, -1.5f, -1.5f, "Los grandes tomaron nota.", .25f, "En el club se sienten usados."),
        PressOption("A mí me llaman hasta para el fútbol de los jueves.", Tone.GRACIOSO, .6f, 1f, .2f, "Carcajadas en la sala."),
    )

    private fun dtFans() = "¿Qué le dice a la hinchada?" to listOf(
        PressOption("Gracias. Sin ellos no somos nada.", Tone.HUMILDE, .4f, 2f, .4f, "Aplausos en las redes del club."),
        PressOption("Que confíen: esto recién empieza.", Tone.SINCERO, .3f, 1f, .5f, "Ilusión en la tribuna."),
        PressOption("Que vengan más a la cancha, que hay lugar.", Tone.GRACIOSO, .5f, 1f, .1f, "Algunos se ríen, otros no tanto.", .15f, "La hinchada no entendió el chiste."),
        PressOption("Que se acostumbren a ganar conmigo.", Tone.ARROGANTE, .9f, .5f, -.4f, "La frase se canta en la tribuna… por ahora.", .25f, "Te la van a recordar en la primera derrota."),
    )

    private fun dtMarket() = "¿Se viene algún refuerzo?" to listOf(
        PressOption("Estamos trabajando, pero no voy a dar nombres.", Tone.EVASIVO, .2f, .5f, .5f, "Misterio total."),
        PressOption("Le pedí tres al presidente. Veremos cuántos llegan.", Tone.POLEMICO, .6f, .5f, -1f, "La presión pasa al escritorio del presidente.", .3f, "El presidente no quiere que se negocie en público."),
        PressOption("Estoy conforme con el plantel que tengo.", Tone.DIPLOMATICO, .2f, 2.5f, .6f, "El vestuario se siente respaldado."),
        PressOption("Si viene un crack, le hacemos lugar.", Tone.GRACIOSO, .7f, 1f, 0f, "Las redes ya arman la lista de deseos."),
    )

    private fun dtReferee() = "¿Cómo vio el arbitraje?" to listOf(
        PressOption("No hablo de árbitros. Hablo de mi equipo.", Tone.DIPLOMATICO, .3f, .5f, .7f, "Respuesta de manual."),
        PressOption("Fue un escándalo, y lo saben todos.", Tone.POLEMICO, 1f, 1.5f, -1f, "El vestuario te banca.", .45f, "La liga te multa por tus declaraciones. La dirigencia, furiosa."),
        PressOption("Lo vi bien. ¿Usted lo vio mal?", Tone.GRACIOSO, .5f, .5f, .1f, "El periodista no sabe qué contestar."),
    )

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
