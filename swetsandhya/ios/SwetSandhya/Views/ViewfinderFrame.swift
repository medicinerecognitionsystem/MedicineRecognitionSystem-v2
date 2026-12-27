import SwiftUI

/// Corner brackets that show where the name goes. Still while aiming, so nothing
/// competes with the label; while scanning they turn orange and breathe, which
/// says "working" without words.
struct ViewfinderFrame: View {
    let isBusy: Bool

    @State private var isBreathingIn = false

    /// The framing window, centred in a preview of `size`. Wider than tall,
    /// because generic names are long single words across a box face.
    nonisolated static func window(in size: CGSize, inset: CGFloat = 24) -> CGRect {
        let aspectRatio: CGFloat = 1.45
        let maxHeightFraction: CGFloat = 0.6
        let width = min(size.width - inset * 2, size.height * maxHeightFraction * aspectRatio)
        let height = width / aspectRatio
        return CGRect(
            x: (size.width - width) / 2,
            y: (size.height - height) / 2,
            width: width,
            height: height
        )
    }

    /// The part of an upright `photo` that was inside the brackets of a
    /// `preview`, plus a margin so that text touching them is not cut. The
    /// preview shows the centre of the photo, scaled to fill.
    nonisolated static func crop(of photo: CGSize, preview: CGSize) -> CGRect? {
        guard photo.width > 0, photo.height > 0,
              preview.width > 0, preview.height > 0 else { return nil }
        let margin: CGFloat = 0.08
        let scale = max(preview.width / photo.width, preview.height / photo.height)
        let window = Self.window(in: preview)
        let width = min(photo.width, window.width * (1 + 2 * margin) / scale)
        let height = min(photo.height, window.height * (1 + 2 * margin) / scale)
        return CGRect(
            x: (photo.width - width) / 2,
            y: (photo.height - height) / 2,
            width: width,
            height: height
        )
    }

    /// How far each corner moves inwards.
    private static let breath: CGFloat = 12

    // The movement uses only SwiftUI's own effects, which run off the main thread. A
    // path that changes would be computed and drawn again by the app for every frame,
    // while the phone needs its speed to read the photo.
    var body: some View {
        GeometryReader { proxy in
            let window = Self.window(in: proxy.size)
            // It starts a little inside the brackets, which leaves them on the dimmed
            // area, where white shows up even around a white box.
            let hole = window.insetBy(dx: holeGap, dy: holeGap)
            let breath = isBreathingIn ? Self.breath : 0
            ZStack {
                Surround(hole: hole)
                    .fill(.black.opacity(0.4), style: FillStyle(eoFill: true))
                    .scaleEffect(
                        x: 1 - 2 * breath / max(hole.width, 100),
                        y: 1 - 2 * breath / max(hole.height, 100)
                    )
                ForEach(Corner.allCases, id: \.self) { corner in
                    Bracket(corner: corner, window: window)
                        .stroke(
                            isBusy ? Palette.sun : .white,
                            style: StrokeStyle(lineWidth: 4.5, lineCap: .round, lineJoin: .round)
                        )
                        .offset(x: corner.inwards.dx * breath, y: corner.inwards.dy * breath)
                }
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .onChange(of: isBusy, initial: true) { _, busy in
            if busy {
                withAnimation(.easeInOut(duration: 0.8).repeatForever(autoreverses: true)) {
                    isBreathingIn = true
                }
            } else {
                withAnimation(.easeOut(duration: 0.2)) { isBreathingIn = false }
            }
        }
    }
}

// Not "cornerRadius": every Shape has a function of that name.
private let bracketRadius: CGFloat = 24
private let holeGap: CGFloat = 7

/// Everything outside the hole.
private struct Surround: Shape {
    let hole: CGRect

    func path(in rect: CGRect) -> Path {
        // Larger than the preview, which cuts it off, so that no edge shows when it shrinks.
        var path = Path(rect.insetBy(dx: -rect.width / 4, dy: -rect.height / 4))
        path.addRoundedRect(
            in: hole,
            cornerSize: CGSize(width: bracketRadius - holeGap, height: bracketRadius - holeGap)
        )
        return path
    }
}

private enum Corner: CaseIterable {
    case topLeft, topRight, bottomLeft, bottomRight

    /// Towards the middle of the window.
    var inwards: CGVector {
        switch self {
        case .topLeft: return CGVector(dx: 1, dy: 1)
        case .topRight: return CGVector(dx: -1, dy: 1)
        case .bottomLeft: return CGVector(dx: 1, dy: -1)
        case .bottomRight: return CGVector(dx: -1, dy: -1)
        }
    }
}

private struct Bracket: Shape {
    let corner: Corner
    let window: CGRect

    func path(in rect: CGRect) -> Path {
        let reach = bracketRadius + 18
        let (dx, dy) = (corner.inwards.dx, corner.inwards.dy)
        let x = dx > 0 ? window.minX : window.maxX
        let y = dy > 0 ? window.minY : window.maxY

        var path = Path()
        path.move(to: CGPoint(x: x, y: y + dy * reach))
        path.addLine(to: CGPoint(x: x, y: y + dy * bracketRadius))
        path.addQuadCurve(
            to: CGPoint(x: x + dx * bracketRadius, y: y),
            control: CGPoint(x: x, y: y)
        )
        path.addLine(to: CGPoint(x: x + dx * reach, y: y))
        return path
    }
}
