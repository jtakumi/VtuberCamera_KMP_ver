@file:OptIn(
    kotlinx.cinterop.BetaInteropApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package com.example.vtubercamera_kmp_ver.camera

import com.example.vtubercamera_kmp_ver.camera.facetracking.FaceFrameSmoother
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlinx.cinterop.CValue
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.get
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import platform.darwin.simd_float4x4

internal const val IOS_LIMITED_TRACKING_CONFIDENCE: Float = 0.65f
internal const val IOS_FACE_FRAME_DISPATCH_INTERVAL_SECONDS: Double = 1.0 / 30.0

internal enum class IOSFaceTrackingState {
    Normal,
    Limited,
    Unavailable,
}

internal data class IOSHeadPoseDegrees(
    val yawDegrees: Float,
    val pitchDegrees: Float,
    val rollDegrees: Float,
)

internal data class IOSFaceTrackingBlendShapeValues(
    val leftEyeBlink: Float,
    val rightEyeBlink: Float,
    val jawOpen: Float,
    val smileLeft: Float,
    val smileRight: Float,
)

internal class IOSFaceTrackingDelegateCore<FaceAnchor>(
    private val firstFaceAnchor: (List<*>) -> FaceAnchor?,
    private val convertFaceAnchor: (
        anchor: FaceAnchor,
        trackingConfidence: Float,
        previousFrame: NormalizedFaceFrame?,
    ) -> NormalizedFaceFrame?,
    private val currentTimeSeconds: () -> Double,
    private val onFaceTrackingFrameChanged: (NormalizedFaceFrame?) -> Unit,
) {
    private var previousFrame: NormalizedFaceFrame? = null
    private var lastDispatchedFaceFrameSeconds: Double? = null
    private var trackingConfidence: Float = 1f

    // 追加された face anchor を shared frame として通知する。
    fun didAddAnchors(anchors: List<*>) {
        publishFaceFrame(anchors)
    }

    // 更新された face anchor を shared frame として通知する。
    fun didUpdateAnchors(anchors: List<*>) {
        publishFaceFrame(anchors)
    }

    // face anchor が消えたときに tracking state を初期化する。
    fun didRemoveAnchors(anchors: List<*>) {
        if (firstFaceAnchor(anchors) != null) {
            clearTrackedFace()
            dispatchFaceFrame(null)
        }
    }

    // ARKit tracking 状態から shared 側の tracking confidence を更新する。
    fun didChangeTrackingState(state: IOSFaceTrackingState) {
        trackingConfidence = when (state) {
            IOSFaceTrackingState.Normal -> 1f
            IOSFaceTrackingState.Limited -> IOS_LIMITED_TRACKING_CONFIDENCE
            IOSFaceTrackingState.Unavailable -> 0f
        }
        if (trackingConfidence == 0f) {
            clearTrackedFace(resetTrackingConfidence = false)
            dispatchFaceFrame(null)
        }
    }

    // セッション失敗または中断に伴って tracking state を破棄する。
    fun didFailOrInterrupt() {
        clearTrackedFace()
        dispatchFaceFrame(null)
    }

    // 保持中の前回フレームと throttle 状態を破棄する。
    fun clearTrackedFace(resetTrackingConfidence: Boolean = true) {
        previousFrame = null
        lastDispatchedFaceFrameSeconds = null
        if (resetTrackingConfidence) {
            trackingConfidence = 1f
        }
    }

    // face anchor 群から先頭の顔を抜き出して shared frame へ変換する。
    private fun publishFaceFrame(anchors: List<*>) {
        val faceAnchor = firstFaceAnchor(anchors)
        val nextFrame = faceAnchor?.let { anchor ->
            convertFaceAnchor(
                anchor,
                trackingConfidence,
                previousFrame,
            )
        }
        previousFrame = nextFrame
        dispatchFaceFrame(nextFrame)
    }

    // 30fps を超える更新を抑えつつ frame を通知する。
    private fun dispatchFaceFrame(frame: NormalizedFaceFrame?) {
        if (frame == null) {
            lastDispatchedFaceFrameSeconds = null
        } else {
            val nowSeconds = currentTimeSeconds()
            val lastDispatchedSeconds = lastDispatchedFaceFrameSeconds
            if (
                lastDispatchedSeconds != null &&
                nowSeconds - lastDispatchedSeconds < IOS_FACE_FRAME_DISPATCH_INTERVAL_SECONDS
            ) {
                return
            }
            lastDispatchedFaceFrameSeconds = nowSeconds
        }
        onFaceTrackingFrameChanged(frame)
    }
}

// TrueDepth 対応時だけ ARKit face tracking の開始処理を実行する。
internal fun startIosFaceTrackingPreview(
    isSupported: Boolean,
    prepareTracking: () -> Unit,
    runSession: () -> Throwable?,
    onComplete: (resolvedLens: CameraLensFacing, error: Throwable?) -> Unit,
) {
    if (!isSupported) {
        onComplete(CameraLensFacing.Front, IllegalStateException("ARKit face tracking is unsupported"))
        return
    }

    prepareTracking()
    onComplete(CameraLensFacing.Front, runSession())
}

// ARKit face-tracking の生データを shared face-tracking frame へ変換する。
internal fun IOSHeadPoseDegrees.toNormalizedFaceFrame(
    timestampMillis: Long,
    trackingConfidence: Float,
    blendShapes: IOSFaceTrackingBlendShapeValues,
    previousFrame: NormalizedFaceFrame?,
): NormalizedFaceFrame {
    val clampedBlendShapes = blendShapes.clamped()
    val currentFrame = NormalizedFaceFrame(
        timestampMillis = timestampMillis,
        trackingConfidence = trackingConfidence,
        headYawDegrees = -yawDegrees,
        headPitchDegrees = pitchDegrees,
        headRollDegrees = -rollDegrees,
        leftEyeBlink = clampedBlendShapes.leftEyeBlink,
        rightEyeBlink = clampedBlendShapes.rightEyeBlink,
        jawOpen = clampedBlendShapes.jawOpen,
        mouthSmile = (clampedBlendShapes.smileLeft + clampedBlendShapes.smileRight) / 2f,
    )
    return FaceFrameSmoother.smooth(previousFrame = previousFrame, currentFrame = currentFrame)
}

// ARKit の transform 行列要素から head pose を度数へ変換する。
internal fun iosHeadPoseDegreesFromRotationMatrix(
    matrix02: Float,
    matrix10: Float,
    matrix11: Float,
    matrix12: Float,
    matrix22: Float,
): IOSHeadPoseDegrees {
    // Filament applies the head pose as Y (yaw) → X (pitch) → Z (roll). ARKit's
    // simd_float4x4 is column-major, so using the transposed elements here mixes pitch into
    // roll and makes a vertical head movement appear horizontal on the avatar.
    val pitchRadians = asin((-matrix12).coerceIn(-1f, 1f))
    val yawRadians = atan2(matrix02, matrix22)
    val rollRadians = atan2(matrix10, matrix11)
    return IOSHeadPoseDegrees(
        yawDegrees = yawRadians.toDegrees(),
        pitchDegrees = pitchRadians.toDegrees(),
        rollDegrees = rollRadians.toDegrees(),
    )
}

// ARKit の transform 行列から head pose を度数へ変換する。
internal fun CValue<simd_float4x4>.toHeadPoseDegrees(): IOSHeadPoseDegrees {
    return useContents {
        val values = columns.reinterpret<FloatVar>()
        iosHeadPoseDegreesFromRotationMatrix(
            matrix02 = values[8],
            matrix10 = values[1],
            matrix11 = values[5],
            matrix12 = values[9],
            matrix22 = values[10],
        )
    }
}

private fun IOSFaceTrackingBlendShapeValues.clamped(): IOSFaceTrackingBlendShapeValues {
    return copy(
        leftEyeBlink = leftEyeBlink.coerceIn(0f, 1f),
        rightEyeBlink = rightEyeBlink.coerceIn(0f, 1f),
        jawOpen = jawOpen.coerceIn(0f, 1f),
        smileLeft = smileLeft.coerceIn(0f, 1f),
        smileRight = smileRight.coerceIn(0f, 1f),
    )
}

// ラジアンを UI 表示向けの度数へ変換する。
private fun Float.toDegrees(): Float {
    return this * (180f / PI.toFloat())
}
