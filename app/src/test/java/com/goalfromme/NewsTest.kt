package com.goalfromme

import com.goalfromme.data.NewsFeed
import com.goalfromme.data.NewsItem
import com.goalfromme.data.NewsSource
import com.goalfromme.i18n.I18n
import com.goalfromme.i18n.Lang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.ZonedDateTime

class NewsTest {
    @After fun back() = I18n.apply(Lang.ES, null)

    private val now = ZonedDateTime.parse("2026-11-07T12:00:00Z").toInstant().toEpochMilli()
    private val es = NewsSource("t", "Medio", "https://example.com/rss", Lang.ES)
    private val transfers = NewsSource("t", "Fichajes FC", "https://example.com/rss", Lang.ES, transfers = true)

    private fun rss(vararg items: String) =
        """<?xml version="1.0" encoding="UTF-8"?><rss xmlns:media="http://search.yahoo.com/mrss/" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:dc="http://purl.org/dc/elements/1.1/" version="2.0"><channel><title>x</title>${items.joinToString("")}</channel></rss>"""

    @Test
    fun bbcStyleFeedGetsABiggerPhoto() {
        val xml = rss(
            """<item><title><![CDATA[Dewsbury-Hall's Everton heroics]]></title>
            <description><![CDATA[Kiernan scores a stunning goal.]]></description>
            <link>https://www.bbc.co.uk/sport/football/articles/cm4g114p9e7go?at_medium=RSS</link>
            <pubDate>Fri, 06 Nov 2026 23:53:06 GMT</pubDate>
            <media:thumbnail width="240" height="135" url="https://ichef.bbci.co.uk/ace/standard/240/cpsprodpb/8417/live/c55f.jpg"/></item>""",
        )
        val n = NewsFeed.parse(xml, es, now).single()
        assertEquals("Dewsbury-Hall's Everton heroics", n.title)
        assertEquals("Kiernan scores a stunning goal.", n.summary)
        assertEquals("https://ichef.bbci.co.uk/ace/standard/800/cpsprodpb/8417/live/c55f.jpg", n.image)
        assertEquals("Medio", n.source)
        assertTrue(n.publishedMs < now)
    }

    @Test
    fun guardianStylePicksTheMediumPhotoAndStripsHtml() {
        val xml = rss(
            """<item><title>Bellinghams celebrate beautiful story as Jobe joins Jude</title>
            <link>https://www.theguardian.com/football/2026/nov/06/jude-jobe</link>
            <description>&lt;ul&gt;&lt;li&gt;&lt;p&gt;Jude had asked head coach to scout Dortmund midfielder&lt;/p&gt;&lt;/li&gt;&lt;/ul&gt;&lt;p&gt;Thomas Tuchel has&amp;nbsp;named&lt;/p&gt;</description>
            <pubDate>Fri, 06 Nov 2026 19:00:50 GMT</pubDate>
            <media:content width="140" url="https://i.guim.co.uk/a.jpg?width=140"><media:credit>x</media:credit></media:content>
            <media:content width="460" url="https://i.guim.co.uk/a.jpg?width=460"/>
            <media:content width="700" url="https://i.guim.co.uk/a.jpg?width=700"/></item>""",
        )
        val n = NewsFeed.parse(xml, es, now).single()
        assertEquals("https://i.guim.co.uk/a.jpg?width=700", n.image)
        assertEquals("Jude had asked head coach to scout Dortmund midfielder Thomas Tuchel has named", n.summary)
    }

    @Test
    fun emptyThumbnailFallsBackToMediaContent_andDatesWithoutWeekdayWork() {
        val xml = rss(
            """<item><title><![CDATA[ Luis García Plaza: "Sivera no paró ni un penalti" ]]></title>
            <link>https://www.marca.com/futbol/sevilla/2026/11/07/x.html</link>
            <media:content type="image/jpeg" medium="image" url="https://objetos.marca.com/a.jpeg"/>
            <media:thumbnail url="" width="" height="" />
            <pubDate>07 Nov 2026 00:30:00 +0100</pubDate></item>""",
        )
        val n = NewsFeed.parse(xml, es, now).single()
        assertEquals("https://objetos.marca.com/a.jpeg", n.image)
        assertEquals("Luis García Plaza: \"Sivera no paró ni un penalti\"", n.title)
        assertEquals(ZonedDateTime.parse("2026-11-06T23:30:00Z").toInstant().toEpochMilli(), n.publishedMs)
    }

    @Test
    fun enclosureAndImgInDescriptionAreUsedAsFallbacks_andSkyPhotosGetLighter() {
        val xml = rss(
            """<item><title>Papers: Man Utd handed boost in pursuit of Balde</title><description></description>
            <link>https://www.skysports.com/football/news/12691/1/x</link><pubDate>Thu, 05 Nov 2026 17:15:00 GMT</pubDate>
            <enclosure type="image/jpg" url="https://e0.365dm.com/26/11/1920x1080/sky.jpg?2026" length="123456"/></item>""",
            """<item><title>El Periódico: el fichaje que llega al Barça</title>
            <description>&lt;img src="//estaticos.elperiodico.com/foto.jpg"&gt; Texto de la nota</description>
            <link>http://www.elperiodico.com/es/futbol/nota.html</link><pubDate>Sat, 07 Nov 2026 01:32:10 +0200</pubDate></item>""",
        )
        val items = NewsFeed.parse(xml, es, now)
        assertEquals("https://e0.365dm.com/26/11/768x432/sky.jpg?2026", items[0].image)
        assertEquals("", items[0].summary)
        assertEquals("https://estaticos.elperiodico.com/foto.jpg", items[1].image)
        assertEquals("Texto de la nota", items[1].summary)
    }

    @Test
    fun badItemsAreDropped() {
        val xml = rss(
            """<item><title>Una nota demasiado vieja para mostrar</title><link>https://a.com/1</link><pubDate>Mon, 01 Jan 2024 10:00:00 GMT</pubDate></item>""",
            """<item><title>Una nota sin enlace para abrir</title><pubDate>Fri, 06 Nov 2026 10:00:00 GMT</pubDate></item>""",
            """<item><title>Una nota sin fecha conocida</title><link>https://a.com/3</link></item>""",
            """<item><title>Corto</title><link>https://a.com/4</link><pubDate>Fri, 06 Nov 2026 10:00:00 GMT</pubDate></item>""",
            """<item><title>Una nota con enlace peligroso</title><link>javascript:alert(1)</link><pubDate>Fri, 06 Nov 2026 10:00:00 GMT</pubDate></item>""",
            """<item><title>Esta sí es una nota buena</title><link>https://a.com/ok</link><pubDate>Fri, 06 Nov 2026 10:00:00 GMT</pubDate>
               <enclosure type="image/jpeg" url="data:image/png;base64,AAAA"/></item>""",
        )
        val items = NewsFeed.parse(xml, es, now)
        assertEquals(listOf("https://a.com/ok"), items.map { it.link })
        assertNull("una imagen que no es https se descarta", items.single().image)
    }

    @Test
    fun garbageAndHostileXmlDoNotCrash() {
        assertTrue(NewsFeed.parse("", es, now).isEmpty())
        assertTrue(NewsFeed.parse("<html><body>Just a moment...</body></html>", es, now).isEmpty())
        assertTrue(NewsFeed.parse("<rss><channel><item><title>roto", es, now).isEmpty())
        // Una entidad externa no debe leerse del disco.
        val hostile = """<?xml version="1.0"?><!DOCTYPE r [<!ENTITY x SYSTEM "file:///etc/passwd">]><rss><channel><item><title>&x; nota</title><link>https://a.com/x</link><pubDate>Fri, 06 Nov 2026 10:00:00 GMT</pubDate></item></channel></rss>"""
        val items = NewsFeed.parse(hostile, es, now)
        assertTrue(items.none { "root:" in it.title })
    }

    @Test
    fun transferNewsAreRecognised() {
        assertTrue(NewsFeed.looksLikeTransfer("El Barça cierra el fichaje de un lateral"))
        assertTrue(NewsFeed.looksLikeTransfer("Oferta por el delantero: traspaso de 40 millones"))
        assertTrue(NewsFeed.looksLikeTransfer("Man Utd close in on Balde, medical booked"))
        assertTrue(NewsFeed.looksLikeTransfer("Winger set to join Arsenal on loan"))
        assertTrue(NewsFeed.looksLikeTransfer("Cedido hasta junio al Getafe"))
        assertFalse(NewsFeed.looksLikeTransfer("Resumen del partido: 2-1 en el clásico"))
        assertFalse(NewsFeed.looksLikeTransfer("Everton comeback win vs Coventry"))
        // Un feed que solo trae mercado de pases marca todo como fichaje.
        val xml = rss("""<item><title>Resumen de la jornada del domingo</title><link>https://a.com/1</link><pubDate>Fri, 06 Nov 2026 10:00:00 GMT</pubDate></item>""")
        assertTrue(NewsFeed.parse(xml, transfers, now).single().transfer)
        assertFalse(NewsFeed.parse(xml, es, now).single().transfer)
    }

    private fun item(link: String, title: String, ms: Long) = NewsItem(link, title, "", null, "X", ms, false)

    @Test
    fun mergeSortsNewestFirstAndRemovesRepeats() {
        val a = listOf(item("https://a.com/1?ref=rss", "Gran fichaje del Real Madrid", 100), item("https://a.com/2", "Otra nota", 300))
        val b = listOf(item("https://a.com/1#x", "Gran fichaje del Real Madrid", 100), item("https://b.com/9", "¡Gran   fichaje del real madrid!", 200), item("https://b.com/3", "Nota nueva", 400))
        val merged = NewsFeed.merge(listOf(a, b))
        // De dos copias del mismo titular (mismo enlace, o casi el mismo texto) queda la más nueva.
        assertEquals(listOf("Nota nueva", "Otra nota", "¡Gran   fichaje del real madrid!"), merged.map { it.title })
        assertEquals(NewsFeed.MAX_ITEMS, NewsFeed.merge(listOf((1..200).map { item("https://a.com/$it", "Titular número $it", it.toLong()) })).size)
    }

    @Test
    fun agoIsReadableAndTranslates() {
        val min = 60_000L
        assertEquals("ahora", NewsFeed.ago(now - 30_000, now))
        assertEquals("hace 5 min", NewsFeed.ago(now - 5 * min, now))
        assertEquals("hace 3 h", NewsFeed.ago(now - 190 * min, now))
        assertEquals("hace 2 d", NewsFeed.ago(now - 49 * 60 * min, now))
        assertEquals("ahora", NewsFeed.ago(now + 10 * min, now))
        val f = listOf("src/main/assets/i18n/en.tsv", "app/src/main/assets/i18n/en.tsv").map(::File).first { it.exists() }
        I18n.apply(Lang.EN, I18n.parse(f.readLines()))
        assertEquals("5 min ago", I18n.tr("hace 5 min"))
        assertEquals("3 h ago", I18n.tr("hace 3 h"))
        assertEquals("2 d ago", I18n.tr("hace 2 d"))
        assertEquals("just now", I18n.tr("ahora"))
        assertEquals("Updated 12 min ago", I18n.tr("Actualizado hace 12 min"))
    }

    @Test
    fun everyNewsTextHasAnEnglishTranslation() {
        val f = listOf("src/main/assets/i18n/en.tsv", "app/src/main/assets/i18n/en.tsv").map(::File).first { it.exists() }
        val keys = f.readLines().map { it.substringBefore('\t') }.toSet()
        val texts = listOf(
            "Volver", "Actualizar", "Todas", "Fichajes", "Noticias", "Fichaje", "Noticias del fútbol",
            "Fichajes y novedades de los futbolistas, al día.",
            "Las noticias por Internet están apagadas en Ajustes: se ven las últimas que se guardaron.",
            "Sin conexión: se ven las últimas noticias que se guardaron.",
            "Buscando las últimas noticias…", "Actualizado {0}", "Por ahora no hay fichajes en las noticias.",
            "No hay noticias guardadas. Conéctate a Internet para ver las últimas.", "No hay noticias por ahora.",
            "Las noticias son de cada medio, que aparece en cada nota. Toca una para leerla completa en su sitio.",
            "Las noticias de fútbol (fichajes y vida de los futbolistas) se bajan de sitios de noticias. Con esto en no solo se ven las últimas que se guardaron.",
        )
        val missing = texts.filter { it !in keys }
        assertTrue("sin traducción al inglés: $missing", missing.isEmpty())
    }

    @Test
    fun everySourceHasAnHttpsUrlAndBothLanguagesHaveSomeTransferFeed() {
        for (s in NewsFeed.SOURCES) assertTrue(s.url, s.url.startsWith("https://"))
        for (lang in Lang.entries) {
            val list = NewsFeed.sourcesFor(lang)
            assertTrue("$lang necesita varias fuentes", list.size >= 3)
            assertTrue("$lang necesita un feed de fichajes", list.any { it.transfers })
        }
    }

    /**
     * Prueba contra Internet de verdad (apagada por defecto, para que los tests no dependan de la red):
     * `NEWS_LIVE=1 ./gradlew :app:testDebugUnitTest --tests "*NewsTest.liveFeedsStillParse"`.
     */
    @Test
    fun liveFeedsStillParse() {
        assumeTrue("define NEWS_LIVE=1 para probar con Internet", System.getenv("NEWS_LIVE") == "1")
        val nowMs = System.currentTimeMillis()
        val report = StringBuilder()
        var working = 0
        for (s in NewsFeed.SOURCES) {
            val xml = NewsFeed.download(s.url)
            val items = xml?.let { NewsFeed.parse(it, s, nowMs) }.orEmpty()
            val withImage = items.count { it.image != null }
            report.append("${s.id}: ${if (xml == null) "SIN RESPUESTA" else "${items.size} notas, $withImage con foto"}\n")
            if (items.isNotEmpty()) {
                working++
                assertNotNull(items.first().link)
            }
        }
        File("build").also { it.mkdirs() }.resolve("news-live-report.txt").writeText(report.toString())
        assertTrue("Casi ninguna fuente respondió:\n$report", working >= 5)
    }
}
