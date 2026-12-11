import AVFoundation
import ComposeApp

/// Supplies rotation tracking to the shared camera preview using `AVCaptureDevice.RotationCoordinator`.
///
/// The coordinator accounts for device orientation and for the display the preview is on, so it also
/// covers an iPhone Duo moving between its outer and inner displays.
final class SystemCameraRotationProvider: NSObject, CameraRotationProvider {
    func makeRotationController(
        device: AVCaptureDevice,
        previewLayer: AVCaptureVideoPreviewLayer
    ) -> any CameraRotationController {
        SystemCameraRotationController(device: device, previewLayer: previewLayer)
    }
}

private final class SystemCameraRotationController: NSObject, CameraRotationController {
    private let coordinator: AVCaptureDevice.RotationCoordinator
    private var observation: NSKeyValueObservation?

    init(device: AVCaptureDevice, previewLayer: AVCaptureVideoPreviewLayer) {
        coordinator = AVCaptureDevice.RotationCoordinator(device: device, previewLayer: previewLayer)
        super.init()
        // The layer is not Sendable, but the coordinator reports changes on the main queue, which is
        // the only place this closure touches it.
        nonisolated(unsafe) weak let observedLayer = previewLayer
        observation = coordinator.observe(
            \.videoRotationAngleForHorizonLevelPreview,
            options: [.initial, .new]
        ) { coordinator, _ in
            let angle = coordinator.videoRotationAngleForHorizonLevelPreview
            guard let connection = observedLayer?.connection,
                  connection.isVideoRotationAngleSupported(angle) else { return }
            connection.videoRotationAngle = angle
        }
    }

    func captureRotationAngle() -> Double {
        Double(coordinator.videoRotationAngleForHorizonLevelCapture)
    }

    func invalidate() {
        observation?.invalidate()
        observation = nil
    }
}
