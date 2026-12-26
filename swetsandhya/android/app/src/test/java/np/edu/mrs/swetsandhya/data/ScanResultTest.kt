package np.edu.mrs.swetsandhya.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanResultTest {
    private fun parse(json: String) = ScanResult.fromJson(JSONObject(json)).medicines

    @Test
    fun `splits joined names and trims them`() {
        val medicines = parse(
            """{"genericName": "  Ibuprofen ,  Aspirin ",
                "purpose": ["Pain reliever", "Fever reducer"],
                "do_not_use": ["NSAID allergy", "Stomach ulcers"]}""",
        )

        assertEquals(
            listOf(
                Medicine("Ibuprofen", "Pain reliever", "NSAID allergy"),
                Medicine("Aspirin", "Fever reducer", "Stomach ulcers"),
            ),
            medicines,
        )
    }

    @Test
    fun `empty, missing and wrongly typed fields give no medicines`() {
        assertTrue(parse("""{"genericName": "", "purpose": [], "do_not_use": []}""").isEmpty())
        assertTrue(parse("{}").isEmpty())
        assertTrue(
            parse("""{"genericName": 42, "purpose": "text", "do_not_use": null}""").isEmpty(),
        )
    }

    @Test
    fun `fewer purposes than names leaves the section blank`() {
        val medicines = parse(
            """{"genericName": "Ibuprofen, Aspirin", "purpose": ["Pain"], "do_not_use": []}""",
        )

        assertEquals(2, medicines.size)
        assertFalse(medicines[1].hasPurpose)
    }

    @Test
    fun `more purposes than names still surfaces every purpose`() {
        val medicines = parse(
            """{"genericName": "Ibuprofen", "purpose": ["Pain", "Fever"], "do_not_use": []}""",
        )

        assertEquals(Medicine("Unnamed medicine", "Fever", ""), medicines[1])
    }

    @Test
    fun `entries with nothing in them are dropped`() {
        val medicines = parse(
            """{"genericName": "Ibuprofen", "purpose": ["Pain", "", ""],
                "do_not_use": ["", "", ""]}""",
        )

        assertEquals(1, medicines.size)
    }

    @Test
    fun `null list items become blank`() {
        val medicine = parse(
            """{"genericName": "Ibuprofen", "purpose": [null], "do_not_use": ["Ulcers"]}""",
        ).single()

        assertFalse(medicine.hasPurpose)
        assertEquals("Ulcers", medicine.warning)
    }

    private fun purpose(text: String) = Medicine("X", text, "")
    private fun warning(text: String) = Medicine("X", "", text)

    @Test
    fun `the purpose drops its own label`() {
        assertEquals(
            "Pain reliever/fever reducer",
            purpose("Purpose pain reliever/fever reducer").purposeText,
        )
        assertEquals("Antacid", purpose("Purposes: antacid").purposeText)
        assertEquals("Pain reliever", purpose("Pain reliever").purposeText)
        assertEquals("", purpose("").purposeText)
    }

    @Test
    fun `do not use moves from the text to the title`() {
        val medicine = warning("Do not use if you have ever had an allergic reaction")

        assertEquals("Do not use", medicine.warningTitle)
        assertEquals("If you have ever had an allergic reaction", medicine.warningText)
    }

    @Test
    fun `any other warning is untouched`() {
        for (text in listOf("Liver warning: contains acetaminophen", "Do not use")) {
            assertEquals("Warning", warning(text).warningTitle)
            assertEquals(text, warning(text).warningText)
        }
    }

    @Test
    fun `reads how clear each name was and what became of its label`() {
        val (first, second) = parse(
            """{"genericName": "Paracetamol, Caffeine", "purpose": ["", ""],
                "do_not_use": ["", ""], "medicines": [
                {"confidence": 91, "matchedBy": "ingredient",
                 "labelStatus": "unreachable"},
                {"confidence": 100, "matchedBy": "brand",
                 "labelStatus": "no_label"}]}""",
        )

        assertTrue(first.isUnclear)
        assertEquals("Can't reach the label service. Try again later", first.noDetailsText)
        assertFalse(second.isUnclear)
        assertEquals("No label details", second.noDetailsText)
    }

    @Test
    fun `only a short purpose fits beside the photo`() {
        fun fits(purpose: String) = Medicine("Ibuprofen", purpose, "").hasShortPurpose

        assertTrue(fits("Purpose Pain reliever/fever reducer"))
        assertFalse(fits(""))
        assertFalse(fits("Pain reliever\nFever reducer"))
        assertFalse(fits("Amlodipine besylate tablets are indicated for the treatment of hypertension"))
    }
}
