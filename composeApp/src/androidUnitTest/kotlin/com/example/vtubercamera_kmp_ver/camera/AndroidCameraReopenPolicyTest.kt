package com.example.vtubercamera_kmp_ver.camera

import androidx.camera.core.CameraState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AndroidCameraReopenPolicyTest {
    @Test
    fun closedBecauseCameraWasDisabled_reopensAfterOneSecond() {
        // OS にカメラを止められると CameraX は CLOSED のまま開き直さないため、アプリから開き直す。
        val delay = cameraReopenDelayMillisOrNull(
            type = CameraState.Type.CLOSED,
            errorCode = CameraState.ERROR_CAMERA_DISABLED,
            attempt = 0,
        )

        assertEquals(1_000L, delay)
    }

    @Test
    fun closedWithFatalOrDoNotDisturbError_reopens() {
        listOf(CameraState.ERROR_CAMERA_FATAL_ERROR, CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED).forEach { code ->
            assertEquals(1_000L, cameraReopenDelayMillisOrNull(CameraState.Type.CLOSED, code, attempt = 0))
        }
    }

    @Test
    fun pendingOpenBecauseCameraIsInUse_reopens() {
        listOf(CameraState.ERROR_CAMERA_IN_USE, CameraState.ERROR_MAX_CAMERAS_IN_USE).forEach { code ->
            assertEquals(1_000L, cameraReopenDelayMillisOrNull(CameraState.Type.PENDING_OPEN, code, attempt = 0))
        }
    }

    @Test
    fun closedWithStreamConfigError_doesNotReopen() {
        // 構成の誤りは結び直しても直らない。
        assertNull(
            cameraReopenDelayMillisOrNull(CameraState.Type.CLOSED, CameraState.ERROR_STREAM_CONFIG, attempt = 0),
        )
    }

    @Test
    fun closedWithoutError_doesNotReopen() {
        // バックグラウンドへ回ったときなどの普通の CLOSED は、CameraX が lifecycle に合わせて開き直す。
        assertNull(cameraReopenDelayMillisOrNull(CameraState.Type.CLOSED, errorCode = null, attempt = 0))
    }

    @Test
    fun openOrOpeningStates_doNotReopen() {
        listOf(CameraState.Type.OPEN, CameraState.Type.OPENING, CameraState.Type.CLOSING).forEach { type ->
            assertNull(cameraReopenDelayMillisOrNull(type, CameraState.ERROR_CAMERA_DISABLED, attempt = 0))
        }
        // OPENING 中の回復可能なエラーは CameraX が自分で開き直す。
        assertNull(
            cameraReopenDelayMillisOrNull(
                CameraState.Type.OPENING,
                CameraState.ERROR_OTHER_RECOVERABLE_ERROR,
                attempt = 0,
            ),
        )
    }

    @Test
    fun repeatedReopens_backOffUpToEightSeconds() {
        val delays = (0..5).map { attempt ->
            cameraReopenDelayMillisOrNull(CameraState.Type.CLOSED, CameraState.ERROR_CAMERA_DISABLED, attempt)
        }

        assertEquals(listOf(1_000L, 2_000L, 4_000L, 8_000L, 8_000L, 8_000L), delays)
    }
}
