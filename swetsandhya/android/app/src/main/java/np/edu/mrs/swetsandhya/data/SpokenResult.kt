package np.edu.mrs.swetsandhya.data

/**
 * A scan result as someone would say it, one sentence per item:
 *
 * > The medicine you scanned is Ibuprofen. It is commonly used as a pain reliever
 * > or fever reducer. However, do not use it if you have ever had an allergic
 * > reaction to any other pain reliever or fever reducer, or right before or after
 * > heart surgery.
 *
 * Only the joining words are ours. What the label says is never left out.
 */
fun ScanResult.spokenSentences(): List<String> = buildList {
    val single = medicines.singleOrNull()
    if (single != null) {
        add("The medicine you scanned is ${single.genericName}.")
        addAll(checkTheName(medicines))
        addAll(describe(single, name = null))
    } else {
        val names = medicines.map(Medicine::genericName)
        add("You scanned ${names.size} medicines: " +
            "${names.dropLast(1).joinToString(", ")} and ${names.last()}.")
        addAll(checkTheName(medicines))
        medicines.forEach { addAll(describe(it, it.genericName)) }
    }
}

/** Someone who cannot see the percentage should still hear that it is not 100. */
private fun checkTheName(medicines: List<Medicine>): List<String> {
    val unclear = medicines.filter(Medicine::isUnclear).map(Medicine::genericName)
    if (unclear.isEmpty()) return emptyList()
    val subject = if (medicines.size == 1) "The name" else unclear.joinToString(" and ")
    return listOf("$subject was not read clearly, so check it on the packet.")
}

/** A purpose that reads on from "used", such as "for the relief of pain". */
private val READS_ON_FROM_USED = Regex("^(for|to|as)\\b")

/** A purpose that names an effect, so "used as a ..." would not be English. */
private val NAMES_AN_EFFECT =
    Regex("^(temporar|reliev|help|treat|provid|prevent|reduc|aids |use)|\\brelief$")
private const val LONGEST_NAME_OF_A_KIND = 60

/** What can follow "do not use it"; anything else follows "do not use". */
private val FOLLOWS_IT = Regex(
    "^(if|with|for|on|in|when|while|unless|until|during|after|before|more|longer|right" +
        "|at|as|to|together|near|over|by)\\b",
)

/**
 * Labels list these as separate points, but openFDA runs the points together,
 * which would tie one to the end of the point before it.
 */
private val RUN_ON_POINT = Regex(
    "(?<=[a-z0-9)])(?<!\\bor)(?<!\\band)(?<!\\btogether)(?<!\\balong)\\s+" +
        "(?=with any other drug containing\\b" +
        "|right before or after heart surgery\\b" +
        "|if you are now taking a prescription monoamine\\b)",
)

/** The label's points are on lines of their own. A new line cannot be heard. */
private val POINT_THAT_READS_ON = Regex(
    "(?<=[a-z0-9)])\\n(if|with|for|on|in|while|when|unless|right|to|as)\\b",
    RegexOption.IGNORE_CASE,
)
private val LINE_AFTER_COLON = Regex("(?<=[:,;])\\n")
private val LINE_WITHOUT_FULL_STOP = Regex("(?<![.!?])\\n")
private val SLASH = Regex("(?<=[a-z]{3})\\s*/\\s*(?=[a-z]{3})")
private val SENTENCE_END = Regex("(?<=[a-z)][.!?])\\s+")
private val LEADING_BULLET = Regex("^[^\\p{L}\\p{N}]+")

/** [name] is null for the only medicine, which is simply "it". */
private fun describe(medicine: Medicine, name: String?): List<String> = buildList {
    if (medicine.hasPurpose) add(purpose(name, plain(medicine.purposeText)))
    if (medicine.hasWarning) {
        // "It" needs a medicine to refer to.
        val subject = if (medicine.hasPurpose || name == null) "it" else name
        addAll(warning(medicine, subject).split(SENTENCE_END).map(::capitalised))
    }
    if (isEmpty()) {
        add(
            if (medicine.isLabelUnreachable) {
                "The label details for ${name ?: "it"} can't be reached right now."
            } else {
                "There are no label details for ${name ?: "it"}."
            },
        )
    }
}

private fun purpose(name: String?, purpose: String): String {
    val subject = name ?: "It"
    return when {
        READS_ON_FROM_USED.containsMatchIn(purpose) ->
            finished("$subject is commonly used $purpose")

        purpose.length > LONGEST_NAME_OF_A_KIND || NAMES_AN_EFFECT.containsMatchIn(purpose) -> {
            val owner = if (name == null) "Its" else "$name's"
            finished("$owner purpose, according to the label, is: $purpose")
        }

        else -> {
            val article = if (purpose.first() in "aeiou") "an" else "a"
            finished("$subject is commonly used as $article $purpose")
        }
    }
}

private fun warning(medicine: Medicine, subject: String): String {
    val doNotUse = medicine.doNotUse
        ?: return finished("However, the label has this warning. ${linesToSpeech(medicine.warning.trim())}")
    val rest = plain(doNotUse).replace(RUN_ON_POINT, ", or ")
    val use = if (FOLLOWS_IT.containsMatchIn(rest)) "use $subject" else "use"
    return finished("However, do not $use $rest")
}

private fun linesToSpeech(text: String): String = text
    .replace(POINT_THAT_READS_ON) { ", or ${it.groupValues[1].lowercase()}" }
    .replace(LINE_AFTER_COLON, " ")
    .replace(LINE_WITHOUT_FULL_STOP, ". ")
    .replace('\n', ' ')

/** Ready to continue a sentence: no bullet, small first letter, "or" for a slash. */
private fun plain(text: String): String {
    val words = linesToSpeech(text).replace(LEADING_BULLET, "").replace("and/or", "or").replace(SLASH, " or ")
    val isAcronym = words.getOrNull(1)?.isUpperCase() == true
    return if (isAcronym) words else words.replaceFirstChar(Char::lowercase)
}

private fun finished(sentence: String): String =
    sentence.trim().let { if (it.last() in ".!?") it else "$it." }

private fun capitalised(text: String) = text.replaceFirstChar(Char::uppercase)
