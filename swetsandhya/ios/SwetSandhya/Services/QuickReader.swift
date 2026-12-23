import Foundation
import Vision

/// What the phone read: medicine names, and whether there was any text at all.
struct QuickText {
    var names: [String]
    var hasText = true
}

/// Reads medicine names on the phone itself, with Apple's Vision.
enum QuickReader {
    /// The text in `photo`. Nil if the phone could not read, which says nothing
    /// about the photo. Slow enough to keep off the main thread.
    static func read(_ photo: Photo) -> QuickText? {
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.recognitionLanguages = ["en-US"]
        // It would turn medicine names into dictionary words.
        request.usesLanguageCorrection = false

        do {
            try VNImageRequestHandler(data: photo.data).perform([request])
        } catch {
            return nil
        }
        let lines = (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }
        return QuickText(
            names: QuickNames.bundled.find(in: lines),
            hasText: lines.contains { $0.contains(where: \.isLetter) }
        )
    }
}
