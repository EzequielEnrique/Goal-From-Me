package com.goalfromme.data

import com.goalfromme.engine.Achievement
import com.goalfromme.engine.Achievements
import com.goalfromme.model.Career

/**
 * Puente con Google Play Games Services. Hoy no hace nada (el juego todavía no está en Play Store), pero deja todo el
 * trabajo del lado del juego hecho: los logros ya se calculan, tienen un id estable y la lista de abajo dice a qué logro
 * de Play Console corresponde cada uno.
 *
 * Para vincularlos cuando el juego esté publicado:
 *  1. En Play Console crea los logros (ver `docs/logros.md`, o la tabla de `AchievementsTest`) y copia el id de cada uno.
 *  2. Pega esos ids en [PLAY_IDS], en el mismo orden de clave (la clave es el id estable de [Achievement.id]).
 *  3. Agrega el SDK (`com.google.android.gms:play-services-games-v2`), el `APP_ID` en el manifiesto, e inicia sesión.
 *  4. Escribe un [AchievementSink] que llame a `unlock(id)` / `setSteps(id, n)` del SDK y asígnalo a [sink] al arrancar.
 */
interface AchievementSink {
    /** El logro normal se consiguió. */
    fun unlock(playId: String)

    /** El logro incremental lleva [steps] pasos (valor absoluto, no la diferencia). */
    fun setSteps(playId: String, steps: Int)
}

object PlayGames {
    /** id del juego (clave estable) -> id del logro en Play Console. Vacío hasta que se creen. */
    val PLAY_IDS: Map<String, String> = emptyMap()

    @Volatile var sink: AchievementSink? = null

    /** Lo que ya se mandó en esta sesión, para no repetir llamadas en cada guardado. */
    private val sent = HashMap<String, Int>()

    /** Manda a Play Games el estado de los logros de [c]. No hace nada si todavía no hay [sink] o no hay ids. */
    fun sync(c: Career) {
        val s = sink ?: return
        for (a in Achievements.ALL) {
            val playId = PLAY_IDS[a.id]?.takeIf { it.isNotBlank() } ?: continue
            val done = a.id in c.achievements
            val steps = if (done) a.target else Achievements.progressOf(a, c)
            if (sent[a.id] == steps) continue
            sent[a.id] = steps
            when {
                done -> s.unlock(playId)
                a.incremental && steps > 0 -> s.setSteps(playId, steps)
            }
        }
    }
}
