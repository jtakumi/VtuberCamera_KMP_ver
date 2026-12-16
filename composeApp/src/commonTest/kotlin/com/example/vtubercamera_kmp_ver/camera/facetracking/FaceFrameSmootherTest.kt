package com.example.vtubercamera_kmp_ver.camera.facetracking

import com.example.vtubercamera_kmp_ver.camera.NormalizedFaceFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class FaceFrameSmootherTest {

    @Test
    fun smooth_withoutPreviousFrame_returnsCurrentFrameAsIs() {
        val current = frame(headYawDegrees = 20f, leftEyeBlink = 0.5f)

        val smoothed = FaceFrameSmoother.smooth(previousFrame = null, currentFrame = current)

        assertSame(current, smoothed)
    }

    @Test
    fun smooth_headRotationAndSmile_moveTowardCurrentByFixedRatio() {
        val previous = frame()
        val current = frame(
            headYawDegrees = 10f,
            headPitchDegrees = 10f,
            headRollDegrees = 10f,
            mouthSmile = 1f,
        )

        val smoothed = FaceFrameSmoother.smooth(previousFrame = previous, currentFrame = current)

        assertEquals(expected = 4.5f, actual = smoothed.headYawDegrees, absoluteTolerance = TOLERANCE)
        assertEquals(expected = 4.5f, actual = smoothed.headPitchDegrees, absoluteTolerance = TOLERANCE)
        assertEquals(expected = 4f, actual = smoothed.headRollDegrees, absoluteTolerance = TOLERANCE)
        assertEquals(expected = 0.35f, actual = smoothed.mouthSmile, absoluteTolerance = TOLERANCE)
    }

    @Test
    fun smooth_blinkAboveHighThreshold_snapsClosedAndFollowsQuickly() {
        val previous = frame(leftEyeBlink = 0f)
        val current = frame(leftEyeBlink = 0.7f)

        val smoothed = FaceFrameSmoother.smooth(previousFrame = previous, currentFrame = current)

        // 0.7 は 1 へ寄せたうえで、閉じる方向の係数 0.55 で追従する。
        assertEquals(expected = 0.55f, actual = smoothed.leftEyeBlink, absoluteTolerance = TOLERANCE)
    }

    @Test
    fun smooth_blinkBelowLowThreshold_snapsOpenAndFollowsSlowly() {
        val previous = frame(rightEyeBlink = 1f)
        val current = frame(rightEyeBlink = 0.3f)

        val smoothed = FaceFrameSmoother.smooth(previousFrame = previous, currentFrame = current)

        // 0.3 は 0 へ寄せたうえで、開く方向の係数 0.28 で追従する。
        assertEquals(expected = 0.72f, actual = smoothed.rightEyeBlink, absoluteTolerance = TOLERANCE)
    }

    @Test
    fun smooth_jaw_opensFasterThanItCloses() {
        val opening = FaceFrameSmoother.smooth(
            previousFrame = frame(jawOpen = 0f),
            currentFrame = frame(jawOpen = 1f),
        )
        val closing = FaceFrameSmoother.smooth(
            previousFrame = frame(jawOpen = 1f),
            currentFrame = frame(jawOpen = 0f),
        )

        assertEquals(expected = 0.58f, actual = opening.jawOpen, absoluteTolerance = TOLERANCE)
        assertEquals(expected = 0.76f, actual = closing.jawOpen, absoluteTolerance = TOLERANCE)
    }

    @Test
    fun smooth_keepsUnsmoothedValuesFromCurrentFrame() {
        val previous = frame(timestampMillis = 1L, trackingConfidence = 0.2f, headTranslationX = -1f)
        val current = frame(timestampMillis = 2L, trackingConfidence = 0.9f, headTranslationX = 0.5f)

        val smoothed = FaceFrameSmoother.smooth(previousFrame = previous, currentFrame = current)

        assertEquals(expected = 2L, actual = smoothed.timestampMillis)
        assertEquals(expected = 0.9f, actual = smoothed.trackingConfidence)
        assertEquals(expected = 0.5f, actual = smoothed.headTranslationX)
    }

    private fun frame(
        timestampMillis: Long = 0L,
        trackingConfidence: Float = 1f,
        headYawDegrees: Float = 0f,
        headPitchDegrees: Float = 0f,
        headRollDegrees: Float = 0f,
        headTranslationX: Float = 0f,
        leftEyeBlink: Float = 0f,
        rightEyeBlink: Float = 0f,
        jawOpen: Float = 0f,
        mouthSmile: Float = 0f,
    ) = NormalizedFaceFrame(
        timestampMillis = timestampMillis,
        trackingConfidence = trackingConfidence,
        headYawDegrees = headYawDegrees,
        headPitchDegrees = headPitchDegrees,
        headRollDegrees = headRollDegrees,
        headTranslationX = headTranslationX,
        leftEyeBlink = leftEyeBlink,
        rightEyeBlink = rightEyeBlink,
        jawOpen = jawOpen,
        mouthSmile = mouthSmile,
    )

    private companion object {
        const val TOLERANCE = 0.0001f
    }
}
