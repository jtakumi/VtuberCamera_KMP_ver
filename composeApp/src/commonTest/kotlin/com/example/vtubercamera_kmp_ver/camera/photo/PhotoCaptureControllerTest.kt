package com.example.vtubercamera_kmp_ver.camera.photo

import com.example.vtubercamera_kmp_ver.camera.CameraError
import com.example.vtubercamera_kmp_ver.camera.CameraMessageType
import com.example.vtubercamera_kmp_ver.camera.PhotoCaptureState
import com.example.vtubercamera_kmp_ver.camera.background.CameraBackgroundMode
import com.example.vtubercamera_kmp_ver.camera.testing.FakeCameraRepository
import com.example.vtubercamera_kmp_ver.camera.toCameraMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

class PhotoCaptureControllerTest {
    @Test
    fun capturePhoto_publishesSucceededWithSavedUri() = runTest {
        val controller = PhotoCaptureController(FakeCameraRepository(), controllerScope())

        controller.capturePhoto(PhotoCaptureBackground())
        advanceUntilIdle()

        assertEquals(PhotoCaptureState.Succeeded("fake://photo.jpg"), controller.state.value)
    }

    // 渡した背景が、そのまま Repository の撮影処理へ届く。
    @Test
    fun capturePhoto_passesBackgroundToRepository() = runTest {
        val repository = FakeCameraRepository()
        val controller = PhotoCaptureController(repository, controllerScope())
        val background = PhotoCaptureBackground(mode = CameraBackgroundMode.Blue)

        controller.capturePhoto(background)
        advanceUntilIdle()

        assertEquals(listOf(background), repository.capturedPhotoBackgrounds)
    }

    @Test
    fun succeededState_staysSilent() {
        assertNull(PhotoCaptureState.Succeeded("fake://photo.jpg").toCameraMessage())
    }

    @Test
    fun failedState_announcesErrorAndIdleStaysSilent() {
        assertEquals(
            CameraMessageType.Error,
            PhotoCaptureState.Failed(CameraError.PhotoCaptureFailed).toCameraMessage()?.type,
        )
        assertNull(PhotoCaptureState.Idle.toCameraMessage())
        assertNull(PhotoCaptureState.Capturing.toCameraMessage())
    }

    @Test
    fun onOutcomeAcknowledged_resetsSucceededToIdle() = runTest {
        val controller = PhotoCaptureController(FakeCameraRepository(), controllerScope())
        controller.capturePhoto(PhotoCaptureBackground())
        advanceUntilIdle()

        controller.onOutcomeAcknowledged()

        assertEquals(PhotoCaptureState.Idle, controller.state.value)
    }

    @Test
    fun onOutcomeAcknowledged_keepsIdle() = runTest {
        val controller = PhotoCaptureController(FakeCameraRepository(), controllerScope())

        controller.onOutcomeAcknowledged()

        assertEquals(PhotoCaptureState.Idle, controller.state.value)
    }

    private fun TestScope.controllerScope(): CoroutineScope =
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
}
