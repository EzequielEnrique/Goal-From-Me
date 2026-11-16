package com.goalfromme

import com.goalfromme.audio.Sfx
import com.goalfromme.ui.training.DefState
import com.goalfromme.ui.training.DribState
import com.goalfromme.ui.Fx
import com.goalfromme.ui.training.FinState
import com.goalfromme.ui.training.GymState
import com.goalfromme.ui.training.HurdlesGame
import com.goalfromme.ui.training.PassState
import com.goalfromme.ui.training.SprintState
import com.goalfromme.ui.training.TabataGame
import com.goalfromme.ui.training.TargetsGame
import com.goalfromme.ui.training.VideoState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/**
 * Los arreglos de los minijuegos de entrenamiento (con "robots" que juegan perfecto y a lo loco), los 7 juegos originales,
 * los efectos compartidos y los archivos de sonido.
 */
class TrainingFixesTest {
    private val dt = 1f / 60f

    // ------------------------------------------------------------------ Tabata

    @Test fun `tabata - dosificar el ritmo llega a la A en todos los niveles y tocar a lo loco no sirve cuando se pone dificil`() {
        for (d in listOf(0f, .25f, .5f, .75f, 1f)) {
            val pace = TabataGame(Random(1), d)
            var acc = 0f
            var t = 0f
            while (!pace.finished && t < 30f) {
                acc += dt
                // Toca hasta 8 veces por segundo, pero solo si le queda aire.
                if (acc >= 1f / 8f && pace.fatigue + TabataGame.cost(d) < .995f) { acc = 0f; pace.tap(.5f, .5f) }
                pace.tick(dt)
                t += dt
            }
            val spam = TabataGame(Random(1), d)
            t = 0f
            acc = 0f
            while (!spam.finished && t < 30f) {
                acc += dt
                if (acc >= 1f / 8f) { acc = 0f; spam.tap(.5f, .5f) }
                spam.tick(dt)
                t += dt
            }
            println("TABATA d=%.2f objetivo=%d (máx teórico %.0f)  dosificando=%.2f  a lo loco=%.2f".format(d, pace.target, TabataGame.maxReps(d, 12f), pace.score, spam.score))
            assertTrue("d=$d: pedir ${pace.target} repeticiones pasa el máximo ${TabataGame.maxReps(d, 12f)}", pace.target < TabataGame.maxReps(d, 12f))
            assertTrue("d=$d: dosificando se tiene que llegar a la A y dio ${pace.score}", pace.score >= .8f)
            if (d >= .5f) assertTrue("d=$d: tocar a lo loco no puede dar A y dio ${spam.score}", spam.score < .8f)
        }
    }

    // ------------------------------------------------------------------ Vallas

    private fun hurdles(d: Float, bot: (HurdlesGame, Float, Float) -> Unit): HurdlesGame {
        val g = HurdlesGame(Random(3), d)
        var t = 0f
        while (!g.finished && t < 90f) {
            bot(g, d, t)
            g.tick(dt)
            t += dt
        }
        assertTrue("Vallas d=$d no terminó", g.finished)
        return g
    }

    @Test fun `vallas - saltar en el momento justo las pasa todas y saltar sin parar no`() {
        for (d in listOf(0f, .5f, 1f)) {
            val speed = HurdlesGame.speedOf(d)
            val air = HurdlesGame.airOf(d)
            val perfect = hurdles(d) { g, _, _ ->
                // Salta cuando la valla más cercana llegará a mitad del salto.
                val i = g.xs.indexOfFirst { it > .25f - .04f }
                if (i >= 0) {
                    val eta = (g.xs[i] - .25f) / speed
                    if (eta in 0f..(air / 2f)) g.tap(0f, 0f)
                }
            }
            val spam = hurdles(d) { g, _, _ -> g.tap(0f, 0f) }
            println("VALLAS d=%.1f  justo=%.2f  sin parar=%.2f".format(d, perfect.score, spam.score))
            assertTrue("d=$d: saltando justo tiene que dar A y dio ${perfect.score}", perfect.score >= .8f)
            assertTrue("d=$d: saltar sin parar no puede dar A y dio ${spam.score}", spam.score < .8f)
        }
    }

    // ------------------------------------------------------------------ Blancos

    @Test fun `blancos - tocar justo en el blanco da A y tocar por todo el arco no`() {
        for (d in listOf(0f, .5f, 1f)) {
            val good = TargetsGame(Random(4), d)
            var t = 0f
            while (!good.finished && t < 90f) {
                if (good.alive) good.tap(good.x, good.y)
                good.tick(dt)
                t += dt
            }
            val rnd = java.util.Random(9)
            val carpet = TargetsGame(Random(4), d)
            t = 0f
            var acc = 0f
            while (!carpet.finished && t < 90f) {
                acc += dt
                if (acc >= .09f) { acc = 0f; carpet.tap(.12f + rnd.nextFloat() * .76f, .1f + rnd.nextFloat() * .55f) }
                carpet.tick(dt)
                t += dt
            }
            println("BLANCOS d=%.1f  justo=%.2f  tocando por todos lados=%.2f".format(d, good.score, carpet.score))
            assertTrue("d=$d: ${good.score}", good.score >= .8f)
            assertTrue("d=$d: tocar a lo loco no puede dar A y dio ${carpet.score}", carpet.score < .8f)
        }
    }

    // ------------------------------------------------------------------ los 7 juegos originales

    @Test fun `los siete juegos originales terminan solos y dan puntajes validos con cualquier toque`() {
        for (d in listOf(0f, .5f, 1f)) for (seed in 1L..5L) {
            val rnd = java.util.Random(seed)
            fun rf() = rnd.nextFloat()
            // Definición
            FinState(Random(seed), d).let { g ->
                var t = 0f
                while (!g.finished && t < 120f) { if (rf() < .1f) g.shoot(); g.tick(dt); t += dt }
                check("definición", g.finished, g.score)
            }
            PassState(Random(seed), d).let { g ->
                var t = 0f
                while (!g.finished && t < 120f) { if (rf() < .1f) g.tap(rf(), rf()); g.tick(dt); t += dt }
                check("pase", g.finished, g.score)
            }
            DribState(Random(seed), d).let { g ->
                var t = 0f
                while (!g.finished && t < 120f) { if (rf() < .1f) g.tap(rf()); g.tick(dt); t += dt }
                check("regate", g.finished, g.score)
            }
            DefState(Random(seed), d).let { g ->
                var t = 0f
                while (!g.finished && t < 120f) { if (rf() < .1f) g.tap(); g.tick(dt); t += dt }
                check("marca", g.finished, g.score)
            }
            GymState(Random(seed), d).let { g ->
                var t = 0f
                while (!g.finished && t < 120f) { if (rf() < .1f) g.tap(); g.tick(dt); t += dt }
                check("gimnasio", g.finished, g.score)
            }
            SprintState(Random(seed), d).let { g ->
                var t = 0f
                while (!g.finished && t < 120f) { if (rf() < .2f) g.tap(rnd.nextInt(2)); g.tick(dt); t += dt }
                check("velocidad", g.finished, g.score)
            }
            VideoState(Random(seed), d).let { g ->
                var t = 0f
                while (!g.finished && t < 240f) { if (rf() < .1f) g.tap(rf(), rf()); g.tick(dt); t += dt }
                check("video", g.finished, g.score)
            }
        }
    }

    private fun check(name: String, finished: Boolean, score: Float) {
        assertTrue("$name no terminó", finished)
        assertTrue("$name puntaje fuera de rango: $score", score in 0f..1f)
    }

    @Test fun `ningun juego se queda esperando para siempre si la persona no toca nada`() {
        for (d in listOf(0f, 1f)) {
            val s = SprintState(Random(2), d)
            val v = VideoState(Random(2), d)
            val f = FinState(Random(2), d)
            val p = PassState(Random(2), d)
            val df = DefState(Random(2), d)
            val gy = GymState(Random(2), d)
            val db = DribState(Random(2), d)
            val tab = TabataGame(Random(2), d)
            val hur = HurdlesGame(Random(2), d)
            var t = 0f
            while (t < 200f) {
                s.tick(dt); v.tick(dt); p.tick(dt); df.tick(dt); gy.tick(dt); db.tick(dt); tab.tick(dt); hur.tick(dt); f.tick(dt)
                t += dt
            }
            assertTrue("definición", f.finished)
            assertTrue("velocidad", s.finished)
            assertTrue("video", v.finished)
            assertTrue("pase", p.finished)
            assertTrue("marca", df.finished)
            assertTrue("gimnasio", gy.finished)
            assertTrue("regate", db.finished)
            assertTrue("tabata", tab.finished)
            assertTrue("vallas", hur.finished)
        }
    }

    @Test fun `un mensaje del juego se avisa aunque el texto se repita`() {
        val g = GymState(Random(1), .0f)
        val before = g.msgSeq
        g.msg = "¡Perfecta!"
        g.msg = "¡Perfecta!"
        assertEquals(before + 2, g.msgSeq)
        g.msg = ""
        assertEquals(before + 2, g.msgSeq)
    }

    // ------------------------------------------------------------------ efectos

    private fun newFx(countdown: Boolean = true) = Fx(null, countdown, 5L, lead = 0f).also { it.sound = { _, _, _ -> } }

    @Test fun `la cuenta regresiva es corta y arranca el juego recien al final`() {
        val fx = newFx()
        assertFalse(fx.ready)
        var t = 0f
        while (!fx.ready && t < 6f) { fx.tick(dt); t += dt }
        assertTrue("arrancó a los $t s", t in 0.8f..1.3f)
        assertTrue(fx.pops.any { it.text == "¡YA!" })
        assertTrue(newFx(countdown = false).ready)
    }

    @Test fun `un toque salta la cuenta regresiva y sigue el YA`() {
        val fx = newFx()
        fx.tick(dt)
        assertFalse(fx.ready)
        fx.skipCountdown()
        assertTrue(fx.ready)
        fx.tick(dt)
        assertTrue("falta el aviso de arranque", fx.pops.any { it.text == "¡YA!" })
        // Si ya arrancó, saltar no hace nada raro.
        fx.skipCountdown()
        assertTrue(fx.ready)
    }

    @Test fun `la racha sube con los aciertos, premia cada tres y se corta con un fallo`() {
        val fx = newFx(countdown = false)
        repeat(2) { fx.hit(true, .5f, .5f, "¡Bien!") }
        assertEquals(2, fx.streak)
        assertFalse(fx.pops.any { it.text.startsWith("¡RACHA") })
        fx.hit(true, .5f, .5f, "¡Bien!")
        assertEquals(3, fx.streak)
        assertTrue(fx.pops.any { it.text == "¡RACHA x3!" })
        fx.hit(false, .5f, .5f, "Fallaste")
        assertEquals(0, fx.streak)
        assertEquals(3, fx.bestStreak)
        assertEquals(3, fx.hits)
        assertEquals(1, fx.misses)
    }

    @Test fun `las particulas tienen tope, se mueven y desaparecen solas`() {
        val fx = newFx(countdown = false)
        repeat(60) { fx.burst(.5f, .5f, com.goalfromme.ui.Gold, 80) }
        fx.confetti(500)
        assertTrue("hay ${fx.sparks.size} partículas", fx.sparks.size <= 300)
        assertTrue(fx.sparks.isNotEmpty())
        var t = 0f
        while (t < 6f) { fx.tick(dt); t += dt }
        assertTrue("quedaron ${fx.sparks.size}", fx.sparks.isEmpty())
    }

    @Test fun `la sacudida se apaga sola y el destello tambien`() {
        val fx = newFx(countdown = false)
        fx.shake(1f)
        fx.flash(com.goalfromme.ui.Gold, .8f)
        fx.tick(dt)
        assertTrue(kotlin.math.abs(fx.shakeX) + kotlin.math.abs(fx.shakeY) > 0f)
        var t = 0f
        while (t < 2f) { fx.tick(dt); t += dt }
        assertEquals(0f, fx.shakeX, 1e-4f)
        assertEquals(0f, fx.flashAlpha, 1e-4f)
    }

    @Test fun `el final del juego festeja segun la nota sin romperse`() {
        for (g in listOf("A", "B", "C", "D")) newFx(false).finale(g)
    }

    // ------------------------------------------------------------------ modo calmo del entrenamiento

    private fun calmFx(countdown: Boolean = false) = Fx(null, countdown, 5L, calm = true, lead = 0f).also { it.sound = { _, _, _ -> } }

    @Test fun `en modo calmo la racha se cuenta pero no se anuncia ni se festeja`() {
        val fx = calmFx()
        // Un acierto suelta un chispazo chico, no una explosión que crece con la racha.
        fx.hit(true, .5f, .5f, "¡Bien!")
        assertTrue("un acierto soltó ${fx.sparks.size} partículas", fx.sparks.size <= 6)
        repeat(11) { fx.hit(true, .5f, .5f, "¡Bien!") }
        repeat(12) { fx.nice(.5f, .5f) }
        assertEquals(24, fx.streak)
        assertEquals(24, fx.bestStreak)
        assertEquals(24, fx.hits)
        assertFalse("hay cartel de racha", fx.pops.any { it.text.contains("RACHA", true) })
        assertEquals(0f, fx.flashAlpha, 0f)
        // Papelitos, destellos y sacudidas no existen en este modo, ni pidiéndolos directamente.
        val sparksBefore = fx.sparks.size
        fx.confetti(200)
        fx.flash(com.goalfromme.ui.Gold, 1f)
        fx.shake(1f)
        assertEquals("el confeti no debería existir", sparksBefore, fx.sparks.size)
        fx.tick(dt)
        assertEquals(0f, fx.flashAlpha, 0f)
        assertEquals(0f, fx.shakeX, 0f)
        assertEquals(0f, fx.shakeY, 0f)
    }

    @Test fun `en modo calmo un fallo corta la racha sin cartel ni sacudida y hay pocos textos a la vez`() {
        val fx = calmFx()
        repeat(5) { fx.hit(true, .5f, .5f, "¡Bien!") }
        fx.hit(false, .5f, .5f, "Fallaste")
        assertEquals(0, fx.streak)
        assertEquals(5, fx.bestStreak)
        assertFalse(fx.pops.any { it.text.contains("cortada", true) })
        assertEquals(0f, fx.flashAlpha, 0f)
        assertTrue("hay ${fx.pops.size} textos a la vez", fx.pops.size <= 2)
        // Los textos de acierto y fallo son chicos y quietos.
        assertTrue(fx.pops.all { it.quiet && it.size <= 36 })
    }

    @Test fun `en modo calmo el final de la nota solo suena y la cuenta regresiva no hace fiesta`() {
        for (g in listOf("A", "B", "C", "D")) {
            val fx = calmFx()
            fx.finale(g)
            assertTrue("sin fiesta en la $g", fx.sparks.isEmpty() && fx.pops.isEmpty() && fx.flashAlpha == 0f)
        }
        val fx = calmFx(countdown = true)
        var t = 0f
        while (!fx.ready && t < 6f) { fx.tick(dt); t += dt }
        assertTrue("arrancó a los $t s", t in 0.8f..1.3f)
        assertTrue(fx.pops.any { it.text == "¡YA!" })
        assertTrue("el ¡YA! no tira partículas", fx.sparks.isEmpty())
        assertEquals(0f, fx.flashAlpha, 0f)
    }

    @Test fun `el modo completo de los gestos del partido sigue con su fiesta`() {
        val fx = newFx(countdown = false)
        assertFalse(fx.calm)
        repeat(3) { fx.hit(true, .5f, .5f, "¡Bien!") }
        assertTrue(fx.pops.any { it.text == "¡RACHA x3!" })
        assertTrue(fx.flashAlpha > 0f)
    }

    // ------------------------------------------------------------------ traducciones

    @Test fun `todo mensaje de los juegos y de los efectos esta traducido al ingles`() {
        val keys = listOf("src/main/assets/i18n/en.tsv", "app/src/main/assets/i18n/en.tsv").map(::File).first { it.exists() }
            .readLines().mapNotNull { l -> l.indexOf('\t').takeIf { it > 0 }?.let { l.substring(0, it) } }.toSet()
        val dir = listOf("src/main/java/com/goalfromme/ui", "app/src/main/java/com/goalfromme/ui").map(::File).first { it.exists() }
        val shown = Regex("""\bmsg\s*=|\.pop\(|\bpop\(|\bannounce\(|\bhit\(|\binfo\s*=""")
        val literal = Regex(""""([^"$\\]+)"""")
        val missing = sortedSetOf<String>()
        var checked = 0
        for (name in listOf("TrainingGames.kt", "TrainingMiniA.kt", "TrainingMiniB.kt", "Fx.kt", "TouchLayer.kt", "SceneScreen.kt")) {
            val file = dir.walkTopDown().first { it.name == name }   // ui/, ui/match/ o ui/training/
            for (line in file.readLines()) {
                if (!shown.containsMatchIn(line) || line.trimStart().startsWith("//") || line.trimStart().startsWith("*")) continue
                for (m in literal.findAll(line)) {
                    val s = m.groupValues[1]
                    if (s.none { it.isLetter() } || s.length < 2) continue
                    checked++
                    if (s !in keys) missing += s
                }
            }
        }
        // Las plantillas con datos ("¡RACHA x$n!") se comprueban con su forma {0}.
        missing.removeAll { it == "¡RACHA x" }
        assertTrue("sin traducción al inglés: $missing", missing.isEmpty())
        assertTrue("¡RACHA x{0}!" in keys)
        assertTrue("el test revisó solo $checked mensajes: ¿cambió el código?", checked > 60)
    }

    // ------------------------------------------------------------------ sonidos

    private fun rawDir(): File = listOf("src/main/res/raw", "app/src/main/res/raw").map(::File).first { it.exists() }

    @Test fun `cada efecto de sonido tiene su archivo y es un WAV valido, audible y sin saturar`() {
        for (s in Sfx.entries) {
            val f = File(rawDir(), "sfx_${s.name.lowercase()}.wav")
            assertTrue("falta ${f.name}", f.exists())
            val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals("RIFF", String(ByteArray(4).also { b.get(0, it) }))
            assertEquals("WAVE", String(ByteArray(4).also { b.get(8, it) }))
            assertEquals("${f.name}: PCM", 1, b.getShort(20).toInt())
            assertEquals("${f.name}: mono", 1, b.getShort(22).toInt())
            assertEquals("${f.name}: 22050 Hz", 22050, b.getInt(24))
            assertEquals("${f.name}: 16 bits", 16, b.getShort(34).toInt())
            // Bloque "data" justo después del "fmt " de 16 bytes.
            assertEquals("data", String(ByteArray(4).also { b.get(36, it) }))
            val n = b.getInt(40) / 2
            assertEquals("${f.name}: tamaño del bloque", f.length() - 44, n * 2L)
            var peak = 0
            var energy = 0.0
            for (i in 0 until n) {
                val v = b.getShort(44 + i * 2).toInt()
                peak = maxOf(peak, kotlin.math.abs(v))
                energy += v.toDouble() * v
            }
            val secs = n / 22050f
            val rms = kotlin.math.sqrt(energy / n)
            assertTrue("${f.name}: dura $secs s", secs in 0.05f..8f)
            assertTrue("${f.name}: casi en silencio (rms $rms)", rms > 150.0)
            assertTrue("${f.name}: saturado (pico $peak)", peak < 32700)
        }
    }
}
