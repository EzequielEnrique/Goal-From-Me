package com.goalfromme.audio

import android.content.Context
import android.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Voz neuronal de Google Cloud Text-to-Speech (opcional): mucho más natural que la del teléfono y con voces de hombre
 * por país. El jugador pone su propia clave en Ajustes; sin clave todo sigue con la voz del teléfono.
 * Cada frase que se baja queda guardada en el teléfono: la segunda vez que suena no hace falta Internet ni gasta cuota.
 */
object CloudVoice {
    private const val ENDPOINT = "https://texttospeech.googleapis.com/v1/text:synthesize"
    private const val CACHE_DIR = "relator"
    private const val MAX_CACHE_BYTES = 40L * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true }

    /** SSML de un mensaje: cada frase con su ritmo, tono y pausa. */
    fun ssml(chunks: List<Delivery.Chunk>, profile: NarratorProfile): String = buildString {
        append("<speak>")
        for (c in chunks) {
            val rate = (profile.rate * c.rate * 100).toInt().coerceIn(60, 160)
            // Tono en semitonos: ±12 st es una octava. Los multiplicadores del perfil se pasan a semitonos.
            val st = (12f * kotlin.math.ln(profile.pitch * c.pitch) / kotlin.math.ln(2f)).coerceIn(-8f, 8f)
            val vol = if (c.loud) "+4dB" else "+0dB"
            append("<prosody rate=\"$rate%\" pitch=\"${"%+.1f".format(java.util.Locale.US, st)}st\" volume=\"$vol\">")
            append(escape(c.text))
            append("</prosody>")
            if (c.gapMs > 0) append("<break time=\"${c.gapMs}ms\"/>")
        }
        append("</speak>")
    }

    internal fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** El idioma de una voz de Google por su nombre: "es-US-Neural2-B" → "es-US". */
    fun languageOf(voice: String) = voice.split('-').take(2).joinToString("-")

    fun requestBody(ssml: String, voice: String): String = buildJsonObject {
        put("input", buildJsonObject { put("ssml", ssml) })
        put("voice", buildJsonObject { put("languageCode", languageOf(voice)); put("name", voice) })
        put("audioConfig", buildJsonObject { put("audioEncoding", "MP3") })
    }.toString()

    /** El audio MP3 de la respuesta; null si vino un error o algo raro. */
    fun parseAudio(response: String): ByteArray? = runCatching {
        val b64 = (json.parseToJsonElement(response).jsonObject["audioContent"] as? JsonPrimitive)?.content ?: return null
        Base64.decode(b64, Base64.DEFAULT).takeIf { it.size > 200 }
    }.getOrNull()

    /** Igual que [parseAudio] pero sin depender de Android (para las pruebas). */
    internal fun parseAudioPlain(response: String): ByteArray? = runCatching {
        val b64 = (json.parseToJsonElement(response).jsonObject["audioContent"] as? JsonPrimitive)?.content ?: return null
        java.util.Base64.getMimeDecoder().decode(b64).takeIf { it.size > 200 }
    }.getOrNull()

    fun cacheKey(voice: String, ssml: String): String =
        MessageDigest.getInstance("SHA-1").digest("$voice|$ssml".toByteArray()).joinToString("") { "%02x".format(it) }

    private fun dir(context: Context) = File(context.cacheDir, CACHE_DIR).also { it.mkdirs() }

    /** El audio de [ssml] con [voice]: de la caché si ya se bajó, o de Internet. Null si no se pudo. */
    fun audio(context: Context, apiKey: String, voice: String, ssml: String, timeoutMs: Int = 8000): File? {
        val f = File(dir(context), cacheKey(voice, ssml) + ".mp3")
        if (f.exists() && f.length() > 200) { f.setLastModified(System.currentTimeMillis()); return f }
        val bytes = runCatching {
            val c = URL("$ENDPOINT?key=$apiKey").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            try {
                c.outputStream.use { it.write(requestBody(ssml, voice).toByteArray()) }
                if (c.responseCode == 200) parseAudio(c.inputStream.bufferedReader().use { it.readText() }) else null
            } finally {
                c.disconnect()
            }
        }.getOrNull() ?: return null
        val tmp = File(f.path + ".tmp")
        return runCatching { tmp.writeBytes(bytes); tmp.renameTo(f); f }.getOrNull()
    }

    /** Borra lo más viejo si la caché se pasó de tamaño. */
    fun trimCache(context: Context) {
        val files = dir(context).listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= MAX_CACHE_BYTES) break
            total -= f.length()
            f.delete()
        }
    }
}
