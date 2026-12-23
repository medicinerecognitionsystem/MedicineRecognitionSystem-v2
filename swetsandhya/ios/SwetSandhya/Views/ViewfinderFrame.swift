import SwiftUI

/// Corner brackets that show where the name goes. Still while aiming, so nothing
/// competes with the label; while scanning they turn orange and breathe, which
/// says "working" without words.
struct ViewfinderFrame: View {
    let isBusy: Bool

    @State private var isBreathingIn = false

    /// The framing window, centred in a preview of `size`. Wider than tall,
    /// because generic names are long single words across a box face.
    static func window(in size: CGSize, inset: CGFloat = 24) -> CGRect {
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
    static func crop(of photo: CGSize, preview: CGSize) -> CGRect? {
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

    var body: some View {
        let squeeze: CGFloat = isBreathingIn ? 12 : 0
        ZStack {
            Surround(squeeze: squeeze)
                .fill(.black.opacity(0.4), style: FillStyle(eoFill: true))
            Brackets(squeeze: squeeze)
                .stroke(
                    isBusy ? Palette.sun : .white,
                    style: StrokeStyle(lineWidth: 4.5, lineCap: .round, lineJoin: .round)
                )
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

private let cornerRadius: CGFloat = 24

/// Everything outside the window. It starts a little inside the brackets, which
/// leaves them on the dimmed area, where white shows up even around a white box.
private struct Surround: Shape {
    var squeeze: CGFloat

    var animatableData: CGFloat {
        get { squeeze }
        set { squeeze = newValue }
    }

    func path(in rect: CGRect) -> Path {
        let gap: CGFloat = 7
        let window = ViewfinderFrame.window(in: rect.size)
            .insetBy(dx: squeeze + gap, dy: squeeze + gap)
        var path = Path(rect)
        path.addRoundedRect(
            in: window,
            cornerSize: CGSize(width: cornerRadius - gap, height: cornerRadius - gap)
        )
        return path
    }
}

private struct Brackets: Shape {
    var squeeze: CGFloat

    var animatableData: CGFloat {
        get { squeeze }
        set { squeeze = newValue }
    }

    func path(in rect: CGRect) -> Path {
        let window = ViewfinderFrame.window(in: rect.size).insetBy(dx: squeeze, dy: squeeze)
        let reach = cornerRadius + 18
        let corners: [(CGFloat, CGFloat, CGFloat, CGFloat)] = [
            (window.minX, window.minY, 1, 1),
            (window.maxX, window.minY, -1, 1),
            (window.minX, window.maxY, 1, -1),
            (window.maxX, window.maxY, -1, -1),
        ]

        var path = Path()
        for (x, y, dx, dy) in corners {
            path.move(to: CGPoint(x: x, y: y + dy * reach))
            path.addLine(to: CGPoint(x: x, y: y + dy * cornerRadius))
            path.addQuadCurve(
                to: CGPoint(x: x + dx * cornerRadius, y: y),
                control: CGPoint(x: x, y: y)
            )
            path.addLine(to: CGPoint(x: x + dx * reach, y: y))
        }
        return path
    }
}
