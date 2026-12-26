package np.edu.mrs.swetsandhya.data

import org.json.JSONArray
import org.json.JSONObject

/** One medicine recognised on a package. Blank fields mean the label had none. */
data class Medicine(
    val genericName: String,
    val purpose: String,
    val warning: String,
    /** How closely the printed name matched, 0 to 100. */
    val confidence: Int? = null,
    /** The label details could not be fetched, which is not the same as none. */
    val isLabelUnreachable: Boolean = false,
) {
    val hasPurpose: Boolean get() = purpose.isNotBlank()
    val hasWarning: Boolean get() = warning.isNotBlank()

    val isUnclear: Boolean get() = confidence != null && confidence < 100

    val noDetailsText: String
        get() = if (isLabelUnreachable) {
            "Can't reach the label service. Try again later"
        } else {
            "No label details"
        }

    /** The purpose without the word "Purpose" that labels open it with. */
    val purposeText: String get() = capitalised(purpose.replace(LEADING_PURPOSE, ""))

    /** Fits in about two lines beside the photo. Many labels have whole paragraphs instead. */
    val hasShortPurpose: Boolean
        get() = hasPurpose && purposeText.length <= SHORT_PURPOSE && '\n' !in purposeText

    /** "Do not use" when the label opens with it, so the text need not repeat it. */
    val warningTitle: String get() = if (doNotUse == null) "Warning" else "Do not use"
    val warningText: String get() = doNotUse ?: warning

    internal val doNotUse: String?
        get() = LEADING_DO_NOT_USE.find(warning)
            ?.let { capitalised(warning.substring(it.range.last + 1)) }
            ?.ifEmpty { null }

    private companion object {
        const val SHORT_PURPOSE = 50
        val LEADING_PURPOSE = Regex("^\\s*purposes?\\b[\\s:]*", RegexOption.IGNORE_CASE)
        val LEADING_DO_NOT_USE = Regex("^\\s*do not use\\b[\\s:]*", RegexOption.IGNORE_CASE)

        fun capitalised(text: String) = text.trim().replaceFirstChar(Char::uppercase)
    }
}

/**
 * Everything recognised in a single photo.
 *
 * The backend answers with three parallel fields rather than a list of objects:
 *
 * ```json
 * {
 *   "genericName": "Ibuprofen, Aspirin",
 *   "purpose":     ["Pain reliever", "Fever reducer"],
 *   "do_not_use":  ["If allergic to NSAIDs", "Stomach ulcers"]
 * }
 * ```
 *
 * v2 adds `medicines`, in the same order, with how clearly each name was
 * read and what became of its label.
 *
 * [fromJson] zips them into one [Medicine] each. A short, missing or
 * wrongly-typed field gives blank text rather than an exception: a card with an
 * empty section is better than a crash mid-scan.
 */
data class ScanResult(val medicines: List<Medicine>) {
    val isEmpty: Boolean get() = medicines.isEmpty()

    companion object {
        fun fromJson(json: JSONObject): ScanResult {
            val names = (json.opt("genericName") as? String).orEmpty()
                .split(',')
                .map(String::trim)
                .filter(String::isNotEmpty)
            val purposes = strings(json.opt("purpose"))
            val warnings = strings(json.opt("do_not_use"))
            val readings = json.optJSONArray("medicines")

            // Trust whichever field describes the most medicines, so a name
            // list that failed to split still surfaces every purpose sent.
            val count = maxOf(names.size, purposes.size, warnings.size)

            return ScanResult(
                (0 until count).mapNotNull { index ->
                    val name = names.getOrElse(index) { "" }
                    val purpose = purposes.getOrElse(index) { "" }
                    val warning = warnings.getOrElse(index) { "" }

                    if (name.isEmpty() && purpose.isEmpty() && warning.isEmpty()) {
                        null
                    } else {
                        val reading = readings?.optJSONObject(index) ?: JSONObject()
                        Medicine(
                            name.ifEmpty { "Unnamed medicine" },
                            purpose,
                            warning,
                            confidence = (reading.opt("confidence") as? Number)?.toInt(),
                            isLabelUnreachable = reading.opt("labelStatus") == "unreachable",
                        )
                    }
                },
            )
        }

        private fun strings(value: Any?): List<String> {
            if (value !is JSONArray) return emptyList()
            return (0 until value.length()).map { index ->
                val item = value.opt(index)
                if (item == null || item == JSONObject.NULL) "" else item.toString().trim()
            }
        }
    }
}
