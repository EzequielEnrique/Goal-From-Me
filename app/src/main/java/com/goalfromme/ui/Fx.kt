package com.goalfromme.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import com.goalfromme.audio.AvSync
import com.goalfromme.audio.GameAudio
import com.goalfromme.audio.Haptics
import com.goalfromme.audio.Sfx
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/*
 * Efectos compartidos por los minijuegos de entrenamiento y la pantalla de resultado: partículas de pixel, sacudida, destello,
 * textos que saltan, racha de aciertos (sube el tono y la fiesta) y la cuenta regresiva del arranque.
 * La lógica de cada juego no sabe nada de esto: avisa "acierto" o "fallo" y este archivo se encarga de que se sienta.
 */

/** Una partícula de pixel. Posición en 0..1 del área, velocidad en áreas por segundo. */
internal class Spark(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val life: Float,
    val color: Color,
    val size: Float,
    val gravity: Float,
) {
    var age = 0f
}

/** Un texto que sube y se desvanece. [size] va en sp; [quiet] = sin rebote (el modo calmo del entrenamiento). */
internal class Pop(val text: String, val color: Color, val x: Float, val y: Float, val size: Int, val life: Float, val quiet: Boolean)

/** Último punto tocado, para que los efectos salgan de donde se tocó (juegos de un solo dedo). */
internal object LastTap {
    private var tx = .5f
    private var ty = .5f
    private var at = 0L

    fun set(nx: Float, ny: Float) {
        tx = nx.coerceIn(0f, 1f)
        ty = ny.coerceIn(0f, 1f)
        at = System.nanoTime()
    }

    /** Si el último toque fue hace un instante, sale de ahí; si no (un fallo por tiempo), del centro. */
    val x: Float get() = if (fresh()) tx else .5f
    val y: Float get() = if (fresh()) ty else .45f
    private fun fresh() = System.nanoTime() - at < 400_000_000L
}

/** Un juego que avisa sus aciertos y fallos con un mensaje: [msgSeq] sube con cada mensaje nuevo, aunque el texto se repita. */
internal abstract class MsgSource {
    var msgSeq = 0
        private set
    var msg = ""
        set(v) {
            field = v
            if (v.isNotEmpty()) msgSeq++
        }
}

/** Recuerda hasta qué mensaje de un juego ya se reaccionó. */
internal class SeqWatch {
    private var seen = 0
    fun react(fx: Fx?, seq: Int, good: Boolean, msg: String) {
        if (seq == seen) return
        seen = seq
        if (msg.isNotEmpty()) fx?.hit(good, LastTap.x, LastTap.y, msg)
    }
}

internal val Gold = Color(0xFFFFD84A)
internal val Spice = Color(0xFFFF7A1A)

/**
 * [calm]: el modo del entrenamiento. Los minijuegos se juegan con la vista en lo que pasa, así que acá no hay fiesta: nada de
 * rachas con cartel, papelitos, destellos de color ni sacudidas. Quedan el chispazo chico y el texto corto de cada acierto o
 * fallo (verde o rojo, nada más), los sonidos y la vibración. Los gestos del partido usan el modo completo.
 */
internal class Fx(
    private val view: android.view.View?,
    withCountdown: Boolean = true,
    seed: Long = 7L,
    val calm: Boolean = false,
    /** Cuánto esperan los efectos visuales al sonido que los acompaña (ver [AvSync]). Los tests usan 0. */
    private val lead: Float = AvSync.LEAD_S,
) {
    private val rnd = Random(seed)
    val sparks = ArrayList<Spark>(320)
    val pops = mutableStateListOf<Pop>()

    /** Cambia en cada cuadro: los lienzos lo leen para redibujarse. */
    val frame = mutableIntStateOf(0)

    var shakeX by mutableFloatStateOf(0f)
        private set
    var shakeY by mutableFloatStateOf(0f)
        private set
    private var shakePower = 0f
    private var clock = 0f

    var flashAlpha = 0f
        private set
    var flashColor = Color.White
        private set

    var streak = 0
        private set
    var bestStreak = 0
        private set
    var hits = 0
        private set
    var misses = 0
        private set

    /** A dónde van los sonidos (en los tests se reemplaza para no tocar el audio del teléfono). */
    var sound: (Sfx, Float, Float) -> Unit = { s, gain, rate -> GameAudio.play(s, gain, rate) }

    private fun sfx(s: Sfx, gain: Float = 1f, rate: Float = 1f) = sound(s, gain, rate)

    /** Lo que se ve espera [lead] segundos: el sonido (y la vibración) salen primero. */
    private val queued = ArrayList<FloatArray>()
    private val queuedFx = ArrayList<() -> Unit>()

    private fun visual(block: () -> Unit) {
        if (lead <= 0f) { block(); return }
        queued += floatArrayOf(lead)
        queuedFx += block
    }

    private fun runQueued(dt: Float) {
        if (queued.isEmpty()) return
        var i = 0
        val due = ArrayList<() -> Unit>()
        while (i < queued.size) {
            queued[i][0] -= dt
            if (queued[i][0] <= 0f) {
                due += queuedFx[i]
                queued.removeAt(i)
                queuedFx.removeAt(i)
            } else i++
        }
        due.forEach { it() }
    }

    /** Segundos que faltan para que arranque el juego (0 = ya está en marcha). */
    var countdown by mutableFloatStateOf(if (withCountdown) COUNT_TOTAL else 0f)
        private set
    private var lastBeat = if (withCountdown) 4 else 0

    /** Un toque durante la cuenta regresiva la salta: salta directo al "¡YA!". */
    fun skipCountdown() {
        if (countdown > READY_AT) countdown = READY_AT
    }

    /** ¿Ya se puede jugar? (Lo mira el cuadro del juego para no avanzar durante la cuenta.) */
    val ready: Boolean get() = countdown <= READY_AT

    fun tick(dt: Float) {
        clock += dt
        runQueued(dt)
        if (countdown > 0f) {
            countdown = max(0f, countdown - dt)
            // 3, 2, 1, ¡YA!
            val beat = when {
                countdown > COUNT_TOTAL - BEAT -> 3
                countdown > COUNT_TOTAL - 2f * BEAT -> 2
                countdown > READY_AT -> 1
                else -> 0
            }
            if (beat != lastBeat) {
                lastBeat = beat
                if (beat == 0) {
                    announce("¡YA!", .45f)
                    sfx(Sfx.GO)
                    flash(Color.White, .35f)
                    if (!calm) burst(.5f, .45f, Gold, 26, 1.0f, .016f)
                    view?.let { if (calm) Haptics.tick(it) else Haptics.big(it) }
                } else {
                    popSized("$beat", Color.White, .5f, .45f, 62, BEAT + .1f)
                    sfx(Sfx.BEEP, rate = 1f + (3 - beat) * .12f)
                    view?.let { Haptics.tick(it) }
                }
            }
        }
        // Sacudida: el temblor se apaga rápido.
        shakePower = max(0f, shakePower - dt * 2.6f)
        val k = shakePower * shakePower
        shakeX = (sin(clock * 83f) + sin(clock * 47f + 1f)) * .5f * k * 18f
        shakeY = (cos(clock * 71f) + sin(clock * 59f + 2f)) * .5f * k * 14f
        flashAlpha = max(0f, flashAlpha - dt * 2.4f)
        // Partículas.
        var i = 0
        while (i < sparks.size) {
            val s = sparks[i]
            s.age += dt
            if (s.age >= s.life) {
                sparks[i] = sparks[sparks.size - 1]
                sparks.removeAt(sparks.size - 1)
                continue
            }
            s.vy += s.gravity * dt
            s.x += s.vx * dt
            s.y += s.vy * dt
            i++
        }
        frame.intValue++
    }

    // ------------------------------------------------------------------ efectos sueltos

    fun burst(x: Float, y: Float, color: Color, count: Int, speed: Float = .6f, size: Float = .012f, gravity: Float = .9f, life: Float = .8f) =
        visual { burstNow(x, y, color, count, speed, size, gravity, life) }

    private fun burstNow(x: Float, y: Float, color: Color, count: Int, speed: Float, size: Float, gravity: Float, life: Float) {
        repeat(count) {
            if (sparks.size >= 300) return
            val a = rnd.nextFloat() * 2f * PI.toFloat()
            val v = speed * (.25f + rnd.nextFloat() * .75f)
            val tint = if (rnd.nextFloat() < .22f) Color.White else color
            sparks += Spark(x, y, cos(a) * v, sin(a) * v - speed * .25f, life * (.55f + rnd.nextFloat() * .6f), tint, size * (.6f + rnd.nextFloat() * .9f), gravity)
        }
    }

    /** Lluvia de papelitos desde arriba (rachas, notas altas). */
    fun confetti(count: Int = 70) {
        if (calm) return
        visual { confettiNow(count) }
    }

    private fun confettiNow(count: Int) {
        val colors = listOf(C.Lime, Gold, Spice, C.Sky, Color.White, Color(0xFFFF5A8A))
        repeat(count) {
            if (sparks.size >= 300) return
            sparks += Spark(rnd.nextFloat(), -.04f - rnd.nextFloat() * .1f, (rnd.nextFloat() - .5f) * .25f, .15f + rnd.nextFloat() * .3f, 1.6f + rnd.nextFloat() * .9f, colors[rnd.nextInt(colors.size)], .011f + rnd.nextFloat() * .01f, .35f)
        }
    }

    fun shake(power: Float) {
        if (calm) return
        visual { shakePower = max(shakePower, power.coerceIn(0f, 1f)) }
    }

    fun flash(color: Color, alpha: Float) {
        if (calm) return
        visual {
            flashColor = color
            flashAlpha = max(flashAlpha, alpha)
        }
    }

    /** Un texto que salta. En modo calmo es más chico, sin rebote, y no se juntan más de dos a la vez. */
    fun pop(text: String, color: Color, x: Float = .5f, y: Float = .4f, big: Boolean = false, life: Float = .95f) =
        popSized(text, color, x, y, if (big) 62 else if (calm) 26 else 34, life)

    private fun popSized(text: String, color: Color, x: Float, y: Float, size: Int, life: Float) = visual {
        if (pops.size >= (if (calm) 2 else 6)) pops.removeAt(0)
        pops += Pop(text, color, x.coerceIn(.18f, .82f), y.coerceIn(.14f, .82f), size, life, calm)
    }

    /** Un aviso del juego (¡YA!, ¡FIN!): grande y dorado en la fiesta; blanco, de tamaño medio y quieto en el entrenamiento. */
    fun announce(text: String, y: Float = .42f) {
        if (calm) popSized(text, Color.White, .5f, y, 36, 1f) else popSized(text, Gold, .5f, y, 62, 1f)
    }

    // ------------------------------------------------------------------ lo que se siente al jugar

    /**
     * Un acierto o un fallo del juego, en el punto ([x], [y]) del área. Encadena rachas: cada acierto seguido suena más agudo,
     * dispara más partículas, y cada tres hay premio (papelitos y "¡RACHA!").
     */
    fun hit(good: Boolean, x: Float, y: Float, text: String) {
        if (calm) { calmHit(good, x, y, text); return }
        if (good) {
            hits++
            streak++
            bestStreak = max(bestStreak, streak)
            val s = min(streak, 10)
            val big = streak >= 5 || text.contains("ÁNGULO", true) || text.contains("perfect", true) || text.contains("limpio", true)
            burst(x, y, if (big) Gold else C.Lime, 9 + 3 * s + (if (big) 10 else 0), .55f + .05f * s, .012f + .001f * s)
            sfx(if (big) Sfx.PERFECT else Sfx.GOOD, rate = 1f + .035f * s)
            view?.let { if (big) Haptics.big(it) else Haptics.good(it) }
            pop(text, if (big) Gold else C.Lime, x, y - .06f, big = big)
            if (streak >= 3 && streak % 3 == 0) {
                pop("¡RACHA x$streak!", Gold, .5f, .22f, big = true, life = 1.15f)
                sfx(Sfx.COMBO, rate = min(1.3f, 1f + .02f * streak))
                confetti(40 + 6 * min(streak, 12))
                flash(Gold, .22f)
                shake(.35f)
            }
        } else {
            misses++
            if (streak >= 3) pop("Racha cortada", Color(0xFFFFB020), .5f, .25f, life = .9f)
            streak = 0
            burst(x, y, Bad, 14, .5f, .011f)
            shake(.55f)
            flash(Bad, .28f)
            sfx(Sfx.BAD)
            view?.let { Haptics.bad(it) }
            pop(text, Bad, x, y - .06f)
        }
    }

    /**
     * Un acierto o un fallo en el entrenamiento: un chispazo chico, un texto corto (verde si salió bien, rojo si no), el sonido
     * y la vibración. La racha se sigue contando (el tono del acierto sube con ella) pero no se anuncia ni se festeja.
     */
    private fun calmHit(good: Boolean, x: Float, y: Float, text: String) {
        if (good) {
            hits++
            streak++
            bestStreak = max(bestStreak, streak)
            val clean = text.contains("ÁNGULO", true) || text.contains("perfect", true) || text.contains("limpio", true)
            burst(x, y, C.Lime, 6, .4f, .01f, life = .5f)
            sfx(if (clean) Sfx.PERFECT else Sfx.GOOD, rate = 1f + .03f * min(streak, 10))
            view?.let { Haptics.good(it) }
            pop(text, C.Lime, x, y - .06f)
        } else {
            misses++
            streak = 0
            burst(x, y, Bad, 6, .4f, .01f, life = .5f)
            sfx(Sfx.BAD)
            view?.let { Haptics.bad(it) }
            pop(text, Bad, x, y - .06f)
        }
    }

    /**
     * Un acierto chico y frecuente (una fila esquivada, un paso bien dado): un chispazo y un "tic" que sube de tono, sin texto.
     * Cada cinco hay premio (en el entrenamiento, solo el tic).
     */
    fun nice(x: Float, y: Float) {
        hits++
        streak++
        bestStreak = max(bestStreak, streak)
        if (calm) {
            sfx(Sfx.TAP, .7f, 1f + .03f * min(streak, 16))
            return
        }
        burst(x, y, C.Lime, 5, .35f, .009f, life = .5f)
        sfx(Sfx.TAP, .8f, 1f + .03f * min(streak, 16))
        if (streak >= 5 && streak % 5 == 0) {
            pop("¡RACHA x$streak!", Gold, .5f, .24f, big = true, life = 1.1f)
            sfx(Sfx.COMBO, rate = min(1.3f, 1f + .02f * streak))
            confetti(30 + 4 * min(streak, 15))
            flash(Gold, .18f)
            view?.let { Haptics.good(it) }
        }
    }

    /** Final del juego según la nota: fiesta en la A, festejo en la B, silencio en la D. */
    fun finale(letter: String) {
        if (calm) {
            // Solo el sonido y la vibración: la nota ya se ve enorme en la pantalla.
            when (letter) {
                "A" -> { sfx(Sfx.PERFECT); view?.let { Haptics.good(it) } }
                "B" -> { sfx(Sfx.GOOD); view?.let { Haptics.good(it) } }
                "C" -> sfx(Sfx.TAP, rate = .8f)
                else -> { sfx(Sfx.BAD, .8f); view?.let { Haptics.bad(it) } }
            }
            return
        }
        when (letter) {
            "A" -> {
                confetti(140)
                burst(.5f, .35f, Gold, 60, 1.1f, .016f)
                flash(Gold, .5f)
                shake(.7f)
                sfx(Sfx.PERFECT)
                sfx(Sfx.COMBO, .8f, .9f)
                view?.let { Haptics.big(it) }
            }
            "B" -> {
                confetti(70)
                flash(C.Sky, .3f)
                sfx(Sfx.GOOD)
                view?.let { Haptics.good(it) }
            }
            "C" -> sfx(Sfx.TAP, rate = .8f)
            else -> {
                shake(.4f)
                sfx(Sfx.BAD, .8f)
                view?.let { Haptics.bad(it) }
            }
        }
    }

    companion object {
        /** La cuenta regresiva dura poco más de un segundo: tres avisos de [BEAT] segundos y el "¡YA!" ([READY_AT]). */
        const val BEAT = .28f
        const val READY_AT = .2f
        const val COUNT_TOTAL = 3 * BEAT + READY_AT
    }
}

internal val LocalFx = staticCompositionLocalOf<Fx?> { null }

@Composable
internal fun rememberFx(withCountdown: Boolean = true, seed: Long = 7L, calm: Boolean = false): Fx {
    val view = LocalView.current
    return remember { Fx(view, withCountdown, seed, calm) }
}

/**
 * Pone los efectos alrededor de [content]: lo sacude, dibuja partículas y destellos encima, muestra los textos que saltan y,
 * durante la cuenta regresiva, se come los toques para que nadie juegue antes de tiempo.
 */
@Composable
internal fun FxHost(fx: Fx, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    LaunchedEffect(fx) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { n ->
                fx.tick(((n - last) / 1_000_000_000f).coerceIn(0f, .05f))
                last = n
            }
        }
    }
    val locked by remember(fx) { derivedStateOf { !fx.ready } }
    Box(modifier) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            translationX = fx.shakeX
            translationY = fx.shakeY
        }) { content() }
        Canvas(Modifier.fillMaxSize()) {
            fx.frame.intValue
            if (fx.flashAlpha > 0f) drawRect(fx.flashColor.copy(alpha = fx.flashAlpha.coerceAtMost(.8f)), Offset.Zero, size)
            val u = size.height
            for (s in fx.sparks) {
                val fade = 1f - s.age / s.life
                val px = max(2f, (s.size * u) / 2f).toInt() * 2f
                drawRect(s.color.copy(alpha = (fade * 1.6f).coerceIn(0f, 1f)), Offset(s.x * size.width - px / 2, s.y * size.height - px / 2), Size(px, px))
            }
        }
        FxPops(fx)
        if (locked) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val changes = awaitPointerEvent().changes
                        // El toque no llega al juego (no patea ni salta antes de tiempo), pero salta la cuenta.
                        if (changes.any { it.changedToDown() }) fx.skipCountdown()
                        changes.forEach { it.consume() }
                    }
                }
            })
        }
    }
}

@Composable
private fun FxPops(fx: Fx) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        for (p in fx.pops) PopView(fx, p, w, h)
    }
}

@Composable
private fun PopView(fx: Fx, p: Pop, w: Int, h: Int) {
    val t = remember(p) { Animatable(0f) }
    LaunchedEffect(p) {
        t.animateTo(1f, tween((p.life * 1000).toInt(), easing = LinearEasing))
        fx.pops.remove(p)
    }
    val fontSize = p.size.sp
    Text(
        p.text,
        style = T.Display.copy(fontSize = fontSize, color = p.color, lineHeight = fontSize),
        modifier = Modifier
            .layout { m, _ ->
                val pl = m.measure(Constraints())
                layout(pl.width, pl.height) { pl.place((p.x * w - pl.width / 2f).toInt(), (p.y * h - pl.height / 2f).toInt()) }
            }
            .graphicsLayer {
                val k = t.value
                // Entra con un rebote (se pasa de tamaño y vuelve), sube un poco y se desvanece al final. El modo calmo no rebota:
                // aparece quieto y se va apagando.
                val pop = if (p.quiet) 1f else if (k < .18f) .4f + 0.95f * (k / .18f) else if (k < .32f) 1.35f - .35f * ((k - .18f) / .14f) else 1f
                scaleX = pop
                scaleY = pop
                translationY = -k * (if (p.size >= 50) 26f else if (p.quiet) 28f else 60f)
                alpha = 1f - ((k - (if (p.quiet) .45f else .65f)) / (if (p.quiet) .55f else .35f)).coerceIn(0f, 1f)
            },
    )
}

/** Escala para que algo "palpite" con el tiempo: 1 en reposo, hasta 1+[amp] en el pico. */
internal fun pulse(t: Float, hz: Float, amp: Float): Float = 1f + amp * (.5f + .5f * sin(t * hz * 2f * PI.toFloat()))

internal fun smooth(a: Float, b: Float, x: Float): Float {
    val k = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return k * k * (3f - 2f * k)
}

internal fun near(a: Float, b: Float, eps: Float) = abs(a - b) <= eps
