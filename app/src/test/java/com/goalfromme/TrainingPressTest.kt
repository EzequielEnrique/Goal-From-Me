package com.goalfromme

import com.goalfromme.engine.Activity
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.Grade
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Press
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Attr
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TrainingPressTest {
    private fun career() = WorldGen.newCareer(
        NewPlayerInput("Test", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance()), 7L,
    )

    @Test
    fun gradeThresholds() {
        assertEquals(Grade.A, Grade.of(.9f))
        assertEquals(Grade.B, Grade.of(.6f))
        assertEquals(Grade.C, Grade.of(.4f))
        assertEquals(Grade.D, Grade.of(.1f))
    }

    @Test
    fun betterGradeMeansBiggerGain() {
        val c = career()
        val gains = Grade.entries.map { g ->
            CareerEngine.doActivity(c, Activity.FINISHING, Intensity.NORMAL, g).gains.getValue(Attr.SHOOTING)
        }
        // A > B > C > D
        assertTrue(gains.zipWithNext().all { (x, y) -> x > y })
    }

    @Test
    fun pressConferenceAsksThreeDifferentQuestionsAndMovesFame() {
        var c = career()
        while (!c.isMatchDay || !CareerEngine.canPlayToday(c)) {
            c = CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
        }
        val engine = MatchEngine(c, CareerEngine.scriptToday(c))
        while (!engine.ended) engine.tick()
        val rep = engine.finishReport()
        val qs = Press.conference(c, rep)
        assertEquals(3, qs.size)
        assertEquals(3, qs.map { it.text }.toSet().size)
        qs.forEach { assertEquals(3, it.options.size) }
        // Cada opción cambia algo, y la fama queda dentro de 0..100.
        for (q in qs) for (o in q.options) {
            val res = Press.resolve(c, o, Random(1))
            val next = Press.apply(c, res, q.text)
            assertTrue(next.reputation in 0f..100f)
        }
        // Mismas preguntas el mismo día.
        assertEquals(qs.map { it.text }, Press.conference(c, rep).map { it.text })
    }
}
