package com.example.vtubercamera_kmp_ver.camera.facetracking

import com.example.vtubercamera_kmp_ver.camera.NormalizedFaceFrame

/**
 * Android (ML Kit) と iOS (ARKit) の顔トラッキング結果を同じ応答でならす平滑化処理。
 *
 * 両プラットフォームで同じ係数を使い、アバターの動きの速さがプラットフォームでずれないようにする。
 * 頭の回転と笑顔は一定の割合で前フレームへ寄せ、まばたきと口の開きは開く・閉じる方向で追従速度を変える。
 */
internal object FaceFrameSmoother {
    private const val HEAD_YAW_ALPHA = 0.45f
    private const val HEAD_PITCH_ALPHA = 0.45f
    private const val HEAD_ROLL_ALPHA = 0.4f
    private const val SMILE_ALPHA = 0.35f
    private const val BLINK_HIGH_THRESHOLD = 0.68f
    private const val BLINK_LOW_THRESHOLD = 0.32f
    private const val BLINK_CLOSING_ALPHA = 0.55f
    private const val BLINK_OPENING_ALPHA = 0.28f
    private const val JAW_OPENING_ALPHA = 0.58f
    private const val JAW_CLOSING_ALPHA = 0.24f

    /**
     * [previousFrame] を基準に [currentFrame] をならしたフレームを返す。
     *
     * [previousFrame] が無い（初回または追跡が途切れた直後の）ときは [currentFrame] をそのまま返す。
     * 頭の位置や信頼度など平滑化の対象外の値は [currentFrame] のものを使う。
     */
    fun smooth(
        previousFrame: NormalizedFaceFrame?,
        currentFrame: NormalizedFaceFrame,
    ): NormalizedFaceFrame {
        if (previousFrame == null) {
            return currentFrame
        }

        return currentFrame.copy(
            headYawDegrees = lerp(previousFrame.headYawDegrees, currentFrame.headYawDegrees, HEAD_YAW_ALPHA),
            headPitchDegrees = lerp(previousFrame.headPitchDegrees, currentFrame.headPitchDegrees, HEAD_PITCH_ALPHA),
            headRollDegrees = lerp(previousFrame.headRollDegrees, currentFrame.headRollDegrees, HEAD_ROLL_ALPHA),
            leftEyeBlink = smoothBlink(previousFrame.leftEyeBlink, currentFrame.leftEyeBlink),
            rightEyeBlink = smoothBlink(previousFrame.rightEyeBlink, currentFrame.rightEyeBlink),
            jawOpen = smoothJaw(previousFrame.jawOpen, currentFrame.jawOpen),
            mouthSmile = lerp(previousFrame.mouthSmile, currentFrame.mouthSmile, SMILE_ALPHA),
        )
    }

    // まばたきはしきい値で開閉へ寄せたうえで、閉じる方向をやや強めに追従させる。結果は 0〜1 に収める。
    private fun smoothBlink(previous: Float, current: Float): Float {
        val snapped = when {
            current >= BLINK_HIGH_THRESHOLD -> 1f
            current <= BLINK_LOW_THRESHOLD -> 0f
            else -> current
        }
        val alpha = if (snapped > previous) BLINK_CLOSING_ALPHA else BLINK_OPENING_ALPHA
        return lerp(previous, snapped, alpha).coerceIn(0f, 1f)
    }

    // 口の開きは開く方向を速く、閉じる方向をゆっくり追従させて違和感を抑える。結果は 0〜1 に収める。
    private fun smoothJaw(previous: Float, current: Float): Float {
        val alpha = if (current > previous) JAW_OPENING_ALPHA else JAW_CLOSING_ALPHA
        return lerp(previous, current, alpha).coerceIn(0f, 1f)
    }

    // start から end へ alpha の割合だけ近づけた値を返す。
    private fun lerp(start: Float, end: Float, alpha: Float): Float = start + (end - start) * alpha
}
