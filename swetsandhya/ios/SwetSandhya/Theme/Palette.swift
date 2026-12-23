import SwiftUI

/// SwetSandhya means "white twilight": white surfaces, warmed by the orange of a
/// low sun. The Android app uses the same values.
enum Palette {
    /// Deep orange, for buttons and any orange text: 4.9:1 on white.
    static let dusk = Color(hex: 0xC24A00)
    /// The sun itself, for shapes and symbols only: 3.1:1 is too weak for text.
    static let sun = Color(hex: 0xF26A0F)
    static let sunGlow = Color(hex: 0xFFC59B)

    /// Fills behind content, from faint to clear, and the text that goes on them.
    static let haze = Color(hex: 0xFFF0E5)
    static let glow = Color(hex: 0xFFE0C9)
    static let onGlow = Color(hex: 0x6B2A00)

    /// Warm black and brown-grey, so text belongs to the same light.
    static let ink = Color(hex: 0x2B1B12)
    static let inkMuted = Color(hex: 0x705C51)

    /// The sky behind the controls: white overhead, the last light at the horizon.
    static let sky = LinearGradient(
        stops: [
            .init(color: .white, location: 0),
            .init(color: Color(hex: 0xFFF8F2), location: 0.55),
            .init(color: Color(hex: 0xFFD9BC), location: 1),
        ],
        startPoint: .top,
        endPoint: .bottom
    )

    static let radiusMedium: CGFloat = 16
    static let radiusLarge: CGFloat = 24
}

private extension Color {
    init(hex: UInt32) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }
}
