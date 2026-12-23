import Foundation

/// Finds medicine names in text read on the phone, to show while the server
/// works. Only names spelled exactly right count: a near miss could be another
/// medicine, and telling those apart is the server's job.
struct QuickNames {
    /// Printed name to the name to show, blank for a known word to pass over.
    private let names: [String: String]

    private static let longestName = 4

    /// `list` is `quick_names.txt`, made by `tools/export_quick_names.py`.
    init(list: String) {
        var names: [String: String] = [:]
        for line in list.split(whereSeparator: \.isNewline) {
            let parts = line.split(separator: "\t", omittingEmptySubsequences: false)
            if parts.count == 2 { names[String(parts[0])] = String(parts[1]) }
        }
        self.names = names
    }

    /// The list shipped with the app.
    static let bundled: QuickNames = {
        let url = Bundle.main.url(forResource: "quick_names", withExtension: "txt")
        return QuickNames(list: url.flatMap { try? String(contentsOf: $0, encoding: .utf8) } ?? "")
    }()

    func find(in lines: [String]) -> [String] {
        var found: [String] = []
        for name in lines.flatMap(find(inLine:)) where !found.contains(name) {
            found.append(name)
        }
        return found
    }

    private func find(inLine line: String) -> [String] {
        let words = Self.words(of: line)
        var found: [String] = []
        var start = 0
        while start < words.count {
            var step = 1
            // Longest first, so "folic acid" is not left as "folic".
            for size in stride(from: min(Self.longestName, words.count - start), to: 0, by: -1) {
                guard let shown = names[words[start..<(start + size)].joined(separator: " ")]
                else { continue }
                if !shown.isEmpty { found.append(shown) }
                step = size
                break
            }
            start += step
        }
        return found
    }

    /// Lowercase words without accents. A hyphen inside a word stays.
    private static func words(of line: String) -> [String] {
        let plain = line
            .replacingOccurrences(of: "[®™©]", with: " ", options: .regularExpression)
            .folding(options: [.diacriticInsensitive, .widthInsensitive], locale: nil)
            .lowercased()
        var words: [String] = []
        var rest = plain[...]
        while let match = rest.range(
            of: "[a-z0-9]+(?:-[a-z0-9]+)*", options: .regularExpression
        ) {
            words.append(String(rest[match]))
            rest = rest[match.upperBound...]
        }
        return words
    }

    /// What to say when the server's answer is not what the quick read showed.
    static func note(quick: [String], result: ScanResult) -> String? {
        guard !quick.isEmpty else { return nil }
        let confirmed = result.medicines.map(\.genericName)
        let wrong = quick.filter { name in
            !confirmed.contains { $0.caseInsensitiveCompare(name) == .orderedSame }
        }
        let added = confirmed.filter { name in
            !quick.contains { $0.caseInsensitiveCompare(name) == .orderedSame }
        }
        if !wrong.isEmpty {
            return "Corrected. The quick read said \(wrong.joined(separator: " and "))"
        }
        if !added.isEmpty {
            return "The server also found \(added.joined(separator: " and "))"
        }
        return nil
    }
}
