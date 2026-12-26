import XCTest
@testable import SwetSandhya

/// Whether the camera should be on. The camera itself needs a phone.
final class CameraWishTests: XCTestCase {
    private let live = CameraWish(isAllowed: true, isOpen: true)

    func testRunsOnlyWithPermissionWhileTheAppIsOpenAndNoScanIsRunning() {
        XCTAssertTrue(live.isRunning)
        XCTAssertFalse(CameraWish(isAllowed: false, isOpen: true).isRunning)
        XCTAssertFalse(CameraWish(isAllowed: true, isOpen: false).isRunning)
        XCTAssertFalse(CameraWish(isAllowed: true, isOpen: true, isPaused: true).isRunning)
    }

    func testReopeningTheAppDuringAScanLeavesTheCameraOff() {
        var wish = live
        wish.isPaused = true
        wish.isOpen = false
        wish.isOpen = true
        XCTAssertFalse(wish.isRunning)

        wish.isPaused = false
        XCTAssertTrue(wish.isRunning)
    }
}
