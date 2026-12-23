import AVFoundation
import Combine

/// The camera as the screen needs it: start, stop, take a photo, light.
///
/// Published state changes on the main queue; the capture session is only
/// touched on its own queue, because starting it blocks.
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

    let session = AVCaptureSession()

    private let queue = DispatchQueue(label: "np.edu.mrs.swetsandhya.camera")
    private let output = AVCapturePhotoOutput()
    private var device: AVCaptureDevice?
    private var pending: CheckedContinuation<Data, Error>?

    /// Asks for permission if needed, then starts the preview. Safe to call
    /// again whenever the app becomes active.
    func start() async {
        guard await AVCaptureDevice.requestAccess(for: .video) else {
            publish { $0.status = .unavailable(.permission) }
            return
        }
        queue.async { self.configureAndRun() }
    }

    func stop() {
        queue.async {
            if self.session.isRunning { self.session.stopRunning() }
        }
        // Stopping the session turns the light off.
        publish { $0.isTorchOn = false }
    }

    func takePhoto() async throws -> Data {
        try await withCheckedThrowingContinuation { continuation in
            queue.async {
                guard self.session.isRunning, self.pending == nil else {
                    continuation.resume(throwing: CaptureError())
                    return
                }
                self.pending = continuation
                let settings = AVCapturePhotoSettings(
                    format: [AVVideoCodecKey: AVVideoCodecType.jpeg]
                )
                self.output.capturePhoto(with: settings, delegate: self)
            }
        }
    }

    func toggleTorch() {
        queue.async {
            guard let device = self.device, device.hasTorch else { return }
            do {
                try device.lockForConfiguration()
                defer { device.unlockForConfiguration() }
                let turnOn = device.torchMode != .on
                if turnOn {
                    try device.setTorchModeOn(level: AVCaptureDevice.maxAvailableTorchLevel)
                } else {
                    device.torchMode = .off
                }
                self.publish { $0.isTorchOn = turnOn }
            } catch {
                self.publish { $0.isTorchOn = false }
            }
        }
    }

    private func configureAndRun() {
        if device == nil {
            guard let camera = AVCaptureDevice.default(
                .builtInWideAngleCamera, for: .video, position: .back
            ) ?? AVCaptureDevice.default(for: .video) else {
                publish { $0.status = .unavailable(.missing) }
                return
            }
            guard configure(with: camera) else {
                publish { $0.status = .unavailable(.failed) }
                return
            }
            device = camera
        }

        if !session.isRunning { session.startRunning() }
        let hasTorch = device?.hasTorch ?? false
        publish {
            $0.hasTorch = hasTorch
            $0.status = .ready
        }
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
        finish(with: data)
    }

    /// Also called when capture fails before there is a photo to process.
    func photoOutput(
        _ output: AVCapturePhotoOutput,
        didFinishCaptureFor resolvedSettings: AVCaptureResolvedPhotoSettings,
        error: Error?
    ) {
        finish(with: nil)
    }

    /// Resumes the waiting capture once; later calls find nothing pending.
    private func finish(with data: Data?) {
        queue.async {
            guard let continuation = self.pending else { return }
            self.pending = nil
            if let data {
                continuation.resume(returning: data)
            } else {
                continuation.resume(throwing: CaptureError())
            }
        }
    }
}
