package com.goalfromme.data

import android.content.Context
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
}

/** Una partida por ranura (hay dos); se guarda sola. */
class SaveStore(context: Context, slot: Int = 1) {
    // La ranura 1 conserva el nombre histórico del archivo para no perder partidas guardadas.
    private val name = if (slot == 1) "career" else "career$slot"
    private val file = File(context.filesDir, "$name.json")
    private val tmp = File(context.filesDir, "$name.json.tmp")

    fun load(): Career? = runCatching {
        if (file.exists()) SaveCodec.decode(file.readText()) else null
    }.getOrNull()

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
        io.submit { file.delete() }.get()
    }

    fun exists() = file.exists()

    private companion object {
        /** Un solo hilo para todas las ranuras: lo que se pide primero se escribe primero. */
        val io: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "save-store").apply { isDaemon = true } }
    }
}
