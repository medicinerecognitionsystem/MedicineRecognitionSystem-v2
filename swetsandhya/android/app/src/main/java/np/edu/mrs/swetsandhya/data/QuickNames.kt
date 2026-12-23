package np.edu.mrs.swetsandhya.data

import java.text.Normalizer

/**
 * Finds medicine names in text read on the phone, to show while the server
 * works. Only names spelled exactly right count: a near miss could be another
 * medicine, and telling those apart is the server's job.
 *
 * [list] is `quick_names.txt`, made by `tools/export_quick_names.py`.
 */
class QuickNames(list: String) {
    /** Printed name to the name to show, blank for a known word to pass over. */
    private val names = list.lineSequence()
        .filter { '\t' in it }
        .associate { it.substringBefore('\t') to it.substringAfter('\t') }

    fun find(lines: List<String>): List<String> = lines.flatMap(::findInLine).distinct()

    private fun findInLine(line: String): List<String> {
        val plain = Normalizer.normalize(line.replace(MARKS, " "), Normalizer.Form.NFKD)
            .replace(ACCENTS, "")
            .lowercase()
        val words = WORD.findAll(plain).map { it.value }.toList()
        val found = mutableListOf<String>()
        var start = 0
        while (start < words.size) {
            // Longest first, so "folic acid" is not left as "folic".
            val size = (minOf(LONGEST_NAME, words.size - start) downTo 1).firstOrNull {
                words.subList(start, start + it).joinToString(" ") in names
            }
            if (size != null) {
                val shown = names.getValue(words.subList(start, start + size).joinToString(" "))
                if (shown.isNotEmpty()) found += shown
            }
            start += size ?: 1
        }
        return found
    }

    private companion object {
        const val LONGEST_NAME = 4
        val MARKS = Regex("[®™©]")
        val ACCENTS = Regex("\\p{Mn}+")
        val WORD = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
    }
}

/** What to say when the server's answer is not what the quick read showed. */
fun quickReadNote(quick: List<String>, result: ScanResult): String? {
    if (quick.isEmpty()) return null
    val confirmed = result.medicines.map { it.genericName }
    val wrong = quick.filterNot { name -> confirmed.any { it.equals(name, ignoreCase = true) } }
    val added = confirmed.filterNot { name -> quick.any { it.equals(name, ignoreCase = true) } }
    return when {
        wrong.isNotEmpty() -> "Corrected. The quick read said ${wrong.joinToString(" and ")}"
        added.isNotEmpty() -> "The server also found ${added.joinToString(" and ")}"
        else -> null
    }
}
