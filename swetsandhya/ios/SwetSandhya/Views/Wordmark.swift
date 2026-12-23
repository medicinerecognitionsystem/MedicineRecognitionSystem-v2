import SwiftUI

/// White, then twilight: the mark and the two halves of the name.
struct Wordmark: View {
    var body: some View {
        HStack(spacing: 8) {
            Image("Mark")
                .resizable()
                .frame(width: 28, height: 28)
                .accessibilityHidden(true)

            (Text("Swet").foregroundStyle(Palette.ink)
                + Text("Sandhya").foregroundStyle(Palette.dusk))
                .font(.screenTitle)
        }
    }
}
