package com.example.vtubercamera_kmp_ver.camera

/**
 * プラットフォームのプレビュー View が、カメラの状態をデータ層へ知らせるための口。
 *
 * ViewModel が使う [CameraRepository] とは分け、プレビューの actual だけがこの口を受け取る。
 * 各プラットフォームは、この口にプラットフォーム固有の通知（撮影部品や録画器の準備など）を足した型を実装する。
 */
interface CameraPlatformBridge {
    // プレビューの開始が完了したことを知らせる。[lensFacing] は実際に使ったレンズ。
    fun onPlatformPreviewStarted(lensFacing: CameraLensFacing)

    // プレビューを開始できなかったことを知らせる。
    fun onPlatformPreviewError(lensFacing: CameraLensFacing, error: CameraError)

    // カメラ側で決まった現在のズーム倍率と範囲を知らせる。
    fun onPlatformZoomStateChanged(zoomUiState: CameraZoomUiState)
}
