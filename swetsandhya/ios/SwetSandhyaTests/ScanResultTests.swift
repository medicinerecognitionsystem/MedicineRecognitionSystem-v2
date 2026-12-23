import XCTest
@testable import SwetSandhya

final class ScanResultTests: XCTestCase {
    private func parse(_ json: String) throws -> [Medicine] {
        let object = try JSONSerialization.jsonObject(with: Data(json.utf8))
        return ScanResult(json: try XCTUnwrap(object as? [String: Any])).medicines
    }

    func testSplitsJoinedNamesAndTrimsThem() throws {
        let medicines = try parse("""
        {"genericName": "  Ibuprofen ,  Aspirin ",
         "purpose": ["Pain reliever", "Fever reducer"],
         "do_not_use": ["NSAID allergy", "Stomach ulcers"]}
        """)

        XCTAssertEqual(medicines, [
            Medicine(genericName: "Ibuprofen", purpose: "Pain reliever", warning: "NSAID allergy"),
            Medicine(genericName: "Aspirin", purpose: "Fever reducer", warning: "Stomach ulcers"),
        ])
    }

    func testEmptyMissingAndWronglyTypedFieldsGiveNoMedicines() throws {
        XCTAssertEqual(try parse(#"{"genericName": "", "purpose": [], "do_not_use": []}"#), [])
        XCTAssertEqual(try parse("{}"), [])
        XCTAssertEqual(
            try parse(#"{"genericName": 42, "purpose": "text", "do_not_use": null}"#), []
        )
    }

    func testFewerPurposesThanNamesLeavesTheSectionBlank() throws {
        let medicines = try parse(
            #"{"genericName": "Ibuprofen, Aspirin", "purpose": ["Pain"], "do_not_use": []}"#
        )

        XCTAssertEqual(medicines.count, 2)
        XCTAssertFalse(medicines[1].hasPurpose)
    }

    func testMorePurposesThanNamesStillSurfacesEveryPurpose() throws {
        let medicines = try parse(
            #"{"genericName": "Ibuprofen", "purpose": ["Pain", "Fever"], "do_not_use": []}"#
        )

        XCTAssertEqual(
            medicines.last,
            Medicine(genericName: "Unnamed medicine", purpose: "Fever", warning: "")
        )
    }

    func testEntriesWithNothingInThemAreDropped() throws {
        let medicines = try parse(
            #"{"genericName": "Ibuprofen", "purpose": ["Pain", ""], "do_not_use": ["", ""]}"#
        )

        XCTAssertEqual(medicines.count, 1)
    }

    func testNullListItemsBecomeBlank() throws {
        let medicines = try parse(
            #"{"genericName": "Ibuprofen", "purpose": [null], "do_not_use": ["Ulcers"]}"#
        )

        XCTAssertEqual(
            medicines, [Medicine(genericName: "Ibuprofen", purpose: "", warning: "Ulcers")]
        )
    }

    private func purpose(_ text: String) -> Medicine {
        Medicine(genericName: "X", purpose: text, warning: "")
    }

    private func warning(_ text: String) -> Medicine {
        Medicine(genericName: "X", purpose: "", warning: text)
    }

    func testThePurposeDropsItsOwnLabel() {
        XCTAssertEqual(
            purpose("Purpose pain reliever/fever reducer").purposeText,
            "Pain reliever/fever reducer"
        )
        XCTAssertEqual(purpose("Purposes: antacid").purposeText, "Antacid")
        XCTAssertEqual(purpose("Pain reliever").purposeText, "Pain reliever")
        XCTAssertEqual(purpose("").purposeText, "")
    }

    func testDoNotUseMovesFromTheTextToTheTitle() {
        let medicine = warning("Do not use if you have ever had an allergic reaction")

        XCTAssertEqual(medicine.warningTitle, "Do not use")
        XCTAssertEqual(medicine.warningText, "If you have ever had an allergic reaction")
    }

    func testAnyOtherWarningIsUntouched() {
        for text in ["Liver warning: contains acetaminophen", "Do not use"] {
            XCTAssertEqual(warning(text).warningTitle, "Warning")
            XCTAssertEqual(warning(text).warningText, text)
        }
    }

    func testSaysHowEachMedicineWasRecognised() throws {
        let medicines = try parse("""
        {"genericName": "Paracetamol, Caffeine", "purpose": ["", ""], "do_not_use": ["", ""],
         "medicines": [
           {"strength": "500 mg", "confidence": 91, "matchedBy": "ingredient",
            "labelStatus": "unreachable"},
           {"strength": null, "confidence": 100, "matchedBy": "brand",
            "labelStatus": "no_label"}]}
        """)

        XCTAssertEqual(medicines[0].recognised, "500 mg · 91% match")
        XCTAssertTrue(medicines[0].isUnclear)
        XCTAssertEqual(
            medicines[0].noDetailsText, "Can't reach the label service. Try again later"
        )
        XCTAssertEqual(medicines[1].recognised, "From the brand name")
        XCTAssertFalse(medicines[1].isUnclear)
        XCTAssertEqual(medicines[1].noDetailsText, "No label details")
    }
}
