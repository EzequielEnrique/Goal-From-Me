package com.goalfromme.data

import com.goalfromme.i18n.Lang
import kotlinx.serialization.Serializable
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

/** Un medio del que se leen titulares. [transfers]: todo lo que publica es de mercado de pases. */
class NewsSource(val id: String, val name: String, val url: String, val lang: Lang, val transfers: Boolean = false)

/** Una noticia: titular, bajada corta, foto y el enlace a la nota completa, que se lee en el sitio del medio. */
@Serializable
data class NewsItem(
    val link: String,
    val title: String,
    val summary: String,
    val image: String?,
    val source: String,
    val publishedMs: Long,
    val transfer: Boolean,
)

/**
 * Noticias de fútbol "en vivo" desde los feeds RSS públicos de varios medios. De cada nota se muestra solo lo que el propio feed
 * publica para eso (titular, un resumen corto y la foto de portada) con el nombre del medio y un enlace a la nota original.
 *
 * Si un medio cambia o cierra su feed, esa fuente simplemente deja de aparecer; el juego sigue con las demás. Para sumar o
 * quitar medios alcanza con editar [SOURCES].
 */
object NewsFeed {
    val SOURCES = listOf(
        // Español: fichajes primero, después fútbol general (con acento en la Argentina).
        NewsSource("md_fichajes", "Mundo Deportivo", "https://www.mundodeportivo.com/feed/rss/futbol/fichajes", Lang.ES, transfers = true),
        NewsSource("marca", "Marca", "https://www.marca.com/rss/futbol/primera-division.xml", Lang.ES),
        NewsSource("md_futbol", "Mundo Deportivo", "https://www.mundodeportivo.com/feed/rss/futbol", Lang.ES),
        NewsSource("ole", "Olé", "https://www.ole.com.ar/rss/ultimas-noticias/", Lang.ES),
        // English
        NewsSource("sky_transfers", "Sky Sports", "https://www.skysports.com/rss/12691", Lang.EN, transfers = true),
        NewsSource("bbc", "BBC Sport", "https://feeds.bbci.co.uk/sport/football/rss.xml", Lang.EN),
        NewsSource("guardian", "The Guardian", "https://www.theguardian.com/football/rss", Lang.EN),
        NewsSource("sky_football", "Sky Sports", "https://www.skysports.com/rss/11095", Lang.EN),
    )

    fun sourcesFor(lang: Lang) = SOURCES.filter { it.lang == lang }

    /** Notas más viejas que esto no se muestran. */
    const val MAX_AGE_DAYS = 10
    const val MAX_ITEMS = 80

    // ------------------------------------------------------------ descarga

    /** Baja un feed con tiempos cortos; null si falla (sin red, sitio caído, bloqueo…). */
    fun download(url: String, timeoutMs: Int = 8000): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android; Mobile) GoalFromMe/0.1")
        c.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml, */*")
        try {
            if (c.responseCode != 200) null else c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }.getOrNull()

    // ------------------------------------------------------------ lectura del RSS

    private fun builder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        // Un feed no necesita DTD ni entidades externas: se apagan donde el motor de XML lo permite.
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { isXIncludeAware = false }
        runCatching { isExpandEntityReferences = false }
    }.newDocumentBuilder()

    private fun children(e: Element, tag: String): List<Element> {
        val out = ArrayList<Element>()
        var n: Node? = e.firstChild
        while (n != null) {
            if (n is Element && n.tagName == tag) out += n
            n = n.nextSibling
        }
        return out
    }

    private fun text(e: Element, tag: String): String = children(e, tag).firstOrNull()?.textContent?.trim().orEmpty()

    /** Las notas de un feed RSS. Devuelve lista vacía si no es un RSS válido. [nowMs] pone el límite de antigüedad. */
    fun parse(xml: String, source: NewsSource, nowMs: Long): List<NewsItem> {
        val doc = runCatching { builder().parse(InputSource(StringReader(xml.trimStart('\uFEFF', ' ', '\n', '\r', '\t')))) }.getOrNull()
            ?: return emptyList()
        val nodes = doc.getElementsByTagName("item")
        val out = ArrayList<NewsItem>()
        for (i in 0 until nodes.length) {
            val item = nodes.item(i) as? Element ?: continue
            val title = clean(text(item, "title"))
            val link = linkOf(item) ?: continue
            if (title.length < 8) continue
            val published = dateOf(item) ?: continue
            val ageMs = nowMs - published
            if (ageMs > MAX_AGE_DAYS * 86_400_000L) continue
            val rawDescription = text(item, "description")
            val summary = shorten(clean(rawDescription), 220)
            val image = imageOf(item, rawDescription)?.let(::improveImage)
            val transfer = source.transfers || looksLikeTransfer("$title $summary")
            out += NewsItem(link, title, if (summary.equals(title, true)) "" else summary, image, source.name, minOf(published, nowMs), transfer)
        }
        return out
    }

    private fun linkOf(item: Element): String? {
        val candidates = listOf(text(item, "link"), children(item, "guid").firstOrNull()?.takeIf { it.getAttribute("isPermaLink") != "false" }?.textContent.orEmpty())
        return candidates.map { it.trim() }.firstOrNull { it.startsWith("https://") || it.startsWith("http://") }
    }

    // ---- fotos

    private val IMG_SRC = Regex("""<img[^>]+src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private fun imageOf(item: Element, rawDescription: String): String? {
        // media:content con varios tamaños (The Guardian): el más cercano a 700 px de ancho.
        val media = children(item, "media:content").filter {
            val type = it.getAttribute("type")
            val medium = it.getAttribute("medium")
            it.getAttribute("url").isNotBlank() && (type.startsWith("image") || medium == "image" || (type.isEmpty() && medium.isEmpty()))
        }
        if (media.isNotEmpty()) {
            val best = media.minByOrNull { kotlin.math.abs((it.getAttribute("width").toIntOrNull() ?: 700) - 700) }!!
            return best.getAttribute("url").trim()
        }
        children(item, "media:thumbnail").map { it.getAttribute("url").trim() }.firstOrNull { it.isNotEmpty() }?.let { return it }
        children(item, "enclosure").firstOrNull {
            val type = it.getAttribute("type")
            val url = it.getAttribute("url")
            url.isNotBlank() && (type.startsWith("image") || (type.isEmpty() && IMAGE_EXT.containsMatchIn(url)))
        }?.let { return it.getAttribute("url").trim() }
        // Último recurso: la primera <img> del texto del artículo.
        val html = text(item, "content:encoded").ifEmpty { rawDescription }
        return IMG_SRC.find(html)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private val IMAGE_EXT = Regex("""\.(jpe?g|png|webp)(\?|$)""", RegexOption.IGNORE_CASE)

    /** Solo https (Android no deja bajar por http) y, donde el medio lo permite, una versión más liviana que la original. */
    fun improveImage(url0: String): String? {
        var url = url0.trim()
        if (url.startsWith("//")) url = "https:$url"
        if (url.startsWith("http://")) url = "https://" + url.removePrefix("http://")
        if (!url.startsWith("https://")) return null
        // BBC: la miniatura del feed es de 240 px; el mismo archivo existe en 800.
        url = url.replace(Regex("""(ichef\.bbci\.co\.uk/ace/standard/)\d+/"""), "$1800/")
        // Sky Sports: las fotos del feed son de 1920 px (casi 200 KB); la de 768 pesa un cuarto.
        url = url.replace("/1920x1080/", "/768x432/")
        return url
    }

    // ---- fechas

    private val RFC_NO_WEEKDAY = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm:ss Z", java.util.Locale.ENGLISH)

    private fun dateOf(item: Element): Long? {
        for (tag in listOf("pubDate", "dc:date", "dcterms:modified", "published", "updated")) {
            val t = text(item, tag)
            if (t.isNotEmpty()) parseDate(t)?.let { return it }
        }
        return null
    }

    private val RFC_NO_SECONDS = DateTimeFormatter.ofPattern("d MMM yyyy HH:mm Z", java.util.Locale.ENGLISH)

    internal fun parseDate(raw: String): Long? {
        val s = raw.trim().replace(Regex("\\s+"), " ")
        // Algunos medios ponen mal el día de la semana o lo omiten: sin él la fecha igual se entiende.
        val plain = s.replace(Regex("^[A-Za-z]{3,9},\\s*"), "").replace(Regex("\\s(GMT|UTC|UT|Z)$"), " +0000")
        return runCatching { ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { ZonedDateTime.parse(plain, RFC_NO_WEEKDAY).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { ZonedDateTime.parse(plain, RFC_NO_SECONDS).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
    }

    // ---- texto

    private val TAGS = Regex("<[^>]*>")
    private val SPACES = Regex("\\s+")

    /** Quita etiquetas HTML y entidades comunes que algunos medios dejan en el texto. */
    internal fun clean(s: String): String = decodeEntities(TAGS.replace(s, " ")).replace(SPACES, " ").trim()

    private fun decodeEntities(s: String): String {
        if ('&' !in s) return s
        val named = mapOf("&nbsp;" to " ", "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'", "&#39;" to "'", "&hellip;" to "…", "&ndash;" to "–", "&mdash;" to "—")
        var out = s
        for ((k, v) in named) out = out.replace(k, v)
        return Regex("&#(\\d+);").replace(out) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
    }

    private fun shorten(s: String, max: Int): String {
        if (s.length <= max) return s
        val cut = s.lastIndexOf(' ', max).takeIf { it > max / 2 } ?: max
        return s.substring(0, cut).trimEnd(',', ';', ':', '.', ' ') + "…"
    }

    // ------------------------------------------------------------ clasificación

    private val TRANSFER_WORDS = listOf(
        // español
        "fichaj", "traspaso", "ficha por", "firma por", "cedid", "cesion", "prestamo", "mercado de pases", "mercado de fichajes",
        "renovacion", "renueva", "rescision", "clausula", "oferta por", "refuerzo", "se va al", "llega al", "pretende a", "negocia",
        // inglés
        "transfer", "signing", "signs ", "loan", "bid for", "agree deal", "agrees deal", "release clause", "medical", "contract", "joins ",
        "set to join", "close in on", "swap deal",
    )

    private fun fold(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }

    /** ¿Habla del mercado de pases? Para los medios que mezclan todo en un solo feed. */
    fun looksLikeTransfer(text: String): Boolean {
        val t = fold(text) + " "
        return TRANSFER_WORDS.any { it in t }
    }

    // ------------------------------------------------------------ cuánto hace

    /** "ahora", "hace 5 min", "hace 3 h", "hace 2 d": en español, se traduce al mostrarlo. */
    fun ago(publishedMs: Long, nowMs: Long): String {
        val min = ((nowMs - publishedMs) / 60_000L).coerceAtLeast(0)
        return when {
            min < 2 -> "ahora"
            min < 60 -> "hace $min min"
            min < 60 * 24 -> "hace ${min / 60} h"
            else -> "hace ${min / (60 * 24)} d"
        }
    }

    // ------------------------------------------------------------ juntar

    /** Une las notas de varias fuentes: sin repetidas (mismo enlace o mismo titular), lo más nuevo primero. */
    fun merge(lists: List<List<NewsItem>>): List<NewsItem> {
        val seenLink = HashSet<String>()
        val seenTitle = HashSet<String>()
        val out = ArrayList<NewsItem>()
        for (item in lists.flatten().sortedByDescending { it.publishedMs }) {
            val key = item.link.substringBefore('#').substringBefore('?')
            val titleKey = fold(item.title).filter { it.isLetterOrDigit() }
            if (!seenLink.add(key) || !seenTitle.add(titleKey)) continue
            out += item
            if (out.size >= MAX_ITEMS) break
        }
        return out
    }
}
