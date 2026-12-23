package np.edu.mrs.swetsandhya.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** The label texts are what openFDA answered on 2026-12-22, unless noted. */
class SpokenResultTest {
    private fun sentences(vararg medicines: Medicine) =
        ScanResult(medicines.toList()).spokenSentences()

    private fun purpose(text: String) = sentences(Medicine("X", text, ""))[1]

    private fun warning(text: String) = sentences(Medicine("X", "", text)).drop(1)

    @Test
    fun `reads as a paragraph`() {
        val ibuprofen = Medicine(
            "Ibuprofen",
            "Purpose pain reliever/fever reducer",
            "Do not use if you have ever had an allergic reaction to any other pain " +
                "reliever/fever reducer right before or after heart surgery",
        )
        assertEquals(
            "The medicine you scanned is Ibuprofen. " +
                "It is commonly used as a pain reliever or fever reducer. " +
                "However, do not use it if you have ever had an allergic reaction to any other " +
                "pain reliever or fever reducer, or right before or after heart surgery.",
            sentences(ibuprofen).joinToString(" "),
        )
    }

    @Test
    fun `points on lines of their own are still spoken as sentences`() {
        assertEquals(
            listOf(
                "However, do not use it if you are allergic to aspirin, or if you have ever had " +
                    "an allergic reaction, or right before or after heart surgery.",
            ),
            warning(
                "Do not use if you are allergic to aspirin\nIf you have ever had an allergic " +
                    "reaction\nRight before or after heart surgery",
            ),
        )
        assertEquals(
            listOf(
                "However, the label has this warning.",
                "X is contraindicated in patients with: Asthma.",
                "Gout.",
                "Ulcers.",
            ),
            warning("X is contraindicated in patients with:\nAsthma\nGout.\nUlcers"),
        )
    }

    @Test
    fun `separates points that ran together, and later sentences`() {
        assertEquals(
            listOf(
                "However, do not use it if you are allergic to paracetamol or any of the " +
                    "inactive ingredients in this product, or with any other drug containing " +
                    "paracetamol (prescription or nonprescription).",
                "If you are not sure whether a drug contains paracetamol, ask a doctor or " +
                    "pharmacist.",
            ),
            warning(
                "Do not use if you are allergic to paracetamol or any of the inactive " +
                    "ingredients in this product with any other drug containing paracetamol " +
                    "(prescription or nonprescription). if you are not sure whether a drug " +
                    "contains paracetamol, ask a doctor or pharmacist.",
            ),
        )
    }

    @Test
    fun `several medicines are named first and then described by name`() {
        val caffeine = Medicine(
            "Caffeine",
            "Purpose alertness aid",
            "Do not use for children under 12 years of age as a substitute for sleep",
        )
        assertEquals(
            listOf(
                "You scanned 2 medicines: Aspirin and Caffeine.",
                "There are no label details for Aspirin.",
                "Caffeine is commonly used as an alertness aid.",
                "However, do not use it for children under 12 years of age as a substitute for " +
                    "sleep.",
            ),
            sentences(Medicine("Aspirin", "", ""), caffeine),
        )
    }

    @Test
    fun `purposes that are not a kind of medicine still read as English`() {
        assertEquals(
            "It is commonly used for the relief of pain.",
            purpose("For the relief of pain"),
        )
        assertEquals("Its purpose, according to the label, is: pain relief.", purpose("Pain relief"))
    }

    @Test
    fun `warnings keep their words`() {
        assertEquals(
            listOf("However, do not use this product on wounds."),
            warning("Do not use this product on wounds"),
        )
        assertEquals(
            listOf("However, do not use it together with any other drug containing aspirin."),
            warning("Do not use together with any other drug containing aspirin"),
        )
        assertEquals(
            listOf("However, the label has this warning.", "Liver damage may occur."),
            warning("Liver damage may occur"),
        )
    }

    @Test
    fun `an unclear name and an unreachable label are both said`() {
        val medicine =
            Medicine("Ibuprofen", "", "", confidence = 91, isLabelUnreachable = true)

        assertEquals(
            listOf(
                "The medicine you scanned is Ibuprofen.",
                "The name was not read clearly, so check it on the packet.",
                "The label details for it can't be reached right now.",
            ),
            ScanResult(listOf(medicine)).spokenSentences(),
        )
    }
}
