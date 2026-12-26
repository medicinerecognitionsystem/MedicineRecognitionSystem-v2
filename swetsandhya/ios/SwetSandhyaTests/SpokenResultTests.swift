import XCTest
@testable import SwetSandhya

/// The label texts are what openFDA answered on 2026-12-22, unless noted.
final class SpokenResultTests: XCTestCase {
    private func sentences(_ medicines: Medicine...) -> [String] {
        ScanResult(medicines: medicines).spokenSentences
    }

    private func purpose(_ text: String) -> String {
        sentences(Medicine(genericName: "X", purpose: text, warning: ""))[1]
    }

    private func warning(_ text: String) -> [String] {
        Array(sentences(Medicine(genericName: "X", purpose: "", warning: text)).dropFirst())
    }

    func testReadsAsAParagraph() {
        let ibuprofen = Medicine(
            genericName: "Ibuprofen",
            purpose: "Purpose pain reliever/fever reducer",
            warning: "Do not use if you have ever had an allergic reaction to any other pain "
                + "reliever/fever reducer right before or after heart surgery"
        )

        XCTAssertEqual(
            sentences(ibuprofen).joined(separator: " "),
            "The medicine you scanned is Ibuprofen. "
                + "It is commonly used as a pain reliever or fever reducer. "
                + "However, do not use it if you have ever had an allergic reaction to any other "
                + "pain reliever or fever reducer, or right before or after heart surgery."
        )
    }

    func testPointsOnLinesOfTheirOwnAreSpokenAsSentences() {
        XCTAssertEqual(
            warning(
                "Do not use if you are allergic to aspirin\nIf you have ever had an allergic "
                    + "reaction\nRight before or after heart surgery"
            ),
            [
                "However, do not use it if you are allergic to aspirin, or if you have ever had "
                    + "an allergic reaction, or right before or after heart surgery."
            ]
        )
        XCTAssertEqual(
            warning("X is contraindicated in patients with:\nAsthma\nGout.\nUlcers"),
            [
                "However, the label has this warning.",
                "X is contraindicated in patients with: Asthma.",
                "Gout.",
                "Ulcers.",
            ]
        )
    }

    func testSeparatesPointsThatRanTogetherAndLaterSentences() {
        XCTAssertEqual(
            warning(
                "Do not use if you are allergic to paracetamol or any of the inactive "
                    + "ingredients in this product with any other drug containing paracetamol "
                    + "(prescription or nonprescription). if you are not sure whether a drug "
                    + "contains paracetamol, ask a doctor or pharmacist."
            ),
            [
                "However, do not use it if you are allergic to paracetamol or any of the "
                    + "inactive ingredients in this product, or with any other drug containing "
                    + "paracetamol (prescription or nonprescription).",
                "If you are not sure whether a drug contains paracetamol, ask a doctor or "
                    + "pharmacist.",
            ]
        )
    }

    func testSeveralMedicinesAreNamedFirstAndThenDescribedByName() {
        let caffeine = Medicine(
            genericName: "Caffeine",
            purpose: "Purpose alertness aid",
            warning: "Do not use for children under 12 years of age as a substitute for sleep"
        )

        XCTAssertEqual(
            sentences(Medicine(genericName: "Aspirin", purpose: "", warning: ""), caffeine),
            [
                "You scanned 2 medicines: Aspirin and Caffeine.",
                "There are no label details for Aspirin.",
                "Caffeine is commonly used as an alertness aid.",
                "However, do not use it for children under 12 years of age as a substitute for "
                    + "sleep.",
            ]
        )
    }

    func testPurposesThatAreNotAKindOfMedicineStillReadAsEnglish() {
        XCTAssertEqual(
            purpose("For the relief of pain"), "It is commonly used for the relief of pain."
        )
        XCTAssertEqual(
            purpose("Pain relief"), "Its purpose, according to the label, is: pain relief."
        )
    }

    func testWarningsKeepTheirWords() {
        XCTAssertEqual(
            warning("Do not use this product on wounds"),
            ["However, do not use this product on wounds."]
        )
        XCTAssertEqual(
            warning("Do not use together with any other drug containing aspirin"),
            ["However, do not use it together with any other drug containing aspirin."]
        )
        XCTAssertEqual(
            warning("Liver damage may occur"),
            ["However, the label has this warning.", "Liver damage may occur."]
        )
    }

    func testAnUnclearNameAndAnUnreachableLabelAreBothSaid() {
        let medicine = Medicine(
            genericName: "Ibuprofen", purpose: "", warning: "",
            confidence: 91, isLabelUnreachable: true
        )

        XCTAssertEqual(sentences(medicine), [
            "The medicine you scanned is Ibuprofen.",
            "The name was not read clearly, so check it on the packet.",
            "The label details for it can't be reached right now.",
        ])
    }
}
