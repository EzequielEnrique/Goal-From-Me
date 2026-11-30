package com.goalfromme.i18n

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.Normalizer

/** Idiomas del juego. El código fuente y los datos están en español; el inglés se traduce al mostrar el texto. */
enum class Lang(val code: String, val label: String) {
    ES("es", "Español"),
    EN("en", "English");

    companion object {
        fun of(code: String?) = entries.firstOrNull { it.code == code } ?: ES
    }
}

/**
 * Traductor en tiempo de visualización.
 *
 * Todo el juego escribe sus textos en español. Cada idioma tiene un archivo `assets/i18n/<código>.tsv` con pares
 * `texto en español <TAB> traducción`. Los textos con datos (nombres, números) están guardados como plantillas con
 * `{0}`, `{1}`… y se reconocen con una expresión regular. Así se traduce también lo que ya está guardado en la partida
 * (diario, cesiones…) y nada de la lógica del juego depende del idioma.
 *
 * Orden de búsqueda: texto exacto → plantilla completa → frases conocidas dentro de un texto armado a pedazos.
 */
object I18n {
    var lang by mutableStateOf(Lang.ES)
        private set

    private class Tpl(
        val full: Regex,
        val find: Regex,
        val target: String,
        val prefix: String,
        val suffix: String,
        val literalLen: Int,
    ) {
        /** Sin texto fijo en las puntas y muy poco en el medio: encaja con casi cualquier frase (ver [fits]). */
        val loose: Boolean get() = prefix.isEmpty() && suffix.isEmpty() && literalLen < 6
    }

    private class Table(
        val exact: Map<String, String>,
        val upper: Map<String, String>,
        val templates: List<Tpl>,
        val phrases: List<Pair<String, String>>,
    )

    private var table: Table? = null
    private val cache = HashMap<String, String>()
    private const val PREFS = "settings"

    /** Idioma guardado la última vez. */
    fun savedLang(context: Context): Lang = Lang.of(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lang", "es"))

    /** Carga el idioma guardado (en el arranque de la app). */
    fun init(context: Context) {
        val l = savedLang(context)
        if (l != Lang.ES) apply(l, load(context, l) { })
    }

    /** Lee y prepara un idioma (se puede llamar en segundo plano). [onProgress] va de 0 a 1. */
    fun load(context: Context, l: Lang, onProgress: (Float) -> Unit): Any? {
        if (l == Lang.ES) return null
        val lines = context.assets.open("i18n/${l.code}.tsv").bufferedReader().use { it.readLines() }
        return parse(lines, onProgress)
    }

    /** Arma las tablas de traducción a partir de las líneas `español <TAB> traducción`. */
    fun parse(lines: List<String>, onProgress: (Float) -> Unit = {}): Any? {
        val exact = HashMap<String, String>(lines.size * 2)
        val templates = ArrayList<Tpl>()
        lines.forEachIndexed { i, line ->
            val tab = line.indexOf('\t')
            if (tab > 0) {
                val es = line.substring(0, tab).replace("\\n", "\n")
                val tr = line.substring(tab + 1).replace("\\n", "\n")
                if (PLACEHOLDER.containsMatchIn(es)) templates += makeTemplate(es, tr) else exact[es] = tr
            }
            if (i % 40 == 0) onProgress(i.toFloat() / lines.size)
        }
        // Las plantillas con más texto fijo se prueban primero: son las más específicas.
        templates.sortByDescending { it.literalLen }
        val upper = HashMap<String, String>()
        for ((k, v) in exact) upper.putIfAbsent(k.uppercase(), v.uppercase())
        val phrases = (exact.filterKeys { it.length >= 12 && ' ' in it }.toList()).sortedByDescending { it.first.length }
        onProgress(1f)
        return Table(exact, upper, templates, phrases)
    }

    /** Aplica un idioma ya cargado con [load] (hay que llamarlo en el hilo principal) y lo recuerda. */
    fun apply(l: Lang, loaded: Any?, context: Context? = null) {
        table = loaded as Table?
        cache.clear()
        lang = l
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString("lang", l.code)?.apply()
    }

    private val PLACEHOLDER = Regex("""\{\d+\}""")

    private fun makeTemplate(es: String, tr: String): Tpl {
        val sb = StringBuilder()
        var last = 0
        var literal = 0
        for (m in PLACEHOLDER.findAll(es)) {
            val lit = es.substring(last, m.range.first)
            sb.append(Regex.escape(lit)).append("(.+?)")
            literal += lit.length
            last = m.range.last + 1
        }
        val tail = es.substring(last)
        sb.append(Regex.escape(tail))
        literal += tail.length
        val body = sb.toString()
        val first = PLACEHOLDER.find(es)!!
        val lastM = PLACEHOLDER.findAll(es).last()
        return Tpl(
            full = Regex("^$body$", RegexOption.DOT_MATCHES_ALL),
            find = Regex(body, RegexOption.DOT_MATCHES_ALL),
            target = tr,
            prefix = es.substring(0, first.range.first),
            suffix = es.substring(lastM.range.last + 1),
            literalLen = literal,
        )
    }

    /** Traduce un texto del juego (escrito en español) al idioma actual. */
    fun tr(s: String): String {
        if (lang == Lang.ES || s.isEmpty()) return s
        val t = table ?: return s
        cache[s]?.let { return it }
        val out = translate(s, t, 0)
        if (cache.size > 6000) cache.clear()
        cache[s] = out
        return out
    }

    private fun fillTarget(tpl: Tpl, m: MatchResult, t: Table, depth: Int): String {
        var out = tpl.target
        for (i in 1 until m.groupValues.size) {
            var arg = m.groupValues[i]
            // Un dato puede ser un texto traducible (una posición, un nombre de copa…); los números cambian la coma decimal.
            arg = translate(arg, t, depth + 1)
            if (lang == Lang.EN) arg = DECIMAL.replace(arg, "$1.$2")
            out = out.replace("{${i - 1}}", arg)
        }
        return out
    }

    private val DECIMAL = Regex("""(\d),(\d)""")

    private fun translate(s: String, t: Table, depth: Int): String {
        if (depth > 3 || s.isBlank()) return s
        t.exact[s]?.let { return it }
        if (s == s.uppercase()) t.upper[s]?.let { return it }
        // Un dato que viene en minúscula ("contragolpe", "derecho"): se busca con la inicial en mayúscula.
        if (s[0].isLowerCase()) {
            val cap = s.replaceFirstChar { it.uppercase() }
            t.exact[cap]?.let { return it.replaceFirstChar { c -> c.lowercase() } }
        }
        matchTemplate(s, t, depth)?.let { return it }
        // Lo mismo con una plantilla: "terminar entre los 6 primeros" es "Terminar entre los {0} primeros" en minúscula.
        if (s[0].isLowerCase()) {
            matchTemplate(s.replaceFirstChar { it.uppercase() }, t, depth)?.let { return it.replaceFirstChar { c -> c.lowercase() } }
        }
        // Una línea de datos armada con " · " ("MED · 79' · entró"): si ninguna plantilla la cubre entera, cada parte se
        // traduce por su lado. Antes quedaba toda en español porque ninguna parte es una frase larga.
        if (depth <= 1 && s.contains(SEP)) {
            val parts = s.split(SEP)
            val done = parts.mapIndexed { i, part ->
                val alone = translate(part, t, depth + 1)
                // Hay plantillas que traen el separador adelante (" · {0}x esta semana"): se prueba también así.
                if (alone != part || i == 0) alone
                else translate(SEP + part, t, depth + 1).takeIf { it != SEP + part && it.startsWith(SEP) }?.removePrefix(SEP) ?: part
            }
            if (done != parts) return done.joinToString(SEP)
        }
        if (depth > 0 || s.length < 14) return s
        // Texto armado a pedazos (varias frases pegadas): se traducen las frases conocidas que contiene.
        return segments(s, t, depth)
    }

    private const val SEP = " · "
    private val NEW_SENTENCE = Regex("""[.!?] +[¡¿]?\p{Lu}""")

    /** La primera plantilla que cubre [s] entera (y le corresponde, ver [fits]), ya traducida; null si ninguna. */
    private fun matchTemplate(s: String, t: Table, depth: Int): String? {
        for (tpl in t.templates) {
            if (!s.startsWith(tpl.prefix) || !s.endsWith(tpl.suffix)) continue
            val m = tpl.full.matchEntire(s) ?: continue
            if (!fits(tpl, m.groupValues.drop(1), t)) continue
            return fillTarget(tpl, m, t, depth)
        }
        return null
    }

    /**
     * Las plantillas cortas encajan con frases que no son suyas y las parten: "{0} de {1}" o "{0}: {1}" con cualquier
     * oración que tenga " de " o ":" ("Toques y visión of juego"), y "T{0} · {1}" (temporada 3) con cualquiera que empiece
     * con T ("Soques y visión…"). Una letra sola pegada al dato pide un número; una plantilla suelta pide que cada dato
     * sea un dato de verdad. Si no encaja, la frase se traduce abajo por pedazos conocidos.
     */
    private fun fits(tpl: Tpl, args: List<String>, t: Table): Boolean {
        val number = { a: String -> a.isNotEmpty() && a.all { it.isDigit() } }
        if (tpl.prefix.length == 1 && tpl.prefix[0].isLetter() && !number(args.first())) return false
        if (tpl.suffix.length == 1 && tpl.suffix[0].isLetter() && !number(args.last())) return false
        // Un dato no abarca dos oraciones: en "Se esperaban 2,2 puntos; sacaste 0. La dirigencia frunce el ceño." la
        // plantilla "…sacaste {1}." se tragaba la segunda oración como dato y la dejaba en español.
        if (args.any { NEW_SENTENCE.containsMatchIn(it) }) return false
        return !tpl.loose || args.all { isData(it, t) }
    }

    /**
     * Un dato de plantilla: un número corto ("3", "6,8", "79'"), algo muy corto o un texto que se traduce entero. No un
     * pedazo de oración: "Lionel, 16 años, llega a Racing" tiene un número pero no es un dato.
     */
    private fun isData(arg: String, t: Table): Boolean =
        (arg.any { it.isDigit() } && arg.length <= 12 && arg.count { it == ' ' } <= 1) ||
            arg.length <= 2 || arg in t.exact || t.upper.containsKey(arg) ||
            (arg[0].isLowerCase() && arg.replaceFirstChar { it.uppercase() } in t.exact)

    private fun segments(s0: String, t: Table, depth: Int): String {
        var s = s0
        val saved = ArrayList<String>()
        fun mark(tr: String): String { saved += tr; return "\u0001${saved.size - 1}\u0002" }
        for ((es, tr) in t.phrases) {
            if (s.contains(es)) s = s.replace(es, mark(tr))
        }
        for (tpl in t.templates) {
            if (tpl.literalLen < 8) continue
            var from = 0
            while (true) {
                val m = tpl.find.find(s, from) ?: break
                if (m.value.contains('\u0001')) { from = m.range.last + 1; continue }
                val rep = mark(fillTarget(tpl, m, t, depth))
                s = s.substring(0, m.range.first) + rep + s.substring(m.range.last + 1)
                from = m.range.first + rep.length
            }
        }
        if (saved.isEmpty()) return s0
        return Regex("\u0001(\\d+)\u0002").replace(s) { saved[it.groupValues[1].toInt()] }
    }

    /** Quita los acentos para las fuentes pixeladas que no los dibujan bien (no toca el chino). */
    fun pixelSafe(s: String): String {
        if (s.none { it.code > 127 }) return s
        if (s.any { it.code >= 0x2E80 }) return s
        val d = Normalizer.normalize(s, Normalizer.Form.NFD)
        return buildString { for (ch in d) if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) append(ch) }
            .replace("ß", "ss")
    }
}
