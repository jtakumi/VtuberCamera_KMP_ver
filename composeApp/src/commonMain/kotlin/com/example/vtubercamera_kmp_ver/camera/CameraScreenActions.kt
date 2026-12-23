package com.example.vtubercamera_kmp_ver.camera

import androidx.compose.runtime.Stable
import org.jetbrains.compose.resources.StringResource

/**
 * カメラ画面が呼び出す操作をまとめる。
 *
 * [CameraRoute] で ViewModel の関数から 1 度だけ作り、[CameraScreen] から下の階層へ 1 つの値として渡す。
 * 操作を足すときは、ここと [CameraRoute] の 2 か所を直せば済む。
 */
@Stable
data class CameraScreenActions(
    /** カメラ権限を求める。 */
    val onRequestPermission: () -> Unit,
    /** プレビューの開始をやり直す。 */
    val onRetryPreview: () -> Unit,
    /** アバターを選ぶファイルピッカーを開く。 */
    val onOpenFilePicker: () -> Unit,
    /** アバター選択の失敗ダイアログを閉じる。 */
    val onDismissFilePickerError: () -> Unit,
    /** renderer がアバターを読み込めなかったことを知らせる。 */
    val onAvatarRenderLoadFailed: (AvatarAssetHandle, StringResource) -> Unit,
    /** プラットフォームの顔トラッキング結果を渡す。顔が無いときは null。 */
    val onFaceTrackingFrameChanged: (NormalizedFaceFrame?) -> Unit,
    /** 使えるレンズへ切り替わったことを知らせる。 */
    val onLensFacingChanged: (CameraLensFacing) -> Unit,
    /** ピンチでカメラのズーム倍率を変える。 */
    val onCameraZoomChanged: (Float) -> Unit,
    /** ピンチでアバターの表示倍率を変える。 */
    val onAvatarScaleChanged: (Float) -> Unit,
    /** ドラッグでアバターの位置を動かす。移動量は画面の幅・高さに対する割合。 */
    val onAvatarDragged: (deltaX: Float, deltaY: Float) -> Unit,
    /** 背景の色を切り替える。 */
    val onToggleBackgroundMode: () -> Unit,
    /** 操作 UI を隠す。 */
    val onHideUi: () -> Unit,
    /** 隠した操作 UI を戻す。 */
    val onShowUi: () -> Unit,
    /** 写真を撮る。 */
    val onCapturePhoto: () -> Unit,
    /** 写真と動画の撮影モードを切り替える。 */
    val onToggleCaptureMode: () -> Unit,
    /** 動画の録画を開始・停止する。 */
    val onToggleVideoRecording: () -> Unit,
)
