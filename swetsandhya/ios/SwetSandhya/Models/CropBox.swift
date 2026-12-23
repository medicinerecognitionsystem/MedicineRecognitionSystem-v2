import CoreGraphics

/// The sides of the crop box a finger holds. None of them: the box itself.
struct Grip: Equatable {
    var left = false
    var top = false
    var right = false
    var bottom = false

    var isWholeBox: Bool { self == Grip() }
}

/// The geometry of choosing a part of a photo.
enum CropBox {
    /// The whole photo, as shares of its width and height.
    static let whole = CGRect(x: 0, y: 0, width: 1, height: 1)

    /// What a finger at `point` holds, if anything. Sides can be caught from
    /// `reach` away.
    static func grip(of box: CGRect, at point: CGPoint, reach: CGFloat) -> Grip? {
        guard box.insetBy(dx: -reach, dy: -reach).contains(point) else { return nil }
        // In a small box a finger can be near both sides: the nearer one it is.
        let isLeft = abs(point.x - box.minX) <= abs(point.x - box.maxX)
        let isTop = abs(point.y - box.minY) <= abs(point.y - box.maxY)
        return Grip(
            left: isLeft && abs(point.x - box.minX) <= reach,
            top: isTop && abs(point.y - box.minY) <= reach,
            right: !isLeft && abs(point.x - box.maxX) <= reach,
            bottom: !isTop && abs(point.y - box.maxY) <= reach
        )
    }

    /// The box after dragging `grip` by `by`. It stays in `bounds` and at least
    /// `least` wide and high.
    static func dragged(
        _ box: CGRect, _ grip: Grip, by: CGSize, bounds: CGRect, least: CGFloat
    ) -> CGRect {
        func clamp(_ value: CGFloat, _ low: CGFloat, _ high: CGFloat) -> CGFloat {
            min(max(value, low), high)
        }
        if grip.isWholeBox {
            return box.offsetBy(
                dx: clamp(by.width, bounds.minX - box.minX, bounds.maxX - box.maxX),
                dy: clamp(by.height, bounds.minY - box.minY, bounds.maxY - box.maxY)
            )
        }
        let wide = min(least, box.width)
        let high = min(least, box.height)
        var (left, top, right, bottom) = (box.minX, box.minY, box.maxX, box.maxY)
        if grip.left { left = clamp(left + by.width, bounds.minX, right - wide) }
        if grip.top { top = clamp(top + by.height, bounds.minY, bottom - high) }
        if grip.right { right = clamp(right + by.width, left + wide, bounds.maxX) }
        if grip.bottom { bottom = clamp(bottom + by.height, top + high, bounds.maxY) }
        return CGRect(x: left, y: top, width: right - left, height: bottom - top)
    }

    /// Where a picture goes when it is shown whole and centred in `space`.
    static func fitted(_ picture: CGSize, in space: CGRect) -> CGRect {
        guard picture.width > 0, picture.height > 0 else { return space }
        let scale = min(space.width / picture.width, space.height / picture.height)
        let size = CGSize(width: picture.width * scale, height: picture.height * scale)
        return CGRect(
            x: space.midX - size.width / 2,
            y: space.midY - size.height / 2,
            width: size.width,
            height: size.height
        )
    }
}
