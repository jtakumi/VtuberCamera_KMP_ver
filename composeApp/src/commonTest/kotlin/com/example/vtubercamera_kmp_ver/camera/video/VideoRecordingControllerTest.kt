package com.example.vtubercamera_kmp_ver.camera.video

import com.example.vtubercamera_kmp_ver.camera.CameraError
import com.example.vtubercamera_kmp_ver.camera.CameraRepository
import com.example.vtubercamera_kmp_ver.camera.CameraRepositoryException
import com.example.vtubercamera_kmp_ver.camera.VideoRecordingState
import com.example.vtubercamera_kmp_ver.camera.testing.FakeCameraRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.milliseconds

class VideoRecordingControllerTest {
    @Test
    fun initialState_isIdle() = runTest {
        val controller = createController(FakeCameraRepository())

        assertEquals(VideoRecordingState.Idle, controller.state.value)
    }

    @Test
    fun onToggleRecording_whenIdle_startsRecording() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)

        controller.onToggleRecording()
        advanceRecordingWork()

        assertEquals(1, repository.startVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Recording, controller.state.value)
    }

    @Test
    fun onToggleRecording_whenIdle_publishesStartingBeforeRecordingBegins() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)

        controller.onToggleRecording()

        // 録画は操作 UI が消えるのを待ってから始まるため、直後はまだ開始準備中。
        assertEquals(VideoRecordingState.Starting, controller.state.value)
        assertEquals(0, repository.startVideoRecordingCallCount)

        advanceRecordingWork()

        assertEquals(1, repository.startVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Recording, controller.state.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun onToggleRecording_whileWaitingForUiToHide_cancelsStart() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)

        controller.onToggleRecording()
        // 開始直後（UI が消えるのを待っている間）のタップは停止の操作になり、録画を始めずに待機へ戻る。
        advanceTimeBy((UI_HIDE_SETTLE_MILLIS - 50).milliseconds)
        controller.onToggleRecording()
        advanceRecordingWork()

        assertEquals(0, repository.startVideoRecordingCallCount)
        assertEquals(0, repository.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Idle, controller.state.value)
    }

    @Test
    fun onToggleRecording_afterStartWasCancelled_startsNextRecording() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)
        controller.onToggleRecording()
        controller.onToggleRecording()
        advanceRecordingWork()

        controller.onToggleRecording()
        advanceRecordingWork()

        assertEquals(1, repository.startVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Recording, controller.state.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun onToggleRecording_whileStartIsInFlight_stopsAfterMinimumDurationOnceRecordingBegins() = runTest {
        val fake = FakeCameraRepository()
        val repository = GatedStartCameraRepository(fake)
        val controller = createController(repository)
        controller.onToggleRecording()
        advanceRecordingWork()
        // 開始の要求は出たが、まだ Recording になっていない。
        assertEquals(1, repository.startRequestCount)
        assertEquals(VideoRecordingState.Starting, controller.state.value)

        controller.onToggleRecording()
        repository.startGate.complete(Unit)
        runCurrent()
        // 録画は始まったが、最短録画時間が経つまでは止めない。
        assertEquals(1, fake.startVideoRecordingCallCount)
        assertEquals(0, fake.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Recording, controller.state.value)

        advanceRecordingWork()

        assertEquals(1, fake.startVideoRecordingCallCount)
        assertEquals(1, fake.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Succeeded("fake://video.mp4"), controller.state.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun onToggleRecording_rightAfterRecordingBegins_waitsForMinimumDurationBeforeStopping() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)
        controller.onToggleRecording()
        advanceTimeBy(UI_HIDE_SETTLE_MILLIS.milliseconds)
        runCurrent()
        assertEquals(VideoRecordingState.Recording, controller.state.value)

        // 録画が始まった直後のタップ。すぐに止めると録画側にフレームが無く保存に失敗するため、まだ止めない。
        controller.onToggleRecording()
        advanceTimeBy((MIN_RECORDING_MILLIS - 1).milliseconds)
        runCurrent()
        assertEquals(0, repository.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Recording, controller.state.value)

        advanceTimeBy(1.milliseconds)
        runCurrent()

        assertEquals(1, repository.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Succeeded("fake://video.mp4"), controller.state.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun onToggleRecording_afterMinimumDuration_stopsImmediately() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)
        controller.onToggleRecording()
        advanceTimeBy((UI_HIDE_SETTLE_MILLIS + MIN_RECORDING_MILLIS).milliseconds)
        runCurrent()

        controller.onToggleRecording()

        assertEquals(1, repository.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Succeeded("fake://video.mp4"), controller.state.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun onToggleRecording_repeatedWhileWaitingForMinimumDuration_stopsOnlyOnce() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)
        controller.onToggleRecording()
        advanceTimeBy(UI_HIDE_SETTLE_MILLIS.milliseconds)
        runCurrent()

        controller.onToggleRecording()
        advanceTimeBy((MIN_RECORDING_MILLIS / 2).milliseconds)
        controller.onToggleRecording()
        advanceUntilIdle()

        assertEquals(1, repository.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Succeeded("fake://video.mp4"), controller.state.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun onToggleRecording_whenRecordingEndsWhileStopIsWaiting_doesNotStopNextRecording() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)
        controller.onToggleRecording()
        advanceTimeBy(UI_HIDE_SETTLE_MILLIS.milliseconds)
        runCurrent()
        controller.onToggleRecording()

        // 停止を待っている間に録画がひとりでに終わり、すぐ次の録画を始める。
        repository.emitVideoRecordingState(VideoRecordingState.Failed(CameraError.VideoRecordFailed))
        controller.onToggleRecording()
        advanceTimeBy((UI_HIDE_SETTLE_MILLIS + MIN_RECORDING_MILLIS).milliseconds)
        runCurrent()

        assertEquals(2, repository.startVideoRecordingCallCount)
        assertEquals(0, repository.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Recording, controller.state.value)

        controller.onToggleRecording()

        assertEquals(1, repository.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Succeeded("fake://video.mp4"), controller.state.value)
    }

    @Test
    fun onToggleRecording_whenStartFailsWithUnchangedRepositoryState_doesNotStayStarting() = runTest {
        val repository = FakeCameraRepository(
            startVideoRecordingResult = Result.failure(
                CameraRepositoryException(CameraError.VideoRecordFailed),
            ),
        )
        val controller = createController(repository)
        controller.onToggleRecording()
        advanceRecordingWork()
        controller.onOutcomeAcknowledged()
        advanceRecordingWork()
        assertEquals(VideoRecordingState.Idle, controller.state.value)

        // repository の値は前回と同じ Failed のままで再発行されないが、準備中のまま固まらない。
        controller.onToggleRecording()
        advanceRecordingWork()

        assertEquals(
            VideoRecordingState.Failed(CameraError.VideoRecordFailed),
            controller.state.value,
        )
    }

    @Test
    fun onOutcomeAcknowledged_keepsStartingState() = runTest {
        val controller = createController(FakeCameraRepository())
        controller.onToggleRecording()

        controller.onOutcomeAcknowledged()

        assertEquals(VideoRecordingState.Starting, controller.state.value)
    }

    @Test
    fun onToggleRecording_whenRecording_stopsAndPublishesSucceededUri() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)
        controller.onToggleRecording()
        advanceRecordingWork()

        controller.onToggleRecording()
        advanceRecordingWork()

        assertEquals(1, repository.stopVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Succeeded("fake://video.mp4"), controller.state.value)
    }

    @Test
    fun onToggleRecording_afterSucceeded_startsNextRecording() = runTest {
        val repository = FakeCameraRepository()
        val controller = createController(repository)
        controller.onToggleRecording()
        advanceRecordingWork()
        controller.onToggleRecording()

        controller.onToggleRecording()
        advanceRecordingWork()

        assertEquals(2, repository.startVideoRecordingCallCount)
        assertEquals(VideoRecordingState.Recording, controller.state.value)
    }

    @Test
    fun onToggleRecording_whenStartFails_publishesFailedAndAllowsRetry() = runTest {
        val repository = FakeCameraRepository(
            startVideoRecordingResult = Result.failure(
                CameraRepositoryException(CameraError.VideoRecordFailed),
            ),
        )
        val controller = createController(repository)

        controller.onToggleRecording()
        advanceRecordingWork()
        assertEquals(
            VideoRecordingState.Failed(CameraError.VideoRecordFailed),
            controller.state.value,
        )

        controller.onToggleRecording()
        advanceRecordingWork()
        assertEquals(2, repository.startVideoRecordingCallCount)
    }

    @Test
    fun onToggleRecording_whenStopFails_publishesFailed() = runTest {
        val repository = FakeCameraRepository(
            stopVideoRecordingResult = Result.failure(
                CameraRepositoryException(CameraError.VideoRecordFailed),
            ),
        )
        val controller = createController(repository)
        controller.onToggleRecording()
        advanceRecordingWork()

        controller.onToggleRecording()
        advanceRecordingWork()

        assertEquals(
            VideoRecordingState.Failed(CameraError.VideoRecordFailed),
            controller.state.value,
        )
    }

    @Test
    fun onOutcomeAcknowledged_resetsSucceededToIdle() = runTest {
        val controller = createController(FakeCameraRepository())
        controller.onToggleRecording()
        advanceRecordingWork()
        controller.onToggleRecording()

        controller.onOutcomeAcknowledged()
        advanceRecordingWork()

        assertEquals(VideoRecordingState.Idle, controller.state.value)
    }

    @Test
    fun onOutcomeAcknowledged_keepsRecordingState() = runTest {
        val controller = createController(FakeCameraRepository())
        controller.onToggleRecording()
        advanceRecordingWork()

        controller.onOutcomeAcknowledged()
        advanceRecordingWork()

        assertEquals(VideoRecordingState.Recording, controller.state.value)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun TestScope.advanceRecordingWork() {
        advanceTimeBy(UI_HIDE_SETTLE_MILLIS.milliseconds)
        advanceUntilIdle()
    }

    // 状態の反映を同期的に検証できるよう、controller の collect と launch を Unconfined で動かす。
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun TestScope.createController(repository: CameraRepository): VideoRecordingController {
        // backgroundScope の子では遅延処理を advanceTimeBy で進められないため独立 Job を使い、
        // テスト終了時は backgroundScope の完了に連動して collector を停止する。
        val controllerJob = SupervisorJob()
        backgroundScope.coroutineContext[Job]?.invokeOnCompletion { controllerJob.cancel() }
        return VideoRecordingController(
            cameraRepository = repository,
            scope = CoroutineScope(controllerJob + UnconfinedTestDispatcher(testScheduler)),
        )
    }
}

private const val UI_HIDE_SETTLE_MILLIS = 300L

// 録画の開始を [startGate] が完了するまで止めておく repository。開始の要求中に操作が来た場合を再現する。
private class GatedStartCameraRepository(
    private val delegate: FakeCameraRepository,
) : CameraRepository by delegate {
    val startGate = CompletableDeferred<Unit>()

    var startRequestCount: Int = 0
        private set

    override suspend fun startVideoRecording(audioOptions: VideoRecordingAudioOptions): Result<Unit> {
        startRequestCount += 1
        startGate.await()
        return delegate.startVideoRecording(audioOptions)
    }
}
