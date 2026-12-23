import SwiftUI

/// A library photo waiting for someone to choose the part to scan.
struct PickedPhoto: Identifiable {
    let id = UUID()
    let photo: Photo
    let image: UIImage

    /// The chosen part, given in shares of the photo's width and height.
    func data(of part: CGRect) throws -> Data {
        if part == CropBox.whole { return photo.data }
        let chosen = photo.crop { size in
            CGRect(
                x: part.minX * size.width,
                y: part.minY * size.height,
                width: part.width * size.width,
                height: part.height * size.height
            )
        }
        guard let chosen else { throw ScannerModel.UnreadablePhoto() }
        return chosen.data
    }
}

/// Lets someone choose the part of a library photo to scan. Starts with all of it.
struct CropView: View {
    let image: UIImage
    let onScan: (CGRect) -> Void
    let onCancel: () -> Void

    @State private var part = CropBox.whole
    @State private var drag: (grip: Grip?, start: CGRect)?

    var body: some View {
        VStack(spacing: 0) {
            Text("Frame the medicine name")
                .font(.screenTitle)
                .foregroundStyle(Palette.ink)
                .padding(20)
            GeometryReader { proxy in cropper(in: proxy.size) }
                .background(.black)
            VStack(spacing: 4) {
                PrimaryButton(title: "Scan", symbol: "viewfinder") { onScan(part) }
                Button("Cancel", action: onCancel)
                    .font(.action)
                    .foregroundStyle(Palette.dusk)
                    .frame(minHeight: 44)
            }
            .padding(.horizontal, 24)
            .padding(.vertical, 12)
        }
        .background { Palette.sky.ignoresSafeArea() }
        .preferredColorScheme(.light)
    }

    private func cropper(in space: CGSize) -> some View {
        // Room for a finger beside a box that spans the photo.
        let area = CGRect(origin: .zero, size: space).insetBy(dx: 24, dy: 24)
        let shown = CropBox.fitted(image.size, in: area)
        let box = CGRect(
            x: shown.minX + part.minX * shown.width,
            y: shown.minY + part.minY * shown.height,
            width: part.width * shown.width,
            height: part.height * shown.height
        )
        return ZStack {
            Image(uiImage: image)
                .resizable()
                .frame(width: shown.width, height: shown.height)
                .position(x: shown.midX, y: shown.midY)
            // Dims what will not be sent.
            Path { path in
                path.addRect(shown)
                path.addRect(box)
            }
            .fill(.black.opacity(0.6), style: FillStyle(eoFill: true))
            Path(box).stroke(.white, lineWidth: 1.5)
            corners(of: box)
                .stroke(Palette.sun, style: StrokeStyle(lineWidth: 5, lineCap: .round, lineJoin: .round))
        }
        .contentShape(Rectangle())
        .gesture(
            DragGesture(minimumDistance: 1)
                .onChanged { value in
                    let held = drag ?? (
                        CropBox.grip(of: box, at: value.startLocation, reach: 28), box
                    )
                    drag = held
                    guard let grip = held.grip, shown.width > 0, shown.height > 0 else { return }
                    let new = CropBox.dragged(
                        held.start, grip, by: value.translation, bounds: shown, least: 56
                    )
                    part = CGRect(
                        x: (new.minX - shown.minX) / shown.width,
                        y: (new.minY - shown.minY) / shown.height,
                        width: new.width / shown.width,
                        height: new.height / shown.height
                    )
                }
                .onEnded { _ in drag = nil }
        )
        .accessibilityElement()
        .accessibilityLabel("Your photo. Drag the box to choose a part")
    }

    private func corners(of box: CGRect) -> Path {
        let leg: CGFloat = 22
        return Path { path in
            for (x, y, dx, dy) in [
                (box.minX, box.minY, leg, leg),
                (box.maxX, box.minY, -leg, leg),
                (box.minX, box.maxY, leg, -leg),
                (box.maxX, box.maxY, -leg, -leg),
            ] {
                path.move(to: CGPoint(x: x + dx, y: y))
                path.addLine(to: CGPoint(x: x, y: y))
                path.addLine(to: CGPoint(x: x, y: y + dy))
            }
        }
    }
}
