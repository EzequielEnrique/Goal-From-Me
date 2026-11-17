package com.goalfromme.data

import android.content.Context
import com.goalfromme.engine.LiveMatch
import com.goalfromme.model.Career
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object SaveCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        allowSpecialFloatingPointValues = true
    }

    fun encode(c: Career): String = json.encodeToString(Career.serializer(), c)
    fun decode(text: String): Career = json.decodeFromString(Career.serializer(), text)

    fun encodeLive(m: LiveMatch): String = json.encodeToString(LiveMatch.serializer(), m)
    fun decodeLive(text: String): LiveMatch = json.decodeFromString(LiveMatch.serializer(), text)
}

/** Una partida por ranura (hay dos); se guarda sola. */
class SaveStore(context: Context, slot: Int = 1) {
    // La ranura 1 conserva el nombre histórico del archivo para no perder partidas guardadas.
    private val name = if (slot == 1) "career" else "career$slot"
    private val file = File(context.filesDir, "$name.json")
    private val tmp = File(context.filesDir, "$name.json.tmp")
    /** El partido a medias de esta ranura (si se cerró el juego en pleno partido). */
    private val live = File(context.filesDir, "$name.live.json")
    private val liveTmp = File(context.filesDir, "$name.live.json.tmp")

    /** Copia de una partida que no se pudo leer: no se borra al empezar otra historia en la ranura. */
    private val damagedCopy = File(context.filesDir, "$name.damaged.json")

    /** La última [load] encontró una partida pero no la pudo leer (se apartó una copia en [damagedCopy]). */
    var damaged = false
        private set

    fun load(): Career? {
        damaged = false
        if (!file.exists()) return null
        return runCatching { SaveCodec.decode(file.readText()) }.getOrElse {
            // Si se cortó justo antes de renombrar, lo último quedó entero en el temporal.
            runCatching { if (tmp.exists()) SaveCodec.decode(tmp.readText()) else null }.getOrNull() ?: run {
                runCatching { file.copyTo(damagedCopy, overwrite = true) }
                damaged = true
                null
            }
        }
    }

    /**
     * Guarda en segundo plano: serializar una carrera con planteles reales lleva decenas de milisegundos y, en el hilo
     * principal, se notaba como un tirón cada vez que pasaba un día. Las escrituras salen en el orden en que se pidieron.
     */
    fun save(c: Career) {
        io.execute { runCatching { write(c) } }
    }

    /** Guarda ahora, en este hilo (para pruebas o para asegurarse antes de cerrar). */
    fun saveNow(c: Career) = write(c)

    private fun write(c: Career) {
        // Escritura atómica: si el teléfono se apaga a mitad, la partida anterior sigue sana.
        tmp.writeText(SaveCodec.encode(c))
        tmp.renameTo(file)
    }

    /** Borra la partida; espera a que terminen las escrituras pendientes para que ninguna la vuelva a crear. */
    fun delete() {
        io.submit { file.delete(); live.delete() }.get()
    }

    fun exists() = file.exists()

    /** Anota por dónde va el partido en curso (en segundo plano, en orden con el resto de las escrituras). */
    fun saveLive(m: LiveMatch) {
        val text = SaveCodec.encodeLive(m)
        io.execute {
            runCatching {
                liveTmp.writeText(text)
                liveTmp.renameTo(live)
            }
        }
    }

    fun loadLive(): LiveMatch? = runCatching { if (live.exists()) SaveCodec.decodeLive(live.readText()) else null }.getOrNull()

    /** El partido terminó (o se abandonó): ya no hay nada que retomar. */
    fun clearLive() {
        io.execute { live.delete() }
    }

    private companion object {
        /** Un solo hilo para todas las ranuras: lo que se pide primero se escribe primero. */
        val io: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "save-store").apply { isDaemon = true } }
    }
}
