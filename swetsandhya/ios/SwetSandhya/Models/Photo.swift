import UIKit

/// An image format the backend accepts.
enum ImageFormat: String {
    case jpeg = "jpg"
    case png
    case webp

    var mimeType: String {
        switch self {
        case .jpeg: return "image/jpeg"
        case .png: return "image/png"
        case .webp: return "image/webp"
        }
    }

    /// Identifies image bytes by their signature, as the backend does.
    init?(signatureOf data: Data) {
        let head = [UInt8](data.prefix(12))
        if head.starts(with: [0xFF, 0xD8, 0xFF]) {
            self = .jpeg
        } else if head.starts(with: [0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]) {
            self = .png
        } else if head.starts(with: Array("RIFF".utf8)),
                  head.dropFirst(8).elementsEqual(Array("WEBP".utf8)) {
            // "RIFF", four length bytes, "WEBP".
            self = .webp
        } else {
            return nil
        }
    }
}

/// Image bytes ready to upload.
struct Photo: Equatable {
    /// The backend's upload limit.
    static let maxBytes = 10 * 1024 * 1024
    private static let maxEdge: CGFloat = 3000
    private static let previewEdge: CGFloat = 1600

    let data: Data
    let format: ImageFormat

    /// Built from the format because the backend rejects a file whose extension
    /// and contents disagree.
    var fileName: String { "photo.\(format.rawValue)" }

    init(data: Data, format: ImageFormat) {
        self.data = data
        self.format = format
    }

    /// Passes through anything the backend accepts, and converts the rest (HEIC,
    /// which is what iPhones shoot, or a file over the limit) to JPEG. Returns
    /// nil if the data is not a readable image.
    init?(data: Data) {
        if let format = ImageFormat(signatureOf: data), data.count <= Self.maxBytes {
            self.init(data: data, format: format)
            return
        }
        guard let image = UIImage(data: data), let jpeg = Self.jpeg(from: image) else {
            return nil
        }
        self.init(data: jpeg, format: .jpeg)
    }

    /// The photo at screen size, or nil if it cannot be drawn.
    func preview() -> UIImage? {
        guard let image = UIImage(data: data) else { return nil }
        let longest = max(image.size.width, image.size.height, 1)
        let scale = min(1, Self.previewEdge / longest)
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)
        return image.preparingThumbnail(of: size) ?? image
    }

    /// The part of the photo that `area` picks, given the size of the upright
    /// photo. Nil if there is no such part or the photo cannot be decoded.
    func crop(to area: (CGSize) -> CGRect?) -> Photo? {
        guard let image = UIImage(data: data),
              let part = area(image.size)?.integral,
              part.width >= 1, part.height >= 1 else { return nil }
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        // Drawing also applies the photo's orientation.
        let jpeg = UIGraphicsImageRenderer(size: part.size, format: format)
            .jpegData(withCompressionQuality: 0.9) { _ in
                image.draw(at: CGPoint(x: -part.minX, y: -part.minY))
            }
        return Photo(data: jpeg, format: .jpeg)
    }

    private static func jpeg(from image: UIImage) -> Data? {
        let longest = max(image.size.width, image.size.height)
        guard longest > 0 else { return nil }
        let scale = min(1, maxEdge / longest)
        let size = CGSize(width: image.size.width * scale, height: image.size.height * scale)

        // Drawing also applies the photo's orientation.
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        return UIGraphicsImageRenderer(size: size, format: format)
            .jpegData(withCompressionQuality: 0.9) { _ in
                image.draw(in: CGRect(origin: .zero, size: size))
            }
    }
}
