package com.example.vtubercamera_kmp_ver.camera.video

import com.example.vtubercamera_kmp_ver.camera.CameraError
import com.example.vtubercamera_kmp_ver.camera.CameraRepository
import com.example.vtubercamera_kmp_ver.camera.VideoRecordingState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// 動画録画の開始 / 停止操作を repository へ中継し、録画状態を UI へ公開する。
// 録画は画面そのものを撮るため、開始前に [VideoRecordingState.Starting] を公開して操作 UI を先に隠させ、
// UI が消えるのを待ってから録画を始める。UI の映り込みを避けるための順序である。
// 録画が始まってすぐ（[MIN_RECORDING_MILLIS] 未満）に停止を押されたときは、その時間が経つまで停止を遅らせる。
// 始めた直後に止めると、録画側にまだフレームが無く、保存に失敗するため。
class VideoRecordingController(
    private val cameraRepository: CameraRepository,
    private val scope: CoroutineScope,
    private val audioOptionsProvider: () -> VideoRecordingAudioOptions = { VideoRecordingAudioOptions() },
) {
    private val _state = MutableStateFlow<VideoRecordingState>(VideoRecordingState.Idle)
    val state: StateFlow<VideoRecordingState> = _state.asStateFlow()

    // UI が消えるのを待っている開始処理。待っている間に停止を押されたら取り消す。
    private var pendingStart: Job? = null

    // 録画の開始を要求した後、Recording になる前に停止を押されたか。開始できたらすぐに止める。
    private var stopRequestedWhileStarting = false

    // 録画が始まってから [MIN_RECORDING_MILLIS] が経つと完了するジョブ。停止はこれを待ってから repository へ出す。
    private var minimumDuration: Job? = null

    // 停止を repository へ出すのを待っている間か。待っている間のタップで停止を二重に出さない。
    private var isStopScheduled = false

    init {
        scope.launch {
            cameraRepository.observeVideoRecordingState().collect { recordingState ->
                _state.value = recordingState
            }
        }
    }

    // 録画ボタンまたは録画中の画面タップからの操作で、待機中なら録画を開始し、録画中なら停止する。
    // 開始準備中に押されたときは停止の操作として扱う。保存中は二重操作になるため何もしない。
    fun onToggleRecording() {
        when (_state.value) {
            VideoRecordingState.Recording -> requestStop()
            VideoRecordingState.Starting -> stopWhileStarting()
            VideoRecordingState.Finalizing -> Unit
            VideoRecordingState.Idle,
            is VideoRecordingState.Succeeded,
            is VideoRecordingState.Failed,
            -> startRecording()
        }
    }

    // 操作 UI を隠させてから録画を開始する。repository の状態が変わらないまま失敗した場合
    // （直前の失敗と同じ値で失敗したときなど）は、準備中のまま固まらないよう失敗へ遷移させる。
    private fun startRecording() {
        _state.value = VideoRecordingState.Starting
        stopRequestedWhileStarting = false
        pendingStart = scope.launch {
            delay(UI_HIDE_SETTLE_MILLIS)
            // ここから先は取り消さない。開始の途中で止めると、repository と録画の状態がずれる。
            pendingStart = null
            // 録画の頭で流れている BGM の位置を正しく渡すため、UI が消えるのを待った後に構成を確定する。
            val startResult = cameraRepository.startVideoRecording(audioOptionsProvider())
            if (startResult.isSuccess) {
                minimumDuration = scope.launch { delay(MIN_RECORDING_MILLIS) }
            } else if (_state.value == VideoRecordingState.Starting) {
                _state.value = VideoRecordingState.Failed(CameraError.VideoRecordFailed)
            }
            if (stopRequestedWhileStarting) {
                stopRequestedWhileStarting = false
                if (startResult.isSuccess) {
                    requestStop()
                }
            }
        }
    }

    // 開始準備中に停止を押されたときの処理。まだ録画を始めていなければ開始を取り消して待機へ戻し、
    // 開始の要求を出した後なら、開始できしだい止める。
    private fun stopWhileStarting() {
        val start = pendingStart
        if (start != null) {
            pendingStart = null
            start.cancel()
            _state.value = VideoRecordingState.Idle
        } else {
            stopRequestedWhileStarting = true
        }
    }

    // 録画の停止を repository へ出す。録画が始まってから [MIN_RECORDING_MILLIS] が経っていなければ、
    // 経つまで待ってから出す。待っている間は Recording のままにして、保存中の表示を録画へ映り込ませない。
    private fun requestStop() {
        if (isStopScheduled) return
        isStopScheduled = true
        val waitForMinimumDuration = minimumDuration
        scope.launch {
            try {
                waitForMinimumDuration?.join()
                cameraRepository.stopVideoRecording()
            } finally {
                isStopScheduled = false
            }
        }
    }

    // 完了 / 失敗の結果を通知済みとして [VideoRecordingState.Idle] へ戻す。
    // 結果が残ったままだと、別の操作の最中に古い結果バナーが再表示されてしまう。
    // 進行中の状態は守るため何もしない。
    fun onOutcomeAcknowledged() {
        _state.update { recordingState ->
            when (recordingState) {
                is VideoRecordingState.Succeeded,
                is VideoRecordingState.Failed,
                -> VideoRecordingState.Idle
                VideoRecordingState.Idle,
                VideoRecordingState.Starting,
                VideoRecordingState.Recording,
                VideoRecordingState.Finalizing,
                -> recordingState
            }
        }
    }
}

// 操作 UI が recomposition で画面から消えるのを待つ時間。これより短いと最初の数フレームへ UI が映り込む。
private const val UI_HIDE_SETTLE_MILLIS = 300L

// 録画が始まってから停止を受け付けるまでの最短時間。これより短いと録画側でフレームが 1 枚もエンコードされず、
// 保存に失敗する（Android エミュレータで、開始から数十 ms 以内の停止がフレーム 0 枚で失敗した）。
// 端末の遅さに余裕を持たせて 1 秒にする。
internal const val MIN_RECORDING_MILLIS = 1_000L
