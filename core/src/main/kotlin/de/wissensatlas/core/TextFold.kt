package de.wissensatlas.core

import java.text.Normalizer

/** Vereinheitlicht Schreibweisen für Index und Suche. */
object TextFold {
    private val MARKS = Regex("\\p{Mn}+")
    private val NON_WORD = Regex("[^\\p{L}\\p{Nd}]+")

    /** „Römische“ → „roemische“, „Napoléon“ → „napoleon“, „ß“ → „ss“. */
    fun fold(text: String): String = stripMarks(
        // Erst zusammensetzen, damit auch zerlegte Umlaute (a + ¨) erkannt werden.
        Normalizer.normalize(text, Normalizer.Form.NFC).lowercase()
            .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss"),
    )

    /** „Römische“ → „romische“, für Eingaben ohne Umlaut. */
    private fun foldLoose(text: String): String =
        stripMarks(Normalizer.normalize(text, Normalizer.Form.NFC).lowercase().replace("ß", "ss"))

    private fun stripMarks(text: String) =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").replace("œ", "oe").replace("æ", "ae")

    fun tokens(text: String): List<String> = fold(text).split(NON_WORD).filter { it.isNotEmpty() }

    /** Indextext mit beiden Umlautvarianten. */
    fun indexText(text: String): String {
        val strict = tokens(text)
        val loose = foldLoose(text).split(NON_WORD).filter { it.isNotEmpty() }
        return (strict + loose.filterNot { it in strict.toHashSet() }).joinToString(" ")
    }

    /** Vergleichsform für ganze Titel. */
    fun key(text: String): String = tokens(text).joinToString(" ")

    /**
     * Ausdruck für SQLite FTS4. Es gelangen nur Buchstaben und Ziffern hinein, dadurch sind
     * Anführungszeichen, Spaltenfilter und Operatoren aus der Eingabe wirkungslos.
     */
    fun ftsMatch(query: String): String? =
        tokens(query).takeIf { it.isNotEmpty() }?.joinToString(" ") { "$it*" }
}
