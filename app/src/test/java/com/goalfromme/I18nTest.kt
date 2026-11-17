package com.goalfromme

import com.goalfromme.i18n.I18n
import com.goalfromme.i18n.Lang
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class I18nTest {
    private val lines: List<String> by lazy {
        val f = listOf("src/main/assets/i18n/en.tsv", "app/src/main/assets/i18n/en.tsv").map(::File).first { it.exists() }
        f.readLines()
    }

    @After fun back() = I18n.apply(Lang.ES, null)

    @Test
    fun englishFileCoversEveryTemplateAndPlaceholdersMatch() {
        val ph = Regex("""\{\d+\}""")
        var bad = 0
        for (l in lines) {
            val (es, en) = l.split('\t')
            assertTrue("sin traducción: $es", en.isNotBlank())
            if (ph.findAll(es).map { it.value }.sorted().toList() != ph.findAll(en).map { it.value }.sorted().toList()) bad++
        }
        assertEquals("plantillas con datos que no coinciden", 0, bad)
        assertTrue(lines.size > 1400)
    }

    @Test
    fun translatesExactTemplatesUppercaseAndConcatenations() {
        I18n.apply(Lang.EN, I18n.parse(lines))
        assertEquals("Welcome to Arsenal.", I18n.tr("Bienvenido a Arsenal."))
        assertEquals("Forward", I18n.tr("Delantero"))
        // El dato que va dentro de la plantilla también se traduce, y la coma decimal pasa a punto.
        assertEquals("Rating 6.8", I18n.tr("Nota {0}".replace("{0}", "6,8")))
        // Mayúsculas de una etiqueta.
        assertEquals("PLAYING STYLE", I18n.tr("ESTILO DE JUEGO"))
        // Dos frases pegadas.
        val joined = I18n.tr("Hoy se puede arreglar.No lo olvidaste.")
        assertTrue(joined, joined.contains("Today you can fix it.") && joined.contains("You haven't forgotten."))
        // Un texto que no conocemos queda igual (nombres propios, por ejemplo).
        assertEquals("Boca Juniors", I18n.tr("Boca Juniors"))
    }

    /**
     * Los textos fijos de las pantallas (`Text("…")`, botones, etiquetas) tienen que estar en en.tsv: si no, en inglés se
     * ven en español. Los que se escriben igual en los dos idiomas van en [SAME_IN_ENGLISH].
     */
    @Test
    fun everyFixedScreenTextHasTranslation() {
        val root = listOf("src/main/java/com/goalfromme/ui", "app/src/main/java/com/goalfromme/ui").map(::File).first { it.exists() }
        val keys = lines.map { it.substringBefore('\t').replace("\\n", "\n") }.toSet()
        val upper = keys.map { it.uppercase() }.toSet()
        I18n.apply(Lang.EN, I18n.parse(lines))
        val call = Regex("""(?<![A-Za-z_])(?:Text|SectionLabel|PrimaryButton|SecondaryButton|SelectChip|Meter|Banner)\(\s*"((?:[^"\\$]|\\.)*)"""")
        val missing = ArrayList<String>()
        root.walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            for (m in call.findAll(f.readText())) {
                val s = m.groupValues[1].replace("\\n", "\n")
                if (!Regex("[A-Za-zÁÉÍÓÚáéíóúñÑ]{3}").containsMatchIn(s) || s in SAME_IN_ENGLISH) continue
                if (s in keys || s.uppercase() in upper || I18n.tr(s) != s) continue
                missing += "${f.name}: $s"
            }
        }
        assertTrue("textos de pantalla sin traducción: $missing", missing.isEmpty())
    }

    private companion object {
        val SAME_IN_ENGLISH = setOf("CLUB", "PTS", "GOAL")
    }

    @Test
    fun almostEveryTemplateSampleTranslatesBack() {
        I18n.apply(Lang.EN, I18n.parse(lines))
        val ph = Regex("""\{(\d+)\}""")
        var ok = 0
        var total = 0
        val misses = ArrayList<String>()
        for (l in lines) {
            val (es, en) = l.split('\t')
            if (!ph.containsMatchIn(es)) continue
            total++
            val input = ph.replace(es) { "Zed${it.groupValues[1]}" }
            val want = ph.replace(en) { "Zed${it.groupValues[1]}" }
            if (I18n.tr(input.replace("\\n", "\n")) == want.replace("\\n", "\n")) ok++ else misses += es
        }
        assertTrue("plantillas que se traducen bien: $ok de $total; fallan: ${misses.take(8)}", ok >= total * 0.97)
    }
}
