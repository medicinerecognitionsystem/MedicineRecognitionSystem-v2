import Foundation

/// One medicine recognised on a package. Blank fields mean the label had none.
struct Medicine: Equatable {
    let genericName: String
    let purpose: String
    let warning: String
    /// As printed, such as "500 mg". Blank when it was not read.
    var strength = ""
    /// How closely the printed name matched, 0 to 100.
    var confidence: Int?
    var isFromBrand = false
    /// The label details could not be fetched, which is not the same as none.
    var isLabelUnreachable = false

    var isUnclear: Bool { confidence.map { $0 < 100 } ?? false }

    /// Such as "500 mg · 94% match".
    var recognised: String {
        let match = isFromBrand ? "From the brand name" : confidence.map { "\($0)% match" }
        return [strength.isBlank ? nil : strength, match].compactMap { $0 }.joined(separator: " · ")
    }

    var noDetailsText: String {
        isLabelUnreachable
            ? "Can't reach the label service. Try again later"
            : "No label details"
    }

    var hasPurpose: Bool { !purpose.isBlank }
    var hasWarning: Bool { !warning.isBlank }

    /// The purpose without the word "Purpose" that labels open it with.
    var purposeText: String {
        (purpose.dropping(prefix: #"^\s*purposes?\b[\s:]*"#) ?? purpose)
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .capitalisedFirst
    }

    /// "Do not use" when the label opens with it, so the text need not repeat it.
    var warningTitle: String { doNotUse == nil ? "Warning" : "Do not use" }
    var warningText: String { doNotUse ?? warning }

    var doNotUse: String? {
        guard
            let rest = warning.dropping(prefix: #"^\s*do not use\b[\s:]*"#),
            !rest.isBlank
        else { return nil }
        return rest.trimmingCharacters(in: .whitespacesAndNewlines).capitalisedFirst
    }
}

/// Everything recognised in a single photo.
///
/// The backend answers with three parallel fields rather than a list of objects:
///
/// ```json
/// {
///   "genericName": "Ibuprofen, Aspirin",
///   "purpose":     ["Pain reliever", "Fever reducer"],
///   "do_not_use":  ["If allergic to NSAIDs", "Stomach ulcers"]
/// }
/// ```
///
/// v2 adds `medicines`, in the same order, with how each one was recognised.
///
/// `init(json:)` zips them into one `Medicine` each. A short, missing or
/// wrongly-typed field gives blank text rather than an error: a card with an
/// empty section is better than a failed scan.
struct ScanResult: Equatable {
    let medicines: [Medicine]

    init(medicines: [Medicine]) {
        self.medicines = medicines
    }

    init(json: [String: Any]) {
        let names = (json["genericName"] as? String ?? "")
            .split(separator: ",")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        let purposes = Self.strings(json["purpose"])
        let warnings = Self.strings(json["do_not_use"])
        let recognised = json["medicines"] as? [Any] ?? []

        // Trust whichever field describes the most medicines, so a name list
        // that failed to split still surfaces every purpose sent.
        let count = max(names.count, purposes.count, warnings.count)

        medicines = (0..<count).compactMap { index in
            let name = index < names.count ? names[index] : ""
            let purpose = index < purposes.count ? purposes[index] : ""
            let warning = index < warnings.count ? warnings[index] : ""

            if name.isEmpty && purpose.isEmpty && warning.isEmpty { return nil }
            let found = index < recognised.count ? recognised[index] as? [String: Any] : nil
            return Medicine(
                genericName: name.isEmpty ? "Unnamed medicine" : name,
                purpose: purpose,
                warning: warning,
                strength: found?["strength"] as? String ?? "",
                confidence: found?["confidence"] as? Int,
                isFromBrand: found?["matchedBy"] as? String == "brand",
                isLabelUnreachable: found?["labelStatus"] as? String == "unreachable"
            )
        }
    }

    private static func strings(_ value: Any?) -> [String] {
        guard let items = value as? [Any] else { return [] }
        return items.map { item in
            item is NSNull ? "" : "\(item)".trimmingCharacters(in: .whitespacesAndNewlines)
        }
    }
}

extension ScanResult: Identifiable {
    var id: [String] { medicines.map(\.genericName) }
}

private extension String {
    var isBlank: Bool { trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }

    var capitalisedFirst: String { prefix(1).uppercased() + dropFirst() }

    /// What follows a case-insensitive regular expression, or nil without a match.
    func dropping(prefix pattern: String) -> String? {
        range(of: pattern, options: [.regularExpression, .caseInsensitive])
            .map { String(self[$0.upperBound...]) }
    }
}
