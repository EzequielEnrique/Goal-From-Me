package com.goalfromme

import com.goalfromme.audio.CloudVoice
import com.goalfromme.audio.Delivery
import com.goalfromme.audio.Mood
import com.goalfromme.audio.NarratorProfiles
import com.goalfromme.engine.FeedItem
import com.goalfromme.engine.FeedKind
import com.goalfromme.engine.RealWorld
import com.goalfromme.i18n.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** El relator: cada liga el suyo, frases con cadencia, voz neuronal opcional y relato sin colores. */
class RelatorVoiceTest {
    @Test
    fun everyLeagueHasItsNarrator() {
        for (l in RealWorld.LEAGUES) {
            val p = NarratorProfiles.forLeague(l.key)
            assertTrue(p.goalEs.isNotEmpty() && p.goalEn.isNotEmpty() && p.hypeEs.isNotEmpty() && p.concededEs.isNotEmpty())
            assertTrue(p.pitch < 1f)   // todos graves: el relator es un hombre
        }
        // No todas las ligas suenan igual.
        assertTrue(RealWorld.LEAGUES.map { NarratorProfiles.forLeague(it.key).id }.toSet().size >= 6)
        assertEquals(NarratorProfiles.ARGENTINA, NarratorProfiles.forLeague(null))
        assertEquals(NarratorProfiles.ALL.size, NarratorProfiles.ALL.map { it.id }.toSet().size)
        val r = Random(1)
        assertTrue(NarratorProfiles.ARGENTINA.goal(Lang.ES, r).contains("ool"))
        assertTrue(NarratorProfiles.forLeague("ES").hype(Lang.ES, r).isNotBlank())
    }

    @Test
    fun phrasesGetCadence() {
        val c = Delivery.chunks("Se acerca el área. ¡Remata Messi! ¿Entra?", Mood.NORMAL, 1.2f)
        assertEquals(3, c.size)
        // La exclamación sube de tono y de ritmo; la pregunta sube; la última frase declarativa cierra grave.
        assertTrue(c[1].pitch > c[0].pitch && c[1].rate > c[0].rate)
        assertTrue(c[2].pitch > 1f)
        assertTrue(c[0].gapMs > 0 && c.last().gapMs == 0)
        val calm = Delivery.chunks("Pasa el tiempo.", Mood.NORMAL, 1f).single()
        assertTrue(calm.pitch < 1f)
        // Un grito de gol se estira (más despacio) y va fuerte; la queja baja el ánimo.
        val shout = Delivery.chunks("¡Gooooool!", Mood.SHOUT, 1.3f).single()
        assertTrue(shout.loud && shout.pitch > 1.1f)
        assertTrue(Delivery.chunks("Se va afuera.", Mood.GROAN, 1f).single().rate < 1f)
    }

    @Test
    fun capsAreShoutedNotSpelled() {
        assertFalse(Delivery.clean("¡GOOOL DE MESSI!").contains("GOOOL"))
        assertTrue(Delivery.shoutedIn("¡GOOOL DE MESSI!"))
        // Un texto gritado se dice con emoción aunque no se haya pedido.
        val c = Delivery.chunks("¡GOOOL DE MESSI!", Mood.NORMAL, 1f).single()
        assertTrue(c.pitch > 1f)
        assertFalse(Delivery.clean("Minuto 34' ✦ Chilena").contains("'"))
    }

    @Test
    fun cloudRequestAndResponse() {
        val p = NarratorProfiles.ARGENTINA
        val ssml = CloudVoice.ssml(Delivery.chunks("¡Gooooool! Qué <golazo> & más.", Mood.SHOUT, p.drama), p)
        assertTrue(ssml.startsWith("<speak>") && ssml.endsWith("</speak>"))
        assertTrue(ssml.contains("<prosody") && ssml.contains("<break"))
        assertTrue("el texto se escapa", ssml.contains("&lt;golazo&gt;") && ssml.contains("&amp;"))
        assertEquals("es-US", CloudVoice.languageOf("es-US-Neural2-B"))
        assertEquals("en-GB", CloudVoice.languageOf(NarratorProfiles.forLeague("ES").cloudEn))
        val body = CloudVoice.requestBody(ssml, p.cloudEs)
        assertTrue(body.contains("\"languageCode\":\"es-US\"") && body.contains("\"name\":\"es-US-Neural2-B\"") && body.contains("MP3"))
        // Respuesta: audio en base64.
        val fake = ByteArray(500) { (it % 251).toByte() }
        val resp = "{\"audioContent\":\"" + java.util.Base64.getEncoder().encodeToString(fake) + "\"}"
        assertEquals(fake.toList(), CloudVoice.parseAudioPlain(resp)!!.toList())
        assertEquals(null, CloudVoice.parseAudioPlain("{\"error\":{\"code\":403}}"))
        // Misma frase y voz: misma clave de caché; otra voz: otra.
        assertEquals(CloudVoice.cacheKey("a", "x"), CloudVoice.cacheKey("a", "x"))
        assertTrue(CloudVoice.cacheKey("a", "x") != CloudVoice.cacheKey("b", "x"))
    }

    @Test
    fun onlyWhatYouDoIsHighlighted() {
        fun item(k: FeedKind, mine: Boolean = false) = FeedItem("10'", "texto", k, mine = mine)
        assertTrue(item(FeedKind.MY_GOOD).highlight && item(FeedKind.MY_BAD).highlight && item(FeedKind.MY_BIG).highlight)
        assertTrue(item(FeedKind.GOAL_MINE, mine = true).highlight)
        assertTrue(item(FeedKind.SUB, mine = true).highlight)
        // Los goles de tus compañeros, los del rival, las faltas y lo demás van planos.
        assertFalse(item(FeedKind.GOAL_MINE).highlight)
        assertFalse(item(FeedKind.GOAL_OPP).highlight)
        assertFalse(item(FeedKind.INFO).highlight || item(FeedKind.WHISTLE).highlight || item(FeedKind.CARD).highlight)
        assertNotNull(NarratorProfiles.ALL.first())
    }
}
