package com.goalfromme.data

import android.content.Context
import com.goalfromme.world.RawPlayer
import com.goalfromme.world.RawSquad
import com.goalfromme.world.RealSquads
import com.goalfromme.world.RealWorld
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Donde viven los planteles reales: la foto que viene con la app (assets/squads, hecha con tools/fetch_promiedos.py) y
 * lo último que se bajó de Internet (caché en el teléfono). Lo más nuevo gana.
 */
class SquadCatalog(private val context: Context) {
    private val cacheFile get() = File(context.filesDir, "squads_cache.json")

    /** La foto de la app: un archivo por liga (AR.json, AR2.json, EN.json…). */
    fun snapshot(): Map<String, RawSquad> {
        val out = HashMap<String, RawSquad>()
        val names = runCatching { context.assets.list("squads") }.getOrNull().orEmpty()
        for (n in names) {
            val text = runCatching { context.assets.open("squads/$n").bufferedReader().use { it.readText() } }.getOrNull() ?: continue
            for (sq in parseSnapshot(text)) out[sq.key] = sq
        }
        return out
    }

    fun cache(): Map<String, RawSquad> =
        runCatching { if (cacheFile.exists()) parseCache(cacheFile.readText()).associateBy { it.key } else emptyMap() }.getOrDefault(emptyMap())

    fun saveCache(squads: Collection<RawSquad>) {
        runCatching { cacheFile.writeText(encodeCache(squads)) }
    }

    /** Foto + caché: para cada club, lo más reciente. Se le puede pasar la foto si ya se leyó, para no leerla dos veces. */
    fun merged(snapshot: Map<String, RawSquad> = snapshot()): Map<String, RawSquad> {
        val all = HashMap(snapshot)
        for ((k, v) in cache()) if (all[k]?.let { v.atMillis >= it.atMillis } != false) all[k] = v
        return all
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        private fun str(e: JsonElement?): String = (e as? JsonPrimitive)?.content.orEmpty()

        private fun players(a: JsonArray): List<RawPlayer> = a.mapNotNull { e ->
            val f = e as? JsonArray ?: return@mapNotNull null
            val name = str(f.getOrNull(0))
            if (name.isBlank()) null
            else RawPlayer(name, str(f.getOrNull(1)), "GDMF".indexOf(str(f.getOrNull(2)).firstOrNull() ?: 'M').coerceAtLeast(0), str(f.getOrNull(3)))
        }

        /** Un archivo de la foto: {"league":"AR","at":"2026-11-06","clubs":[{"n":"Boca Juniors","p":"boca/abc","pl":[[nombre,corto,G|D|M|F,nacimiento]]}]}. */
        fun parseSnapshot(text: String): List<RawSquad> {
            val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return emptyList()
            val league = str(root["league"])
            val country = RealWorld.LEAGUES.firstOrNull { it.key == league.take(2) }?.country ?: return emptyList()
            val at = runCatching { LocalDate.parse(str(root["at"])).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrDefault(0L)
            return (root["clubs"] as? JsonArray).orEmpty().mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val pl = players(o["pl"] as? JsonArray ?: return@mapNotNull null)
                RawSquad(RealSquads.clubKey(country, str(o["n"])), str(o["p"]).ifEmpty { null }, pl, at)
            }
        }

        fun encodeCache(squads: Collection<RawSquad>): String = buildJsonObject {
            put("clubs", buildJsonArray {
                for (s in squads) add(buildJsonObject {
                    put("k", s.key)
                    put("u", s.url.orEmpty())
                    put("t", s.atMillis)
                    put("pl", buildJsonArray {
                        for (p in s.players) add(buildJsonArray {
                            add(JsonPrimitive(p.name)); add(JsonPrimitive(p.short)); add(JsonPrimitive("GDMF"[p.line].toString())); add(JsonPrimitive(p.birth))
                        })
                    })
                })
            })
        }.toString()

        fun parseCache(text: String): List<RawSquad> {
            val root = json.parseToJsonElement(text).jsonObject
            return (root["clubs"] as? JsonArray).orEmpty().mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                RawSquad(str(o["k"]), str(o["u"]).ifEmpty { null }, players(o["pl"]!!.jsonArray), str(o["t"]).toLongOrNull() ?: 0L)
            }
        }
    }
}

/** Ajustes de red del juego (se guardan solos). */
object NetPrefs {
    private const val PREFS = "settings"
    var squadsOnline by androidx.compose.runtime.mutableStateOf(true)
        private set

    /** Noticias de fútbol desde Internet. Apagado, solo se ven las últimas que se guardaron. */
    var newsOnline by androidx.compose.runtime.mutableStateOf(true)
        private set

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        squadsOnline = p.getBoolean("squadsOnline", true)
        newsOnline = p.getBoolean("newsOnline", true)
    }

    fun changeSquadsOnline(context: Context, on: Boolean) {
        squadsOnline = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("squadsOnline", on).apply()
    }

    fun changeNewsOnline(context: Context, on: Boolean) {
        newsOnline = on
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("newsOnline", on).apply()
    }
}
