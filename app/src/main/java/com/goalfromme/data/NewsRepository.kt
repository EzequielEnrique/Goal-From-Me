package com.goalfromme.data

import android.content.Context
import com.goalfromme.i18n.Lang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private class NewsCache(val fetchedAt: Long, val items: List<NewsItem>)

/** Lo que se muestra: las notas, cuándo se bajaron y si no se pudo actualizar (entonces son las últimas guardadas). */
class NewsResult(val items: List<NewsItem>, val fetchedAt: Long, val offline: Boolean)

/**
 * Trae las noticias del idioma elegido de todos sus medios a la vez y se queda con la última tanda en el teléfono: sin conexión
 * (o con las noticias por Internet apagadas) se siguen viendo las últimas que se bajaron. No vuelve a pedir antes de [TTL_MS],
 * salvo que el jugador toque "Actualizar".
 */
class NewsRepository(private val context: Context) {
    companion object {
        const val TTL_MS = 15 * 60_000L
        private val json = Json { ignoreUnknownKeys = true }
    }

    private fun file(lang: Lang) = File(context.filesDir, "news_${lang.code}.json")

    private fun readCache(lang: Lang): NewsCache? = runCatching {
        val f = file(lang)
        if (f.exists()) json.decodeFromString(NewsCache.serializer(), f.readText()) else null
    }.getOrNull()

    private fun writeCache(lang: Lang, items: List<NewsItem>, now: Long) {
        runCatching {
            val tmp = File(context.filesDir, "news_${lang.code}.json.tmp")
            tmp.writeText(json.encodeToString(NewsCache.serializer(), NewsCache(now, items)))
            tmp.renameTo(file(lang))
        }
    }

    /** Lo último guardado, sin tocar la red. */
    suspend fun cached(lang: Lang): NewsResult? = withContext(Dispatchers.IO) {
        readCache(lang)?.let { NewsResult(it.items, it.fetchedAt, offline = false) }
    }

    /**
     * Las noticias de [lang]. [online] es falso si el jugador apagó las noticias por Internet. Devuelve null si no hay nada
     * guardado y tampoco se pudo bajar.
     */
    suspend fun load(lang: Lang, force: Boolean, online: Boolean, now: Long = System.currentTimeMillis()): NewsResult? =
        withContext(Dispatchers.IO) {
            val cache = readCache(lang)
            if (cache != null && !force && now - cache.fetchedAt < TTL_MS) return@withContext NewsResult(cache.items, cache.fetchedAt, offline = false)
            if (!online) return@withContext cache?.let { NewsResult(it.items, it.fetchedAt, offline = true) }
            val results = coroutineScope {
                NewsFeed.sourcesFor(lang).map { s ->
                    async(Dispatchers.IO) { NewsFeed.download(s.url)?.let { xml -> NewsFeed.parse(xml, s, now) } }
                }.awaitAll()
            }
            val ok = results.filterNotNull().filter { it.isNotEmpty() }
            if (ok.isEmpty()) return@withContext cache?.let { NewsResult(it.items, it.fetchedAt, offline = true) }
            val items = NewsFeed.merge(ok)
            writeCache(lang, items, now)
            NewsResult(items, now, offline = false)
        }
}
