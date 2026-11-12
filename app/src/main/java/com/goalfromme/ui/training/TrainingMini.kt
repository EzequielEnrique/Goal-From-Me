package com.goalfromme.ui.training

import com.goalfromme.ui.*

import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import com.goalfromme.engine.Activity
import com.goalfromme.ui.pixel.PixelDraw
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Base de los minijuegos nuevos. Todo se calcula en coordenadas normalizadas (x e y de 0 a 1) y el puntaje
 * sale de 0 a 1. `d` es la dificultad (0..1): cuanto más alta la estadística, más difícil.
 */
internal abstract class Mini : MsgSource() {
    var hud = ""
    var good = true
    var finished = false
    var reported = false
    var aspect = .6f
    abstract val score: Float
    abstract fun tick(dt: Float)
    abstract fun draw(s: DrawScope)
    open fun tap(x: Float, y: Float) {}
    open fun drag(x: Float, y: Float) {}
    open fun down() {}
    open fun up() {}

    /** Distancia en unidades de alto de pantalla (corrige que la pantalla no es cuadrada). */
    fun dist(ax: Float, ay: Float, bx: Float, by: Float) = hypot((ax - bx) * aspect, ay - by)
}

/**
 * Un manejador de dedos para todos: el primer dedo hace toque, arrastre y soltar; los demás dedos que se apoyan mientras
 * tanto cuentan como un toque más (así los juegos de tocar rápido no pierden toques cuando se usan dos dedos).
 */
internal fun Modifier.miniInput(st: Mini): Modifier = pointerInput(st) {
    awaitPointerEventScope {
        var primary: PointerId? = null
        while (true) {
            val ev = awaitPointerEvent()
            val w = size.width.toFloat().coerceAtLeast(1f)
            val h = size.height.toFloat().coerceAtLeast(1f)
            st.aspect = w / h
            for (c in ev.changes) {
                val x = c.position.x / w
                val y = c.position.y / h
                when {
                    c.changedToDown() -> {
                        LastTap.set(x, y)
                        if (primary == null) {
                            primary = c.id
                            st.tap(x, y)
                            st.drag(x, y)
                            st.down()
                        } else {
                            st.tap(x, y)
                        }
                        c.consume()
                    }
                    c.changedToUp() -> {
                        if (c.id == primary) {
                            primary = null
                            st.up()
                        }
                        c.consume()
                    }
                    c.pressed && c.positionChanged() && c.id == primary -> {
                        st.drag(x, y)
                        c.consume()
                    }
                }
            }
        }
    }
}

@Composable
internal fun MiniHost(title: String, hint: String, st: Mini, onFinish: (Float) -> Unit, footer: @Composable () -> Unit = {}) {
    var hud by remember { mutableStateOf("") }
    val fx = LocalFx.current
    val watch = remember { SeqWatch() }
    val frame = rememberFrame { dt ->
        st.tick(dt)
        if (st.hud != hud) hud = st.hud
        // Cada acierto o fallo del juego se siente: partículas, sonido, vibración, texto que salta y racha.
        watch.react(fx, st.msgSeq, st.good, st.msg)
        if (st.finished && !st.reported) { st.reported = true; onFinish(st.score) }
    }
    GameShell(title, hud, hint) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().miniInput(st)) {
                PixelDraw(Modifier.fillMaxSize(), frame) { st.aspect = size.width / size.height; st.draw(this) }
            }
            footer()
        }
    }
}

internal fun DrawScope.px(x: Float, y: Float) = Offset(x * size.width, y * size.height)
internal fun DrawScope.rectN(c: Color, x: Float, y: Float, w: Float, h: Float) =
    drawRect(c, Offset(x * size.width, y * size.height), Size(w * size.width, h * size.height))
/** Radio en "unidades de alto" convertido a píxeles. */
internal fun DrawScope.rh(r: Float) = r * size.height

/** Qué ejercicios hay por actividad: el de cada día se sortea con la semilla de la jornada. */
object TrainingVariants {
    class Variant(val name: String, val howTo: String)

    fun of(a: Activity): List<Variant> = when (a) {
        Activity.FINISHING -> listOf(
            Variant("Tiro al arco", TrainingInfo.howTo(a)),
            Variant("Penales", "Seis penales. Toca la zona del arco donde quieres patear. El arquero aprende dónde sueles tirar; los ángulos son difíciles y pueden dar en el palo."),
            Variant("Tiro a los blancos", "Aparecen blancos en el arco y se esfuman rápido. Tócalos antes de que desaparezcan. Con más nivel son más chicos y duran menos."),
        )
        Activity.PASSING -> listOf(
            Variant("Rueda de pases", TrainingInfo.howTo(a)),
            Variant("Cadena de pases", "Toca a los compañeros en orden, del 1 en adelante, antes de que se acabe el tiempo. Si te equivocas pierdes segundos. Con más nivel hay más jugadores y se mueven."),
            Variant("Pase con mira", "Una mira barre de lado a lado. Toca para pasar justo cuando apunte al compañero iluminado. Con más nivel va más rápida y la tolerancia es menor."),
        )
        Activity.DRIBBLING -> listOf(
            Variant("Carriles", TrainingInfo.howTo(a)),
            Variant("Slalom", "Arrastra el dedo para llevar la pelota entre los conos. Cada cono que tocas te frena. Con más nivel son más seguidos, más angostos y algunos se mueven."),
            Variant("Gambetas", "Aparece una flecha: toca ese lado de la pantalla (arriba, abajo, izquierda o derecha) antes de que se acabe el aro. Con más nivel hay trampas rojas: ahí no se toca."),
        )
        Activity.SPRINT -> listOf(
            Variant("Pique", TrainingInfo.howTo(a)),
            Variant("Vallas", "Corres solo: toca para saltar cada valla justo a tiempo. Con más nivel son más rápidas y menos espaciadas."),
            Variant("Arranques", "Mantén apretado para cargar la barra y suelta dentro de la zona verde. Cinco arranques; con más nivel la zona es más angosta y se mueve."),
        )
        Activity.DEFENDING -> listOf(
            Variant("Quite", TrainingInfo.howTo(a)),
            Variant("Marca al hombre", "Arrastra el dedo para quedarte pegado al atacante rojo. Mientras estés dentro del aro sumas. Con más nivel acelera y amaga."),
            Variant("Contra la contra", "Los atacantes bajan por cuatro carriles. Toca el carril cuando estén en la zona de quite. Si tocas antes o después, ese carril se traba un momento."),
        )
        Activity.GYM -> listOf(
            Variant("Repeticiones", TrainingInfo.howTo(a)),
            Variant("Pulso", "Mantén apretado para subir el marcador y suelta para bajar: debe quedarse dentro de la franja verde, que se mueve. Con más nivel es más angosta."),
            Variant("Tabata", "Toca lo más rápido que puedas, pero cuidado: si te pasas de fatiga te trabas hasta recuperar. Hay que administrar el ritmo."),
        )
        Activity.VIDEO -> listOf(
            Variant("Secuencia", TrainingInfo.howTo(a)),
            Variant("El que está libre", "En la pizarra hay compañeros (azules) y rivales (rojos). Toca al único compañero sin marca antes de que se acabe el tiempo."),
            Variant("¿Qué cambió?", "Mira bien la formación. Desaparece un momento y vuelve con un jugador movido: tócalo. Con más nivel el cambio es menor y se ve menos tiempo."),
        )
        Activity.REST -> emptyList()
    }

    fun pick(a: Activity, seed: Long): Int {
        val n = of(a).size
        return if (n <= 1) 0 else java.util.Random(seed).nextInt(n)
    }
}

internal fun rngOf(seed: Long) = Random(seed)

private val DIGITS = arrayOf(
    "111101101101111", "010110010010111", "111001111100111", "111001111001111", "101101111001001",
    "111100111001111", "111100111101111", "111001010010010", "111101111101111", "111101111001111",
)

/** Número en pixel art (fuente 3x5) centrado en [c]; [unit] es el lado de cada pixel. */
internal fun DrawScope.drawNumber(n: Int, c: Offset, unit: Float, color: Color) {
    val s = n.toString()
    val totalW = s.length * 4 * unit - unit
    var x0 = c.x - totalW / 2f
    for (ch in s) {
        val g = DIGITS[ch - '0']
        for (i in 0 until 15) if (g[i] == '1') drawRect(color, Offset(x0 + (i % 3) * unit, c.y - 2.5f * unit + (i / 3) * unit), Size(unit, unit))
        x0 += 4 * unit
    }
}
