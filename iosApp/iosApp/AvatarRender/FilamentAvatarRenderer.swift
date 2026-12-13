import CoreGraphics
import UIKit

@MainActor
final class FilamentAvatarRenderer {
    private static let previewBackgroundAlpha: CGFloat = 0.82
    private static let previewCornerRadius: CGFloat = 28
    private static let previewSubtitleSeparator = " • "
    private static let defaultAvatarScale: Float = 1
    private static let minimumAvatarScale: Float = 0.5
    private static let maximumAvatarScale: Float = 3
    private static let maximumAvatarOffset: Float = 0.5

    private let previewBackgroundView = UIView()
    private let previewImageView = UIImageView()
    private let titleLabel = UILabel()
    private let subtitleLabel = UILabel()
    private let bridge: VTCFilamentRendererBridge
    private var currentAssetIdentity: IOSAvatarAssetIdentity?
    private var isStaticPreviewVisible = false
    /// Tracked separately from the bridge's own copy because `IOSAvatarRenderBridge` reuses a
    /// single render-state object per notification, so holding onto it would alias live data.
    private var latestAvatarScale = FilamentAvatarRenderer.defaultAvatarScale
    private var latestAvatarOffset = CGPoint.zero
    private(set) var isPaused = true

    /// Set to `true` only when the underlying renderer needs a continuous draw loop.
    /// Static UIKit preview content should stay visible without enabling `CADisplayLink`.
    var needsDisplayLink = false {
        didSet {
            guard needsDisplayLink != oldValue else { return }
            onRenderingRequirementsChanged?()
        }
    }

    /// Called automatically whenever `needsDisplayLink` changes value.
    /// `FilamentLifecycleCoordinator` sets this during `attach(renderer:)`.
    var onRenderingRequirementsChanged: (@MainActor () -> Void)?

    init(bridge: VTCFilamentRendererBridge = VTCFilamentRendererBridge()) {
        self.bridge = bridge
        configureRenderView()
        configureStaticPreview()
    }

    var renderView: UIView {
        bridge.renderView
    }

    func resize(to bounds: CGRect, contentScale: CGFloat) {
        bridge.resize(toBounds: bounds, contentScale: contentScale)
    }

    func setPaused(_ paused: Bool) {
        isPaused = paused
    }

    func drawFrameIfNeeded() {
        guard !isPaused else { return }
        bridge.drawIfNeeded()
    }

    func captureAvatarImage(_ onComplete: @escaping (UIImage?) -> Void) {
        bridge.captureAvatarImage(completion: onComplete)
    }

    /// Loads the selected avatar into Filament, falling back to the static metadata preview when
    /// the SDK is unavailable or the asset cannot be rendered.
    func applySelectedAvatar(_ payload: IOSVrmAssetPayload) {
        let isAlreadyShowingSelectedAvatar = currentAssetIdentity == payload.identity &&
            (isStaticPreviewVisible || bridge.isAvatarLoaded)
        guard !isAlreadyShowingSelectedAvatar else { return }

        currentAssetIdentity = payload.identity

        guard bridge.isRenderingAvailable else {
            showStaticPreview(payload)
            return
        }

        do {
            try bridge.loadAvatar(
                with: payload.assetData,
                humanoidBones: payload.rig.humanoidBones,
                isVrm0: payload.rig.specVersion == .vrm0
            )
            applyExpressionBindings(for: payload.rig)
            hideStaticPreview()
            needsDisplayLink = true
        } catch {
            NSLog("Failed to load avatar into Filament: %@", String(describing: error))
            bridge.clearAvatar()
            showStaticPreview(payload)
        }
    }

    /// Removes the rendered avatar and any static preview standing in for it.
    func clearAvatar() {
        currentAssetIdentity = nil
        needsDisplayLink = false
        bridge.clearAvatar()
        hideStaticPreview()
    }

    /// Forwards the latest tracking state to the renderer. While the static preview stands in for a
    /// rendered avatar, the pinch-driven scale and drag-driven offset are applied to that preview instead.
    func updateAvatarState(_ state: VTCAvatarRenderState) {
        latestAvatarScale = state.avatarScale
        latestAvatarOffset = CGPoint(x: CGFloat(state.avatarOffsetX), y: CGFloat(state.avatarOffsetY))
        bridge.updateAvatarState(state)
        if isStaticPreviewVisible {
            applyAvatarTransformToStaticPreview()
        }
    }

    /// UIKit interop is composited above sibling Compose layers, so solid backgrounds must be
    /// cleared directly by Filament instead of relying on the Compose box beneath this view.
    func updateBackgroundMode(_ mode: IOSAvatarBackgroundMode) {
        let background = mode.clearColor
        bridge.setClearColor(
            red: background.red,
            green: background.green,
            blue: background.blue,
            alpha: background.alpha
        )
        previewBackgroundView.backgroundColor = background.uiColor
    }

    /// Resolves the VRM expression presets onto the loaded asset's morph targets. An avatar with no
    /// resolvable expressions still renders and still follows head tracking.
    private func applyExpressionBindings(for rig: IOSVrmRuntimeRig) {
        guard !rig.nodeNames.isEmpty, !rig.expressions.isEmpty else {
            bridge.setExpressionBindings([])
            return
        }

        let entityIds = bridge.entityIds(forNodeNames: rig.nodeNames).map(\.intValue)
        let resolvedBindings = VrmMorphBindingResolver.resolve(
            specVersion: rig.specVersion,
            expressions: rig.expressions,
            entityIndices: entityIds
        )

        bridge.setExpressionBindings(
            resolvedBindings.map { binding in
                VTCVrmExpressionBinding(
                    channel: binding.expressionId.bridgeChannel,
                    morphBinds: binding.morphBinds.map { morphBind in
                        VTCVrmMorphBind(
                            entityId: morphBind.entityIndex,
                            morphTargetIndex: morphBind.morphTargetIndex,
                            weight: morphBind.weight
                        )
                    }
                )
            }
        )
    }

    private func showStaticPreview(_ payload: IOSVrmAssetPayload) {
        needsDisplayLink = false
        isStaticPreviewVisible = true
        previewBackgroundView.isHidden = false
        previewImageView.image = payload.preview.thumbnail
        previewImageView.isHidden = payload.preview.thumbnail == nil
        titleLabel.text = payload.preview.avatarName

        let subtitleParts = [
            payload.preview.authorName,
            payload.preview.vrmVersion,
        ].compactMap { $0 }
        subtitleLabel.text = subtitleParts.isEmpty
            ? payload.preview.fileName
            : subtitleParts.joined(separator: Self.previewSubtitleSeparator)
        applyAvatarTransformToStaticPreview()
    }

    private func hideStaticPreview() {
        isStaticPreviewVisible = false
        previewBackgroundView.isHidden = true
        previewBackgroundView.transform = .identity
        previewImageView.image = nil
        previewImageView.isHidden = true
        titleLabel.text = nil
        subtitleLabel.text = nil
    }

    /// Applies the pinch-driven avatar scale and drag-driven offset to the static preview, clamping
    /// unusable values so a malformed scale or offset cannot collapse, explode or lose the preview.
    private func applyAvatarTransformToStaticPreview() {
        let requestedScale = latestAvatarScale.isNaN ? Self.defaultAvatarScale : latestAvatarScale
        let clampedScale = min(max(requestedScale, Self.minimumAvatarScale), Self.maximumAvatarScale)
        let previewScale = CGFloat(clampedScale)
        let bounds = bridge.renderView.bounds
        let translation = CGPoint(
            x: CGFloat(Self.sanitizedAvatarOffset(latestAvatarOffset.x)) * bounds.width,
            y: CGFloat(Self.sanitizedAvatarOffset(latestAvatarOffset.y)) * bounds.height
        )
        let transform = CGAffineTransform(translationX: translation.x, y: translation.y)
            .scaledBy(x: previewScale, y: previewScale)
        guard previewBackgroundView.transform != transform else { return }

        previewBackgroundView.transform = transform
    }

    private static func sanitizedAvatarOffset(_ offset: CGFloat) -> Float {
        let value = Float(offset)
        return value.isNaN ? 0 : min(max(value, -maximumAvatarOffset), maximumAvatarOffset)
    }

    private func configureRenderView() {
        let view = bridge.renderView
        view.backgroundColor = .clear
        view.isOpaque = false
    }

    private func configureStaticPreview() {
        let view = bridge.renderView

        previewBackgroundView.translatesAutoresizingMaskIntoConstraints = false
        previewBackgroundView.backgroundColor = UIColor.systemBackground.withAlphaComponent(Self.previewBackgroundAlpha)
        previewBackgroundView.layer.cornerRadius = Self.previewCornerRadius
        previewBackgroundView.layer.cornerCurve = .continuous
        previewBackgroundView.clipsToBounds = true
        previewBackgroundView.isHidden = true

        previewImageView.translatesAutoresizingMaskIntoConstraints = false
        previewImageView.contentMode = .scaleAspectFit
        previewImageView.clipsToBounds = true
        previewImageView.isHidden = true

        titleLabel.translatesAutoresizingMaskIntoConstraints = false
        titleLabel.font = .preferredFont(forTextStyle: .title2)
        titleLabel.adjustsFontForContentSizeCategory = true
        titleLabel.textAlignment = .center
        titleLabel.numberOfLines = 2

        subtitleLabel.translatesAutoresizingMaskIntoConstraints = false
        subtitleLabel.font = .preferredFont(forTextStyle: .subheadline)
        subtitleLabel.adjustsFontForContentSizeCategory = true
        subtitleLabel.textAlignment = .center
        subtitleLabel.numberOfLines = 2
        subtitleLabel.textColor = .secondaryLabel

        view.addSubview(previewBackgroundView)
        previewBackgroundView.addSubview(previewImageView)
        previewBackgroundView.addSubview(titleLabel)
        previewBackgroundView.addSubview(subtitleLabel)

        NSLayoutConstraint.activate([
            previewBackgroundView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            previewBackgroundView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            previewBackgroundView.topAnchor.constraint(equalTo: view.topAnchor),
            previewBackgroundView.bottomAnchor.constraint(equalTo: view.bottomAnchor),

            previewImageView.leadingAnchor.constraint(equalTo: previewBackgroundView.leadingAnchor, constant: 24),
            previewImageView.trailingAnchor.constraint(equalTo: previewBackgroundView.trailingAnchor, constant: -24),
            previewImageView.topAnchor.constraint(equalTo: previewBackgroundView.topAnchor, constant: 24),
            previewImageView.heightAnchor.constraint(equalTo: previewBackgroundView.heightAnchor, multiplier: 0.5),

            titleLabel.leadingAnchor.constraint(equalTo: previewBackgroundView.leadingAnchor, constant: 24),
            titleLabel.trailingAnchor.constraint(equalTo: previewBackgroundView.trailingAnchor, constant: -24),
            titleLabel.topAnchor.constraint(equalTo: previewImageView.bottomAnchor, constant: 16),

            subtitleLabel.leadingAnchor.constraint(equalTo: previewBackgroundView.leadingAnchor, constant: 24),
            subtitleLabel.trailingAnchor.constraint(equalTo: previewBackgroundView.trailingAnchor, constant: -24),
            subtitleLabel.topAnchor.constraint(equalTo: titleLabel.bottomAnchor, constant: 8),
            subtitleLabel.bottomAnchor.constraint(lessThanOrEqualTo: previewBackgroundView.bottomAnchor, constant: -24),
        ])
    }
}

extension FilamentAvatarRenderer: IOSAvatarRenderStateApplying {}

private extension IOSAvatarBackgroundMode {
    struct ClearColor {
        let red: Float
        let green: Float
        let blue: Float
        let alpha: Float

        var uiColor: UIColor {
            UIColor(
                red: CGFloat(red),
                green: CGFloat(green),
                blue: CGFloat(blue),
                alpha: CGFloat(alpha)
            )
        }
    }

    var clearColor: ClearColor {
        switch self {
        case .camera:
            ClearColor(red: 0, green: 0, blue: 0, alpha: 0)
        case .black:
            ClearColor(red: 0, green: 0, blue: 0, alpha: 1)
        case .white:
            ClearColor(red: 1, green: 1, blue: 1, alpha: 1)
        case .green:
            ClearColor(red: 0, green: 177.0 / 255.0, blue: 64.0 / 255.0, alpha: 1)
        case .blue:
            ClearColor(red: 0, green: 71.0 / 255.0, blue: 187.0 / 255.0, alpha: 1)
        }
    }
}
