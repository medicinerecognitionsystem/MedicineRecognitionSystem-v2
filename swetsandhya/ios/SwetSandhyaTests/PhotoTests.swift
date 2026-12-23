import ImageIO
import UIKit
import XCTest
@testable import SwetSandhya

final class PhotoTests: XCTestCase {
    func testRecognisesWhatTheBackendAccepts() {
        XCTAssertEqual(ImageFormat(signatureOf: Data([0xFF, 0xD8, 0xFF, 0xE0])), .jpeg)
        XCTAssertEqual(
            ImageFormat(signatureOf: Data([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A])), .png
        )
        XCTAssertEqual(ImageFormat(signatureOf: Data("RIFF0000WEBP".utf8)), .webp)
    }

    func testAnythingElseIsUnrecognised() {
        XCTAssertNil(ImageFormat(signatureOf: Data()))
        XCTAssertNil(ImageFormat(signatureOf: Data("RIFF0000WAVE".utf8)))
        XCTAssertNil(ImageFormat(signatureOf: Data("0000ftypheic".utf8)))
    }

    func testAcceptedPhotosAreNotReencoded() throws {
        let data = Data([0xFF, 0xD8, 0xFF, 1, 2, 3])
        let photo = try XCTUnwrap(Photo(data: data))

        XCTAssertEqual(photo.data, data)
        XCTAssertEqual(photo.fileName, "photo.jpg")
    }

    func testOtherImagesAreConvertedToJPEG() throws {
        let image = UIGraphicsImageRenderer(size: CGSize(width: 8, height: 8)).image {
            UIColor.red.setFill()
            $0.fill(CGRect(x: 0, y: 0, width: 8, height: 8))
        }
        let tiff = NSMutableData()
        let destination = try XCTUnwrap(
            CGImageDestinationCreateWithData(tiff, "public.tiff" as CFString, 1, nil)
        )
        CGImageDestinationAddImage(destination, try XCTUnwrap(image.cgImage), nil)
        XCTAssertTrue(CGImageDestinationFinalize(destination))

        let photo = try XCTUnwrap(Photo(data: tiff as Data))

        XCTAssertEqual(ImageFormat(signatureOf: photo.data), .jpeg)
    }

    func testCropKeepsOnlyTheAreaAsked() throws {
        let image = UIGraphicsImageRenderer(size: CGSize(width: 40, height: 40)).image { _ in }
        let photo = Photo(data: try XCTUnwrap(image.jpegData(compressionQuality: 1)), format: .jpeg)

        let part = try XCTUnwrap(photo.crop { _ in CGRect(x: 10, y: 5, width: 20, height: 8) })

        XCTAssertEqual(part.format, .jpeg)
        XCTAssertEqual(UIImage(data: part.data)?.size, CGSize(width: 20, height: 8))
        XCTAssertNil(photo.crop { _ in nil })
    }

    func testUnreadableDataIsRejected() {
        XCTAssertNil(Photo(data: Data("not an image".utf8)))
    }
}
