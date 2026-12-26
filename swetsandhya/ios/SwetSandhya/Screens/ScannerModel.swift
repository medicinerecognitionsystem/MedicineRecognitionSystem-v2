import SwiftUI

/// The scan itself: photo in, medicines or a message out. Whether the camera is
/// usable is separate, so a failed library scan returns to whatever the camera
/// was already showing.
@MainActor
final class ScannerModel: ObservableObject {
    enum State: Equatable {
        case idle
        case scanning
        case done(ScanResult)
        /// No medicine, or no certain one. Stays, with the photo, until it is closed.
        case unresolved(String)
    }

    /// Reading the chosen photo failed.
    struct UnreadablePhoto: Error {}

    @Published private(set) var state: State = .idle
    /// The photo behind the current result, or the one without a medicine.
    @Published private(set) var scannedPhoto: UIImage?
    @Published var message: String?
    /// The photo was held back, and `sendAnyway` would send it.
    @Published private(set) var canSendAnyway = false
    /// Read on the phone while the server works. They may be wrong.
    @Published private(set) var quickNames: [String] = []
    @Published private(set) var isTakingLonger = false
    /// How the server's answer differs from the quick read.
    @Published private(set) var note: String?

    /// The photo of the running scan, to show instead of the camera, which is off
    /// meanwhile. It stays until the camera is back.
    @Published private(set) var taken: Photo?

    private let identify: (Photo) async throws -> ScanResult
    private let quickRead: @Sendable (Photo) -> QuickText?
    private let flaw: @Sendable (Photo) -> PhotoFlaw?
    private var heldBack: (photo: Photo, closeUp: @Sendable (Photo) -> Photo?)?
    /// How long the upload waits for the phone to say whether there is any text.
    private static let readWait: Duration = .milliseconds(1500)
    /// Tells a scan that was given up from the one that is running.
    private var scanNumber = 0

    init(
        identify: @escaping (Photo) async throws -> ScanResult,
        quickRead: @escaping @Sendable (Photo) -> QuickText? = { _ in nil },
        flaw: @escaping @Sendable (Photo) -> PhotoFlaw? = { _ in nil }
    ) {
        self.identify = identify
        self.flaw = flaw
        self.quickRead = quickRead
    }

    convenience init(api: MedicineAPI) {
        self.init(
            identify: { try await api.identify($0) },
            quickRead: { QuickReader.read($0) },
            flaw: { $0.flaw }
        )
    }

    /// Scans the data `read` provides. If `closeUp` gives a part of the photo,
    /// that is sent first, and the whole photo only if no medicine is found in
    /// it. A photo that nothing can be read from is not sent at all. Ignored
    /// while another scan is running.
    func scan(
        _ read: () async throws -> Data,
        closeUp: @escaping @Sendable (Photo) -> Photo? = { _ in nil }
    ) async {
        await scan(read, closeUp: closeUp, isChecked: true)
    }

    /// Sends the photo that was held back, whatever is wrong with it.
    func sendAnyway() async {
        guard let heldBack else { return }
        await scan({ heldBack.photo.data }, closeUp: heldBack.closeUp, isChecked: false)
    }

    private func scan(
        _ read: () async throws -> Data,
        closeUp: @escaping @Sendable (Photo) -> Photo?,
        isChecked: Bool
    ) async {
        guard state != .scanning else { return }
        reset()
        state = .scanning
        message = nil
        canSendAnyway = false
        taken = nil
        heldBack = nil
        scanNumber += 1
        let number = scanNumber
        var sent: Photo?

        do {
            let data = try await read()
            // Converting a large HEIC takes long enough to stall the screen.
            let photo = await Task.detached { Photo(data: data) }.value
            guard let photo else { throw UnreadablePhoto() }
            // The next scan may have begun.
            guard number == scanNumber else { return }
            taken = photo
            var part = await Task.detached { closeUp(photo) }.value
            guard number == scanNumber else { return }
            let first = part ?? photo
            if isChecked {
                let check = flaw
                let found = await Task.detached { check(first) }.value
                guard number == scanNumber else { return }
                if let found { return holdBack(photo, closeUp, because: found) }
            }

            let reading = startReading(first)
            let quick = Task { await showQuickRead(reading, of: first, for: number) }
            // One that comes after the server's answer is of no use.
            defer { quick.cancel() }

            if isChecked, await hasNoText(reading) {
                // The text may be outside the brackets.
                let isBlank = part == nil ? true : await hasNoText(startReading(photo))
                guard number == scanNumber else { return }
                if isBlank { return holdBack(photo, closeUp, because: .noText) }
                part = nil
            }
            guard number == scanNumber else { return }

            sent = part ?? photo
            let (result, scanned) = try await identify(photo, startingWith: part, for: number) {
                sent = photo
            }
            let preview = await UIImage(data: scanned.data)?.byPreparingForDisplay()
            guard number == scanNumber else { return }
            scannedPhoto = preview
            message = nil
            note = QuickNames.note(quick: quickNames, result: result)
            state = .done(result)
            return
        } catch _ where number != scanNumber {
            return // Given up: nobody is waiting for it.
        } catch let error as ScanError {
            // The quick name is taken off the screen, so say why.
            let text = (quickNames.isEmpty ? "" : "Not confirmed. ") + error.message
            if error.isUnresolved, let sent {
                let preview = await UIImage(data: sent.data)?.byPreparingForDisplay()
                guard number == scanNumber else { return }
                reset()
                message = nil
                scannedPhoto = preview
                state = .unresolved(text)
                return
            }
            message = text
        } catch is CameraController.CaptureError {
            message = "Couldn't take the photo"
        } catch is CancellationError {
            // Nothing to report.
        } catch {
            message = "Couldn't open that photo"
        }
        reset()
    }

    private func holdBack(
        _ photo: Photo,
        _ closeUp: @escaping @Sendable (Photo) -> Photo?,
        because flaw: PhotoFlaw
    ) {
        reset()
        heldBack = (photo, closeUp)
        canSendAnyway = true
        message = flaw.advice
    }

    private func startReading(_ photo: Photo) -> Task<QuickText?, Never> {
        let read = quickRead
        return Task.detached { read(photo) }
    }

    /// False when in doubt, or when the phone is slow: then the server decides.
    private func hasNoText(_ reading: Task<QuickText?, Never>) async -> Bool {
        let text: QuickText? = await withCheckedContinuation { continuation in
            // Both tasks run on the main actor, so only the first one resumes.
            var isAnswered = false
            Task { @MainActor in
                let value = await reading.value
                if !isAnswered {
                    isAnswered = true
                    continuation.resume(returning: value)
                }
            }
            Task { @MainActor in
                try? await Task.sleep(for: Self.readWait)
                if !isAnswered {
                    isAnswered = true
                    continuation.resume(returning: nil)
                }
            }
        }
        return text?.hasText == false
    }

    /// The result, and the photo it came from.
    private func identify(
        _ photo: Photo,
        startingWith part: Photo?,
        for number: Int,
        beforeWholePhoto: () -> Void
    ) async throws -> (ScanResult, Photo) {
        if let part {
            do {
                return (try await identify(part), part)
            } catch let error as ScanError where error.foundNothing {
                // Other failures would hit the whole photo too.
                guard number == scanNumber else { throw CancellationError() }
                message = "Taking a little longer"
                isTakingLonger = true
            }
        }
        beforeWholePhoto()
        return (try await identify(photo), photo)
    }

    private func showQuickRead(
        _ reading: Task<QuickText?, Never>,
        of photo: Photo,
        for number: Int
    ) async {
        let names = await reading.value?.names ?? []
        guard !names.isEmpty, !Task.isCancelled else { return }
        let preview = await UIImage(data: photo.data)?.byPreparingForDisplay()
        guard !Task.isCancelled, number == scanNumber, state == .scanning else { return }
        scannedPhoto = preview
        quickNames = names
    }

    /// Closes the result, or gives up on the scan that is running.
    func scanAgain() {
        scanNumber += 1
        reset()
    }

    /// For when the live picture is back. Not during a scan.
    func forgetTaken() {
        taken = nil
    }

    private func reset() {
        state = .idle
        scannedPhoto = nil
        quickNames = []
        isTakingLonger = false
        note = nil
    }
}
