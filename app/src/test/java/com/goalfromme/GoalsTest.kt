package com.goalfromme

import com.goalfromme.data.SaveCodec
import com.goalfromme.engine.Achievements
import com.goalfromme.engine.Activity
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.Grade
import com.goalfromme.engine.Intensity
import com.goalfromme.engine.Metrics
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.Rewards
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Career
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.notify.Kind
import com.goalfromme.notify.Reminders
import com.goalfromme.notify.Snapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class GoalsTest {
    private fun career(seed: Long = 5L, pos: Position = Position.DELANTERO): Career = WorldGen.newCareer(
        NewPlayerInput("Test", "Ortega", "Argentina", pos, Foot.DERECHO, 9, Appearance()), seed,
    )

    private val day0 = 20_000

    // ------------------------------------------------------------ logros

    @Test
    fun achievementsAreWellFormedForPlayGames() {
        val all = Achievements.ALL
        assertEquals("ids repetidos", all.size, all.map { it.id }.toSet().size)
        assertTrue("Play Games admite hasta 70 logros por juego: ${all.size}", all.size <= 70)
        // Se deja margen: Play Games no deja pasar de 1000 puntos en total, y más adelante se querrán agregar logros.
        assertTrue("Play Games admite hasta 1000 puntos por juego (y conviene dejar margen): ${Achievements.totalPoints}", Achievements.totalPoints <= 920)
        for (a in all) {
            assertTrue("${a.id}: los puntos son múltiplo de 5 y hasta 200", a.points in 5..200 && a.points % 5 == 0)
            assertTrue("${a.id}: id en minúsculas, sin espacios", a.id.matches(Regex("[a-z0-9_]+")))
            assertTrue("${a.id}: nombre de hasta 100 caracteres", a.name.length <= 100)
            assertTrue("${a.id}: descripción de hasta 500 caracteres", a.desc.length <= 500)
            assertTrue("${a.id}: meta mayor que cero", a.target >= 1)
            if (a.incremental) assertTrue("${a.id}: un logro por pasos necesita al menos 2 pasos", a.target >= 2)
        }
    }

    @Test
    fun freshCareerStartsWithNoAchievementsOrAtMostTheObviousOnes() {
        val c = career()
        val (next, fresh) = Achievements.evaluate(c)
        // Al empezar no hay partidos, goles, títulos ni dinero ganado: no debe regalarse nada de eso.
        val ids = fresh.map { it.id }.toSet()
        assertFalse("debut" in ids)
        assertFalse("goal_1" in ids)
        assertFalse("league_title" in ids)
        assertFalse("retire" in ids)
        assertEquals(next.achievements, ids)
        // Evaluar dos veces no repite.
        assertTrue(Achievements.evaluate(next).second.isEmpty())
    }

    @Test
    fun countersUnlockAchievementsAndTrainingCountsGrades() {
        var c = career()
        c = CareerEngine.doActivity(c, Activity.FINISHING, Intensity.NORMAL, Grade.A).career
        c = CareerEngine.doActivity(c, Activity.PASSING, Intensity.NORMAL, Grade.B).career
        c = CareerEngine.doActivity(c, Activity.REST, Intensity.NORMAL).career
        assertEquals(2, Metrics.get(c, Metrics.TRAININGS))
        assertEquals(2, Metrics.get(c, Metrics.TRAIN_AB))
        assertEquals(1, Metrics.get(c, Metrics.TRAIN_A))
        assertEquals(1, Metrics.get(c, Metrics.RESTS))
        val (_, fresh) = Achievements.evaluate(c)
        assertTrue("train_a" in fresh.map { it.id })
    }

    @Test
    fun incrementalAchievementReportsPartialProgress() {
        val c = Metrics.bump(career(), Metrics.TRAIN_A, 10)
        val a = Achievements.byId("train_a_25")!!
        assertEquals(10, Achievements.progressOf(a, c))
        assertFalse(Achievements.isDone(a, c))
        assertTrue(Achievements.isDone(a, Metrics.bump(c, Metrics.TRAIN_A, 15)))
    }

    // ------------------------------------------------------------ recompensa diaria

    @Test
    fun dailyRewardCanBeClaimedOncePerDayAndPaysMoney() {
        val c = career()
        val first = Rewards.claimDaily(c, day0)!!
        assertEquals(c.money + Rewards.dailyAmount(c, 1), first.money)
        assertTrue(Rewards.claimedToday(first, day0))
        assertNull("no se cobra dos veces el mismo día", Rewards.claimDaily(first, day0))
        // Si el reloj se atrasa, tampoco.
        assertNull(Rewards.claimDaily(first, day0 - 1))
    }

    @Test
    fun streakGrowsEachConsecutiveDayAndResetsWhenADayIsSkipped() {
        val start = career()
        var c = start
        var last = 0L
        for (i in 0 until 7) {
            val before = c.money
            c = Rewards.claimDaily(c, day0 + i)!!
            val paid = c.money - before
            assertEquals(Rewards.dailyAmount(start, i + 1), paid)
            assertTrue("el premio no baja durante la racha", paid >= last)
            last = paid
        }
        assertEquals(7, c.board.streak)
        assertEquals(7, c.board.bestStreak)
        // El día 8 vuelve a empezar el ciclo (premio del día 1) pero la racha sigue viva.
        assertEquals(1, Rewards.dayInCycle(c, day0 + 7))
        c = Rewards.claimDaily(c, day0 + 7)!!
        assertEquals(8, c.board.streak)
        // Se salta un día: la racha se corta.
        assertEquals(0, Rewards.liveStreak(c, day0 + 9))
        c = Rewards.claimDaily(c, day0 + 9)!!
        assertEquals(1, c.board.streak)
        assertEquals("la mejor racha se conserva", 8, c.board.bestStreak)
        assertEquals(9, c.board.claims)
    }

    @Test
    fun rewardsScaleWithWages() {
        val poor = career()
        val rich = poor.copy(contract = poor.contract.copy(monthlyWage = 60_000))
        assertTrue(Rewards.dailyAmount(rich, 3) > Rewards.dailyAmount(poor, 3) * 3)
    }

    // ------------------------------------------------------------ misiones

    @Test
    fun threeMissionsOfDifferentKindsAreAssignedPerDayAndStayForTheDay() {
        val c = Rewards.ensureMissions(career(), day0)
        assertEquals(3, c.board.missions.size)
        assertEquals(listOf(0, 1, 2), c.board.missions.map { Rewards.def(it.id)!!.group })
        assertEquals("el mismo día no se vuelven a sortear", c, Rewards.ensureMissions(c, day0))
        // Otro día: otras misiones posibles, con el avance en cero.
        val next = Rewards.ensureMissions(c, day0 + 1)
        assertEquals(day0 + 1, next.board.missionDay)
        assertTrue(next.board.missions.all { Rewards.progress(next, it) == 0 })
    }

    @Test
    fun defendersNeverGetAScoringMission() {
        for (seed in 1L..200) {
            val c = Rewards.ensureMissions(career(seed, Position.DEFENSOR), day0 + seed.toInt())
            assertFalse(c.board.missions.any { it.id == "goal_1" })
        }
    }

    @Test
    fun missionProgressMeasuresWhatHappenedSinceItWasAssigned() {
        // Una carrera con entrenamientos previos: la misión solo cuenta lo que pasa después.
        var c = Metrics.bump(career(), Metrics.TRAININGS, 5)
        c = c.copy(board = c.board.copy(missionDay = day0, missions = listOf(com.goalfromme.model.MissionState("train_2", Metrics.get(c, Metrics.TRAININGS)))))
        val m = c.board.missions.first()
        assertEquals(0, Rewards.progress(c, m))
        assertNull("sin terminar no se cobra", Rewards.claimMission(c, "train_2"))
        c = Metrics.bump(c, Metrics.TRAININGS, 1)
        assertEquals(1, Rewards.progress(c, m))
        c = Metrics.bump(c, Metrics.TRAININGS, 5)
        assertEquals("no pasa de la meta", 2, Rewards.progress(c, m))
        assertEquals(1, Rewards.readyMissions(c, day0))
        val paid = Rewards.claimMission(c, "train_2")!!
        assertEquals(c.money + Rewards.reward(c, m), paid.money)
        assertEquals(1, paid.board.missionsDone)
        assertNull("no se cobra dos veces", Rewards.claimMission(paid, "train_2"))
        assertEquals(0, Rewards.readyMissions(paid, day0))
    }

    @Test
    fun everyMissionIsDefinedAndReferencesAKnownMetric() {
        val known = setOf(
            Metrics.TRAININGS, Metrics.TRAIN_AB, Metrics.TRAIN_A, Metrics.RESTS, Metrics.PRESS, Metrics.APPS, Metrics.WINS,
            Metrics.GOALS, Metrics.ASSISTS, Metrics.MOTM, Metrics.DAYS,
            // Historia del DT.
            Metrics.TACTIC_SESSIONS, Metrics.CLEAN_SHEETS,
        )
        assertEquals(Rewards.POOL.size, Rewards.POOL.map { it.id }.toSet().size)
        for (d in Rewards.POOL) {
            assertTrue(d.id, d.metric in known)
            assertTrue(d.id, d.target >= 1 && d.base > 0)
        }
        for (g in 0..2) assertTrue(Rewards.POOL.any { it.group == g })
    }

    // ------------------------------------------------------------ guardado

    @Test
    fun newFieldsSurviveSaveAndOldSavesStillLoad() {
        var c = Rewards.ensureMissions(career(), day0)
        c = Rewards.claimDaily(c, day0)!!
        c = Metrics.bump(c, Metrics.WINS, 3)
        c = Achievements.evaluate(c).first
        val back = SaveCodec.decode(SaveCodec.encode(c))
        assertEquals(c.board, back.board)
        assertEquals(c.counters, back.counters)
        assertEquals(c.achievements, back.achievements)
        // Una partida guardada antes de existir estos campos se lee con valores por defecto.
        val old = SaveCodec.encode(c).replace(Regex(""","achievements":\[[^\]]*]"""), "")
            .replace(Regex(""","counters":\{[^}]*}"""), "")
        val loaded = SaveCodec.decode(old)
        assertTrue(loaded.achievements.isEmpty())
        assertTrue(loaded.counters.isEmpty())
    }

    // ------------------------------------------------------------ avisos

    private val zone = ZoneId.of("America/Argentina/Buenos_Aires")
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(2026, 3, 10, h, m, 0, 0, zone)

    @Test
    fun reminderTimesAreSensible() {
        // Recompensa sin cobrar y todavía no son las 19: se avisa esta noche.
        assertEquals(at(19), Reminders.nextTrigger(Kind.DAILY, at(9), pending = true))
        // Ya cobró (o ya pasó la hora): mañana a las 10.
        assertEquals(at(10).plusDays(1), Reminders.nextTrigger(Kind.DAILY, at(9), pending = false))
        assertEquals(at(10).plusDays(1), Reminders.nextTrigger(Kind.DAILY, at(21), pending = true))
        // Misiones: esta tarde si quedan; si no, mañana al mediodía.
        assertEquals(at(17), Reminders.nextTrigger(Kind.MISSIONS, at(11), pending = true))
        assertEquals(at(12).plusDays(1), Reminders.nextTrigger(Kind.MISSIONS, at(18), pending = true))
        assertEquals(at(12).plusDays(1), Reminders.nextTrigger(Kind.MISSIONS, at(11), pending = false))
        // Siempre en el futuro.
        for (h in 0..23) for (k in Kind.entries) for (p in listOf(true, false)) {
            assertTrue(Reminders.nextTrigger(k, at(h, 30), p).isAfter(at(h, 30)))
        }
    }

    @Test
    fun reminderIsSkippedWhenThereIsNothingLeftToDo() {
        val today = LocalDate.of(2026, 3, 10).toEpochDay().toInt()
        // Cobró hoy: ni un aviso de recompensa.
        assertNull(Reminders.message(Kind.DAILY, Snapshot(today, dailyPending = false, missionsOpen = 2), today))
        // Pasó un día desde que se cerró el juego: la recompensa de hoy es nueva.
        assertNotNull(Reminders.message(Kind.DAILY, Snapshot(today - 1, dailyPending = false, missionsOpen = 0), today))
        // Misiones: ya cobró todas hoy → nada; le quedan → "te quedan"; día nuevo → "misiones nuevas".
        assertNull(Reminders.message(Kind.MISSIONS, Snapshot(today, true, 0), today))
        assertEquals("Te quedan misiones por hacer", Reminders.message(Kind.MISSIONS, Snapshot(today, true, 2), today)!!.first)
        assertEquals("¡Hay misiones nuevas!", Reminders.message(Kind.MISSIONS, Snapshot(today - 1, false, 0), today)!!.first)
        // Sin foto (nunca se cerró el juego con partida): se avisa.
        assertNotNull(Reminders.message(Kind.DAILY, null, today))
    }

    // ------------------------------------------------------------ textos en inglés

    @Test
    fun everyNewTextHasAnEnglishTranslation() {
        val f = listOf("src/main/assets/i18n/en.tsv", "app/src/main/assets/i18n/en.tsv").map(::File).first { it.exists() }
        val keys = f.readLines().map { it.substringBefore('\t') }.toSet()
        val texts = buildList {
            Achievements.ALL.forEach { add(it.name); add(it.desc) }
            Rewards.POOL.forEach { add(it.text) }
            for (k in Kind.entries) {
                add(Reminders.message(k, null, 1)!!.first); add(Reminders.message(k, null, 1)!!.second)
            }
            add(Reminders.message(Kind.MISSIONS, Snapshot(1, true, 2), 1)!!.first)
            add(Reminders.message(Kind.MISSIONS, Snapshot(1, true, 2), 1)!!.second)
            addAll(listOf("Recompensa diaria", "Misiones", "Te avisa cuando tienes dólares para cobrar.", "Te avisa de las misiones del día."))
        }
        val missing = texts.filter { it !in keys }
        assertTrue("sin traducción al inglés: $missing", missing.isEmpty())
    }

    /** Escribe la lista de logros lista para cargarla en Play Console (`app/build/play-console-achievements.md`). */
    @Test
    fun exportsAchievementListForPlayConsole() {
        val out = listOf("app/build", "build").map(::File).first { it.exists() }
        val sb = StringBuilder("| Clave (id estable) | Nombre | Descripción | Tipo | Pasos | Puntos |\n|---|---|---|---|---|---|\n")
        for (a in Achievements.ALL) {
            sb.append("| `${a.id}` | ${a.name} | ${a.desc} | ${if (a.incremental) "Incremental" else "Estándar"} | ${if (a.incremental) a.target.toString() else "—"} | ${a.points} |\n")
        }
        sb.append("\nTotal: ${Achievements.ALL.size} logros, ${Achievements.totalPoints} puntos.\n")
        File(out, "play-console-achievements.md").writeText(sb.toString())
    }
}
