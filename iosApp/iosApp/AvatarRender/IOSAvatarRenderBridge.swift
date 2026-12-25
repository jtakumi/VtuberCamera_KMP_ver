import ComposeApp
import Foundation

@MainActor
protocol IOSAvatarRenderStateApplying: AnyObject {
    func applySelectedAvatar(_ payload: IOSVrmAssetPayload)
    func clearAvatar()
    func updateAvatarState(_ state: VTCAvatarRenderState)
    func updateBackgroundMode(_ mode: IOSAvatarBackgroundMode)
}

enum IOSAvatarBackgroundMode: String {
    case camera = "Camera"
    case black = "Black"
    case white = "White"
    case green = "Green"
    case blue = "Blue"
}

/// Receives the shared Compose avatar selection and render state through the typed
/// `AvatarRenderSink` and forwards them to one Filament renderer.
///
/// The Kotlin protocol carries no isolation, but the shared side only calls it from the main thread
/// during composition, so the conformance is `@preconcurrency`: Swift checks that contract at runtime.
@MainActor
final class IOSAvatarRenderBridge: NSObject, @preconcurrency AvatarRenderSink {
    /// Scale applied when the shared Compose state has not published a pinch-driven scale yet.
    nonisolated static let defaultAvatarScale: Float = 1

    private weak var renderer: IOSAvatarRenderStateApplying?
    private var isConnected = false
    private let reusableRenderState = VTCAvatarRenderState()

    init(renderer: IOSAvatarRenderStateApplying) {
        self.renderer = renderer
        super.init()
    }

    /// Starts receiving shared Compose avatar updates.
    func connect() {
        guard !isConnected else { return }
        IOSAvatarRenderSinks.shared.register(sink: self)
        isConnected = true
    }

    /// Stops receiving shared Compose avatar updates.
    func disconnect() {
        guard isConnected else { return }
        IOSAvatarRenderSinks.shared.unregister(sink: self)
        isConnected = false
    }

    /// Rebuilds the avatar when a new selected asset arrives from Compose.
    func applySelectedAvatar(selection: IOSAvatarSelectionPayload) {
        do {
            let payload = try IOSVrmAssetLoader.loadAsset(from: selection)
            renderer?.applySelectedAvatar(payload)
        } catch {
            NSLog("Failed to load selected avatar payload: %@", String(describing: error))
            renderer?.clearAvatar()
        }
    }

    /// Clears the avatar when the selection leaves composition.
    func clearAvatar() {
        renderer?.clearAvatar()
    }

    /// Reuses a single render-state object while applying the latest tracking frame.
    func updateRenderFrame(frame: IOSAvatarRenderFrame) {
        Self.applyRenderFrame(frame, to: reusableRenderState)
        renderer?.updateAvatarState(reusableRenderState)
    }

    /// Forwards a known background mode to the renderer and ignores unknown names.
    func updateBackgroundMode(modeName: String) {
        guard let mode = IOSAvatarBackgroundMode(rawValue: modeName) else {
            return
        }
        renderer?.updateBackgroundMode(mode)
    }

    /// Copies every channel of `frame` into `state`, which the renderer reads on the next draw.
    static func applyRenderFrame(_ frame: IOSAvatarRenderFrame, to state: VTCAvatarRenderState) {
        state.headYawDegrees = frame.headYawDegrees
        state.headPitchDegrees = frame.headPitchDegrees
        state.headRollDegrees = frame.headRollDegrees
        state.bodySwayDegrees = frame.bodySwayDegrees
        state.bodyLeanDegrees = frame.bodyLeanDegrees
        state.leftEyeBlink = frame.leftEyeBlink
        state.rightEyeBlink = frame.rightEyeBlink
        state.jawOpen = frame.jawOpen
        state.mouthSmile = frame.mouthSmile
        state.avatarScale = frame.avatarScale
        state.avatarOffsetX = frame.avatarOffsetX
        state.avatarOffsetY = frame.avatarOffsetY
        state.trackingConfidence = frame.trackingConfidence
        state.isTracking = frame.isTracking
    }
}
