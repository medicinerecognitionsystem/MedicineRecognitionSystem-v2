import XCTest
@testable import SwetSandhya

final class QuickNamesTests: XCTestCase {
    private let names = QuickNames.bundled

    func testFindsEachNameOnceSpelledAsTheServerSpellsIt() {
        XCTAssertEqual(
            names.find(in: ["Acetaminophen® & Caffeine Tablets", "PARACETAMOL 500 mg"]),
            ["Paracetamol", "Caffeine"]
        )
        XCTAssertEqual(names.find(in: ["Folic Acid Tablets IP 5 mg"]), ["Folic Acid"])
    }

    func testLeavesNearMissesAndColoursToTheServer() {
        XCTAssertEqual(names.find(in: ["Paracetamo1", "Colour: Titanium Dioxide", ""]), [])
    }

    func testTheNoteTellsHowTheServerDiffers() {
        func result(_ found: String...) -> ScanResult {
            ScanResult(medicines: found.map { Medicine(genericName: $0, purpose: "", warning: "") })
        }

        XCTAssertNil(QuickNames.note(quick: ["Ibuprofen"], result: result("Ibuprofen")))
        XCTAssertNil(QuickNames.note(quick: [], result: result("Ibuprofen")))
        XCTAssertEqual(
            QuickNames.note(quick: ["Naproxen"], result: result("Ibuprofen")),
            "Corrected. The quick read said Naproxen"
        )
        XCTAssertEqual(
            QuickNames.note(quick: ["Paracetamol"], result: result("Paracetamol", "Caffeine")),
            "The server also found Caffeine"
        )
    }
}
