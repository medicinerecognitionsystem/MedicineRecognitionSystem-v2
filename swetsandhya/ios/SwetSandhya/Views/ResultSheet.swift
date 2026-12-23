import SwiftUI

/// What was found, in a standard sheet that can be swiped away: the quick read
/// while the server works, then what it says.
struct ResultSheet: View {
    struct Content: Identifiable {
        /// The server's answer. Nil while it works.
        let result: ScanResult?
        /// Why there is no medicine to show.
        let unresolved: String?
        let quickNames: [String]
        let isTakingLonger: Bool
        let note: String?
        let photo: UIImage?

        /// Always the same, so the answer takes the quick read's place in one sheet.
        var id: String { "scan" }

        var isAnswered: Bool { result != nil || unresolved != nil }
    }

    let content: Content
    let speaker: Speaker
    let onScanAgain: () -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 28) {
                if let result = content.result {
                    if let note = content.note { Note(text: note) }
                    ForEach(Array(result.medicines.enumerated()), id: \.offset) { index, medicine in
                        if index > 0 { Divider() }
                        MedicineDetails(
                            medicine: medicine, isFirst: index == 0, photo: content.photo
                        ) {
                            SpeechButton(speaker: speaker, sentences: result.spokenSentences)
                        }
                    }
                } else if let message = content.unresolved {
                    Unresolved(message: message, photo: content.photo)
                } else {
                    QuickRead(content: content)
                }
            }
            .padding(.horizontal, 24)
            .padding(.top, 36)
            .padding(.bottom, 12)
        }
        .scrollBounceBehavior(.basedOnSize)
        .safeAreaInset(edge: .bottom) {
            PrimaryButton(
                title: content.isAnswered ? "Scan another" : "Cancel",
                symbol: content.isAnswered ? "viewfinder" : "xmark",
                action: onScanAgain
            )
                .padding(.horizontal, 24)
                .padding(.vertical, 12)
                .background(.white)
        }
        .foregroundStyle(Palette.ink)
        .presentationDetents([.fraction(0.62), .large])
        .presentationDragIndicator(.visible)
        .presentationBackground(.white)
    }
}

/// Names only. What a medicine is for, its warnings and its strength wait for
/// the server, and so does the voice.
private struct QuickRead: View {
    let content: ResultSheet.Content

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            HStack(spacing: 16) {
                if let photo = content.photo { Thumbnail(photo: photo) }
                VStack(alignment: .leading, spacing: 2) {
                    Text("Not confirmed yet")
                        .font(.message)
                        .foregroundStyle(Palette.dusk)
                    ForEach(content.quickNames, id: \.self) { name in
                        // Lighter than a confirmed name.
                        Text(name)
                            .font(.medicineName)
                            .fontWeight(.regular)
                            .foregroundStyle(Palette.inkMuted)
                            .lineLimit(name.contains(" ") ? 3 : 1)
                            .minimumScaleFactor(0.6)
                    }
                    Text("Quick read by your phone. It may be wrong")
                        .font(.subheadline)
                        .foregroundStyle(Palette.inkMuted)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            HStack(spacing: 12) {
                ProgressView()
                Text(content.isTakingLonger
                    ? "Taking a little longer"
                    : "Fetching information from the server")
            }
        }
    }
}

/// Why there is no medicine to show, beside the photo it is about.
private struct Unresolved: View {
    let message: String
    let photo: UIImage?

    var body: some View {
        HStack(spacing: 16) {
            if let photo { Thumbnail(photo: photo) }
            Text(message)
                .font(.screenTitle)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .onAppear { AccessibilityNotification.Announcement(message).post() }
    }
}

/// How the server's answer differs from the name shown before it.
private struct Note: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.sectionTitle)
            .foregroundStyle(Palette.onGlow)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(
                Palette.glow,
                in: RoundedRectangle(cornerRadius: Palette.radiusMedium, style: .continuous)
            )
            .onAppear { AccessibilityNotification.Announcement(text).post() }
    }
}

private struct Thumbnail: View {
    let photo: UIImage

    var body: some View {
        Image(uiImage: photo)
            .resizable()
            .scaledToFill()
            .frame(width: 64, height: 64)
            .clipShape(RoundedRectangle(cornerRadius: Palette.radiusMedium, style: .continuous))
            .accessibilityLabel("Your photo")
    }
}

/// Only the first medicine gets the photo, the loud name and the speech button,
/// which covers them all.
private struct MedicineDetails: View {
    let medicine: Medicine
    let isFirst: Bool
    let photo: UIImage?
    @ViewBuilder let speechButton: () -> SpeechButton

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            HStack(spacing: 16) {
                // The photo beside the name: is this the box in your hand?
                if isFirst, let photo { Thumbnail(photo: photo) }
                VStack(alignment: .leading, spacing: 2) {
                    Text(medicine.genericName)
                        .font(isFirst ? .medicineName : .screenTitle)
                        // One line for one word, so it shrinks instead of breaking.
                        .lineLimit(medicine.genericName.contains(" ") ? 3 : 1)
                        .minimumScaleFactor(0.6)
                        .accessibilityAddTraits(.isHeader)
                    if !medicine.recognised.isEmpty {
                        Text(medicine.recognised)
                            .font(.subheadline)
                            .foregroundStyle(Palette.inkMuted)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                // Its circle ends where the warning block ends.
                if isFirst { speechButton() }
            }

            // Below the row, because it can be long and needs the full width.
            if medicine.hasPurpose {
                Paragraph(text: medicine.purposeText, color: Palette.inkMuted)
            }

            if medicine.hasWarning {
                VStack(alignment: .leading, spacing: 8) {
                    Label {
                        Text(medicine.warningTitle).foregroundStyle(Palette.onGlow)
                    } icon: {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .foregroundStyle(Palette.dusk)
                    }
                    .font(.sectionTitle)
                    Paragraph(text: medicine.warningText, color: Palette.ink)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(20)
                .background(
                    Palette.glow,
                    in: RoundedRectangle(cornerRadius: Palette.radiusLarge, style: .continuous)
                )
            }

            if !medicine.hasPurpose && !medicine.hasWarning {
                Paragraph(text: medicine.noDetailsText, color: Palette.inkMuted)
            }
        }
    }
}

/// Shows whether the result is being read out, and changes it.
private struct SpeechButton: View {
    @ObservedObject var speaker: Speaker
    let sentences: [String]

    var body: some View {
        Button {
            if speaker.isSpeaking { speaker.stop() } else { speaker.speak(sentences) }
        } label: {
            Image(systemName: speaker.isSpeaking ? "speaker.wave.2.fill" : "speaker.slash.fill")
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(Palette.dusk)
                .frame(width: 48, height: 48)
                .background(Palette.haze, in: Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(speaker.isSpeaking ? "Stop reading aloud" : "Read aloud")
    }
}
