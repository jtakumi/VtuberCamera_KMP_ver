package com.example.vtubercamera_kmp_ver.camera

import androidx.camera.core.ImageCapture
import com.example.vtubercamera_kmp_ver.camera.photo.PhotoCaptureBackground
import com.example.vtubercamera_kmp_ver.camera.settings.StoredMedia
import com.example.vtubercamera_kmp_ver.camera.video.RecordingBgm
import com.example.vtubercamera_kmp_ver.camera.video.VideoRecordingAudioOptions
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidCameraRepositoryTest {
    @Test
    fun startPreview_fallsBackToAvailableLensWhenRequestedLensIsMissing() = runTest {
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Front))

        val result = repository.startPreview(CameraLensFacing.Back)

        assertEquals(CameraLensFacing.Front, result.getOrNull())
        assertEquals(PreviewState.Preparing, repository.observePreviewState().first())
    }

    @Test
    fun resolveInitialLens_fallsBackToAvailableLensWhenPreferredLensIsMissing() = runTest {
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Front))

        val result = repository.resolveInitialLens(CameraLensFacing.Back)

        assertEquals(CameraLensFacing.Front, result.getOrNull())
    }

    @Test
    fun resolveInitialLens_returnsCameraUnavailableWhenNoLensIsAvailable() = runTest {
        val repository = createRepository(availableLens = emptySet())

        val result = repository.resolveInitialLens(CameraLensFacing.Back)

        val exception = assertIs<CameraRepositoryException>(result.exceptionOrNull())
        assertEquals(CameraError.CameraUnavailable, exception.error)
    }

    @Test
    fun capturePhoto_returnsPhotoCaptureFailedWhenImageCaptureIsNotReady() = runTest {
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))

        val result = repository.capturePhoto(PhotoCaptureBackground())

        val exception = assertIs<CameraRepositoryException>(result.exceptionOrNull())
        assertEquals(CameraError.PhotoCaptureFailed, exception.error)
        assertEquals(
            PhotoCaptureState.Failed(CameraError.PhotoCaptureFailed),
            repository.observePhotoCaptureState().first(),
        )
    }

    @Test
    fun capturePhoto_whenCameraNeverReturnsResult_failsAfterTimeout() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val output = TrackedPhotoOutput()
            val repository = createRepository(
                availableLens = setOf(CameraLensFacing.Back),
                photoOutputFactory = output::create,
            )
            // カメラを他のアプリやシステムに止められた状態を再現し、撮影の結果を返さない。
            var pendingResult: ((Throwable?) -> Unit)? = null
            repository.onPlatformStillCaptureReady { _, onResult -> pendingResult = onResult }

            val result = async { repository.capturePhoto(PhotoCaptureBackground()) }
            advanceTimeBy(PHOTO_CAPTURE_TIMEOUT - 1.milliseconds)
            runCurrent()

            assertTrue(result.isActive)
            assertEquals(PhotoCaptureState.Capturing, repository.observePhotoCaptureState().first())

            advanceTimeBy(2.milliseconds)
            runCurrent()

            // 上限を過ぎたら失敗で終わり、撮影中のまま固まらない。
            val exception = assertIs<CameraRepositoryException>(result.await().exceptionOrNull())
            assertEquals(CameraError.PhotoCaptureFailed, exception.error)
            assertEquals(
                PhotoCaptureState.Failed(CameraError.PhotoCaptureFailed),
                repository.observePhotoCaptureState().first(),
            )
            assertTrue(output.discardCount >= 1)

            // 待つのをやめた後に保存が届いても、一時ファイルを残さず、状態も変えない。
            val discardCountBeforeLateResult = output.discardCount
            pendingResult?.invoke(null)
            assertEquals(discardCountBeforeLateResult + 1, output.discardCount)
            assertEquals(
                PhotoCaptureState.Failed(CameraError.PhotoCaptureFailed),
                repository.observePhotoCaptureState().first(),
            )
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun capturePhoto_whenCameraReportsError_failsAndDiscardsOutput() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val output = TrackedPhotoOutput()
            val repository = createRepository(
                availableLens = setOf(CameraLensFacing.Back),
                photoOutputFactory = output::create,
            )
            repository.onPlatformStillCaptureReady { _, onResult ->
                onResult(IllegalStateException("camera closed"))
            }

            val result = repository.capturePhoto(PhotoCaptureBackground())

            val exception = assertIs<CameraRepositoryException>(result.exceptionOrNull())
            assertEquals(CameraError.PhotoCaptureFailed, exception.error)
            assertEquals(
                PhotoCaptureState.Failed(CameraError.PhotoCaptureFailed),
                repository.observePhotoCaptureState().first(),
            )
            assertTrue(output.discardCount >= 1)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun startVideoRecording_returnsVideoRecordFailedWhenRecorderIsNotReady() = runTest {
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))

        val result = repository.startVideoRecording(VideoRecordingAudioOptions())

        val exception = assertIs<CameraRepositoryException>(result.exceptionOrNull())
        assertEquals(CameraError.VideoRecordFailed, exception.error)
        assertEquals(
            VideoRecordingState.Failed(CameraError.VideoRecordFailed),
            repository.observeVideoRecordingState().first(),
        )
    }

    @Test
    fun startVideoRecording_publishesRecordingAndRejectsSecondStart() = runTest {
        val recorder = FakeVideoRecorder()
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))
        repository.onPlatformVideoRecorderReady(recorder)

        val first = repository.startVideoRecording(VideoRecordingAudioOptions())
        val second = repository.startVideoRecording(VideoRecordingAudioOptions())

        assertTrue(first.isSuccess)
        assertTrue(second.isFailure)
        assertEquals(1, recorder.startCount)
        assertEquals(VideoRecordingState.Recording, repository.observeVideoRecordingState().first())
    }

    @Test
    fun startVideoRecording_passesAudioOptionsToTheRecorder() = runTest {
        val recorder = FakeVideoRecorder()
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))
        repository.onPlatformVideoRecorderReady(recorder)
        val options = VideoRecordingAudioOptions(
            bgm = RecordingBgm(StoredMedia("bgm-1.mp3", "song.mp3"), volume = 0.5f, startPositionMs = 0L),
            isNoiseSuppressionEnabled = true,
        )

        repository.startVideoRecording(options)

        assertEquals(options, recorder.lastAudioOptions)
    }

    @Test
    fun startVideoRecording_returnsVideoRecordFailedWhenRecorderThrows() = runTest {
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))
        repository.onPlatformVideoRecorderReady(
            AndroidVideoRecorder { _, _ -> throw IllegalStateException("window is not laid out") },
        )

        val result = repository.startVideoRecording(VideoRecordingAudioOptions())

        val exception = assertIs<CameraRepositoryException>(result.exceptionOrNull())
        assertEquals(CameraError.VideoRecordFailed, exception.error)
        assertEquals(
            VideoRecordingState.Failed(CameraError.VideoRecordFailed),
            repository.observeVideoRecordingState().first(),
        )
    }

    @Test
    fun stopVideoRecording_withoutActiveRecording_failsWithoutChangingState() = runTest {
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))

        val result = repository.stopVideoRecording()

        assertTrue(result.isFailure)
        assertEquals(VideoRecordingState.Idle, repository.observeVideoRecordingState().first())
    }

    @Test
    fun stopVideoRecording_waitsForGallerySaveAndPublishesSucceededUri() = runTest {
        val recorder = FakeVideoRecorder()
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))
        repository.onPlatformVideoRecorderReady(recorder)
        repository.startVideoRecording(VideoRecordingAudioOptions())

        val stopResult = async { repository.stopVideoRecording() }
        advanceUntilIdle()

        assertEquals(1, recorder.stopCount)
        assertEquals(VideoRecordingState.Finalizing, repository.observeVideoRecordingState().first())
        assertTrue(stopResult.isActive)

        recorder.finalize(uri = "content://media/external/video/media/7", error = null)
        advanceUntilIdle()

        assertEquals("content://media/external/video/media/7", stopResult.await().getOrNull())
        assertEquals(
            VideoRecordingState.Succeeded("content://media/external/video/media/7"),
            repository.observeVideoRecordingState().first(),
        )
    }

    @Test
    fun stopVideoRecording_whenSaveFails_publishesFailed() = runTest {
        val recorder = FakeVideoRecorder()
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))
        repository.onPlatformVideoRecorderReady(recorder)
        repository.startVideoRecording(VideoRecordingAudioOptions())

        val stopResult = async { repository.stopVideoRecording() }
        advanceUntilIdle()
        recorder.finalize(uri = null, error = IllegalStateException("no valid data"))
        advanceUntilIdle()

        val exception = assertIs<CameraRepositoryException>(stopResult.await().exceptionOrNull())
        assertEquals(CameraError.VideoRecordFailed, exception.error)
        assertEquals(
            VideoRecordingState.Failed(CameraError.VideoRecordFailed),
            repository.observeVideoRecordingState().first(),
        )
    }

    @Test
    fun stopVideoRecording_whenRecorderStopThrows_publishesFailed() = runTest {
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))
        repository.onPlatformVideoRecorderReady(
            AndroidVideoRecorder { _, _ ->
                AndroidVideoRecording { throw IllegalStateException("stop failed") }
            },
        )
        repository.startVideoRecording(VideoRecordingAudioOptions())

        val result = repository.stopVideoRecording()

        val exception = assertIs<CameraRepositoryException>(result.exceptionOrNull())
        assertEquals(CameraError.VideoRecordFailed, exception.error)
        assertEquals(
            VideoRecordingState.Failed(CameraError.VideoRecordFailed),
            repository.observeVideoRecordingState().first(),
        )
    }

    @Test
    fun startVideoRecording_afterRecorderEndsOnItsOwn_allowsNextRecording() = runTest {
        val recorder = FakeVideoRecorder()
        val repository = createRepository(availableLens = setOf(CameraLensFacing.Back))
        repository.onPlatformVideoRecorderReady(recorder)
        repository.startVideoRecording(VideoRecordingAudioOptions())
        // 停止要求なしに録画側から終了（ウィンドウの破棄など）しても、次の録画を始められる状態へ戻る。
        recorder.finalize(uri = null, error = IllegalStateException("window destroyed"))

        val result = repository.startVideoRecording(VideoRecordingAudioOptions())

        assertTrue(result.isSuccess)
        assertEquals(2, recorder.startCount)
        assertEquals(VideoRecordingState.Recording, repository.observeVideoRecordingState().first())
    }

    @Test
    fun onPlatformPreviewStarted_ignoresStaleCallbackWhilePreviewIsPending() = runTest {
        val repository = createRepository(
            availableLens = setOf(CameraLensFacing.Back, CameraLensFacing.Front),
        )

        repository.startPreview(CameraLensFacing.Front)

        repository.onPlatformPreviewStarted(CameraLensFacing.Back)
        assertEquals(PreviewState.Preparing, repository.observePreviewState().first())

        repository.onPlatformPreviewStarted(CameraLensFacing.Front)
        assertEquals(PreviewState.Showing, repository.observePreviewState().first())
    }

    @Test
    fun onPlatformPreviewError_ignoresStaleCallbackWhilePreviewIsPending() = runTest {
        val repository = createRepository(
            availableLens = setOf(CameraLensFacing.Back, CameraLensFacing.Front),
        )

        repository.startPreview(CameraLensFacing.Front)

        repository.onPlatformPreviewError(CameraLensFacing.Back, CameraError.CameraUnavailable)
        assertEquals(PreviewState.Preparing, repository.observePreviewState().first())

        repository.onPlatformPreviewError(CameraLensFacing.Front, CameraError.CameraUnavailable)
        assertEquals(
            PreviewState.Error(CameraError.CameraUnavailable),
            repository.observePreviewState().first(),
        )
    }

    private fun createRepository(
        availableLens: Set<CameraLensFacing>,
        photoOutputFactory: () -> PhotoCaptureOutput = ::createTempFilePhotoOutput,
    ): AndroidCameraRepository {
        return AndroidCameraRepository(
            cameraAvailabilityProvider = {
                FakeCameraLensAvailability(availableLens)
            },
            photoOutputFactory = photoOutputFactory,
        )
    }

    // 撮影の保存先を一時ファイルで作り、片付けられた回数を数える。
    private class TrackedPhotoOutput {
        var discardCount = 0
            private set

        fun create(): PhotoCaptureOutput {
            val file = File.createTempFile("android-camera-repository-test-", ".jpg")
            return PhotoCaptureOutput(
                options = ImageCapture.OutputFileOptions.Builder(file).build(),
                file = file,
                discard = {
                    discardCount += 1
                    file.delete()
                },
            )
        }
    }

    // MediaRecorder を使わずに録画の開始 / 停止 / 保存完了を再現する recorder。
    private class FakeVideoRecorder : AndroidVideoRecorder {
        var startCount = 0
            private set
        var stopCount = 0
            private set
        var lastAudioOptions: VideoRecordingAudioOptions? = null
            private set
        private var onFinalized: ((uri: String?, error: Throwable?) -> Unit)? = null

        override fun startRecording(
            audioOptions: VideoRecordingAudioOptions,
            onFinalized: (uri: String?, error: Throwable?) -> Unit,
        ): AndroidVideoRecording {
            startCount += 1
            lastAudioOptions = audioOptions
            this.onFinalized = onFinalized
            return AndroidVideoRecording { stopCount += 1 }
        }

        fun finalize(uri: String?, error: Throwable?) {
            onFinalized?.invoke(uri, error)
        }
    }

    private class FakeCameraLensAvailability(
        private val availableLens: Set<CameraLensFacing>,
    ) : CameraLensAvailability {
        override fun hasCamera(lensFacing: CameraLensFacing): Boolean {
            return lensFacing in availableLens
        }
    }
}
