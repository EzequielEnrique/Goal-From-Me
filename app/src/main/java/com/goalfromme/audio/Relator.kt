package com.goalfromme.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.goalfromme.i18n.I18n
import com.goalfromme.i18n.Lang
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * El relator: lee en voz alta el relato del partido con la voz de síntesis del teléfono (Android TextToSpeech).
 * Habla en el idioma del juego (español rioplatense si el teléfono lo tiene; inglés si el juego está en inglés) y
 * grita los goles. No es una voz grabada: cuánto se parece a un relator depende de las voces instaladas.
 * Se puede apagar y bajar de volumen en Ajustes.
 */
object Relator {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var appliedLang: Lang? = null
    private var langOk = false
    private val pending = AtomicInteger(0)
    private var lockUntil = 0L
    private var seq = 0

    fun init(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = GameAudio.duck(true)
                    override fun onDone(utteranceId: String?) = finished()
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = finished()
                    override fun onStop(utteranceId: String?, interrupted: Boolean) = finished()
                })
            }
        }
    }

    private fun finished() {
        if (pending.decrementAndGet() <= 0) {
            pending.set(0)
            GameAudio.duck(false)
        }
    }

    /** Pone la voz en el idioma del juego. Devuelve false si el teléfono no tiene esa voz. */
    private fun ensureLanguage(): Boolean {
        val t = tts ?: return false
        if (!ready) return false
        val lang = I18n.lang
        if (appliedLang == lang) return langOk
        appliedLang = lang
        val candidates = when (lang) {
            Lang.ES -> listOf(Locale("es", "AR"), Locale("es", "419"), Locale("es", "US"), Locale("es", "MX"), Locale("es", "ES"), Locale("es"))
            Lang.EN -> listOf(Locale.US, Locale.UK, Locale.ENGLISH)
        }
        langOk = candidates.any { loc ->
            val r = t.isLanguageAvailable(loc)
            (r == TextToSpeech.LANG_AVAILABLE || r == TextToSpeech.LANG_COUNTRY_AVAILABLE || r == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE) &&
                t.setLanguage(loc) >= TextToSpeech.LANG_AVAILABLE
        }
        return langOk
    }

    /**
     * Dice un texto del juego (escrito en español; se traduce al idioma elegido).
     * [flush]: corta lo que esté diciendo (para que el relato no se atrase). [excited]: tono de jugada peligrosa.
     */
    fun say(text: String, flush: Boolean = true, excited: Boolean = false) {
        if (!GameAudio.narratorOn || GameAudio.narratorVol <= 0.01f || text.isBlank()) return
        if (!ensureLanguage()) return
        val t = tts ?: return
        val now = System.currentTimeMillis()
        // Después de un grito de gol no se lo pisa con el relato siguiente.
        val doFlush = flush && now >= lockUntil
        // Si ya hay dos frases esperando, esta no entra: el relato tiene que ir a la par de lo que se ve.
        if (!doFlush && pending.get() >= 2) return
        if (doFlush) pending.set(0)
        speak(I18n.tr(text).clean(), doFlush, rate = if (excited) 1.12f else 1.04f, pitch = if (excited) 1.06f else .94f)
    }

    /** El grito de gol. */
    fun goal(mine: Boolean = true) {
        if (!GameAudio.narratorOn || GameAudio.narratorVol <= 0.01f || !ensureLanguage()) return
        val es = I18n.lang == Lang.ES
        val line = if (mine) {
            if (es) listOf("¡Gooooooool! ¡Gol, gol, gol!", "¡Gooool! ¡Qué golazo!", "¡Y es gooool! ¡Gooooool!").random()
            else listOf("Goooooal! Goal, goal, goal!", "Goooal! What a goal!", "And it's in! Goooooal!").random()
        } else {
            if (es) listOf("Gol del rival. Qué lástima.", "Gol de ellos. Duele.").random()
            else listOf("The rival scores. Ouch.", "A goal for them. That hurts.").random()
        }
        lockUntil = System.currentTimeMillis() + if (mine) 2600L else 1600L
        pending.set(0)
        speak(line, flush = true, rate = if (mine) .95f else 1f, pitch = if (mine) 1.18f else .88f)
    }

    /** Aviso de ocasión de gol, antes de que corte a la cinemática. */
    fun chance() {
        val es = I18n.lang == Lang.ES
        say(
            if (es) listOf("¡Ojo que se viene!", "¡Atención, hay peligro!", "¡Se arma la jugada!", "¡Cuidado, ocasión!").random()
            else listOf("Watch out, here it comes!", "Danger! Here's a chance!", "The move is on!", "Careful, a chance!").random(),
            flush = true,
            excited = true,
        )
    }

    private fun speak(text: String, flush: Boolean, rate: Float, pitch: Float) {
        val t = tts ?: return
        t.setSpeechRate(rate)
        t.setPitch(pitch)
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, GameAudio.narratorVol) }
        pending.incrementAndGet()
        val r = t.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, params, "r${seq++}")
        if (r != TextToSpeech.SUCCESS) finished()
    }

    fun stop() {
        tts?.stop()
        pending.set(0)
        lockUntil = 0L
        GameAudio.duck(false)
    }

    /** Quita lo que el sintetizador lee mal: símbolos, apóstrofos de minuto y mayúsculas gritadas. */
    private fun String.clean(): String {
        var s = replace("'", " ").replace("…", "...")
        // "GOOOOL" en mayúsculas algunos motores lo deletrean letra por letra.
        s = Regex("""\b[A-ZÁÉÍÓÚÑ]{4,}\b""").replace(s) { it.value.lowercase().replaceFirstChar { c -> c.uppercase() } }
        return s
    }
}
