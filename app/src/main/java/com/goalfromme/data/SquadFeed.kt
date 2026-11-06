package com.goalfromme.data

import com.goalfromme.engine.RawPlayer
import com.goalfromme.engine.RawSquad
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Planteles reales desde Promiedos (https://www.promiedos.com.ar). El sitio no tiene una API pública: cada página de
 * club trae sus datos dentro del HTML (`__NEXT_DATA__`), y de ahí se leen los jugadores. Si el sitio cambia el formato,
 * [parseTeamPage] devuelve null y el juego sigue con la foto guardada en la app (assets/squads) o con planteles inventados.
 */
object PromiedosFeed {
    const val BASE = "https://www.promiedos.com.ar/team/"
    private val NEXT_DATA = Regex("<script id=\"__NEXT_DATA__\"[^>]*>(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
    private val json = Json { ignoreUnknownKeys = true }
    private val GROUP_LINE = mapOf("Arqueros" to 0, "Defensores" to 1, "Mediocampistas" to 2, "Delanteros" to 3)

    private fun JsonElement?.str(): String = (this as? JsonPrimitive)?.content.orEmpty()

    /** Los jugadores (sin cuerpo técnico) de la página de un club; null si no se entiende la página. */
    fun parseTeamPage(html: String): List<RawPlayer>? {
        val body = NEXT_DATA.find(html)?.groupValues?.get(1) ?: return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val groups = runCatching {
            root["props"]!!.jsonObject["pageProps"]!!.jsonObject["data"]!!.jsonObject["squad"]!!.jsonObject["groups"]!!.jsonArray
        }.getOrNull() ?: return null
        val out = ArrayList<RawPlayer>()
        for (g in groups) {
            val group = g as? JsonObject ?: continue
            val line = GROUP_LINE[group["name"].str()] ?: continue
            val rows = (group["rows"] as? JsonArray) ?: continue
            for (r in rows) {
                val o = ((r as? JsonObject)?.get("entity") as? JsonObject)?.get("object") as? JsonObject ?: continue
                if ((o["is_staff"] as? JsonPrimitive)?.content == "true") continue
                val name = o["name"].str().trim()
                if (name.isEmpty()) continue
                out += RawPlayer(name, o["sname"].str(), line, birthIso(o["birthdate"].str()))
            }
        }
        return if (out.isEmpty()) null else out
    }

    /** "14/04/1981" → "1981-04-14". */
    internal fun birthIso(dmy: String): String {
        val m = Regex("(\\d{2})/(\\d{2})/(\\d{4})").matchEntire(dmy.trim()) ?: return ""
        return "${m.groupValues[3]}-${m.groupValues[2]}-${m.groupValues[1]}"
    }

    /** Baja una página con tiempos cortos; null si falla (sin red, sitio caído, bloqueo…). */
    fun download(path: String, timeoutMs: Int = 7000): String? = runCatching {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", "GoalFromMe/1.0 (juego de Android; planteles al iniciar una carrera)")
        c.setRequestProperty("Accept-Language", "es-AR,es;q=0.9")
        try {
            if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            c.disconnect()
        }
    }.getOrNull()
}

/** Pone al día los planteles: baja los que tienen dirección y reemplaza los que logra bajar. */
object SquadSync {
    class Result(val squads: Map<String, RawSquad>, val updated: Int, val attempted: Int)

    /**
     * [known]: lo que ya hay (foto de la app o caché). [wanted]: claves de los clubes del mundo, los más importantes primero.
     * [fetch]: baja el HTML de una dirección (null si falla). Corta al llegar a [deadlineMs]; lo que no llegó queda como estaba.
     */
    suspend fun refresh(
        known: Map<String, RawSquad>,
        wanted: List<String>,
        fetch: suspend (String) -> String?,
        parallel: Int = 6,
        deadlineMs: Long = 25_000,
        maxAgeMs: Long = 6L * 3600_000,
        now: Long = System.currentTimeMillis(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result {
        val todo = wanted.distinct().mapNotNull { k -> known[k]?.takeIf { !it.url.isNullOrEmpty() && now - it.atMillis > maxAgeMs } }
        val fresh = ConcurrentHashMap<String, RawSquad>()
        var done = 0
        onProgress(0, todo.size)
        if (todo.isNotEmpty()) {
            val gate = Semaphore(parallel)
            withTimeoutOrNull(deadlineMs) {
                coroutineScope {
                    todo.map { src ->
                        async {
                            gate.withPermit {
                                val players = fetch(src.url!!)?.let { PromiedosFeed.parseTeamPage(it) }
                                if (players != null) fresh[src.key] = RawSquad(src.key, src.url, players, now)
                                synchronized(this@SquadSync) { done++; onProgress(done, todo.size) }
                            }
                        }
                    }.awaitAll()
                }
            }
        }
        return Result(known + fresh, fresh.size, todo.size)
    }
}

/** Corre [block] fuera del hilo principal. */
suspend fun <T> io(block: suspend CoroutineScope.() -> T): T = withContext(Dispatchers.IO, block)
