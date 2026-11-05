package com.goalfromme.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.goalfromme.R

/** Efectos de sonido. Los archivos se generan con `tools/make_sounds.py`. */
enum class Sfx(val gain: Float) {
    CLICK(.55f), PASS(.55f), SHOT(.9f), POST(.9f), SAVE(.8f),
    WHISTLE_SHORT(.8f), WHISTLE_END(.9f), GOAL(1f), CHANCE(.8f), GROAN(.8f),
}

/** Qué suena de fondo: la música del menú, la hinchada durante el partido, o nada. */
enum class Bed { MENU, STADIUM, NONE }

/**
 * Todo el sonido del juego: efectos, música del menú, ambiente de estadio y los volúmenes que elige el jugador
 * (se guardan solos). La voz del relator está en [Relator].
 */
object GameAudio {
    private const val PREFS = "settings"

    // Volúmenes (0..1). Son estado de Compose para que los controles de Ajustes se muevan solos.
    var musicVol by mutableFloatStateOf(.7f)
        private set
    var sfxVol by mutableFloatStateOf(.9f)
        private set
    var narratorVol by mutableFloatStateOf(1f)
        private set
    var narratorOn by mutableStateOf(true)
        private set

    private var app: Context? = null
    private var pool: SoundPool? = null
    private val sounds = HashMap<Sfx, Int>()
    private var music: Loop? = null
    private var stadium: Loop? = null
    private var bed = Bed.NONE
    private var foreground = true
    private val main = Handler(Looper.getMainLooper())

    /** Cuando el relator habla, la música baja para que se entienda. */
    private var duck = 1f

    fun init(context: Context) {
        if (app != null) return
        val c = context.applicationContext
        app = c
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        musicVol = p.getFloat("music", .7f)
        sfxVol = p.getFloat("sfx", .9f)
        narratorVol = p.getFloat("voiceVol", 1f)
        narratorOn = p.getBoolean("voice", true)

        pool = SoundPool.Builder()
            .setMaxStreams(6)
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
        Relator.init(c)
        tick()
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

    fun changeNarratorVol(v: Float) {
        narratorVol = v.coerceIn(0f, 1f)
        save("voiceVol", narratorVol)
    }

    fun changeNarrator(on: Boolean) {
        narratorOn = on
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean("voice", on)?.apply()
        if (!on) Relator.stop()
    }

    // ------------------------------------------------------------ efectos

    fun play(s: Sfx, gain: Float = 1f) {
        val v = (sfxVol * s.gain * gain).coerceIn(0f, 1f)
        if (v <= 0.01f || !foreground) return
        val id = sounds[s] ?: return
        pool?.play(id, v, v, 1, 0, 1f)
    }

    fun click() = play(Sfx.CLICK)

    // ------------------------------------------------------------ música y ambiente

    fun setBed(b: Bed) {
        if (bed == b) return
        bed = b
        tick()
    }

    /** Pausar al salir de la app y seguir al volver. */
    fun setForeground(on: Boolean) {
        foreground = on
        if (!on) Relator.stop()
        tick()
    }

    /** Lo llama el relator: true mientras habla. */
    internal fun duck(on: Boolean) {
        duck = if (on) .35f else 1f
        tick()
    }

    private fun tick() {
        val m = music ?: return
        val st = stadium ?: return
        m.target = if (foreground && bed == Bed.MENU) musicVol * duck else 0f
        st.target = if (foreground && bed == Bed.STADIUM) musicVol * duck else 0f
        main.removeCallbacks(stepper)
        stepper.run()
    }

    private val stepper = object : Runnable {
        override fun run() {
            val a = music?.step() ?: false
            val b = stadium?.step() ?: false
            if (a || b) main.postDelayed(this, 40)
        }
    }

    /** Un loop con fundido: sube y baja de volumen suavemente; se pausa cuando llega a cero. */
    private class Loop(context: Context, res: Int, private val base: Float) {
        private val player: MediaPlayer? = runCatching {
            MediaPlayer.create(context, res)?.apply { isLooping = true; setVolume(0f, 0f) }
        }.getOrNull()
        var target = 0f
        private var level = 0f

        /** Devuelve true mientras todavía haya fundido en marcha. */
        fun step(): Boolean {
            val p = player ?: return false
            val goal = target * base
            val d = goal - level
            level = if (kotlin.math.abs(d) < .02f) goal else level + d * .12f
            runCatching {
                p.setVolume(level, level)
                if (level > 0.001f && !p.isPlaying) p.start()
                if (level <= 0.001f && goal <= 0.001f && p.isPlaying) p.pause()
            }
            return kotlin.math.abs(goal - level) > 0.001f
        }
    }
}
