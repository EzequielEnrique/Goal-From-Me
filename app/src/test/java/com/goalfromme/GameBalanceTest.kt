package com.goalfromme

import com.goalfromme.ai.AiDirector
import com.goalfromme.ai.MatchScript
import com.goalfromme.engine.Activity
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Attr
import com.goalfromme.model.Career
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.model.overallExact
import com.goalfromme.scene.SceneOutcome
import com.goalfromme.scene.SceneResult
import com.goalfromme.scene.SceneSim
import com.goalfromme.scene.SceneType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

private fun newCareer(pos: Position = Position.DELANTERO, seed: Long = 42L) = WorldGen.newCareer(
    NewPlayerInput("Test", "Ortega", "Argentina", pos, Foot.DERECHO, 9, Appearance()),
    seed,
)

/** Hace jugar al personaje sin pantalla: la jugada se resuelve sola, igual que en el juego. */
private fun playMatch(c: Career): com.goalfromme.engine.MatchReport {
    val script = CareerEngine.scriptToday(c)
    val engine = MatchEngine(c, script)
    var guard = 0
    while (!engine.ended && guard++ < 400) {
        val t = engine.tick()
        t.occasion?.let { spec ->
            val sim = SceneSim(spec)
            sim.runToEnd()
            engine.applyScene(sim.result!!)
        }
        if (t.halftime) engine.halftimeTalk()
    }
    return engine.finishReport()
}

/** Jugador disciplinado que entrena todo lo que el cuerpo le deja. */
private fun advanceOneDay(c: Career): Career {
    var x = c
    if (x.pendingEvent != null) x = CareerEngine.resolveEvent(x, true).first
    if (x.pendingOffers.isNotEmpty()) x = CareerEngine.declineOffers(x)
    return when {
        x.retired -> x
        x.isMatchDay && CareerEngine.canPlayToday(x) -> CareerEngine.applyMatch(x, playMatch(x))
        x.isMatchDay -> CareerEngine.skipMatch(x).first
        x.player.isInjured -> CareerEngine.recoverDay(x).career
        x.player.energy < 45f -> CareerEngine.doActivity(x, Activity.REST, Intensity.NORMAL).career
        else -> {
            val a = listOf(Activity.FINISHING, Activity.SPRINT, Activity.DRIBBLING, Activity.GYM, Activity.VIDEO, Activity.PASSING)[x.day % 6]
            CareerEngine.doActivity(x, a, Intensity.INTENSA).career
        }
    }
}

class GameBalanceTest {

    @Test
    fun `la media no se dispara en dias - sube lento y progresivo`() {
        for (seed in listOf(1L, 2L, 3L)) {
            var c = newCareer(seed = seed)
            val start = c.player.overallExact
            repeat(14) { c = advanceOneDay(c) }
            val twoWeeks = c.player.overallExact - start
            repeat(16) { c = advanceOneDay(c) }
            val oneMonth = c.player.overallExact - start
            repeat(110) { c = advanceOneDay(c) }
            val oneSeason = c.player.overallExact - start
            println("seed=$seed start=%.1f +2sem=%.2f +30d=%.2f +temporada=%.2f".format(start, twoWeeks, oneMonth, oneSeason))
            // Lento pero que se note: algo más de medio punto por semana al principio, unos 8 en la primera temporada.
            assertTrue("2 semanas: +$twoWeeks", twoWeeks in .5f..2.2f)
            assertTrue("30 dias: +$oneMonth", oneMonth in 1.2f..3.8f)
            assertTrue("1 temporada: +$oneSeason", oneSeason in 4f..12f)
        }
    }

    @Test
    fun `la primera temporada es dura - goles de pibe no de crack`() {
        for (pos in Position.entries) {
            val seasons = (100L until 130L).map { seed ->
                var c = newCareer(pos, seed)
                while (c.season == 1) c = advanceOneDay(c)
                c.history.first()
            }
            val goals = seasons.map { it.goals }.average()
            val assists = seasons.map { it.assists }.average()
            val apps = seasons.map { it.apps }.average()
            val starts = seasons.map { it.starts }.average()
            val rating = seasons.map { it.avgRating.toDouble() }.average()
            println("$pos pj=%.1f tit=%.1f goles=%.1f asist=%.1f nota=%.2f max=${seasons.maxOf { it.goals }}".format(apps, starts, goals, assists, rating))
            assertTrue("$pos promedia $goals goles", goals < 10.0)
            assertTrue("$pos nota $rating", rating < 7.3)
        }
    }

    @Test
    fun `una carrera entera llega lejos pero tarda anos`() {
        var c = newCareer(seed = 7L)
        val start = c.player.overallExact
        val line = StringBuilder()
        var season = 1
        while (!c.retired && c.day < 140 * 24) {
            val before = c.season
            c = advanceOneDay(c)
            if (c.season != before) {
                line.append("T$season edad ${c.player.age} OVR %.1f club=T${c.club.tier} pj=${c.history.last().apps} tit=${c.history.last().starts} goles=${c.history.last().goals} asist=${c.history.last().assists} nota=%.2f\n".format(c.player.overallExact, c.history.last().avgRating))
                season++
            }
        }
        println(line)
        println("potencial=%.1f retirado=${c.retired} edad=${c.player.age}".format(c.player.potential))
        assertTrue(c.player.overallExact > start + 12f)
    }

    @Test
    fun `ningun partido ni jugada se repite en la carrera`() {
        var c = newCareer(seed = 11L)
        val fingerprints = mutableSetOf<Long>()
        var matches = 0
        var scenes = 0
        val signatures = mutableSetOf<Long>()
        while (c.season <= 6 && !c.retired) {
            if (c.pendingEvent != null) c = CareerEngine.resolveEvent(c, true).first
            if (c.pendingOffers.isNotEmpty()) c = CareerEngine.declineOffers(c)
            if (c.isMatchDay && CareerEngine.canPlayToday(c)) {
                val script = CareerEngine.scriptToday(c)
                assertTrue("partido repetido", fingerprints.add(script.fingerprint))
                val engine = MatchEngine(c, script)
                var guard = 0
                while (!engine.ended && guard++ < 400) {
                    val t = engine.tick()
                    t.occasion?.let { spec ->
                        assertTrue("jugada repetida ${spec.type}", signatures.add(spec.signature))
                        scenes++
                        val sim = SceneSim(spec)
                        sim.runToEnd()
                        engine.applyScene(sim.result!!)
                    }
                    if (t.halftime) engine.halftimeTalk()
                }
                matches++
                c = CareerEngine.applyMatch(c, engine.finishReport())
            } else {
                c = advanceOneDay(c)
            }
        }
        println("partidos=$matches jugadas=$scenes")
        assertTrue(matches > 80)
        assertTrue("muy pocas jugadas: $scenes", scenes > 120)
    }

    private fun sampleScenes(type: SceneType, level: Float, n: Int): Map<SceneOutcome, Int> {
        val out = mutableMapOf<SceneOutcome, Int>()
        val pos = if (type.defensive) Position.DEFENSOR else Position.DELANTERO
        repeat(n) { i ->
            var c = newCareer(pos, seed = 1000L + i)
            // Nivel del jugador y del rival parejos, para medir el efecto de las estadísticas
            val p = c.player
            c = c.copy(player = p.copy(attrs = Attr.entries.associateWith { level }, form = 50f, morale = 60f))
            val fx = CareerEngine.todaysFixture(c.copy(day = 6))!!
            val script: MatchScript = AiDirector.scriptMatch(c.copy(day = 6), 1, fx)
            val engine = MatchEngine(c.copy(day = 6), script)
            val spec = AiDirector.buildScene(
                com.goalfromme.ai.SceneContext(
                    c, script, c.club, engine.opp, 40, 0, 0, 40, emptyList(), mutableSetOf(), type, i,
                ),
            )
            val sim = SceneSim(spec)
            sim.runToEnd()
            val r: SceneResult = sim.result!!
            out[r.outcome] = (out[r.outcome] ?: 0) + 1
        }
        return out
    }

    @Test
    fun `las estadisticas deciden - mejor jugador mejores resultados`() {
        val n = 300
        for (type in listOf(SceneType.BREAKAWAY, SceneType.EDGE_SHOT, SceneType.TAP_IN, SceneType.PENALTY, SceneType.FREE_KICK, SceneType.ONE_TWO, SceneType.CORNER_HEADER, SceneType.DRIBBLE_DUEL)) {
            val low = sampleScenes(type, 42f, n)
            val high = sampleScenes(type, 88f, n)
            val goalsLow = low[SceneOutcome.GOAL] ?: 0
            val goalsHigh = high[SceneOutcome.GOAL] ?: 0
            println("$type  bajo=%.0f%% alto=%.0f%%  $low".format(goalsLow * 100f / n, goalsHigh * 100f / n))
            assertTrue("$type: $goalsLow vs $goalsHigh", goalsHigh > goalsLow)
        }
        for (type in listOf(SceneType.RECOVERY, SceneType.AERIAL_DEFENSE)) {
            val low = sampleScenes(type, 42f, n)
            val high = sampleScenes(type, 88f, n)
            fun won(m: Map<SceneOutcome, Int>) = (m[SceneOutcome.WON_BALL] ?: 0) + (m[SceneOutcome.CLEARED] ?: 0)
            println("$type bajo=%.0f%% alto=%.0f%% $low".format(won(low) * 100f / n, won(high) * 100f / n))
            assertTrue("$type: ${won(low)} vs ${won(high)}", won(high) > won(low))
        }
        for (type in listOf(SceneType.THROUGH_BALL, SceneType.CUTBACK)) {
            val low = sampleScenes(type, 42f, n)
            val high = sampleScenes(type, 88f, n)
            println("$type bajo=$low alto=$high")
        }
    }

    @Test
    fun `la partida se guarda y se recupera igual`() {
        var c = newCareer()
        repeat(40) { c = advanceOneDay(c) }
        val json = com.goalfromme.data.SaveCodec.encode(c)
        val back = com.goalfromme.data.SaveCodec.decode(json)
        assertEquals(c, back)
    }

    @Test
    fun `la liga cierra - 18 fechas y todos juegan`() {
        val rounds = WorldGen.roundRobin((0 until 10).toList())
        assertEquals(18, rounds.size)
        rounds.forEach { r ->
            assertEquals(10, r.flatMap { listOf(it.home, it.away) }.toSet().size)
        }
        var c = newCareer()
        while (c.season == 1) c = advanceOneDay(c)
        val first = c.history.first()
        assertTrue("partidos jugados ${first.apps}", first.apps in 8..18)
        assertTrue(abs(first.goals) < 40)
    }
}
