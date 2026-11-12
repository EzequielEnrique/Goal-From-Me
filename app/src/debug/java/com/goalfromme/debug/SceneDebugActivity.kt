package com.goalfromme.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import com.goalfromme.ai.AiDirector
import com.goalfromme.ai.SceneContext
import com.goalfromme.engine.CareerEngine
import com.goalfromme.engine.MatchEngine
import com.goalfromme.engine.NewPlayerInput
import com.goalfromme.engine.WorldGen
import com.goalfromme.model.Appearance
import com.goalfromme.model.Attr
import com.goalfromme.model.Foot
import com.goalfromme.model.Position
import com.goalfromme.scene.PitchState
import com.goalfromme.scene.SceneSpec
import com.goalfromme.scene.SceneType
import com.goalfromme.scene.TimeOfDay
import com.goalfromme.scene.Weather
import com.goalfromme.ui.GoalTheme
import com.goalfromme.ui.match.SceneScreen
import com.goalfromme.ui.match.MatchScreen
import com.goalfromme.ui.hub.HubScreen
import com.goalfromme.ui.hub.ClubPicker
import com.goalfromme.ui.training.TrainingGame
import com.goalfromme.ui.training.TrainingVariants

/**
 * Herramienta de revisión (solo debug): abre una jugada concreta sin pasar por una carrera.
 *
 *   adb shell am start -n com.goalfromme/.debug.SceneDebugActivity \
 *       --es type BREAKAWAY --ei seed 3 --ef t 3.5 --ez freeze true \
 *       --es time NOCHE --es weather SOL --es pitch IMPECABLE --ei tier 3 --ei level 70
 *
 * `t` avanza la jugada esos segundos antes de mostrarla y `freeze` la deja quieta en ese instante,
 * para poder sacar capturas comparables entre versiones.
 */
class SceneDebugActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.goalfromme.i18n.I18n.init(applicationContext)
        enableEdgeToEdge()
        val i = intent
        if (i.getStringExtra("mode") == "poses") {
            val pose = runCatching { com.goalfromme.scene.Pose.valueOf(i.getStringExtra("pose") ?: "RUN") }.getOrDefault(com.goalfromme.scene.Pose.RUN)
            val time = i.getStringExtra("time")?.let { runCatching { TimeOfDay.valueOf(it) }.getOrNull() } ?: TimeOfDay.TARDE
            setContent {
                GoalTheme {
                    PoseGallery(
                        pose, i.getFloatExtra("speed", 5.5f), i.getIntExtra("cols", 5), time,
                        i.getBooleanExtra("keeper", false), i.getBooleanExtra("left", false),
                        if (i.getBooleanExtra("acc", false)) Appearance(
                            hairStyle = i.getIntExtra("hair", 1), hairColor = 2, facial = i.getIntExtra("facial", 1), headband = i.getBooleanExtra("band", true),
                            wrist = 3, accColor = 3, sleeves = i.getBooleanExtra("sleeves", false), armband = true, lowSocks = true,
                        ) else Appearance(),
                    )
                }
            }
            return
        }
        if (i.getStringExtra("mode") == "match") {
            val lvl = i.getIntExtra("level", 70).toFloat()
            val vm = androidx.lifecycle.ViewModelProvider(this)[com.goalfromme.GameViewModel::class.java]
            var c = WorldGen.newCareer(
                NewPlayerInput("Debug", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance(),
                    i.getStringExtra("league") ?: "EN", i.getStringExtra("club") ?: "Arsenal"),
                1000L + i.getIntExtra("seed", 1),
            )
            c = c.copy(day = 6, trust = 90f, player = c.player.copy(attrs = Attr.entries.associateWith { lvl }, form = 80f, morale = 80f))
            vm.debugMatch(c)
            setContent { GoalTheme { MatchScreen(vm) } }
            return
        }
        if (i.getStringExtra("mode") == "hub") {
            val vm = androidx.lifecycle.ViewModelProvider(this)[com.goalfromme.GameViewModel::class.java]
            var c = WorldGen.newCareer(
                NewPlayerInput("Debug", "Ortega", "Argentina", Position.DELANTERO, Foot.DERECHO, 9, Appearance(),
                    i.getStringExtra("league") ?: "AR", i.getStringExtra("club") ?: "Boca Juniors"),
                1000L + i.getIntExtra("seed", 1),
            )
            c = c.copy(day = i.getIntExtra("day", 16), money = 250_000)
            if (i.getBooleanExtra("winter", false)) {
                // Mercado de invierno: un jugador sin confianza al que el club le rescinde el contrato.
                c = c.copy(day = 62, trust = 5f, stats = c.stats.copy(apps = 4, ratingSum = 20f))
                c = com.goalfromme.engine.CareerEngine.doActivity(c, com.goalfromme.engine.Activity.REST, com.goalfromme.engine.Intensity.NORMAL).career
            }
            vm.debugHub(c, i.getIntExtra("tab", 1))
            val intro = i.getIntExtra("intro", -1)
            if (intro >= 0) vm.debugIntro(intro)
            setContent { GoalTheme { if (intro >= 0) com.goalfromme.ui.hub.IntroScreen(vm) else HubScreen(vm) } }
            return
        }
        if (i.getStringExtra("mode") == "clubs") {
            val league = i.getStringExtra("league") ?: "EN"
            setContent {
                GoalTheme {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize().safeDrawingPadding().background(com.goalfromme.ui.C.Bg)
                            .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp),
                    ) {
                        val l = com.goalfromme.world.RealWorld.league(league)
                        ClubPicker(true, l.continent, l.key, l.clubs.first().name, 3, {}, {}, {}, {}, {})
                    }
                }
            }
            return
        }
        if (i.getStringExtra("mode") == "train") {
            val act = runCatching { com.goalfromme.engine.Activity.valueOf(i.getStringExtra("act") ?: "FINISHING") }.getOrDefault(com.goalfromme.engine.Activity.FINISHING)
            val lvl = i.getIntExtra("level", 60).toFloat()
            // "variant" fuerza qué ejercicio de la actividad se abre (busca una semilla que lo sortee).
            val want = i.getIntExtra("variant", -1)
            val seed0 = i.getIntExtra("seed", 1).toLong()
            val seed = if (want < 0) seed0 else (seed0..seed0 + 2000L).first { TrainingVariants.pick(act, it) == want }
            setContent {
                GoalTheme {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize().safeDrawingPadding().background(com.goalfromme.ui.C.Bg),
                    ) {
                        TrainingGame(act, com.goalfromme.ui.training.trainingDifficulty(lvl), seed) {
                            android.util.Log.i("TRAIN", "score=$it grade=${com.goalfromme.engine.Grade.of(it)}")
                        }
                    }
                }
            }
            return
        }
        val type = runCatching { SceneType.valueOf(i.getStringExtra("type") ?: "BREAKAWAY") }.getOrDefault(SceneType.BREAKAWAY)
        if (i.getStringExtra("mode") == "survey") {
            // Corre varias semillas sin pantalla y escribe qué pasó en cada una (y cuándo), para elegir cuáles mirar.
            val level = i.getIntExtra("level", 60).toFloat()
            for (sd in 1..i.getIntExtra("n", 20)) {
                val spec = buildSpec(type, sd, level, null, null, null, null)
                val sim = com.goalfromme.scene.SceneSim(spec)
                sim.runToEnd()
                val r = sim.result
                android.util.Log.i("SURVEY", "type=$type seed=$sd outcome=${r?.outcome} t=${"%.1f".format(sim.clock)} why=${r?.explanation}")
            }
            finish()
            return
        }
        val seed = i.getIntExtra("seed", 1)
        val level = i.getIntExtra("level", 60).toFloat()
        val advance = i.getFloatExtra("t", 0f)
        val freeze = i.getBooleanExtra("freeze", false)
        val spec = buildSpec(
            type, seed, level,
            time = i.getStringExtra("time")?.let { runCatching { TimeOfDay.valueOf(it) }.getOrNull() },
            weather = i.getStringExtra("weather")?.let { runCatching { Weather.valueOf(it) }.getOrNull() },
            pitch = i.getStringExtra("pitch")?.let { runCatching { PitchState.valueOf(it) }.getOrNull() },
            tier = if (i.hasExtra("tier")) i.getIntExtra("tier", 2) else null,
        )
        setContent {
            GoalTheme {
                SceneScreen(spec, onFinished = {}, debugAdvance = advance, debugFreeze = freeze)
            }
        }
    }

    private fun buildSpec(
        type: SceneType,
        seed: Int,
        level: Float,
        time: TimeOfDay?,
        weather: Weather?,
        pitch: PitchState?,
        tier: Int?,
    ): SceneSpec {
        val pos = if (type.defensive) Position.DEFENSOR else Position.DELANTERO
        var c = WorldGen.newCareer(
            NewPlayerInput("Debug", "Ortega", "Argentina", pos, Foot.DERECHO, 9, Appearance()),
            1000L + seed,
        )
        c = c.copy(player = c.player.copy(attrs = Attr.entries.associateWith { level }, form = 50f, morale = 60f))
        val day = c.copy(day = 6)
        val fx = CareerEngine.todaysFixture(day)!!
        val script = AiDirector.scriptMatch(day, 1, fx)
        val engine = MatchEngine(day, script)
        val spec = AiDirector.buildScene(
            SceneContext(c, script, c.club, engine.opp, 40, 0, 0, 40, emptyList(), mutableSetOf(), type, seed),
        )
        val env = spec.env.copy(
            time = time ?: spec.env.time,
            weather = weather ?: spec.env.weather,
            pitch = pitch ?: spec.env.pitch,
            tier = tier ?: spec.env.tier,
        )
        return spec.copy(env = env)
    }
}
