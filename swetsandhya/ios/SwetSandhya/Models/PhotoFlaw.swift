import UIKit

/// Why a photo is not worth sending, and what to do about it.
enum PhotoFlaw: Equatable {
    case dark
    case blurry
    case noText

    var advice: String {
        switch self {
        case .dark: return "Too dark. Add more light"
        case .blurry: return "Too blurry. Hold steady"
        case .noText: return "No text found. Move closer"
        }
    }
}

/// Brightness values of a photo, 0 to 255, row by row.
struct Luma {
    /// The longest side of the copy that is checked. The limits below come from
    /// the photos in `dataset/` at this size.
    static let edge: CGFloat = 640

    /// The brightest parts of a readable photo are at least this bright.
    private static let darkest = 40
    /// Edge strength against contrast. Every readable test photo had 0.19 or more.
    private static let blurriest = 0.08
    /// Keeps an evenly coloured photo from counting as sharp because of its noise.
    private static let leastContrast = 20

    let values: [UInt8]
    let width: Int
    let height: Int

    /// The flaw that shows in brightness alone, or nil.
    var flaw: PhotoFlaw? {
        guard width >= 3, height >= 3, values.count == width * height else { return nil }
        var levels = [Int](repeating: 0, count: 256)
        for value in values { levels[Int(value)] += 1 }
        let bright = Self.percentile(95, of: levels, count: values.count)
        if bright < Self.darkest { return .dark }

        var edges = [Int](repeating: 0, count: 1021)
        values.withUnsafeBufferPointer { pixels in
            for y in 1..<(height - 1) {
                for x in 1..<(width - 1) {
                    let at = y * width + x
                    let around = Int(pixels[at - 1]) + Int(pixels[at + 1])
                        + Int(pixels[at - width]) + Int(pixels[at + width])
                    edges[abs(4 * Int(pixels[at]) - around)] += 1
                }
            }
        }
        let dim = Self.percentile(5, of: levels, count: values.count)
        let edge = Self.percentile(99, of: edges, count: (width - 2) * (height - 2))
        let sharpness = Double(edge) / Double(max(bright - dim, Self.leastContrast))
        return sharpness < Self.blurriest ? .blurry : nil
    }

    /// The value that `percent` of the counted values do not exceed.
    private static func percentile(_ percent: Int, of counts: [Int], count: Int) -> Int {
        let wanted = (count * percent + 99) / 100
        var seen = 0
        for (value, number) in counts.enumerated() {
            seen += number
            if seen >= wanted { return value }
        }
        return counts.count - 1
    }
}

extension Photo {
    /// Too dark or too blurry to read, or nil. Takes milliseconds.
    var flaw: PhotoFlaw? {
        guard let image = UIImage(data: data)?.cgImage else { return nil }
        let longest = CGFloat(max(image.width, image.height))
        let scale = min(1, Luma.edge / longest)
        let width = max(1, Int(CGFloat(image.width) * scale))
        let height = max(1, Int(CGFloat(image.height) * scale))
        var values = [UInt8](repeating: 0, count: width * height)
        let isDrawn = values.withUnsafeMutableBytes { buffer -> Bool in
            guard let context = CGContext(
                data: buffer.baseAddress,
                width: width,
                height: height,
                bitsPerComponent: 8,
                bytesPerRow: width,
                space: CGColorSpaceCreateDeviceGray(),
                bitmapInfo: CGImageAlphaInfo.none.rawValue
            ) else { return false }
            context.interpolationQuality = .medium
            context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
            return true
        }
        return isDrawn ? Luma(values: values, width: width, height: height).flaw : nil
    }
}
