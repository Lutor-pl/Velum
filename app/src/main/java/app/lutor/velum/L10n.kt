// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Sprachen: Die Oberfläche ist auf Deutsch geschrieben; [tr] übersetzt jeden angezeigten Text in die Sprache des
 * Geräts (Englisch, Polnisch, Französisch, Spanisch, Italienisch, Portugiesisch, Niederländisch, Türkisch).
 * Texte mit eingesetzten Werten („Alle Fotos mit Anna“) werden über Vorlagen erkannt („Alle Fotos mit {0}“).
 * Andere Sprachen fallen auf Deutsch zurück.
 */
object L10n {
    /** Spalte in der Tabelle, -1 = Deutsch */
    var idx: Int = LANGS.indexOf(Locale.getDefault().language)
        private set
    var locale: Locale = if (idx >= 0) Locale.getDefault() else Locale.GERMANY
        private set

    /** Nur für Vorschaubilder: Sprache umstellen. */
    fun use(l: Locale) { idx = LANGS.indexOf(l.language); locale = if (idx >= 0) l else Locale.GERMANY; synchronized(cache) { cache.clear() } }

    private class Tpl(val key: String, val rx: Regex, val slots: List<Int>)
    private val templates: List<Tpl> by lazy {
        TEXTS.keys.filter { '{' in it }.map { k ->
            val slots = Regex("\\{(\\d)\\}").findAll(k).map { it.groupValues[1].toInt() }.toList()
            val parts = k.split(Regex("\\{\\d\\}"))
            Tpl(k, Regex(parts.joinToString("(.+?)") { Regex.escape(it) }), slots)
        }.sortedByDescending { it.key.length }   // längere Vorlagen zuerst (genauer)
    }
    private val cache = object : LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, String>) = size > 2000
    }

    fun tr(s: String): String {
        if (idx < 0 || s.isEmpty()) return s
        synchronized(cache) { cache[s] }?.let { return it }
        val out = TEXTS[s]?.get(idx) ?: templated(s) ?: s
        synchronized(cache) { cache[s] = out }
        return out
    }

    private fun templated(s: String): String? {
        for (t in templates) {
            val m = t.rx.matchEntire(s) ?: continue
            var out = TEXTS[t.key]!![idx]
            t.slots.forEachIndexed { i, slot -> out = out.replace("{$slot}", tr(m.groupValues[i + 1])) }
            return out
        }
        return null
    }

    /** Datumsformat in der Gerätesprache (Muster sind auf Deutsch hinterlegt). */
    fun fmt(pattern: String): DateTimeFormatter =
        DateTimeFormatter.ofPattern(if (idx >= 0) PATTERNS[pattern]?.get(idx) ?: pattern else pattern, locale)
}

fun tr(s: String) = L10n.tr(s)
