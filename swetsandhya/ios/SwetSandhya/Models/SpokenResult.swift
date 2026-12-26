import Foundation

/// A scan result as someone would say it, one sentence per item:
///
/// > The medicine you scanned is Ibuprofen. It is commonly used as a pain reliever
/// > or fever reducer. However, do not use it if you have ever had an allergic
/// > reaction to any other pain reliever or fever reducer, or right before or after
/// > heart surgery.
///
/// Only the joining words are ours. What the label says is never left out.
extension ScanResult {
    var spokenSentences: [String] {
        if medicines.count == 1 {
            return ["The medicine you scanned is \(medicines[0].genericName)."]
                + checkTheName
                + medicines[0].described(as: nil)
        }
        let names = medicines.map(\.genericName)
        let list = names.dropLast().joined(separator: ", ") + " and " + (names.last ?? "")
        return ["You scanned \(names.count) medicines: \(list)."]
            + checkTheName
            + medicines.flatMap { $0.described(as: $0.genericName) }
    }

    /// Only the voice says this: the screen shows no percentage.
    private var checkTheName: [String] {
        let unclear = medicines.filter(\.isUnclear).map(\.genericName)
        if unclear.isEmpty { return [] }
        let subject = medicines.count == 1 ? "The name" : unclear.joined(separator: " and ")
        return ["\(subject) was not read clearly, so check it on the packet."]
    }
}

private enum Pattern {
    /// A purpose that reads on from "used", such as "for the relief of pain".
    static let readsOnFromUsed = #"^(for|to|as)\b"#
    /// A purpose that names an effect, so "used as a ..." would not be English.
    static let namesAnEffect =
        #"^(temporar|reliev|help|treat|provid|prevent|reduc|aids |use)|\brelief$"#
    /// What can follow "do not use it"; anything else follows "do not use".
    static let followsIt = #"^(if|with|for|on|in|when|while|unless|until|during|after|before"#
        + #"|more|longer|right|at|as|to|together|near|over|by)\b"#
    /// Labels list these as separate points, but openFDA runs the points together,
    /// which would tie one to the end of the point before it.
    static let runOnPoint = #"(?<=[a-z0-9)])(?<!\bor)(?<!\band)(?<!\btogether)(?<!\balong)\s+"#
        + #"(?=with any other drug containing\b"#
        + #"|right before or after heart surgery\b"#
        + #"|if you are now taking a prescription monoamine\b)"#
    /// The label's points are on lines of their own. A new line cannot be heard.
    static let pointThatReadsOn =
        #"(?i)(?<=[a-z0-9)])\n(?:if|with|for|on|in|while|when|unless|right|to|as)\b"#
    static let lineAfterColon = #"(?<=[:,;])\n"#
    static let lineWithoutFullStop = #"(?<![.!?])\n"#
    static let slash = #"(?<=[a-z]{3})\s*/\s*(?=[a-z]{3})"#
    static let sentenceEnd = #"(?<=[a-z)][.!?])\s+"#
    static let leadingBullet = #"^[^\p{L}\p{N}]+"#
}

private extension Medicine {
    static let longestNameOfAKind = 60

    /// `name` is nil for the only medicine, which is simply "it".
    func described(as name: String?) -> [String] {
        var sentences: [String] = []
        if hasPurpose { sentences.append(spokenPurpose(name)) }
        if hasWarning {
            // "It" needs a medicine to refer to.
            let subject = hasPurpose ? "it" : name ?? "it"
            sentences += spokenWarning(subject)
                .replacingPattern(Pattern.sentenceEnd, with: "\n")
                .split(separator: "\n")
                .map { String($0.prefix(1)).uppercased() + String($0.dropFirst()) }
        }
        if !sentences.isEmpty { return sentences }
        return [
            isLabelUnreachable
                ? "The label details for \(name ?? "it") can't be reached right now."
                : "There are no label details for \(name ?? "it")."
        ]
    }

    func spokenPurpose(_ name: String?) -> String {
        let purpose = purposeText.plain
        let subject = name ?? "It"
        if purpose.matches(Pattern.readsOnFromUsed) {
            return "\(subject) is commonly used \(purpose)".finished
        }
        if purpose.count > Self.longestNameOfAKind || purpose.matches(Pattern.namesAnEffect) {
            let owner = name.map { "\($0)'s" } ?? "Its"
            return "\(owner) purpose, according to the label, is: \(purpose)".finished
        }
        let article = purpose.first.map { "aeiou".contains($0) } == true ? "an" : "a"
        return "\(subject) is commonly used as \(article) \(purpose)".finished
    }

    func spokenWarning(_ subject: String) -> String {
        guard let doNotUse else {
            return "However, the label has this warning. \(warning.linesToSpeech)".finished
        }
        let rest = doNotUse.plain.replacingPattern(Pattern.runOnPoint, with: ", or ")
        let use = rest.matches(Pattern.followsIt) ? "use \(subject)" : "use"
        return "However, do not \(use) \(rest)".finished
    }
}

private extension String {
    var linesToSpeech: String {
        joiningPointsThatReadOn
            .replacingPattern(Pattern.lineAfterColon, with: " ")
            .replacingPattern(Pattern.lineWithoutFullStop, with: ". ")
            .replacingOccurrences(of: "\n", with: " ")
    }

    /// The word after the line break continues the sentence, so it gets a small letter.
    private var joiningPointsThatReadOn: String {
        var text = self
        while let point = text.range(of: Pattern.pointThatReadsOn, options: .regularExpression) {
            text.replaceSubrange(point, with: ", or " + text[point].dropFirst().lowercased())
        }
        return text
    }

    /// Ready to continue a sentence: no bullet, small first letter, "or" for a slash.
    var plain: String {
        let words = linesToSpeech.replacingPattern(Pattern.leadingBullet, with: "")
            .replacingOccurrences(of: "and/or", with: "or")
            .replacingPattern(Pattern.slash, with: " or ")
        let isAcronym = words.dropFirst().first?.isUppercase == true
        return isAcronym ? words : words.prefix(1).lowercased() + words.dropFirst()
    }

    var finished: String {
        let sentence = trimmingCharacters(in: .whitespacesAndNewlines)
        return sentence.last.map { ".!?".contains($0) } == true ? sentence : sentence + "."
    }

    func matches(_ pattern: String) -> Bool {
        range(of: pattern, options: .regularExpression) != nil
    }

    func replacingPattern(_ pattern: String, with replacement: String) -> String {
        replacingOccurrences(of: pattern, with: replacement, options: .regularExpression)
    }
}
