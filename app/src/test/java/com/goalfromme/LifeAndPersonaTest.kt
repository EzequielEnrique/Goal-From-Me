package com.goalfromme

import com.goalfromme.ai.AiDirector
import com.goalfromme.ai.SceneContext
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.DtEngine
import com.goalfromme.engine.LifeEvents
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Personality
import com.goalfromme.engine.Press
import com.goalfromme.engine.PressOption
import com.goalfromme.engine.Tone
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.CareerMode
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.scene.SceneOutcome
import com.goalfromme.scene.SceneSim
import com.goalfromme.scene.SceneType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** La vida fuera de la cancha (decisiones con consecuencias ocultas), la personalidad ante la prensa y las jugadas nuevas. */
class LifeAndPersonaTest {
    private fun player(seed: Long = 5L, pos: Position = Position.DELANTERO) =
        WorldGen.newCareer(NewPlayerInput("Ana", "Pérez", "Argentina", pos, Foot.DERECHO, 9, Appearance()), seed)

    private fun manager(seed: Long = 5L) = DtEngine.start(
        WorldGen.newCareer(
            NewPlayerInput("Marcelo", "Gallardo", "Argentina", Position.MEDIOCAMPISTA, Foot.DERECHO, 0, Appearance(outfit = 1), mode = CareerMode.DT),
            seed,
        ),
    )

    private fun visible(c: Career) = listOf(c.money, c.trust, c.reputation, c.player.morale, c.player.energy, c.player.form, c.dt?.fans, c.dt?.boardTrust, c.dt?.cohesion)

    @Test fun `elegir no muestra ni cambia nada en el momento - las consecuencias llegan dias despues`() {
        var changedLater = 0
        for (mode in CareerMode.entries) {
            val base = if (mode == CareerMode.DT) manager() else player()
            for (d in LifeEvents.ALL.filter { it.mode == mode }) for (a in listOf(true, false)) {
                val c = base.copy(pendingEvent = com.goalfromme.model.PendingEvent(d.id, d.title(base), d.text(base), d.a.label, d.b.label))
                val (after, msg) = if (mode == CareerMode.DT) DtEngine.resolveEvent(c, a) else CareerEngine.resolveEvent(c, a)
                assertNull(after.pendingEvent)
                assertTrue("la frase no puede estar vacía", msg.isNotBlank())
                // Nada de lo que se ve cambia en el momento.
                assertEquals("${d.id}: cambió algo visible en el momento", visible(c), visible(after))
                assertTrue(after.life.echoes.all { it.day > c.day + 1 })
                // Con los días, llega.
                var later = after
                for (day in 1..20) later = LifeEvents.tick(later.copy(day = c.day + day))
                assertTrue(later.life.echoes.isEmpty())
                if (visible(later) != visible(after)) changedLater++
            }
        }
        assertTrue("casi ninguna decisión tuvo consecuencias: $changedLater", changedLater > LifeEvents.ALL.size)
    }

    @Test fun `la frase despues de elegir es la misma para las dos opciones posibles - no da pistas`() {
        val c = player()
        val d = LifeEvents.ALL.first { it.mode == CareerMode.JUGADOR }
        val ev = com.goalfromme.model.PendingEvent(d.id, d.title(c), d.text(c), d.a.label, d.b.label)
        val (_, a) = LifeEvents.resolve(c.copy(pendingEvent = ev), true)
        val (_, b) = LifeEvents.resolve(c.copy(pendingEvent = ev), false)
        assertEquals(a, b)
    }

    @Test fun `aparecen cada tanto y sin repetirse seguido, en las dos historias`() {
        for (base in listOf(player(), manager())) {
            var c = base
            val seen = ArrayList<String>()
            for (day in 1..400) {
                c = CareerEngine.lifeDay(c.copy(day = base.day + day, pendingEvent = null, pendingOffers = emptyList()))
                c.pendingEvent?.let { if (LifeEvents.owns(it.id)) { seen += it.id; c = LifeEvents.resolve(c, day % 2 == 0).first } }
            }
            assertTrue("pocos eventos de vida en ${base.mode}: ${seen.size}", seen.size >= 6)
            assertTrue(seen.all { id -> LifeEvents.ALL.first { it.id == id }.mode == base.mode })
            // Nunca el mismo dos veces seguidas.
            assertTrue(seen.zipWithNext().none { (a, b) -> a == b })
        }
    }

    @Test fun `la imagen fuera de la cancha pesa cuando otros clubes te buscan`() {
        val c = player()
        assertEquals(0f, LifeEvents.pull(c), 0f)
        assertTrue(LifeEvents.pull(c.copy(life = c.life.copy(image = 30f))) >= 4f)
        assertTrue(LifeEvents.pull(c.copy(life = c.life.copy(image = -30f))) <= -4f)
        assertTrue(LifeEvents.reach(c.copy(life = c.life.copy(image = 20f))) > 0f)
    }

    @Test fun `la personalidad sale de los tonos y da su premio`() {
        var c = player()
        assertNull(Personality.dominant(c))
        repeat(4) { c = Personality.record(c, Tone.GRACIOSO) }
        repeat(2) { c = Personality.record(c, Tone.HUMILDE) }
        assertEquals(Tone.GRACIOSO, Personality.dominant(c))
        assertEquals(1f, Personality.shape(c)[Tone.GRACIOSO]!!, 0f)
        assertEquals(.5f, Personality.shape(c)[Tone.HUMILDE]!!, 1e-6f)
        // El showman cobra un extra con cada sueldo.
        assertTrue(Personality.monthly(c).money > c.money)
        // El humilde gana confianza del DT.
        var h = player()
        repeat(6) { h = Personality.record(h, Tone.HUMILDE) }
        assertTrue(Personality.monthly(h).trust > h.trust)
        // El polémico gana más fama con la misma respuesta.
        var p = player()
        repeat(6) { p = Personality.record(p, Tone.POLEMICO) }
        val opt = PressOption("x", Tone.SINCERO, 1f, 0f, 0f, "r")
        assertTrue(Press.resolve(p, opt, Random(1)).fame > Press.resolve(player(), opt, Random(1)).fame)
        // Responder en la prensa suma al tono elegido.
        val res = Press.resolve(player(), opt, Random(1))
        assertEquals(1, Personality.count(Press.apply(player(), res, "q", Tone.SINCERO), Tone.SINCERO))
        // Una partida vieja (sin los campos nuevos) carga igual.
        val old = com.goalfromme.data.SaveCodec.encode(player()).replace(Regex(""","persona":\{[^}]*\}"""), "")
        assertTrue(com.goalfromme.data.SaveCodec.decode(old).persona.isEmpty())
    }

    private fun scenes(type: SceneType, n: Int, pos: Position = Position.DELANTERO, shooting: Float = 50f): List<SceneOutcome> = (0 until n).map { i ->
        var c = player(2000L + i, pos).copy(day = 6)
        c = c.copy(player = c.player.copy(attrs = Attr.entries.associateWith { shooting }))
        val script = CareerEngine.scriptToday(c)
        val engine = MatchEngine(c, script)
        val spec = AiDirector.buildScene(SceneContext(c, script, c.club, engine.opp, 40, 0, 0, 40, emptyList(), mutableSetOf(), type, i))
        val sim = SceneSim(spec)
        sim.runToEnd()
        sim.result!!.outcome
    }

    @Test fun `las jugadas nuevas - corner que pateas y volea - terminan bien y dan resultados variados`() {
        val corner = scenes(SceneType.CORNER_KICK, 150, Position.MEDIOCAMPISTA)
        assertTrue(corner.contains(SceneOutcome.ASSIST))
        assertTrue(corner.contains(SceneOutcome.INTERCEPTED))
        assertTrue(corner.none { it == SceneOutcome.GOAL })
        val volley = scenes(SceneType.VOLLEY, 150)
        assertTrue(volley.contains(SceneOutcome.GOAL))
        assertTrue(volley.any { it == SceneOutcome.SAVED || it == SceneOutcome.MISSED || it == SceneOutcome.POST })
        val goalRate = volley.count { it == SceneOutcome.GOAL } / 150f
        assertTrue("volea: $goalRate de gol", goalRate in .05f..0.55f)
        println("córner: ${corner.groupingBy { it }.eachCount()} · volea: ${volley.groupingBy { it }.eachCount()}")
    }

    @Test fun `los remates errados a veces pegan en el palo`() {
        // Un mal definidor erra mucho: una buena parte de esos errores tiene que ser palo.
        val out = scenes(SceneType.EDGE_SHOT, 600, shooting = 20f)
        val posts = out.count { it == SceneOutcome.POST }
        val misses = out.count { it == SceneOutcome.MISSED }
        println("palos $posts · afuera $misses")
        assertTrue("muy pocos palos: $posts de ${posts + misses}", posts.toFloat() / (posts + misses) >= .1f)
        assertTrue("todo es palo: $posts de ${posts + misses}", posts < misses)
    }

    @Test fun `el director elige las jugadas nuevas segun el puesto`() {
        val seen = HashSet<SceneType>()
        for (pos in Position.entries) for (i in 0 until 120) {
            val c = player(3000L + i, pos).copy(day = 6)
            val script = CareerEngine.scriptToday(c)
            val engine = MatchEngine(c, script)
            seen += AiDirector.buildScene(SceneContext(c, script, c.club, engine.opp, 30, 0, 0, 30, emptyList(), mutableSetOf(), null, i)).type
        }
        assertTrue(SceneType.CORNER_KICK in seen && SceneType.VOLLEY in seen)
        assertNotNull(seen)
        assertNotEquals(0, seen.size)
    }
}
