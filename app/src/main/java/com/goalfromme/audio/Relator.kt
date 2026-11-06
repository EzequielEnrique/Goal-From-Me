package com.goalfromme.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.goalfromme.i18n.I18n
import com.goalfromme.i18n.Lang
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/** Una voz del teléfono que se puede elegir. */
class VoiceChoice(val name: String, val label: String)

/**
 * El relator: cuenta el partido en voz alta. Cada liga tiene el suyo ([NarratorProfiles]): su voz, su tono y sus
 * muletillas. Dice cada frase con cadencia (pausas, subidas en las exclamaciones, cierre grave) y grita los goles.
 *
 * Suena con la voz del teléfono (Android TextToSpeech; el jugador puede elegir cuál en Ajustes) o, si pone una clave de
 * Google Cloud, con una voz neuronal de hombre mucho más natural. Si la neuronal falla (sin Internet, sin cuota), usa
 * la del teléfono. Se puede apagar y bajar de volumen en Ajustes.
 */
object Relator {
    private const val PREFS = "settings"
    private val rnd = Random.Default
    private val main = Handler(Looper.getMainLooper())

    private var app: Context? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private var appliedKey: String? = null
    private var langOk = false

    // Ajustes (estado de Compose: la pantalla de Ajustes se mueve sola).
    var voiceName by mutableStateOf("")
        private set
    var cloudOn by mutableStateOf(false)
        private set
    var cloudKey by mutableStateOf("")
        private set

    /** El relator de la liga que se está jugando. */
    var profile: NarratorProfile = NarratorProfiles.ARGENTINA
        private set

    // Cuántos mensajes hay en cola, y de qué "tanda" son (un corte de relato inicia una tanda nueva).
    private val messages = AtomicInteger(0)
    @Volatile private var gen = 0
    private var seq = 0
    private var lockUntil = 0L
    private var lastHypeAt = 0L

    fun init(context: Context) {
        if (tts != null) return
        val c = context.applicationContext
        app = c
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        voiceName = p.getString("voiceName", "") ?: ""
        cloudOn = p.getBoolean("cloudOn", false)
        cloudKey = p.getString("cloudKey", "") ?: ""
        Thread { CloudVoice.trimCache(c) }.start()
        tts = TextToSpeech(c) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { if (current(utteranceId)) GameAudio.duck(true) }
                    override fun onDone(utteranceId: String?) = finished(utteranceId)
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = finished(utteranceId)
                    override fun onStop(utteranceId: String?, interrupted: Boolean) = finished(utteranceId)
                })
            }
        }
    }

    // ------------------------------------------------------------ ajustes

    private fun prefs() = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Cambia la voz del teléfono ("" = automática) y la prueba. */
    fun changeVoice(name: String) {
        voiceName = name
        prefs()?.edit()?.putString("voiceName", name)?.apply()
        appliedKey = null
        preview()
    }

    fun changeCloudOn(on: Boolean) {
        cloudOn = on
        prefs()?.edit()?.putBoolean("cloudOn", on)?.apply()
        if (on) preview()
    }

    fun changeCloudKey(key: String) {
        cloudKey = key.trim()
        prefs()?.edit()?.putString("cloudKey", cloudKey)?.apply()
    }

    /** Pone el relator de la liga que se juega. */
    fun setLeague(key: String?) {
        val p = NarratorProfiles.forLeague(key)
        if (p === profile) return
        profile = p
        appliedKey = null
    }

    val cloudActive get() = cloudOn && cloudKey.isNotBlank()

    /** Una frase para escuchar cómo suena la voz elegida. */
    fun preview() {
        say(if (I18n.lang == Lang.ES) "¡Atención! ¡Se viene el gol! ¡Gooooool! ¡Qué golazo!" else "Here it comes! Goooal! What a goal!", flush = true, mood = Mood.SHOUT, hype = false)
    }

    /** Las voces del teléfono del idioma del juego, para elegir. */
    fun voiceChoices(): List<VoiceChoice> {
        val t = tts ?: return emptyList()
        if (!ready) return emptyList()
        val lang = if (I18n.lang == Lang.ES) "es" else "en"
        val vs = runCatching { t.voices.orEmpty() }.getOrDefault(emptySet())
            .filter { it.locale.language == lang && !it.features.orEmpty().contains("notInstalled") }
            .sortedWith(compareBy<Voice>({ it.locale.toLanguageTag() }, { -it.quality }, { it.name }))
        return vs.mapIndexed { i, v ->
            VoiceChoice(v.name, "Voz ${i + 1} · ${v.locale.toLanguageTag()}" + if (v.isNetworkConnectionRequired) " · red" else "")
        }
    }

    // ------------------------------------------------------------ voz del teléfono

    private fun current(id: String?): Boolean = id != null && id.startsWith("g") && id.substringBefore('m').drop(1).toIntOrNull() == gen

    private fun finished(id: String?) {
        if (id == null || !id.endsWith("L")) return
        if (!current(id)) return
        messageDone()
    }

    private fun messageDone() {
        if (messages.decrementAndGet() <= 0) {
            messages.set(0)
            GameAudio.duck(false)
        }
    }

    private fun lang() = if (I18n.lang == Lang.ES) "es" else "en"

    /** El teléfono elige una voz según el relator de la liga: por idioma, por país, la de mejor calidad. */
    private fun autoVoice(t: TextToSpeech): Voice? {
        val all = runCatching { t.voices.orEmpty() }.getOrDefault(emptySet())
            .filter { it.locale.language == lang() && !it.features.orEmpty().contains("notInstalled") }
        if (all.isEmpty()) return null
        val tags = if (I18n.lang == Lang.ES) profile.esLocales else profile.enLocales
        for (tag in tags) {
            val match = all.filter { it.locale.toLanguageTag().equals(tag, true) }
            if (match.isEmpty()) continue
            val best = match.maxOf { it.quality }
            val top = match.filter { it.quality == best }.sortedBy { it.name }
            // Los relatores se reparten las voces buenas: no todos suenan igual.
            return top[NarratorProfiles.ALL.indexOf(profile).coerceAtLeast(0) % top.size]
        }
        return all.maxByOrNull { it.quality }
    }

    private fun ensureLanguage(): Boolean {
        val t = tts ?: return false
        if (!ready) return false
        val key = "${I18n.lang}|${profile.id}|$voiceName"
        if (appliedKey == key) return langOk
        appliedKey = key
        val chosen = voiceName.takeIf { it.isNotEmpty() }?.let { n -> runCatching { t.voices.orEmpty().firstOrNull { it.name == n && it.locale.language == lang() } }.getOrNull() }
            ?: autoVoice(t)
        if (chosen != null && runCatching { t.setVoice(chosen) }.getOrDefault(TextToSpeech.ERROR) == TextToSpeech.SUCCESS) {
            langOk = true
            return true
        }
        val candidates = (if (I18n.lang == Lang.ES) profile.esLocales else profile.enLocales).map { Locale.forLanguageTag(it) } +
            if (I18n.lang == Lang.ES) listOf(Locale("es")) else listOf(Locale.ENGLISH)
        langOk = candidates.any { loc ->
            val r = t.isLanguageAvailable(loc)
            (r == TextToSpeech.LANG_AVAILABLE || r == TextToSpeech.LANG_COUNTRY_AVAILABLE || r == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE) &&
                t.setLanguage(loc) >= TextToSpeech.LANG_AVAILABLE
        }
        return langOk
    }

    private fun speakSystem(chunks: List<Delivery.Chunk>, flush: Boolean) {
        val t = tts ?: return
        if (!ensureLanguage()) return
        if (flush) { gen++; messages.set(0) }
        val g = gen
        val m = seq++
        messages.incrementAndGet()
        val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, GameAudio.narratorVol) }
        var ok = true
        chunks.forEachIndexed { i, c ->
            t.setPitch((profile.pitch * c.pitch).coerceIn(.5f, 2f))
            t.setSpeechRate((profile.rate * c.rate).coerceIn(.5f, 2f))
            val id = "g${g}m$m" + if (i == chunks.lastIndex) "L" else "c$i"
            val mode = if (i == 0 && flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (t.speak(c.text, mode, params, id) != TextToSpeech.SUCCESS) ok = false
            if (c.gapMs > 0) t.playSilentUtterance(c.gapMs.toLong(), TextToSpeech.QUEUE_ADD, "g${g}m${m}s$i")
        }
        if (!ok) messageDone()
    }

    // ------------------------------------------------------------ voz neuronal

    private val cloudExec = Executors.newSingleThreadExecutor()
    private val cloudQueue = ArrayDeque<Pair<Int, File>>()
    private var cloudPlayer: MediaPlayer? = null

    private fun online(): Boolean {
        val cm = app?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun cloudVoice() = if (I18n.lang == Lang.ES) profile.cloudEs else profile.cloudEn

    private fun speakCloud(chunks: List<Delivery.Chunk>, flush: Boolean) {
        val c = app ?: return
        if (flush) { gen++; messages.set(0); stopCloud() }
        val g = gen
        messages.incrementAndGet()
        val ssml = CloudVoice.ssml(chunks, profile)
        val voice = cloudVoice()
        val key = cloudKey
        cloudExec.execute {
            val f = CloudVoice.audio(c, key, voice, ssml)
            main.post {
                if (g != gen) return@post                         // mientras tanto cortaron el relato
                if (f == null) {                                   // sin Internet o sin cuota: la voz del teléfono
                    messages.decrementAndGet()
                    speakSystem(chunks, flush = false)
                } else {
                    cloudQueue.addLast(g to f)
                    pumpCloud()
                }
            }
        }
    }

    private fun pumpCloud() {
        if (cloudPlayer != null) return
        val (g, f) = cloudQueue.removeFirstOrNull() ?: return
        if (g != gen) { pumpCloud(); return }
        val mp = MediaPlayer()
        cloudPlayer = mp
        runCatching {
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            mp.setDataSource(f.path)
            mp.setVolume(GameAudio.narratorVol, GameAudio.narratorVol)
            mp.setOnCompletionListener { done(mp, g) }
            mp.setOnErrorListener { _, _, _ -> done(mp, g); true }
            mp.prepare()
            GameAudio.duck(true)
            mp.start()
        }.onFailure { done(mp, g) }
    }

    private fun done(mp: MediaPlayer, g: Int) {
        runCatching { mp.release() }
        if (cloudPlayer === mp) cloudPlayer = null
        if (g == gen) messageDone()
        pumpCloud()
    }

    private fun stopCloud() {
        cloudQueue.clear()
        cloudPlayer?.let { runCatching { it.stop() }; runCatching { it.release() } }
        cloudPlayer = null
    }

    /** Baja de antemano los gritos de gol, para que suenen al instante cuando llegue el momento. */
    fun prefetch() {
        val c = app ?: return
        if (!cloudActive || !online()) return
        val lang = I18n.lang
        val lines = (if (lang == Lang.ES) profile.goalEs + profile.concededEs else profile.goalEn + profile.concededEn)
        val key = cloudKey
        val voice = cloudVoice()
        val p = profile
        cloudExec.execute {
            for (l in lines) {
                val mood = if (l in p.goalEs || l in p.goalEn) Mood.SHOUT else Mood.GROAN
                CloudVoice.audio(c, key, voice, CloudVoice.ssml(Delivery.chunks(l, mood, p.drama), p))
            }
        }
    }

    // ------------------------------------------------------------ lo que se dice

    private fun enabled() = GameAudio.narratorOn && GameAudio.narratorVol > 0.01f

    private fun speak(chunks: List<Delivery.Chunk>, flush: Boolean) {
        if (chunks.isEmpty()) return
        if (cloudActive && online()) speakCloud(chunks, flush) else speakSystem(chunks, flush)
    }

    /**
     * Dice un texto del juego (escrito en español; se traduce al idioma elegido).
     * [flush]: corta lo que esté diciendo (para que el relato no se atrase). [excited]: jugada peligrosa.
     * [mood]: cuánta emoción lleva; [hype]: si puede arrancar con una muletilla del relator ("¡Qué barbaridad!").
     */
    fun say(text: String, flush: Boolean = true, excited: Boolean = false, mood: Mood? = null, hype: Boolean = true) {
        if (!enabled() || text.isBlank()) return
        val now = System.currentTimeMillis()
        // Después de un grito de gol no se lo pisa con el relato siguiente.
        val doFlush = flush && now >= lockUntil
        // Si ya hay dos frases esperando, esta no entra: el relato tiene que ir a la par de lo que se ve.
        if (!doFlush && messages.get() >= 2) return
        val m = mood ?: if (excited) Mood.EXCITED else Mood.NORMAL
        var line = I18n.tr(text)
        if (hype && (m == Mood.EXCITED || m == Mood.SHOUT) && now - lastHypeAt > 9000 && rnd.nextFloat() < .4f) {
            line = profile.hype(I18n.lang, rnd) + " " + line
            lastHypeAt = now
        }
        speak(Delivery.chunks(line, m, profile.drama), doFlush)
    }

    /** El grito de gol. */
    fun goal(mine: Boolean = true) {
        if (!enabled()) return
        val lang = I18n.lang
        val line = if (mine) profile.goal(lang, rnd) else profile.conceded(lang, rnd)
        lockUntil = System.currentTimeMillis() + if (mine) 2800L else 1600L
        speak(Delivery.chunks(line, if (mine) Mood.SHOUT else Mood.GROAN, profile.drama), flush = true)
    }

    /** Aviso de ocasión de gol, antes de que corte a la cinemática. */
    fun chance() {
        val es = I18n.lang == Lang.ES
        say(
            if (es) listOf("¡Ojo que se viene!", "¡Atención, hay peligro!", "¡Se arma la jugada!", "¡Cuidado, ocasión!", "¡Se les viene encima!").random(rnd)
            else listOf("Watch out, here it comes!", "Danger! Here's a chance!", "The move is on!", "Careful, a chance!").random(rnd),
            flush = true,
            mood = Mood.EXCITED,
        )
    }

    fun stop() {
        tts?.stop()
        stopCloud()
        gen++
        messages.set(0)
        lockUntil = 0L
        GameAudio.duck(false)
    }
}
