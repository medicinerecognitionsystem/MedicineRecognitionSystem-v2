import SwiftUI

/// Choose a photo, capture, light.
struct CaptureBar: View {
    let canCapture: Bool
    let isBusy: Bool
    let isTorchOn: Bool
    let hasTorch: Bool
    let onCapture: () -> Void
    let onPickPhoto: () -> Void
    let onToggleTorch: () -> Void

    var body: some View {
        HStack {
            sideButton("photo.on.rectangle", label: "Choose a photo", action: onPickPhoto)
            Spacer()
            shutter
            Spacer()
            sideButton(
                isTorchOn ? "flashlight.on.fill" : "flashlight.off.fill",
                label: isTorchOn ? "Turn off the light" : "Turn on the light",
                isActive: isTorchOn,
                action: onToggleTorch
            )
            // Hidden rather than removed, to keep the shutter centred.
            .opacity(hasTorch ? 1 : 0)
            .disabled(!hasTorch)
            .accessibilityHidden(!hasTorch)
        }
        .padding(.horizontal, 36)
    }

    /// The one orange thing on the screen. It shrinks into a spinner while scanning.
    private var shutter: some View {
        Button(action: onCapture) {
            ZStack {
                Circle().fill(.white)
                if isBusy {
                    Spinner().padding(4)
                } else {
                    Circle().strokeBorder(Palette.sun, lineWidth: 4)
                }
                Circle()
                    .fill(Palette.sun)
                    .frame(width: isBusy ? 28 : 66, height: isBusy ? 28 : 66)
            }
            .frame(width: 84, height: 84)
            .contentShape(Circle())
            .animation(.spring(duration: 0.35), value: isBusy)
        }
        .buttonStyle(PressableStyle())
        .disabled(!canCapture || isBusy)
        .opacity(canCapture || isBusy ? 1 : 0.4)
        .accessibilityLabel(isBusy ? "Scanning" : "Scan")
    }

    private func sideButton(
        _ symbol: String,
        label: String,
        isActive: Bool = false,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: 21, weight: .medium))
                .contentTransition(.symbolEffect(.replace))
                .foregroundStyle(isActive ? .white : Palette.dusk)
                .frame(width: 56, height: 56)
                .background(isActive ? Palette.dusk : .white, in: Circle())
        }
        .buttonStyle(PressableStyle())
        .disabled(isBusy)
        .opacity(isBusy ? 0.5 : 1)
        .accessibilityLabel(label)
    }
}

/// An orange arc running round a pale track.
private struct Spinner: View {
    @State private var isTurning = false

    var body: some View {
        ZStack {
            Circle().strokeBorder(Palette.glow, lineWidth: 4)
            Circle()
                .inset(by: 2)
                .trim(from: 0, to: 0.3)
                .stroke(Palette.sun, style: StrokeStyle(lineWidth: 4, lineCap: .round))
                .rotationEffect(.degrees(isTurning ? 360 : 0))
        }
        .onAppear {
            withAnimation(.linear(duration: 0.9).repeatForever(autoreverses: false)) {
                isTurning = true
            }
        }
    }
}

/// Gives way slightly under the finger, like the system camera's shutter.
struct PressableStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.94 : 1)
            .animation(.easeOut(duration: 0.12), value: configuration.isPressed)
    }
}

/// The full-width action of a screen or sheet.
struct PrimaryButton: View {
    let title: String
    let symbol: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Label(title, systemImage: symbol)
                .font(.action)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
        }
        .buttonStyle(.borderedProminent)
        .buttonBorderShape(.capsule)
        .controlSize(.large)
        .tint(Palette.dusk)
    }
}
