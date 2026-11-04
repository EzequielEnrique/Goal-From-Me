package com.goalfromme.data

import android.content.Context
import com.goalfromme.model.Career
import kotlinx.serialization.json.Json
import java.io.File

object SaveCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        allowSpecialFloatingPointValues = true
    }

    fun encode(c: Career): String = json.encodeToString(Career.serializer(), c)
    fun decode(text: String): Career = json.decodeFromString(Career.serializer(), text)
}

/** Modo historia: hay una sola partida y se guarda sola. */
class SaveStore(context: Context) {
    private val file = File(context.filesDir, "career.json")
    private val tmp = File(context.filesDir, "career.json.tmp")

    fun load(): Career? = runCatching {
        if (file.exists()) SaveCodec.decode(file.readText()) else null
    }.getOrNull()

    fun save(c: Career) {
        // Escritura atómica: si el teléfono se apaga a mitad, la partida anterior sigue sana.
        tmp.writeText(SaveCodec.encode(c))
        tmp.renameTo(file)
    }

    fun delete() {
        file.delete()
    }

    fun exists() = file.exists()
}
