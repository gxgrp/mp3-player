package cc.gaoxun.mp3player

import java.text.Normalizer
import java.util.Locale

/** Folds text for search: full-width to half-width, case, and katakana to hiragana. */
fun foldForSearch(text: String): String = buildString {
    for (ch in Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase(Locale.ROOT)) {
        append(if (ch in 'ァ'..'ヶ') ch - 0x60 else ch)
    }
}

/** Whether every word of [query] is in [fields] (title, artist, album). */
fun matchesSearch(query: String, vararg fields: String?): Boolean {
    val text = foldForSearch(fields.filterNotNull().joinToString("\n"))
    return foldForSearch(query).split(' ', '　').filter { it.isNotEmpty() }.all { it in text }
}
