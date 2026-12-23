import XCTest
@testable import SwetSandhya

final class PhotoFlawTests: XCTestCase {
    private func photo(_ value: (_ x: Int, _ y: Int) -> Int) -> Luma {
        Luma(
            values: (0..<(100 * 80)).map { UInt8(value($0 % 100, $0 / 100)) },
            width: 100,
            height: 80
        )
    }

    func testSharpEdgesPassAlsoOnADarkBackground() {
        XCTAssertNil(photo { x, _ in x / 5 % 2 == 0 ? 230 : 20 }.flaw)
        XCTAssertNil(photo { x, _ in x < 85 ? 3 : (x % 4 < 2 ? 90 : 10) }.flaw)
    }

    func testDarkAndBlurryPhotos() {
        XCTAssertEqual(photo { x, _ in x / 5 % 2 == 0 ? 30 : 5 }.flaw, .dark)
        XCTAssertEqual(photo { x, _ in x * 2 }.flaw, .blurry)
        XCTAssertEqual(photo { _, _ in 200 }.flaw, .blurry)
    }
}
