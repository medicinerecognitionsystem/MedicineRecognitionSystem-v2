package np.edu.mrs.swetsandhya.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickNamesTest {
    private val names = QuickNames(File("src/main/assets/quick_names.txt").readText())

    private fun find(vararg lines: String) = names.find(lines.toList())

    @Test
    fun `finds each name once, spelled as the server spells it`() {
        assertEquals(
            listOf("Paracetamol", "Caffeine"),
            find("Acetaminophen® & Caffeine Tablets", "PARACETAMOL 500 mg"),
        )
        assertEquals(listOf("Folic Acid"), find("Folic Acid Tablets IP 5 mg"))
    }

    @Test
    fun `leaves near misses and colours to the server`() {
        assertEquals(emptyList<String>(), find("Paracetamo1", "Colour: Titanium Dioxide", ""))
    }

    @Test
    fun `the note tells how the server differs`() {
        fun result(vararg found: String) = ScanResult(found.map { Medicine(it, "", "") })

        assertNull(quickReadNote(listOf("Ibuprofen"), result("Ibuprofen")))
        assertNull(quickReadNote(emptyList(), result("Ibuprofen")))
        assertEquals(
            "Corrected. The quick read said Naproxen",
            quickReadNote(listOf("Naproxen"), result("Ibuprofen")),
        )
        assertEquals(
            "The server also found Caffeine",
            quickReadNote(listOf("Paracetamol"), result("Paracetamol", "Caffeine")),
        )
    }
}
