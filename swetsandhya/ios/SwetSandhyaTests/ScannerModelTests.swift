import XCTest
@testable import SwetSandhya

@MainActor
final class ScannerModelTests: XCTestCase {
    private let jpeg = Data([0xFF, 0xD8, 0xFF])
    private let result = ScanResult(
        medicines: [Medicine(genericName: "Ibuprofen", purpose: "Pain", warning: "Ulcers")]
    )

    func testAScanShowsItsResultAndScanAgainClearsIt() async {
        let expected = result
        let model = ScannerModel(identify: { _ in expected })

        await model.scan { self.jpeg }
        XCTAssertEqual(model.state, .done(expected))

        model.scanAgain()
        XCTAssertEqual(model.state, .idle)
    }

    func testTheWholePhotoIsSentOnlyWhenTheCloseUpHasNoMedicine() async {
        let expected = result
        let part = Photo(data: Data([0xFF, 0xD8, 0xFF, 1]), format: .jpeg)
        var sent: [Data] = []
        var failure: ScanError?
        let model = ScannerModel(identify: { photo in
            sent.append(photo.data)
            if photo.data == part.data, let failure { throw failure }
            return expected
        })

        await model.scan({ self.jpeg }, closeUp: { _ in part })
        XCTAssertEqual(sent, [part.data])
        model.scanAgain()

        sent = []
        failure = ScanError(message: "Nothing", foundNothing: true)
        await model.scan({ self.jpeg }, closeUp: { _ in part })
        XCTAssertEqual(sent, [part.data, jpeg])
        XCTAssertEqual(model.state, .done(expected))
        XCTAssertNil(model.message)
        model.scanAgain()

        sent = []
        failure = ScanError(message: "Can't reach the server")
        await model.scan({ self.jpeg }, closeUp: { _ in part })
        XCTAssertEqual(sent, [part.data])
        XCTAssertEqual(model.message, "Can't reach the server")
    }

    func testAQuickNameIsShownUntilTheServerCorrectsIt() async {
        let expected = result
        var shown: [String] = []
        var model: ScannerModel!
        model = ScannerModel(
            identify: { _ in
                // The server answers once the quick read is on screen.
                for _ in 0..<200 where model.quickNames.isEmpty {
                    try await Task.sleep(for: .milliseconds(10))
                }
                shown = model.quickNames
                return expected
            },
            quickRead: { _ in QuickText(names: ["Naproxen"]) }
        )

        await model.scan { self.jpeg }

        XCTAssertEqual(shown, ["Naproxen"])
        XCTAssertEqual(model.state, .done(expected))
        XCTAssertEqual(model.note, "Corrected. The quick read said Naproxen")
        model.scanAgain()
        XCTAssertNil(model.note)
    }

    func testAnUnconfirmedNameGoesAwayWhenTheServerFails() async {
        var model: ScannerModel!
        model = ScannerModel(
            identify: { _ in
                for _ in 0..<200 where model.quickNames.isEmpty {
                    try await Task.sleep(for: .milliseconds(10))
                }
                throw ScanError(message: "The server took too long")
            },
            quickRead: { _ in QuickText(names: ["Ibuprofen"]) }
        )

        await model.scan { self.jpeg }

        XCTAssertEqual(model.message, "Not confirmed. The server took too long")
        XCTAssertTrue(model.quickNames.isEmpty)
        XCTAssertEqual(model.state, .idle)
    }

    func testAFlawedPhotoIsHeldBackAndSentOnlyWhenAsked() async {
        let expected = result
        var uploads = 0
        let model = ScannerModel(
            identify: { _ in uploads += 1; return expected },
            flaw: { _ in .blurry }
        )

        await model.scan { self.jpeg }
        XCTAssertEqual(uploads, 0)
        XCTAssertEqual(model.message, "Too blurry. Hold steady")
        XCTAssertTrue(model.canSendAnyway)
        XCTAssertEqual(model.state, .idle)

        await model.sendAnyway()
        XCTAssertEqual(uploads, 1)
        XCTAssertEqual(model.state, .done(expected))
    }

    func testAPhotoWithoutAnyTextIsHeldBack() async {
        let part = Photo(data: Data([0xFF, 0xD8, 0xFF, 1]), format: .jpeg)
        let expected = result
        var sent: [Data] = []
        let identify: (Photo) async throws -> ScanResult = { sent.append($0.data); return expected }

        let blank = ScannerModel(
            identify: identify, quickRead: { _ in QuickText(names: [], hasText: false) }
        )
        await blank.scan({ self.jpeg }, closeUp: { _ in part })
        XCTAssertEqual(sent, [])
        XCTAssertEqual(blank.message, "No text found. Move closer")

        // Text only outside the brackets goes straight to the whole photo.
        let outside = ScannerModel(
            identify: identify,
            quickRead: { QuickText(names: [], hasText: $0.data != part.data) }
        )
        await outside.scan({ self.jpeg }, closeUp: { _ in part })
        XCTAssertEqual(sent, [jpeg])
    }

    func testAnUnresolvedPhotoStaysWithItsMessageUntilItIsClosed() async {
        let model = ScannerModel(identify: { _ in
            throw ScanError(message: "Could be X or Y", statusCode: 409)
        })

        await model.scan { self.jpeg }
        XCTAssertEqual(model.state, .unresolved("Could be X or Y"))
        XCTAssertNil(model.message)

        model.scanAgain()
        XCTAssertEqual(model.state, .idle)
    }

    func testFailuresReturnToIdleWithAMessage() async {
        let model = ScannerModel(identify: { _ in throw ScanError(message: "No luck") })

        await model.scan { self.jpeg }
        XCTAssertEqual(model.message, "No luck")
        XCTAssertEqual(model.state, .idle)

        await model.scan { Data("not an image".utf8) }
        XCTAssertEqual(model.message, "Couldn't open that photo")

        await model.scan { throw CameraController.CaptureError() }
        XCTAssertEqual(model.message, "Couldn't take the photo")
        XCTAssertEqual(model.state, .idle)
    }
}
