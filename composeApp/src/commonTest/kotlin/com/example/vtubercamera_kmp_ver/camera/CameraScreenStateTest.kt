package com.example.vtubercamera_kmp_ver.camera

import com.example.vtubercamera_kmp_ver.camera.avatar.AvatarOffset
import com.example.vtubercamera_kmp_ver.camera.avatar.AvatarPositionUiState
import com.example.vtubercamera_kmp_ver.camera.avatar.AvatarScaleUiState
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundUiState
import com.example.vtubercamera_kmp_ver.camera.capturemode.CameraCaptureMode
import com.example.vtubercamera_kmp_ver.camera.capturemode.CameraCaptureModeUiState
import com.example.vtubercamera_kmp_ver.camera.gesture.PinchGestureTarget
import com.example.vtubercamera_kmp_ver.camera.uivisibility.CameraUiVisibilityUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CameraScreenStateTest {

    // 撮影・アバター・背景・UI 非表示の値が、画面の状態の対応する場所へそのまま入る。
    @Test
    fun toCameraScreenState_copiesEachSubState() {
        val uiState = CameraUiState(
            photoCapture = PhotoCaptureState.Capturing,
            captureMode = CameraCaptureModeUiState(mode = CameraCaptureMode.Video),
            videoRecording = VideoRecordingState.Finalizing,
            avatarScale = AvatarScaleUiState(currentAvatarScale = 1.6f),
            avatarPosition = AvatarPositionUiState(offset = AvatarOffset(x = 0.1f, y = -0.2f)),
            background = CameraBackgroundUiState(mode = CameraBackgroundMode.Blue),
            uiVisibility = CameraUiVisibilityUiState(isHidden = true),
        )

        val screenState = uiState.toCameraScreenState()

        assertEquals(
            CameraCaptureScreenState(
                photoCapture = PhotoCaptureState.Capturing,
                mode = CameraCaptureMode.Video,
                videoRecording = VideoRecordingState.Finalizing,
            ),
            screenState.capture,
        )
        assertEquals(1.6f, screenState.avatar.scale)
        assertEquals(AvatarOffset(x = 0.1f, y = -0.2f), screenState.avatar.offset)
        assertEquals(CameraBackgroundMode.Blue, screenState.backgroundMode)
        assertTrue(screenState.isUiHidden)
        assertEquals(uiState.session, screenState.session)
        assertEquals(uiState.permission, screenState.permission)
        assertEquals(uiState.zoom, screenState.zoom)
        assertEquals(uiState.settings, screenState.settings)
    }

    // アバター未選択のときは、ピンチの対象をカメラズームとして渡す。
    @Test
    fun toCameraScreenState_usesEffectivePinchTarget() {
        val uiState = CameraUiState(pinchTarget = PinchGestureTarget.AvatarScale)

        val screenState = uiState.toCameraScreenState()

        assertNull(screenState.avatar.selection)
        assertEquals(PinchGestureTarget.CameraZoom, screenState.avatar.pinchTarget)
    }
}
