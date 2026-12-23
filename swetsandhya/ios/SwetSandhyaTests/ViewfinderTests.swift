import XCTest
@testable import SwetSandhya

final class ViewfinderTests: XCTestCase {
    func testWindowIsCentredInThePreviewAndWiderThanTall() {
        let screens = [
            CGSize(width: 390, height: 844),
            CGSize(width: 844, height: 390),
            CGSize(width: 800, height: 1280),
        ]
        for screen in screens {
            let window = ViewfinderFrame.window(in: screen)

            XCTAssertTrue(CGRect(origin: .zero, size: screen).contains(window), "\(screen)")
            XCTAssertGreaterThan(window.width, window.height)
            XCTAssertEqual(window.midY, screen.height / 2, accuracy: 0.01)
        }
    }

    func testWindowSpansAPortraitPhoneBetweenTheInsets() {
        let window = ViewfinderFrame.window(in: CGSize(width: 390, height: 844))

        XCTAssertEqual(window.width, 342, accuracy: 0.01)
    }

    func testCropIsTheWindowPlusAMarginInPhotoPixels() throws {
        let preview = CGSize(width: 400, height: 600)
        // Only the middle 2000 of 2400 are on screen, at five times the scale.
        let crop = try XCTUnwrap(
            ViewfinderFrame.crop(of: CGSize(width: 2400, height: 3000), preview: preview)
        )

        XCTAssertEqual(crop.width, 352 * 5 * 1.16, accuracy: 0.1)
        XCTAssertEqual(crop.height, 352 / 1.45 * 5 * 1.16, accuracy: 0.1)
        XCTAssertEqual(crop.midX, 1200, accuracy: 0.1)
        XCTAssertEqual(crop.midY, 1500, accuracy: 0.1)
        XCTAssertNil(ViewfinderFrame.crop(of: CGSize(width: 2400, height: 3000), preview: .zero))
    }
}
