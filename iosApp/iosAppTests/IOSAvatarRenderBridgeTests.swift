import ComposeApp
import Foundation
import Testing
@testable import VtuberCamera

@MainActor
struct IOSAvatarRenderBridgeTests {
    @Test
    func applyRenderFrameCopiesEveryChannelToRenderState() {
        let state = VTCAvatarRenderState()

        IOSAvatarRenderBridge.applyRenderFrame(
            makeFrame(
                avatarScale: 1.4,
                avatarOffsetX: 0.1,
                avatarOffsetY: -0.2,
                headYawDegrees: 12.5,
                headPitchDegrees: -4.25,
                headRollDegrees: 7.75,
                bodySwayDegrees: 2,
                bodyLeanDegrees: -1,
                leftEyeBlink: 0.9,
                rightEyeBlink: 0.35,
                jawOpen: 0.62,
                mouthSmile: 0.48,
                trackingConfidence: 0.8,
                isTracking: true
            ),
            to: state
        )

        #expect(state.headYawDegrees == 12.5)
        #expect(state.headPitchDegrees == -4.25)
        #expect(state.headRollDegrees == 7.75)
        #expect(state.bodySwayDegrees == 2)
        #expect(state.bodyLeanDegrees == -1)
        #expect(state.leftEyeBlink == 0.9)
        #expect(state.rightEyeBlink == 0.35)
        #expect(state.jawOpen == 0.62)
        #expect(state.mouthSmile == 0.48)
        #expect(state.avatarScale == 1.4)
        #expect(state.avatarOffsetX == 0.1)
        #expect(state.avatarOffsetY == -0.2)
        #expect(state.trackingConfidence == 0.8)
        #expect(state.isTracking)
    }

    @Test
    func connectRegistersBridgeAndDisconnectRemovesIt() {
        let renderer = SpyRenderStateRenderer()
        let bridge = IOSAvatarRenderBridge(renderer: renderer)

        bridge.connect()
        #expect(IOSAvatarRenderSinks.shared.isRegistered(sink: bridge))

        bridge.disconnect()
        #expect(!IOSAvatarRenderSinks.shared.isRegistered(sink: bridge))
    }

    @Test
    func updateRenderFrameAndClearAvatarReachRenderer() {
        let renderer = SpyRenderStateRenderer()
        let bridge = IOSAvatarRenderBridge(renderer: renderer)

        bridge.updateRenderFrame(frame: makeFrame(avatarScale: 1.8, headYawDegrees: 14, jawOpen: 0.8))
        bridge.clearAvatar()

        let state = renderer.latestState
        #expect(state?.headYawDegrees == 14)
        #expect(state?.jawOpen == 0.8)
        #expect(state?.avatarScale == 1.8)
        #expect(state?.avatarOffsetX == 0)
        #expect(renderer.clearAvatarCallCount == 1)
    }

    @Test
    func updateBackgroundModeForwardsKnownModeAndIgnoresUnknownName() {
        let renderer = SpyRenderStateRenderer()
        let bridge = IOSAvatarRenderBridge(renderer: renderer)

        bridge.updateBackgroundMode(modeName: "Green")
        #expect(renderer.latestBackgroundMode == .green)

        bridge.updateBackgroundMode(modeName: "Purple")
        #expect(renderer.latestBackgroundMode == .green)
    }

    @Test
    func filamentRendererBridgeStoresLatestAvatarStateCopy() {
        let bridge = VTCFilamentRendererBridge()
        let state = VTCAvatarRenderState()
        state.headYawDegrees = 22
        state.headPitchDegrees = -6
        state.headRollDegrees = 3
        state.leftEyeBlink = 0.25
        state.rightEyeBlink = 0.5
        state.jawOpen = 0.75
        state.mouthSmile = 1
        state.avatarScale = 2.5
        state.avatarOffsetX = 0.2
        state.avatarOffsetY = -0.1

        bridge.updateAvatarState(state)
        state.headYawDegrees = 99
        state.jawOpen = 0
        state.avatarScale = 1
        state.avatarOffsetX = 0
        state.avatarOffsetY = 0

        #expect(bridge.latestAvatarState.headYawDegrees == 22)
        #expect(bridge.latestAvatarState.headPitchDegrees == -6)
        #expect(bridge.latestAvatarState.headRollDegrees == 3)
        #expect(bridge.latestAvatarState.leftEyeBlink == 0.25)
        #expect(bridge.latestAvatarState.rightEyeBlink == 0.5)
        #expect(bridge.latestAvatarState.jawOpen == 0.75)
        #expect(bridge.latestAvatarState.mouthSmile == 1)
        #expect(bridge.latestAvatarState.avatarScale == 2.5)
        #expect(bridge.latestAvatarState.avatarOffsetX == 0.2)
        #expect(bridge.latestAvatarState.avatarOffsetY == -0.1)
    }
}

/// Builds a render frame whose unspecified channels are neutral, so each test only names the
/// channels it checks.
private func makeFrame(
    avatarScale: Float = 1,
    avatarOffsetX: Float = 0,
    avatarOffsetY: Float = 0,
    headYawDegrees: Float = 0,
    headPitchDegrees: Float = 0,
    headRollDegrees: Float = 0,
    bodySwayDegrees: Float = 0,
    bodyLeanDegrees: Float = 0,
    leftEyeBlink: Float = 0,
    rightEyeBlink: Float = 0,
    jawOpen: Float = 0,
    mouthSmile: Float = 0,
    trackingConfidence: Float = 0,
    isTracking: Bool = false
) -> IOSAvatarRenderFrame {
    IOSAvatarRenderFrame(
        avatarScale: avatarScale,
        avatarOffsetX: avatarOffsetX,
        avatarOffsetY: avatarOffsetY,
        headYawDegrees: headYawDegrees,
        headPitchDegrees: headPitchDegrees,
        headRollDegrees: headRollDegrees,
        bodySwayDegrees: bodySwayDegrees,
        bodyLeanDegrees: bodyLeanDegrees,
        leftEyeBlink: leftEyeBlink,
        rightEyeBlink: rightEyeBlink,
        jawOpen: jawOpen,
        mouthSmile: mouthSmile,
        trackingConfidence: trackingConfidence,
        isTracking: isTracking
    )
}

@MainActor
private final class SpyRenderStateRenderer: IOSAvatarRenderStateApplying {
    private(set) var latestState: VTCAvatarRenderState?
    private(set) var clearAvatarCallCount = 0
    private(set) var latestBackgroundMode: IOSAvatarBackgroundMode?

    func applySelectedAvatar(_ payload: IOSVrmAssetPayload) {}

    func clearAvatar() {
        clearAvatarCallCount += 1
    }

    func updateAvatarState(_ state: VTCAvatarRenderState) {
        latestState = state
    }

    func updateBackgroundMode(_ mode: IOSAvatarBackgroundMode) {
        latestBackgroundMode = mode
    }
}
