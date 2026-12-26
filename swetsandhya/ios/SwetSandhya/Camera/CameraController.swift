import AVFoundation
import Combine

/// What the screen wants of the camera. Only the newest wish counts, however fast it
/// changes while the camera is still starting or stopping.
struct CameraWish: Equatable {
    var isAllowed = false
    /// The app is on screen.
    var isOpen = false
    /// A scan is running, and the phone needs its speed for the quick read.
    var isPaused = false
    /// Kept during a scan, so that the light comes back afterwards.
    var isLightOn = false

    var isRunning: Bool { isAllowed && isOpen && !isPaused }
}

/// The camera as the screen needs it: start, stop, pause, take a photo, light.
///
/// Published state changes on the main queue; the capture session is only
/// touched on its own queue, because starting and stopping it blocks.
final class CameraController: NSObject, ObservableObject {
    enum Status: Equatable {
        case starting
        case ready
        case unavailable(Problem)
    }

    /// Why there is no viewfinder.
    enum Problem {
        case permission
        case missing
        case failed

        var title: String {
            switch self {
            case .permission: return "Camera is off"
            case .missing: return "No camera here"
            case .failed: return "Camera won't start"
            }
        }
    }

    struct CaptureError: Error {}

    @Published private(set) var status: Status = .starting
    @Published private(set) var isTorchOn = false
    @Published private(set) var hasTorch = false
    /// Whether the camera is on, and is to stay on.
    @Published private(set) var isRunning = false

    let session = AVCaptureSession()
    /// Where the live picture is drawn.
    weak var previewLayer: AVCaptureVideoPreviewLayer?

    private let queue = DispatchQueue(label: "np.edu.mrs.swetsandhya.camera")
    private let output = AVCapturePhotoOutput()
    private var device: AVCaptureDevice?
    /// By the number of the capture: one that was given up can still be on its way.
    private var pending: [Int64: CheckedContinuation<Data, Error>] = [:]

    private let lock = NSLock()
    private var wish = CameraWish()

    /// Asks for permission if needed, then starts the preview, or leaves it paused. Safe
    /// to call again whenever the app becomes active.
    func start() async {
        want { $0.isOpen = true }
        guard await AVCaptureDevice.requestAccess(for: .video) else {
            publish { $0.status = .unavailable(.permission) }
            return
        }
        want { $0.isAllowed = true }
    }

    /// For when the app leaves the screen. The light stays off afterwards.
    func stop() {
        want {
            $0.isOpen = false
            $0.isLightOn = false
        }
    }

    /// Turns the camera and its light off during a scan, and on again as they were.
    func pause(_ isPaused: Bool) {
        want { $0.isPaused = isPaused }
    }

    /// Waits until the live picture is there, for two seconds at most.
    @MainActor
    func waitForPicture() async {
        for _ in 0..<40 {
            guard let previewLayer, !previewLayer.isPreviewing else { return }
            try? await Task.sleep(for: .milliseconds(50))
            if Task.isCancelled { return }
        }
    }

    func takePhoto() async throws -> Data {
        // Taken as soon as the camera is on, if the last scan ended just now.
        pause(false)
        return try await withCheckedThrowingContinuation { continuation in
            queue.async {
                guard self.session.isRunning else {
                    continuation.resume(throwing: CaptureError())
                    return
                }
                let settings = AVCapturePhotoSettings(
                    format: [AVVideoCodecKey: AVVideoCodecType.jpeg]
                )
                self.pending[settings.uniqueID] = continuation
                self.output.capturePhoto(with: settings, delegate: self)
            }
        }
    }

    func toggleTorch() {
        want { $0.isLightOn.toggle() }
    }

    /// Notes a wish and has the camera follow it. From any thread.
    private func want(_ change: (inout CameraWish) -> Void) {
        let isRunning = lock.withLock {
            change(&wish)
            return wish.isRunning
        }
        // At once, because stopping takes a while.
        if !isRunning { publish { $0.isRunning = false } }
        queue.async { self.follow() }
    }

    private var isWanted: Bool { lock.withLock { wish.isRunning } }

    /// Makes the camera what it should be by now. Finds nothing to do if an earlier call
    /// already did it.
    private func follow() {
        let wish = lock.withLock { self.wish }
        guard wish.isAllowed, isConfigured() else { return }
        if wish.isRunning {
            if !session.isRunning { session.startRunning() }
        } else if session.isRunning {
            light(false)
            session.stopRunning()
            // They will not come any more.
            for continuation in pending.values { continuation.resume(throwing: CaptureError()) }
            pending = [:]
        }
        let isOn = session.isRunning
        let isLit = isOn && light(wish.isLightOn)
        if isOn && wish.isLightOn && !isLit {
            // Too hot, for example. Not tried again by itself.
            lock.withLock { self.wish.isLightOn = false }
        }
        let hasTorch = device?.hasTorch ?? false
        publish {
            $0.hasTorch = hasTorch
            $0.isTorchOn = isLit
            $0.isRunning = isOn && $0.isWanted
            $0.status = .ready
        }
    }

    /// Whether the light is on afterwards.
    @discardableResult
    private func light(_ turnOn: Bool) -> Bool {
        guard let device, device.hasTorch else { return false }
        if (device.torchMode == .on) == turnOn { return turnOn }
        do {
            try device.lockForConfiguration()
            defer { device.unlockForConfiguration() }
            if turnOn {
                try device.setTorchModeOn(level: AVCaptureDevice.maxAvailableTorchLevel)
            } else {
                device.torchMode = .off
            }
            return turnOn
        } catch {
            return false
        }
    }

    /// Prepares the camera the first time.
    private func isConfigured() -> Bool {
        if device != nil { return true }
        guard let camera = AVCaptureDevice.default(
            .builtInWideAngleCamera, for: .video, position: .back
        ) ?? AVCaptureDevice.default(for: .video) else {
            publish { $0.status = .unavailable(.missing) }
            return false
        }
        guard configure(with: camera) else {
            publish { $0.status = .unavailable(.failed) }
            return false
        }
        device = camera
        return true
    }

    private func configure(with camera: AVCaptureDevice) -> Bool {
        guard let input = try? AVCaptureDeviceInput(device: camera) else { return false }

        session.beginConfiguration()
        defer { session.commitConfiguration() }

        // Full photos. The upload is cropped to the brackets, so this keeps small
        // print sharp without sending much more. The preview has the same shape,
        // which the crop relies on.
        if session.canSetSessionPreset(.photo) { session.sessionPreset = .photo }

        guard session.canAddInput(input) else { return false }
        session.addInput(input)
        guard session.canAddOutput(output) else {
            session.removeInput(input)
            return false
        }
        session.addOutput(output)

        // The app is portrait-only.
        if let connection = output.connection(with: .video),
           connection.isVideoRotationAngleSupported(90) {
            connection.videoRotationAngle = 90
        }
        return true
    }

    private func publish(_ change: @escaping (CameraController) -> Void) {
        DispatchQueue.main.async { change(self) }
    }
}

extension CameraController: AVCapturePhotoCaptureDelegate {
    func photoOutput(
        _ output: AVCapturePhotoOutput,
        didFinishProcessingPhoto photo: AVCapturePhoto,
        error: Error?
    ) {
        let data = error == nil ? photo.fileDataRepresentation() : nil
        finish(photo.resolvedSettings.uniqueID, with: data)
    }

    /// Also called when capture fails before there is a photo to process.
    func photoOutput(
        _ output: AVCapturePhotoOutput,
        didFinishCaptureFor resolvedSettings: AVCaptureResolvedPhotoSettings,
        error: Error?
    ) {
        finish(resolvedSettings.uniqueID, with: nil)
    }

    /// Resumes the waiting capture once; later calls find nothing pending.
    private func finish(_ capture: Int64, with data: Data?) {
        queue.async {
            guard let continuation = self.pending.removeValue(forKey: capture) else { return }
            if let data {
                continuation.resume(returning: data)
            } else {
                continuation.resume(throwing: CaptureError())
            }
        }
    }
}
