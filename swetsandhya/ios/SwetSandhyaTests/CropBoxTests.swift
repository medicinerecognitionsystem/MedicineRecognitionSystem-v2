import XCTest
@testable import SwetSandhya

final class CropBoxTests: XCTestCase {
    private let bounds = CGRect(x: 0, y: 0, width: 400, height: 600)
    private let box = CGRect(x: 100, y: 100, width: 200, height: 200)

    func testAFingerCatchesACornerASideTheBoxOrNothing() {
        func grip(_ x: CGFloat, _ y: CGFloat) -> Grip? {
            CropBox.grip(of: box, at: CGPoint(x: x, y: y), reach: 20)
        }
        XCTAssertEqual(grip(90, 110), Grip(left: true, top: true))
        XCTAssertEqual(grip(305, 200), Grip(right: true))
        XCTAssertEqual(grip(200, 200), Grip())
        XCTAssertNil(grip(350, 200))
    }

    func testDraggingStaysInThePhoto() {
        func dragged(_ grip: Grip, _ x: CGFloat, _ y: CGFloat) -> CGRect {
            CropBox.dragged(box, grip, by: CGSize(width: x, height: y), bounds: bounds, least: 50)
        }
        let corner = Grip(right: true, bottom: true)
        XCTAssertEqual(dragged(corner, 50, -20), CGRect(x: 100, y: 100, width: 250, height: 180))
        XCTAssertEqual(dragged(corner, 999, 999), CGRect(x: 100, y: 100, width: 300, height: 500))
        XCTAssertEqual(dragged(corner, -999, -999), CGRect(x: 100, y: 100, width: 50, height: 50))
        XCTAssertEqual(dragged(Grip(), 999, -999), CGRect(x: 200, y: 0, width: 200, height: 200))
    }

    func testAPhotoIsShownWholeAndCentred() {
        XCTAssertEqual(
            CropBox.fitted(CGSize(width: 800, height: 600), in: bounds),
            CGRect(x: 0, y: 150, width: 400, height: 300)
        )
    }
}
