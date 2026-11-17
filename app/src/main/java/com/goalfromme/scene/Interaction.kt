package com.goalfromme.scene

import com.goalfromme.model.Attr
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random
import kotlinx.serialization.Serializable

/*
 * Gestos en las jugadas.
 *
 * Cuando hay una ocasión, la jugada se detiene en el momento clave y le pide algo a la persona: pegarle a tiempo,
 * mantener apretado para dar la fuerza justa, dibujar la gambeta con el dedo o machacar la pantalla para correr.
 * Cada gesto termina en una NOTA de 0 a 1 ([Interaction.quality]); la jugada la usa para achicar o agrandar el error
 * que ya salía de las estadísticas (ver `SceneSim`). Las estadísticas siguen mandando: un jugador mejor tiene zonas
 * buenas más anchas y gestos más tolerantes, y una nota media da más o menos lo mismo que no tocar nada.
 *
 * Este archivo no usa nada de Android: se prueba en el teléfono y en los tests igual.
 */

/** Qué se le pide a la persona con los dedos. */
enum class TouchKind { TIMING, HOLD, TRACE, MASH, AIM }

/** Cómo salió un gesto, de mejor a peor. */
enum class Grade(val label: String) {
    PERFECT("¡PERFECTO!"), GOOD("¡BIEN!"), OK("JUSTO"), POOR("FLOJO"), FAIL("¡FALLASTE!");

    companion object {
        fun of(q: Float) = when {
            q >= .88f -> PERFECT
            q >= .62f -> GOOD
            q >= .38f -> OK
            q >= .12f -> POOR
            else -> FAIL
        }
    }
}

/** Lo que queda anotado de un gesto ya resuelto: va al resultado de la jugada. */
@Serializable
data class TouchNote(val what: String, val verdict: String, val grade: Grade, val quality: Float, val kind: TouchKind = TouchKind.TIMING) {
    companion object {
        /**
         * ¿La ejecución fue perfecta? Sí si todos los gestos salieron clavados o, al menos, el decisivo (el último que no es
         * la carrera: el remate, el pase, el quite). Una ejecución perfecta nunca resta nota: si la jugada igual salió mal
         * (el arquero la sacó, el rival tuvo suerte) no es culpa de quien la hizo bien.
         */
        fun flawless(notes: List<TouchNote>): Boolean {
            if (notes.isEmpty()) return false
            if (notes.all { it.grade == Grade.PERFECT }) return true
            val decisive = notes.lastOrNull { it.kind != TouchKind.MASH } ?: return false
            return decisive.grade == Grade.PERFECT
        }
    }
}

/** Los números que se retocan para equilibrar los gestos. */
object TouchTuning {
    /** Cuánto del ancho de la zona buena es "perfecto". */
    const val PERFECT_FRAC = .35f

    /** Un gesto con nota 0 multiplica el error del remate por esto; con nota 1, por [SIGMA_BEST]. Nota ~0,41 = igual que sin tocar. */
    const val SIGMA_WORST = 1.9f
    const val SIGMA_BEST = .4f

    /** Multiplicador del error (la "dispersión") de un tiro o pase según la nota del gesto. */
    fun sigmaMul(q: Float): Float = SIGMA_WORST * (SIGMA_BEST / SIGMA_WORST).pow(q.coerceIn(0f, 1f))

    /** Cuánto se mueve una probabilidad según la nota: positivo si salió bien. 0,45 es el punto neutro. */
    fun swing(q: Float, scale: Float): Float = (q - .45f) * scale

    /** Gambeta: desde esta nota el trazo cuenta como "salió" (y se ve la habilidad); por debajo de [TRACE_FAIL] se "leyó" y se pierde. */
    const val TRACE_OK = .5f
    const val TRACE_FAIL = .25f

    /** Velocidad al correr: sin tocar nada [RUN_MIN]; machacando a tope [RUN_MIN] + [RUN_SPAN]. */
    const val RUN_MIN = .93f
    const val RUN_SPAN = .30f

    /** Linealmente de a a b. */
    fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)
}

/**
 * Un gesto. Las coordenadas de los dedos llegan normalizadas (x e y de 0 a 1 sobre el área donde se juega) y
 * [aspect] es ancho/alto de esa área, para no medir distancias torcidas.
 */
abstract class Interaction(
    val kind: TouchKind,
    /** Cómo se llama en el resumen ("Remate", "Pase"…). */
    val label: String,
    /** Lo que se lee grande ("¡PÉGALE!"). */
    val title: String,
    /** La instrucción corta. */
    val hint: String,
) {
    /** ¿La jugada se queda quieta mientras se hace el gesto? (Correr no la frena.) */
    open val freezes: Boolean get() = true

    var done = false
        private set

    /** 0 = fallo total, 1 = perfecto. */
    var quality = 0f
        private set

    /** En el pase: de -1 (corto) a +1 (largo). */
    var signed = 0f
        private set
    var verdict = ""
        private set

    /** Segundos desde que se pidió. */
    var age = 0f
        private set
    var aspect = .6f

    /** Si pasa tanto tiempo sin hacer nada, el gesto se resuelve solo. */
    protected open val patience: Float get() = 6f

    /** ¿Se está haciendo el gesto (dibujando, cargando)? Mientras tanto no se corta por tiempo. */
    protected open val busy: Boolean get() = false

    /**
     * Segundos en que los toques todavía no cuentan. Si el gesto llega mientras se machacaba para correr, el dedo sigue
     * tocando un instante por reflejo: esos toques no tienen que contar como respuesta.
     */
    var armDelay = 0f

    val grade: Grade get() = Grade.of(quality)

    fun tick(dt: Float) {
        if (done) return
        age += dt
        step(dt)
        if (!done && age >= patience && !busy) timeOut()
    }

    protected abstract fun step(dt: Float)
    protected abstract fun timeOut()
    open fun down(x: Float, y: Float) {}
    open fun move(x: Float, y: Float) {}
    open fun up(x: Float, y: Float) {}

    protected fun resolve(q: Float, text: String? = null, signed: Float = 0f) {
        if (done) return
        quality = q.coerceIn(0f, 1f)
        this.signed = signed.coerceIn(-1f, 1f)
        verdict = text ?: Grade.of(quality).label
        done = true
    }

    fun note() = TouchNote(label, verdict, grade, quality, kind)

    /** El sprint se corta donde está si llega otro gesto: cuenta lo que se alcanzó a hacer. */
    open fun cutShort() {
        if (!done) timeOut()
    }
}

/** Qué tan buena es una pulsación a distancia [d] del punto justo, con una zona buena de ±[half]. */
internal fun windowQuality(d: Float, half: Float): Float {
    val perfect = half * TouchTuning.PERFECT_FRAC
    if (d <= perfect) return 1f
    // La zona dibujada es el límite de la nota: adentro va de PERFECTO a BIEN; afuera nunca pasa de FLOJO.
    if (d <= half) return TouchTuning.lerp(1f, .62f, (d - perfect) / (half - perfect))
    return (1f - (d - half) / half).coerceIn(0f, 1f) * .37f
}

// ------------------------------------------------------------------------------------------------ timing

/**
 * Tocar en el momento justo. Dos formas:
 *  - barra: un cursor va y viene y hay que tocar cuando pasa por la zona verde (remates);
 *  - aro: un aro se cierra sobre un círculo y hay que tocar cuando lo alcanza (saltos y quites).
 */
class TimingInteraction(
    label: String,
    title: String,
    hint: String,
    difficulty: Float,
    /** Mitad del ancho de la zona buena, de 0 a 1. */
    val half: Float,
    seed: Long,
    val ring: Boolean = false,
) : Interaction(TouchKind.TIMING, label, title, hint) {
    private val rnd = Random(seed)
    val perfect = half * TouchTuning.PERFECT_FRAC

    /** Dónde está la zona buena (0..1). */
    val sweet: Float

    /** Dónde va el cursor (0..1); en el aro, cuánto se cerró. */
    var cursor: Float
        private set
    private var dir = 1f
    private val speed: Float

    /** Hasta que no pasa este ratito los toques no cuentan: evita que un toque anterior dispare el gesto. */
    val armed: Boolean get() = age >= max(ARM, armDelay)

    /** Hacia dónde y qué tan rápido va el cursor (barras por segundo): sirve para dibujarle una estela. */
    val velocity: Float get() = if (ring) speed else dir * speed

    init {
        if (ring) {
            sweet = .84f
            speed = 1f / TouchTuning.lerp(1.35f, .9f, difficulty)
            cursor = 0f
        } else {
            sweet = .3f + rnd.nextFloat() * .4f
            speed = TouchTuning.lerp(.85f, 1.55f, difficulty)
            // Empieza del lado contrario a la zona, para que se vea el movimiento antes de llegar.
            cursor = if (sweet < .5f) .75f + rnd.nextFloat() * .2f else .05f + rnd.nextFloat() * .2f
            dir = if (cursor > .5f) -1f else 1f
        }
    }

    /** Hasta dónde sigue el aro antes de darse por perdido. */
    private val lastCall: Float get() = min(1.2f, sweet + half * 3f)

    override fun step(dt: Float) {
        if (ring) {
            cursor += speed * dt
            if (cursor >= lastCall) resolve(0f, "¡TARDE!")
        } else {
            cursor += dir * speed * dt
            if (cursor >= 1f) {
                cursor = 1f
                dir = -1f
            } else if (cursor <= 0f) {
                cursor = 0f
                dir = 1f
            }
        }
    }

    override fun down(x: Float, y: Float) {
        if (done || !armed) return
        val d = abs(cursor - sweet)
        val q = windowQuality(d, half)
        val text = when {
            ring && q < .38f -> if (cursor < sweet) "¡PRONTO!" else "¡TARDE!"
            else -> null
        }
        resolve(q, text)
    }

    override fun timeOut() = resolve(.08f, "¡TARDE!")

    private companion object {
        const val ARM = .25f
    }
}

// ------------------------------------------------------------------------------------------------ mantener

/** Mantener apretado para cargar la fuerza y soltar dentro de la zona: si se queda corto o se pasa, el pase sale mal. */
class HoldInteraction(
    label: String,
    title: String,
    hint: String,
    /** Hasta dónde hay que cargar (0..1): depende de lo lejos que está el compañero. */
    val target: Float,
    val half: Float,
    private val fillTime: Float = 1.15f,
) : Interaction(TouchKind.HOLD, label, title, hint) {
    val perfect = half * TouchTuning.PERFECT_FRAC
    var level = 0f
        private set
    var holding = false
        private set

    override val patience: Float get() = 4.5f

    override fun step(dt: Float) {
        if (!holding) return
        level += dt / fillTime
        if (level >= 1f) {
            level = 1f
            release()
        }
    }

    override val busy: Boolean get() = holding

    override fun down(x: Float, y: Float) {
        if (!done && age >= armDelay) holding = true
    }

    override fun up(x: Float, y: Float) {
        if (holding && !done) release()
    }

    private fun release() {
        holding = false
        val d = level - target
        val q = windowQuality(abs(d), half)
        val text = when {
            abs(d) <= half -> null
            d < 0f -> "¡CORTO!"
            else -> "¡LARGO!"
        }
        resolve(q, text, d / .45f)
    }

    override fun timeOut() {
        if (holding) release() else resolve(.1f, "SIN FUERZA", -.6f)
    }
}

// ------------------------------------------------------------------------------------------------ trazar

/** Las formas que se dibujan con el dedo. Los puntos están en una caja de 0 a 1 (y hacia abajo). */
enum class TraceShape(val gesture: String, val directional: Boolean, val seconds: Float, val strictness: Float) {
    CIRCLE("un círculo", false, 2.7f, 1f),
    DOWN("una raya hacia abajo", true, 1.5f, .8f),
    ZIGZAG("una Z", true, 3.1f, 1f),
    DIAG_R("una diagonal", true, 1.6f, .85f),
    DIAG_L("una diagonal", true, 1.6f, .85f);

    /** Pares x,y de la guía. */
    fun points(): FloatArray = when (this) {
        CIRCLE -> FloatArray(2 * 29) { i ->
            val a = -Math.PI / 2 + 2 * Math.PI * (i / 2) / 28
            (if (i % 2 == 0) .5 + .4 * Math.cos(a) else .5 + .4 * Math.sin(a)).toFloat()
        }
        DOWN -> floatArrayOf(.5f, .06f, .5f, .94f)
        ZIGZAG -> floatArrayOf(.12f, .12f, .88f, .12f, .12f, .88f, .88f, .88f)
        DIAG_R -> floatArrayOf(.12f, .88f, .88f, .12f)
        DIAG_L -> floatArrayOf(.88f, .88f, .12f, .12f)
    }
}

/**
 * Dibujar una forma con el dedo siguiendo una guía. La nota sale de qué tan cerca quedó el trazo de la guía (en las dos
 * direcciones: que no se haya salido y que no haya dejado partes sin hacer), y de que se haya dibujado en el sentido
 * correcto cuando importa.
 */
class TraceInteraction(
    label: String,
    title: String,
    hint: String,
    val shape: TraceShape,
    /** Cuánto error aguanta (en unidades de la caja de la guía). Más alto = más permisivo. */
    private val tolerance: Float,
    /** Segundos para dibujar desde que se apoya el dedo. */
    private val drawTime: Float,
) : Interaction(TouchKind.TRACE, label, title, hint) {
    val guide: FloatArray = shape.points()

    /** La guía como puntos parejos, lista para dibujarla punteada. */
    val guideDots: FloatArray = resample(guide, 64)

    /** El trazo del dedo, en coordenadas del área (x e y de 0 a 1). */
    val sx = ArrayList<Float>()
    val sy = ArrayList<Float>()
    var drawing = false
        private set
    private var startedAt = 0f

    override val patience: Float get() = 6f + drawTime
    override val busy: Boolean get() = drawing

    /** Tiempo que le queda para dibujar (1 = recién apoyó, 0 = se acabó). */
    val timeLeft: Float get() = if (!drawing) 1f else (1f - (age - startedAt) / drawTime).coerceIn(0f, 1f)

    /** La caja de la guía ocupa este lado, en unidades del lado más corto del área. */
    private fun boxW() = if (aspect < 1f) SIDE else SIDE / aspect
    private fun boxH() = if (aspect < 1f) SIDE * aspect else SIDE

    /** De caja (0..1) a área. */
    fun areaX(u: Float) = .5f + (u - .5f) * boxW()
    fun areaY(v: Float) = .5f + (v - .5f) * boxH()

    override fun down(x: Float, y: Float) {
        if (done || drawing || age < armDelay) return
        drawing = true
        startedAt = age
        sx.clear()
        sy.clear()
        sx += x
        sy += y
    }

    override fun move(x: Float, y: Float) {
        if (!drawing || done) return
        val n = sx.size
        // Un punto nuevo solo si el dedo se movió algo: el trazo queda liviano.
        if (n == 0 || hypot((x - sx[n - 1]) * aspect, y - sy[n - 1]) > .004f) {
            sx += x
            sy += y
        }
    }

    override fun up(x: Float, y: Float) {
        if (!drawing || done) return
        move(x, y)
        if (sx.size < 4) {
            // Fue un toque, no un dibujo: se vuelve a intentar.
            drawing = false
            sx.clear()
            sy.clear()
            return
        }
        evaluate()
    }

    override fun step(dt: Float) {
        if (drawing && age - startedAt >= drawTime) evaluate()
    }

    override fun timeOut() = resolve(0f, "¡TE LEYÓ!")

    private fun evaluate() {
        drawing = false
        if (sx.size < 3) {
            resolve(0f, "¡TE LEYÓ!")
            return
        }
        // A la caja de la guía, donde las distancias son iguales en x y en y.
        val bw = boxW()
        val bh = boxH()
        val stroke = FloatArray(sx.size * 2)
        for (i in sx.indices) {
            stroke[2 * i] = (sx[i] - .5f) / bw + .5f
            stroke[2 * i + 1] = (sy[i] - .5f) / bh + .5f
        }
        // Una raya simple se calca fácil: aguanta menos error que un círculo o una Z.
        val q = score(guide, stroke, tolerance * shape.strictness, shape.directional)
        resolve(
            q,
            when {
                q >= .88f -> "¡PERFECTO!"
                q >= TouchTuning.TRACE_OK -> "¡BIEN!"
                q >= TouchTuning.TRACE_FAIL -> "A MEDIAS"
                else -> "¡TE LEYÓ!"
            },
        )
    }

    companion object {
        const val SIDE = .62f
        private const val N = 24

        /** Nota (0..1) de un trazo contra una guía, ambos como pares x,y en la misma caja. */
        fun score(guide: FloatArray, stroke: FloatArray, tolerance: Float, directional: Boolean): Float {
            val g = resample(guide, N)
            val s = resample(stroke, N)
            var cov = 0f
            var covMax = 0f
            for (i in 0 until N) {
                val d = distToPolyline(g[2 * i], g[2 * i + 1], stroke)
                cov += d
                covMax = max(covMax, d)
            }
            cov /= N
            var prec = 0f
            var precMax = 0f
            for (i in 0 until N) {
                val d = distToPolyline(s[2 * i], s[2 * i + 1], guide)
                prec += d
                precMax = max(precMax, d)
            }
            prec /= N
            // Tanto lo que se salió del dibujo como lo que dejó sin hacer. Los peores puntos pesan mucho: un hueco sin
            // dibujar (medio círculo) o una forma distinta (una Z donde se pedía una raya) no pasan por parecidos.
            val err = .3f * cov + .15f * prec + .35f * covMax + .2f * precMax
            var q = (1f - err / tolerance).coerceIn(0f, 1f).pow(1.1f)
            if (directional) {
                val d0 = hypot(s[0] - guide[0], s[1] - guide[1])
                val dEnd = hypot(s[0] - guide[guide.size - 2], s[1] - guide[guide.size - 1])
                if (dEnd < d0) q *= .25f
            }
            return q
        }

        /** [n] puntos a igual distancia a lo largo del recorrido. */
        fun resample(p: FloatArray, n: Int): FloatArray {
            val m = p.size / 2
            val out = FloatArray(n * 2)
            if (m == 0) return out
            var total = 0f
            for (i in 1 until m) total += hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1])
            if (total < 1e-5f) {
                for (i in 0 until n) {
                    out[2 * i] = p[0]
                    out[2 * i + 1] = p[1]
                }
                return out
            }
            var seg = 1
            var segStart = 0f
            var segLen = hypot(p[2] - p[0], p[3] - p[1])
            for (k in 0 until n) {
                val target = total * k / (n - 1)
                while (seg < m - 1 && segStart + segLen < target) {
                    segStart += segLen
                    seg++
                    segLen = hypot(p[2 * seg] - p[2 * seg - 2], p[2 * seg + 1] - p[2 * seg - 1])
                }
                val t = if (segLen < 1e-6f) 0f else ((target - segStart) / segLen).coerceIn(0f, 1f)
                out[2 * k] = p[2 * seg - 2] + (p[2 * seg] - p[2 * seg - 2]) * t
                out[2 * k + 1] = p[2 * seg - 1] + (p[2 * seg + 1] - p[2 * seg - 1]) * t
            }
            return out
        }

        /** Distancia del punto a la poligonal. */
        fun distToPolyline(px: Float, py: Float, poly: FloatArray): Float {
            val m = poly.size / 2
            if (m == 1) return hypot(px - poly[0], py - poly[1])
            var best = Float.MAX_VALUE
            for (i in 0 until m - 1) {
                val ax = poly[2 * i]
                val ay = poly[2 * i + 1]
                val dx = poly[2 * i + 2] - ax
                val dy = poly[2 * i + 3] - ay
                val l2 = dx * dx + dy * dy
                val t = if (l2 < 1e-9f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
                best = min(best, hypot(px - (ax + dx * t), py - (ay + dy * t)))
            }
            return best
        }
    }
}

// ------------------------------------------------------------------------------------------------ machacar

/** Tocar rápido, rápido, rápido: el jugador corre más cuanto más ritmo se le da. Dura [duration] segundos y no frena la jugada. */
class MashInteraction(
    label: String,
    title: String,
    hint: String,
    val duration: Float,
    /** Toques por segundo para llegar al máximo. */
    val target: Float,
) : Interaction(TouchKind.MASH, label, title, hint) {
    override val freezes: Boolean get() = false
    override val patience: Float get() = duration + 1f

    /** El ritmo de ahora, de 0 a 1. */
    var energy = 0f
        private set
    var taps = 0
        private set

    /** Segundos desde el último toque (para animar). */
    var sinceTap = 9f
        private set
    private val stamps = ArrayList<Float>()
    private var sum = 0f

    val speedFactor: Float get() = TouchTuning.RUN_MIN + TouchTuning.RUN_SPAN * energy

    /** Cuánto del tiempo pasó. */
    val progress: Float get() = (age / duration).coerceIn(0f, 1f)

    override fun step(dt: Float) {
        sinceTap += dt
        stamps.removeAll { it < age - WINDOW }
        val e = (stamps.size / WINDOW / target).coerceIn(0f, 1f)
        energy += (e - energy) * min(1f, dt * 9f)
        sum += energy * dt
        if (age >= duration) finishRun()
    }

    override fun down(x: Float, y: Float) {
        if (done) return
        taps++
        stamps += age
        sinceTap = 0f
    }

    private fun finishRun() {
        // Llenar el ritmo lleva un instante, así que con ~85% de promedio ya es nota máxima.
        val q = (sum / max(age, .01f) / .85f).coerceIn(0f, 1f)
        resolve(
            q,
            when {
                q >= .88f -> "¡A TOPE!"
                q >= .62f -> "¡BUEN PIQUE!"
                q >= .38f -> "¡MÁS RÁPIDO!"
                else -> "SIN PIQUE"
            },
        )
    }

    override fun timeOut() = finishRun()

    private companion object {
        const val WINDOW = .8f
    }
}

// ------------------------------------------------------------------------------------------------ apuntar

/** Elegir con un toque a qué parte del arco va el penal. No tiene nota: la nota la da el remate que viene después. */
class AimInteraction(label: String, title: String, hint: String) : Interaction(TouchKind.AIM, label, title, hint) {
    /** De -1 (palo izquierdo) a +1 (palo derecho). */
    var aimX = 0f
        private set

    /** De 0 (a ras del piso) a 1 (ángulo). */
    var aimY = 0f
        private set

    override fun step(dt: Float) {}

    override fun down(x: Float, y: Float) {
        if (done || age < .2f) return
        if (x < GX0 - .06f || x > GX1 + .06f || y < GY0 - .08f || y > GY1 + .08f) return
        aimX = ((x - (GX0 + GX1) / 2f) / ((GX1 - GX0) / 2f)).coerceIn(-1f, 1f)
        aimY = ((GY1 - y) / (GY1 - GY0)).coerceIn(0f, 1f)
        resolve(1f, "")
    }

    override fun timeOut() {
        aimX = 0f
        aimY = .3f
        resolve(.5f, "")
    }

    companion object {
        /** Dónde se dibuja el arco, en coordenadas del área. */
        const val GX0 = .08f
        const val GX1 = .92f
        const val GY0 = .30f
        const val GY1 = .62f
    }
}

// ------------------------------------------------------------------------------------------------ fábricas

/** Arma cada gesto con la dificultad y las zonas que salen de las estadísticas del jugador. */
object Touches {
    private fun stat(s: SceneStats, a: Attr) = (s[a] / 100f).coerceIn(0f, 1f)

    /** Qué tan apretada está la jugada, de 0 a 1: tensión del partido, poco temple, marcador encima. */
    fun difficulty(s: SceneStats, tension: Float, marked: Boolean): Float =
        (.15f + tension * .45f + (1f - stat(s, Attr.COMPOSURE)) * .25f + if (marked) .15f else 0f).coerceIn(0f, 1f)

    fun shot(s: SceneStats, diff: Float, seed: Long, title: String, label: String = "Remate") =
        TimingInteraction(
            label, title, "Toca cuando el cursor esté en lo verde",
            diff, TouchTuning.lerp(.075f, .135f, stat(s, Attr.SHOOTING)), seed,
        )

    /** Saltar a la pelota (córner a favor o en contra). */
    fun jump(s: SceneStats, diff: Float, seed: Long, title: String): TimingInteraction {
        val skill = stat(s, Attr.PHYSICAL) * .6f + stat(s, Attr.COMPOSURE) * .4f
        return TimingInteraction("Salto", title, "Toca cuando el aro llegue al círculo", diff, TouchTuning.lerp(.08f, .14f, skill), seed, ring = true)
    }

    /** Barrer o cerrar al que se escapa. */
    fun tackle(s: SceneStats, diff: Float, seed: Long): TimingInteraction =
        TimingInteraction("Quite", "¡BARRE!", "Toca cuando el aro llegue al círculo", diff, TouchTuning.lerp(.08f, .14f, stat(s, Attr.DEFENDING)), seed, ring = true)

    /** Pase largo o filtrado: lo lejos que está el compañero decide hasta dónde hay que cargar. */
    fun pass(s: SceneStats, dist: Float, title: String): HoldInteraction =
        HoldInteraction("Fuerza del pase", title, "Mantén y suelta en la zona verde", (.3f + dist / 62f).coerceIn(.34f, .86f), TouchTuning.lerp(.085f, .15f, stat(s, Attr.PASSING)))

    /** Una gambeta con habilidad: el trazo de cada una. Sin habilidad, una simple pasada de dedo. */
    fun dribble(s: SceneStats, skill: com.goalfromme.model.Skill?, flip: Boolean): TraceInteraction {
        val tol = TouchTuning.lerp(.36f, .52f, stat(s, Attr.DRIBBLING))
        return when (skill) {
            com.goalfromme.model.Skill.PISADA -> TraceInteraction("Gambeta", "¡LA PISADA!", "Dibuja un círculo", TraceShape.CIRCLE, tol, TraceShape.CIRCLE.seconds)
            com.goalfromme.model.Skill.CANO -> TraceInteraction("Gambeta", "¡CAÑO!", "Desliza el dedo hacia abajo, entre las piernas", TraceShape.DOWN, tol, TraceShape.DOWN.seconds)
            com.goalfromme.model.Skill.ELASTICO -> TraceInteraction("Gambeta", "¡ELÁSTICO!", "Dibuja una Z", TraceShape.ZIGZAG, tol, TraceShape.ZIGZAG.seconds)
            else -> {
                val sh = if (flip) TraceShape.DIAG_L else TraceShape.DIAG_R
                TraceInteraction("Gambeta", "¡ESQUIVA!", "Desliza el dedo siguiendo la raya", sh, tol * 1.15f, sh.seconds)
            }
        }
    }

    /** Correr: tocar rápido. Cuanto más veloz es el jugador, menos toques le piden. */
    fun run(s: SceneStats, secs: Float): MashInteraction =
        MashInteraction("Carrera", "¡CORRE!", "Toca rápido, rápido, rápido", secs, TouchTuning.lerp(6.6f, 4.6f, stat(s, Attr.PACE)))

    fun penaltyAim() = AimInteraction("Penal", "¡ELIGE EL ÁNGULO!", "Toca a dónde quieres patear")
}
