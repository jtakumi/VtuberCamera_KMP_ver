package com.example.vtubercamera_kmp_ver.camera

import androidx.camera.core.CameraState

/**
 * CameraX が自分では開き直さないカメラの止まり方を見分け、アプリから開き直すまでの待ち時間を返す。開き直さないときは null。
 *
 * カメラを OS に止められた（[CameraState.ERROR_CAMERA_DISABLED]）ときや致命的なエラーのとき、CameraX はカメラを
 * CLOSED にしたまま開き直さない。止める理由が無くなってもプレビューは戻らず、撮影もできないままになるため、
 * use case を結び直して開き直す。使用中（[CameraState.ERROR_CAMERA_IN_USE] など）は CameraX が空きを待つが、
 * 空いた通知が来ないと待ち続けるため、同じ間隔で開き直しを試す。[CameraState.ERROR_STREAM_CONFIG] は構成の誤りで、
 * 結び直しても直らないため開き直さない。
 *
 * 待ち時間は [attempt]（続けて開き直した回数、0 から）に応じて 1 秒、2 秒、4 秒、8 秒と延ばし、8 秒で止める。
 */
internal fun cameraReopenDelayMillisOrNull(
    type: CameraState.Type,
    errorCode: Int?,
    attempt: Int,
): Long? {
    if (errorCode == null) return null
    val isReopenable = when (type) {
        CameraState.Type.CLOSED -> errorCode in CLOSED_REOPENABLE_ERRORS
        CameraState.Type.PENDING_OPEN -> errorCode in PENDING_REOPENABLE_ERRORS
        else -> false
    }
    if (!isReopenable) return null
    val shift = attempt.coerceIn(0, MAX_REOPEN_BACKOFF_SHIFT)
    return (BASE_REOPEN_DELAY_MILLIS shl shift).coerceAtMost(MAX_REOPEN_DELAY_MILLIS)
}

private val CLOSED_REOPENABLE_ERRORS = setOf(
    CameraState.ERROR_CAMERA_DISABLED,
    CameraState.ERROR_CAMERA_FATAL_ERROR,
    CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED,
)

private val PENDING_REOPENABLE_ERRORS = setOf(
    CameraState.ERROR_CAMERA_IN_USE,
    CameraState.ERROR_MAX_CAMERAS_IN_USE,
)

private const val BASE_REOPEN_DELAY_MILLIS = 1_000L
private const val MAX_REOPEN_BACKOFF_SHIFT = 3
private const val MAX_REOPEN_DELAY_MILLIS = 8_000L
