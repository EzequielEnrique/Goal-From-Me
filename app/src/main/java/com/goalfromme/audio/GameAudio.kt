package com.goalfromme.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import com.goalfromme.R

/**
 * Efectos de sonido. Los archivos se generan con `tools/make_sounds.py`; los de los gestos y minijuegos
 * (TAP a GO), con `tools/make_fx_sounds.ps1`; y los de COIN en adelante, con `tools/make_more_sounds.py`.
 */
enum class Sfx(val gain: Float) {
    CLICK(.55f), PASS(.55f), SHOT(.9f), POST(.9f), SAVE(.8f),
    WHISTLE_SHORT(.8f), WHISTLE_END(.9f), GOAL(1f), CHANCE(.8f), GROAN(.8f),

    /** Un toque rápido (correr, pegar). */
    TAP(.6f),

    /** Acierto. */
    GOOD(.75f),

    /** Acierto perfecto. */
    PERFECT(.9f),

    /** Fallo. */
    BAD(.7f),

    /** Trazo o carga que se suelta. */
    WHOOSH(.6f),

    /** Racha. */
    COMBO(.85f),

    /** Cuenta regresiva: los tres avisos y el "¡YA!". */
    BEEP(.7f),
    GO(.85f),

    /** Premio chico: una moneda. */
    COIN(.7f),

    /** Premio grande: lluvia de monedas. */
    JACKPOT(.9f),

    /** Aplausos (fin de temporada, títulos, fin de la rueda de prensa). */
    APPLAUSE(.7f),

    /** Festejo corto de la tribuna, sin voces. */
    CHEER(.8f),

    /** Cámara de fotos. */
    CAMERA(.6f),

    /** Diario que se abre o se da vuelta. */
    PAPER(.6f),

    /** Llegó algo para decidir (un evento, una oferta). */
    NOTIFY(.6f),

    /** Firma de un contrato. */
    PEN(.7f),
}

/** Qué suena de fondo: la música del menú, la hinchada durante el partido, el murmullo de la sala de prensa, o nada. */
enum class Bed { MENU, STADIUM, PRESS, NONE }

/**
 * Todo el sonido del juego: efectos, música del menú, ambiente de estadio y los volúmenes que elige el jugador
 * (se guardan solos). El partido no tiene relato con voz: el relato es solo texto.
 */
object GameAudio {
    private const val PREFS = "settings"

    // Volúmenes (0..1). Son estado de Compose para que los controles de Ajustes se muevan solos.
    var musicVol by mutableFloatStateOf(.7f)
        private set
    var sfxVol by mutableFloatStateOf(.9f)
        private set

    private var app: Context? = null
    private var pool: SoundPool? = null
    private val sounds = HashMap<Sfx, Int>()
    private var music: Loop? = null
    private var stadium: Loop? = null
    private var press: Loop? = null
    private var bed = Bed.NONE
    private var foreground = true
    private val main = Handler(Looper.getMainLooper())

    fun init(context: Context) {
        if (app != null) return
        val c = context.applicationContext
        app = c
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        musicVol = p.getFloat("music", .7f)
        sfxVol = p.getFloat("sfx", .9f)
        dropRelatorLeftovers(c, p)

        pool = SoundPool.Builder()
            .setMaxStreams(8)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
            .also { sp ->
                for (s in Sfx.entries) sounds[s] = sp.load(c, rawOf(s), 1)
            }
        music = Loop(c, R.raw.music_menu, 1f)
        stadium = Loop(c, R.raw.amb_stadium, .55f)
        press = Loop(c, R.raw.amb_press, .6f)
        tick()
    }

    /**
     * El relator con voz ya no existe: se borra lo que dejó en el teléfono (sus ajustes, la clave de Google Cloud que el
     * jugador pudiera haber pegado y las frases bajadas en la caché). Es seguro repetirlo: si no hay nada, no hace nada.
     */
    private fun dropRelatorLeftovers(c: Context, p: android.content.SharedPreferences) {
        val old = listOf("voice", "voiceVol", "voiceName", "cloudOn", "cloudKey")
        if (old.any { p.contains(it) }) p.edit().apply { old.forEach { remove(it) } }.apply()
        Thread { runCatching { java.io.File(c.cacheDir, "relator").deleteRecursively() } }.start()
    }

    private fun rawOf(s: Sfx) = when (s) {
        Sfx.CLICK -> R.raw.sfx_click
        Sfx.PASS -> R.raw.sfx_pass
        Sfx.SHOT -> R.raw.sfx_shot
        Sfx.POST -> R.raw.sfx_post
        Sfx.SAVE -> R.raw.sfx_save
        Sfx.WHISTLE_SHORT -> R.raw.sfx_whistle_short
        Sfx.WHISTLE_END -> R.raw.sfx_whistle_end
        Sfx.GOAL -> R.raw.sfx_goal
        Sfx.CHANCE -> R.raw.sfx_chance
        Sfx.GROAN -> R.raw.sfx_groan
        Sfx.TAP -> R.raw.sfx_tap
        Sfx.GOOD -> R.raw.sfx_good
        Sfx.PERFECT -> R.raw.sfx_perfect
        Sfx.BAD -> R.raw.sfx_bad
        Sfx.WHOOSH -> R.raw.sfx_whoosh
        Sfx.COMBO -> R.raw.sfx_combo
        Sfx.BEEP -> R.raw.sfx_beep
        Sfx.GO -> R.raw.sfx_go
        Sfx.COIN -> R.raw.sfx_coin
        Sfx.JACKPOT -> R.raw.sfx_jackpot
        Sfx.APPLAUSE -> R.raw.sfx_applause
        Sfx.CHEER -> R.raw.sfx_cheer
        Sfx.CAMERA -> R.raw.sfx_camera
        Sfx.PAPER -> R.raw.sfx_paper
        Sfx.NOTIFY -> R.raw.sfx_notify
        Sfx.PEN -> R.raw.sfx_pen
    }

    // ------------------------------------------------------------ ajustes

    private fun save(key: String, v: Float) {
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putFloat(key, v)?.apply()
    }

    fun changeMusic(v: Float) {
        musicVol = v.coerceIn(0f, 1f)
        save("music", musicVol)
        tick()
    }

    fun changeSfx(v: Float) {
        sfxVol = v.coerceIn(0f, 1f)
        save("sfx", sfxVol)
    }

    // ------------------------------------------------------------ efectos

    /** [rate] cambia el tono y la velocidad (0,5 a 2): sirve para que un mismo efecto suba con la racha. */
    fun play(s: Sfx, gain: Float = 1f, rate: Float = 1f) {
        val v = (sfxVol * s.gain * gain).coerceIn(0f, 1f)
        if (v <= 0.01f || !foreground) return
        val id = sounds[s] ?: return
        pool?.play(id, v, v, 1, 0, rate.coerceIn(.5f, 2f))
    }

    fun click() = play(Sfx.CLICK)

    private val heard = HashSet<String>()

    /**
     * Suena [s] una sola vez por [key] mientras la app está abierta: un aviso (un evento, una oferta) no vuelve a sonar
     * cada vez que la pantalla se redibuja o se cambia de pestaña.
     */
    fun once(key: String, s: Sfx, gain: Float = 1f) {
        if (heard.size > 200) heard.clear()
        if (heard.add(key)) play(s, gain)
    }

    // ------------------------------------------------------------ música y ambiente

    fun setBed(b: Bed) {
        if (bed == b) return
        bed = b
        tick()
    }

    /** Pausar al salir de la app y seguir al volver. */
    fun setForeground(on: Boolean) {
        foreground = on
        tick()
    }

    private fun tick() {
        val m = music ?: return
        val st = stadium ?: return
        m.target = if (foreground && bed == Bed.MENU) musicVol else 0f
        st.target = if (foreground && bed == Bed.STADIUM) musicVol else 0f
        press?.target = if (foreground && bed == Bed.PRESS) musicVol else 0f
        main.removeCallbacks(stepper)
        stepper.run()
    }

    private val stepper = object : Runnable {
        override fun run() {
            val a = music?.step() ?: false
            val b = stadium?.step() ?: false
            val p = press?.step() ?: false
            if (a || b || p) main.postDelayed(this, 40)
        }
    }

    /**
     * Un loop con fundido: sube y baja de volumen suavemente; se pausa cuando llega a cero.
     * Usa AudioTrack en modo estático con puntos de loop (MediaPlayer deja un silencio al repetir, y se nota).
     */
    private class Loop(context: Context, res: Int, private val base: Float) {
        private val track: AudioTrack? = runCatching { build(context, res) }.getOrNull()
        var target = 0f
        private var level = 0f
        private var playing = false

        /** Devuelve true mientras todavía haya fundido en marcha. */
        fun step(): Boolean {
            val t = track ?: return false
            val goal = target * base
            val d = goal - level
            level = if (kotlin.math.abs(d) < .02f) goal else level + d * .12f
            runCatching {
                t.setVolume(level)
                if (level > 0.001f && !playing) { t.play(); playing = true }
                if (level <= 0.001f && goal <= 0.001f && playing) { t.pause(); playing = false }
            }
            return kotlin.math.abs(goal - level) > 0.001f
        }

        private fun build(context: Context, res: Int): AudioTrack {
            val wav = context.resources.openRawResource(res).use { it.readBytes() }
            // WAV de PCM 16 bits: se busca el bloque "data" y se lee la frecuencia del bloque "fmt ".
            var rate = 22050
            var pos = 12
            var dataAt = -1
            var dataLen = 0
            while (pos + 8 <= wav.size) {
                val id = String(wav, pos, 4, Charsets.US_ASCII)
                val len = le32(wav, pos + 4)
                if (id == "fmt ") rate = le32(wav, pos + 12)
                if (id == "data") { dataAt = pos + 8; dataLen = minOf(len, wav.size - dataAt); break }
                pos += 8 + len + (len and 1)
            }
            require(dataAt >= 0) { "WAV sin datos" }
            val frames = dataLen / 2
            val pcm = ShortArray(frames) { i ->
                ((wav[dataAt + 2 * i].toInt() and 0xFF) or (wav[dataAt + 2 * i + 1].toInt() shl 8)).toShort()
            }
            val t = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(frames * 2)
                .build()
            t.write(pcm, 0, frames)
            t.setLoopPoints(0, frames, -1)
            t.setVolume(0f)
            return t
        }

        private fun le32(b: ByteArray, o: Int) =
            (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
                ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)
    }
}
