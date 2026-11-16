package com.goalfromme.ai

import com.goalfromme.model.Attr
import com.goalfromme.scene.SceneOutcome
import com.goalfromme.scene.SceneType
import kotlin.random.Random

/**
 * Relator generativo: arma frases combinando piezas según el contexto de la jugada.
 * Corre en el teléfono, sin internet ni costos.
 */
object Narrator {
    private val recent = ArrayDeque<String>()

    /**
     * Elige una frase evitando las últimas usadas; compara sin nombres propios.
     *
     * Siempre gasta UN solo número aleatorio, se haya repetido la frase o no. Antes volvía a sortear con el mismo generador
     * que decide la jugada, y como la memoria de frases ([recent]) es global, el resultado de una jugada (¿gol o atajada?)
     * dependía de lo que se había narrado antes: la misma jugada no daba lo mismo dos veces. Ahora, si la frase sorteada se
     * repitió, se pasa a la siguiente de la lista que no se haya usado.
     */
    private fun Random.of(vararg options: String): String {
        val first = nextInt(options.size)
        var pick = options[first]
        for (k in 0 until options.size) {
            val candidate = options[(first + k) % options.size]
            if (shape(candidate) !in recent) {
                pick = candidate
                break
            }
        }
        recent.addLast(shape(pick))
        if (recent.size > 40) recent.removeFirst()
        return pick
    }

    private fun shape(line: String) = line.split(' ').filter { w -> w.firstOrNull()?.isUpperCase() != true }.joinToString(" ")

    // ---------------- durante la jugada

    fun running(r: Random, me: String) = r.of(
        "$me se queda solo y arranca.", "¡$me a espaldas de la defensa!", "Campo abierto para $me.",
        "$me le gana la espalda a todos.", "Nadie lo agarra a $me.",
    )

    fun mateFeeds(r: Random, mate: String, me: String) = r.of(
        "$mate levanta la cabeza y busca a $me.", "$mate la abre para $me.", "Viene el pase de $mate...",
        "$mate ve llegar a $me.", "$mate se la deja servida a $me.",
    )

    fun oneTwoStart(r: Random, me: String, mate: String) = r.of(
        "$me toca con $mate y sigue de largo.", "Pared entre $me y $mate.", "$me se apoya en $mate y pica al vacío.",
    )

    fun liftsHead(r: Random, me: String) = r.of(
        "$me levanta la cabeza. Hay dos corriendo.", "$me pisa la pelota y mira.", "$me busca el pase que nadie ve.",
        "Todos piden. $me elige.",
    )

    fun onTheWing(r: Random, me: String) = r.of(
        "$me se va por la banda.", "$me pegado a la raya, a toda velocidad.", "$me encara hacia el fondo.",
        "La pide $me por afuera y arranca.",
    )

    fun faceUp(r: Random, me: String, def: String) = r.of(
        "$me frente a $def. Mano a mano en la banda.", "$def lo espera. $me lo encara.", "$me amaga una vez. $def no se come ninguna.",
        "Queda $me contra $def. Nadie más.",
    )

    fun penaltySetup(r: Random, me: String, keeper: String) = r.of(
        "$me acomoda la pelota. $keeper salta sobre la línea.", "Silencio raro. $me contra $keeper, once metros.",
        "$me respira hondo y mira a $keeper.", "Se la entregan a $me. Nadie más la quiso.",
    )

    fun freeKickSetup(r: Random, me: String) = r.of(
        "$me se para frente a la barrera.", "$me mide la distancia. La barrera se acomoda.",
        "Pelota quieta. Se hace cargo $me.", "$me la besa, la apoya y da dos pasos atrás.",
    )

    fun cornerUp(r: Random, me: String) = r.of(
        "Córner. $me se desmarca entre empujones.", "Sube $me al área. Viene el centro.",
        "$me pelea el lugar. Va el tiro de esquina.",
    )

    fun cornerTaker(r: Random, me: String, tgt: String) = r.of(
        "$me acomoda la pelota en el banderín. $tgt pide en el segundo palo.", "Córner. Lo va a patear $me; $tgt se suelta de la marca.",
        "$me levanta la mano: va el centro a la cabeza de $tgt.",
    )

    fun volleySetup(r: Random, me: String, rival: String) = r.of(
        "Centro al área y $rival la saca como puede…", "Rechazo corto de $rival. La pelota sube y $me la espera.",
        "$rival despeja mordido. Cae en la puerta del área, donde está $me.",
    )

    fun explainCornerCleared(r: Random, v: Int, rival: String) = r.of(
        "Pase $v: el centro no cayó donde lo esperaba tu compañero y $rival la sacó.", "Con Pase $v el córner salió corto: $rival llegó primero.",
    )

    fun explainVolleyLate(r: Random, v: Int) = "Velocidad $v: no llegaste a acomodarte para la volea."

    fun nearMiss(r: Random) = r.of("¡UUUH! ¡Por centímetros!", "¡Se fue rozando el palo!", "La tribuna se agarra la cabeza. ¡Casi!", "¡Pasó besando el poste!")

    fun cornerAgainst(r: Random, me: String, tgt: String) = r.of(
        "Córner en contra. A $me le toca $tgt.", "$me se agarra con $tgt en el área.", "Peligro arriba. $me no se despega de $tgt.",
    )

    fun counterAgainst(r: Random, c: String, me: String) = r.of(
        "¡$c se escapa! Sólo queda $me.", "Contra rival. $c de frente y $me corriendo de atrás.",
        "Pierden la pelota arriba y $c sale disparado. $me va a buscarlo.", "$c tiene todo el campo. $me se lanza a cerrar.",
    )

    fun beatsMan(r: Random, me: String, rival: String) = r.of(
        "¡$me se lo saca de encima a $rival!", "¡Qué amague de $me! $rival queda atrás.", "$rival se tira y $me lo pasa.",
        "¡Pelota entre las piernas de $rival!",
    )

    fun beatenDefender(r: Random, c: String, me: String) = r.of(
        "$c amaga y $me se pasa de largo.", "$me se tiró antes de tiempo. $c sigue.", "$c lo deja sentado a $me.",
    )

    fun shoots(r: Random, me: String) = r.of("¡Remata $me!", "¡Le pega $me!", "$me saca el remate...", "¡$me, de primera!", "¡Va $me al arco!")

    fun rivalShoots(r: Random, x: String) = r.of("¡Remata $x!", "$x le pega...", "¡Peligro, $x!", "$x saca el zurdazo...")

    fun mateShoots(r: Random, x: String) = r.of("¡Le queda a $x!", "¡$x remata!", "$x define...", "¡Ahí va $x!")

    fun outcomeLine(r: Random, o: SceneOutcome, me: String, keeper: String, mate: String?, rival: String): String = when (o) {
        SceneOutcome.GOAL -> me.uppercase().let { n -> r.of("¡GOOOL DE $n!", "¡ADENTRO! ¡$n!", "¡$n LA MANDÓ A GUARDAR!", "¡SE ROMPE EL ARCO! ¡$n!", "¡GOL, GOL, GOL DE $n!") }
        SceneOutcome.ASSIST -> r.of("¡GOL DE $mate! Y qué pase de $me.", "¡$mate la empuja! La jugada es toda de $me.", "$me la puso, $mate la mandó adentro.")
        SceneOutcome.SAVED -> r.of("¡Se queda con todo $keeper!", "¡Atajadón de $keeper!", "$keeper vuela y la saca.", "Bien parado $keeper, la contiene.")
        SceneOutcome.MISSED -> r.of("Se va afuera.", "La tribuna ya gritaba, pero no.", "Sin dirección. Se va.", "Ancha. Se agarra la cabeza $me.", "A las nubes.")
        SceneOutcome.POST -> r.of("¡EL PALO! ¡No lo puedo creer!", "¡Pegó en el palo y salió!", "¡Madera! Por centímetros.")
        SceneOutcome.BLOCKED -> r.of("La cruzó un defensor.", "Rebota en la defensa.", "No pasó ni la primera línea.")
        SceneOutcome.TACKLED -> r.of("Se la quitan limpio a $me.", "$me la pierde en el intento.", "Bien el defensor, le roba la pelota.")
        SceneOutcome.INTERCEPTED -> r.of("El pase no llega. Cortado.", "Le leyeron el pase a $me.", "Anticipa la defensa de $rival.")
        SceneOutcome.BAD_PASS -> r.of("El pase se va largo. Nadie llega.", "$me la toca mal y se pierde.", "Demasiada fuerza: la pelota sale.")
        SceneOutcome.LOST_DUEL -> r.of("Saltó bien, pero saltó solo el otro.", "Gana la marca por arriba.", "$me no llega a conectar.")
        SceneOutcome.MATE_MISSED -> r.of("Tenía el gol en el pie y no pudo.", "El pase era de gol. La definición, no.", "Se perdió una clarísima tras el pase de $me.")
        SceneOutcome.FOUL_WON -> r.of("¡Falta! $me se levanta pidiendo tarjeta.", "El árbitro la vio. Falta a favor.", "No lo pudieron parar de otra manera.")
        SceneOutcome.WON_BALL -> r.of("¡CIERRE de $me! ¡Lo salva!", "¡Enorme $me! Le saca la pelota limpia.", "¡$me se tira al piso y la gana!", "$me corta todo. Aplausos.")
        SceneOutcome.CLEARED -> r.of("¡$me la saca de cabeza!", "Arriba manda $me.", "Despeje de $me a la tribuna.", "$me salta más alto que nadie.")
        SceneOutcome.KEEPER_RESCUE -> r.of("¡La salva $keeper!", "$keeper evita el desastre.", "Tu arquero aparece a tiempo.")
        SceneOutcome.RIVAL_MISSED -> r.of("Falla el rival. Se salvan.", "Se fue por poco. Respiran todos.", "Sin puntería, por suerte.")
        SceneOutcome.CONCEDED -> r.of("Gol de $rival. Silencio en la defensa.", "Adentro. No llegó nadie.", "Le pegan y entra. Golpe duro.")
        SceneOutcome.FOUL_COMMITTED -> r.of("Falta de $me. Silbato.", "Se pasó de fuerza $me.", "Llegó tarde $me. El árbitro para todo.")
    }

    // ---------------- por qué pasó: siempre ata el resultado a una estadística

    fun explainGoal(r: Random, v: Int, type: SceneType, keeper: String) = when {
        type == SceneType.PENALTY -> "Definición $v y cabeza fría contra $keeper."
        type == SceneType.FREE_KICK -> "Definición $v: pasó la barrera y buscó el ángulo."
        v >= 70 -> r.of("Definición $v: buscó el ángulo y lo encontró.", "Definición $v. Con ese pie, esas no se perdonan.")
        else -> r.of("Definición $v: no fue perfecta, pero $keeper no llegó.", "Definición $v. Esta vez salió justo por donde tenía que salir.")
    }

    fun explainSaved(r: Random, v: Int, keeper: String, keeperSkill: Int) = r.of(
        "Definición $v contra un arquero de nivel $keeperSkill: le faltó esquinarla más.",
        "Tu Definición ($v) la dejó al alcance de $keeper (nivel $keeperSkill).",
    )

    fun explainMiss(r: Random, v: Int, detail: String, composure: Int, tension: Float): String {
        val where = if (detail.isNotEmpty()) "Se fue a $detail. " else ""
        return if (tension > .6f && composure < 60) "${where}Temple $composure: en un momento así, pesó."
        else "${where}Definición $v: a este nivel, todavía falta precisión."
    }

    fun explainPost(r: Random, v: Int) = r.of("Definición $v: un poquito más y era gol.", "Con Definición $v apuntó perfecto, casi demasiado.")

    fun explainPassCut(r: Random, v: Int, rival: String) = r.of(
        "Pase $v: le faltó velocidad y $rival lo vio venir.", "Con Pase $v no alcanzó para superar a $rival.",
    )

    fun explainDuel(r: Random, v: Int, rival: String) = "Físico $v: $rival fue más fuerte en el salto."

    fun explainClear(r: Random, v: Int, rival: String) = "Físico $v: le ganaste en el aire a $rival."

    fun explainTackled(r: Random, v: Int, rival: String) = r.of(
        "Regate $v: $rival te leyó el amague.", "Con Regate $v, la pelota se te fue un metro de más y $rival no perdonó.",
    )

    fun explainAssist(r: Random, v: Int, mate: String) = "Pase $v: se la dejaste a $mate justo donde la quería."

    fun explainMateMiss(r: Random, v: Int, mate: String) = "Pase $v: lo hiciste bien. Falló $mate. Sumas igual en tu nota."

    fun explainConceded(r: Random, v: Int, a: Attr, shooter: String) = if (a == Attr.PACE) {
        "Velocidad $v: no llegaste a alcanzar a $shooter."
    } else {
        "Marca $v: $shooter te ganó el duelo y definió."
    }

    fun explainTackleWon(r: Random, v: Int, rival: String) = "Marca $v: leíste el amague de $rival y entraste a tiempo."

    // ---------------- presentación de cada escenario

    fun sceneIntro(
        r: Random,
        type: SceneType,
        me: String,
        weather: String,
        trailing: Boolean,
        late: Boolean,
        nemesis: String?,
    ): String {
        val base = when (type) {
            SceneType.BREAKAWAY -> r.of("Pelotazo largo. La defensa quedó mal parada.", "Error en la salida rival. Se abre el campo.", "Rebote afortunado y hay espacio por delante.")
            SceneType.EDGE_SHOT -> r.of("La pelota da vueltas en la puerta del área.", "El rival se encierra. Hay que probar de afuera.", "Rebote largo en la medialuna.")
            SceneType.ONE_TWO -> r.of("Triangulación por el medio.", "Se juntan dos por adentro.", "Toque corto, toque corto, y aparece el hueco.")
            SceneType.THROUGH_BALL -> r.of("Recuperan en el medio y sale rápido.", "Se abren los delanteros. Hay un pasillo.", "Tres corren, uno piensa.")
            SceneType.CUTBACK -> r.of("Se abre la cancha por la banda.", "Llega el pase al costado con metros por recorrer.", "Cambio de frente y queda un mano a mano en la banda.")
            SceneType.TAP_IN -> r.of("Desborde por la banda contraria.", "El centro viene atrás, al área.", "Todo el mundo mira la pelota. Menos uno.")
            SceneType.DRIBBLE_DUEL -> r.of("Le queda el mano a mano que estaba esperando.", "Lo dejan solo contra su marca.", "Se abre el espacio justo para encarar.")
            SceneType.FREE_KICK -> r.of("Falta peligrosa en la puerta del área.", "El árbitro marca el lugar. Se arma la barrera.", "Hay pelota parada y no hay dudas de quién la patea.")
            SceneType.PENALTY -> r.of("¡Penal! El árbitro señala el punto.", "La protesta rival no sirve de nada: penal.", "El VAR no existe en esta liga. Penal igual.")
            SceneType.CORNER_HEADER -> r.of("Córner a favor. Suben los grandotes.", "Empujones en el área chica.", "Se viene el centro al corazón del área.")
            SceneType.RECOVERY -> r.of("Pérdida en mitad de cancha. Se viene la contra.", "El equipo quedó largo. Peligro.", "Sale rápido el rival. Pocos atrás.")
            SceneType.CORNER_KICK -> r.of("Córner a favor y la pelota es tuya.", "Tiro de esquina. Te toca ponerla en el área.", "Los grandotes suben. El centro lo pones tú.")
            SceneType.VOLLEY -> r.of("Centro al área y rechazo corto.", "La pelota queda viva en el aire.", "Un despeje que sale mordido.")
            SceneType.AERIAL_DEFENSE -> r.of("Córner en contra. Todos al área.", "Pelota parada del rival. Hay que ganar arriba.", "Viene el centro al área propia.")
        }
        val extra = when {
            nemesis != null && r.nextFloat() < .7f -> r.of(" Otra vez $nemesis.", " Y enfrente, de nuevo, $nemesis.", " $nemesis ya te conoce.")
            late && trailing -> r.of(" Se acaba y van perdiendo.", " Es ahora o nunca.", " No queda tiempo.")
            late -> r.of(" Últimos minutos.", " El reloj aprieta.", " Pesan las piernas.")
            weather == "Lluvia" || weather == "Tormenta" -> r.of(" Pelota mojada.", " Cancha pesada por el agua.", "")
            weather == "Viento fuerte" -> r.of(" El viento se la lleva.", " Y sopla fuerte.", "")
            else -> ""
        }
        return base + extra
    }

    // ---------------- relato general del partido

    fun kickoff(r: Random, stadium: String, weather: String, crowd: Float): String {
        val c = when {
            crowd > .8f -> r.of("Estadio lleno.", "Ni un lugar libre.", "Se escucha desde la calle.")
            crowd > .45f -> r.of("Media entrada.", "Buen marco.", "La gente acompaña.")
            else -> r.of("Cuatro gatos en la tribuna.", "Se escuchan los gritos del DT.", "Más perros que gente.")
        }
        return "Rueda la pelota en $stadium. $weather. $c"
    }

    fun mateGoal(r: Random, name: String, club: String) = r.of(
        "¡Gol de $name! Festejan todos en $club.", "¡$name la manda a guardar para $club!",
        "Gol de $club. Definió $name.", "¡$name de cabeza! Gol de $club.",
    )

    fun rivalGoal(r: Random, name: String, club: String) = r.of(
        "Gol de $club. $name definió solo.", "Golpe duro: $name marca para $club.", "$name la clava al ángulo. Gol de $club.",
        "Rebote en el área y $name no perdona. Gol de $club.",
    )

    fun teamChance(r: Random, name: String) = r.of(
        "$name prueba de lejos. Afuera.", "Casi: $name cabecea por encima.", "$name se la pierde solo.", "Remate de $name, ataja el arquero.",
    )

    fun rivalChance(r: Random, name: String) = r.of(
        "Susto: $name remata cruzado, afuera.", "Atajada del arquero ante $name.", "$name no llega por poco.", "$name pega en el travesaño.",
    )

    fun filler(r: Random) = r.of(
        "Se juega mucho en el medio.", "Partido cortado.", "Discuten con el árbitro.", "Lateral tras lateral.",
        "El DT grita desde el banco.", "Se calma un poco el juego.", "Un perro cruza detrás del arco.", "Cambio de frente sin consecuencias.",
    )

    fun bench(r: Random) = r.of(
        "Sigues en el banco. Mirando.", "Te pones las canilleras por si acaso.", "El DT ni te mira.",
        "Calientas al costado de la raya.", "Un compañero te pasa agua. Sigues esperando.",
    )

    fun subIn(r: Random, me: String, out: String) = r.of(
        "Te llama el DT. Entra $me por $out.", "¡Te toca! $me reemplaza a $out.", "Cambio: sale $out, entra $me.",
    )

    fun subOut(r: Random, me: String, inName: String) = r.of(
        "Te sacan. Entra $inName en lugar de $me.", "Levantan tu número. Sale $me, entra $inName.", "Hasta acá. $inName te reemplaza.",
    )

    fun halftime(r: Random, trailing: Boolean, leading: Boolean, me: String, rating: Float, onPitch: Boolean): String {
        val team = when {
            trailing -> r.of("El DT patea un balde en el vestuario.", "Silencio y caras largas.", "\"Esto no es lo que hablamos\", dice el DT.")
            leading -> r.of("\"Sigamos así, sin relajarnos\", pide el DT.", "Buen clima, pero nadie festeja todavía.", "El DT pide cerrar el partido.")
            else -> r.of("\"Está para ganarlo\", dice el DT.", "Partido abierto. Ajustes en la pizarra.", "Nada definido todavía.")
        }
        val personal = when {
            !onPitch -> r.of("A ti, ni una palabra.", "Sigues en el banco por ahora.")
            rating >= 7.2f -> r.of("Te palmea la espalda al pasar.", "\"Sigue así, $me.\"")
            rating < 5.8f -> r.of("Te mira un rato largo sin decir nada.", "\"$me, despierta\".")
            else -> r.of("Contigo no habla mucho. Va bien.", "\"Tú tranquilo, a lo tuyo\".")
        }
        return "$team $personal"
    }

    fun coachVerdict(r: Random, rating: Float, minutes: Int): String = when {
        minutes == 0 -> r.of("Hoy no hubo minutos. Toca seguir entrenando.", "Mirar también enseña, te dicen. No te convence.")
        rating >= 8.3f -> r.of("El DT te abraza en el vestuario. Los compañeros te aplauden.", "Dicen que preguntan por ti en otros clubes.")
        rating >= 7.3f -> r.of("\"Hoy estuviste muy bien\", te dice el DT al pasar.", "Tus compañeros empiezan a buscarte más.")
        rating >= 6.3f -> r.of("Partido correcto. Sin grandes elogios, sin reproches.", "\"Cumpliste\", dice el DT. Y sigue caminando.")
        rating >= 5.3f -> r.of("Hoy no fue tu día y lo sabes.", "El DT te pide que mires los videos del partido.")
        else -> r.of("Te vas sin mirar a nadie. Fue muy malo.", "El DT no te dirige la palabra.")
    }

    // ---------------- jugadas automáticas que no llegan a cinemática

    private val PLAY_TEXTS: Map<String, Pair<List<String>, List<String>>> = mapOf(
        "PASS" to (
            listOf("Filtras un buen pase entre líneas", "Cambio de frente preciso", "Das un pase al hueco que deja a un compañero mano a mano", "Toque de primera que rompe la presión") to
                listOf("Tu pase se va largo", "Regalas la pelota en la salida", "Tocas mal y arranca la contra", "Te anticipan el pase")
            ),
        "DRIBBLE" to (
            listOf("Te sacas de encima a un rival con un amague", "Enganchas y sales jugando", "Eludes a dos en poco espacio", "Conduces veinte metros sin que te la quiten") to
                listOf("Te quitan la pelota al encarar", "Te enredas con la pelota", "Intentas una de más y la pierdes", "Pisas la pelota y se te escapa")
            ),
        "RUN" to (
            listOf("Ganas la espalda con un buen pique", "Picas al vacío y arrastras a la defensa", "Le ganas en velocidad a tu marca", "Llegas primero a una pelota dividida") to
                listOf("Picas antes de tiempo: offside", "Tu marca te alcanza sin problemas", "Llegas tarde a la pelota dividida", "Se te va larga y no la alcanzas")
            ),
        "DUEL" to (
            listOf("Ganas un duelo cuerpo a cuerpo", "Aguantas de espaldas y descargas", "Ganas de cabeza en mitad de cancha", "Te llevan por delante y sigues de pie") to
                listOf("Pierdes un duelo por falta de fuerza", "Te empujan y te quedas sin la pelota", "Te gana un rival en el salto", "Pierdes el equilibrio en la disputa")
            ),
        "TACKLE" to (
            listOf("Recuperas la pelota con un quite limpio", "Cierras bien y cortas el ataque", "Anticipas un pase rival", "Barres justo a tiempo") to
                listOf("Te pasa un rival como si nada", "Llegas tarde al cruce", "Te quedas mal parado y atacan por tu zona", "Te comes el amague")
            ),
        "SHOT" to (
            listOf("Remate tuyo que obliga a una atajada", "Tu tiro de lejos pasa rozando el palo", "Sacas un zapatazo que asusta") to
                listOf("Tu remate se va muy lejos del arco", "Le pegas mordida y se va", "Rematas a las manos del arquero")
            ),
    )

    fun playText(r: Random, kind: String, good: Boolean): String {
        val (ok, bad) = PLAY_TEXTS.getValue(kind)
        return r.of(*(if (good) ok else bad).toTypedArray())
    }
}
