package np.edu.mrs.swetsandhya.data

import org.json.JSONArray
import org.json.JSONObject

/** One medicine recognised on a package. Blank fields mean the label had none. */
data class Medicine(
    val genericName: String,
    val purpose: String,
    val warning: String,
    /** As printed, such as "500 mg". Blank when it was not read. */
    val strength: String = "",
    /** How closely the printed name matched, 0 to 100. */
    val confidence: Int? = null,
    val isFromBrand: Boolean = false,
    /** The label details could not be fetched, which is not the same as none. */
    val isLabelUnreachable: Boolean = false,
) {
    val hasPurpose: Boolean get() = purpose.isNotBlank()
    val hasWarning: Boolean get() = warning.isNotBlank()

    val isUnclear: Boolean get() = confidence != null && confidence < 100

    /** Such as "500 mg · 94% match". */
    val recognised: String
        get() = listOfNotNull(
            strength.ifBlank { null },
            if (isFromBrand) "From the brand name" else confidence?.let { "$it% match" },
        ).joinToString(" · ")

    val noDetailsText: String
        get() = if (isLabelUnreachable) {
            "Can't reach the label service. Try again later"
        } else {
            "No label details"
        }

    /** The purpose without the word "Purpose" that labels open it with. */
    val purposeText: String get() = capitalised(purpose.replace(LEADING_PURPOSE, ""))

    /** "Do not use" when the label opens with it, so the text need not repeat it. */
    val warningTitle: String get() = if (doNotUse == null) "Warning" else "Do not use"
    val warningText: String get() = doNotUse ?: warning

    internal val doNotUse: String?
        get() = LEADING_DO_NOT_USE.find(warning)
            ?.let { capitalised(warning.substring(it.range.last + 1)) }
            ?.ifEmpty { null }

    private companion object {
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
 * v2 adds `medicines`, in the same order, with how each one was recognised.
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
            val recognised = json.optJSONArray("medicines")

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
                        val found = recognised?.optJSONObject(index) ?: JSONObject()
                        Medicine(
                            name.ifEmpty { "Unnamed medicine" },
                            purpose,
                            warning,
                            strength = found.opt("strength") as? String ?: "",
                            confidence = (found.opt("confidence") as? Number)?.toInt(),
                            isFromBrand = found.opt("matchedBy") == "brand",
                            isLabelUnreachable = found.opt("labelStatus") == "unreachable",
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
